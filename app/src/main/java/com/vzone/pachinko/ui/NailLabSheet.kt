package com.vzone.pachinko.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vzone.pachinko.game.NailLabGroup
import com.vzone.pachinko.game.NailLabState
import com.vzone.pachinko.game.NailPreset

/**
 * Interactive 0.1 mm Precision Nail Tuning Lab ("釘調整ラボ").
 * Docked compactly at the bottom so the user watches the actual 3D brass nails shift live
 * with luminous cyan highlight rings on the playfield above!
 */
@Composable
fun NailLabSheet(
    state: NailLabState,
    spinsPer1k: Float,
    onSelectGroup: (NailLabGroup) -> Unit,
    onNudge: (NailLabGroup, Float) -> Unit,
    onApplyPreset: (NailPreset) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeVal = state.currentValueMm()
    val sign = if (activeVal >= 0f) "+" else ""

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF0080D1A))
            .border(1.2.dp, Color(0x6638D6FF), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Header + live rotation rate
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "釘調整ラボ · 0.1 mm 精密調整",
                    color = Color(0xFF45D8FF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                Text(
                    text = "現在回転率 %.1f /1k · 盤面のシアンリングが調整対象".format(spinsPer1k),
                    color = Color(0xFF8EA4CC),
                    fontSize = 9.sp,
                    fontFamily = PachinkoUiFont
                )
            }
            Text(
                text = "完了 ✕",
                color = Color(0xFFD8E4FF),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PachinkoUiFont,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x442B3E61))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        // Nail group selector tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NailLabGroup.entries.forEach { group ->
                val selected = group == state.selectedGroup
                val delta = state.currentValueMm(group)
                val dSign = if (delta >= 0f) "+" else ""
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0x3838D6FF) else Color(0xFF0E1528))
                        .border(
                            1.dp,
                            if (selected) Color(0xFF45D8FF) else Color(0x33647CA8),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectGroup(group) }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = group.label,
                        color = if (selected) Color.White else Color(0xFFB4C5E4),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PachinkoUiFont
                    )
                    Text(
                        text = "$dSign%.1fmm".format(delta),
                        color = when {
                            delta > 0.05f -> Color(0xFF3BE8B0)
                            delta < -0.05f -> Color(0xFFFF5A7E)
                            else -> Color(0xFF8EA4CC)
                        },
                        fontSize = 10.sp,
                        fontFamily = PachinkoDisplayFont,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Precision 0.1 mm hammer stepper row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF050914))
                .border(1.dp, Color(0x28647CA8), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HammerButton("-0.3", Color(0xFFFF5A7E)) { onNudge(state.selectedGroup, -0.3f) }
            HammerButton("-0.1", Color(0xFFFF889F)) { onNudge(state.selectedGroup, -0.1f) }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$sign%.1f mm".format(activeVal),
                    color = Color(0xFFF3F7FF),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = PachinkoDisplayFont
                )
                Text(
                    text = state.selectedGroup.baseDesc,
                    color = Color(0xFF849AC2),
                    fontSize = 9.sp,
                    fontFamily = PachinkoUiFont
                )
            }

            HammerButton("+0.1", Color(0xFF5AF2C0)) { onNudge(state.selectedGroup, +0.1f) }
            HammerButton("+0.3", Color(0xFF3BE8B0)) { onNudge(state.selectedGroup, +0.3f) }
        }

        // Parlor presets row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NailPreset.entries.forEach { preset ->
                val accent = when (preset) {
                    NailPreset.AMAI -> Color(0xFF3BE8B0)
                    NailPreset.STANDARD -> Color(0xFF45D2FF)
                    NailPreset.KARAI -> Color(0xFFFF5A7E)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.15f))
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .clickable { onApplyPreset(preset) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preset.label,
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PachinkoUiFont
                    )
                }
            }
        }
    }
}

@Composable
private fun HammerButton(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            fontFamily = PachinkoDisplayFont
        )
    }
}
