package com.vzone.pachinko.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.game.DataLampSnapshot
import com.vzone.pachinko.game.ParlorTrophy
import kotlin.math.abs

/**
 * Parlor-style dark-glass Data Lamp overlay showing live 回転率 (/1,000円),
 * Kruun entries, V-Zone hits, Max RUSH chain, net balance, Slump Graph, and Hall Trophy Cabinet.
 */
@Composable
fun DataLampOverlay(
    stats: DataLampSnapshot,
    unlockedTrophies: Set<ParlorTrophy> = emptySet(),
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFA070B18))
            .border(1.3.dp, Color(0x777EA8FF), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "BiGMO データカウンター · 差玉スランプ",
                color = Color(0xFFFFD466),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Text(
                text = "閉じる ✕",
                color = Color(0xFF9EB2D6),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x332B3A59))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LampStatCell("回転率 /1k", "%.1f".format(stats.spinsPer1k), Color(0xFF45D2FF))
            LampStatCell("総回転", "${stats.totalSpins}", Color(0xFFFF5A7E))
            LampStatCell("スルー", "${stats.kruunEntries}", Color(0xFFC29BFF))
            LampStatCell("入賞/V", "${stats.vZoneHits}", Color(0xFFFFC847))
            LampStatCell("最大連", "${stats.maxRushChain}連", Color(0xFF3BE8B0))
        }

        // Slump Graph (差玉推移)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF050812))
                .border(1.dp, Color(0x28647CA8), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "スランプグラフ (差玉)",
                    color = Color(0xFF8EA4CC),
                    fontSize = 10.sp
                )
                val sign = if (stats.netBalanceBalls >= 0) "+" else ""
                Text(
                    text = "$sign${stats.netBalanceBalls} 玉 (${stats.totalBallsSpent}発打込)",
                    color = if (stats.netBalanceBalls >= 0) Color(0xFF3BE8B0) else Color(0xFFFF5E7E),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }

            SlumpGraphCanvas(
                points = stats.slumpHistory,
                hasActivity = stats.totalBallsSpent > 0 || stats.totalSpins > 0 || stats.vZoneHits > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
            )
        }

        // Hall Achievement Trophy Cabinet (6 persistent parlor trophies!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF050812))
                .border(1.dp, Color(0x33FFD046), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "VZone ホール実績トロフィー",
                    color = Color(0xFFFFD966),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "${unlockedTrophies.size} / ${ParlorTrophy.entries.size} 獲得",
                    color = Color(0xFF66FFB2),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            val rows = ParlorTrophy.entries.chunked(3)
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowItems.forEach { trophy ->
                        val unlocked = trophy in unlockedTrophies
                        val col = Color(trophy.accentHex)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (unlocked) col.copy(alpha = 0.18f) else Color(0xFF0D1322))
                                .border(
                                    0.9.dp,
                                    if (unlocked) col.copy(alpha = 0.85f) else Color(0x28647CA8),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(if (unlocked) col else Color(0xFF1A2236)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (unlocked) trophy.badgeIcon else "?",
                                    color = if (unlocked) Color(0xFF090C14) else Color(0xFF5D7094),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = trophy.title,
                                    color = if (unlocked) Color.White else Color(0xFF93A6C8),
                                    fontSize = 8.4.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = trophy.desc,
                                    color = if (unlocked) col.copy(alpha = 0.92f) else Color(0xFF5D7094),
                                    fontSize = 6.8.sp,
                                    lineHeight = 8.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LampStatCell(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = Color(0xFF8C9EC2),
            fontSize = 9.sp
        )
        Text(
            text = value,
            color = color,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun SlumpGraphCanvas(
    points: List<Int>,
    hasActivity: Boolean = true,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val maxAbs = maxOf(120, points.maxOfOrNull { abs(it) } ?: 120).toFloat()
        val midY = h * 0.5f

        // Crisp parlor reference gridlines (25% / 75% + vertical quadrants)
        drawLine(Color(0x227894C4), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), strokeWidth = 0.8f)
        drawLine(Color(0x227894C4), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), strokeWidth = 0.8f)
        for (i in 1..3) {
            val gx = w * (i / 4f)
            drawLine(Color(0x1E7894C4), Offset(gx, 0f), Offset(gx, h), strokeWidth = 0.8f)
        }

        // ±0 horizontal baseline
        drawLine(
            color = Color(0x668AA4D4),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.3f
        )

        if (!hasActivity || points.size < 2) return@Canvas

        val lineColor = if (points.last() >= 0) Color(0xFF3BE8B0) else Color(0xFFFF4F73)
        val linePath = Path()
        val fillPath = Path()

        points.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (points.size - 1).toFloat()) * w
            val y = (midY - (v / maxAbs) * (h * 0.44f)).coerceIn(3f, h - 3f)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, midY)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, midY)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}
