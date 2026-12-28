package com.vzone.pachinko.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Luxury real-hardware Japanese pachinko parlor rotary handle console deck (~106 dp tall).
 * Replaces flat horizontal slider bars with a curved obsidian-titanium & brushed-chrome armrest
 * tray pairing two engraved metallic switch rows on the left with a sculpted 88 dp 3D-shaded
 * rotary pachinko handle dial (240° LED torque arc + physical detents) in the right thumb zone.
 */
@Composable
fun RealParlorHandleDeck(
    power: Float,
    isShooting: Boolean,
    isHoldLocked: Boolean,
    rightShootGuided: Boolean,
    leftShootWarning: Boolean,
    isHanemono: Boolean,
    isPracticeMode: Boolean,
    themeAccent: Color,
    themeSecondary: Color,
    onPowerChange: (power: Float, shooting: Boolean) -> Unit,
    onToggleHoldLock: () -> Unit,
    onSingleShot: () -> Unit,
    onLendBalls: () -> Unit,
    onTriggerShowcase: () -> Unit,
    modifier: Modifier = Modifier,
    isFeverActive: Boolean = false
) {
    val clampedPower = power.coerceIn(0.05f, 1f)
    val guidePulse = if (rightShootGuided || leftShootWarning || isFeverActive || isShooting) {
        val inf = rememberInfiniteTransition(label = "handleDeckGuidePulse")
        val p by inf.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (isFeverActive) 340 else 420, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "guideGlow"
        )
        p
    } else {
        0f
    }

    val chassisShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 26.dp,
        bottomStart = 14.dp,
        bottomEnd = 14.dp
    )

    val outerRimColors = when {
        leftShootWarning -> listOf(
            Color(0xFFFFB824).copy(alpha = 0.65f + 0.35f * guidePulse),
            Color(0xFFFF385C).copy(alpha = 0.55f + 0.35f * guidePulse),
            Color(0xFF475570)
        )
        rightShootGuided -> {
            val guidePeak = if (isHanemono) Color(0xFF3BE8B0) else Color(0xFFFF365E)
            listOf(
                Color(0xFF4A5875),
                Color(0xFFFFD84A).copy(alpha = 0.72f + 0.28f * guidePulse),
                guidePeak.copy(alpha = 0.78f + 0.22f * guidePulse)
            )
        }
        else -> listOf(
            Color(0xFF6A7896).copy(alpha = 0.58f),
            themeAccent.copy(alpha = 0.52f),
            themeSecondary.copy(alpha = 0.45f),
            Color(0xFF566480).copy(alpha = 0.55f)
        )
    }

    val isRightZoneActive = if (isHanemono) {
        clampedPower in 0.50f..0.66f
    } else {
        clampedPower >= 0.84f
    }
    val bukkomiTarget = if (isHanemono) 0.58f else 0.56f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(106.dp)
            .clip(chassisShape)
            .border(
                width = if (rightShootGuided || leftShootWarning) 1.5.dp else 1.1.dp,
                brush = Brush.horizontalGradient(outerRimColors),
                shape = chassisShape
            )
    ) {
        // Curved obsidian-titanium chassis plate + brushed-chrome top bevel + recessed switch/dial wells
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Obsidian-titanium metallic body
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0xF61B2234),
                    0.22f to Color(0xFA101524),
                    0.78f to Color(0xFC080B14),
                    1.0f to Color(0xFF04060B)
                )
            )

            // Brushed diagonal metallic sheen across top deck shoulder
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0x1EFFFFFF),
                        Color.Transparent,
                        Color(0x10B6C9EC),
                        Color.Transparent
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w * 0.82f, h)
                )
            )

            // Subtle crisp top chamfer highlight line (chrome armrest lip)
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        Color(0x52DCE8FF),
                        themeAccent.copy(alpha = 0.42f),
                        Color(0x64FFFFFF),
                        Color.Transparent
                    )
                ),
                start = Offset(16.dp.toPx(), 1.2.dp.toPx()),
                end = Offset(w - 22.dp.toPx(), 1.2.dp.toPx()),
                strokeWidth = 1.2.dp.toPx()
            )

            // Recessed left switch-bank tray
            val dialCenterX = w - 53.dp.toPx()
            val wellRight = (dialCenterX - 50.dp.toPx()).coerceAtLeast(w * 0.58f)
            val wellPad = 6.dp.toPx()
            drawRoundRect(
                color = Color(0x9A04060D),
                topLeft = Offset(wellPad, wellPad),
                size = Size(wellRight - wellPad, h - wellPad * 2f),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            )
            drawRoundRect(
                color = Color(0x286D82AD),
                topLeft = Offset(wellPad, wellPad),
                size = Size(wellRight - wellPad, h - wellPad * 2f),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = 0.8.dp.toPx())
            )

            // Recessed circular machined cradle surrounding the right 88 dp rotary handle
            val cradleR = 47.dp.toPx()
            val cradleCenter = Offset(dialCenterX, h * 0.5f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF03050A), Color(0xFF0B101D), Color(0xFF1D263A)),
                    center = cradleCenter,
                    radius = cradleR
                ),
                radius = cradleR,
                center = cradleCenter
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x55A4B7DC), Color(0x18192236), Color(0x38788DB8)),
                    start = Offset(cradleCenter.x - cradleR, cradleCenter.y - cradleR),
                    end = Offset(cradleCenter.x + cradleR, cradleCenter.y + cradleR)
                ),
                radius = cradleR,
                center = cradleCenter,
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Machined micro hex-socket rivets along left console frame
            val rivetPositions = listOf(
                Offset(11.dp.toPx(), 11.dp.toPx()),
                Offset(11.dp.toPx(), h - 11.dp.toPx())
            )
            rivetPositions.forEach { pos ->
                drawCircle(color = Color(0xFF283249), radius = 2.1.dp.toPx(), center = pos)
                drawCircle(color = Color(0xFF070A12), radius = 1.0.dp.toPx(), center = pos)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left Side: 2 ultra-clean compact rows of engraved metallic hardware switches (total height 88 dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(88.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Row 1: Instant Detent Presets — 左打 (50%) · ブッ (56%) · 天打 (70%) · 右打 (92%)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val selectPreset: (target: Float, matchesRightGuide: Boolean) -> Unit = { target, matchesGuide ->
                        if (rightShootGuided && matchesGuide) {
                            onPowerChange(target, true)
                            if (!isHoldLocked) {
                                onToggleHoldLock()
                            }
                        } else {
                            onPowerChange(target, isShooting || isHoldLocked)
                        }
                    }

                    DetentHardwareKey(
                        label = "左打",
                        detentPct = "50",
                        selected = clampedPower < 0.53f,
                        guided = leftShootWarning,
                        guidePulse = guidePulse,
                        accent = if (leftShootWarning) Color(0xFFFFB824) else themeAccent,
                        onClick = { selectPreset(0.50f, false) },
                        modifier = Modifier.weight(1f)
                    )
                    DetentHardwareKey(
                        label = if (isHanemono && rightShootGuided) "羽根" else "ブッ",
                        detentPct = if (isHanemono) "58" else "56",
                        selected = clampedPower >= 0.53f && clampedPower < 0.63f,
                        guided = isHanemono && rightShootGuided,
                        guidePulse = guidePulse,
                        accent = if (isHanemono && rightShootGuided) Color(0xFF3BE8B0) else themeAccent,
                        onClick = { selectPreset(bukkomiTarget, isHanemono) },
                        modifier = Modifier.weight(1f)
                    )
                    DetentHardwareKey(
                        label = "天打",
                        detentPct = "70",
                        selected = clampedPower >= 0.63f && clampedPower < 0.82f,
                        guided = false,
                        guidePulse = 0f,
                        accent = Color(0xFFFFC145),
                        onClick = { selectPreset(0.70f, false) },
                        modifier = Modifier.weight(1f)
                    )
                    DetentHardwareKey(
                        label = "右打",
                        detentPct = "92",
                        selected = clampedPower >= 0.82f,
                        guided = !isHanemono && rightShootGuided,
                        guidePulse = guidePulse,
                        accent = Color(0xFFFF365E),
                        onClick = { selectPreset(0.92f, !isHanemono) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Row 2: Mechanical Controls — 固定 (●発射中) · 単発 · 玉貸 · (激アツ in Practice mode)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val lockedFiring = isHoldLocked && isShooting
                    val latchAccent = if (isRightZoneActive && !isHanemono) Color(0xFFFF365E) else Color(0xFF2CE8A6)
                    MechanicalControlKey(
                        label = if (lockedFiring) "●発射中" else "固定",
                        active = lockedFiring,
                        accent = latchAccent,
                        showLed = !lockedFiring,
                        ledLit = isHoldLocked,
                        onClick = onToggleHoldLock,
                        modifier = Modifier.weight(if (isPracticeMode) 1.38f else 1.35f)
                    )
                    MechanicalControlKey(
                        label = "単発",
                        active = false,
                        accent = Color(0xFF45C9FF),
                        onClick = onSingleShot,
                        modifier = Modifier.weight(0.95f)
                    )
                    MechanicalControlKey(
                        label = "玉貸",
                        active = false,
                        accent = Color(0xFFFFD046),
                        onClick = onLendBalls,
                        modifier = Modifier.weight(0.95f)
                    )
                    if (isPracticeMode) {
                        MechanicalControlKey(
                            label = "激アツ",
                            active = false,
                            accent = Color(0xFFFF3666),
                            useDisplayFont = true,
                            onClick = onTriggerShowcase,
                            modifier = Modifier.weight(0.96f)
                        )
                    }
                }
            }

            // Right Side (Thumb Zone): 88 dp Sculpted 3D-Shaded Rotary Pachinko Handle Dial
            RotaryPachinkoHandleDial(
                power = clampedPower,
                isShooting = isShooting,
                isHoldLocked = isHoldLocked,
                rightShootGuided = rightShootGuided,
                leftShootWarning = leftShootWarning,
                isHanemono = isHanemono,
                guidePulse = guidePulse,
                themeAccent = themeAccent,
                themeSecondary = themeSecondary,
                onPowerChange = onPowerChange,
                isFeverActive = isFeverActive,
                modifier = Modifier.size(88.dp)
            )
        }
    }
}

@Composable
private fun DetentHardwareKey(
    label: String,
    detentPct: String,
    selected: Boolean,
    guided: Boolean,
    guidePulse: Float,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    val bgBrush = when {
        guided -> Brush.verticalGradient(
            listOf(
                accent.copy(alpha = 0.28f + 0.24f * guidePulse),
                Color(0xFF141A2C)
            )
        )
        selected -> Brush.verticalGradient(
            listOf(
                accent.copy(alpha = 0.30f),
                Color(0xFF121829)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color(0xFF20293E),
                Color(0xFF111626),
                Color(0xFF0A0E19)
            )
        )
    }
    val borderColor = when {
        guided -> Color(0xFFFFEA78).copy(alpha = 0.65f + 0.35f * guidePulse)
        selected -> accent
        else -> Color(0x4A7287B2)
    }

    Box(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .background(bgBrush)
            .border(width = if (selected || guided) 1.3.dp else 0.9.dp, color = borderColor, shape = shape)
            .clickable(onClick = onClick)
    ) {
        // Engraved metallic keycap specular top bevel + active bottom LED bar
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = Color(0x38FFFFFF),
                start = Offset(4.dp.toPx(), 1.dp.toPx()),
                end = Offset(size.width - 4.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            val barW = size.width * 0.56f
            val barH = 2.2.dp.toPx()
            val barColor = when {
                guided -> Color(0xFFFFEA78).copy(alpha = 0.65f + 0.35f * guidePulse)
                selected -> accent
                else -> Color(0xFF25314B)
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset((size.width - barW) * 0.5f, size.height - barH - 2.5.dp.toPx()),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 3.dp, bottom = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = if (selected || guided) Color.White else Color(0xFFD6E2F8),
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoUiFont,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "$detentPct%",
                color = when {
                    guided -> Color(0xFFFFEE96)
                    selected -> accent
                    else -> Color(0xFF7E92B8)
                },
                fontSize = 7.4.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun MechanicalControlKey(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLed: Boolean = false,
    ledLit: Boolean = false,
    useDisplayFont: Boolean = false
) {
    val shape = RoundedCornerShape(9.dp)
    val bgBrush = if (active) {
        Brush.verticalGradient(
            listOf(
                accent.copy(alpha = 0.42f),
                accent.copy(alpha = 0.18f),
                Color(0xFF0D1322)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color(0xFF1B2337),
                Color(0xFF101524),
                Color(0xFF090D17)
            )
        )
    }

    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(bgBrush)
            .border(
                width = if (active) 1.35.dp else 0.95.dp,
                color = if (active) accent else accent.copy(alpha = 0.46f),
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = Color(0x30FFFFFF),
                start = Offset(4.dp.toPx(), 1.dp.toPx()),
                end = Offset(size.width - 4.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 3.dp)
        ) {
            if (showLed) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (ledLit) accent else Color(0xFF3A4968))
                )
            }
            Text(
                text = label,
                color = if (active) Color.White else Color(0xFFEAF1FF),
                fontSize = if (label.length >= 4) 9.2.sp else if (label.length == 3) 9.2.sp else 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = if (useDisplayFont) PachinkoDisplayFont else PachinkoUiFont,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun RotaryPachinkoHandleDial(
    power: Float,
    isShooting: Boolean,
    isHoldLocked: Boolean,
    rightShootGuided: Boolean,
    leftShootWarning: Boolean,
    isHanemono: Boolean,
    guidePulse: Float,
    themeAccent: Color,
    themeSecondary: Color,
    onPowerChange: (power: Float, shooting: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isFeverActive: Boolean = false
) {
    val latestPower by rememberUpdatedState(power)
    val latestHoldLocked by rememberUpdatedState(isHoldLocked)
    val latestHanemono by rememberUpdatedState(isHanemono)
    val latestOnPowerChange by rememberUpdatedState(onPowerChange)

    val animatedPower by animateFloatAsState(
        targetValue = power.coerceIn(0.05f, 1f),
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 520f),
        label = "rotaryDialTorque"
    )

    val zoneColor = when {
        power >= 0.82f -> Color(0xFFFF365E)
        isHanemono && power >= 0.53f && power < 0.66f -> Color(0xFF3BE8B0)
        power >= 0.63f -> Color(0xFFFFC145)
        power >= 0.35f -> themeAccent
        else -> Color(0xFF42C8F5)
    }
    val zoneLabel = when {
        power >= 0.82f -> "右打"
        isHanemono && power >= 0.53f && power < 0.66f -> "羽根"
        power >= 0.63f -> "天打"
        power >= 0.53f -> "ブッ"
        power >= 0.35f -> "左打"
        else -> "弱打"
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val radius = size.width.coerceAtMost(size.height) * 0.5f
                    var rawPower = latestPower.coerceIn(0.05f, 1f)
                    var emittedPower = rawPower
                    var prevPos = down.position

                    // Immediate center tap/press or grip hold begins firing smoothly at current setting
                    latestOnPowerChange(emittedPower, true)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }

                        val currPos = change.position
                        val dx = currPos.x - prevPos.x
                        val dy = currPos.y - prevPos.y
                        if (abs(dx) > 0.25f || abs(dy) > 0.25f) {
                            change.consume()
                            val dist = hypot((currPos.x - cx).toDouble(), (currPos.y - cy).toDouble()).toFloat()

                            // Hybrid ergonomic single-thumb control:
                            // Rotary arc sweep on the upper/side rim, smooth horizontal/upward torque sweep over the center/lower grip
                            val deltaPower = if (dist > radius * 0.42f && currPos.y <= cy + radius * 0.25f) {
                                val prevAngle = atan2((prevPos.y - cy).toDouble(), (prevPos.x - cx).toDouble())
                                val currAngle = atan2((currPos.y - cy).toDouble(), (currPos.x - cx).toDouble())
                                var dRad = currAngle - prevAngle
                                while (dRad > PI) dRad -= 2.0 * PI
                                while (dRad < -PI) dRad += 2.0 * PI
                                val degDelta = (dRad * 180.0 / PI).toFloat()
                                val tangentialMove = abs(degDelta) * (PI / 180.0).toFloat() * dist
                                if (tangentialMove >= abs(dx) * 0.75f) {
                                    degDelta / 240f
                                } else {
                                    (dx - dy * 0.30f) / (size.width * 1.15f)
                                }
                            } else {
                                (dx - dy * 0.30f) / (size.width * 1.15f)
                            }

                            rawPower = (rawPower + deltaPower).coerceIn(0.05f, 1f)
                            emittedPower = applyGentleDetentSnap(rawPower, latestHanemono)
                            latestOnPowerChange(emittedPower, true)
                            prevPos = currPos
                        }
                    }

                    if (!latestHoldLocked) {
                        latestOnPowerChange(emittedPower, false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val minDim = size.minDimension
            val arcR = minDim * 0.455f
            val knobOuterR = minDim * 0.345f
            val knobInnerR = minDim * 0.255f
            val startAngle = 150f
            val sweepTotal = 240f
            val arcTopLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            val trackStroke = 5.4.dp.toPx()

            // 1. Directional Hardware Bezel Light Guide (rightShootGuided or leftShootWarning)
            if (rightShootGuided) {
                val segStartNorm = if (isHanemono) 0.50f else 0.84f
                val segSweepNorm = if (isHanemono) 0.16f else 0.16f
                val guideColor = if (isHanemono) Color(0xFF3BE8B0) else Color(0xFFFFD84A)
                val rimGlowR = arcR + 2.5.dp.toPx()
                drawArc(
                    color = guideColor.copy(alpha = 0.24f + 0.36f * guidePulse),
                    startAngle = startAngle + sweepTotal * segStartNorm,
                    sweepAngle = sweepTotal * segSweepNorm,
                    useCenter = false,
                    topLeft = Offset(cx - rimGlowR, cy - rimGlowR),
                    size = Size(rimGlowR * 2f, rimGlowR * 2f),
                    style = Stroke(width = 6.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0xFFFFF4B8).copy(alpha = 0.65f + 0.35f * guidePulse),
                    startAngle = startAngle + sweepTotal * segStartNorm,
                    sweepAngle = sweepTotal * segSweepNorm,
                    useCenter = false,
                    topLeft = Offset(cx - rimGlowR, cy - rimGlowR),
                    size = Size(rimGlowR * 2f, rimGlowR * 2f),
                    style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
                )
            } else if (leftShootWarning) {
                val rimGlowR = arcR + 2.5.dp.toPx()
                drawArc(
                    color = Color(0xFFFFA824).copy(alpha = 0.32f + 0.42f * guidePulse),
                    startAngle = startAngle + sweepTotal * 0.44f,
                    sweepAngle = sweepTotal * 0.16f,
                    useCenter = false,
                    topLeft = Offset(cx - rimGlowR, cy - rimGlowR),
                    size = Size(rimGlowR * 2f, rimGlowR * 2f),
                    style = Stroke(width = 6.0.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = Color(0xFFFFEE96).copy(alpha = 0.72f + 0.28f * guidePulse),
                    startAngle = startAngle + sweepTotal * 0.44f,
                    sweepAngle = sweepTotal * 0.16f,
                    useCenter = false,
                    topLeft = Offset(cx - rimGlowR, cy - rimGlowR),
                    size = Size(rimGlowR * 2f, rimGlowR * 2f),
                    style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 2. Recessed dark 240° LED torque track (+ outer prism-theme shimmer when fever or shooting)
            if (isFeverActive || isShooting) {
                val rimGlowR = arcR + 2.4.dp.toPx()
                val rimAlpha = if (isFeverActive) (0.28f + 0.34f * guidePulse) else (0.14f + 0.16f * guidePulse)
                rotate(degrees = startAngle, pivot = Offset(cx, cy)) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.00f to Color(0xFF36F5FF).copy(alpha = rimAlpha),
                            0.28f to themeAccent.copy(alpha = rimAlpha),
                            0.50f to Color(0xFFFFD84A).copy(alpha = rimAlpha),
                            0.72f to themeSecondary.copy(alpha = rimAlpha),
                            1.00f to Color(0xFFFF40C8).copy(alpha = rimAlpha),
                            center = Offset(cx, cy)
                        ),
                        startAngle = 0f,
                        sweepAngle = sweepTotal,
                        useCenter = false,
                        topLeft = Offset(cx - rimGlowR, cy - rimGlowR),
                        size = Size(rimGlowR * 2f, rimGlowR * 2f),
                        style = Stroke(width = if (isFeverActive) 3.4.dp.toPx() else 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            drawArc(
                color = Color(0xFF171F33),
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = trackStroke, cap = StrokeCap.Round)
            )

            // 3. Glowing 240° LED torque arc (Butt cap + explicit solid rounded endcaps -> zero gradient bleed)
            if (animatedPower > 0.01f) {
                val activeSweep = sweepTotal * animatedPower
                val capR = trackStroke * 0.5f

                if (isShooting) {
                    drawArc(
                        color = zoneColor.copy(alpha = 0.30f),
                        startAngle = startAngle,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = trackStroke + 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                rotate(degrees = startAngle, pivot = Offset(cx, cy)) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.00f to Color(0xFF39C6FF),
                            0.36f to themeAccent,
                            0.52f to themeSecondary,
                            0.67f to Color(0xFFFF365E),
                            1.00f to Color(0xFFFF365E),
                            center = Offset(cx, cy)
                        ),
                        startAngle = 0f,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = trackStroke, cap = StrokeCap.Butt)
                    )
                }

                val startRad = startAngle * (PI / 180.0)
                drawCircle(
                    color = Color(0xFF39C6FF),
                    radius = capR,
                    center = Offset(
                        cx + (cos(startRad) * arcR).toFloat(),
                        cy + (sin(startRad) * arcR).toFloat()
                    )
                )
                val endRad = (startAngle + activeSweep) * (PI / 180.0)
                drawCircle(
                    color = zoneColor,
                    radius = capR,
                    center = Offset(
                        cx + (cos(endRad) * arcR).toFloat(),
                        cy + (sin(endRad) * arcR).toFloat()
                    )
                )
            }

            // 4. Physical detent ticks at 左 50%, ブッ 56% (羽根 58%), 天 70%, 右 92%
            val detents = floatArrayOf(0.50f, if (isHanemono) 0.58f else 0.56f, 0.70f, 0.92f)
            detents.forEach { tick ->
                val deg = startAngle + sweepTotal * tick
                val rad = deg * (PI / 180.0)
                val nearDetent = abs(animatedPower - tick) < 0.028f
                val rIn = arcR - 4.8.dp.toPx()
                val rOut = arcR + 2.0.dp.toPx()
                val tickColor = when {
                    nearDetent && isFeverActive -> Color(0xFFFFF8C8)
                    nearDetent -> themeAccent.copy(alpha = 0.95f)
                    isFeverActive -> themeSecondary.copy(alpha = 0.72f + 0.24f * guidePulse)
                    else -> Color(0xB8DDE8FF)
                }
                drawLine(
                    color = tickColor,
                    start = Offset(cx + (cos(rad) * rIn).toFloat(), cy + (sin(rad) * rIn).toFloat()),
                    end = Offset(cx + (cos(rad) * rOut).toFloat(), cy + (sin(rad) * rOut).toFloat()),
                    strokeWidth = if (nearDetent) 2.3.dp.toPx() else 1.25.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 5. Physical drop shadow under sculpted rotary knob
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xCC000000), Color.Transparent),
                    center = Offset(cx, cy + 2.5.dp.toPx()),
                    radius = knobOuterR + 4.dp.toPx()
                ),
                radius = knobOuterR + 4.dp.toPx(),
                center = Offset(cx, cy + 2.5.dp.toPx())
            )

            // 6. Dark knurled metallic grip ring (rotates with handle angle)
            val dialRotationDeg = (startAngle - 270f) + animatedPower * sweepTotal // 0.50 -> 0 deg (12 o'clock)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF424E69), Color(0xFF151B2A), Color(0xFF2E384F)),
                    start = Offset(cx - knobOuterR, cy - knobOuterR),
                    end = Offset(cx + knobOuterR, cy + knobOuterR)
                ),
                radius = knobOuterR,
                center = Offset(cx, cy)
            )

            rotate(degrees = dialRotationDeg, pivot = Offset(cx, cy)) {
                // 24 machined dark/specular knurled flutes around outer grip ring
                for (k in 0 until 24) {
                    val a = (k * 15.0) * (PI / 180.0)
                    val r0 = knobInnerR + 1.5.dp.toPx()
                    val r1 = knobOuterR - 0.8.dp.toPx()
                    drawLine(
                        color = if (k % 2 == 0) Color(0x70DCE8FF) else Color(0xAA070A12),
                        start = Offset(cx + (cos(a) * r0).toFloat(), cy + (sin(a) * r0).toFloat()),
                        end = Offset(cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Sculpted tapered machined-chrome spoke indicator pointing straight along dial angle
                val spokePath = Path().apply {
                    moveTo(cx - 2.6.dp.toPx(), cy - knobInnerR + 1.5.dp.toPx())
                    lineTo(cx - 1.5.dp.toPx(), cy - knobOuterR + 0.6.dp.toPx())
                    lineTo(cx + 1.5.dp.toPx(), cy - knobOuterR + 0.6.dp.toPx())
                    lineTo(cx + 2.6.dp.toPx(), cy - knobInnerR + 1.5.dp.toPx())
                    close()
                }
                drawPath(
                    path = spokePath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFF8C9BB8), Color(0xFFF5F8FF), Color(0xFF6B7996)),
                        startX = cx - 3.dp.toPx(),
                        endX = cx + 3.dp.toPx()
                    )
                )
                // Glowing LED torque pip embedded in chrome spoke tip
                drawCircle(
                    color = if (isShooting) zoneColor else Color(0xFFEAF2FF),
                    radius = 2.0.dp.toPx(),
                    center = Offset(cx, cy - knobOuterR + 3.4.dp.toPx())
                )
            }

            // 7. Fixed environment-lit chamfered brushed-chrome bezel ring
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0x99F0F6FF), Color(0x30364460), Color(0x668EA5CC)),
                    start = Offset(cx - knobOuterR, cy - knobOuterR),
                    end = Offset(cx + knobOuterR, cy + knobOuterR)
                ),
                radius = knobOuterR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.3.dp.toPx())
            )

            // 8. Recessed obsidian center dish + capacitive touch fire ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1F273B), Color(0xFF0C101C), Color(0xFF06080F)),
                    center = Offset(cx - knobInnerR * 0.25f, cy - knobInnerR * 0.28f),
                    radius = knobInnerR * 1.35f
                ),
                radius = knobInnerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = if (isShooting) zoneColor else Color(0x668298C2),
                radius = knobInnerR,
                center = Offset(cx, cy),
                style = Stroke(width = if (isShooting) 1.8.dp.toPx() else 1.0.dp.toPx())
            )
        }

        // High-contrast crisp center torque readout inside recessed obsidian dish
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${(power * 100f).roundToInt()}%",
                color = Color(0xFFF7FAFF),
                fontSize = 12.5.sp,
                lineHeight = 13.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1,
                softWrap = false
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(if (isShooting) zoneColor else Color(0xFF475776))
                )
                Text(
                    text = zoneLabel,
                    color = zoneColor,
                    fontSize = 8.0.sp,
                    lineHeight = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoUiFont,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun applyGentleDetentSnap(rawPower: Float, isHanemono: Boolean): Float {
    val detents = floatArrayOf(0.50f, if (isHanemono) 0.58f else 0.56f, 0.70f, 0.92f)
    val lockRadius = 0.014f
    val blendRadius = 0.026f
    for (detent in detents) {
        val diff = rawPower - detent
        val dist = abs(diff)
        if (dist <= lockRadius) {
            return detent
        }
        if (dist < blendRadius) {
            val t = (dist - lockRadius) / (blendRadius - lockRadius)
            val smoothT = t * t * (3f - 2f * t)
            return detent + diff * smoothT
        }
    }
    return rawPower
}

/**
 * Tactile stepless rotary pachinko touch handle (0%..100%).
 * Supports dragging horizontally/rotationally around the dial to finely tune spring strength
 * across チョロ打ち / ブッコミ / 天打ち / 右打ち zones, with real-time glowing power arc.
 */
@Composable
fun SteplessPachinkoHandle(
    power: Float,
    isShooting: Boolean,
    isHoldLocked: Boolean,
    onPowerChange: (power: Float, shooting: Boolean) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 114.dp,
    highlightRightShoot: Boolean = false
) {
    val animatedPower by animateFloatAsState(
        targetValue = power.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "handlePower"
    )

    val zoneLabel = when {
        power < 0.12f -> "IDLE"
        power < 0.38f -> "チョロ"
        power < 0.62f -> "ブッコミ"
        power < 0.80f -> "天打ち"
        else -> "右打ち"
    }
    val zoneColor = when {
        power < 0.12f -> Color(0xFF6B7A99)
        power < 0.38f -> Color(0xFF42C8F5)
        power < 0.62f -> Color(0xFF3BE8B0)
        power < 0.80f -> Color(0xFFFFC145)
        else -> Color(0xFFFF466E)
    }

    Box(
        modifier = modifier
            .size(diameter)
            .pointerInput(isHoldLocked) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val p = offsetToHandlePower(offset, size.width.toFloat(), size.height.toFloat())
                        onPowerChange(p, true)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val p = offsetToHandlePower(change.position, size.width.toFloat(), size.height.toFloat())
                        onPowerChange(p, true)
                    },
                    onDragEnd = {
                        if (!isHoldLocked) onRelease()
                    },
                    onDragCancel = {
                        if (!isHoldLocked) onRelease()
                    }
                )
            }
            .pointerInput(isHoldLocked) {
                detectTapGestures(
                    onPress = { offset ->
                        val p = offsetToHandlePower(offset, size.width.toFloat(), size.height.toFloat())
                        onPowerChange(p, true)
                        tryAwaitRelease()
                        if (!isHoldLocked) onRelease()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(diameter)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = size.minDimension * 0.46f
            val knobR = size.minDimension * 0.34f
            val startAngle = 135f
            val sweepTotal = 270f

            // Right-shoot pulsing perimeter cue during BONUS/RUSH so beginners know when to turn right!
            if (highlightRightShoot) {
                drawArc(
                    color = Color(0xCCFFD24A),
                    startAngle = 315f,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = Offset(cx - outerR - 4f, cy - outerR - 4f),
                    size = Size((outerR + 4f) * 2f, (outerR + 4f) * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Outer recessed metallic housing
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1A2236), Color(0xFF0A0E18)),
                    center = Offset(cx, cy),
                    radius = outerR + 6f
                ),
                radius = outerR + 4f,
                center = Offset(cx, cy)
            )

            // Track background arc
            val arcTopLeft = Offset(cx - outerR, cy - outerR)
            val arcSize = Size(outerR * 2f, outerR * 2f)
            drawArc(
                color = Color(0xFF232E47),
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
            )

            // Active glowing power arc (Butt cap + explicit solid round endcaps -> zero gradient color bleed!)
            if (animatedPower > 0.01f) {
                val strokePx = 7.dp.toPx()
                val capR = strokePx * 0.5f
                val activeSweep = sweepTotal * animatedPower
                rotate(degrees = startAngle, pivot = Offset(cx, cy)) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color(0xFF39C6FF),
                            0.38f to Color(0xFF3AE8B0),
                            0.56f to Color(0xFFFFC145),
                            0.76f to Color(0xFFFF3A68),
                            1.0f to Color(0xFFFF3A68),
                            center = Offset(cx, cy)
                        ),
                        startAngle = 0f,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                }
                // Crisp solid start cap at 135 deg
                val startRad = startAngle * (PI / 180.0)
                drawCircle(
                    color = Color(0xFF39C6FF),
                    radius = capR,
                    center = Offset(cx + (cos(startRad) * outerR).toFloat(), cy + (sin(startRad) * outerR).toFloat())
                )
                // Crisp solid active tip cap matching current zone color
                val endRad = (startAngle + activeSweep) * (PI / 180.0)
                drawCircle(
                    color = zoneColor,
                    radius = capR,
                    center = Offset(cx + (cos(endRad) * outerR).toFloat(), cy + (sin(endRad) * outerR).toFloat())
                )
            }

            // Zone calibration ticks along perimeter (25%, 50%, 72%, 90%)
            for (tick in listOf(0.25f, 0.50f, 0.72f, 0.90f)) {
                val deg = startAngle + sweepTotal * tick
                val rad = deg * (PI / 180.0)
                val r0 = outerR - 8f
                val r1 = outerR + 2f
                drawLine(
                    color = Color(0xAAFFFFFF),
                    start = Offset(cx + (cos(rad) * r0).toFloat(), cy + (sin(rad) * r0).toFloat()),
                    end = Offset(cx + (cos(rad) * r1).toFloat(), cy + (sin(rad) * r1).toFloat()),
                    strokeWidth = 2f
                )
            }

            // Machined brushed-chrome rotary handle cap with knurled notches
            val dialAngleDeg = -135f + animatedPower * 270f
            rotate(degrees = dialAngleDeg, pivot = Offset(cx, cy)) {
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF424D66), Color(0xFF171D2D), Color(0xFF35405A)),
                        start = Offset(cx - knobR, cy - knobR),
                        end = Offset(cx + knobR, cy + knobR)
                    ),
                    radius = knobR,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = if (isShooting) zoneColor else Color(0xFF5A6887),
                    radius = knobR,
                    center = Offset(cx, cy),
                    style = Stroke(width = if (isShooting) 2.2.dp.toPx() else 1.2.dp.toPx())
                )

                // Tactile knurl ticks around knob rim
                for (k in 0 until 18) {
                    val a = (k * 20.0) * PI / 180.0
                    drawLine(
                        color = Color(0x55DCE8FF),
                        start = Offset(cx + (cos(a) * (knobR - 6f)).toFloat(), cy + (sin(a) * (knobR - 6f)).toFloat()),
                        end = Offset(cx + (cos(a) * (knobR - 1f)).toFloat(), cy + (sin(a) * (knobR - 1f)).toFloat()),
                        strokeWidth = 1.6f
                    )
                }

                // Luminous indicator notch at top of rotated handle
                drawLine(
                    color = if (isShooting) zoneColor else Color(0xFFD8E4FF),
                    start = Offset(cx, cy - knobR + 3f),
                    end = Offset(cx, cy - knobR + 15f),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${(power * 100).toInt()}%",
                color = Color(0xFFF5F8FF),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont
            )
            Text(
                text = zoneLabel,
                color = zoneColor,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoImpactFont
            )
        }
    }
}

private fun offsetToHandlePower(offset: Offset, width: Float, height: Float): Float {
    val dx = offset.x - width * 0.5f
    val dy = offset.y - height * 0.5f
    // Convert polar angle where 135 deg (bottom-left) = 0.0 and 45 deg (bottom-right, clockwise 270 deg) = 1.0
    var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
    if (deg < 0f) deg += 360f
    var rel = deg - 135f
    if (rel < 0f) rel += 360f
    return when {
        rel <= 270f -> (rel / 270f).coerceIn(0.05f, 1f)
        rel > 315f -> 0.05f
        else -> 1f
    }
}
