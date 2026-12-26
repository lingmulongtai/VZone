package com.vzone.pachinko.ui

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.game.GameCustomSettings
import com.vzone.pachinko.game.MachineSpecMode

/**
 * Physical sculpted 3D crimson "先バレ宝珠ランプ" (Po-kyuin Orb) mounted on the lower-left cabinet deck.
 * Glows deep ruby glass at rest and detonates blinding crimson with shockwave rings on 先バレ!
 */
@Composable
fun SakiBareOrbLamp(
    flashIntensity: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp
) {
    val inf = rememberInfiniteTransition(label = "orbPulse")
    val idlePulse by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idleRuby"
    )
    val hot = flashIntensity.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .size(size)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val cx = this.size.width * 0.5f
            val cy = this.size.height * 0.5f
            val outerR = this.size.minDimension * 0.45f
            val domeR = outerR * 0.78f

            // Shockwave flare ring on 先バレ!
            if (hot > 0.03f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFF1840).copy(alpha = hot * 0.85f),
                            Color(0xFFFF6E24).copy(alpha = hot * 0.45f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = outerR * (1.2f + (1f - hot) * 0.65f)
                    ),
                    radius = outerR * 1.45f,
                    center = Offset(cx, cy)
                )
            }

            // Brushed chrome & gold housing bezel
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF475068), Color(0xFF131826), Color(0xFF6B532A)),
                    start = Offset(cx - outerR, cy - outerR),
                    end = Offset(cx + outerR, cy + outerR)
                ),
                radius = outerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = if (hot > 0.1f) Color(0xFFFF466E) else Color(0x88CFA355),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.8.dp.toPx())
            )

            // 3D faceted crimson jewel dome
            val coreColor = when {
                !enabled -> Color(0xFF333B4D)
                hot > 0.08f -> Color(0xFFFFF0C8)
                else -> Color(0xFFFF3A60).copy(alpha = 0.55f + 0.35f * idlePulse)
            }
            val midColor = when {
                !enabled -> Color(0xFF1A1F2B)
                hot > 0.08f -> Color(0xFFFF143A)
                else -> Color(0xFF8C0B26)
            }
            val rimColor = if (!enabled) Color(0xFF0C1018) else Color(0xFF2E0410)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColor, midColor, rimColor),
                    center = Offset(cx - domeR * 0.24f, cy - domeR * 0.26f),
                    radius = domeR * 1.25f
                ),
                radius = domeR,
                center = Offset(cx, cy)
            )

            // Crisp specular glass dome highlight arc
            drawArc(
                color = Color.White.copy(alpha = if (hot > 0.1f) 0.92f else 0.45f),
                startAngle = 210f,
                sweepAngle = 78f,
                useCenter = false,
                topLeft = Offset(cx - domeR * 0.72f, cy - domeR * 0.72f),
                size = Size(domeR * 1.44f, domeR * 1.44f),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (hot > 0.15f) "鳴!!" else "先バレ",
                color = if (hot > 0.15f) Color.White else if (enabled) Color(0xFFFFC5D0) else Color(0xFF7B88A3),
                fontSize = if (hot > 0.15f) 13.sp else 9.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoImpactFont
            )
            Text(
                text = if (enabled) "ON" else "OFF",
                color = if (enabled) Color(0xFFFF7A94) else Color(0xFF5D6982),
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoDisplayFont
            )
        }
    }
}

/**
 * Physical sculpted 3D Cabinet PUSH Button ("V-CONTROLLER").
 * Rests as a dark machined chrome dome; during PUSH_CLIMAX erupts blazing crimson-gold
 * with a live countdown arc so the player physically slams it to drop the Giant 3D Gimmick!
 */
@Composable
fun GiantCabinetPushButton(
    active: Boolean,
    countdown: Float,
    isFever: Boolean,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 84.dp
) {
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else if (active) 1.08f else 1.0f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 540f),
        label = "pushScale"
    )
    val inf = rememberInfiniteTransition(label = "pushGlow")
    val strobe by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(220, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pushStrobe"
    )

    Box(
        modifier = modifier
            .size(diameter)
            .pointerInput(active) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPress()
                        tryAwaitRelease()
                        pressed = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(diameter)) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val baseR = size.minDimension * 0.44f * pressScale
            val capR = baseR * 0.78f

            // Blazing radial aura when PUSH_CLIMAX is active!
            if (active || isFever) {
                val glowColor = if (active) Color(0xFFFF1A46) else Color(0xFFFFC13B)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = if (active) 0.78f * strobe else 0.35f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.56f
                    ),
                    radius = size.minDimension * 0.56f,
                    center = Offset(cx, cy)
                )
            }

            // Heavy chamfered metallic ring housing
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF545E78), Color(0xFF141926), Color(0xFF3A435B)),
                    start = Offset(cx - baseR, cy - baseR),
                    end = Offset(cx + baseR, cy + baseR)
                ),
                radius = baseR,
                center = Offset(cx, cy)
            )

            // Countdown arc ring around PUSH housing during PUSH_CLIMAX
            if (active && countdown > 0f) {
                val r = baseR + 2f
                drawArc(
                    color = Color(0xFFFFE566),
                    startAngle = -90f,
                    sweepAngle = 360f * countdown.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Translucent dome button cap
            val domeColors = when {
                active -> listOf(Color(0xFFFFF5B8), Color(0xFFFF2448), Color(0xFF78001A))
                isFever -> listOf(Color(0xFFFFF2B0), Color(0xFFFFA814), Color(0xFF6B3200))
                else -> listOf(Color(0xFF475470), Color(0xFF1E2538), Color(0xFF0D111C))
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = domeColors,
                    center = Offset(cx - capR * 0.18f, cy - capR * 0.24f),
                    radius = capR * 1.25f
                ),
                radius = capR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = if (active) Color(0xFFFFE47A) else Color(0x6696B2E3),
                radius = capR,
                center = Offset(cx, cy),
                style = Stroke(width = if (active) 2.2.dp.toPx() else 1.2.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "PUSH",
                color = if (active || isFever) Color.White else Color(0xFFB5C4E0),
                fontSize = if (active) 15.sp else 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                letterSpacing = 0.8.sp
            )
            Text(
                text = if (active) "激押し!!" else if (isFever) "RUSH" else "V-CTRL",
                color = if (active) Color(0xFFFFEB85) else if (isFever) Color(0xFFFFDF73) else Color(0xFF6C7E9E),
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = if (active) PachinkoImpactFont else PachinkoDisplayFont
            )
        }
    }
}

/**
 * Real-machine Spec & Custom Settings sheet (Practice 1/18 vs Authentic 1/349.9, 先バレ, 落ちブル + beginner guide).
 */
@Composable
fun MachineCustomSheet(
    settings: GameCustomSettings,
    onUpdate: (GameCustomSettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF2080D1B))
            .border(1.2.dp, Color(0x66FF466E), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "機種カスタム · 練習ガイド",
                    color = Color(0xFFFF7A98),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = "e Re:鬼がかりスタイル · 実戦練習対応",
                    color = Color(0xFF93A8CE),
                    fontSize = 10.sp,
                    fontFamily = PachinkoUiFont
                )
            }
            Text(
                text = "閉じる ✕",
                color = Color(0xFFBBD0F0),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x332B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        // Spec mode selector: Practice 1/18 vs Authentic 1/349.9
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MachineSpecMode.entries.forEach { mode ->
                val selected = settings.specMode == mode
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) Color(0x38FF335C) else Color(0xFF101729))
                        .border(
                            1.2.dp,
                            if (selected) Color(0xFFFF466E) else Color(0x33657CA6),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onUpdate(settings.copy(specMode = mode)) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) Color(0xFFFFD866) else Color(0xFFD5E1F7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PachinkoUiFont
                    )
                    Text(
                        text = "確率 ${mode.denomDesc}",
                        color = if (selected) Color(0xFFFF96AC) else Color(0xFF8CA0C4),
                        fontSize = 10.sp,
                        fontFamily = PachinkoDisplayFont
                    )
                }
            }
        }

        // Custom toggles: 先バレ & 落ちブル
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CustomToggleChip(
                label = "先バレ (ポキューン!)",
                enabled = settings.sakiBareEnabled,
                accent = Color(0xFFFF365E),
                onClick = { onUpdate(settings.copy(sakiBareEnabled = !settings.sakiBareEnabled)) },
                modifier = Modifier.weight(1f)
            )
            CustomToggleChip(
                label = "落ちブル (激震バイブ)",
                enabled = settings.ochiburuEnabled,
                accent = Color(0xFFFFC847),
                onClick = { onUpdate(settings.copy(ochiburuEnabled = !settings.ochiburuEnabled)) },
                modifier = Modifier.weight(1f)
            )
        }

        // Beginner's 3-step modern pachinko practice guide
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0C1222))
                .border(1.dp, Color(0x286284C4), RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "実機パチンコの基本手順（3ステップ）",
                color = Color(0xFF6FE4FF),
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = PachinkoDisplayFont
            )
            Text(
                text = "① 通常時：左打ち「ブッコミ (50%)」で中央下のヘソを狙う",
                color = Color(0xFFD0DCF2),
                fontSize = 10.sp,
                fontFamily = PachinkoUiFont
            )
            Text(
                text = "② 演出中：先バレ「ポキューン!!」→ 擬似連 → SP リーチで「PUSH」を連打/一撃！",
                color = Color(0xFFD0DCF2),
                fontSize = 10.sp,
                fontFamily = PachinkoUiFont
            )
            Text(
                text = "③ 大当り・RUSH中：「右打ち (92%)」に回して右下アタッカー＆3穴クルーン V を狙う！",
                color = Color(0xFFFFD866),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont
            )
        }
    }
}

@Composable
private fun CustomToggleChip(
    label: String,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) accent.copy(alpha = 0.22f) else Color(0xFF101729))
            .border(1.dp, if (enabled) accent else Color(0x33657CA6), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0xFF93A6C8),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont
        )
        Text(
            text = if (enabled) "ON" else "OFF",
            color = if (enabled) accent else Color(0xFF647594),
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = PachinkoDisplayFont
        )
    }
}
