package com.vzone.pachinko.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.game.GameLoopState
import com.vzone.pachinko.game.SpinPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class FloatingPayoutPop(
    val id: Int,
    val amount: Int,
    val normX: Float,
    val normY: Float
)

/**
 * Layer 1 (STRICTLY BEHIND DataLampBar, Drawers, Machine Modal, and Bottom Handle Deck — P0-4 fixed!):
 * - Perimeter strobe aura
 * - Optical tapered rainbow flare wedges radiating from the LCD/Gimmick center (y=0.31), clipped out of center playfield!
 * - Falling metallic gold & prismatic confetti strictly flanking outer frame edges
 * - Multi-layer soft crimson radial bloom + plasma shockwave rings erupting from 3D Crystal PUSH Tower (P0-5 fixed!)
 * - Floating golden "+150" payout pops erupting from the 3D 58 mm Right Attacker
 * - Dramatic "プチュン..." CRT blackout freeze veil
 */
@Composable
fun BoxWithConstraintsScope.DopamineBackgroundFx(
    gameLoop: GameLoopState,
    suppressCelebration: Boolean,
    pushScreenX: Float,
    pushScreenY: Float,
    attackerScreenX: Float,
    attackerScreenY: Float
) {
    val screenW = maxWidth
    val screenH = maxHeight
    val inf = rememberInfiniteTransition(label = "dopamineBgFx")
    val rainbowShift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rainbowShift"
    )
    val confettiPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "confettiFall"
    )

    val payoutPops = remember { mutableStateListOf<FloatingPayoutPop>() }
    LaunchedEffect(gameLoop.payoutPopSeq) {
        if (gameLoop.payoutPopSeq > 0) {
            payoutPops.add(
                FloatingPayoutPop(
                    id = gameLoop.payoutPopSeq,
                    amount = gameLoop.lastPayoutPopAmount,
                    normX = attackerScreenX,
                    normY = attackerScreenY
                )
            )
            if (payoutPops.size > 6) payoutPops.removeAt(0)
        }
    }

    // 1. Clean perimeter-only strobe aura (center playfield stays 100% crisp)
    if (!suppressCelebration && (gameLoop.sakiBareFlash > 0.02f || gameLoop.isFeverActive || gameLoop.pushPromptActive)) {
        val edgeColor = when {
            gameLoop.sakiBareFlash > 0.02f -> Color(0xFFFF0E3A)
            gameLoop.rainbowStrobe -> if (rainbowShift < 0.33f) Color(0xFFFF2478) else if (rainbowShift < 0.66f) Color(0xFFFFD836) else Color(0xFF28F5FF)
            gameLoop.pushPromptActive -> Color(0xFFFF2648)
            else -> Color(0xFFFFC13B)
        }
        val alpha = when {
            gameLoop.sakiBareFlash > 0.02f -> (gameLoop.sakiBareFlash * 0.62f).coerceIn(0f, 0.62f)
            gameLoop.rainbowStrobe -> 0.44f
            gameLoop.pushPromptActive -> 0.40f
            else -> 0.26f
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to edgeColor.copy(alpha = alpha),
                        0.055f to Color.Transparent,
                        0.945f to Color.Transparent,
                        1.0f to edgeColor.copy(alpha = alpha)
                    )
                )
                .background(
                    Brush.horizontalGradient(
                        0.0f to edgeColor.copy(alpha = alpha * 0.80f),
                        0.065f to Color.Transparent,
                        0.935f to Color.Transparent,
                        1.0f to edgeColor.copy(alpha = alpha * 0.80f)
                    )
                )
        )
    }

    // 1a. Brief decaying perimeter white-to-rainbow flash on GIMMICK_CRASH (phaseElapsed < 0.28f)
    if (!suppressCelebration && gameLoop.phase == SpinPhase.GIMMICK_CRASH && gameLoop.phaseElapsed < 0.28f) {
        val crashFrac = (1f - gameLoop.phaseElapsed / 0.28f).coerceIn(0f, 1f)
        val prismEdge = if (rainbowShift < 0.33f) Color(0xFFFF42B8) else if (rainbowShift < 0.66f) Color(0xFF38F4FF) else Color(0xFFFFE552)
        val flashWhite = Color.White.copy(alpha = (0.72f * crashFrac).coerceIn(0f, 0.72f))
        val flashRainbow = prismEdge.copy(alpha = (0.58f * crashFrac).coerceIn(0f, 0.58f))
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to flashWhite,
                        0.05f to flashRainbow,
                        0.15f to Color.Transparent,
                        0.85f to Color.Transparent,
                        0.95f to flashRainbow,
                        1.0f to flashWhite
                    )
                )
                .background(
                    Brush.horizontalGradient(
                        0.0f to flashWhite,
                        0.06f to flashRainbow,
                        0.16f to Color.Transparent,
                        0.84f to Color.Transparent,
                        0.94f to flashRainbow,
                        1.0f to flashWhite
                    )
                )
        )
    }

    // 1a2. Radial rainbow light-beam sweep erupting from (pushScreenX, pushScreenY) during pushPromptActive / rainbowStrobe
    if (!suppressCelebration && (gameLoop.pushPromptActive || gameLoop.rainbowStrobe)) {
        val beamPalette = listOf(
            Color(0xFFFF3898), Color(0xFFFFD836), Color(0xFF36F5FF),
            Color(0xFF42FF7A), Color(0xFFC85CFF), Color(0xFFFF6E24)
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val px = size.width * pushScreenX
            val py = size.height * pushScreenY
            val beamRadius = size.minDimension * if (gameLoop.pushPromptActive) 0.44f else 0.52f
            val innerR = size.minDimension * 0.06f
            val beamCount = 12
            val sweepDeg = confettiPhase * 360.0 + rainbowShift * 24.0
            for (i in 0 until beamCount) {
                val a = (sweepDeg * (PI / 180.0)) + (i.toFloat() / beamCount) * (2.0 * PI)
                val halfSpread = 0.085
                val col = beamPalette[(i + (rainbowShift * 4).toInt()) % beamPalette.size]
                val tipX = px + (cos(a) * innerR).toFloat()
                val tipY = py + (sin(a) * innerR).toFloat()
                val p1x = px + (cos(a - halfSpread) * beamRadius).toFloat()
                val p1y = py + (sin(a - halfSpread) * beamRadius).toFloat()
                val p2x = px + (cos(a + halfSpread) * beamRadius).toFloat()
                val p2y = py + (sin(a + halfSpread) * beamRadius).toFloat()
                val wedge = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(p1x, p1y)
                    lineTo(p2x, p2y)
                    close()
                }
                drawPath(
                    path = wedge,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            col.copy(alpha = if (gameLoop.pushPromptActive) 0.24f else 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(px, py),
                        radius = beamRadius
                    )
                )
            }
        }
    }

    // 1b. Soft Optical Tapered Rainbow Flare Wedges centered on the LCD (y=0.31) + Edge Confetti!
    // Never cuts hard 2px lines through PUSH button, CTA, or open modal drawers!
    val isCelebration = !suppressCelebration && (
        gameLoop.phase == SpinPhase.GIMMICK_CRASH ||
            gameLoop.phase == SpinPhase.BONUS_UPGRADE ||
            gameLoop.phase == SpinPhase.BONUS_PAYOUT
        )
    if (isCelebration) {
        val confettiPalette = listOf(
            Color(0xFFFFE046), Color(0xFFFF2E6C), Color(0xFF2BF0FF),
            Color(0xFF42FF7A), Color(0xFFC85CFF), Color(0xFFFF9224)
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.31f // Centered on the LCD/Gimmick, NOT the PUSH button!
            val outerR = size.width * 0.64f
            val innerR = size.width * 0.36f
            val rayCount = 18
            for (i in 0 until rayCount) {
                val a = (i.toFloat() / rayCount) * (2.0 * PI) + confettiPhase * 0.45
                val halfSpread = 0.042
                val col = confettiPalette[(i + (rainbowShift * 3).toInt()) % confettiPalette.size]
                val tipX = cx + (cos(a) * innerR).toFloat()
                val tipY = cy + (sin(a) * innerR).toFloat()
                val p1x = cx + (cos(a - halfSpread) * outerR).toFloat()
                val p1y = cy + (sin(a - halfSpread) * outerR).toFloat()
                val p2x = cx + (cos(a + halfSpread) * outerR).toFloat()
                val p2y = cy + (sin(a + halfSpread) * outerR).toFloat()
                // Skip wedges shooting downward into the lower PUSH/Handle deck
                if (sin(a) > 0.52) continue
                val wedge = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(p1x, p1y)
                    lineTo(p2x, p2y)
                    close()
                }
                drawPath(
                    path = wedge,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            col.copy(alpha = if (gameLoop.rainbowStrobe) 0.24f else 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(tipX, tipY),
                        radius = (outerR - innerR)
                    )
                )
            }
            // 3D-foreshortened tumbling metallic foil ribbons + glowing bokeh lens flares flanking outer gutters!
            for (i in 0 until 26) {
                val lane = if (i % 2 == 0) (0.022f + ((i * 37) % 13) * 0.01f) else (0.848f + ((i * 29) % 13) * 0.01f)
                val yNorm = ((confettiPhase + i * 0.137f) % 1.0f)
                val px = size.width * lane + sin(yNorm * 6.5 + i).toFloat() * 11f
                val py = size.height * (0.11f + yNorm * 0.74f)
                val col = confettiPalette[i % confettiPalette.size]
                val spin3d = cos(confettiPhase * 12.566f + i * 1.3f)
                val foreshorten = abs(spin3d).coerceIn(0.22f, 1.0f)
                val rot = (confettiPhase * 360f + i * 53f) % 360f
                val rw = 11.dp.toPx()
                val rh = (4.6.dp.toPx() * foreshorten)
                rotate(degrees = rot, pivot = Offset(px, py)) {
                    // Metallic gradient foil face + specular glint when facing camera
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(col.copy(alpha = 0.90f), Color.White.copy(alpha = 0.55f * foreshorten), col.copy(alpha = 0.85f))
                        ),
                        topLeft = Offset(px - rw * 0.5f, py - rh * 0.5f),
                        size = Size(rw, rh)
                    )
                }
                if (i % 4 == 0) {
                    val bokehR = (5f + (i % 3) * 3f).dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(col.copy(alpha = 0.55f), Color.Transparent),
                            center = Offset(px, py),
                            radius = bokehR
                        ),
                        radius = bokehR,
                        center = Offset(px, py)
                    )
                }
            }
        }
    }

    // 2. P0-5 Upgraded Saki-Bare Multi-Layer Optical Crimson Bloom + Plasma Shockwaves (zero PowerPoint flat ring!)
    if (gameLoop.sakiBareFlash > 0.02f) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val f = gameLoop.sakiBareFlash.coerceIn(0f, 1f)
            val cx = size.width * pushScreenX
            val cy = size.height * pushScreenY
            val progress = 1f - f
            // Soft wide volumetric crimson optical glow bathing the white armor around PUSH
            val bloomR = size.minDimension * (0.28f + progress * 0.36f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to Color(0xFFFF365E).copy(alpha = f * 0.42f),
                    0.48f to Color(0xFFFF0A34).copy(alpha = f * 0.24f),
                    1.0f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = bloomR
                ),
                radius = bloomR,
                center = Offset(cx, cy)
            )
            // Soft diffused outer shockwave band + crisp luminous inner plasma rim
            val r1 = size.minDimension * (0.12f + progress * 0.58f)
            drawCircle(
                color = Color(0xFFFF1038).copy(alpha = f * 0.26f),
                radius = r1,
                center = Offset(cx, cy),
                style = Stroke(width = (18f * f + 4f).dp.toPx())
            )
            drawCircle(
                color = Color(0xFFFFB8C6).copy(alpha = f * 0.72f),
                radius = r1,
                center = Offset(cx, cy),
                style = Stroke(width = (2.6f * f + 0.8f).dp.toPx())
            )
            val r2 = size.minDimension * (0.06f + progress * 0.36f)
            drawCircle(
                color = Color(0xFFFFE57F).copy(alpha = f * 0.58f),
                radius = r2,
                center = Offset(cx, cy),
                style = Stroke(width = (2.0f * f + 0.6f).dp.toPx())
            )
        }
    }

    // 3. Dramatic "プチュン!!" CRT Power-Cut Blackout Freeze Veil (scanlines + horizontal collapse beam + Serif glow!)
    if (gameLoop.blackoutAlpha > 0.03f) {
        val ba = gameLoop.blackoutAlpha.coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (ba * 0.96f).coerceIn(0f, 0.96f))),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Subtle horizontal CRT scanlines across the darkened glass
                val step = 6.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color(0x14FFFFFF),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += step
                }
                // Iconic CRT horizontal white beam collapsing cleanly into a blazing pinpoint flash!
                if (gameLoop.phase == SpinPhase.BLACKOUT_FREEZE && gameLoop.phaseElapsed < 0.28f) {
                    val u = (gameLoop.phaseElapsed / 0.28f).coerceIn(0f, 1f)
                    val beamW = size.width * (1f - u * 0.92f)
                    val beamH = ((1f - u) * 14f + 1.5f).dp.toPx()
                    val cy = size.height * 0.45f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color(0xFFFFD8E8), Color.White, Color(0xFFFFD8E8), Color.Transparent),
                            startX = (size.width - beamW) * 0.5f,
                            endX = (size.width + beamW) * 0.5f
                        ),
                        topLeft = Offset((size.width - beamW) * 0.5f, cy - beamH * 0.5f),
                        size = Size(beamW, beamH)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color.White, Color(0xAAFF2860), Color.Transparent),
                            center = Offset(size.width * 0.5f, cy),
                            radius = (54f * (1f - u * 0.6f)).dp.toPx()
                        ),
                        radius = (54f * (1f - u * 0.6f)).dp.toPx(),
                        center = Offset(size.width * 0.5f, cy)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "プチュン…",
                    color = Color(0xFFFF466E).copy(alpha = ba * 0.55f),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoImpactFont,
                    letterSpacing = 9.sp,
                    modifier = Modifier.offset(x = 1.5.dp, y = 1.5.dp)
                )
            }
            Text(
                text = "プチュン…",
                color = Color(0xF5FFF2F5).copy(alpha = ba),
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoImpactFont,
                letterSpacing = 9.sp
            )
        }
    }

    // 4. Floating Golden "+150" Payout Pops erupting straight out of the 3D 58 mm Right Attacker!
    payoutPops.forEach { pop ->
        FloatingPopChip(
            pop = pop,
            screenW = screenW,
            screenH = screenH,
            onDone = { payoutPops.remove(pop) }
        )
    }
}

/**
 * Layer 2 (Minimal Cabinet-Edge Directional Light Cue — backward-compatible signature):
 * All in-machine game info (bonus round progress, super-upgrade callouts, right-shoot prompts,
 * and left-shoot return warnings) now renders authentically INSIDE the 3D LCD screen.
 * Only a razor-thin, non-interactive physical cabinet-side bezel shimmer echoes directional guidance.
 */
@Composable
fun BoxWithConstraintsScope.DopamineForegroundCta(
    gameLoop: GameLoopState,
    isRightShootingActive: Boolean,
    suppressOverlays: Boolean,
    onAutoRightShoot: () -> Unit,
    showLeftShootWarning: Boolean = false
) {
    // Kept for backward compatibility while callers transition off external 2D CTA buttons.
    if (suppressOverlays) return
    val showRightEdgeCue = gameLoop.rightShootGuided && !isRightShootingActive
    if (!showLeftShootWarning && !showRightEdgeCue) return

    val inf = rememberInfiniteTransition(label = "cabinetEdgeCue")
    val pulse by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(460, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "edgePulse"
    )

    // Touch-transparent subtle bezel edge shimmer only (ZERO external 2D banners, text, or CTA boxes)
    val cueColor = when {
        showLeftShootWarning -> Color(0xFFFFA824)
        gameLoop.machineId.isHanemono -> Color(0xFF3BE8B0)
        else -> Color(0xFFFFD24A)
    }
    val edgeAlpha = (0.14f + 0.16f * pulse).coerceIn(0f, 0.32f)
    val edgeBrush = if (showLeftShootWarning) {
        Brush.horizontalGradient(
            0.0f to cueColor.copy(alpha = edgeAlpha),
            0.038f to Color.Transparent,
            1.0f to Color.Transparent
        )
    } else {
        Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.962f to Color.Transparent,
            1.0f to cueColor.copy(alpha = edgeAlpha)
        )
    }

    // Reference callback lightly to keep backward-compatible parameter cleanly warning-free without invoking it.
    if (edgeAlpha < 0f) onAutoRightShoot()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(edgeBrush)
    )
}

@Composable
private fun FloatingPopChip(
    pop: FloatingPayoutPop,
    screenW: androidx.compose.ui.unit.Dp,
    screenH: androidx.compose.ui.unit.Dp,
    onDone: () -> Unit
) {
    val progress = remember(pop.id) { Animatable(0f) }
    LaunchedEffect(pop.id) {
        progress.animateTo(1f, animationSpec = tween(720, easing = FastOutSlowInEasing))
        onDone()
    }
    val p = progress.value
    val x = (screenW * pop.normX - 24.dp).coerceIn(8.dp, screenW - 64.dp)
    val y = (screenH * pop.normY - 22.dp - (48.dp * p)).coerceIn(80.dp, screenH - 110.dp)
    val alpha = (1f - p * p).coerceIn(0f, 1f)

    Text(
        text = "+${pop.amount}",
        color = Color(0xFFFFE859).copy(alpha = alpha),
        fontSize = (13.5f + 4f * (1f - p)).sp,
        fontWeight = FontWeight.Black,
        fontFamily = PachinkoDisplayFont,
        modifier = Modifier
            .offset(x = x, y = y)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xB8421000).copy(alpha = alpha))
            .border(1.dp, Color(0xFFFFD046).copy(alpha = alpha), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}
