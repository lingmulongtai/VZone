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
import kotlin.math.abs

/**
 * Parlor-style dark-glass Data Lamp overlay showing live 回転率 (/1,000円),
 * Kruun entries, V-Zone hits, Max RUSH chain, net balance, and live Slump Graph sparkline.
 */
@Composable
fun DataLampOverlay(
    stats: DataLampSnapshot,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xEB080C18))
            .border(1.2.dp, Color(0x557EA8FF), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DATA LAMP · SOVEREIGN EDITION",
                color = Color(0xFFFFD466),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp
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
            LampStatCell("ヘソ回転", "${stats.totalSpins}", Color(0xFFFF5A7E))
            LampStatCell("クルーン", "${stats.kruunEntries}", Color(0xFFC29BFF))
            LampStatCell("V入賞", "${stats.vZoneHits}", Color(0xFFFFC847))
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
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
            )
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
private fun SlumpGraphCanvas(points: List<Int>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val maxAbs = maxOf(120, points.maxOfOrNull { abs(it) } ?: 120).toFloat()
        val midY = h * 0.5f

        // Zero baseline
        drawLine(
            color = Color(0x44859CC4),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.2f
        )

        if (points.size < 2) return@Canvas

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
