package com.vzone.pachinko.game

import kotlin.math.round

enum class NailLabGroup(val label: String, val pinGroupId: Int, val baseDesc: String) {
    INOCHI("命釘 間隔", 3, "ヘソ軸間 12.9mm 基準"),
    MICHI("道釘 勾配", 1, "玉転がり角度"),
    YORI("寄り釘", 2, "風車上アプローチ"),
    RIGHT_WARP("右ワープ", 5, "右打ちクルーン導入")
}

enum class NailPreset(
    val label: String,
    val inochiMm: Float,
    val michiMm: Float,
    val yoriMm: Float,
    val rightWarpMm: Float
) {
    AMAI("激甘 (+)", +0.8f, +0.6f, +0.5f, +0.6f),
    STANDARD("店舗標準", 0.0f, 0.0f, 0.0f, 0.0f),
    KARAI("鬼締め (-)", -0.7f, -0.5f, -0.5f, -0.5f)
}

data class NailLabState(
    val isOpen: Boolean = false,
    val selectedGroup: NailLabGroup = NailLabGroup.INOCHI,
    val inochiDeltaMm: Float = 0.0f,
    val michiDeltaMm: Float = 0.0f,
    val yoriDeltaMm: Float = 0.0f,
    val rightWarpDeltaMm: Float = 0.0f
) {
    fun currentValueMm(group: NailLabGroup = selectedGroup): Float = when (group) {
        NailLabGroup.INOCHI -> inochiDeltaMm
        NailLabGroup.MICHI -> michiDeltaMm
        NailLabGroup.YORI -> yoriDeltaMm
        NailLabGroup.RIGHT_WARP -> rightWarpDeltaMm
    }

    fun nudge(group: NailLabGroup, stepMm: Float): NailLabState {
        fun snap(v: Float, lo: Float, hi: Float): Float =
            (round((v.coerceIn(lo, hi)) * 10f) / 10f)

        return when (group) {
            NailLabGroup.INOCHI -> copy(inochiDeltaMm = snap(inochiDeltaMm + stepMm, -1.2f, 1.8f))
            NailLabGroup.MICHI -> copy(michiDeltaMm = snap(michiDeltaMm + stepMm, -1.5f, 1.5f))
            NailLabGroup.YORI -> copy(yoriDeltaMm = snap(yoriDeltaMm + stepMm, -1.5f, 1.5f))
            NailLabGroup.RIGHT_WARP -> copy(rightWarpDeltaMm = snap(rightWarpDeltaMm + stepMm, -1.5f, 1.5f))
        }
    }

    fun applyPreset(preset: NailPreset): NailLabState = copy(
        inochiDeltaMm = preset.inochiMm,
        michiDeltaMm = preset.michiMm,
        yoriDeltaMm = preset.yoriMm,
        rightWarpDeltaMm = preset.rightWarpMm
    )
}
