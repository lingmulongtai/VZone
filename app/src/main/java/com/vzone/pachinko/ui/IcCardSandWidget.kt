package com.vzone.pachinko.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hyper-realistic Japanese Parlor Smart Sand Hardware Console ("V-ZONE SMART SAND · 台間ユニット"):
 * - Brushed dark gunmetal steel sand chassis with chamfered vertical mounting rails, hex screws,
 *   illuminated seat-number plate, and recessed live VFD status ticker
 * - Animated physical banknote acceptor bay with chasing green chevron LEDs, dual rubber rollers,
 *   and gliding custom-drawn VZone Japanese banknotes (guilloche border, iridescent foil, crest watermark)
 * - Animated brushed metallic V-MEMBER IC Smart Card reader with gold 8-contact EMV chip & RFID waves
 * - Recessed 7-segment-style LED telemetry screen
 * - Sculpted 3D backlit green-gold 玉貸し (LEND · ¥500) push key, EJECT switch, glowing amber CALL bell,
 *   and physical 無限チャージ ON/OFF hardware toggle
 * - Serrated-edge warm off-white thermal parlor settlement receipt with drawn barcode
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
    seatNumber: Int = 777,
    infiniteSpendEnabled: Boolean = true,
    staffCallActive: Boolean = false,
    billFeedSeq: Int = 0,
    lastInsertedBillLabel: String = "",
    lastInsertedBillAccentHex: Long = 0xFFFFD046,
    lastStatusMessage: String? = null,
    onToggleInfiniteSpend: () -> Unit = {},
    onToggleStaffCall: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "vzoneSmartSand")
    val slotPulse by inf.animateFloat(
        initialValue = 0.42f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (cardInserted) 1350 else 620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "slotLedPulse"
    )
    val chevronPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 960, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "chevronChase"
    )
    val callBeaconPulse by inf.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "callBeaconPulse"
    )
    val cardScanSweep by inf.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "cardScanSweep"
    )

    // Synchronized banknote feed animation: responds to external billFeedSeq (Wave 2) AND direct button clicks
    var localFeedSeq by remember { mutableIntStateOf(0) }
    var localFeedLabel by remember { mutableStateOf("") }
    var localFeedAccent by remember { mutableStateOf(Color(0xFFFFD046)) }

    val effectiveFeedSeq = if (billFeedSeq > 0) billFeedSeq else localFeedSeq
    val effectiveFeedLabel = if (billFeedSeq > 0 && lastInsertedBillLabel.isNotBlank()) {
        lastInsertedBillLabel
    } else {
        localFeedLabel.ifBlank { "¥10,000" }
    }
    val effectiveFeedAccent = if (billFeedSeq > 0) {
        Color(lastInsertedBillAccentHex)
    } else {
        localFeedAccent
    }

    val billFeedProgress = remember { Animatable(1f) }
    var billFeedActive by remember { mutableStateOf(false) }
    var billAcceptedGlow by remember { mutableStateOf(false) }
    var lastAnimatedFeedSeq by remember { mutableIntStateOf(billFeedSeq) }

    LaunchedEffect(effectiveFeedSeq) {
        if (effectiveFeedSeq > lastAnimatedFeedSeq) {
            lastAnimatedFeedSeq = effectiveFeedSeq
            billFeedActive = true
            billAcceptedGlow = false
            billFeedProgress.snapTo(0f)
            billFeedProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
            billFeedActive = false
            billAcceptedGlow = true
            delay(880L)
            billAcceptedGlow = false
        }
    }

    // Physical tactile press glint on 玉貸し button
    var lendFlashSeq by remember { mutableIntStateOf(0) }
    val lendGlint = remember { Animatable(0f) }
    LaunchedEffect(lendFlashSeq) {
        if (lendFlashSeq > 0) {
            lendGlint.snapTo(1f)
            lendGlint.animateTo(0f, animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing))
        }
    }

    // Smooth physical IC card glide into / out of reader slot
    val cardInsertProgress by animateFloatAsState(
        targetValue = if (cardInserted) 1f else 0f,
        animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing),
        label = "icCardGlide"
    )

    val slotLedColor = if (cardInserted) Color(0xFF34F5A4) else Color(0xFFFFB028)
    val railBorderBrush = if (staffCallActive) {
        Brush.horizontalGradient(listOf(Color(0xFFFFB028), Color(0xFFFFEA70), Color(0xFFFF8818)))
    } else if (cardInserted) {
        Brush.horizontalGradient(listOf(Color(0xFF475670), Color(0xFF8C9EBC), Color(0xFF475670)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF8A5D20), Color(0xFFFFC14D), Color(0xFF8A5D20)))
    }

    val tickerMessage = lastStatusMessage?.takeIf { it.isNotBlank() }
        ?: when {
            staffCallActive -> "店員呼出ランプ点灯中 (No.$seatNumber)"
            billAcceptedGlow -> "$effectiveFeedLabel 読取完了!! IC残高へ反映"
            cardInserted -> "V-MEMBER IC 読取済 · 玉貸し待機中"
            else -> "ICカードを挿入、または紙幣を投入してください"
        }

    val triggerBillClick: (String, Color, () -> Unit) -> Unit = { label, accent, callback ->
        localFeedLabel = label
        localFeedAccent = accent
        if (billFeedSeq == 0) {
            localFeedSeq += 1
        }
        callback()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 580.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1A202D), Color(0xFF0B0F17), Color(0xFF131824))
                )
            )
            .border(1.5.dp, railBorderBrush, RoundedCornerShape(16.dp))
    ) {
        // Brushed Dark Gunmetal Steel Chassis Backplate + Chamfered Vertical Mounting Rails + Hex Screws
        Canvas(modifier = Modifier.matchParentSize()) {
            drawSandChassisHardware()
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // Illuminated Anodized Status Rim Strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.5.dp)
                    .background(
                        if (staffCallActive) {
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFFF9014).copy(alpha = 0.55f + 0.45f * callBeaconPulse),
                                    Color(0xFFFFF08A),
                                    Color(0xFFFF9014).copy(alpha = 0.55f + 0.45f * callBeaconPulse)
                                )
                            )
                        } else {
                            Brush.horizontalGradient(
                                listOf(
                                    slotLedColor.copy(alpha = 0.65f),
                                    Color(0xFFFFD864),
                                    slotLedColor.copy(alpha = 0.65f)
                                )
                            )
                        }
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 15.dp, end = 15.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // 0. Hardware Header: Illuminated Seat Plate + V-ZONE SMART SAND + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        // Illuminated Anodized 台番 No.777 Plate
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF332914), Color(0xFF1A1409))
                                    )
                                )
                                .border(
                                    1.1.dp,
                                    Brush.verticalGradient(listOf(Color(0xFFFFE785), Color(0xFFA6791E))),
                                    RoundedCornerShape(7.dp)
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "台番",
                                color = Color(0xFFD9B866),
                                fontSize = 7.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PachinkoUiFont
                            )
                            Text(
                                text = "No.$seatNumber",
                                color = Color(0xFFFFF3B8),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoDisplayFont
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "V-ZONE SMART SAND",
                                    color = Color(0xFFEAF2FF),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = PachinkoDisplayFont,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (staffCallActive) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFFB824).copy(alpha = 0.45f + 0.55f * callBeaconPulse))
                                    )
                                }
                            }
                            Text(
                                text = "台間ユニット No.$seatNumber · $scaleModeLabel",
                                color = Color(0xFF93AFDB),
                                fontSize = 8.8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PachinkoUiFont,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Text(
                        text = "閉じる ✕",
                        color = Color(0xFFDCE8FC),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                Brush.verticalGradient(listOf(Color(0xFF2B3548), Color(0xFF171D29)))
                            )
                            .border(0.9.dp, Color(0x668DA4CC), RoundedCornerShape(7.dp))
                            .clickable(onClick = onClose)
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }

                // Live Recessed VFD / Dot-Matrix Status Ticker Strip
                SandStatusTickerStrip(
                    message = tickerMessage,
                    accentColor = when {
                        staffCallActive -> Color(0xFFFFC13D)
                        billAcceptedGlow -> Color(0xFF45FFB5)
                        cardInserted -> Color(0xFF3BE8B0)
                        else -> Color(0xFFFFAE2B)
                    },
                    pulse = if (staffCallActive) callBeaconPulse else slotPulse
                )

                // 1. Animated Physical Banknote Acceptor Bay (紙幣投入口)
                BanknoteAcceptorBay(
                    chevronPhase = chevronPhase,
                    feedProgress = billFeedProgress.value,
                    feedActive = billFeedActive,
                    acceptedGlow = billAcceptedGlow,
                    feedBillLabel = effectiveFeedLabel,
                    feedBillAccent = effectiveFeedAccent,
                    onStandardBill = { yen, label, accent ->
                        triggerBillClick(label, accent) { onInsertBill(yen) }
                    },
                    onHyperBill = { rawYen, label, accent ->
                        triggerBillClick(label, accent) { onInsertHugeBill(rawYen) }
                    }
                )

                // 2. Animated Physical V-MEMBER IC Smart Card Reader Bay + 7-Segment LED Telemetry
                IcCardReaderBay(
                    seatNumber = seatNumber,
                    cardInserted = cardInserted,
                    cardInsertProgress = cardInsertProgress,
                    slotPulse = slotPulse,
                    scanSweep = cardScanSweep,
                    cardBalanceText = cardBalanceText,
                    totalInvestedText = totalInvestedText,
                    currentBallsText = currentBallsText,
                    onToggleCard = onToggleCard
                )

                // 3. Authentic Physical Hardware Action Deck
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    // Sculpted 3D Backlit Green-Gold 玉貸し (LEND · ¥500) Push Button
                    SculptedLendPushButton(
                        cardInserted = cardInserted,
                        scaleModeLabel = scaleModeLabel,
                        glintAlpha = lendGlint.value,
                        onClick = {
                            lendFlashSeq += 1
                            onLendBalls()
                        }
                    )

                    // Side-by-side Physical Switches: 返却 (EJECT) · 店員呼出 (CALL) · 無限チャージ ON/OFF
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HardwareEjectSwitch(
                            cardInserted = cardInserted,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleCard
                        )
                        HardwareStaffCallButton(
                            active = staffCallActive,
                            pulse = callBeaconPulse,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleStaffCall
                        )
                        HardwareInfiniteSpendToggle(
                            enabled = infiniteSpendEnabled,
                            modifier = Modifier.weight(1.12f),
                            onClick = onToggleInfiniteSpend
                        )
                    }
                }

                // 4. Zimbabwe / Inflation Credit Scale Rack
                if (scaleModes.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC0A0F1A))
                            .border(0.9.dp, Color(0x44586E96), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "インフレ倍率 · CREDIT SCALE",
                                color = Color(0xFF9EB6DE),
                                fontSize = 8.8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = PachinkoUiFont
                            )
                            Text(
                                text = scaleModeLabel,
                                color = Color(0xFFFFDC66),
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoDisplayFont
                            )
                        }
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
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    selected && isZimbabwe -> Brush.horizontalGradient(
                                                        listOf(Color(0x55FF2466), Color(0x55FFB800), Color(0x55B838FF))
                                                    )
                                                    selected -> Brush.horizontalGradient(
                                                        listOf(pillAccent.copy(alpha = 0.34f), pillAccent.copy(alpha = 0.16f))
                                                    )
                                                    else -> Brush.verticalGradient(
                                                        listOf(Color(0xFF151D2F), Color(0xFF0C121F))
                                                    )
                                                }
                                            )
                                            .border(
                                                width = if (selected) 1.3.dp else 0.8.dp,
                                                color = if (selected) pillAccent else Color(0x3C6B82B0),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable { onSelectScale(idx) }
                                            .padding(horizontal = 5.dp, vertical = 5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = title,
                                            color = if (selected) Color.White else Color(0xFFD2E0F7),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                            fontFamily = if (isZimbabwe) PachinkoImpactFont else PachinkoDisplayFont,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (desc.isNotBlank()) {
                                            Text(
                                                text = desc,
                                                color = if (selected) Color(0xFFFFEA8A) else Color(0xFF7D94BD),
                                                fontSize = 7.6.sp,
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

                // 5. Authentic Serrated-Edge Thermal Paper Parlor Settlement Receipt (精算レシート)
                AnimatedVisibility(visible = !lastReceipt.isNullOrBlank()) {
                    ThermalSettlementReceipt(
                        seatNumber = seatNumber,
                        receiptText = lastReceipt.orEmpty()
                    )
                }
            }
        }
    }
}

/** Draws brushed gunmetal texture, left/right chamfered vertical mounting rails, and 4 hex screws. */
private fun DrawScope.drawSandChassisHardware() {
    val w = size.width
    val h = size.height
    val railW = 9.dp.toPx()

    // Fine brushed steel horizontal grain lines
    val stepY = 4.dp.toPx()
    var y = 6.dp.toPx()
    var idx = 0
    while (y < h - 6.dp.toPx()) {
        val alpha = if (idx % 3 == 0) 0.045f else 0.02f
        drawLine(
            color = Color(0xFFAEC4E8).copy(alpha = alpha),
            start = Offset(railW, y),
            end = Offset(w - railW, y),
            strokeWidth = 0.8.dp.toPx()
        )
        y += stepY
        idx++
    }

    // Left chamfered vertical mounting rail
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF2E384B), Color(0xFF4E5C75), Color(0xFF1A2130), Color(0xFF080B12)),
            startX = 0f,
            endX = railW
        ),
        topLeft = Offset.Zero,
        size = Size(railW, h)
    )
    // Right chamfered vertical mounting rail
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF080B12), Color(0xFF1A2130), Color(0xFF4E5C75), Color(0xFF2E384B)),
            startX = w - railW,
            endX = w
        ),
        topLeft = Offset(w - railW, 0f),
        size = Size(railW, h)
    )

    // Machined vertical groove highlights along rails
    drawLine(
        color = Color(0x66A9BCDF),
        start = Offset(railW - 1.dp.toPx(), 4.dp.toPx()),
        end = Offset(railW - 1.dp.toPx(), h - 4.dp.toPx()),
        strokeWidth = 0.8.dp.toPx()
    )
    drawLine(
        color = Color(0x66A9BCDF),
        start = Offset(w - railW + 1.dp.toPx(), 4.dp.toPx()),
        end = Offset(w - railW + 1.dp.toPx(), h - 4.dp.toPx()),
        strokeWidth = 0.8.dp.toPx()
    )

    // Four machined stainless hex-socket screws on the vertical rails
    val screwRadius = 3.1.dp.toPx()
    val screwCenters = listOf(
        Offset(railW * 0.5f, 16.dp.toPx()),
        Offset(w - railW * 0.5f, 16.dp.toPx()),
        Offset(railW * 0.5f, h - 16.dp.toPx()),
        Offset(w - railW * 0.5f, h - 16.dp.toPx())
    )
    screwCenters.forEach { center ->
        drawCircle(
            color = Color(0xFF06090F),
            radius = screwRadius + 0.9.dp.toPx(),
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFD5E1F2), Color(0xFF6B7B96), Color(0xFF2A3344)),
                center = Offset(center.x - screwRadius * 0.25f, center.y - screwRadius * 0.25f),
                radius = screwRadius * 1.4f
            ),
            radius = screwRadius,
            center = center
        )
        // Hex socket recess
        val hexPath = Path()
        val hexR = screwRadius * 0.52f
        for (i in 0 until 6) {
            val angle = (i * 60.0 - 30.0) * PI / 180.0
            val px = center.x + (hexR * cos(angle)).toFloat()
            val py = center.y + (hexR * sin(angle)).toFloat()
            if (i == 0) hexPath.moveTo(px, py) else hexPath.lineTo(px, py)
        }
        hexPath.close()
        drawPath(hexPath, color = Color(0xFF131823))
    }
}

@Composable
private fun SandStatusTickerStrip(
    message: String,
    accentColor: Color,
    pulse: Float
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(Color(0xFF040810))
            .border(1.dp, accentColor.copy(alpha = 0.42f + 0.28f * pulse), RoundedCornerShape(7.dp))
    ) {
        // Subtle VFD scanlines
        Canvas(modifier = Modifier.matchParentSize()) {
            var y = 2.dp.toPx()
            while (y < size.height) {
                drawLine(
                    color = accentColor.copy(alpha = 0.055f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 0.7.dp.toPx()
                )
                y += 3.dp.toPx()
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.5.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.45f + 0.55f * pulse))
            )
            Text(
                text = message,
                color = accentColor,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "ONLINE",
                color = accentColor.copy(alpha = 0.72f),
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont
            )
        }
    }
}

@Composable
private fun BanknoteAcceptorBay(
    chevronPhase: Float,
    feedProgress: Float,
    feedActive: Boolean,
    acceptedGlow: Boolean,
    feedBillLabel: String,
    feedBillAccent: Color,
    onStandardBill: (Long, String, Color) -> Unit,
    onHyperBill: (String, String, Color) -> Unit
) {
    val mouthGlowColor = if (acceptedGlow) Color(0xFF4BFFB8) else Color(0xFF28E092)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF1A2233), Color(0xFF0C101B)))
            )
            .border(
                width = 1.2.dp,
                color = if (acceptedGlow || feedActive) mouthGlowColor.copy(alpha = 0.85f) else Color(0x557188B3),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(mouthGlowColor)
                )
                Text(
                    text = "紙幣投入口 · BILL ACCEPTOR",
                    color = Color(0xFFD6E4FA),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
            }
            if (acceptedGlow) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0x3834F5A4))
                        .border(0.9.dp, Color(0xFF56FFB8), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "読取完了!!",
                        color = Color(0xFF70FFC8),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoImpactFont
                    )
                }
            } else {
                Text(
                    text = "全金種・超インフレ紙幣対応",
                    color = Color(0xFFFFCE66),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont
                )
            }
        }

        // Physical Stainless-Steel Bill Mouth + Chasing Green Chevrons + Animated Gliding Banknote
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF070A12))
                .border(1.dp, Color(0xFF313D54), RoundedCornerShape(9.dp))
                .clipToBounds()
        ) {
            // Lower feeder guide bed + animated gliding banknote clipped right below the throat lip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .height(60.dp)
                    .clipToBounds(),
                contentAlignment = Alignment.TopCenter
            ) {
                // Stainless guide apron & chasing center intake chevrons
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(Color(0xFF04060B), Color(0xFF141B29), Color(0xFF1E2738))
                        )
                    )
                    // Guide track side rails
                    val trackInset = w * 0.17f
                    drawLine(
                        color = Color(0x44859CC7),
                        start = Offset(trackInset, 0f),
                        end = Offset(trackInset - 8.dp.toPx(), h),
                        strokeWidth = 1.2.dp.toPx()
                    )
                    drawLine(
                        color = Color(0x44859CC7),
                        start = Offset(w - trackInset, 0f),
                        end = Offset(w - trackInset + 8.dp.toPx(), h),
                        strokeWidth = 1.2.dp.toPx()
                    )

                    // Chasing green intake chevron LEDs (▲ ▲ ▲) left, center, right
                    val chevronXs = listOf(w * 0.10f, w * 0.50f, w * 0.90f)
                    chevronXs.forEach { cx ->
                        val isCenter = cx == w * 0.50f
                        val rowCount = if (isCenter && !feedActive) 2 else 3
                        for (row in 0 until rowCount) {
                            // row 2 is bottom, row 0 is top -> chase upward (2 -> 1 -> 0)
                            val activeWave = ((2 - row) - chevronPhase + 3f) % 3f
                            val waveAlpha = when {
                                acceptedGlow -> 1.0f
                                feedActive -> 0.55f + 0.45f * (1f - (activeWave / 3f))
                                activeWave < 1.0f -> 0.95f - activeWave * 0.65f
                                else -> 0.22f
                            }
                            val cy = if (isCenter && !feedActive) {
                                9.dp.toPx() + row * 13.dp.toPx()
                            } else {
                                12.dp.toPx() + row * 16.dp.toPx()
                            }
                            val chevW = if (isCenter) 11.dp.toPx() else 7.dp.toPx()
                            val chevH = 5.5.dp.toPx()
                            val chevPath = Path().apply {
                                moveTo(cx - chevW, cy + chevH)
                                lineTo(cx, cy)
                                lineTo(cx + chevW, cy + chevH)
                            }
                            drawPath(
                                path = chevPath,
                                color = mouthGlowColor.copy(alpha = waveAlpha),
                                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }

                // Idle subtle prompt when no banknote is mid-feed
                if (!feedActive) {
                    Text(
                        text = if (acceptedGlow) "✓ $feedBillLabel 読取完了!!" else "▲ 紙幣をタップして投入 ▲",
                        color = if (acceptedGlow) Color(0xFF72FFC8) else Color(0xB8A6C2EB),
                        fontSize = if (acceptedGlow) 10.sp else 8.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = if (acceptedGlow) PachinkoImpactFont else PachinkoUiFont,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC060B14))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                // Animated Custom-Drawn Realistic VZone Banknote sliding UPWARD into the dark throat
                if (feedActive && feedProgress < 0.98f) {
                    // Moves from +14.dp (protruding in lower guide) straight up to -58.dp (swallowed into throat)
                    val travelDp = 14f - feedProgress * 74f
                    val billAlpha = if (feedProgress > 0.82f) {
                        ((1f - feedProgress) / 0.18f).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    AnimatedVZoneBanknote(
                        denominationLabel = feedBillLabel,
                        accent = feedBillAccent,
                        foilShift = feedProgress,
                        modifier = Modifier
                            .width(176.dp)
                            .height(54.dp)
                            .offset { IntOffset(0, (travelDp * density).roundToInt()) }
                            .graphicsLayer(alpha = billAlpha)
                    )
                }
            }

            // Top Machined Stainless-Steel Bill Mouth Bezel + Dual Rubber Rollers (always overlays banknote lip!)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .align(Alignment.TopCenter)
            ) {
                val w = size.width
                val h = size.height
                // Machined brushed steel outer throat collar
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF53627C), Color(0xFF283246), Color(0xFF141A26))
                    ),
                    topLeft = Offset.Zero,
                    size = Size(w, h)
                )
                // Bottom beveled chrome lip catching light
                drawLine(
                    color = Color(0x99B8CBEB),
                    start = Offset(0f, h - 0.8.dp.toPx()),
                    end = Offset(w, h - 0.8.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx()
                )

                // Recessed dark throat mouth opening
                val mouthInset = 18.dp.toPx()
                val mouthY = 6.dp.toPx()
                val mouthH = 14.dp.toPx()
                val mouthW = w - mouthInset * 2f
                drawRoundRect(
                    color = Color(0xFF020306),
                    topLeft = Offset(mouthInset, mouthY),
                    size = Size(mouthW, mouthH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )

                // Throat LED illumination strip along upper lip
                val throatGlowAlpha = when {
                    acceptedGlow -> 1.0f
                    feedActive -> 0.85f
                    else -> 0.42f + 0.35f * (1f - (chevronPhase / 3f))
                }
                drawRoundRect(
                    color = mouthGlowColor.copy(alpha = throatGlowAlpha),
                    topLeft = Offset(mouthInset + 4.dp.toPx(), mouthY + 1.2.dp.toPx()),
                    size = Size(mouthW - 8.dp.toPx(), 2.2.dp.toPx()),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )

                // Dual textured rubber feed rollers visible inside the throat
                val rollerW = 34.dp.toPx()
                val rollerH = 7.dp.toPx()
                val rollerY = mouthY + 5.dp.toPx()
                val rollerXs = listOf(mouthInset + mouthW * 0.22f - rollerW * 0.5f, mouthInset + mouthW * 0.78f - rollerW * 0.5f)
                val rollOffset = if (feedActive) (feedProgress * 18f) % 4f else 0f
                rollerXs.forEach { rx ->
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF2B3240), Color(0xFF10141D), Color(0xFF232A36)),
                            startY = rollerY,
                            endY = rollerY + rollerH
                        ),
                        topLeft = Offset(rx, rollerY),
                        size = Size(rollerW, rollerH),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                    // Textured rubber tread ribs
                    var ribX = rx + 3.dp.toPx()
                    while (ribX < rx + rollerW - 2.dp.toPx()) {
                        val ribShade = if (feedActive) Color(0x6645FFB5) else Color(0x446F7E99)
                        drawLine(
                            color = ribShade,
                            start = Offset(ribX, rollerY + 1.dp.toPx() + (rollOffset * 0.25f).dp.toPx()),
                            end = Offset(ribX, rollerY + rollerH - 1.dp.toPx()),
                            strokeWidth = 1.dp.toPx()
                        )
                        ribX += 4.dp.toPx()
                    }
                }

                // Roller intake flash halo when banknote enters / completes
                if (feedActive || acceptedGlow) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                mouthGlowColor.copy(alpha = if (acceptedGlow) 0.55f else 0.30f),
                                Color.Transparent
                            )
                        ),
                        topLeft = Offset(mouthInset, mouthY),
                        size = Size(mouthW, mouthH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }
        }

        // Standard Japanese Banknote Tactile Buttons: ¥1,000 / ¥5,000 / ¥10,000
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BanknoteTactileButton(
                label = "¥1,000",
                sub = "千円札",
                accent = Color(0xFF3BE8B0),
                paperTint = Color(0xFF153832),
                modifier = Modifier.weight(1f),
                onClick = { onStandardBill(1_000L, "¥1,000", Color(0xFF3BE8B0)) }
            )
            BanknoteTactileButton(
                label = "¥5,000",
                sub = "五千円札",
                accent = Color(0xFF7B6CFF),
                paperTint = Color(0xFF211E42),
                modifier = Modifier.weight(1f),
                onClick = { onStandardBill(5_000L, "¥5,000", Color(0xFF7B6CFF)) }
            )
            BanknoteTactileButton(
                label = "¥10,000",
                sub = "一万円札",
                accent = Color(0xFFFFD046),
                paperTint = Color(0xFF3B2E14),
                modifier = Modifier.weight(1f),
                onClick = { onStandardBill(10_000L, "¥10,000", Color(0xFFFFD046)) }
            )
        }

        // Hyper-Inflation Banknote Tactile Buttons: ¥1億 / ¥1兆 / ¥1京
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BanknoteTactileButton(
                label = "¥1億",
                sub = "10⁸円札",
                accent = Color(0xFFFF8A2B),
                paperTint = Color(0xFF3A2110),
                isHyper = true,
                modifier = Modifier.weight(1f),
                onClick = { onHyperBill("100000000", "¥1億", Color(0xFFFF8A2B)) }
            )
            BanknoteTactileButton(
                label = "¥1兆",
                sub = "10¹²円札",
                accent = Color(0xFFFF3666),
                paperTint = Color(0xFF3D1220),
                isHyper = true,
                modifier = Modifier.weight(1f),
                onClick = { onHyperBill("1000000000000", "¥1兆", Color(0xFFFF3666)) }
            )
            BanknoteTactileButton(
                label = "¥1京",
                sub = "10¹⁶円札",
                accent = Color(0xFFD25CFF),
                paperTint = Color(0xFF2E123D),
                isHyper = true,
                modifier = Modifier.weight(1f),
                onClick = { onHyperBill("10000000000000000", "¥1京", Color(0xFFD25CFF)) }
            )
        }
    }
}

/** Custom-drawn Japanese-style VZone banknote with guilloche lattice, iridescent foil stripe & crest watermark. */
@Composable
private fun AnimatedVZoneBanknote(
    denominationLabel: String,
    accent: Color,
    foilShift: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFF2ECE0))
            .border(1.dp, accent, RoundedCornerShape(4.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Paper tint wash matched to denomination
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(
                        accent.copy(alpha = 0.24f),
                        Color(0xFFF6F2E8),
                        accent.copy(alpha = 0.30f)
                    )
                )
            )

            // Guilloche outer & inner lattice borders
            val padOuter = 3.dp.toPx()
            val padInner = 5.5.dp.toPx()
            drawRect(
                color = accent.copy(alpha = 0.78f),
                topLeft = Offset(padOuter, padOuter),
                size = Size(w - padOuter * 2f, h - padOuter * 2f),
                style = Stroke(width = 1.dp.toPx())
            )
            drawRect(
                color = Color(0xFF282E3A).copy(alpha = 0.42f),
                topLeft = Offset(padInner, padInner),
                size = Size(w - padInner * 2f, h - padInner * 2f),
                style = Stroke(width = 0.7.dp.toPx())
            )

            // Fine horizontal guilloche wave security lines
            val wavePath = Path()
            for (line in 0..2) {
                val baseY = h * (0.30f + line * 0.20f)
                wavePath.reset()
                var x = padInner
                wavePath.moveTo(x, baseY)
                while (x <= w - padInner) {
                    val wy = baseY + sin(x * 0.14f + line * 1.4f) * 2.2.dp.toPx()
                    wavePath.lineTo(x, wy)
                    x += 4.dp.toPx()
                }
                drawPath(wavePath, color = accent.copy(alpha = 0.25f), style = Stroke(width = 0.7.dp.toPx()))
            }

            // Vertical Holographic Iridescent Security Foil Stripe
            val foilX = w * 0.20f
            val foilW = 9.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF5CF2FF),
                        Color(0xFFFFF08A),
                        Color(0xFFFF6EC7),
                        Color(0xFF72FFC8),
                        Color(0xFF9185FF)
                    ),
                    startY = -h * foilShift,
                    endY = h * (1.4f - foilShift * 0.4f)
                ),
                topLeft = Offset(foilX, padOuter),
                size = Size(foilW, h - padOuter * 2f),
                alpha = 0.82f
            )

            // Circular VZone Portrait Crest Watermark Medallion (right side)
            val crestCenter = Offset(w * 0.80f, h * 0.50f)
            val crestR = h * 0.34f
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = crestR,
                center = crestCenter
            )
            drawCircle(
                color = Color(0xFF2B3140).copy(alpha = 0.55f),
                radius = crestR,
                center = crestCenter,
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = accent.copy(alpha = 0.65f),
                radius = crestR * 0.72f,
                center = crestCenter,
                style = Stroke(width = 0.8.dp.toPx())
            )
            // Original geometric V-crest inside medallion
            val vPath = Path().apply {
                moveTo(crestCenter.x - crestR * 0.42f, crestCenter.y - crestR * 0.28f)
                lineTo(crestCenter.x, crestCenter.y + crestR * 0.40f)
                lineTo(crestCenter.x + crestR * 0.42f, crestCenter.y - crestR * 0.28f)
            }
            drawPath(
                vPath,
                color = Color(0xFF1F2430),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 50.dp, end = 44.dp, top = 6.dp, bottom = 5.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "V-ZONE RESERVE",
                color = Color(0xFF3A4150),
                fontSize = 6.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                maxLines = 1
            )
            Text(
                text = denominationLabel,
                color = Color(0xFF141821),
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Miniature banknote-styled tactile denomination input button (guilloche corner frame + foil band). */
@Composable
private fun BanknoteTactileButton(
    label: String,
    sub: String,
    accent: Color,
    paperTint: Color,
    isHyper: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    listOf(paperTint.copy(alpha = 0.96f), Color(0xFF0C101B))
                )
            )
            .border(
                width = if (isHyper) 1.25.dp else 1.dp,
                color = accent.copy(alpha = if (isHyper) 0.92f else 0.72f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Inner banknote guilloche border
            val inset = 3.dp.toPx()
            drawRoundRect(
                color = accent.copy(alpha = 0.34f),
                topLeft = Offset(inset, inset),
                size = Size(w - inset * 2f, h - inset * 2f),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                style = Stroke(width = 0.8.dp.toPx())
            )
            // Vertical holographic security foil ribbon on left
            drawRect(
                brush = Brush.verticalGradient(
                    if (isHyper) {
                        listOf(Color(0x99FFF08A), accent.copy(alpha = 0.75f), Color(0x9964F2FF))
                    } else {
                        listOf(accent.copy(alpha = 0.65f), Color(0x66FFFFFF), accent.copy(alpha = 0.45f))
                    }
                ),
                topLeft = Offset(7.dp.toPx(), inset),
                size = Size(3.5.dp.toPx(), h - inset * 2f)
            )
            // Watermark medallion circle on right
            drawCircle(
                color = accent.copy(alpha = 0.14f),
                radius = h * 0.30f,
                center = Offset(w - 13.dp.toPx(), h * 0.5f)
            )
            drawCircle(
                color = accent.copy(alpha = 0.30f),
                radius = h * 0.22f,
                center = Offset(w - 13.dp.toPx(), h * 0.5f),
                style = Stroke(width = 0.7.dp.toPx())
            )
            // Top subtle specular paper highlight
            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(6.dp.toPx(), 1.dp.toPx()),
                end = Offset(w - 6.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 13.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = if (isHyper) Color(0xFFFFF4C2) else Color.White,
                fontSize = if (isHyper) 12.sp else 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                color = accent,
                fontSize = 7.8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun IcCardReaderBay(
    seatNumber: Int,
    cardInserted: Boolean,
    cardInsertProgress: Float,
    slotPulse: Float,
    scanSweep: Float,
    cardBalanceText: String,
    totalInvestedText: String,
    currentBallsText: String,
    onToggleCard: () -> Unit
) {
    val slotLedColor = if (cardInserted) Color(0xFF34F5A4) else Color(0xFFFFB028)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF1B2336), Color(0xFF0D121E)))
            )
            .border(
                1.2.dp,
                slotLedColor.copy(alpha = 0.45f + 0.35f * slotPulse),
                RoundedCornerShape(12.dp)
            )
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(slotLedColor.copy(alpha = 0.50f + 0.50f * slotPulse))
                )
                Text(
                    text = "ICカードユニット · V-MEMBER",
                    color = Color(0xFFDCE8FC),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(slotLedColor.copy(alpha = 0.16f))
                    .border(0.8.dp, slotLedColor.copy(alpha = 0.78f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = if (cardInserted) "CARD LOCKED" else "EJECTED · 待機",
                    color = if (cardInserted) Color(0xFF66FFC4) else Color(0xFFFFCF6E),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
            }
        }

        // Physical Illuminated IC Card Slot + Sliding Brushed Metallic V-MEMBER Smart Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF060912))
                .border(1.dp, Color(0xFF2D384F), RoundedCornerShape(9.dp))
                .clickable(onClick = onToggleCard)
                .clipToBounds()
        ) {
            // Sliding physical V-MEMBER IC Card inside the recessed reader window
            // progress=1f -> seated cleanly up inside the green slot; progress=0f -> slid down/ejected with amber pulse
            val cardTopOffsetDp = 24f - cardInsertProgress * 12f
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(66.dp)
                    .offset { IntOffset(0, (cardTopOffsetDp * density).roundToInt()) }
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1A1E29), Color(0xFF2E2718), Color(0xFF121620))
                        )
                    )
                    .border(
                        width = 1.2.dp,
                        brush = Brush.horizontalGradient(
                            if (cardInserted) {
                                listOf(Color(0xFFD9A83E), Color(0xFFFFF1B0), Color(0xFF56FFB8))
                            } else {
                                listOf(Color(0xFF9C7630), Color(0xFFFFC55C), Color(0xFF755724))
                            }
                        ),
                        shape = RoundedCornerShape(9.dp)
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawVMemberIcCardArt(
                        cardInserted = cardInserted,
                        scanSweep = scanSweep
                    )
                }

                // Embossed Card Typography & Live Balance
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 58.dp, end = 10.dp, top = 8.dp, bottom = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "V-MEMBER IC CARD",
                            color = Color(0xFFFFDF78),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "V-ZONE PARLOR · No.$seatNumber",
                            color = Color(0xFFB5C4DF),
                            fontSize = 7.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (cardInserted) "● 光学ロック完了 · 読取中" else "▲ タップでICカード挿入",
                            color = if (cardInserted) Color(0xFF5CFFC0) else Color(0xFFFFC24D),
                            fontSize = 7.2.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "BALANCE",
                            color = Color(0xFF8FA2C4),
                            fontSize = 6.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont
                        )
                        Text(
                            text = if (cardInserted) cardBalanceText else "未挿入",
                            color = if (cardInserted) Color(0xFFFFF2AD) else Color(0xFFFFBA49),
                            fontSize = if (cardBalanceText.length > 8) 10.sp else 12.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont,
                            maxLines = 1
                        )
                    }
                }
            }

            // Top Machined Reader Throat Lip overlaying card entry
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .align(Alignment.TopCenter)
            ) {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF3E4A62), Color(0xFF1B2232), Color(0xFF0C101A))),
                    size = Size(w, h)
                )
                val slitInset = 12.dp.toPx()
                val slitH = 5.dp.toPx()
                val slitY = (h - slitH) * 0.55f
                drawRoundRect(
                    color = Color(0xFF020408),
                    topLeft = Offset(slitInset, slitY),
                    size = Size(w - slitInset * 2f, slitH),
                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                )
                drawRoundRect(
                    color = slotLedColor.copy(alpha = 0.42f + 0.55f * slotPulse),
                    topLeft = Offset(slitInset + 4.dp.toPx(), slitY + 1.1.dp.toPx()),
                    size = Size(w - slitInset * 2f - 8.dp.toPx(), slitH - 2.2.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }

        // Recessed 7-Segment-Style LED Telemetry Screen (IC残高 / 総投資 / 現在持玉)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF03060C))
                .border(1.1.dp, Color(0x554E6694), RoundedCornerShape(8.dp))
        ) {
            // Smoked glass inner reflection + subtle ghost-segment LCD lines
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0x18FFFFFF), Color.Transparent, Color(0x10000000))
                    ),
                    size = Size(w, h * 0.45f)
                )
                // Vertical divider grooves between 3 LED counters
                drawLine(
                    color = Color(0x286B85B8),
                    start = Offset(w / 3f, 6.dp.toPx()),
                    end = Offset(w / 3f, h - 6.dp.toPx()),
                    strokeWidth = 0.8.dp.toPx()
                )
                drawLine(
                    color = Color(0x286B85B8),
                    start = Offset(w * 2f / 3f, 6.dp.toPx()),
                    end = Offset(w * 2f / 3f, h - 6.dp.toPx()),
                    strokeWidth = 0.8.dp.toPx()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SandLedReadoutCell(
                    label = "IC残高",
                    value = cardBalanceText,
                    ledColor = if (cardInserted) Color(0xFF4BFFB3) else Color(0xFF7B8CA8),
                    modifier = Modifier.weight(1f)
                )
                SandLedReadoutCell(
                    label = "総投資",
                    value = totalInvestedText,
                    ledColor = Color(0xFFFF6E84),
                    modifier = Modifier.weight(1f)
                )
                SandLedReadoutCell(
                    label = "現在持玉",
                    value = currentBallsText,
                    ledColor = Color(0xFFFFE566),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** Draws brushed obsidian/gold card grain, 8-contact gold EMV chip, contactless RFID waves & optical scan sheen. */
private fun DrawScope.drawVMemberIcCardArt(
    cardInserted: Boolean,
    scanSweep: Float
) {
    val w = size.width
    val h = size.height

    // Subtle brushed diagonal metallic sheen lines
    var x = -h
    while (x < w + h) {
        drawLine(
            color = Color(0x12FFE8A6),
            start = Offset(x, 0f),
            end = Offset(x + h * 0.45f, h),
            strokeWidth = 1.dp.toPx()
        )
        x += 9.dp.toPx()
    }

    // Gold 8-Contact EMV Smart Chip (left side of card)
    val chipX = 11.dp.toPx()
    val chipY = h * 0.28f
    val chipW = 24.dp.toPx()
    val chipH = 19.dp.toPx()
    val chipCorner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFB37E18), Color(0xFFFFF0A6), Color(0xFFD9A026), Color(0xFF9C6D12)),
            start = Offset(chipX, chipY),
            end = Offset(chipX + chipW, chipY + chipH)
        ),
        topLeft = Offset(chipX, chipY),
        size = Size(chipW, chipH),
        cornerRadius = chipCorner
    )
    drawRoundRect(
        color = Color(0xFF4A3408),
        topLeft = Offset(chipX, chipY),
        size = Size(chipW, chipH),
        cornerRadius = chipCorner,
        style = Stroke(width = 0.8.dp.toPx())
    )
    // Etched 8-contact EMV pad grooves (2 vertical buses + 3 horizontal splits on left/right)
    val grooveColor = Color(0xFF4D3506)
    val grooveW = 0.75.dp.toPx()
    val leftBusX = chipX + chipW * 0.34f
    val rightBusX = chipX + chipW * 0.66f
    drawLine(grooveColor, Offset(leftBusX, chipY + 1.dp.toPx()), Offset(leftBusX, chipY + chipH - 1.dp.toPx()), grooveW)
    drawLine(grooveColor, Offset(rightBusX, chipY + 1.dp.toPx()), Offset(rightBusX, chipY + chipH - 1.dp.toPx()), grooveW)
    for (row in 1..3) {
        val gy = chipY + chipH * (row / 4f)
        drawLine(grooveColor, Offset(chipX + 1.dp.toPx(), gy), Offset(leftBusX, gy), grooveW)
        drawLine(grooveColor, Offset(rightBusX, gy), Offset(chipX + chipW - 1.dp.toPx(), gy), grooveW)
    }
    // Center EMV contact bridge
    drawLine(grooveColor, Offset(leftBusX, chipY + chipH * 0.5f), Offset(rightBusX, chipY + chipH * 0.5f), grooveW)

    // Contactless RFID Wave Emblem right next to EMV chip
    val waveOriginX = chipX + chipW + 5.dp.toPx()
    val waveCenterY = chipY + chipH * 0.5f
    for (ring in 1..3) {
        val r = (ring * 3.4f).dp.toPx()
        drawArc(
            color = Color(0xCCFFE48F),
            startAngle = -42f,
            sweepAngle = 84f,
            useCenter = false,
            topLeft = Offset(waveOriginX - r, waveCenterY - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // Optical green verification sweep beam while inserted
    if (cardInserted) {
        val beamX = w * scanSweep
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color(0x364BFFB5), Color.Transparent),
                startX = beamX - 28.dp.toPx(),
                endX = beamX + 28.dp.toPx()
            ),
            topLeft = Offset(beamX - 28.dp.toPx(), 0f),
            size = Size(56.dp.toPx(), h)
        )
    }
}

@Composable
private fun SandLedReadoutCell(
    label: String,
    value: String,
    ledColor: Color,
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
            color = Color(0xFF7D97C2),
            fontSize = 7.8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont,
            maxLines = 1
        )
        Box {
            // Subtle 7-segment ghost backdrop
            Text(
                text = "8888",
                color = ledColor.copy(alpha = 0.08f),
                fontSize = compactSize,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1
            )
            Text(
                text = value,
                color = ledColor,
                fontSize = compactSize,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SculptedLendPushButton(
    cardInserted: Boolean,
    scaleModeLabel: String,
    glintAlpha: Float,
    onClick: () -> Unit
) {
    val bodyBrush = if (cardInserted) {
        Brush.verticalGradient(
            listOf(Color(0xFF5EFFB8), Color(0xFF1EC97C), Color(0xFFD9B21C), Color(0xFFA86800))
        )
    } else {
        Brush.verticalGradient(listOf(Color(0xFF3A4356), Color(0xFF212838), Color(0xFF141A26)))
    }
    val borderColor = if (cardInserted) Color(0xFFFFF4AE) else Color(0x557587A8)

    // Physical recessed button bezel well
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF060911))
            .border(1.2.dp, Color(0xFF3E4B64), RoundedCornerShape(14.dp))
            .padding(3.dp)
    ) {
        // Raised 3D physical push key with lower depth skirt
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(if (cardInserted) Color(0xFF472B00) else Color(0xFF0D111A))
                .padding(bottom = 3.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(bodyBrush)
                    .border(1.5.dp, borderColor, RoundedCornerShape(11.dp))
                    .clickable(enabled = cardInserted, onClick = onClick)
            ) {
                // Specular acrylic top highlight + press glint overlay
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = if (cardInserted) 0.36f else 0.10f), Color.Transparent)
                        ),
                        topLeft = Offset(3.dp.toPx(), 1.5.dp.toPx()),
                        size = Size(size.width - 6.dp.toPx(), size.height * 0.44f),
                        cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                    )
                    if (glintAlpha > 0.01f) {
                        drawRect(color = Color.White.copy(alpha = glintAlpha * 0.48f))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "玉貸し (LEND · ¥500)",
                            color = if (cardInserted) Color(0xFF072416) else Color(0xFF8EA0BE),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoImpactFont,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = if (cardInserted) "押下で125発×倍率を上皿へ即時払出し" else "先にICカードを挿入してください",
                            color = if (cardInserted) Color(0xFF143A1C) else Color(0xFF697A98),
                            fontSize = 8.6.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (cardInserted) Color(0xD80A1F16) else Color(0x66121826))
                            .border(
                                1.dp,
                                if (cardInserted) Color(0xFFFFEE8C) else Color(0x446B7D9E),
                                RoundedCornerShape(7.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = scaleModeLabel,
                            color = if (cardInserted) Color(0xFFFFE566) else Color(0xFF8FA0BD),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareEjectSwitch(
    cardInserted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = if (cardInserted) Color(0xFFFF5E84) else Color(0xFF42F5AE)
    val bgBrush = if (cardInserted) {
        Brush.verticalGradient(listOf(Color(0xFF5C172B), Color(0xFF2D0B16)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF0D593E), Color(0xFF082E20)))
    }
    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgBrush)
            .border(1.2.dp, accent, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (cardInserted) "返却" else "挿入",
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoDisplayFont,
            maxLines = 1
        )
        Text(
            text = if (cardInserted) "EJECT" else "INSERT",
            color = accent,
            fontSize = 7.8.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoUiFont,
            maxLines = 1
        )
    }
}

@Composable
private fun HardwareStaffCallButton(
    active: Boolean,
    pulse: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val amber = Color(0xFFFFBA28)
    val borderCol = if (active) Color(0xFFFFF08C) else amber.copy(alpha = 0.65f)
    val bgBrush = if (active) {
        Brush.verticalGradient(
            listOf(
                Color(0xFFFFD046).copy(alpha = 0.70f + 0.30f * pulse),
                Color(0xFFC96800)
            )
        )
    } else {
        Brush.verticalGradient(listOf(Color(0xFF3B2810), Color(0xFF1F1408)))
    }

    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgBrush)
            .border(if (active) 1.5.dp else 1.1.dp, borderCol, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Custom Canvas Parlor Bell Icon
            Canvas(modifier = Modifier.size(13.dp)) {
                val w = size.width
                val h = size.height
                val bellColor = if (active) Color(0xFF2B1200) else Color(0xFFFFD566)
                // Bell dome
                val domePath = Path().apply {
                    moveTo(w * 0.22f, h * 0.72f)
                    lineTo(w * 0.28f, h * 0.34f)
                    cubicTo(w * 0.28f, h * 0.12f, w * 0.72f, h * 0.12f, w * 0.72f, h * 0.34f)
                    lineTo(w * 0.78f, h * 0.72f)
                    close()
                }
                drawPath(domePath, color = bellColor)
                // Rim flare
                drawLine(
                    color = bellColor,
                    start = Offset(w * 0.12f, h * 0.74f),
                    end = Offset(w * 0.88f, h * 0.74f),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Clapper
                drawCircle(color = bellColor, radius = w * 0.11f, center = Offset(w * 0.5f, h * 0.87f))
                // Radiating ring marks when staff call is active
                if (active) {
                    drawArc(
                        color = Color(0xFF3A1800),
                        startAngle = 195f,
                        sweepAngle = 45f,
                        useCenter = false,
                        topLeft = Offset(0f, h * 0.08f),
                        size = Size(w * 0.45f, h * 0.45f),
                        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = Color(0xFF3A1800),
                        startAngle = -60f,
                        sweepAngle = 45f,
                        useCenter = false,
                        topLeft = Offset(w * 0.55f, h * 0.08f),
                        size = Size(w * 0.45f, h * 0.45f),
                        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            Text(
                text = "店員呼出",
                color = if (active) Color(0xFF281000) else Color(0xFFFFE699),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1
            )
        }
        Text(
            text = if (active) "CALL 点灯中" else "CALL",
            color = if (active) Color(0xFF471E00) else amber,
            fontSize = 7.6.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoUiFont,
            maxLines = 1
        )
    }
}

@Composable
private fun HardwareInfiniteSpendToggle(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val thumbBias by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "infiniteSwitchThumb"
    )
    val accent = if (enabled) Color(0xFF34F5A4) else Color(0xFFFF9B3D)

    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF1A2233), Color(0xFF0E131F)))
            )
            .border(1.1.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "無限チャージ",
            color = Color(0xFFDCE8FC),
            fontSize = 8.4.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoUiFont,
            maxLines = 1
        )

        // Industrial tactile physical slide toggle switch
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF05080F))
                    .border(0.9.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(((thumbBias * 18f) * density).roundToInt(), 0) }
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                if (enabled) {
                                    listOf(Color(0xFFA6FFD9), Color(0xFF1FD488))
                                } else {
                                    listOf(Color(0xFF8B9AB5), Color(0xFF47556E))
                                }
                            )
                        )
                        .border(0.8.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                )
            }
            Text(
                text = if (enabled) "ON" else "OFF",
                color = accent,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont
            )
        }
    }
}

/** Authentic warm off-white serrated-edge parlor thermal paper settlement receipt with drawn barcode. */
@Composable
private fun ThermalSettlementReceipt(
    seatNumber: Int,
    receiptText: String
) {
    val segments = remember(receiptText) {
        receiptText.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    }
    val receiptSeed = remember(seatNumber, receiptText) {
        (seatNumber * 31) xor receiptText.hashCode()
    }
    val serialTag = remember(seatNumber, receiptText) {
        val tail = ((receiptText.hashCode() and 0x7FFFFFFF) % 899 + 100)
        "VZ-${seatNumber.toString().padStart(4, '0')}-$tail"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
    ) {
        // Serrated-edge thermal paper sheet background
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val toothW = 9.dp.toPx()
            val toothH = 5.dp.toPx()
            val paperPath = Path().apply {
                moveTo(0f, toothH)
                var x = 0f
                while (x < w) {
                    val mid = (x + toothW * 0.5f).coerceAtMost(w)
                    val next = (x + toothW).coerceAtMost(w)
                    lineTo(mid, 0f)
                    lineTo(next, toothH)
                    x = next
                }
                lineTo(w, h - toothH)
                var bx = w
                while (bx > 0f) {
                    val mid = (bx - toothW * 0.5f).coerceAtLeast(0f)
                    val prev = (bx - toothW).coerceAtLeast(0f)
                    lineTo(mid, h)
                    lineTo(prev, h - toothH)
                    bx = prev
                }
                close()
            }
            drawPath(
                path = paperPath,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFF7F2E6), Color(0xFFF1EADC), Color(0xFFE7DEC9))
                )
            )
            drawPath(
                path = paperPath,
                color = Color(0x44857A64),
                style = Stroke(width = 0.9.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "V-ZONE TOKYO PARLOR",
                        color = Color(0xFF1A1D24),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoDisplayFont
                    )
                    Text(
                        text = "台番 No.$seatNumber · 精算レシート",
                        color = Color(0xFF474C56),
                        fontSize = 8.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.2.dp, Color(0xFFB33232), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "精算済",
                        color = Color(0xFFB33232),
                        fontSize = 8.2.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoImpactFont
                    )
                }
            }

            // Thermal dotted divider line
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            ) {
                var dx = 0f
                val dash = 4.dp.toPx()
                val gap = 3.dp.toPx()
                while (dx < size.width) {
                    drawLine(
                        color = Color(0xFF6B6E75),
                        start = Offset(dx, size.height * 0.5f),
                        end = Offset((dx + dash).coerceAtMost(size.width), size.height * 0.5f),
                        strokeWidth = 0.9.dp.toPx()
                    )
                    dx += dash + gap
                }
            }

            // Itemized breakdown parsed from lastReceipt
            segments.forEachIndexed { index, item ->
                val parts = item.split(" ", limit = 2)
                if (parts.size == 2 && index > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = parts[0],
                            color = Color(0xFF444952),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont
                        )
                        Text(
                            text = parts[1],
                            color = Color(0xFF15181F),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont
                        )
                    }
                } else {
                    Text(
                        text = item,
                        color = Color(0xFF22262E),
                        fontSize = 9.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Crisp Canvas-drawn thermal barcode stripes
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .padding(horizontal = 12.dp)
            ) {
                val totalBars = 52
                val unitW = size.width / totalBars
                val barH = size.height
                var state = receiptSeed
                for (i in 0 until totalBars) {
                    val isGuard = i == 0 || i == 2 || i == totalBars - 1 || i == totalBars - 3 || i == totalBars / 2
                    state = state * 1664525 + 1013904223
                    val drawBar = isGuard || ((state ushr 16) and 0x3) != 0
                    if (drawBar) {
                        val widthFactor = if (isGuard) 0.72f else if (((state ushr 20) and 1) == 1) 0.85f else 0.45f
                        drawRect(
                            color = Color(0xFF1B1E24),
                            topLeft = Offset(i * unitW, 0f),
                            size = Size(unitW * widthFactor, if (isGuard) barH else barH * 0.86f)
                        )
                    }
                }
            }

            Text(
                text = "$serialTag · THANK YOU FOR PLAYING V-ZONE",
                color = Color(0xFF5A5E66),
                fontSize = 7.4.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
