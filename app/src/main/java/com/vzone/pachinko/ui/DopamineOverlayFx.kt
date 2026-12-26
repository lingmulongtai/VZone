package com.vzone.pachinko.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.text.style.TextOverflow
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
 * Layer 2 (Foreground Interactive Callouts — hidden automatically when modal drawers are open!):
 * - Live Molten-Gold Bonus Round & Payout Progress Board
 * - Compact Transient Peak Callout Stamp (never overlapping the circular gold bezel crown!)
 * - Authentic Parlor "⚠ 左打ちに戻してください!! ⚠" Hazard Banner when right-shooting in normal play
 * - Giant Pulsing One-Tap "▶▶ 右打ち AUTO 開始!! ▶▶" CTA nested cleanly over the 3D Lower Tray!
 */
@Composable
fun BoxWithConstraintsScope.DopamineForegroundCta(
    gameLoop: GameLoopState,
    isRightShootingActive: Boolean,
    suppressOverlays: Boolean,
    onAutoRightShoot: () -> Unit,
    showLeftShootWarning: Boolean = false
) {
    if (suppressOverlays) return

    val inf = rememberInfiniteTransition(label = "dopamineCta")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ctaPulse"
    )
    val hazardScroll by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hazardScroll"
    )

    // 1. Live Molten-Gold Bonus Round & Payout Progress Board
    AnimatedVisibility(
        visible = gameLoop.phase == SpinPhase.BONUS_PAYOUT,
        enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.86f),
        exit = fadeOut(tween(180)),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 86.dp, start = 22.dp, end = 22.dp)
    ) {
        val ratio = (gameLoop.bonusPaidBalls.toFloat() / gameLoop.bonusTargetBalls.coerceAtLeast(1)).coerceIn(0f, 1f)
        val borderColors = if (gameLoop.rainbowStrobe) {
            listOf(Color(0xFFFF2466), Color(0xFFFFE046), Color(0xFF2BF0FF), Color(0xFFC846FF))
        } else {
            listOf(Color(0xFFFFA800), Color(0xFFFFEA78), Color(0xFFFF5224))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xEB220814), Color(0xF2361604), Color(0xEB220814))))
                .border(1.4.dp, Brush.horizontalGradient(borderColors), RoundedCornerShape(11.dp))
                .padding(horizontal = 11.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${gameLoop.bonusTypeLabel} · ROUND ${gameLoop.bonusRoundNow}/${gameLoop.bonusRoundMax}",
                    color = Color(0xFFFFEA78),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                Text(
                    text = "獲得 %,d / %,d発".format(gameLoop.bonusPaidBalls, gameLoop.bonusTargetBalls),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x66000000))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio.coerceAtLeast(0.04f))
                        .height(5.5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Brush.horizontalGradient(borderColors))
                )
            }
        }
    }

    // 2. Sleek Compact Peak Climax Stamp (strictly non-overlapping with Hanemono Brass Status Ribbon!)
    val showPeakCallout = gameLoop.sakiBareFlash > 0.25f ||
        gameLoop.phase == SpinPhase.BONUS_UPGRADE ||
        gameLoop.phase == SpinPhase.GIMMICK_CRASH
    AnimatedVisibility(
        visible = showPeakCallout,
        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.78f),
        exit = fadeOut(tween(180)) + scaleOut(targetScale = 1.08f),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 86.dp)
    ) {
        val isRainbow = gameLoop.rainbowStrobe || gameLoop.phase == SpinPhase.BONUS_UPGRADE
        val gradColors = when {
            gameLoop.sakiBareFlash > 0.25f -> listOf(Color(0xF0A80620), Color(0xF0FF2246), Color(0xF0A80620))
            isRainbow -> listOf(Color(0xF0D91468), Color(0xF0FFAE00), Color(0xF000C896), Color(0xF07A28FF))
            else -> listOf(Color(0xF0CC5A00), Color(0xF0FFD026), Color(0xF0CC1848))
        }
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.horizontalGradient(gradColors))
                .border(1.4.dp, Color(0xFFFFF2A6), RoundedCornerShape(10.dp))
                .padding(horizontal = 13.dp, vertical = 2.5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (gameLoop.phase == SpinPhase.BONUS_UPGRADE) {
                    "超昇格!! +%,d BONUS!!".format(gameLoop.bonusDisplayBalls)
                } else {
                    gameLoop.headlineText.ifEmpty { gameLoop.bannerText }
                },
                color = Color.White,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoImpactFont,
                letterSpacing = 0.8.sp
            )
        }
    }

    // 2b. Authentic Real-Machine Normal-Play Right-Shoot Hazard Warning Banner ("⚠ 左打ちに戻してください!! ⚠")
    AnimatedVisibility(
        visible = showLeftShootWarning,
        enter = fadeIn(tween(100)) + scaleIn(initialScale = 0.88f),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.94f),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 112.dp, start = 14.dp, end = 14.dp)
    ) {
        LeftShootHazardBanner(
            pulse = pulse,
            hazardScroll = hazardScroll
        )
    }

    // 3. GIANT PULSING ONE-TAP CTA nested over the 3D Lower Tray!
    //    Digipachi -> "▶▶ 右打ち AUTO 開始!! ▶▶" | Hanemono -> "▶▶ 羽根開放 AUTO 狙い打ち!! ▶▶"
    val isHanemono = gameLoop.machineId.isHanemono
    val showRightShootCta = gameLoop.rightShootGuided && !isRightShootingActive
    AnimatedVisibility(
        visible = showRightShootCta,
        enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.88f),
        exit = fadeOut(tween(140)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 104.dp, start = 28.dp, end = 28.dp)
    ) {
        val pulseAlpha = 0.82f + 0.18f * pulse
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(15.dp))
                .background(
                    Brush.horizontalGradient(
                        if (isHanemono) {
                            listOf(
                                Color(0xFF0A8F58).copy(alpha = pulseAlpha),
                                Color(0xFFFFC13B).copy(alpha = pulseAlpha),
                                Color(0xFF0A8F58).copy(alpha = pulseAlpha)
                            )
                        } else {
                            listOf(
                                Color(0xFFE01446).copy(alpha = pulseAlpha),
                                Color(0xFFFFA800).copy(alpha = pulseAlpha),
                                Color(0xFFE01446).copy(alpha = pulseAlpha)
                            )
                        }
                    )
                )
                .border(2.dp, Color(0xFFFFF099), RoundedCornerShape(15.dp))
                .clickable(onClick = onAutoRightShoot)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isHanemono) "▶▶ 羽根開放 AUTO 狙い打ち!! ▶▶" else "▶▶ 右打ち AUTO 開始!! ▶▶",
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoImpactFont,
                letterSpacing = 1.2.sp
            )
        }
    }
}

@Composable
private fun LeftShootHazardBanner(
    pulse: Float,
    hazardScroll: Float
) {
    val glowAlpha = 0.55f + 0.45f * pulse
    val chevronShiftDp = (-5f * hazardScroll).dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF140206))
            .border(
                width = 2.dp,
                color = Color(0xFFFF2448).copy(alpha = glowAlpha),
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        // Animated black-and-amber diagonal caution stripes border filling outer frame
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawRect(Color(0xFF101016))
            val stripeW = 16.dp.toPx()
            val period = stripeW * 2f
            val scrollPx = hazardScroll * period
            var x = -h - period - scrollPx
            while (x < w + h + period) {
                val stripe = Path().apply {
                    moveTo(x, h)
                    lineTo(x + stripeW, h)
                    lineTo(x + stripeW + h, 0f)
                    lineTo(x + h, 0f)
                    close()
                }
                drawPath(stripe, Color(0xFFFFC814))
                x += period
            }
            // Blazing crimson top/bottom warning glow sheen across the stripes
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color(0xFFFF183C).copy(alpha = 0.30f * glowAlpha),
                        Color.Transparent,
                        Color(0xFFFF183C).copy(alpha = 0.30f * glowAlpha)
                    )
                )
            )
        }

        // Inner deep crimson-obsidian hazard plate inset inside the caution stripe border
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xF62A030B),
                            Color(0xFA140207),
                            Color(0xF62A030B)
                        )
                    )
                )
                .border(
                    width = 1.2.dp,
                    color = Color(0xFFFFDF59).copy(alpha = 0.72f + 0.28f * pulse),
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "⚠ 左打ちに戻してください!! ⚠",
                    color = Color(0xFFFF183E).copy(alpha = 0.70f * glowAlpha),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoImpactFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.offset(x = 1.5.dp, y = 1.5.dp)
                )
                Text(
                    text = "⚠ 左打ちに戻してください!! ⚠",
                    color = Color(0xFFFFF4C2),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoImpactFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "◀◀◀",
                    color = Color(0xFFFFD83B).copy(alpha = 0.55f + 0.45f * pulse),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    modifier = Modifier.offset(x = chevronShiftDp)
                )
                Text(
                    text = "通常時は左打ちでヘソを狙ってください",
                    color = Color(0xFFFFD9B8),
                    fontSize = 9.8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "◀◀◀",
                    color = Color(0xFFFFD83B).copy(alpha = 0.55f + 0.45f * pulse),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    modifier = Modifier.offset(x = chevronShiftDp)
                )
            }
        }
    }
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
