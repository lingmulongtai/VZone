package com.vzone.pachinko.ui

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vzone.pachinko.game.GameStateEngine
import com.vzone.pachinko.game.SpinPhase
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.nativebridge.VZoneNative
import com.vzone.pachinko.render.PachinkoSceneRenderer
import com.vzone.pachinko.render.RenderFrameUiSnapshot

@Composable
fun VZoneScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val nativeSim = remember { VZoneNative() }
    val haptics = remember { HapticsController(context) }

    var uiSnapshot by remember { mutableStateOf(RenderFrameUiSnapshot()) }
    var handlePower by remember { mutableFloatStateOf(0.50f) }
    var isShooting by remember { mutableStateOf(false) }
    var isHoldLocked by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var rendererRef by remember { mutableStateOf<PachinkoSceneRenderer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            rendererRef?.destroy()
            rendererRef = null
            nativeSim.close()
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
    val gameLoop = uiSnapshot.gameLoop

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF05070E))
    ) {
        // 1. Full-bleed Google Filament 3D Pachinko Scene
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).also { sv ->
                    val r = PachinkoSceneRenderer(
                        surfaceView = sv,
                        nativeSim = nativeSim,
                        haptics = haptics,
                        onUiSnapshot = { snap -> uiSnapshot = snap }
                    )
                    r.initialize()
                    r.resume()
                    rendererRef = r
                }
            }
        )

        // 2. Razor-clean perimeter-only crimson Saki-bare / electric gold Fever edge aura (keeps obsidian backdrop jet-black!)
        if (gameLoop.sakiBareFlash > 0.02f || gameLoop.isFeverActive) {
            val isSaki = gameLoop.sakiBareFlash > 0.02f
            val auraColor = if (isSaki) Color(0xFFFF143C) else Color(0xFFFFC13B)
            val auraAlpha = if (isSaki) (gameLoop.sakiBareFlash * 0.55f).coerceIn(0f, 0.55f) else 0.28f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to auraColor.copy(alpha = auraAlpha),
                            0.06f to Color.Transparent,
                            0.94f to Color.Transparent,
                            1.0f to auraColor.copy(alpha = auraAlpha)
                        )
                    )
                    .background(
                        Brush.horizontalGradient(
                            0.0f to auraColor.copy(alpha = auraAlpha * 0.85f),
                            0.08f to Color.Transparent,
                            0.92f to Color.Transparent,
                            1.0f to auraColor.copy(alpha = auraAlpha * 0.85f)
                        )
                    )
            )
        }

        // 3. Minimal Dark-Glass Top Data Lamp & Holographic Reel Strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Top bar: Credits, V-Zone/Heso stats, FPS, Mute/Reset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xB8090D1A))
                    .border(1.dp, Color(0x337EA8FF), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetricBadge("持ち玉", "${telemetry.credits}", Color(0xFFF3F7FF))
                    MetricBadge("V入賞", "${telemetry.vZoneHits}", Color(0xFFFFC847))
                    MetricBadge("ヘソ", "${telemetry.hesoHits}", Color(0xFFFF5A7E))
                    MetricBadge(
                        "FPS",
                        "${uiSnapshot.fps}",
                        if (uiSnapshot.fps >= 50) Color(0xFF47E6B1) else Color(0xFFFFAA44)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniPillButton(
                        label = if (isMuted) "MUTE" else "SFX",
                        active = !isMuted,
                        accent = Color(0xFF45C9FF),
                        onClick = {
                            isMuted = !isMuted
                            nativeSim.setMuted(isMuted)
                            haptics.enabled = !isMuted
                        }
                    )
                    MiniPillButton(
                        label = "RST",
                        active = false,
                        accent = Color(0xFF9AA8C7),
                        onClick = {
                            isShooting = false
                            isHoldLocked = false
                            nativeSim.setHandle(handlePower, false)
                            rendererRef?.resetGame()
                        }
                    )
                }
            }

            // Compact holographic 3-digit lottery reel + 4 reserve pips (保留)
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (gameLoop.isFeverActive) Color(0xD9381804)
                        else Color(0xB3090E1D)
                    )
                    .border(
                        1.dp,
                        when {
                            gameLoop.isFeverActive -> Color(0xFFFFC83D)
                            gameLoop.phase == SpinPhase.REACH -> Color(0xFFFF466E)
                            else -> Color(0x335B88D6)
                        },
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 3-digit reel readout
                val d = gameLoop.reelDigits
                val digitColor = when {
                    gameLoop.isFeverActive -> Color(0xFFFFD84D)
                    gameLoop.phase == SpinPhase.REACH -> Color(0xFFFF527A)
                    gameLoop.phase == SpinPhase.SPINNING -> Color(0xFF6FE4FF)
                    else -> Color(0xFFC2D0E8)
                }
                Text(
                    text = "${d.first} · ${d.second} · ${d.third}",
                    color = digitColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )

                // 4 Reserve Pips (保留)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (slot in 0 until GameStateEngine.MAX_RESERVES) {
                        val filled = slot < gameLoop.reserveCount
                        val isHot = filled && ((gameLoop.hotReserveFlags and (1 shl slot)) != 0)
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isHot -> Color(0xFFFF2448)
                                        filled -> Color(0xFF45D2FF)
                                        else -> Color(0x33697B9C)
                                    }
                                )
                        )
                    }
                }

                if (gameLoop.isFeverActive) {
                    Text(
                        text = "FEVER ${gameLoop.feverTimeRemaining.toInt()}s",
                        color = Color(0xFFFFD84D),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                } else {
                    Text(
                        text = "盤面 ${telemetry.activeBalls}",
                        color = Color(0xFF8C9EC2),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // 4. Upper Theatre Kinetic Banner Flash (positioned cleanly between Reel strip and Cabinet dome — never covers V-Gate!)
        AnimatedVisibility(
            visible = gameLoop.bannerText.isNotEmpty() && gameLoop.bannerTimer > 0f,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 1.04f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 104.dp)
        ) {
            val isFever = gameLoop.bannerText.contains("FEVER") || gameLoop.bannerText.contains("RUSH")
            val isHot = gameLoop.bannerText.contains("先バレ") || gameLoop.bannerText.contains("リーチ")
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(
                            if (isFever) listOf(Color(0xE8CC7000), Color(0xE8FF2A70))
                            else if (isHot) listOf(Color(0xE8990822), Color(0xE8E82542))
                            else listOf(Color(0xD90D2345), Color(0xD91B4680))
                        )
                    )
                    .border(
                        1.5.dp,
                        if (isFever) Color(0xFFFFE57F) else Color(0xFFFF758F),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = 7.dp)
            ) {
                Text(
                    text = gameLoop.bannerText,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.4.sp
                )
            }
        }

        // 5. Bottom Control Dock: Quick-Aim Zone Chips + HOLD + Single Shot + Stepless Rotary Handle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // Left cluster: Aiming presets + Hold lock + Single fire
            Column(
                verticalArrangement = Arrangement.spacedBy(7.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AimChip("ブッコミ", 0.50f, handlePower, Color(0xFF3BE8B0)) { p ->
                        handlePower = p
                        if (isShooting) nativeSim.setHandle(p, true)
                    }
                    AimChip("天打ち", 0.70f, handlePower, Color(0xFFFFC145)) { p ->
                        handlePower = p
                        if (isShooting) nativeSim.setHandle(p, true)
                    }
                    AimChip("右打ち", 0.92f, handlePower, Color(0xFFFF466E)) { p ->
                        handlePower = p
                        if (isShooting) nativeSim.setHandle(p, true)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ActionPill(
                        label = if (isHoldLocked && isShooting) "● 固定打ち ON" else "固定打ち",
                        active = isHoldLocked && isShooting,
                        accent = Color(0xFF3BE8B0),
                        onClick = {
                            if (isHoldLocked && isShooting) {
                                isHoldLocked = false
                                isShooting = false
                                nativeSim.setHandle(handlePower, false)
                            } else {
                                isHoldLocked = true
                                isShooting = true
                                nativeSim.setHandle(handlePower, true)
                            }
                        }
                    )
                    ActionPill(
                        label = "単発打",
                        active = false,
                        accent = Color(0xFF45C9FF),
                        onClick = {
                            nativeSim.fireOnce(handlePower)
                        }
                    )
                }

                Text(
                    text = if (telemetry.lastLaunchSpeed > 0f) {
                        "初速 %.2f m/s · 480Hz CCD".format(telemetry.lastLaunchSpeed)
                    } else {
                        "ハンドルを回して発射 · 480Hz CCD"
                    },
                    color = Color(0x99A5B8DB),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Right: Tactile Stepless Rotary Pachinko Handle
            SteplessPachinkoHandle(
                power = handlePower,
                isShooting = isShooting,
                isHoldLocked = isHoldLocked,
                onPowerChange = { p, shooting ->
                    handlePower = p
                    isShooting = shooting
                    nativeSim.setHandle(p, shooting)
                },
                onRelease = {
                    isShooting = false
                    nativeSim.setHandle(handlePower, false)
                }
            )
        }
    }
}

@Composable
private fun MetricBadge(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            color = Color(0x9995A8CC),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun MiniPillButton(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else Color(0x3324314A))
            .border(1.dp, if (active) accent.copy(alpha = 0.7f) else Color(0x336C82AB), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else Color(0xFFB5C3DE),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun AimChip(
    label: String,
    targetPower: Float,
    currentPower: Float,
    accent: Color,
    onSelect: (Float) -> Unit
) {
    val selected = kotlin.math.abs(currentPower - targetPower) < 0.06f
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.24f) else Color(0xB80A0F1E))
            .border(
                1.dp,
                if (selected) accent else Color(0x33647CA8),
                RoundedCornerShape(10.dp)
            )
            .clickable { onSelect(targetPower) }
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) accent else Color(0xFFD0DCF2),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ActionPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accent.copy(alpha = 0.28f) else Color(0xCC0D1426))
            .border(
                1.2.dp,
                if (active) accent else Color(0x447B96C7),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (active) accent else Color(0xFFEAF1FF),
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
