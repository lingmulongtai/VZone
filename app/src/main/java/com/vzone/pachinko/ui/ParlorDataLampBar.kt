package com.vzone.pachinko.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.game.DataLampSnapshot
import com.vzone.pachinko.game.GameCustomSettings
import com.vzone.pachinko.game.GameLoopState
import com.vzone.pachinko.game.MachineId
import com.vzone.pachinko.game.MachineLifetimeRecord
import com.vzone.pachinko.game.MachineSpecMode
import com.vzone.pachinko.game.PachinkoMachineCatalog
import com.vzone.pachinko.game.RushStyle
import com.vzone.pachinko.game.SakiBareReliability
import com.vzone.pachinko.render.CameraViewMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Authentic Japanese Pachinko Parlor Overhead Data Lamp Unit:
 * - Left & right glowing vertical Pato-Lamp Flash Beacons + top LED light rail
 * - Uncapped glowing PachinkoDisplayFont counters with blazing gold/crimson Japanese unit pill
 *   (万 / 億 / 兆 / 京 / ... / 無量大数) for unlimited Zimbabwe-scale economies!
 * - Framed Mini Slump Graph Box with ±0 baseline & grid + 8-slot Big-Hit Dot History
 * - Optional IC Card Sand unit launcher badge in the control strip
 */
@Composable
fun ParlorDataLampBar(
    credits: Int,
    gameLoop: GameLoopState,
    dataLamp: DataLampSnapshot,
    customSettings: GameCustomSettings,
    cameraMode: CameraViewMode,
    hasUpdateAvailable: Boolean,
    showMachineSheet: Boolean,
    showCustomSheet: Boolean,
    showDataLamp: Boolean,
    nailLabOpen: Boolean,
    showSettingsSheet: Boolean,
    isMuted: Boolean,
    onToggleMachines: () -> Unit,
    onCycleCamera: () -> Unit,
    onToggleCustom: () -> Unit,
    onToggleDataLamp: () -> Unit,
    onToggleNailLab: () -> Unit,
    onToggleSettings: () -> Unit,
    onToggleMute: () -> Unit,
    creditsDisplayText: String? = null,
    creditsUnitLabel: String = "",
    onOpenSandUnit: (() -> Unit)? = null,
    showSandUnit: Boolean = false,
    sandCardInserted: Boolean = true,
    staffCallActive: Boolean = false,
    onOpenMedalCorner: (() -> Unit)? = null,
    onOpenTelemetryCorner: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val machine = customSettings.machine
    val accentColor = Color(machine.theme.accentHex)
    val secondaryColor = Color(machine.theme.secondaryHex)

    val animatedCredits by animateIntAsState(
        targetValue = credits.coerceAtLeast(0),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "creditOdometer"
    )
    val (creditDigits, creditUnit) = resolveCreditsDisplay(
        rawCredits = animatedCredits,
        overrideText = creditsDisplayText,
        overrideUnit = creditsUnitLabel
    )

    val inf = rememberInfiniteTransition(label = "parlorDataLamp")
    val strobePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when {
                    gameLoop.sakiBareFlash > 0.05f || gameLoop.rainbowStrobe -> 260
                    staffCallActive -> 360
                    else -> 1200
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "patoPulse"
    )

    val callLampRailColors = listOf(Color(0xFFFFB020), Color(0xFFFFF0A0), Color(0xFFFFC840), Color(0xFFFFB020))
    val callLampBeaconColors = listOf(Color(0xFFFFB020), Color(0xFFFFF0A0), Color(0xFFFFB020))
    val patoColors = when {
        gameLoop.sakiBareFlash > 0.05f -> listOf(Color(0xFFFF0830), Color(0xFFFF6E24), Color(0xFFFF0830))
        gameLoop.rainbowStrobe || gameLoop.isFeverActive -> listOf(
            Color(0xFFFF2466), Color(0xFFFFD836), Color(0xFF28FF72), Color(0xFF39D8FF), Color(0xFFC846FF)
        )
        staffCallActive -> callLampRailColors
        else -> listOf(accentColor.copy(alpha = 0.88f), secondaryColor.copy(alpha = 0.88f), accentColor.copy(alpha = 0.88f))
    }
    val callLampBeaconActive = staffCallActive && gameLoop.sakiBareFlash <= 0.05f
    val beaconColors = if (callLampBeaconActive) callLampBeaconColors else patoColors
    val beaconHot = gameLoop.isFeverActive || gameLoop.sakiBareFlash > 0.05f || staffCallActive

    // Overhead hall data-lamp badge strictly shows the machine's static spec tag;
    // all live in-machine round/RUSH/PUSH state renders authentically inside the 3D LCD.
    val specTagText = machine.typeTag
    val specTagColor = accentColor

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xF40D1020), Color(0xF8050711))
                )
            )
            .border(
                width = if (beaconHot) 1.5.dp else 1.dp,
                brush = Brush.horizontalGradient(patoColors),
                shape = RoundedCornerShape(12.dp)
            )
    ) {
        // Top glowing Parlor Pato-Lamp LED Light Rail
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (beaconHot) 3.dp else 2.dp)
                .background(
                    Brush.horizontalGradient(
                        if (strobePhase > 0.5f) patoColors else patoColors.reversed()
                    )
                )
        )

        // Row 1: Left Pato | 7-Segment Parlor Counters | Framed Mini Slump Graph + 8-Slot Hit History | Right Pato
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PatoBeaconPill(
                colors = beaconColors,
                pulse = strobePhase,
                hot = beaconHot,
                callLampStrobe = callLampBeaconActive
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF03050C))
                    .border(0.8.dp, Color(0x3C6B82B0), RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Uncapped Glowing PachinkoDisplayFont Counters (持ち玉 + Unit Pill, 大当, 連, 回転)
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val creditsFontSize = when {
                        creditUnit.length >= 3 || creditDigits.length >= 7 -> 11.sp
                        creditUnit.isNotEmpty() || creditDigits.length >= 6 -> 12.sp
                        else -> 13.sp
                    }
                    ParlorCounterField(
                        label = "持ち玉",
                        valueText = creditDigits,
                        unitLabel = creditUnit,
                        litColor = if (gameLoop.isFeverActive || creditUnit.isNotEmpty()) Color(0xFFFFEA59) else Color(0xFFF5FBFF),
                        bloomColor = if (gameLoop.isFeverActive || creditUnit.isNotEmpty()) Color(0xFFFF9800) else Color(0xFF70C8FF),
                        fontSize = creditsFontSize
                    )
                    ParlorCounterField(
                        label = "大当",
                        valueText = formatUncappedCount(gameLoop.totalJackpots),
                        litColor = Color(0xFFFF667C),
                        bloomColor = Color(0xFFFF143C),
                        fontSize = 12.sp
                    )
                    ParlorCounterField(
                        label = "連",
                        valueText = formatUncappedCount(gameLoop.feverCombo),
                        litColor = if (gameLoop.feverCombo > 0) Color(0xFFFFDF59) else Color(0xFF7A90B8),
                        bloomColor = if (gameLoop.feverCombo > 0) Color(0xFFFF9800) else Color(0xFF425478),
                        fontSize = 12.sp
                    )
                    ParlorCounterField(
                        label = "回転",
                        valueText = formatUncappedCount(gameLoop.totalSpins),
                        litColor = Color(0xFF56ECFF),
                        bloomColor = Color(0xFF00B8FF),
                        fontSize = 12.sp
                    )
                }

                // Right: Framed Mini Slump Graph + 8-Slot Hit History + Status Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.clickable(onClick = onToggleDataLamp)
                ) {
                    // Framed Slump Graph box with ±0 grid lines
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xFF070C19))
                            .border(0.7.dp, Color(0x38708CC0), RoundedCornerShape(5.dp))
                            .padding(horizontal = 3.dp, vertical = 2.dp)
                    ) {
                        MiniSlumpSparkline(
                            points = dataLamp.slumpHistory,
                            hasActivity = dataLamp.totalBallsSpent > 0 || gameLoop.totalSpins > 0 || gameLoop.totalJackpots > 0,
                            modifier = Modifier.size(width = 52.dp, height = 20.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(specTagColor.copy(alpha = 0.22f))
                                .border(0.8.dp, specTagColor.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = specTagText,
                                color = specTagColor,
                                fontSize = 7.8.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoUiFont,
                                maxLines = 1
                            )
                        }
                        // 8-slot Big-Hit Dot History
                        Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
                            val dots = gameLoop.hitHistoryIsRush.takeLast(8)
                            val pad = (8 - dots.size).coerceAtLeast(0)
                            repeat(pad) {
                                Box(
                                    modifier = Modifier
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x336C82B0))
                                )
                            }
                            dots.forEach { isRush ->
                                Box(
                                    modifier = Modifier
                                        .size(4.5.dp)
                                        .clip(CircleShape)
                                        .background(if (isRush) Color(0xFFFF466E) else Color(0xFF4CE8FF))
                                )
                            }
                        }
                    }
                }
            }

            PatoBeaconPill(
                colors = beaconColors.reversed(),
                pulse = 1f - strobePhase,
                hot = beaconHot,
                callLampStrobe = callLampBeaconActive
            )
        }

        // Row 2: Clean Compact Parlor Controls Strip
        val hasVenueSwitches = onOpenMedalCorner != null || onOpenTelemetryCorner != null
        val ultraCompact = onOpenMedalCorner != null && onOpenTelemetryCorner != null
        val compactControls = hasVenueSwitches
        val rowSpacing = if (ultraCompact) 2.dp else if (compactControls) 2.5.dp else 3.dp
        val chipPadH = if (ultraCompact) 3.5.dp else if (compactControls) 4.dp else 5.dp
        val chipFontSp = if (ultraCompact) 7.8.sp else if (compactControls) 8.2.sp else 8.8.sp
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x7802040B))
                .padding(horizontal = if (compactControls) 4.dp else 5.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(rowSpacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(7.dp))
                        .background(accentColor.copy(alpha = if (showMachineSheet) 0.36f else 0.18f))
                        .border(1.dp, accentColor.copy(alpha = 0.85f), RoundedCornerShape(7.dp))
                        .clickable(onClick = onToggleMachines)
                        .padding(horizontal = if (compactControls) 4.5.dp else 5.5.dp, vertical = 2.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compactControls) 2.5.dp else 3.5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(4.8.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = "${machine.shortTitle} ▾",
                        color = Color.White,
                        fontSize = if (compactControls) 8.5.sp else 9.2.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoDisplayFont,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // P2: Add ▾ chevron to show camera mode is interactive
                ParlorChip(
                    "${cameraMode.label} ▾",
                    active = false,
                    Color(0xFF5AE8FF),
                    onCycleCamera,
                    horizontalPadding = chipPadH,
                    fontSize = chipFontSp
                )
                val customChipLabel = when {
                    ultraCompact && customSettings.specMode == MachineSpecMode.PRACTICE -> "体験"
                    ultraCompact -> "カスタム"
                    customSettings.specMode == MachineSpecMode.PRACTICE -> "体験${customSettings.specChipLabel}"
                    else -> "${customSettings.specChipLabel}·カスタム"
                }
                ParlorChip(
                    customChipLabel,
                    active = showCustomSheet,
                    accentColor,
                    onToggleCustom,
                    horizontalPadding = chipPadH,
                    fontSize = chipFontSp
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(rowSpacing),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onOpenSandUnit != null) {
                    val icAccent = when {
                        staffCallActive -> Color(0xFFFFB020)
                        sandCardInserted -> Color(0xFF34F5A4)
                        else -> Color(0xFFFFB028)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                when {
                                    staffCallActive -> Color(0xFFFFB020).copy(alpha = 0.20f + 0.22f * strobePhase)
                                    showSandUnit -> icAccent.copy(alpha = 0.30f)
                                    else -> icAccent.copy(alpha = 0.16f)
                                }
                            )
                            .border(
                                1.dp,
                                if (staffCallActive) {
                                    Color(0xFFFFF0A0).copy(alpha = 0.55f + 0.45f * strobePhase)
                                } else {
                                    icAccent.copy(alpha = 0.88f)
                                },
                                RoundedCornerShape(7.dp)
                            )
                            .clickable(onClick = onOpenSandUnit)
                            .padding(horizontal = chipPadH, vertical = 2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (staffCallActive && strobePhase > 0.5f) Color(0xFFFFF0A0) else icAccent
                                )
                        )
                        Text(
                            text = "IC",
                            color = if (staffCallActive) Color(0xFFFFF4C2) else Color.White,
                            fontSize = chipFontSp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (onOpenMedalCorner != null) {
                    val medalGold = Color(0xFFFFD046)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0x38FFB824), Color(0x28FF7E18))
                                )
                            )
                            .border(1.dp, medalGold.copy(alpha = 0.88f), RoundedCornerShape(7.dp))
                            .clickable(onClick = onOpenMedalCorner)
                            .padding(horizontal = chipPadH, vertical = 2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0xFFFFF6C2), Color(0xFFFFC228), Color(0xFFB86E08))
                                    )
                                )
                                .border(0.6.dp, Color(0xFFFFF2A8), CircleShape)
                        )
                        Text(
                            text = "メダル",
                            color = Color(0xFFFFF0A8),
                            fontSize = chipFontSp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (onOpenTelemetryCorner != null) {
                    val metricCyan = Color(0xFF1DF5A2)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0x361DF5A2), Color(0x2832E6FF))
                                )
                            )
                            .border(1.dp, metricCyan.copy(alpha = 0.88f), RoundedCornerShape(7.dp))
                            .clickable(onClick = onOpenTelemetryCorner)
                            .padding(horizontal = chipPadH, vertical = 2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(metricCyan)
                        )
                        Text(
                            text = "計測",
                            color = Color(0xFFD6FFF0),
                            fontSize = chipFontSp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                ParlorChip(
                    "グラフ",
                    active = showDataLamp,
                    Color(0xFFFFD466),
                    onToggleDataLamp,
                    horizontalPadding = chipPadH,
                    fontSize = chipFontSp
                )
                ParlorChip(
                    "釘ラボ",
                    active = nailLabOpen,
                    Color(0xFF45D8FF),
                    onToggleNailLab,
                    horizontalPadding = chipPadH,
                    fontSize = chipFontSp
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (!isMuted) Color(0x2E45C9FF) else Color(0x2E24314A))
                        .border(1.dp, if (!isMuted) Color(0xAA45C9FF) else Color(0x336C82AB), RoundedCornerShape(7.dp))
                        .clickable(onClick = onToggleMute)
                        .padding(horizontal = chipPadH, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SpeakerVectorIcon(
                        muted = isMuted,
                        color = if (!isMuted) Color(0xFF66E0FF) else Color(0xFF8396B8),
                        modifier = Modifier.size(if (compactControls) 10.5.dp else 11.5.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (showSettingsSheet || hasUpdateAvailable) Color(0x33FFD046) else Color(0x2E24314A))
                        .border(
                            1.dp,
                            if (showSettingsSheet || hasUpdateAvailable) Color(0xCCFFD046) else Color(0x336C82AB),
                            RoundedCornerShape(7.dp)
                        )
                        .clickable(onClick = onToggleSettings)
                        .padding(horizontal = chipPadH, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GearVectorIcon(
                        color = if (showSettingsSheet || hasUpdateAvailable) Color(0xFFFFDF73) else Color(0xFFB5C3DE),
                        modifier = Modifier.size(if (compactControls) 10.5.dp else 11.5.dp)
                    )
                    if (hasUpdateAvailable) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF365E))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PatoBeaconPill(
    colors: List<Color>,
    pulse: Float,
    hot: Boolean,
    callLampStrobe: Boolean = false
) {
    val glowAlpha = when {
        callLampStrobe -> 0.42f + 0.58f * pulse
        hot -> 0.75f + 0.25f * pulse
        else -> 0.45f + 0.25f * pulse
    }
    val gradientColors = if (callLampStrobe) {
        if (pulse > 0.5f) {
            listOf(Color(0xFFFFF0A0), Color(0xFFFFB020), Color(0xFFFFF0A0))
        } else {
            listOf(Color(0xFFFFB020), Color(0xFFFFF0A0), Color(0xFFFFB020))
        }
    } else {
        colors
    }
    Box(
        modifier = Modifier
            .width(if (hot || callLampStrobe) 6.dp else 4.5.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(
                Brush.verticalGradient(
                    gradientColors.map { it.copy(alpha = glowAlpha) }
                )
            )
            .then(
                if (callLampStrobe) {
                    Modifier.border(
                        width = 0.8.dp,
                        color = Color(0xFFFFF0A0).copy(alpha = 0.35f + 0.65f * pulse),
                        shape = RoundedCornerShape(3.dp)
                    )
                } else {
                    Modifier
                }
            )
    )
}

private val JAPANESE_UNIT_SUFFIXES = listOf(
    "無量大数", "不可思議", "那由他", "阿僧祇", "恒河沙",
    "極", "載", "正", "澗", "溝", "穣", "𥝱", "垓", "京", "兆", "億", "万"
)

private fun resolveCreditsDisplay(
    rawCredits: Int,
    overrideText: String?,
    overrideUnit: String
): Pair<String, String> {
    if (overrideText != null) {
        if (overrideUnit.isNotBlank()) return overrideText to overrideUnit
        val trimmed = overrideText.trim()
        val matchedSuffix = JAPANESE_UNIT_SUFFIXES.firstOrNull { trimmed.endsWith(it) && trimmed.length > it.length }
        if (matchedSuffix != null) {
            return trimmed.removeSuffix(matchedSuffix).trimEnd() to matchedSuffix
        }
        val expIdx = trimmed.indexOf("10^")
        if (expIdx > 0) {
            return trimmed.substring(0, expIdx).trimEnd(' ', '×', 'x', '*') to trimmed.substring(expIdx)
        }
        return trimmed to ""
    }
    return formatFallbackJapaneseCredits(rawCredits.coerceAtLeast(0).toLong())
}

private fun formatFallbackJapaneseCredits(value: Long): Pair<String, String> {
    if (value < 100_000L) {
        return String.format(java.util.Locale.US, "%,d", value) to ""
    }
    val tiers = listOf(
        10_000_000_000_000_000.0 to "京",
        1_000_000_000_000.0 to "兆",
        100_000_000.0 to "億",
        10_000.0 to "万"
    )
    for ((divisor, unit) in tiers) {
        if (value >= divisor) {
            val scaled = value / divisor
            val formatted = when {
                scaled >= 100.0 -> String.format(java.util.Locale.US, "%.0f", scaled)
                else -> String.format(java.util.Locale.US, "%.1f", scaled).removeSuffix(".0")
            }
            return formatted to unit
        }
    }
    return String.format(java.util.Locale.US, "%,d", value) to ""
}

private fun formatUncappedCount(value: Int): String {
    val safe = value.coerceAtLeast(0)
    if (safe < 100_000) return safe.toString()
    val (num, unit) = formatFallbackJapaneseCredits(safe.toLong())
    return "$num$unit"
}

@Composable
private fun ParlorCounterField(
    label: String,
    valueText: String,
    litColor: Color,
    bloomColor: Color,
    fontSize: TextUnit,
    unitLabel: String = ""
) {
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(0.5.dp)) {
        Text(
            text = label,
            color = Color(0xB894ABD6),
            fontSize = 7.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont,
            lineHeight = 8.sp,
            maxLines = 1
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(contentAlignment = Alignment.CenterStart) {
                Text(
                    text = valueText,
                    color = bloomColor.copy(alpha = 0.56f),
                    fontSize = fontSize,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    lineHeight = fontSize,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(x = 0.9.dp, y = 0.9.dp)
                )
                Text(
                    text = valueText,
                    color = litColor,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    lineHeight = fontSize,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (unitLabel.isNotBlank()) {
                val isUltra = unitLabel.length >= 2 || unitLabel in setOf("兆", "京", "垓", "𥝱", "穣", "溝", "澗", "正", "載", "極")
                val pillColors = if (isUltra) {
                    listOf(Color(0xFFFF164E), Color(0xFFFF9800), Color(0xFFAA28FF))
                } else {
                    listOf(Color(0xFFD9163C), Color(0xFFFF8C00))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Brush.horizontalGradient(pillColors))
                        .border(0.9.dp, Color(0xFFFFF099), RoundedCornerShape(4.dp))
                        .padding(horizontal = 3.5.dp, vertical = 0.5.dp)
                ) {
                    Text(
                        text = unitLabel,
                        color = Color(0xFFFFFCE0),
                        fontSize = if (unitLabel.length >= 3) 7.2.sp else 8.2.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = PachinkoImpactFont,
                        lineHeight = 9.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniSlumpSparkline(
    points: List<Int>,
    hasActivity: Boolean = true,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h * 0.5f
        // Subtle vertical parlor graph grid
        for (i in 1..3) {
            val gx = w * (i / 4f)
            drawLine(Color(0x227894C4), Offset(gx, 0f), Offset(gx, h), strokeWidth = 0.8f)
        }
        // ±0 horizontal baseline
        drawLine(Color(0x558AA4D4), Offset(0f, midY), Offset(w, midY), strokeWidth = 1f)
        if (!hasActivity || points.size < 2) return@Canvas
        val maxAbs = maxOf(80, points.maxOfOrNull { abs(it) } ?: 80).toFloat()
        val lineCol = if (points.last() >= 0) Color(0xFF3BE8B0) else Color(0xFFFF5274)
        val path = Path()
        val fill = Path()
        points.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (points.size - 1).toFloat()) * w
            val y = (midY - (v / maxAbs) * (h * 0.44f)).coerceIn(1.5f, h - 1.5f)
            if (idx == 0) {
                path.moveTo(x, y)
                fill.moveTo(x, midY)
                fill.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, midY)
        fill.close()
        drawPath(fill, lineCol.copy(alpha = 0.22f))
        drawPath(path, lineCol, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun SpeakerVectorIcon(muted: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.08f, h * 0.34f)
            lineTo(w * 0.32f, h * 0.34f)
            lineTo(w * 0.58f, h * 0.14f)
            lineTo(w * 0.58f, h * 0.86f)
            lineTo(w * 0.32f, h * 0.66f)
            lineTo(w * 0.08f, h * 0.66f)
            close()
        }
        drawPath(body, color)
        if (muted) {
            drawLine(color, Offset(w * 0.70f, h * 0.28f), Offset(w * 0.96f, h * 0.72f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.96f, h * 0.28f), Offset(w * 0.70f, h * 0.72f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        } else {
            drawArc(
                color = color,
                startAngle = -42f,
                sweepAngle = 84f,
                useCenter = false,
                topLeft = Offset(w * 0.46f, h * 0.24f),
                size = Size(w * 0.36f, h * 0.52f),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = -48f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(w * 0.52f, h * 0.10f),
                size = Size(w * 0.46f, h * 0.80f),
                style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun GearVectorIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerR = size.minDimension * 0.46f
        val innerR = size.minDimension * 0.31f
        val holeR = size.minDimension * 0.17f
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            drawLine(
                color = color,
                start = Offset(cx + (innerR * 0.85f * cos(a)).toFloat(), cy + (innerR * 0.85f * sin(a)).toFloat()),
                end = Offset(cx + (outerR * cos(a)).toFloat(), cy + (outerR * sin(a)).toFloat()),
                strokeWidth = 1.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawCircle(color = color, radius = innerR, center = Offset(cx, cy), style = Stroke(width = 1.7.dp.toPx()))
        drawCircle(color = color.copy(alpha = 0.35f), radius = holeR, center = Offset(cx, cy))
    }
}

@Composable
private fun ParlorChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    horizontalPadding: Dp = 5.dp,
    fontSize: TextUnit = 8.8.sp
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent.copy(alpha = 0.26f) else Color(0x2E24314A))
            .border(1.dp, if (active) accent.copy(alpha = 0.82f) else Color(0x336C82AB), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 2.5.dp)
    ) {
        Text(
            text = label,
            color = if (active) Color.White else Color(0xFFC4D2EC),
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = PachinkoUiFont,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * 22-Machine Horizontal Scrollable Parlor Island ("VZone パチンコ島 · 台移動"):
 * Wider cards so full titles never truncate, theme top color stripe,
 * and dynamic page indicator dots below to telegraph swipeability!
 */
@Composable
fun MachineSelectorSheet(
    currentId: MachineId,
    lifetimeRecords: Map<MachineId, MachineLifetimeRecord> = emptyMap(),
    onSelectMachine: (MachineId) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val machines = PachinkoMachineCatalog.machines
    val seatedIndex = machines.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = seatedIndex)
    LaunchedEffect(currentId) {
        listState.scrollToItem(seatedIndex)
    }
    val activeDot = when {
        !listState.canScrollForward -> machines.lastIndex
        !listState.canScrollBackward -> 0
        else -> {
            val layout = listState.layoutInfo
            val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { item ->
                kotlin.math.abs((item.offset + item.size / 2) - viewportCenter)
            }?.index?.coerceIn(0, machines.lastIndex) ?: listState.firstVisibleItemIndex.coerceIn(0, machines.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFA070B18))
            .border(1.4.dp, Color(0xAAFFD046), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "VZone パチンコ島 · 台移動（${machines.size}機種稼働中）",
                    color = Color(0xFFFFDA5C),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                Text(
                    text = "横スワイプで全${machines.size}機種の3D筐体・専用役物・PUSH・BGMを即切替",
                    color = Color(0xFF9AB0D6),
                    fontSize = 9.5.sp,
                    fontFamily = PachinkoUiFont
                )
            }
            Text(
                text = "閉じる ✕",
                color = Color(0xFFC4D6F5),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x382B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(machines, key = { it.id.name }) { m ->
                val selected = m.id == currentId
                val accent = Color(m.theme.accentHex)
                val sec = Color(m.theme.secondaryHex)
                Column(
                    modifier = Modifier
                        .width(228.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (selected) Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), sec.copy(alpha = 0.14f), Color(0xFF0A0F20)))
                            else Brush.verticalGradient(listOf(Color(0xFF131A30), Color(0xFF0A0E1C)))
                        )
                        .border(
                            width = if (selected) 1.6.dp else 1.dp,
                            brush = if (selected) Brush.horizontalGradient(listOf(accent, sec)) else Brush.horizontalGradient(listOf(Color(0x4C657CA6), Color(0x4C657CA6))),
                            shape = RoundedCornerShape(13.dp)
                        )
                        .clickable {
                            onSelectMachine(m.id)
                            onClose()
                        }
                ) {
                    // Top theme metallic color bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Brush.horizontalGradient(listOf(accent, sec)))
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val emblemMark = when (m.id) {
                            MachineId.ONIGAKARI_2 -> "✦"
                            MachineId.EVA_IMPACT -> "⬡"
                            MachineId.GARO_GOLD -> "⚔"
                            MachineId.OCEAN_PARADISE -> "◎"
                            MachineId.NEON_CYBER -> "▲"
                            MachineId.HANEMONO_CLASSIC -> "V"
                            MachineId.HAOU_FIST -> "★"
                            MachineId.LUPIN_TRIGGER -> "♦"
                            MachineId.SENGOKU_ZAN -> "斬"
                            MachineId.STELLAR_ANGEL -> "∞"
                            MachineId.RAIJIN_GOD -> "⚡"
                            MachineId.DRAGON_PHOENIX -> "Ω"
                            MachineId.CRIMSON_VALKYRIE -> "❖"
                            MachineId.ROYAL_PHARAOH -> "☀"
                            MachineId.PRISM_AURORA -> "◈"
                            MachineId.ABYSSAL_TIDE -> "Ψ"
                            MachineId.SOLAR_EMPEROR -> "☼"
                            MachineId.CYBER_KRUUN -> "⬡"
                            MachineId.COSMIC_LEVIATHAN -> "☆"
                            MachineId.MIDNIGHT_JAZZ_CASINO -> "♠"
                            MachineId.CHRONOS_OVERDRIVE -> "✦"
                            MachineId.GOLD_TOWER_DESTINY -> "♛"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.24f))
                                        .border(1.dp, accent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = emblemMark,
                                        color = accent,
                                        fontSize = 8.8.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = PachinkoDisplayFont
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Brush.horizontalGradient(listOf(accent, sec)))
                                        .padding(horizontal = 4.5.dp, vertical = 1.8.dp)
                                ) {
                                    Text(
                                        text = m.typeTag,
                                        color = Color(0xFF070A14),
                                        fontSize = 7.8.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = PachinkoUiFont,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(accent.copy(alpha = 0.16f))
                                        .border(0.8.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = m.id.playfieldArch.badgeLabel,
                                        color = accent.copy(alpha = 0.96f),
                                        fontSize = 7.4.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = PachinkoUiFont,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Text(
                                text = if (selected) "● 着席中" else "着席 ▶",
                                color = if (selected) accent else Color(0xFFC4D6F5),
                                fontSize = 8.4.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoUiFont,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Text(
                            text = m.title,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoDisplayFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = m.subtitle,
                            color = Color(0xFFAEC0E0),
                            fontSize = 8.8.sp,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = m.specBadge,
                            color = accent,
                            fontSize = 8.8.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoDisplayFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val rec = lifetimeRecords[m.id]
                        val hasHistory = rec != null && (rec.totalJackpots > 0 || rec.totalSpins > 0)
                        Text(
                            text = if (hasHistory) "通算 BB${rec.totalJackpots} · 最大${rec.maxCombo}連" else "初打ち待機中 · 履歴なし",
                            color = if (hasHistory) Color(0xFFFFE078) else Color(0x668DA2CC),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 22-dot page indicator synchronized strictly with horizontal scroll position
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.5.dp), verticalAlignment = Alignment.CenterVertically) {
                machines.forEachIndexed { idx, m ->
                    val isNear = idx == activeDot
                    val isSeated = m.id == currentId
                    Box(
                        modifier = Modifier
                            .size(width = if (isNear) 10.dp else 4.5.dp, height = 4.5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isNear -> Color(m.theme.accentHex)
                                    isSeated -> Color(m.theme.accentHex).copy(alpha = 0.55f)
                                    else -> Color(0x44859CC4)
                                }
                            )
                    )
                }
            }
        }
    }
}

/**
 * Upgraded Custom, RUSH Style & Instant Practice Showcase Drawer.
 */
@Composable
fun ParlorCustomSheet(
    settings: GameCustomSettings,
    bgmOverrideIndex: Int = -1,
    bgmVolume: Float = 1.0f,
    sfxVolume: Float = 1.0f,
    onSelectBgmOverride: (Int) -> Unit = {},
    onChangeBgmVolume: (Float) -> Unit = {},
    onChangeSfxVolume: (Float) -> Unit = {},
    onUpdate: (GameCustomSettings) -> Unit,
    onTriggerPracticeShowcase: () -> Unit,
    onClose: () -> Unit,
    trajectoryGuideEnabled: Boolean = false,
    onToggleTrajectoryGuide: () -> Unit = {},
    onTriggerPracticeZenkaiten: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val m = settings.machine
    val accent = Color(m.theme.accentHex)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFA070B18))
            .border(1.3.dp, accent.copy(alpha = 0.76f), RoundedCornerShape(16.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${m.title} · 実戦カスタム",
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = m.specBadge,
                    color = Color(0xFF93A8CE),
                    fontSize = 9.5.sp,
                    fontFamily = PachinkoUiFont,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "閉じる ✕",
                color = Color(0xFFBBD0F0),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x332B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                MachineSpecMode.entries.forEach { mode ->
                    val selected = settings.specMode == mode
                    val modeTitle = if (m.id.isHanemono) {
                        if (mode == MachineSpecMode.PRACTICE) "体験開放モード" else "実機物理Vモード"
                    } else {
                        mode.label
                    }
                    val probLabel = if (m.id.isHanemono) {
                        if (mode == MachineSpecMode.PRACTICE) "激アツ演習OK · 物理V専用" else "デジタル0% · 物理V専用"
                    } else {
                        val rawDenom = if (mode == MachineSpecMode.PRACTICE) {
                            1f / m.practiceNormalProb
                        } else {
                            1f / m.authenticNormalProb
                        }
                        val denomRounded = (rawDenom * 10f).roundToInt() / 10f
                        val denomStr = if (abs(denomRounded - denomRounded.roundToInt()) < 0.05f) {
                            denomRounded.roundToInt().toString()
                        } else {
                            String.format(java.util.Locale.US, "%.1f", denomRounded)
                        }
                        if (mode == MachineSpecMode.PRACTICE) {
                            "体験確率 1/$denomStr"
                        } else {
                            "実機確率 1/$denomStr"
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) accent.copy(alpha = 0.24f) else Color(0xFF0E1528))
                            .border(1.2.dp, if (selected) accent else Color(0x33657CA6), RoundedCornerShape(10.dp))
                            .clickable { onUpdate(settings.copy(specMode = mode)) }
                            .padding(horizontal = 9.dp, vertical = 7.dp)
                    ) {
                        Text(modeTitle, color = if (selected) Color.White else Color(0xFFD0DCF2), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = PachinkoUiFont)
                        Text(probLabel, color = if (selected) accent else Color(0xFF8CA0C4), fontSize = 10.sp, fontFamily = PachinkoDisplayFont)
                    }
                }
            }

            if (m.id.isHanemono) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0x28FFD046))
                        .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "✦ 物理64°機械羽根 · 実3D 3穴クルーン · 物理V入賞専用機",
                        color = Color(0xFFFFE580),
                        fontSize = 9.8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PachinkoUiFont
                    )
                    Text(
                        text = "1/2チャッカー → 羽根開放 → 中央V穴落下で16R大当り（デジタル抽選なし）",
                        color = Color(0xFFBBD0F0),
                        fontSize = 8.8.sp,
                        fontFamily = PachinkoUiFont
                    )
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    RushStyle.entries.forEach { style ->
                        val selected = settings.rushStyle == style
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) Color(0x38FFD046) else Color(0xFF0E1528))
                                .border(1.dp, if (selected) Color(0xFFFFD046) else Color(0x33657CA6), RoundedCornerShape(9.dp))
                                .clickable { onUpdate(settings.copy(rushStyle = style)) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(style.label, color = if (selected) Color(0xFFFFE066) else Color(0xFFC5D4EE), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = PachinkoUiFont)
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.5.dp)) {
                TogglePill("先バレ", settings.sakiBareEnabled, Color(0xFFFF365E), Modifier.weight(1f)) {
                    onUpdate(settings.copy(sakiBareEnabled = !settings.sakiBareEnabled))
                }
                TogglePill("落ちブル", settings.ochiburuEnabled, Color(0xFFFFC847), Modifier.weight(1f)) {
                    onUpdate(settings.copy(ochiburuEnabled = !settings.ochiburuEnabled))
                }
                TogglePill("BGM", settings.bgmEnabled, Color(0xFF45D8FF), Modifier.weight(1f)) {
                    onUpdate(settings.copy(bgmEnabled = !settings.bgmEnabled))
                }
                TogglePill("弾道", trajectoryGuideEnabled, Color(0xFF3BE8B0), Modifier.weight(1f), onToggleTrajectoryGuide)
            }

            // Real-Machine 先バレ信頼度モード Selector (visible whenever 先バレ is ON)
            AnimatedVisibility(visible = settings.sakiBareEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0C1223))
                        .border(0.9.dp, Color(0x55FF365E), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "先バレ信頼度",
                            color = Color(0xFFFF8EA4),
                            fontSize = 8.8.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = settings.sakiBareReliability.desc,
                            color = Color(0xFF9EB4DA),
                            fontSize = 8.0.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = PachinkoUiFont,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SakiBareReliability.entries.forEach { mode ->
                            val selected = settings.sakiBareReliability == mode
                            val chipAccent = when (mode) {
                                SakiBareReliability.STANDARD_40 -> Color(0xFFFF365E)
                                SakiBareReliability.HOT_90 -> Color(0xFFFF9624)
                                SakiBareReliability.CERTAIN_100 -> Color(0xFFFFD84A)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (selected) chipAccent.copy(alpha = 0.28f) else Color(0xFF10182E))
                                    .border(
                                        1.dp,
                                        if (selected) chipAccent else Color(0x33657CA6),
                                        RoundedCornerShape(7.dp)
                                    )
                                    .clickable { onUpdate(settings.copy(sakiBareReliability = mode)) }
                                    .padding(horizontal = 4.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) Color.White else Color(0xFFB8C9E6),
                                    fontSize = 9.0.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = PachinkoDisplayFont,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Interactive 22-Genre Oboe BGM Jukebox Selector (header 機種標準 toggle + balanced 4×4 + 2×3 rows!)
            Column(verticalArrangement = Arrangement.spacedBy(3.5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "♪ BGM ジュークボックス（全${PachinkoMachineCatalog.machines.size}ジャンル独立切替）",
                        color = Color(0xFF9EB6DE),
                        fontSize = 8.9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                    val autoSelected = bgmOverrideIndex == -1
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (autoSelected) Color(0x3845D8FF) else Color(0xFF0E1528))
                            .border(
                                1.dp,
                                if (autoSelected) Color(0xFF45D8FF) else Color(0x33657CA6),
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { onSelectBgmOverride(-1) }
                            .padding(horizontal = 7.dp, vertical = 2.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (autoSelected) "● 機種標準" else "機種標準",
                            color = if (autoSelected) Color(0xFF96EEFF) else Color(0xFFC0D0EA),
                            fontSize = 8.2.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = PachinkoUiFont
                        )
                    }
                }
                val jukeboxTracks = listOf(
                    0 to "鬼トランス",
                    1 to "交響機神",
                    2 to "聖騎士ﾒﾀﾙ",
                    3 to "南国サンバ",
                    4 to "共鳴シンセ",
                    5 to "羽根ジャズ",
                    6 to "覇王ロック",
                    7 to "怪盗ジャズ",
                    8 to "戦国和楽",
                    9 to "聖堂交響",
                    10 to "雷神EDM",
                    11 to "龍凰交響",
                    12 to "紅蓮ユーロ",
                    13 to "ファラオ",
                    14 to "虹彩ユーロ",
                    15 to "深海DnB",
                    16 to "☀ 太陽賛歌",
                    17 to "⬡ 電脳曲",
                    18 to "☆ 星海交響",
                    19 to "♠ 紅玉爵士",
                    20 to "✦ 時空交響",
                    21 to "♛ 運命交響"
                )
                // Clean balanced rows for ALL 22 Oboe C++20 synth genres:
                // 4 full 4-column rows (0..15) + 2 full 3-column rows for wider symbol-badged flagships (16..21) — zero orphan rows!
                val jukeboxRows = jukeboxTracks.take(16).chunked(4) + jukeboxTracks.drop(16).chunked(3)
                jukeboxRows.forEach { rowTracks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rowTracks.forEach { (trackIdx, label) ->
                            val selected = bgmOverrideIndex == trackIdx
                            val isMachineNative = bgmOverrideIndex == -1 && trackIdx == m.id.themeIndex
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(
                                        when {
                                            selected -> Color(0x3845D8FF)
                                            isMachineNative -> Color(0x28FFD046)
                                            else -> Color(0xFF0E1528)
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            selected -> Color(0xFF45D8FF)
                                            isMachineNative -> Color(0xCCFFD046)
                                            else -> Color(0x33657CA6)
                                        },
                                        RoundedCornerShape(7.dp)
                                    )
                                    .clickable { onSelectBgmOverride(trackIdx) }
                                    .padding(horizontal = 2.5.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isMachineNative) "★ $label" else label,
                                    color = when {
                                        selected -> Color(0xFF96EEFF)
                                        isMachineNative -> Color(0xFFFFE680)
                                        else -> Color(0xFFC0D0EA)
                                    },
                                    fontSize = if (isMachineNative) 7.5.sp else 7.9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = PachinkoUiFont,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFF090F1E))
                        .border(0.8.dp, Color(0x26657CA6), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "全${jukeboxTracks.size}曲 · Oboe C++20 生シンセ",
                        color = Color(0xFF8AA4CF),
                        fontSize = 8.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Independent Hardware LED Volume Mixer (BGM vs Physical Pin/Ball/Gimmick SFX)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ParlorLedVolumeMeter(
                    label = "BGM音量",
                    value = bgmVolume,
                    accent = Color(0xFF45D8FF),
                    onChange = onChangeBgmVolume,
                    modifier = Modifier.weight(1f)
                )
                ParlorLedVolumeMeter(
                    label = "SE・釘音",
                    value = sfxVolume,
                    accent = Color(0xFFFFD046),
                    onChange = onChangeSfxVolume,
                    modifier = Modifier.weight(1f)
                )
            }

            if (settings.specMode == MachineSpecMode.PRACTICE) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Brush.horizontalGradient(listOf(Color(0xE0D41446), Color(0xE0FF9614))))
                                .border(1.2.dp, Color(0xFFFFE57F), RoundedCornerShape(11.dp))
                                .clickable {
                                    onTriggerPracticeShowcase()
                                    onClose()
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "激アツ実戦演習",
                                color = Color.White,
                                fontSize = 9.8.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoImpactFont,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xE86C24FF), Color(0xE8C832B4), Color(0xE8FFB828))
                                    )
                                )
                                .border(1.2.dp, Color(0xFFFFE57F), RoundedCornerShape(11.dp))
                                .clickable {
                                    onTriggerPracticeZenkaiten()
                                    onClose()
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "★ 全回転演習",
                                color = Color(0xFFFFFBE0),
                                fontSize = 9.8.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = PachinkoImpactFont,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = "※練習専用 · 戦績・実績には非加算",
                        color = Color(0xFF8EA5CE),
                        fontSize = 8.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0D1426))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "実機スペック稼働中 · 強制演習ロック（正統ホール記録モード）",
                        color = accent.copy(alpha = 0.90f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }
            }
        }
    }
}

/**
 * Clean Consolidated Parlor Settings Sheet (accessible via ⚙ Gear Icon).
 */
@Composable
fun ParlorSettingsSheet(
    fps: Int,
    frameTimeP95Ms: Float = 16.7f,
    versionName: String,
    hasUpdateAvailable: Boolean,
    gyroEnabled: Boolean,
    freeOrbitEnabled: Boolean,
    isMuted: Boolean = false,
    onToggleGyro: () -> Unit,
    onToggleFreeOrbit: () -> Unit,
    onTestSakiBare: () -> Unit = {},
    onTestBlackout: () -> Unit = {},
    onTestFever: () -> Unit = {},
    onTestRainbow: () -> Unit = {},
    onOpenUpdater: () -> Unit,
    onResetMachine: () -> Unit,
    onClose: () -> Unit,
    turboHaptics: Boolean = true,
    onToggleTurboHaptics: () -> Unit = {},
    parlorAmbienceEnabled: Boolean = true,
    onToggleParlorAmbience: () -> Unit = {},
    trajectoryGuideEnabled: Boolean = false,
    onToggleTrajectoryGuide: () -> Unit = {},
    onTestZenkaiten: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFA070B18))
            .border(1.2.dp, Color(0x886E95D6), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "VZone システム設定 · 診断",
                    color = Color(0xFFEAF1FF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                val p95Text = String.format(java.util.Locale.US, "%.1f", frameTimeP95Ms)
                Text(
                    text = "v$versionName · 実測 ${fps} FPS (P95 ${p95Text}ms) · 480Hz C++20",
                    color = if (fps >= 50) Color(0xFF47E6B1) else Color(0xFFFFAA44),
                    fontSize = 9.5.sp,
                    fontFamily = PachinkoUiFont
                )
            }
            Text(
                text = "閉じる ✕",
                color = Color(0xFFBBD0F0),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x332B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsToggleTile("3Dジャイロ", gyroEnabled, Color(0xFF45D8FF), Modifier.weight(1f), onToggleGyro)
            SettingsToggleTile("1本指回転", freeOrbitEnabled, Color(0xFFFFC847), Modifier.weight(1f), onToggleFreeOrbit)
            SettingsToggleTile("爆振ハプティクス", turboHaptics, Color(0xFFFF365E), Modifier.weight(1f), onToggleTurboHaptics)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsToggleTile("ホール環境音", parlorAmbienceEnabled, Color(0xFF3BE8B0), Modifier.weight(1f), onToggleParlorAmbience)
            SettingsToggleTile("3D弾道ガイド", trajectoryGuideEnabled, Color(0xFFFFB020), Modifier.weight(1f), onToggleTrajectoryGuide)
        }

        // Interactive Real-Hardware Parlor Soundboard (fires current machine's native Oboe DSP SFX + haptics)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "♪ 実機サウンドテスト（Oboe 生シンセ即試聴）",
                    color = Color(0xFF9EB6DE),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PachinkoUiFont
                )
                if (isMuted) {
                    Text(
                        text = "※ミュート中",
                        color = Color(0xFFFF6E8A),
                        fontSize = 8.4.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SoundTestButton("▶ 先バレ", Color(0xFFFF365E), Modifier.weight(1f), onTestSakiBare)
                SoundTestButton("▶ プチュン", Color(0xFF9E7BFF), Modifier.weight(1f), onTestBlackout)
                SoundTestButton("▶ 大当り曲", Color(0xFFFFD046), Modifier.weight(1f), onTestFever)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                SoundTestButton("▶ 超昇格", Color(0xFF3BE8B0), Modifier.weight(1f), onTestRainbow)
                SoundTestButton("▶ 全回転", Color(0xFFFF72D2), Modifier.weight(1f), onTestZenkaiten)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (hasUpdateAvailable) Color(0x38FFD046) else Color(0xFF0E1528))
                    .border(
                        1.1.dp,
                        if (hasUpdateAvailable) Color(0xFFFFD046) else Color(0x447B96C7),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        onClose()
                        onOpenUpdater()
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (hasUpdateAvailable) "新バージョンあり · 更新 ▶" else "GitHub アップデート確認",
                    color = if (hasUpdateAvailable) Color(0xFFFFE57F) else Color(0xFFDCE6FA),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoUiFont
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33FF365E))
                    .border(1.1.dp, Color(0xAAFF365E), RoundedCornerShape(10.dp))
                    .clickable {
                        onResetMachine()
                        onClose()
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "台リセット",
                    color = Color(0xFFFFB0C0),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoUiFont
                )
            }
        }
    }
}

@Composable
private fun SoundTestButton(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 8.8.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = PachinkoUiFont,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsToggleTile(
    label: String,
    enabled: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (enabled) accent.copy(alpha = 0.20f) else Color(0xFF0E1528))
            .border(1.dp, if (enabled) accent else Color(0x33657CA6), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(5.5.dp)
                    .clip(CircleShape)
                    .background(if (enabled) accent else Color(0xFF3A4966))
            )
            Text(
                text = if (enabled) "ON" else "OFF",
                color = if (enabled) accent else Color(0xFF647594),
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Black,
                fontFamily = PachinkoDisplayFont,
                maxLines = 1,
                softWrap = false
            )
        }
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0xFF93A6C8),
            fontSize = 9.2.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TogglePill(
    label: String,
    enabled: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (enabled) accent.copy(alpha = 0.22f) else Color(0xFF0E1528))
            .border(1.dp, if (enabled) accent else Color(0x33657CA6), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0xFF93A6C8),
            fontSize = 9.2.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PachinkoUiFont,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (enabled) "ON" else "OFF",
            color = if (enabled) accent else Color(0xFF647594),
            fontSize = 8.2.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoDisplayFont,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Clean 5-bar left-to-right hardware LED volume meter (20%, 40%, 60%, 80%, 100%)
 * paired with an explicit MUTE chip (0%) — at 100% ALL 5/5 bars light solidly!
 */
@Composable
private fun ParlorLedVolumeMeter(
    label: String,
    value: Float,
    accent: Color,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val barLevels = floatArrayOf(0.20f, 0.40f, 0.60f, 0.80f, 1.00f)
    val clampedVal = value.coerceIn(0f, 1.0f)
    val pct = (clampedVal * 100f).roundToInt()
    val isMuted = pct <= 1
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFF0D1426))
            .border(1.dp, Color(0x33657CA6), RoundedCornerShape(9.dp))
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Color(0xFFAEC2E6),
                fontSize = 8.8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isMuted) "OFF" else "$pct%",
                    color = if (isMuted) Color(0xFFFF5E7E) else accent,
                    fontSize = 8.8.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isMuted) Color(0x44FF365E) else Color(0x28263554))
                        .border(0.8.dp, if (isMuted) Color(0xFFFF5E7E) else Color(0x446C82B0), RoundedCornerShape(4.dp))
                        .clickable { onChange(if (isMuted) 1.0f else 0f) }
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (isMuted) "戻す" else "消音",
                        color = if (isMuted) Color(0xFFFFB8C8) else Color(0xFF9EB4D8),
                        fontSize = 7.2.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.5.dp)
        ) {
            barLevels.forEach { level ->
                val lit = !isMuted && clampedVal >= level - 0.04f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (lit) accent else Color(0xFF1D273D))
                        .clickable { onChange(level) }
                )
            }
        }
    }
}
