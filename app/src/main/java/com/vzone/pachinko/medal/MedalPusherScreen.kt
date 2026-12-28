package com.vzone.pachinko.medal

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.ui.PachinkoDisplayFont
import com.vzone.pachinko.ui.PachinkoUiFont
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.sin

private val DeckStainlessTop = Color(0xFF3A414A)
private val DeckStainlessMid = Color(0xFF1F242B)
private val DeckStainlessBot = Color(0xFF111419)
private val SteelHairline = Color(0xFF6B7685)
private val LedBezelBg = Color(0xFF0A0607)
private val LedRedLit = Color(0xFFFF2B38)
private val LedRedGlow = Color(0x55FF2233)
private val LedRedGhost = Color(0xFF280D10)
private val ArcadeBlueBright = Color(0xFF32C5FF)
private val ArcadeBlueDeep = Color(0xFF0A4D86)
private val GoldWarm = Color(0xFFF6C453)

@Composable
fun MedalPusherScreen(
    onBackToPachinko: () -> Unit,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    turboHaptics: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val haptics = remember { HapticsController(context).apply { this.turboHaptics = turboHaptics } }
    LaunchedEffect(turboHaptics) {
        haptics.turboHaptics = turboHaptics
    }

    var uiSnapshot by remember { mutableStateOf(MedalFrameUiSnapshot()) }
    var cameraMode by remember { mutableStateOf(MedalCameraMode.ARCADE_FRONT) }
    var aimNorm by remember { mutableFloatStateOf(0f) }
    var rapidFireEnabled by remember { mutableStateOf(false) }
    var rapidSweepStep by remember { mutableIntStateOf(0) }
    var rendererRef by remember { mutableStateOf<MedalPusherRenderer?>(null) }
    var tapReticlePos by remember { mutableStateOf<Offset?>(null) }
    var tapReticleStamp by remember { mutableIntStateOf(0) }

    val currentCameraMode by rememberUpdatedState(cameraMode)
    val currentRenderer by rememberUpdatedState(rendererRef)

    LaunchedEffect(isMuted, rendererRef) {
        rendererRef?.setMuted(isMuted)
    }

    LaunchedEffect(tapReticleStamp) {
        if (tapReticleStamp > 0) {
            delay(360L)
            tapReticlePos = null
        }
    }

    // Smooth auto-drop loop when `連射投入` toggle is active, sweeping across chutes & START checker
    LaunchedEffect(rapidFireEnabled, rendererRef) {
        val r = rendererRef ?: return@LaunchedEffect
        while (rapidFireEnabled) {
            val phase = rapidSweepStep * 0.42
            val sweepAim = (sin(phase) * 0.88).toFloat().coerceIn(-0.92f, 0.92f)
            aimNorm = sweepAim
            val dropped = r.dropMedal(sweepAim)
            if (!dropped) {
                rapidFireEnabled = false
                break
            }
            rapidSweepStep++
            delay(240L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            rendererRef?.destroy()
            rendererRef = null
        }
    }

    DisposableEffect(lifecycleOwner, rendererRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> rendererRef?.resume()
                Lifecycle.Event.ON_PAUSE -> rendererRef?.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val telemetry = uiSnapshot.telemetry
    val isJackpot = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_JACKPOT
    val isWin = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_WIN

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D12))
    ) {
        // 1. Full-bleed Google Filament 3D Medal Pusher Playfield
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var movedDist = 0f
                        var wasOrbiting = false
                        var prevMultiCenter: Offset? = null

                        while (true) {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.filter { it.pressed }
                            if (activePointers.isEmpty()) break

                            if (activePointers.size >= 2) {
                                // Two-finger drag orbits camera in ANY camera mode
                                var sumX = 0f
                                var sumY = 0f
                                for (p in activePointers) {
                                    sumX += p.position.x
                                    sumY += p.position.y
                                }
                                val center = Offset(sumX / activePointers.size, sumY / activePointers.size)
                                prevMultiCenter?.let { prev ->
                                    val dx = center.x - prev.x
                                    val dy = center.y - prev.y
                                    currentRenderer?.addOrbitDelta(dx * 0.22f, dy * 0.16f)
                                }
                                prevMultiCenter = center
                                wasOrbiting = true
                                activePointers.forEach { it.consume() }
                            } else {
                                prevMultiCenter = null
                                val change = activePointers[0]
                                val delta = change.positionChange()
                                movedDist += hypot(delta.x, delta.y)

                                if (movedDist > viewConfiguration.touchSlop) {
                                    if (currentCameraMode != MedalCameraMode.ARCADE_FRONT) {
                                        currentRenderer?.addOrbitDelta(delta.x * 0.24f, delta.y * 0.18f)
                                        wasOrbiting = true
                                    } else {
                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        aimNorm = ((change.position.x / w) * 2f - 1f).coerceIn(-0.95f, 0.95f)
                                    }
                                    change.consume()
                                }
                            }
                        }

                        // Clean tap on playfield immediately aims & drops a medal!
                        if (!wasOrbiting && movedDist <= viewConfiguration.touchSlop * 1.4f) {
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val norm = ((startPos.x / w) * 2f - 1f).coerceIn(-0.95f, 0.95f)
                            aimNorm = norm
                            tapReticlePos = startPos
                            tapReticleStamp++
                            currentRenderer?.dropMedal(norm)
                        }
                    }
                },
            factory = { ctx ->
                SurfaceView(ctx).also { sv ->
                    val r = MedalPusherRenderer(
                        surfaceView = sv,
                        haptics = haptics,
                        onUiSnapshot = { snap -> uiSnapshot = snap }
                    )
                    r.initialize()
                    r.setMuted(isMuted)
                    r.setCameraMode(cameraMode)
                    r.resume()
                    rendererRef = r
                }
            }
        )

        // Subtle tactile aiming reticle ring where user tapped to drop a medal
        tapReticlePos?.let { pt ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = ArcadeBlueBright.copy(alpha = 0.72f),
                    radius = 22.dp.toPx(),
                    center = pt,
                    style = Stroke(width = 2.dp.toPx())
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = 5.dp.toPx(),
                    center = pt
                )
            }
        }

        // 2. Compact Arcade Top Bar (Back + Camera Cycle + Live 3-Reel JACKPOT LED + Mute)
        ArcadeTopBar(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            cameraMode = cameraMode,
            telemetry = telemetry,
            isMuted = isMuted,
            onBack = onBackToPachinko,
            onCycleCamera = {
                val next = cameraMode.next()
                cameraMode = next
                rendererRef?.setCameraMode(next)
            },
            onToggleMute = onToggleMute
        )

        // Floating celebratory JACKPOT / payout callout strip (zero obstruction when idle, preserves last text during fade-out!)
        val bannerVisible = isJackpot || isWin || uiSnapshot.lastPayoutBurst >= 10
        var lastBannerText by remember { mutableStateOf("") }
        var lastBannerGold by remember { mutableStateOf(false) }
        if (bannerVisible) {
            lastBannerText = when {
                isJackpot -> "JACKPOT 777!! ホッパー全開シャワー"
                isWin -> "SLOT WIN! +ホッパー払出中"
                else -> "+${uiSnapshot.lastPayoutBurst} MEDALS PAYOUT"
            }
            lastBannerGold = isJackpot
        }
        AnimatedVisibility(
            visible = bannerVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(300)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp)
        ) {
            val borderColor = if (lastBannerGold) GoldWarm else ArcadeBlueBright
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xDD11161F))
                    .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                Text(
                    text = lastBannerText,
                    color = if (lastBannerGold) GoldWarm else Color.White,
                    fontFamily = PachinkoDisplayFont,
                    fontSize = 13.sp,
                    letterSpacing = 0.6.sp
                )
            }
        }

        // 3. Authentic Game-Center Lower Control Deck
        ArcadeLowerControlDeck(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            telemetry = telemetry,
            aimNorm = aimNorm,
            rapidFireEnabled = rapidFireEnabled,
            onAimChange = { newAim -> aimNorm = newAim.coerceIn(-0.95f, 0.95f) },
            onDropLeft = {
                aimNorm = -0.82f
                rendererRef?.dropMedal(-0.82f)
            },
            onToggleRapidFire = {
                rapidFireEnabled = !rapidFireEnabled
            },
            onDropRight = {
                aimNorm = 0.82f
                rendererRef?.dropMedal(0.82f)
            },
            onAddCredits = { rendererRef?.addCredits(100L) },
            onSpawnTowerBonus = { rendererRef?.spawnTowerBonus() },
            onTriggerJackpotShower = { rendererRef?.triggerJackpotShower(55) }
        )
    }
}

@Composable
private fun ArcadeTopBar(
    modifier: Modifier,
    cameraMode: MedalCameraMode,
    telemetry: MedalTelemetrySnapshot,
    isMuted: Boolean,
    onBack: () -> Unit,
    onCycleCamera: () -> Unit,
    onToggleMute: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "jpLedPulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "jpPulseVal"
    )

    val isJackpot = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_JACKPOT
    val isWin = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_WIN
    val isSpinning = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_SPINNING

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xEE232933), Color(0xEE11151B))
                )
            )
            .border(1.dp, SteelHairline.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Back to Pachinko Island button
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF333B46), Color(0xFF1A1F26)))
                )
                .border(1.dp, Color(0xFF647080), RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "◀ パチンコ島",
                color = Color(0xFFF0F4F8),
                fontFamily = PachinkoUiFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }

        // Camera preset cycle pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF223447), Color(0xFF13202E)))
                )
                .border(1.dp, ArcadeBlueBright.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                .clickable(onClick = onCycleCamera)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = cameraMode.label,
                color = ArcadeBlueBright,
                fontFamily = PachinkoUiFont,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        // Live 3-Reel JACKPOT LED Strip
        val reelBorderColor = when {
            isJackpot -> GoldWarm.copy(alpha = pulse)
            isWin -> GoldWarm.copy(alpha = 0.85f)
            isSpinning -> ArcadeBlueBright.copy(alpha = pulse)
            else -> Color(0xFF563338)
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(LedBezelBg)
                .border(1.dp, reelBorderColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReelDigitCell(
                    digit = telemetry.slotDigit0,
                    accent = if (isJackpot || isWin) GoldWarm else LedRedLit
                )
                ReelDigitCell(
                    digit = telemetry.slotDigit1,
                    accent = if (isJackpot || isWin) GoldWarm else LedRedLit
                )
                ReelDigitCell(
                    digit = telemetry.slotDigit2,
                    accent = if (isJackpot || isWin) GoldWarm else LedRedLit
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "JACKPOT",
                    color = GoldWarm.copy(alpha = if (isJackpot) pulse else 0.85f),
                    fontFamily = PachinkoDisplayFont,
                    fontSize = 7.5.sp,
                    lineHeight = 8.sp
                )
                Text(
                    text = "JP ${telemetry.jackpotPool}",
                    color = Color(0xFFFFD875),
                    fontFamily = PachinkoDisplayFont,
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    maxLines = 1
                )
            }
        }

        // Clean vector speaker Mute toggle
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isMuted) Color(0xFF2C171B) else Color(0xFF1F2730))
                .border(
                    1.dp,
                    if (isMuted) LedRedLit.copy(alpha = 0.7f) else SteelHairline.copy(alpha = 0.6f),
                    RoundedCornerShape(8.dp)
                )
                .clickable(onClick = onToggleMute),
            contentAlignment = Alignment.Center
        ) {
            SpeakerIcon(
                muted = isMuted,
                tint = if (isMuted) LedRedLit else Color(0xFFE6EDF5),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun ReelDigitCell(digit: Int, accent: Color) {
    Box(
        modifier = Modifier
            .size(width = 18.dp, height = 22.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF1A090C))
            .border(0.75.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = digit.coerceIn(0, 9).toString(),
            color = accent,
            fontFamily = PachinkoDisplayFont,
            fontSize = 13.sp,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun ArcadeLowerControlDeck(
    modifier: Modifier,
    telemetry: MedalTelemetrySnapshot,
    aimNorm: Float,
    rapidFireEnabled: Boolean,
    onAimChange: (Float) -> Unit,
    onDropLeft: () -> Unit,
    onToggleRapidFire: () -> Unit,
    onDropRight: () -> Unit,
    onAddCredits: () -> Unit,
    onSpawnTowerBonus: () -> Unit,
    onTriggerJackpotShower: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(DeckStainlessTop.copy(alpha = 0.94f), DeckStainlessMid.copy(alpha = 0.96f), DeckStainlessBot.copy(alpha = 0.98f))
                )
            )
            .border(1.2.dp, SteelHairline.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Row 1: Twin Red 7-Segment LED Displays (CREDIT & PAYOUT) + Tower Remaining Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            SevenSegmentLedWindow(
                label = "CREDIT",
                value = telemetry.credits.coerceIn(0L, 99999L),
                digits = if (telemetry.credits >= 10000L) 5 else 4,
                modifier = Modifier.weight(1f)
            )
            SevenSegmentLedWindow(
                label = "PAYOUT",
                value = telemetry.totalPaidOut.coerceIn(0, 99999).toLong(),
                digits = if (telemetry.totalPaidOut >= 10000) 5 else 4,
                modifier = Modifier.weight(1f)
            )
            // Brushed metallic Tower Remaining badge
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF2F2516), Color(0xFF18120B)))
                    )
                    .border(1.dp, GoldWarm.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "タワー残",
                    color = GoldWarm.copy(alpha = 0.88f),
                    fontFamily = PachinkoUiFont,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp
                )
                Text(
                    text = "${telemetry.towerRemainingCount}",
                    color = Color(0xFFFFE59E),
                    fontFamily = PachinkoDisplayFont,
                    fontSize = 15.sp,
                    lineHeight = 17.sp
                )
            }
        }

        // Row 2: Interactive Aim Indicator Strip (`左シュート ◀━━●━━▶ 右シュート`)
        AimTrackBar(
            aimNorm = aimNorm,
            onAimChange = onAimChange
        )

        // Row 3: Physical Metallic Arcade Action Row (`左投入` / `連射投入` / `右投入`)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArcadeDropPillButton(
                label = "左投入",
                subLabel = "LEFT CHUTE",
                highlighted = aimNorm <= -0.62f,
                accentTop = ArcadeBlueBright,
                accentBot = ArcadeBlueDeep,
                onClick = onDropLeft,
                modifier = Modifier.weight(1f)
            )
            ArcadeDropPillButton(
                label = if (rapidFireEnabled) "連射中 ■" else "連射投入",
                subLabel = if (rapidFireEnabled) "AUTO ON" else "AUTO SWEEP",
                highlighted = rapidFireEnabled,
                accentTop = if (rapidFireEnabled) Color(0xFFFF6D3B) else Color(0xFF47B8FF),
                accentBot = if (rapidFireEnabled) Color(0xFF8C1E0B) else Color(0xFF123B61),
                onClick = onToggleRapidFire,
                modifier = Modifier.weight(1.12f)
            )
            ArcadeDropPillButton(
                label = "右投入",
                subLabel = "RIGHT CHUTE",
                highlighted = aimNorm >= 0.62f,
                accentTop = ArcadeBlueBright,
                accentBot = ArcadeBlueDeep,
                onClick = onDropRight,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 4: Bonus Utility Row (`+100枚` / `タワー追加` / `JPシャワー`)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            ArcadeUtilityButton(
                text = "+100枚",
                borderColor = SteelHairline,
                textColor = Color(0xFFE7EEF6),
                bgTop = Color(0xFF2B323C),
                bgBot = Color(0xFF171C22),
                onClick = onAddCredits,
                modifier = Modifier.weight(1f)
            )
            ArcadeUtilityButton(
                text = "タワー追加",
                borderColor = ArcadeBlueBright.copy(alpha = 0.72f),
                textColor = Color(0xFFCFF1FF),
                bgTop = Color(0xFF1A3447),
                bgBot = Color(0xFF0E1E2B),
                onClick = onSpawnTowerBonus,
                modifier = Modifier.weight(1f)
            )
            ArcadeUtilityButton(
                text = "JPシャワー",
                borderColor = GoldWarm.copy(alpha = 0.85f),
                textColor = Color(0xFFFFE7A3),
                bgTop = Color(0xFF4A3412),
                bgBot = Color(0xFF241707),
                onClick = onTriggerJackpotShower,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SevenSegmentLedWindow(
    label: String,
    value: Long,
    digits: Int,
    modifier: Modifier = Modifier
) {
    val formatted = value.toString().padStart(digits, '0').takeLast(digits)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LedBezelBg)
            .border(1.dp, Color(0xFF4C5562), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = Color(0xFFB5BFC9),
            fontFamily = PachinkoUiFont,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
        ) {
            val count = formatted.length
            val slotW = size.width / count.coerceAtLeast(1)
            val digitW = (slotW * 0.72f).coerceAtMost(size.height * 0.58f)
            val digitH = size.height * 0.86f
            val totalW = count * digitW + (count - 1) * (digitW * 0.28f)
            val startX = (size.width - totalW) * 0.5f
            val topY = (size.height - digitH) * 0.5f
            val segThick = (digitH * 0.125f).coerceAtLeast(1.8f)

            for (idx in 0 until count) {
                val ch = formatted[idx]
                val mask = sevenSegMask(ch)
                val x = startX + idx * (digitW * 1.28f)
                drawSevenSegmentDigit(
                    topLeft = Offset(x, topY),
                    width = digitW,
                    height = digitH,
                    thickness = segThick,
                    mask = mask
                )
            }
        }
    }
}

private fun sevenSegMask(c: Char): Int = when (c) {
    '0' -> 0b0111111
    '1' -> 0b0000110
    '2' -> 0b1011011
    '3' -> 0b1001111
    '4' -> 0b1100110
    '5' -> 0b1101101
    '6' -> 0b1111101
    '7' -> 0b0000111
    '8' -> 0b1111111
    '9' -> 0b1101111
    else -> 0
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSevenSegmentDigit(
    topLeft: Offset,
    width: Float,
    height: Float,
    thickness: Float,
    mask: Int
) {
    val gap = thickness * 0.45f
    val x0 = topLeft.x
    val y0 = topLeft.y
    val midY = y0 + height * 0.5f
    val hLen = (width - thickness - gap * 2f).coerceAtLeast(2f)
    val vLen = (height * 0.5f - thickness - gap * 1.6f).coerceAtLeast(2f)
    val corner = CornerRadius(thickness * 0.45f, thickness * 0.45f)

    fun drawSeg(bit: Int, left: Float, top: Float, w: Float, h: Float) {
        val lit = (mask and (1 shl bit)) != 0
        if (lit) {
            drawRoundRect(
                color = LedRedGlow,
                topLeft = Offset(left - 1.2f, top - 1.2f),
                size = Size(w + 2.4f, h + 2.4f),
                cornerRadius = corner
            )
        }
        drawRoundRect(
            color = if (lit) LedRedLit else LedRedGhost,
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = corner
        )
    }

    // a (top), b (top-right), c (bot-right), d (bottom), e (bot-left), f (top-left), g (middle)
    drawSeg(0, x0 + thickness * 0.5f + gap, y0, hLen, thickness)
    drawSeg(1, x0 + width - thickness, y0 + thickness * 0.5f + gap * 0.8f, thickness, vLen)
    drawSeg(2, x0 + width - thickness, midY + gap * 0.8f, thickness, vLen)
    drawSeg(3, x0 + thickness * 0.5f + gap, y0 + height - thickness, hLen, thickness)
    drawSeg(4, x0, midY + gap * 0.8f, thickness, vLen)
    drawSeg(5, x0, y0 + thickness * 0.5f + gap * 0.8f, thickness, vLen)
    drawSeg(6, x0 + thickness * 0.5f + gap, midY - thickness * 0.5f, hLen, thickness)
}

@Composable
private fun AimTrackBar(
    aimNorm: Float,
    onAimChange: (Float) -> Unit
) {
    val zoneLabel = when {
        aimNorm <= -0.62f -> "左シュート"
        aimNorm >= 0.62f -> "右シュート"
        else -> "チェッカー狙い"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF10141A))
            .border(1.dp, Color(0xFF39424E), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "左シュート ◀",
            color = if (aimNorm <= -0.62f) ArcadeBlueBright else Color(0xFF8C97A6),
            fontFamily = PachinkoUiFont,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val norm = ((offset.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-0.95f, 0.95f)
                        onAimChange(norm)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        val norm = ((change.position.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-0.95f, 0.95f)
                        onAimChange(norm)
                        change.consume()
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = zoneLabel,
                color = Color(0xCCE4ECF5),
                fontFamily = PachinkoUiFont,
                fontSize = 8.sp,
                lineHeight = 9.sp
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
            ) {
                val cy = size.height * 0.5f
                val pad = 7.dp.toPx()
                val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                // Metallic rail groove
                drawLine(
                    color = Color(0xFF343E4A),
                    start = Offset(pad, cy),
                    end = Offset(size.width - pad, cy),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Center START checker sweet-spot ticks
                val cx = size.width * 0.5f
                drawLine(
                    color = GoldWarm.copy(alpha = 0.65f),
                    start = Offset(cx, cy - 5.dp.toPx()),
                    end = Offset(cx, cy + 5.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx()
                )
                // Active aim knob
                val t = ((aimNorm + 1f) * 0.5f).coerceIn(0f, 1f)
                val kx = pad + usableW * t
                drawCircle(
                    color = ArcadeBlueBright.copy(alpha = 0.28f),
                    radius = 7.5.dp.toPx(),
                    center = Offset(kx, cy)
                )
                drawCircle(
                    color = ArcadeBlueBright,
                    radius = 4.5.dp.toPx(),
                    center = Offset(kx, cy)
                )
                drawCircle(
                    color = Color.White,
                    radius = 1.8.dp.toPx(),
                    center = Offset(kx, cy)
                )
            }
        }
        Text(
            text = "▶ 右シュート",
            color = if (aimNorm >= 0.62f) ArcadeBlueBright else Color(0xFF8C97A6),
            fontFamily = PachinkoUiFont,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ArcadeDropPillButton(
    label: String,
    subLabel: String,
    highlighted: Boolean,
    accentTop: Color,
    accentBot: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderBrush = Brush.verticalGradient(
        listOf(
            if (highlighted) Color.White.copy(alpha = 0.9f) else Color(0xFF9AA8B8),
            if (highlighted) accentTop else Color(0xFF3E4854)
        )
    )
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (highlighted) accentTop else accentTop.copy(alpha = 0.68f),
                        accentBot
                    )
                )
            )
            .border(1.5.dp, borderBrush, CircleShape)
            .clickable(onClick = onClick)
            .padding(PaddingValues(horizontal = 8.dp, vertical = 4.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                color = Color.White,
                fontFamily = PachinkoDisplayFont,
                fontSize = 13.sp,
                lineHeight = 15.sp,
                maxLines = 1
            )
            Text(
                text = subLabel,
                color = Color.White.copy(alpha = 0.78f),
                fontFamily = PachinkoUiFont,
                fontSize = 7.5.sp,
                lineHeight = 9.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ArcadeUtilityButton(
    text: String,
    borderColor: Color,
    textColor: Color,
    bgTop: Color,
    bgBot: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontFamily = PachinkoUiFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun SpeakerIcon(
    muted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val speakerPath = Path().apply {
            moveTo(w * 0.14f, h * 0.36f)
            lineTo(w * 0.34f, h * 0.36f)
            lineTo(w * 0.56f, h * 0.16f)
            lineTo(w * 0.56f, h * 0.84f)
            lineTo(w * 0.34f, h * 0.64f)
            lineTo(w * 0.14f, h * 0.64f)
            close()
        }
        drawPath(speakerPath, color = tint)

        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (muted) {
            drawLine(
                color = tint,
                start = Offset(w * 0.66f, h * 0.32f),
                end = Offset(w * 0.90f, h * 0.68f),
                strokeWidth = w * 0.10f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.90f, h * 0.32f),
                end = Offset(w * 0.66f, h * 0.68f),
                strokeWidth = w * 0.10f,
                cap = StrokeCap.Round
            )
        } else {
            drawArc(
                color = tint,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.52f, h * 0.28f),
                size = Size(w * 0.28f, h * 0.44f),
                style = stroke
            )
            drawArc(
                color = tint,
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(w * 0.56f, h * 0.15f),
                size = Size(w * 0.38f, h * 0.70f),
                style = stroke
            )
        }
    }
}
