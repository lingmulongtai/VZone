package com.vzone.pachinko.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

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
