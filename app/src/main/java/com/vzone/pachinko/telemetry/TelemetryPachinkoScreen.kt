package com.vzone.pachinko.telemetry

import android.view.Choreographer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.nativebridge.VZoneNative
import kotlin.math.roundToInt

/**
 * VZone's 3rd Exclusive Venue Pillar: **`V-METRIC // PROTOCOL-0`** (100% original VZone IP).
 *
 * Architectural CAD wireframe pachinko driven by real 480 Hz C++20 physics (`VZoneNative`) and
 * dedicated Oboe IDM/Microsound synthesis (`MACHINE_THEME_TELEMETRY_PROTOCOL = 22`), punching
 * straight through the glass into full-screen 3D spatial dives, minimalist databend static/overflow
 * databends, first-person conduit flights, 720-particle Event Horizon RUSH, and 15-beat Bridge Sync.
 */
@Composable
fun TelemetryPachinkoScreen(
    onBackToPachinko: () -> Unit,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    turboHaptics: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val nativeSim = remember {
        VZoneNative().apply {
            setBoardMode(VZoneNative.BOARD_MODE_DIGIPACHI)
            setMachineTheme(VZoneNative.MACHINE_THEME_TELEMETRY_PROTOCOL)
            setBgmTheme(VZoneNative.BGM_THEME_FOLLOW_MACHINE)
            setParlorAmbienceEnabled(false)
            setAutoRefill(true)
            setBgmMuted(false)
            setMuted(isMuted)
            startAudio()
        }
    }
    val boardGeometry = remember { nativeSim.readBoardGeometry() }
    val diveEngine = remember { TelemetryDiveEngine() }
    val haptics = remember {
        HapticsController(context).apply {
            this.turboHaptics = turboHaptics
            this.enabled = !isMuted
        }
    }
    val ballBuffer = remember {
        FloatArray(VZoneNative.MAX_ACTIVE_BALLS * VZoneNative.FLOATS_PER_BALL)
    }

    var canvasViewRef by remember { mutableStateOf<TelemetryCanvasView?>(null) }
    var handlePower by remember { mutableFloatStateOf(0.56f) }
    var isShooting by remember { mutableStateOf(false) }
    var autoStroke by remember { mutableStateOf(false) }
    var highRatePractice by remember { mutableStateOf(true) }
    var currentAct by remember { mutableStateOf(TelemetryAct.CABINET_IDLE) }
    var statusText by remember { mutableStateOf("V-METRIC // PROTOCOL-0") }
    var pushActive by remember { mutableStateOf(false) }
    var isRightPhase by remember { mutableStateOf(false) }

    // Mutable holder read directly by the 60/120fps Choreographer callback (zero stale closure captures)
    val ctrl = remember {
        object {
            var power = 0.56f
            var shooting = false
            var auto = false
            var muted = isMuted
            var lastBgmMode = -1
            var lastDenchuOpen = false
            var lastAttackerOpen = false
            var uiSyncAccum = 0f
            var paused = false
        }
    }

    LaunchedEffect(isMuted) {
        ctrl.muted = isMuted
        nativeSim.setMuted(isMuted)
        haptics.enabled = !isMuted
    }
    LaunchedEffect(turboHaptics) {
        haptics.turboHaptics = turboHaptics
    }

    fun applyStroke(power: Float, shooting: Boolean, auto: Boolean = autoStroke) {
        val clamped = power.coerceIn(0.18f, 1.0f)
        handlePower = clamped
        isShooting = shooting
        autoStroke = auto
        ctrl.power = clamped
        ctrl.shooting = shooting
        ctrl.auto = auto
        nativeSim.setHandle(clamped, shooting)
    }

    // Exclusive resource teardown on exit
    DisposableEffect(Unit) {
        onDispose {
            nativeSim.setHandle(0.5f, false)
            nativeSim.stopAudio()
            nativeSim.close()
        }
    }

    // Lifecycle-aware 60/120fps Choreographer loop driving real C++20 physics + 6-act dive engine
    DisposableEffect(lifecycleOwner, canvasViewRef) {
        val choreographer = Choreographer.getInstance()
        var lastFrameNs = 0L
        var running = true

        val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!running || ctrl.paused) return
                val dt = if (lastFrameNs == 0L) {
                    1f / 60f
                } else {
                    ((frameTimeNanos - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.040f)
                }
                lastFrameNs = frameTimeNanos

                val (activeBalls, tel) = nativeSim.stepAndRead(dt, ballBuffer)

                if (tel.frameLaunches > 0) {
                    diveEngine.recordBallLaunched(tel.frameLaunches)
                    if (!ctrl.muted) haptics.onSolenoidLaunch(ctrl.power)
                }
                if (tel.frameMaxPinImpact >= 0.30f) {
                    diveEngine.recordPinImpact(
                        tel.frameMaxPinImpactX,
                        tel.frameMaxPinImpactY,
                        tel.frameMaxPinImpact
                    )
                }
                if (tel.frameHesoEntries > 0) {
                    diveEngine.onHesoEntry(tel.frameHesoEntries)
                    if (!ctrl.muted) haptics.onHesoEntry()
                }

                val triggers = diveEngine.step(
                    dt = dt,
                    currentCredits = tel.credits,
                    frameAttackerEntries = tel.frameAttackerEntries,
                    frameDenchuEntries = tel.frameDenchuEntries
                )

                // Sync native hardware gates & BGM mode only on state transition
                if (triggers.denchuOpen != ctrl.lastDenchuOpen) {
                    ctrl.lastDenchuOpen = triggers.denchuOpen
                    nativeSim.setDenchuOpen(triggers.denchuOpen)
                }
                if (triggers.attackerOpen != ctrl.lastAttackerOpen) {
                    ctrl.lastAttackerOpen = triggers.attackerOpen
                    nativeSim.setAttackerOpen(triggers.attackerOpen)
                }
                if (triggers.bgmMode != ctrl.lastBgmMode) {
                    ctrl.lastBgmMode = triggers.bgmMode
                    nativeSim.setBgmMode(triggers.bgmMode)
                }
                if (triggers.attackerPayoutCreditBalls > 0) {
                    nativeSim.addCredits(triggers.attackerPayoutCreditBalls)
                }

                val view = canvasViewRef
                // Fire dedicated Oboe IDM/Microsound SFX + Haptics + Camera Recoil
                if (triggers.nodePingProgress >= 0f) {
                    nativeSim.triggerTelemetryNodePingAudio(triggers.nodePingProgress)
                    if (!ctrl.muted) haptics.onReachHeartbeat(triggers.nodePingProgress)
                    view?.triggerRecoil(0.16f + triggers.nodePingProgress * 0.25f, 0.35f)
                }
                if (triggers.doublingStep > 0) {
                    nativeSim.triggerTelemetryDoublingAudio(triggers.doublingStep / 5f)
                    if (!ctrl.muted) haptics.onBonusUpgradeTier()
                    view?.triggerRecoil(0.55f + triggers.doublingStep * 0.14f, 0.95f)
                }
                if (triggers.staticBurstIntensity > 0f) {
                    nativeSim.triggerTelemetryStaticAudio(triggers.staticBurstIntensity)
                    if (!ctrl.muted) haptics.onRainbowImpact()
                    view?.triggerRecoil(0.92f, 1.35f)
                }
                if (triggers.conduitWhooshDepth >= 0f) {
                    nativeSim.triggerTelemetryConduitAudio(triggers.conduitWhooshDepth)
                    if (!ctrl.muted) haptics.onKruunEntry()
                    view?.triggerRecoil(0.50f, 0.72f)
                }
                if (triggers.rushSlamFired) {
                    nativeSim.triggerTelemetryRushSlamAudio()
                    if (!ctrl.muted) haptics.onZenkaitenFreeze()
                    view?.triggerRecoil(1.45f, 1.50f)
                }
                if (triggers.bridgeSyncStep > 0) {
                    val norm = triggers.bridgeSyncStep / 15f
                    nativeSim.triggerTelemetryBridgeSyncAudio(norm)
                    if (!ctrl.muted) haptics.onPushMashHit(norm)
                    view?.triggerRecoil(0.32f + norm * 0.42f, 0.65f)
                }
                if (triggers.pushSlamFired) {
                    nativeSim.triggerPushSlamAudio()
                    if (!ctrl.muted) haptics.onGimmickSlam()
                    view?.triggerRecoil(1.25f, 1.35f)
                }

                val snap = diveEngine.snapshot()

                // Auto-stroke seamlessly switches left bukkomi (56%) <-> right conduit (92%)
                if (ctrl.auto) {
                    val desiredPower = if (snap.isRightShootPhase) 0.92f else 0.56f
                    if (!ctrl.shooting || kotlin.math.abs(ctrl.power - desiredPower) > 0.02f) {
                        ctrl.power = desiredPower
                        ctrl.shooting = true
                        nativeSim.setHandle(desiredPower, true)
                    }
                }

                view?.updateFrameState(
                    dt = dt,
                    snap = snap,
                    telemetry = tel,
                    scatter = diveEngine.scatterSectors,
                    deltaHist = diveEngine.deltaHistory,
                    ballCount = activeBalls,
                    ballBuffer = ballBuffer,
                    power = ctrl.power,
                    shooting = ctrl.shooting
                )

                // Low-frequency Compose UI chrome sync (~10 Hz or instant on act transition)
                ctrl.uiSyncAccum += dt
                if (ctrl.uiSyncAccum >= 0.10f || snap.act != currentAct || snap.pushPromptActive != pushActive) {
                    ctrl.uiSyncAccum = 0f
                    currentAct = snap.act
                    statusText = snap.statusBanner
                    pushActive = snap.pushPromptActive
                    isRightPhase = snap.isRightShootPhase
                    if (ctrl.auto) {
                        handlePower = ctrl.power
                        isShooting = ctrl.shooting
                    }
                }

                if (running && !ctrl.paused) {
                    choreographer.postFrameCallback(this)
                }
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    ctrl.paused = false
                    lastFrameNs = 0L
                    nativeSim.startAudio()
                    choreographer.removeFrameCallback(frameCallback)
                    choreographer.postFrameCallback(frameCallback)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    ctrl.paused = true
                    choreographer.removeFrameCallback(frameCallback)
                    nativeSim.stopAudio()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        choreographer.postFrameCallback(frameCallback)

        onDispose {
            running = false
            choreographer.removeFrameCallback(frameCallback)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val accentColor = when (currentAct) {
        TelemetryAct.REACH_NODE_DIVE, TelemetryAct.DOUBLING_STATIC_JACKPOT -> Color(0xFFFF2448)
        TelemetryAct.HORIZON_RUSH, TelemetryAct.BRIDGE_SYNC_REACH -> Color(0xFF1DF5A2)
        TelemetryAct.CONDUIT_PAYOUT_FLIGHT -> Color(0xFFFFB830)
        else -> Color(0xFF32E6FF)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF020305))
    ) {
        // 1. Full-Screen 60/120fps Hardware-Accelerated 3D CAD Wireframe & Telemetry Dive Canvas
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (diveEngine.pressPush()) {
                                nativeSim.triggerPushSlamAudio()
                                if (!ctrl.muted) haptics.onGimmickSlam()
                                canvasViewRef?.triggerRecoil(1.30f, 1.40f)
                            } else if (!ctrl.shooting) {
                                nativeSim.fireOnce(ctrl.power)
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        canvasViewRef?.addUserOrbit(
                            deltaYawRad = dragAmount.x * 0.0022f,
                            deltaPitchRad = dragAmount.y * 0.0018f
                        )
                    }
                },
            factory = { ctx ->
                TelemetryCanvasView(ctx).apply {
                    setBoardGeometry(boardGeometry)
                    canvasViewRef = this
                }
            }
        )

        // 2. Razor-Clean Minimal Architectural Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xD803060C))
                .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                TelemetryChipButton(
                    label = "◀ パチンコ島",
                    accent = Color(0xFF9AC8E8),
                    active = false,
                    onClick = {
                        applyStroke(handlePower, shooting = false, auto = false)
                        onBackToPachinko()
                    }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = statusText,
                        color = Color(0xFFEAF6FF),
                        fontSize = 9.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TelemetryChipButton(
                    label = if (highRatePractice) "演習 1/7.5" else "実機 1/319",
                    accent = if (highRatePractice) Color(0xFF1DF5A2) else Color(0xFFFFB830),
                    active = highRatePractice,
                    onClick = {
                        val next = !highRatePractice
                        highRatePractice = next
                        diveEngine.setHighRatePractice(next)
                    }
                )
                TelemetryChipButton(
                    label = if (isMuted) "消音" else "音ON",
                    accent = if (isMuted) Color(0xFF6B7D95) else Color(0xFF32E6FF),
                    active = !isMuted,
                    onClick = onToggleMute
                )
            }
        }

        // 3. Bottom Precision Stroke & Act Control Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xE003060C))
                .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .align(Alignment.BottomCenter),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Precision draggable power ruler (with 左56% bukkomi & 右92% conduit ticks)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isRightPhase) "右打推奨" else "STROKE",
                    color = if (isRightPhase) Color(0xFFFFB830) else Color(0xFF8AA8C4),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF070C16))
                        .border(0.8.dp, Color(0x4432E6FF), RoundedCornerShape(4.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val norm = (offset.x / size.width.toFloat()).coerceIn(0.18f, 1.0f)
                                applyStroke(norm, shooting = true, auto = false)
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val norm = (change.position.x / size.width.toFloat()).coerceIn(0.18f, 1.0f)
                                applyStroke(norm, shooting = true, auto = false)
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val fillW = w * handlePower.coerceIn(0f, 1f)
                        drawRect(
                            color = if (handlePower >= 0.84f) Color(0x55FFB830) else Color(0x551DF5A2),
                            size = androidx.compose.ui.geometry.Size(fillW, h)
                        )
                        // Optimal Left Bukkomi marker (56%)
                        val leftX = w * 0.56f
                        drawLine(Color(0xCC1DF5A2), Offset(leftX, 0f), Offset(leftX, h), strokeWidth = 2f)
                        // Optimal Right Conduit marker (92%)
                        val rightX = w * 0.92f
                        drawLine(Color(0xCCFFB830), Offset(rightX, 0f), Offset(rightX, h), strokeWidth = 2f)
                        // Live stroke cursor
                        drawLine(Color.White, Offset(fillW, 0f), Offset(fillW, h), strokeWidth = 3.5f)
                    }
                }
                Text(
                    text = "${(handlePower * 100f).roundToInt()}%",
                    color = Color(0xFFEAF6FF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Crisp tactical action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TelemetryDeckButton(
                    label = "停 STOP",
                    accent = Color(0xFF7B90AA),
                    active = !isShooting && !autoStroke,
                    modifier = Modifier.weight(0.95f),
                    onClick = { applyStroke(handlePower, shooting = false, auto = false) }
                )
                TelemetryDeckButton(
                    label = "左打 56%",
                    accent = Color(0xFF32E6FF),
                    active = isShooting && !autoStroke && handlePower < 0.80f,
                    modifier = Modifier.weight(1f),
                    onClick = { applyStroke(0.56f, shooting = true, auto = false) }
                )
                TelemetryDeckButton(
                    label = "右打 92%",
                    accent = Color(0xFFFFB830),
                    active = isShooting && !autoStroke && handlePower >= 0.84f,
                    modifier = Modifier.weight(1f),
                    onClick = { applyStroke(0.92f, shooting = true, auto = false) }
                )
                TelemetryDeckButton(
                    label = if (autoStroke) "自動 ON" else "自動 AUTO",
                    accent = Color(0xFF1DF5A2),
                    active = autoStroke,
                    modifier = Modifier.weight(1.05f),
                    onClick = {
                        val nextAuto = !autoStroke
                        val targetPow = if (isRightPhase) 0.92f else 0.56f
                        applyStroke(targetPow, shooting = nextAuto, auto = nextAuto)
                    }
                )
                TelemetryDeckButton(
                    label = if (pushActive) "押 PUSH!!" else "演出 DEMO",
                    accent = Color(0xFFFF2448),
                    active = true,
                    modifier = Modifier.weight(1.15f),
                    onClick = {
                        if (pushActive) {
                            if (diveEngine.pressPush()) {
                                nativeSim.triggerPushSlamAudio()
                                if (!ctrl.muted) haptics.onGimmickSlam()
                                canvasViewRef?.triggerRecoil(1.35f, 1.45f)
                            }
                        } else {
                            diveEngine.triggerDemoShowcase()
                            canvasViewRef?.triggerRecoil(0.65f, 0.85f)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TelemetryChipButton(
    label: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) accent.copy(alpha = 0.24f) else Color(0xFF0A101C))
            .border(1.dp, accent.copy(alpha = if (active) 0.95f else 0.45f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color.White else accent,
            fontSize = 8.6.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun TelemetryDeckButton(
    label: String,
    accent: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent.copy(alpha = 0.26f) else Color(0xFF090E18))
            .border(
                width = if (active) 1.3.dp else 0.9.dp,
                color = accent.copy(alpha = if (active) 0.95f else 0.48f),
                shape = RoundedCornerShape(7.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color.White else accent,
            fontSize = 9.0.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
