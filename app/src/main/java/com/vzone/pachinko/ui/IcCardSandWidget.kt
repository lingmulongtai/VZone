package com.vzone.pachinko.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Authentic Japanese Pachinko Parlor IC Card / Cash Sand Unit ("CRユニット · スマートICサンド"):
 * - Dark brushed-gunmetal parlor sand chassis with illuminated IC card reader slot
 * - Crisp bill acceptor buttons: ¥1,000 / ¥5,000 / ¥10,000 via [onInsertBill]
 *   and hyper-inflation bills ¥1億 ("100000000") / ¥1兆 ("1000000000000") / ¥1京 ("10000000000000000") via [onInsertHugeBill]
 * - Giant 24K gold "玉貸し (LEND)" physical button
 * - Unlimited Zimbabwe / inflation credit scale pills
 * - Settlement receipt card upon IC card eject
 */
@Composable
fun IcCardSandSheet(
    cardInserted: Boolean,
    cardBalanceText: String,
    totalInvestedText: String,
    currentBallsText: String,
    scaleModeLabel: String,
    scaleModes: List<Pair<String, String>>,
    selectedScaleIndex: Int,
    lastReceipt: String?,
    onToggleCard: () -> Unit,
    onInsertBill: (Long) -> Unit,
    onInsertHugeBill: (String) -> Unit,
    onLendBalls: () -> Unit,
    onSelectScale: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "icSandUnit")
    val slotPulse by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (cardInserted) 1400 else 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "slotLedPulse"
    )

    val slotLedColor = if (cardInserted) Color(0xFF34F5A4) else Color(0xFFFFB028)
    val housingBorder = if (cardInserted) {
        listOf(Color(0xFF42F5AE), Color(0xFFFFD458), Color(0xFF42F5AE))
    } else {
        listOf(Color(0xFFFFB028), Color(0xFFFF466E), Color(0xFFFFB028))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFA161C2B), Color(0xFC0A0E18), Color(0xFA111624))
                )
            )
            .border(1.4.dp, Brush.horizontalGradient(housingBorder), RoundedCornerShape(16.dp))
    ) {
        // Metallic Parlor Sand Top Status Rail
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(Brush.horizontalGradient(housingBorder))
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Header: Sand Chassis Title + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "ICカード・現金サンドユニット",
                        color = Color(0xFFFFDF66),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoDisplayFont
                    )
                    Text(
                        text = "CR-SAND · 貸玉レート: $scaleModeLabel",
                        color = Color(0xFF93AFDB),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }
                Text(
                    text = "閉じる ✕",
                    color = Color(0xFFD0DFF7),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x40283856))
                        .border(0.8.dp, Color(0x557593C7), RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }

            // 1. Illuminated Metallic IC Card Reader Bay
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF1D2538), Color(0xFF0E1320))
                        )
                    )
                    .border(
                        1.2.dp,
                        slotLedColor.copy(alpha = 0.55f + 0.35f * slotPulse),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Physical recessed card slit with live LED bezel + metallic card edge when inserted
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    // Machined dark steel bezel plate
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(Color(0xFF2D374E), Color(0xFF090D16))),
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    // Recessed black card throat slit
                    val slitInset = 12.dp.toPx()
                    val slitH = 5.dp.toPx()
                    val slitY = (h - slitH) * 0.5f
                    drawRoundRect(
                        color = Color(0xFF030408),
                        topLeft = Offset(slitInset, slitY),
                        size = Size(w - slitInset * 2f, slitH),
                        cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                    )
                    // Illuminated LED guide bar along slit
                    drawRoundRect(
                        color = slotLedColor.copy(alpha = 0.35f + 0.60f * slotPulse),
                        topLeft = Offset(slitInset + 4.dp.toPx(), slitY + 1.dp.toPx()),
                        size = Size((w - slitInset * 2f) - 8.dp.toPx(), slitH - 2.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                    // Gold IC chip shimmer peeking inside slit when inserted
                    if (cardInserted) {
                        val chipW = 34.dp.toPx()
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                listOf(Color(0xFFB88418), Color(0xFFFFF0A8), Color(0xFFE09F1F))
                            ),
                            topLeft = Offset(w * 0.5f - chipW * 0.5f, slitY + 0.5.dp.toPx()),
                            size = Size(chipW, slitH - 1.dp.toPx()),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(slotLedColor.copy(alpha = 0.55f + 0.45f * slotPulse))
                        )
                        Text(
                            text = if (cardInserted) "IC CARD INSERTED" else "ICカード未挿入",
                            color = if (cardInserted) Color(0xFF56FFB8) else Color(0xFFFFC95C),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = if (cardInserted) PachinkoDisplayFont else PachinkoImpactFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (cardInserted) {
                                    Brush.horizontalGradient(listOf(Color(0xFF421422), Color(0xFF6B182E)))
                                } else {
                                    Brush.horizontalGradient(listOf(Color(0xFF0A4D36), Color(0xFF128056)))
                                }
                            )
                            .border(
                                1.1.dp,
                                if (cardInserted) Color(0xFFFF5E84) else Color(0xFF48FFB8),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(onClick = onToggleCard)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (cardInserted) "ICカード返却" else "ICカード挿入",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoUiFont
                        )
                    }
                }

                // Digital Sand LED Telemetry Readouts (IC残高 / 総投資 / 現在持玉)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF04070F))
                        .border(0.9.dp, Color(0x446883B8), RoundedCornerShape(9.dp))
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SandDigitalMetric(
                        label = "IC残高",
                        value = cardBalanceText,
                        valueColor = if (cardInserted) Color(0xFF4BFFB3) else Color(0xFF7B8CA8),
                        modifier = Modifier.weight(1f)
                    )
                    SandDigitalMetric(
                        label = "総投資",
                        value = totalInvestedText,
                        valueColor = Color(0xFFFF7A8A),
                        modifier = Modifier.weight(1f)
                    )
                    SandDigitalMetric(
                        label = "現在持玉",
                        value = currentBallsText,
                        valueColor = Color(0xFFFFE566),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 2. Giant Blazing Gold 玉貸し (LEND) Physical Push Button
            val lendGrad = if (cardInserted) {
                listOf(Color(0xFFFFE566), Color(0xFFFFAE14), Color(0xFFE06200))
            } else {
                listOf(Color(0xFF3E475C), Color(0xFF232A3B), Color(0xFF171D2B))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.verticalGradient(lendGrad))
                    .border(
                        1.8.dp,
                        if (cardInserted) Color(0xFFFFF6B8) else Color(0x557A8EB3),
                        RoundedCornerShape(13.dp)
                    )
                    .clickable(enabled = cardInserted, onClick = onLendBalls)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "玉貸し (LEND)",
                            color = if (cardInserted) Color(0xFF280B00) else Color(0xFF8FA0BD),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoImpactFont,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = if (cardInserted) "ワンタップで即座に上皿へ払出し" else "先にICカードを挿入してください",
                            color = if (cardInserted) Color(0xFF5A1D00) else Color(0xFF6B7B99),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (cardInserted) Color(0xCC240B00) else Color(0x55121826))
                            .border(
                                1.dp,
                                if (cardInserted) Color(0xFFFFF099) else Color(0x446B7D9E),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = scaleModeLabel,
                            color = if (cardInserted) Color(0xFFFFE566) else Color(0xFF8FA0BD),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont
                        )
                    }
                }
            }

            // 3. Bill Acceptor Section (紙幣投入口: Standard JPY + Hyper-Inflation Bills)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "紙幣投入 · BILL ACCEPTOR",
                        color = Color(0xFFA8C0E8),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                    Text(
                        text = "通常紙幣 / 超インフレ紙幣",
                        color = Color(0xFFFFC95C),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }

                // Standard bills: ¥1,000 / ¥5,000 / ¥10,000
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SandBillButton(
                        label = "¥1,000",
                        sub = "千円札",
                        accent = Color(0xFF3BE8B0),
                        modifier = Modifier.weight(1f),
                        onClick = { onInsertBill(1_000L) }
                    )
                    SandBillButton(
                        label = "¥5,000",
                        sub = "五千円札",
                        accent = Color(0xFF45D2FF),
                        modifier = Modifier.weight(1f),
                        onClick = { onInsertBill(5_000L) }
                    )
                    SandBillButton(
                        label = "¥10,000",
                        sub = "一万円札",
                        accent = Color(0xFFFFD046),
                        modifier = Modifier.weight(1f),
                        onClick = { onInsertBill(10_000L) }
                    )
                }

                // Hyper-inflation bills: ¥1億 / ¥1兆 / ¥1京
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SandBillButton(
                        label = "¥1億",
                        sub = "10⁸円札",
                        accent = Color(0xFFFF8A2B),
                        isHyper = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onInsertHugeBill("100000000") }
                    )
                    SandBillButton(
                        label = "¥1兆",
                        sub = "10¹²円札",
                        accent = Color(0xFFFF3666),
                        isHyper = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onInsertHugeBill("1000000000000") }
                    )
                    SandBillButton(
                        label = "¥1京",
                        sub = "10¹⁶円札",
                        accent = Color(0xFFD25CFF),
                        isHyper = true,
                        modifier = Modifier.weight(1f),
                        onClick = { onInsertHugeBill("10000000000000000") }
                    )
                }
            }

            // 4. Zimbabwe / Inflation Credit Scale Pills
            if (scaleModes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "インフレ倍率 · ZIMBABWE SCALE",
                        color = Color(0xFFA8C0E8),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                    scaleModes.withIndex().toList().chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            rowItems.forEach { (idx, pair) ->
                                val (title, desc) = pair
                                val selected = idx == selectedScaleIndex
                                val isZimbabwe = title.contains("∞") || title.contains("ジンバブエ")
                                val pillAccent = when {
                                    isZimbabwe -> Color(0xFFFF3A76)
                                    idx >= 3 -> Color(0xFFFFAE24)
                                    idx >= 1 -> Color(0xFF45D8FF)
                                    else -> Color(0xFF3BE8B0)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            when {
                                                selected && isZimbabwe -> Brush.horizontalGradient(
                                                    listOf(Color(0x55FF2466), Color(0x55FFB800), Color(0x55B838FF))
                                                )
                                                selected -> Brush.horizontalGradient(
                                                    listOf(pillAccent.copy(alpha = 0.34f), pillAccent.copy(alpha = 0.18f))
                                                )
                                                else -> Brush.horizontalGradient(
                                                    listOf(Color(0xFF101729), Color(0xFF0C1220))
                                                )
                                            }
                                        )
                                        .border(
                                            width = if (selected) 1.4.dp else 0.9.dp,
                                            color = if (selected) pillAccent else Color(0x3C6B82B0),
                                            shape = RoundedCornerShape(9.dp)
                                        )
                                        .clickable { onSelectScale(idx) }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = title,
                                        color = if (selected) Color.White else Color(0xFFD2E0F7),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = if (isZimbabwe) PachinkoImpactFont else PachinkoDisplayFont,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (desc.isNotBlank()) {
                                        Text(
                                            text = desc,
                                            color = if (selected) Color(0xFFFFEA8A) else Color(0xFF839AC2),
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = PachinkoUiFont,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. IC Card Eject Settlement Receipt Ticket
            AnimatedVisibility(visible = !lastReceipt.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1C202E), Color(0xFF111521))
                            )
                        )
                        .border(1.dp, Color(0x88FFD046), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ICカード返却 · 精算レシート",
                            color = Color(0xFFFFDF66),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x3334F5A4))
                                .border(0.8.dp, Color(0xFF34F5A4), RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "精算済",
                                color = Color(0xFF66FFC4),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoUiFont
                            )
                        }
                    }
                    Text(
                        text = lastReceipt.orEmpty(),
                        color = Color(0xFFE5EEFF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SandDigitalMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val compactSize = when {
        value.length >= 11 -> 10.sp
        value.length >= 8 -> 11.5.sp
        else -> 13.sp
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = label,
            color = Color(0xFF8AA4CF),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont,
            maxLines = 1
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = compactSize,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoDisplayFont,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SandBillButton(
    label: String,
    sub: String,
    accent: Color,
    isHyper: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (isHyper) {
                    Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color(0xFF150A1C)))
                } else {
                    Brush.verticalGradient(listOf(accent.copy(alpha = 0.20f), Color(0xFF0D1526)))
                }
            )
            .border(
                width = if (isHyper) 1.2.dp else 1.dp,
                color = accent.copy(alpha = if (isHyper) 0.88f else 0.72f),
                shape = RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = label,
            color = if (isHyper) Color(0xFFFFF2B8) else Color.White,
            fontSize = if (isHyper) 12.sp else 11.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoDisplayFont,
            maxLines = 1
        )
        Text(
            text = sub,
            color = accent,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont,
            maxLines = 1
        )
    }
}
