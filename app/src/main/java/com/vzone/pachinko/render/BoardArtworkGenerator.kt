package com.vzone.pachinko.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.google.android.filament.Engine
import com.google.android.filament.Texture
import com.vzone.pachinko.game.MachineId
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates high-resolution (1024x1280) luxury pachinko playfield backplate textures for all 5
 * flagship VZone machines:
 *   0 — e Re:鬼がかり 2 (Deep Royal Midnight-Plum Velvet + champagne-gold magic circle + crimson filigree)
 *   1 — e 蒼穹のヴァルキリー IMPACT (Matte Tactical-Carbon + neon acid-green AT-Field hex + Eva-violet circuits + CAUTION highway)
 *   2 — P 黄金牙狼 GOD SLAYER (Deep Crimson-Black Velvet + 24K sacred Makai gold runes & dragon-scale border)
 *   3 — P 沖海ラグーン・マリンFEVER (Deep Crystal Turquoise-Sapphire Ocean + sunlit caustics, coral & pearl bubbles)
 *   4 — P 機動戦姫 NEON CYBERPUNK (Midnight Cyber-Titanium + cyan/pink synthwave horizon & angular equalizer bars)
 *
 * All background ornamental filigree stays strictly low-contrast (alpha <= 35) over rich deep
 * playfield lacquer so 1.6 mm brass nails and 11 mm mirror-chrome steel balls pop with razor-sharp
 * figure-ground clarity. Floating debug text is replaced by authentic inlaid metallic medallions
 * and halo-integrated parlor station emblems.
 */
object BoardArtworkGenerator {

    private const val TEX_W = 1024
    private const val TEX_H = 1280
    private const val RENDER_SCALE = 2 // 2048x2560 ultra-crisp supersampled playfield for 28-deg Nail Lab macro clarity!
    private const val BOARD_W = 0.428f
    private const val BOARD_H = 0.548f
    private const val BOARD_CENTER_Y = 0.270f

    private data class BoardPalette(
        val outerSurround: Int,
        val baseCenter: Int,
        val baseMid: Int,
        val baseRim: Int,
        val baseEdge: Int,
        val leftTintTop: Int,
        val leftTintMid: Int,
        val leftTintBot: Int,
        val aimArcColor: Int,
        val aimTickColor: Int,
        val warpAccent: Int,
        val windmillOuter: Int,
        val windmillInner: Int,
        val highwayFillTop: Int,
        val highwayFillMid: Int,
        val highwayFillBot: Int,
        val highwayRailOuter: Int,
        val highwayRailInner: Int,
        val highwayChevronPrimary: Int,
        val highwayChevronSecondary: Int,
        val throughInner: Int,
        val throughOuter: Int,
        val denchuInner: Int,
        val denchuOuter: Int,
        val attackerInner: Int,
        val attackerOuter: Int,
        val vLampInner: Int,
        val vLampOuter: Int,
        val hesoInner: Int,
        val hesoOuter: Int,
        val leftPocketInner: Int,
        val leftPocketOuter: Int,
        val stageGlowInner: Int,
        val stageGlowOuter: Int,
        val medalRimLight: Int,
        val medalRimDark: Int,
        val medalPlateTop: Int,
        val medalPlateBot: Int,
        val medalText: Int,
        val medalJewel: Int,
        val portalTrimOuter: Int,
        val portalTrimInner: Int
    )

    fun createBoardTexture(engine: Engine, machineId: MachineId): Texture =
        createBoardTexture(engine, machineId.themeIndex)

    fun createBoardTexture(engine: Engine, themeIndex: Int = 0): Texture {
        val clampedTheme = themeIndex.coerceIn(0, MachineId.entries.lastIndex)
        val bitmap = renderBoardBitmap(clampedTheme)
        val pixelCount = bitmap.width * bitmap.height
        val buffer = ByteBuffer.allocateDirect(pixelCount * 4)
        bitmap.copyPixelsToBuffer(buffer)
        buffer.flip()
        val texW = bitmap.width
        val texH = bitmap.height
        bitmap.recycle()

        val texture = Texture.Builder()
            .width(texW)
            .height(texH)
            .levels(0xFF)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)

        @Suppress("DEPRECATION") // Filament 1.82.0 Texture.setImage still requires Texture.PixelBufferDescriptor
        val descriptor = Texture.PixelBufferDescriptor(
            buffer,
            Texture.Format.RGBA,
            Texture.Type.UBYTE
        )
        texture.setImage(engine, 0, descriptor)
        texture.generateMipmaps(engine)
        return texture
    }

    private fun wx(xMeters: Float): Float = ((xMeters + BOARD_W * 0.5f) / BOARD_W) * TEX_W
    private fun wy(yMeters: Float): Float {
        val yMin = BOARD_CENTER_Y - BOARD_H * 0.5f
        val normY = (yMeters - yMin) / BOARD_H
        return (1f - normY) * TEX_H
    }
    private fun wr(rMeters: Float): Float = (rMeters / BOARD_W) * TEX_W

    private fun paletteFor(themeIndex: Int): BoardPalette = when (themeIndex) {
        // 13: P 羽根モノ・ロイヤルファラオ 16R — Royal Egyptian Lapis-Sapphire Velvet + Turquoise Scarab + 24K Gold!
        13 -> BoardPalette(
            outerSurround = Color.rgb(5, 7, 16),
            baseCenter = Color.rgb(14, 24, 58),
            baseMid = Color.rgb(9, 16, 40),
            baseRim = Color.rgb(6, 10, 26),
            baseEdge = Color.rgb(4, 6, 16),
            leftTintTop = Color.argb(34, 255, 206, 56),
            leftTintMid = Color.argb(26, 28, 226, 240),
            leftTintBot = Color.argb(24, 184, 134, 28),
            aimArcColor = Color.argb(228, 255, 212, 68),
            aimTickColor = Color.argb(236, 36, 232, 246),
            warpAccent = Color.rgb(36, 232, 246),
            windmillOuter = Color.rgb(255, 212, 72),
            windmillInner = Color.rgb(32, 228, 244),
            highwayFillTop = Color.argb(128, 12, 32, 78),
            highwayFillMid = Color.argb(138, 18, 52, 86),
            highwayFillBot = Color.argb(134, 12, 28, 66),
            highwayRailOuter = Color.argb(244, 255, 214, 74),
            highwayRailInner = Color.argb(228, 36, 232, 246),
            highwayChevronPrimary = Color.rgb(255, 218, 76),
            highwayChevronSecondary = Color.rgb(36, 234, 248),
            throughInner = Color.rgb(36, 234, 248),
            throughOuter = Color.rgb(14, 96, 138),
            denchuInner = Color.rgb(255, 206, 62),
            denchuOuter = Color.rgb(146, 94, 14),
            attackerInner = Color.rgb(255, 216, 72),
            attackerOuter = Color.rgb(164, 102, 16),
            vLampInner = Color.rgb(255, 222, 82),
            vLampOuter = Color.rgb(26, 178, 206),
            hesoInner = Color.rgb(255, 212, 68),
            hesoOuter = Color.rgb(138, 86, 14),
            leftPocketInner = Color.rgb(36, 234, 248),
            leftPocketOuter = Color.rgb(14, 94, 136),
            stageGlowInner = Color.argb(118, 255, 214, 82),
            stageGlowOuter = Color.argb(54, 34, 226, 244),
            medalRimLight = Color.rgb(255, 234, 124),
            medalRimDark = Color.rgb(144, 94, 18),
            medalPlateTop = Color.rgb(14, 26, 58),
            medalPlateBot = Color.rgb(7, 12, 28),
            medalText = Color.rgb(255, 246, 206),
            medalJewel = Color.rgb(36, 232, 246),
            portalTrimOuter = Color.argb(246, 255, 218, 78),
            portalTrimInner = Color.argb(198, 36, 232, 246)
        )
        // 12: e 紅蓮・ヴァルキリー 00 — Orbital Obsidian-Crimson + Liquid Platinum-Silver + Laser Ruby!
        12 -> BoardPalette(
            outerSurround = Color.rgb(6, 5, 10),
            baseCenter = Color.rgb(26, 12, 24),
            baseMid = Color.rgb(16, 8, 18),
            baseRim = Color.rgb(10, 5, 12),
            baseEdge = Color.rgb(6, 4, 8),
            leftTintTop = Color.argb(38, 255, 36, 82),
            leftTintMid = Color.argb(26, 212, 232, 255),
            leftTintBot = Color.argb(28, 198, 22, 64),
            aimArcColor = Color.argb(226, 255, 58, 96),
            aimTickColor = Color.argb(236, 218, 236, 255),
            warpAccent = Color.rgb(255, 56, 98),
            windmillOuter = Color.rgb(224, 238, 255),
            windmillInner = Color.rgb(255, 38, 84),
            highwayFillTop = Color.argb(134, 62, 12, 28),
            highwayFillMid = Color.argb(144, 24, 28, 46),
            highwayFillBot = Color.argb(138, 54, 10, 26),
            highwayRailOuter = Color.argb(246, 232, 242, 255),
            highwayRailInner = Color.argb(232, 255, 42, 86),
            highwayChevronPrimary = Color.rgb(255, 52, 94),
            highwayChevronSecondary = Color.rgb(220, 238, 255),
            throughInner = Color.rgb(255, 52, 96),
            throughOuter = Color.rgb(138, 14, 42),
            denchuInner = Color.rgb(220, 238, 255),
            denchuOuter = Color.rgb(74, 96, 134),
            attackerInner = Color.rgb(255, 68, 102),
            attackerOuter = Color.rgb(148, 12, 42),
            vLampInner = Color.rgb(255, 44, 88),
            vLampOuter = Color.rgb(198, 222, 255),
            hesoInner = Color.rgb(255, 42, 84),
            hesoOuter = Color.rgb(132, 10, 36),
            leftPocketInner = Color.rgb(224, 240, 255),
            leftPocketOuter = Color.rgb(72, 94, 132),
            stageGlowInner = Color.argb(118, 255, 62, 102),
            stageGlowOuter = Color.argb(56, 206, 230, 255),
            medalRimLight = Color.rgb(240, 248, 255),
            medalRimDark = Color.rgb(92, 104, 132),
            medalPlateTop = Color.rgb(34, 14, 24),
            medalPlateBot = Color.rgb(12, 6, 12),
            medalText = Color.rgb(255, 244, 248),
            medalJewel = Color.rgb(255, 44, 92),
            portalTrimOuter = Color.argb(244, 232, 242, 255),
            portalTrimInner = Color.argb(200, 255, 48, 94)
        )
        // 11: e V-ZONE 龍凰・ミレニアム Ω — Imperial Obsidian-Jade + Vermilion Phoenix + 24K Gold!
        11 -> BoardPalette(
            outerSurround = Color.rgb(6, 5, 7),
            baseCenter = Color.rgb(18, 34, 28),
            baseMid = Color.rgb(12, 20, 18),
            baseRim = Color.rgb(14, 7, 9),
            baseEdge = Color.rgb(7, 4, 6),
            leftTintTop = Color.argb(34, 34, 232, 162),
            leftTintMid = Color.argb(26, 255, 198, 56),
            leftTintBot = Color.argb(24, 236, 48, 42),
            aimArcColor = Color.argb(222, 255, 214, 78),
            aimTickColor = Color.argb(232, 42, 244, 168),
            warpAccent = Color.rgb(42, 244, 168),
            windmillOuter = Color.rgb(255, 214, 76),
            windmillInner = Color.rgb(255, 58, 52),
            highwayFillTop = Color.argb(126, 14, 52, 40),
            highwayFillMid = Color.argb(140, 88, 22, 20),
            highwayFillBot = Color.argb(142, 16, 44, 36),
            highwayRailOuter = Color.argb(244, 255, 218, 78),
            highwayRailInner = Color.argb(228, 42, 244, 168),
            highwayChevronPrimary = Color.rgb(255, 224, 86),
            highwayChevronSecondary = Color.rgb(44, 244, 172),
            throughInner = Color.rgb(44, 246, 172),
            throughOuter = Color.rgb(16, 118, 82),
            denchuInner = Color.rgb(255, 62, 54),
            denchuOuter = Color.rgb(154, 18, 18),
            attackerInner = Color.rgb(255, 222, 78),
            attackerOuter = Color.rgb(204, 34, 28),
            vLampInner = Color.rgb(255, 68, 56),
            vLampOuter = Color.rgb(22, 134, 96),
            hesoInner = Color.rgb(255, 62, 52),
            hesoOuter = Color.rgb(164, 18, 22),
            leftPocketInner = Color.rgb(44, 244, 172),
            leftPocketOuter = Color.rgb(18, 112, 78),
            stageGlowInner = Color.argb(114, 255, 216, 92),
            stageGlowOuter = Color.argb(52, 42, 236, 166),
            medalRimLight = Color.rgb(255, 232, 118),
            medalRimDark = Color.rgb(142, 82, 18),
            medalPlateTop = Color.rgb(22, 34, 28),
            medalPlateBot = Color.rgb(10, 14, 12),
            medalText = Color.rgb(255, 248, 218),
            medalJewel = Color.rgb(42, 244, 168),
            portalTrimOuter = Color.argb(244, 255, 222, 84),
            portalTrimInner = Color.argb(190, 42, 244, 168)
        )
        // 10: P 雷神・サンダーボルト GOD — Storm Obsidian Shrine + Electric Plasma Cyan + Violet Lightning + Zeus Gold!
        10 -> BoardPalette(
            outerSurround = Color.rgb(5, 6, 14),
            baseCenter = Color.rgb(16, 20, 44),
            baseMid = Color.rgb(10, 12, 30),
            baseRim = Color.rgb(6, 8, 20),
            baseEdge = Color.rgb(4, 5, 12),
            leftTintTop = Color.argb(34, 24, 224, 255),
            leftTintMid = Color.argb(26, 186, 68, 255),
            leftTintBot = Color.argb(22, 255, 208, 64),
            aimArcColor = Color.argb(220, 42, 234, 255),
            aimTickColor = Color.argb(232, 255, 218, 72),
            warpAccent = Color.rgb(32, 236, 255),
            windmillOuter = Color.rgb(42, 236, 255),
            windmillInner = Color.rgb(198, 78, 255),
            highwayFillTop = Color.argb(126, 14, 42, 78),
            highwayFillMid = Color.argb(138, 64, 22, 92),
            highwayFillBot = Color.argb(142, 16, 36, 72),
            highwayRailOuter = Color.argb(244, 255, 218, 76),
            highwayRailInner = Color.argb(228, 36, 236, 255),
            highwayChevronPrimary = Color.rgb(48, 242, 255),
            highwayChevronSecondary = Color.rgb(206, 86, 255),
            throughInner = Color.rgb(42, 242, 255),
            throughOuter = Color.rgb(18, 92, 188),
            denchuInner = Color.rgb(208, 86, 255),
            denchuOuter = Color.rgb(108, 24, 178),
            attackerInner = Color.rgb(255, 222, 78),
            attackerOuter = Color.rgb(46, 142, 242),
            vLampInner = Color.rgb(196, 82, 255),
            vLampOuter = Color.rgb(36, 118, 236),
            hesoInner = Color.rgb(36, 232, 255),
            hesoOuter = Color.rgb(22, 86, 198),
            leftPocketInner = Color.rgb(255, 218, 76),
            leftPocketOuter = Color.rgb(46, 98, 196),
            stageGlowInner = Color.argb(114, 46, 232, 255),
            stageGlowOuter = Color.argb(52, 192, 72, 255),
            medalRimLight = Color.rgb(255, 226, 118),
            medalRimDark = Color.rgb(36, 112, 188),
            medalPlateTop = Color.rgb(14, 22, 52),
            medalPlateBot = Color.rgb(7, 10, 26),
            medalText = Color.rgb(236, 252, 255),
            medalJewel = Color.rgb(32, 236, 255),
            portalTrimOuter = Color.argb(244, 255, 218, 78),
            portalTrimInner = Color.argb(190, 36, 236, 255)
        )
        // 9: e 蒼星・アークエンジェル ∞ — Midnight Sapphire Cathedral + Rose-Gold Stained Glass + Platinum!
        9 -> BoardPalette(
            outerSurround = Color.rgb(4, 7, 18),
            baseCenter = Color.rgb(16, 28, 62),
            baseMid = Color.rgb(10, 17, 42),
            baseRim = Color.rgb(6, 11, 28),
            baseEdge = Color.rgb(4, 7, 18),
            leftTintTop = Color.argb(32, 68, 154, 255),
            leftTintMid = Color.argb(24, 255, 148, 192),
            leftTintBot = Color.argb(22, 118, 188, 255),
            aimArcColor = Color.argb(215, 116, 196, 255),
            aimTickColor = Color.argb(228, 255, 182, 206),
            warpAccent = Color.rgb(106, 192, 255),
            windmillOuter = Color.rgb(122, 202, 255),
            windmillInner = Color.rgb(255, 152, 192),
            highwayFillTop = Color.argb(122, 22, 46, 98),
            highwayFillMid = Color.argb(136, 98, 52, 86),
            highwayFillBot = Color.argb(140, 26, 42, 92),
            highwayRailOuter = Color.argb(242, 248, 212, 192),
            highwayRailInner = Color.argb(222, 96, 184, 255),
            highwayChevronPrimary = Color.rgb(138, 208, 255),
            highwayChevronSecondary = Color.rgb(255, 162, 196),
            throughInner = Color.rgb(112, 202, 255),
            throughOuter = Color.rgb(24, 96, 196),
            denchuInner = Color.rgb(255, 148, 192),
            denchuOuter = Color.rgb(168, 42, 102),
            attackerInner = Color.rgb(255, 212, 178),
            attackerOuter = Color.rgb(66, 132, 232),
            vLampInner = Color.rgb(255, 156, 198),
            vLampOuter = Color.rgb(72, 118, 228),
            hesoInner = Color.rgb(102, 188, 255),
            hesoOuter = Color.rgb(32, 82, 192),
            leftPocketInner = Color.rgb(136, 212, 255),
            leftPocketOuter = Color.rgb(34, 98, 188),
            stageGlowInner = Color.argb(110, 128, 198, 255),
            stageGlowOuter = Color.argb(48, 255, 148, 194),
            medalRimLight = Color.rgb(255, 226, 212),
            medalRimDark = Color.rgb(58, 108, 186),
            medalPlateTop = Color.rgb(14, 26, 58),
            medalPlateBot = Color.rgb(7, 13, 32),
            medalText = Color.rgb(242, 248, 255),
            medalJewel = Color.rgb(92, 178, 255),
            portalTrimOuter = Color.argb(240, 248, 208, 192),
            portalTrimInner = Color.argb(182, 92, 180, 255)
        )
        // 8: e 戦国・天下無双 斬 — Glossy Urushi Black Lacquer + Vermilion Shrine + Antique Gold-Leaf Makie!
        8 -> BoardPalette(
            outerSurround = Color.rgb(7, 4, 6),
            baseCenter = Color.rgb(30, 12, 16),
            baseMid = Color.rgb(18, 7, 11),
            baseRim = Color.rgb(11, 5, 8),
            baseEdge = Color.rgb(6, 3, 5),
            leftTintTop = Color.argb(30, 232, 36, 54),
            leftTintMid = Color.argb(24, 248, 196, 68),
            leftTintBot = Color.argb(22, 178, 28, 46),
            aimArcColor = Color.argb(215, 255, 206, 76),
            aimTickColor = Color.argb(228, 255, 68, 92),
            warpAccent = Color.rgb(255, 204, 72),
            windmillOuter = Color.rgb(255, 212, 84),
            windmillInner = Color.rgb(255, 58, 78),
            highwayFillTop = Color.argb(126, 72, 12, 18),
            highwayFillMid = Color.argb(140, 108, 66, 14),
            highwayFillBot = Color.argb(142, 64, 10, 16),
            highwayRailOuter = Color.argb(242, 255, 216, 88),
            highwayRailInner = Color.argb(222, 255, 48, 68),
            highwayChevronPrimary = Color.rgb(255, 224, 96),
            highwayChevronSecondary = Color.rgb(255, 52, 74),
            throughInner = Color.rgb(255, 214, 82),
            throughOuter = Color.rgb(168, 88, 14),
            denchuInner = Color.rgb(255, 54, 76),
            denchuOuter = Color.rgb(154, 14, 24),
            attackerInner = Color.rgb(255, 222, 86),
            attackerOuter = Color.rgb(208, 28, 36),
            vLampInner = Color.rgb(255, 58, 86),
            vLampOuter = Color.rgb(164, 14, 28),
            hesoInner = Color.rgb(255, 56, 78),
            hesoOuter = Color.rgb(168, 14, 26),
            leftPocketInner = Color.rgb(255, 210, 86),
            leftPocketOuter = Color.rgb(148, 76, 16),
            stageGlowInner = Color.argb(110, 255, 202, 78),
            stageGlowOuter = Color.argb(48, 226, 34, 54),
            medalRimLight = Color.rgb(255, 228, 118),
            medalRimDark = Color.rgb(142, 82, 22),
            medalPlateTop = Color.rgb(38, 10, 14),
            medalPlateBot = Color.rgb(14, 4, 7),
            medalText = Color.rgb(255, 240, 188),
            medalJewel = Color.rgb(255, 36, 62),
            portalTrimOuter = Color.argb(240, 255, 212, 88),
            portalTrimInner = Color.argb(182, 236, 40, 62)
        )
        // 7: P 怪盗ルパン・トリガー GOLD — Midnight Emerald Velvet + 24K Casino Gold + Diamond Laser Grid!
        7 -> BoardPalette(
            outerSurround = Color.rgb(4, 12, 10),
            baseCenter = Color.rgb(10, 42, 32),
            baseMid = Color.rgb(7, 26, 22),
            baseRim = Color.rgb(5, 16, 14),
            baseEdge = Color.rgb(3, 10, 9),
            leftTintTop = Color.argb(32, 32, 228, 148),
            leftTintMid = Color.argb(24, 248, 204, 72),
            leftTintBot = Color.argb(22, 24, 168, 112),
            aimArcColor = Color.argb(215, 255, 214, 78),
            aimTickColor = Color.argb(228, 44, 248, 164),
            warpAccent = Color.rgb(42, 248, 164),
            windmillOuter = Color.rgb(255, 216, 84),
            windmillInner = Color.rgb(38, 246, 162),
            highwayFillTop = Color.argb(124, 14, 52, 38),
            highwayFillMid = Color.argb(138, 92, 68, 16),
            highwayFillBot = Color.argb(140, 18, 44, 34),
            highwayRailOuter = Color.argb(242, 255, 220, 92),
            highwayRailInner = Color.argb(220, 40, 248, 162),
            highwayChevronPrimary = Color.rgb(255, 226, 98),
            highwayChevronSecondary = Color.rgb(44, 248, 164),
            throughInner = Color.rgb(44, 252, 168),
            throughOuter = Color.rgb(12, 134, 86),
            denchuInner = Color.rgb(255, 206, 64),
            denchuOuter = Color.rgb(164, 102, 14),
            attackerInner = Color.rgb(255, 224, 86),
            attackerOuter = Color.rgb(198, 46, 52),
            vLampInner = Color.rgb(255, 58, 76),
            vLampOuter = Color.rgb(162, 14, 28),
            hesoInner = Color.rgb(255, 206, 68),
            hesoOuter = Color.rgb(176, 36, 48),
            leftPocketInner = Color.rgb(48, 248, 168),
            leftPocketOuter = Color.rgb(18, 118, 78),
            stageGlowInner = Color.argb(110, 48, 244, 168),
            stageGlowOuter = Color.argb(48, 255, 208, 68),
            medalRimLight = Color.rgb(255, 234, 132),
            medalRimDark = Color.rgb(28, 124, 86),
            medalPlateTop = Color.rgb(10, 38, 28),
            medalPlateBot = Color.rgb(5, 18, 14),
            medalText = Color.rgb(244, 255, 232),
            medalJewel = Color.rgb(255, 42, 68),
            portalTrimOuter = Color.argb(238, 255, 218, 92),
            portalTrimInner = Color.argb(182, 38, 242, 158)
        )
        // 6: e 覇王・北斗拳王 BATTLE — Volcanic Obsidian + Blazing Crimson Steel + Seven-Star Molten Gold!
        6 -> BoardPalette(
            outerSurround = Color.rgb(10, 4, 4),
            baseCenter = Color.rgb(34, 10, 10),
            baseMid = Color.rgb(22, 6, 8),
            baseRim = Color.rgb(12, 4, 6),
            baseEdge = Color.rgb(8, 2, 4),
            leftTintTop = Color.argb(34, 232, 48, 24),
            leftTintMid = Color.argb(26, 255, 132, 24),
            leftTintBot = Color.argb(22, 168, 22, 16),
            aimArcColor = Color.argb(205, 255, 168, 36),
            aimTickColor = Color.argb(230, 255, 230, 118),
            warpAccent = Color.rgb(255, 152, 28),
            windmillOuter = Color.rgb(255, 186, 46),
            windmillInner = Color.rgb(255, 58, 32),
            highwayFillTop = Color.argb(122, 48, 12, 10),
            highwayFillMid = Color.argb(136, 74, 16, 12),
            highwayFillBot = Color.argb(144, 52, 10, 8),
            highwayRailOuter = Color.argb(238, 255, 186, 48),
            highwayRailInner = Color.argb(215, 255, 54, 28),
            highwayChevronPrimary = Color.rgb(255, 210, 68),
            highwayChevronSecondary = Color.rgb(255, 48, 28),
            throughInner = Color.rgb(255, 188, 44),
            throughOuter = Color.rgb(186, 62, 12),
            denchuInner = Color.rgb(255, 52, 34),
            denchuOuter = Color.rgb(154, 14, 10),
            attackerInner = Color.rgb(255, 216, 68),
            attackerOuter = Color.rgb(212, 32, 16),
            vLampInner = Color.rgb(255, 62, 36),
            vLampOuter = Color.rgb(168, 14, 10),
            hesoInner = Color.rgb(255, 78, 26),
            hesoOuter = Color.rgb(172, 20, 10),
            leftPocketInner = Color.rgb(255, 192, 54),
            leftPocketOuter = Color.rgb(154, 62, 14),
            stageGlowInner = Color.argb(115, 255, 182, 62),
            stageGlowOuter = Color.argb(52, 232, 38, 20),
            medalRimLight = Color.rgb(255, 218, 96),
            medalRimDark = Color.rgb(138, 62, 18),
            medalPlateTop = Color.rgb(44, 12, 10),
            medalPlateBot = Color.rgb(18, 5, 5),
            medalText = Color.rgb(255, 238, 182),
            medalJewel = Color.rgb(255, 44, 24),
            portalTrimOuter = Color.argb(236, 255, 182, 48),
            portalTrimInner = Color.argb(175, 236, 46, 24)
        )
        // 1: e 蒼穹のヴァルキリー IMPACT — Neon Acid-Green + Eva Violet + Industrial Hazard Amber/Yellow (ZERO Re:Zero pink!)
        1 -> BoardPalette(
            outerSurround = Color.rgb(6, 7, 11),
            baseCenter = Color.rgb(26, 28, 36),
            baseMid = Color.rgb(16, 18, 24),
            baseRim = Color.rgb(10, 11, 16),
            baseEdge = Color.rgb(6, 7, 11),
            leftTintTop = Color.argb(30, 128, 56, 224),
            leftTintMid = Color.argb(24, 34, 198, 108),
            leftTintBot = Color.argb(20, 96, 44, 185),
            aimArcColor = Color.argb(190, 52, 248, 122),
            aimTickColor = Color.argb(215, 255, 196, 32),
            warpAccent = Color.rgb(52, 248, 126),
            windmillOuter = Color.rgb(60, 246, 128),
            windmillInner = Color.rgb(176, 98, 255),
            highwayFillTop = Color.argb(118, 28, 22, 14),
            highwayFillMid = Color.argb(132, 46, 30, 12),
            highwayFillBot = Color.argb(138, 36, 20, 10),
            highwayRailOuter = Color.argb(235, 255, 196, 24),
            highwayRailInner = Color.argb(205, 48, 246, 118),
            highwayChevronPrimary = Color.rgb(255, 196, 28),
            highwayChevronSecondary = Color.rgb(62, 252, 128),
            throughInner = Color.rgb(62, 255, 132),
            throughOuter = Color.rgb(18, 136, 62),
            denchuInner = Color.rgb(188, 96, 255),
            denchuOuter = Color.rgb(88, 26, 168),
            attackerInner = Color.rgb(255, 194, 28),
            attackerOuter = Color.rgb(198, 102, 12),
            vLampInner = Color.rgb(255, 208, 36),
            vLampOuter = Color.rgb(188, 108, 10),
            hesoInner = Color.rgb(255, 190, 32),
            hesoOuter = Color.rgb(186, 98, 10),
            leftPocketInner = Color.rgb(62, 248, 130),
            leftPocketOuter = Color.rgb(24, 114, 64),
            stageGlowInner = Color.argb(95, 158, 86, 255),
            stageGlowOuter = Color.argb(42, 42, 240, 122),
            medalRimLight = Color.rgb(122, 255, 164),
            medalRimDark = Color.rgb(34, 88, 56),
            medalPlateTop = Color.rgb(22, 24, 34),
            medalPlateBot = Color.rgb(10, 11, 16),
            medalText = Color.rgb(232, 255, 238),
            medalJewel = Color.rgb(255, 194, 28),
            portalTrimOuter = Color.argb(220, 62, 248, 128),
            portalTrimInner = Color.argb(145, 158, 76, 242)
        )

        // 2: P 黄金牙狼 GOD SLAYER — Molten 24K Gold + Deep Royal Crimson + Obsidian (ZERO cyan/pink!)
        2 -> BoardPalette(
            outerSurround = Color.rgb(10, 3, 5),
            baseCenter = Color.rgb(58, 14, 20),
            baseMid = Color.rgb(34, 7, 12),
            baseRim = Color.rgb(18, 4, 8),
            baseEdge = Color.rgb(9, 2, 5),
            leftTintTop = Color.argb(30, 224, 154, 42),
            leftTintMid = Color.argb(24, 164, 24, 40),
            leftTintBot = Color.argb(22, 198, 126, 28),
            aimArcColor = Color.argb(205, 255, 206, 86),
            aimTickColor = Color.argb(215, 228, 34, 46),
            warpAccent = Color.rgb(255, 206, 72),
            windmillOuter = Color.rgb(255, 210, 82),
            windmillInner = Color.rgb(224, 32, 44),
            highwayFillTop = Color.argb(128, 142, 16, 28),
            highwayFillMid = Color.argb(142, 186, 98, 14),
            highwayFillBot = Color.argb(144, 134, 14, 24),
            highwayRailOuter = Color.argb(242, 255, 214, 84),
            highwayRailInner = Color.argb(215, 224, 34, 44),
            highwayChevronPrimary = Color.rgb(255, 226, 104),
            highwayChevronSecondary = Color.rgb(226, 36, 46),
            throughInner = Color.rgb(255, 216, 88),
            throughOuter = Color.rgb(168, 92, 12),
            denchuInner = Color.rgb(236, 42, 52),
            denchuOuter = Color.rgb(148, 12, 24),
            attackerInner = Color.rgb(255, 218, 72),
            attackerOuter = Color.rgb(196, 24, 24),
            vLampInner = Color.rgb(255, 186, 52),
            vLampOuter = Color.rgb(172, 14, 24),
            hesoInner = Color.rgb(255, 204, 66),
            hesoOuter = Color.rgb(178, 22, 24),
            leftPocketInner = Color.rgb(255, 198, 74),
            leftPocketOuter = Color.rgb(148, 64, 14),
            stageGlowInner = Color.argb(105, 255, 194, 68),
            stageGlowOuter = Color.argb(46, 210, 28, 36),
            medalRimLight = Color.rgb(255, 226, 118),
            medalRimDark = Color.rgb(138, 86, 18),
            medalPlateTop = Color.rgb(38, 8, 12),
            medalPlateBot = Color.rgb(14, 3, 5),
            medalText = Color.rgb(255, 236, 166),
            medalJewel = Color.rgb(224, 24, 38),
            portalTrimOuter = Color.argb(235, 255, 210, 92),
            portalTrimInner = Color.argb(155, 196, 28, 38)
        )

        // 3: P 沖海ラグーン・マリンFEVER — Crystal Aqua + Coral Orange + Sunlit Pearl Gold (ZERO dark pink!)
        3 -> BoardPalette(
            outerSurround = Color.rgb(4, 16, 34),
            baseCenter = Color.rgb(15, 76, 108),
            baseMid = Color.rgb(9, 46, 80),
            baseRim = Color.rgb(6, 26, 54),
            baseEdge = Color.rgb(4, 15, 34),
            leftTintTop = Color.argb(32, 72, 232, 255),
            leftTintMid = Color.argb(24, 36, 188, 228),
            leftTintBot = Color.argb(22, 255, 188, 112),
            aimArcColor = Color.argb(208, 108, 246, 255),
            aimTickColor = Color.argb(215, 255, 214, 104),
            warpAccent = Color.rgb(106, 248, 255),
            windmillOuter = Color.rgb(108, 246, 255),
            windmillInner = Color.rgb(255, 174, 72),
            highwayFillTop = Color.argb(126, 214, 84, 34),
            highwayFillMid = Color.argb(138, 234, 146, 30),
            highwayFillBot = Color.argb(134, 232, 104, 34),
            highwayRailOuter = Color.argb(240, 255, 228, 126),
            highwayRailInner = Color.argb(210, 255, 134, 56),
            highwayChevronPrimary = Color.rgb(255, 236, 136),
            highwayChevronSecondary = Color.rgb(255, 126, 48),
            throughInner = Color.rgb(92, 248, 255),
            throughOuter = Color.rgb(14, 134, 194),
            denchuInner = Color.rgb(255, 156, 62),
            denchuOuter = Color.rgb(204, 72, 22),
            attackerInner = Color.rgb(255, 220, 88),
            attackerOuter = Color.rgb(232, 86, 28),
            vLampInner = Color.rgb(255, 224, 108),
            vLampOuter = Color.rgb(232, 92, 28),
            hesoInner = Color.rgb(255, 142, 54),
            hesoOuter = Color.rgb(214, 72, 20),
            leftPocketInner = Color.rgb(112, 244, 255),
            leftPocketOuter = Color.rgb(20, 122, 182),
            stageGlowInner = Color.argb(102, 126, 242, 255),
            stageGlowOuter = Color.argb(46, 255, 168, 82),
            medalRimLight = Color.rgb(255, 234, 158),
            medalRimDark = Color.rgb(42, 146, 178),
            medalPlateTop = Color.rgb(10, 44, 74),
            medalPlateBot = Color.rgb(5, 22, 42),
            medalText = Color.rgb(240, 252, 255),
            medalJewel = Color.rgb(255, 124, 48),
            portalTrimOuter = Color.argb(232, 118, 244, 255),
            portalTrimInner = Color.argb(175, 255, 198, 96)
        )

        // 4: P 機動戦姫 NEON CYBERPUNK — Electric Cyan + Hot Magenta + Chrome Silver
        4 -> BoardPalette(
            outerSurround = Color.rgb(6, 8, 16),
            baseCenter = Color.rgb(24, 31, 50),
            baseMid = Color.rgb(14, 19, 34),
            baseRim = Color.rgb(9, 12, 24),
            baseEdge = Color.rgb(5, 7, 15),
            leftTintTop = Color.argb(30, 34, 232, 255),
            leftTintMid = Color.argb(22, 178, 196, 224),
            leftTintBot = Color.argb(24, 255, 42, 154),
            aimArcColor = Color.argb(215, 34, 244, 255),
            aimTickColor = Color.argb(220, 255, 58, 168),
            warpAccent = Color.rgb(38, 246, 255),
            windmillOuter = Color.rgb(44, 244, 255),
            windmillInner = Color.rgb(255, 52, 174),
            highwayFillTop = Color.argb(124, 172, 18, 112),
            highwayFillMid = Color.argb(130, 32, 112, 164),
            highwayFillBot = Color.argb(136, 182, 20, 116),
            highwayRailOuter = Color.argb(242, 220, 234, 248),
            highwayRailInner = Color.argb(230, 255, 56, 168),
            highwayChevronPrimary = Color.rgb(64, 248, 255),
            highwayChevronSecondary = Color.rgb(255, 58, 174),
            throughInner = Color.rgb(48, 248, 255),
            throughOuter = Color.rgb(14, 116, 194),
            denchuInner = Color.rgb(255, 62, 182),
            denchuOuter = Color.rgb(168, 16, 108),
            attackerInner = Color.rgb(72, 246, 255),
            attackerOuter = Color.rgb(226, 28, 138),
            vLampInner = Color.rgb(255, 58, 170),
            vLampOuter = Color.rgb(156, 16, 98),
            hesoInner = Color.rgb(255, 64, 168),
            hesoOuter = Color.rgb(168, 18, 102),
            leftPocketInner = Color.rgb(112, 244, 255),
            leftPocketOuter = Color.rgb(24, 108, 184),
            stageGlowInner = Color.argb(104, 56, 238, 255),
            stageGlowOuter = Color.argb(48, 255, 54, 164),
            medalRimLight = Color.rgb(230, 240, 252),
            medalRimDark = Color.rgb(92, 106, 134),
            medalPlateTop = Color.rgb(18, 24, 42),
            medalPlateBot = Color.rgb(9, 12, 24),
            medalText = Color.rgb(240, 252, 255),
            medalJewel = Color.rgb(255, 46, 166),
            portalTrimOuter = Color.argb(232, 54, 244, 255),
            portalTrimInner = Color.argb(180, 255, 56, 166)
        )

        // 5: P 羽根モノ・V-ZONE クラシック — Deep Emerald-Mahogany Vintage Parlor + Antique Brass Art-Deco
        5 -> BoardPalette(
            outerSurround = Color.rgb(12, 8, 6),
            baseCenter = Color.rgb(20, 48, 38),
            baseMid = Color.rgb(14, 32, 26),
            baseRim = Color.rgb(18, 12, 12),
            baseEdge = Color.rgb(10, 6, 6),
            leftTintTop = Color.argb(28, 232, 184, 72),
            leftTintMid = Color.argb(24, 42, 196, 124),
            leftTintBot = Color.argb(22, 186, 56, 48),
            aimArcColor = Color.argb(210, 246, 204, 96),
            aimTickColor = Color.argb(220, 58, 224, 148),
            warpAccent = Color.rgb(52, 232, 146),
            windmillOuter = Color.rgb(246, 204, 96),
            windmillInner = Color.rgb(52, 228, 142),
            highwayFillTop = Color.argb(122, 108, 24, 24),
            highwayFillMid = Color.argb(136, 136, 86, 22),
            highwayFillBot = Color.argb(138, 96, 20, 22),
            highwayRailOuter = Color.argb(242, 248, 212, 108),
            highwayRailInner = Color.argb(210, 56, 228, 142),
            highwayChevronPrimary = Color.rgb(252, 216, 102),
            highwayChevronSecondary = Color.rgb(56, 234, 148),
            throughInner = Color.rgb(66, 238, 152),
            throughOuter = Color.rgb(18, 126, 76),
            denchuInner = Color.rgb(248, 198, 74),
            denchuOuter = Color.rgb(154, 92, 18),
            attackerInner = Color.rgb(255, 214, 88),
            attackerOuter = Color.rgb(188, 42, 34),
            vLampInner = Color.rgb(255, 224, 98),
            vLampOuter = Color.rgb(196, 36, 36),
            hesoInner = Color.rgb(238, 52, 48),
            hesoOuter = Color.rgb(154, 18, 20),
            leftPocketInner = Color.rgb(248, 208, 98),
            leftPocketOuter = Color.rgb(142, 92, 24),
            stageGlowInner = Color.argb(106, 255, 222, 134),
            stageGlowOuter = Color.argb(48, 42, 204, 128),
            medalRimLight = Color.rgb(255, 234, 156),
            medalRimDark = Color.rgb(144, 102, 36),
            medalPlateTop = Color.rgb(34, 16, 14),
            medalPlateBot = Color.rgb(16, 8, 8),
            medalText = Color.rgb(255, 242, 196),
            medalJewel = Color.rgb(42, 224, 138),
            portalTrimOuter = Color.argb(238, 248, 208, 102),
            portalTrimInner = Color.argb(176, 48, 218, 136)
        )

        // 0: e Re:鬼がかり 2 — Royal Crimson + Champagne Gold + Violet
        else -> BoardPalette(
            outerSurround = Color.rgb(9, 6, 18),
            baseCenter = Color.rgb(52, 22, 62),
            baseMid = Color.rgb(30, 13, 44),
            baseRim = Color.rgb(17, 8, 28),
            baseEdge = Color.rgb(9, 5, 18),
            leftTintTop = Color.argb(28, 152, 92, 242),
            leftTintMid = Color.argb(22, 198, 148, 238),
            leftTintBot = Color.argb(22, 244, 196, 122),
            aimArcColor = Color.argb(204, 255, 224, 146),
            aimTickColor = Color.argb(215, 242, 68, 114),
            warpAccent = Color.rgb(198, 136, 255),
            windmillOuter = Color.rgb(255, 224, 142),
            windmillInner = Color.rgb(238, 62, 112),
            highwayFillTop = Color.argb(128, 168, 20, 62),
            highwayFillMid = Color.argb(138, 194, 114, 24),
            highwayFillBot = Color.argb(140, 158, 16, 52),
            highwayRailOuter = Color.argb(238, 255, 228, 136),
            highwayRailInner = Color.argb(205, 242, 68, 108),
            highwayChevronPrimary = Color.rgb(255, 236, 152),
            highwayChevronSecondary = Color.rgb(242, 56, 98),
            throughInner = Color.rgb(198, 134, 255),
            throughOuter = Color.rgb(102, 36, 186),
            denchuInner = Color.rgb(244, 68, 124),
            denchuOuter = Color.rgb(156, 20, 72),
            attackerInner = Color.rgb(255, 218, 92),
            attackerOuter = Color.rgb(208, 28, 52),
            vLampInner = Color.rgb(248, 62, 96),
            vLampOuter = Color.rgb(164, 14, 46),
            hesoInner = Color.rgb(244, 48, 86),
            hesoOuter = Color.rgb(162, 14, 44),
            leftPocketInner = Color.rgb(255, 224, 138),
            leftPocketOuter = Color.rgb(164, 108, 34),
            stageGlowInner = Color.argb(102, 255, 228, 178),
            stageGlowOuter = Color.argb(46, 212, 62, 132),
            medalRimLight = Color.rgb(255, 236, 164),
            medalRimDark = Color.rgb(154, 108, 42),
            medalPlateTop = Color.rgb(42, 14, 46),
            medalPlateBot = Color.rgb(18, 7, 24),
            medalText = Color.rgb(255, 242, 204),
            medalJewel = Color.rgb(236, 38, 82),
            portalTrimOuter = Color.argb(232, 255, 224, 138),
            portalTrimInner = Color.argb(160, 224, 58, 112)
        )
    }

    private fun renderBoardBitmap(themeIndex: Int): Bitmap {
        val pal = paletteFor(themeIndex)
        val bmp = Bitmap.createBitmap(TEX_W * RENDER_SCALE, TEX_H * RENDER_SCALE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(RENDER_SCALE.toFloat(), RENDER_SCALE.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Deep theme-matched surround outside the circular glass portal
        c.drawColor(pal.outerSurround)

        val portalCx = wx(0f)
        val portalCy = wy(0.270f)
        val portalR = wr(0.206f)

        c.save()
        val portalClip = Path().apply { addCircle(portalCx, portalCy, portalR, Path.Direction.CW) }
        c.clipPath(portalClip)

        // 2. Rich deep velvet / satin-carbon / crystal-ocean playfield base
        //    Carefully darkened so 1.6 mm brass pins and 11 mm chrome steel balls pop immediately!
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            portalCx, wy(0.285f), portalR * 1.12f,
            intArrayOf(pal.baseCenter, pal.baseMid, pal.baseRim, pal.baseEdge),
            floatArrayOf(0f, 0.44f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, TEX_W.toFloat(), TEX_H.toFloat(), p)
        p.shader = null

        // 3. Bespoke low-contrast theme filigree (ALL strokes/fills strictly alpha <= 35!)
        when (themeIndex) {
            0 -> drawOnigakariFiligree(c, portalCx, portalCy, portalR)
            1 -> drawEvaAtFieldBackdrop(c, portalCx, portalCy, portalR)
            2 -> drawGaroMakaiBackdrop(c, portalCx, portalCy, portalR)
            3 -> drawOceanLagoonBackdrop(c, portalCx, portalCy, portalR)
            4 -> drawNeonCyberBackdrop(c, portalCx, portalCy, portalR)
            5 -> drawHanemonoArtDecoBackdrop(c, portalCx, portalCy, portalR)
            6 -> drawHaouSevenStarBackdrop(c, portalCx, portalCy, portalR)
            7 -> drawLupinVaultBackdrop(c, portalCx, portalCy, portalR)
            8 -> drawSengokuMakieBackdrop(c, portalCx, portalCy, portalR)
            9 -> drawStellarCathedralBackdrop(c, portalCx, portalCy, portalR)
            10 -> drawRaijinThunderBackdrop(c, portalCx, portalCy, portalR)
            11 -> drawDragonPhoenixBackdrop(c, portalCx, portalCy, portalR)
            12 -> drawCrimsonValkyrieBackdrop(c, portalCx, portalCy, portalR)
            13 -> drawRoyalPharaohBackdrop(c, portalCx, portalCy, portalR)
        }

        if (MachineId.entries.getOrNull(themeIndex)?.isHanemono == true) {
            // 100% AUTHENTIC SYMMETRIC HANEMONO PLAYFIELD (NO Digipachi Right-Highway スルー/電チュー!)
            drawHanemonoSymmetricPlayfield(c, pal)
        } else {
            // 4. Subtle satin Left Normal-Shooting Zone glaze (low alpha to keep pin contrast razor-sharp)
            val leftZoneRect = RectF(wx(-0.196f), wy(0.455f), wx(-0.088f), wy(0.075f))
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(
                leftZoneRect.left, leftZoneRect.top, leftZoneRect.right, leftZoneRect.bottom,
                intArrayOf(pal.leftTintTop, pal.leftTintMid, pal.leftTintBot),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(leftZoneRect, p)
            p.shader = null

            // Refined graduated metallic Bukkomi aiming arc (graphic-only, no debug text)
            drawRefinedAimGuide(c, wx(0f), wy(0.335f), wr(0.172f), 202f, 238f, pal.aimArcColor, pal.aimTickColor)

            // Left Windmill precision rosette at (-0.132, 0.218)
            drawWindmillRosette(c, -0.132f, 0.218f, 0.024f, pal.windmillOuter, pal.windmillInner)

            // Left Warp Gate inlaid portal icon at (-0.114, 0.272) (graphic-only, no debug text)
            drawWarpGateEmblem(c, -0.114f, 0.272f, pal.warpAccent, pal.medalRimLight)

            // 5. DEDICATED RIGHT-SHOOTING HIGHWAY (x in [+0.090, +0.200])
            drawRightShootingHighway(c, themeIndex, pal)

            // 6. Glowing Right-Highway Station Halos + Integrated Parlor Micro-Emblems
            drawPocketHalo(c, 0.148f, 0.352f, 0.030f, pal.throughInner, pal.throughOuter)
            drawHaloMicroEmblem(c, 0.148f, 0.371f, "スルー", pal.throughInner, pal.medalPlateTop, pal.medalRimLight)

            drawPocketHalo(c, 0.144f, 0.228f, 0.032f, pal.denchuInner, pal.denchuOuter)
            drawHaloMicroEmblem(c, 0.144f, 0.249f, "電チュー", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)

            drawPocketHalo(c, 0.162f, 0.180f, 0.026f, pal.vLampInner, pal.vLampOuter)
            drawVLampJewelCrest(c, 0.162f, 0.180f, pal.vLampInner, pal.medalRimLight)

            drawPocketHalo(c, 0.126f, 0.142f, 0.048f, pal.attackerInner, pal.attackerOuter)
            drawAttackerArmoredFrame(c, 0.126f, 0.142f, pal.attackerInner, pal.medalRimLight)

            // 7. CENTER LOWER STAGE CRADLE + HESO + INLAID START MEDALLION + OUT DRAIN
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                wx(0f), wy(0.142f), wr(0.088f),
                intArrayOf(pal.stageGlowInner, pal.stageGlowOuter, Color.TRANSPARENT),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(wx(0f), wy(0.142f), wr(0.088f), p)
            p.shader = null

            drawStageCradleAccent(c, pal.medalRimLight, pal.hesoInner)

            drawPocketHalo(c, 0.0f, 0.132f, 0.036f, pal.hesoInner, pal.hesoOuter)
            drawPocketHalo(c, -0.128f, 0.118f, 0.025f, pal.leftPocketInner, pal.leftPocketOuter)
            drawOutPocketDrainRing(c, 0.0f, 0.056f, 0.022f, pal)

            // Authentic inlaid metallic START jewel medallion beneath Heso
            drawStartJewelMedallion(c, 0.0f, 0.100f, pal)
        }

        // 8. Double-beveled circular glass portal inner trim
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6.5f
        p.color = pal.portalTrimOuter
        c.drawCircle(portalCx, portalCy, portalR - 4f, p)
        p.strokeWidth = 2.0f
        p.color = pal.portalTrimInner
        c.drawCircle(portalCx, portalCy, portalR - 11.5f, p)

        c.restore()
        return bmp
    }

    // -------------------------------------------------------------------------
    // THEME 0: e Re:鬼がかり 2 — Champagne-Gold Occult Magic Circle & Cherry-Crimson Filigree (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawOnigakariFiligree(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(32, 255, 224, 152)
        }
        val crimson = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(28, 255, 76, 128)
        }

        // Refined occult astrolabe rings
        gold.strokeWidth = 2.4f
        c.drawCircle(cx, cy, wr(0.184f), gold)
        gold.strokeWidth = 1.4f
        gold.color = Color.argb(26, 255, 224, 152)
        c.drawCircle(cx, cy, wr(0.172f), gold)
        c.drawCircle(cx, cy, wr(0.146f), gold)
        c.drawCircle(cx, cy, wr(0.118f), gold)

        // 24 subtle degree ticks between outer magic-circle rings
        gold.strokeWidth = 1.6f
        gold.color = Color.argb(30, 255, 224, 152)
        val rIn = wr(0.172f)
        val rOut = wr(0.184f)
        for (i in 0 until 24) {
            val a = i * (2.0 * PI / 24.0)
            c.drawLine(
                cx + (cos(a) * rIn).toFloat(), cy + (sin(a) * rIn).toFloat(),
                cx + (cos(a) * rOut).toFloat(), cy + (sin(a) * rOut).toFloat(),
                gold
            )
        }

        // Dual rotated sacred squares (classic 8-point occult seal)
        gold.strokeWidth = 1.8f
        gold.color = Color.argb(26, 255, 220, 142)
        val starR = wr(0.146f)
        for (offsetDeg in listOf(0.0, 45.0)) {
            val path = Path()
            for (k in 0 until 4) {
                val a = Math.toRadians(offsetDeg + k * 90.0)
                val px = cx + (cos(a) * starR).toFloat()
                val py = cy + (sin(a) * starR).toFloat()
                if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            c.drawPath(path, gold)
        }

        // Delicate cherry-crimson scalloped filigree arcs around the outer velvet rim
        crimson.strokeWidth = 2.2f
        val petalCount = 12
        val petalOrbit = portalR * 0.86f
        val petalR = wr(0.042f)
        for (i in 0 until petalCount) {
            val a = i * (2.0 * PI / petalCount)
            val px = cx + (cos(a) * petalOrbit).toFloat()
            val py = cy + (sin(a) * petalOrbit).toFloat()
            c.drawCircle(px, py, petalR, crimson)
        }

        // Secondary delicate crimson crescent halo
        crimson.strokeWidth = 1.5f
        crimson.color = Color.argb(24, 255, 92, 154)
        c.drawCircle(cx, cy, wr(0.160f), crimson)
    }

    // -------------------------------------------------------------------------
    // THEME 1: e 蒼穹のヴァルキリー IMPACT — Acid-Green AT-Field Hex Grid + Eva-Violet Circuits (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawEvaAtFieldBackdrop(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        val hexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(28, 46, 255, 118)
        }

        // Clean hexagonal AT-Field honeycomb lattice
        val hexR = 34f
        val dx = hexR * 1.5f
        val dy = hexR * sqrt(3f)
        val hexPath = Path()
        var col = 0
        var x = -hexR
        while (x < TEX_W + hexR) {
            val yOffset = if (col % 2 == 0) 0f else dy * 0.5f
            var y = -hexR + yOffset
            while (y < TEX_H + hexR) {
                val distSq = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                if (distSq <= (portalR + hexR) * (portalR + hexR)) {
                    hexPath.reset()
                    for (k in 0 until 6) {
                        val a = Math.toRadians(k * 60.0)
                        val vx = x + (cos(a) * hexR).toFloat()
                        val vy = y + (sin(a) * hexR).toFloat()
                        if (k == 0) hexPath.moveTo(vx, vy) else hexPath.lineTo(vx, vy)
                    }
                    hexPath.close()
                    c.drawPath(hexPath, hexPaint)
                }
                y += dy
            }
            x += dx
            col++
        }

        // Concentric octagonal AT-Field interference rings
        val octPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            color = Color.argb(33, 62, 255, 132)
        }
        for (rMeters in listOf(0.178f, 0.148f, 0.118f)) {
            val r = wr(rMeters)
            val oct = Path()
            for (k in 0 until 8) {
                val a = Math.toRadians(22.5 + k * 45.0)
                val vx = cx + (cos(a) * r).toFloat()
                val vy = cy + (sin(a) * r).toFloat()
                if (k == 0) oct.moveTo(vx, vy) else oct.lineTo(vx, vy)
            }
            oct.close()
            c.drawPath(oct, octPaint)
            octPaint.strokeWidth = 1.6f
            octPaint.color = Color.argb(26, 62, 255, 132)
        }

        // Eva-violet precision tactical circuit lines + terminal node pads
        val circuitStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            strokeCap = Paint.Cap.SQUARE
            color = Color.argb(34, 168, 86, 255)
        }
        val circuitNode = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(35, 182, 108, 255)
        }
        val traces = listOf(
            listOf(-0.188f to 0.365f, -0.155f to 0.332f, -0.155f to 0.258f, -0.132f to 0.235f),
            listOf(-0.182f to 0.185f, -0.148f to 0.152f, -0.095f to 0.152f, -0.072f to 0.128f),
            listOf(-0.122f to 0.430f, -0.092f to 0.400f, -0.048f to 0.400f),
            listOf(-0.078f to 0.088f, -0.048f to 0.112f, 0.048f to 0.112f, 0.078f to 0.088f),
            listOf(0.054f to 0.430f, 0.082f to 0.402f, 0.082f to 0.320f)
        )
        for (trace in traces) {
            val pth = Path()
            trace.forEachIndexed { idx, (tx, ty) ->
                if (idx == 0) pth.moveTo(wx(tx), wy(ty)) else pth.lineTo(wx(tx), wy(ty))
            }
            c.drawPath(pth, circuitStroke)
            val (ex, ey) = trace.last()
            c.drawCircle(wx(ex), wy(ey), 5.5f, circuitNode)
        }
    }

    // -------------------------------------------------------------------------
    // THEME 2: P 黄金牙狼 GOD SLAYER — 24K Sacred Makai Gold Runes & Dragon-Scale Border (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawGaroMakaiBackdrop(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        val goldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(34, 255, 206, 78)
        }

        // Overlapping 24K gold dragon-scale ring hugging the circular portal perimeter
        goldStroke.strokeWidth = 2.0f
        val scaleRings = listOf(portalR * 0.94f to 28, portalR * 0.87f to 24)
        for ((ringR, count) in scaleRings) {
            val scaleR = wr(0.025f)
            val offset = if (count == 24) PI / count else 0.0
            for (i in 0 until count) {
                val a = offset + i * (2.0 * PI / count)
                val sx = cx + (cos(a) * ringR).toFloat()
                val sy = cy + (sin(a) * ringR).toFloat()
                val deg = Math.toDegrees(a).toFloat()
                val oval = RectF(sx - scaleR, sy - scaleR, sx + scaleR, sy + scaleR)
                c.drawArc(oval, deg + 110f, 140f, false, goldStroke)
            }
            goldStroke.color = Color.argb(26, 255, 196, 66)
        }

        // Concentric Makai rune compass rings
        goldStroke.strokeWidth = 2.5f
        goldStroke.color = Color.argb(34, 255, 212, 86)
        val outerRuneR = wr(0.168f)
        val innerRuneR = wr(0.144f)
        c.drawCircle(cx, cy, outerRuneR, goldStroke)
        goldStroke.strokeWidth = 1.6f
        goldStroke.color = Color.argb(28, 255, 206, 78)
        c.drawCircle(cx, cy, innerRuneR, goldStroke)
        c.drawCircle(cx, cy, wr(0.116f), goldStroke)

        // 16 angular sacred Makai rune glyphs engraved around the ring band
        goldStroke.strokeWidth = 2.1f
        goldStroke.color = Color.argb(33, 255, 214, 92)
        val midRuneR = (outerRuneR + innerRuneR) * 0.5f
        for (i in 0 until 16) {
            val a = i * (2.0 * PI / 16.0)
            val gx = cx + (cos(a) * midRuneR).toFloat()
            val gy = cy + (sin(a) * midRuneR).toFloat()
            c.save()
            c.translate(gx, gy)
            c.rotate(Math.toDegrees(a).toFloat() + 90f)
            // Angular spear-rune sigil
            c.drawLine(0f, -11f, 0f, 11f, goldStroke)
            c.drawLine(-7f, -4f, 0f, -11f, goldStroke)
            c.drawLine(7f, -4f, 0f, -11f, goldStroke)
            if (i % 2 == 0) {
                c.drawLine(-6f, 5f, 6f, 5f, goldStroke)
            } else {
                c.drawLine(-6f, 2f, 0f, 9f, goldStroke)
                c.drawLine(6f, 2f, 0f, 9f, goldStroke)
            }
            c.restore()
        }

        // 4 cardinal Makai diamond crests
        goldStroke.strokeWidth = 1.8f
        goldStroke.color = Color.argb(28, 255, 190, 68)
        for (k in 0 until 4) {
            val a = Math.toRadians(k * 90.0 + 45.0)
            val dx = cx + (cos(a) * wr(0.128f)).toFloat()
            val dy = cy + (sin(a) * wr(0.128f)).toFloat()
            val dPath = Path().apply {
                moveTo(dx, dy - 14f)
                lineTo(dx + 10f, dy)
                lineTo(dx, dy + 14f)
                lineTo(dx - 10f, dy)
                close()
            }
            c.drawPath(dPath, goldStroke)
        }
    }

    // -------------------------------------------------------------------------
    // THEME 3: P 沖海ラグーン・マリンFEVER — Sunlit Aqua Caustics, Coral Silhouettes & Pearl Bubbles (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawOceanLagoonBackdrop(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        // Shimmering sunlit aqua water caustics (organic interlocking wave ribbons)
        val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(30, 146, 250, 255)
        }
        val causticPath = Path()
        for (row in 0 until 8) {
            val baseY = cy - portalR * 0.78f + row * (portalR * 0.22f)
            val amp = 14f + (row % 3) * 6f
            val phase = row * 1.15f
            causticPath.reset()
            var stepX = cx - portalR
            var first = true
            while (stepX <= cx + portalR) {
                val t = (stepX - (cx - portalR)) / (portalR * 2f)
                val wyCur = baseY + sin(t * 4.5f * PI.toFloat() + phase) * amp +
                    cos(t * 9.0f * PI.toFloat() - phase * 0.7f) * (amp * 0.35f)
                if (first) {
                    causticPath.moveTo(stepX, wyCur)
                    first = false
                } else {
                    causticPath.lineTo(stepX, wyCur)
                }
                stepX += 18f
            }
            causticPaint.color = if (row % 2 == 0) {
                Color.argb(30, 148, 252, 255)
            } else {
                Color.argb(22, 92, 232, 255)
            }
            c.drawPath(causticPath, causticPaint)
        }

        // Delicate branching coral silhouettes nestled along lower-left and lower lagoon rim (warm coral-orange & aqua, zero pink)
        val coralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6.5f
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(28, 255, 134, 72)
        }
        drawCoralBranch(c, wx(-0.155f), wy(0.095f), -75f, 64f, 3, coralPaint)
        coralPaint.color = Color.argb(26, 255, 186, 102)
        drawCoralBranch(c, wx(-0.182f), wy(0.150f), -58f, 48f, 2, coralPaint)
        coralPaint.color = Color.argb(25, 118, 244, 224)
        drawCoralBranch(c, wx(-0.068f), wy(0.068f), -102f, 46f, 2, coralPaint)

        // Ascending translucent pearl bubbles
        val bubbleRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            color = Color.argb(34, 212, 252, 255)
        }
        val bubbleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(14, 180, 248, 255)
        }
        val bubbleGlint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(35, 255, 255, 255)
        }
        val bubbles = listOf(
            Triple(-0.168f, 0.355f, 13f),
            Triple(-0.146f, 0.328f, 8f),
            Triple(-0.174f, 0.278f, 16f),
            Triple(-0.142f, 0.168f, 12f),
            Triple(-0.104f, 0.146f, 9f),
            Triple(-0.084f, 0.395f, 14f),
            Triple(-0.052f, 0.422f, 9f),
            Triple(0.048f, 0.415f, 12f),
            Triple(0.072f, 0.382f, 8f),
            Triple(-0.056f, 0.188f, 11f),
            Triple(0.054f, 0.174f, 10f),
            Triple(-0.036f, 0.088f, 8f)
        )
        for ((bx, by, br) in bubbles) {
            val px = wx(bx)
            val py = wy(by)
            c.drawCircle(px, py, br, bubbleFill)
            c.drawCircle(px, py, br, bubbleRim)
            c.drawCircle(px - br * 0.34f, py - br * 0.34f, br * 0.22f, bubbleGlint)
        }
    }

    private fun drawCoralBranch(
        c: Canvas,
        startX: Float,
        startY: Float,
        angleDeg: Float,
        length: Float,
        depth: Int,
        paint: Paint
    ) {
        if (depth <= 0 || length < 10f) return
        val rad = Math.toRadians(angleDeg.toDouble())
        val endX = startX + (cos(rad) * length).toFloat()
        val endY = startY + (sin(rad) * length).toFloat()
        val prevWidth = paint.strokeWidth
        paint.strokeWidth = 2.4f + depth * 1.6f
        c.drawLine(startX, startY, endX, endY, paint)
        drawCoralBranch(c, endX, endY, angleDeg - 26f, length * 0.68f, depth - 1, paint)
        drawCoralBranch(c, endX, endY, angleDeg + 24f, length * 0.64f, depth - 1, paint)
        paint.strokeWidth = prevWidth
    }

    // -------------------------------------------------------------------------
    // THEME 4: P 機動戦姫 NEON CYBERPUNK — Cyan/Hot-Pink Synthwave Horizon & Angular EQ Bars (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawNeonCyberBackdrop(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        val cyanLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(30, 38, 246, 255)
        }
        val pinkLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(28, 255, 52, 168)
        }

        // Synthwave vector horizon line + perspective grid in lower hemisphere
        val horizonY = wy(0.245f)
        pinkLine.strokeWidth = 2.2f
        c.drawLine(cx - portalR, horizonY, cx + portalR, horizonY, pinkLine)

        // Exponentially spaced horizontal synthwave perspective scanlines below horizon
        pinkLine.strokeWidth = 1.4f
        var offset = 12f
        for (i in 0 until 10) {
            val y = horizonY + offset
            if (y < cy + portalR) {
                c.drawLine(cx - portalR, y, cx + portalR, y, pinkLine)
            }
            offset = offset * 1.38f + 5f
        }

        // Perspective vanishing lines fanning cleanly from center horizon
        cyanLine.strokeWidth = 1.5f
        for (i in -6..6) {
            val bottomX = cx + i * 115f
            c.drawLine(cx + i * 18f, horizonY, bottomX, cy + portalR, cyanLine)
        }

        // Subtle crisp upper cyber reticle rings
        cyanLine.strokeWidth = 1.8f
        cyanLine.color = Color.argb(26, 48, 244, 255)
        c.drawCircle(cx, cy, wr(0.178f), cyanLine)
        pinkLine.color = Color.argb(24, 255, 58, 174)
        c.drawCircle(cx, cy, wr(0.148f), pinkLine)

        // Angular synthwave equalizer bar clusters along left perimeter & upper arch
        val eqCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(32, 36, 246, 255)
        }
        val eqPink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(30, 255, 52, 168)
        }
        val barHeights = intArrayOf(22, 38, 28, 52, 34, 46, 24, 42, 30, 56, 36, 20)
        for (i in barHeights.indices) {
            val barY = wy(0.415f - i * 0.024f)
            val barW = barHeights[i].toFloat()
            val barH = 10f
            val xLeft = wx(-0.194f)
            val barPaint = if (i % 2 == 0) eqCyan else eqPink
            val skewPath = Path().apply {
                moveTo(xLeft, barY - barH * 0.5f)
                lineTo(xLeft + barW, barY - barH * 0.5f)
                lineTo(xLeft + barW - 7f, barY + barH * 0.5f)
                lineTo(xLeft, barY + barH * 0.5f)
                close()
            }
            c.drawPath(skewPath, barPaint)
        }
    }

    // -------------------------------------------------------------------------
    // DEDICATED RIGHT-SHOOTING HIGHWAY (Distinct styling + Sleek Glowing Chevron Lane)
    // -------------------------------------------------------------------------
    private fun drawRightShootingHighway(c: Canvas, themeIndex: Int, pal: BoardPalette) {
        val rightLanePath = Path().apply {
            moveTo(wx(0.090f), wy(0.452f))
            lineTo(wx(0.200f), wy(0.452f))
            lineTo(wx(0.200f), wy(0.136f))
            lineTo(wx(0.062f), wy(0.062f))
            lineTo(wx(0.090f), wy(0.195f))
            close()
        }

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            wx(0.090f), wy(0.45f), wx(0.198f), wy(0.08f),
            intArrayOf(pal.highwayFillTop, pal.highwayFillMid, pal.highwayFillBot),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(rightLanePath, p)
        p.shader = null

        // Theme-specific highway surface accent clipped inside the lane
        c.save()
        c.clipPath(rightLanePath)
        when (themeIndex) {
            // Eva Impact: Industrial yellow-black CAUTION diagonal hazard edge stripes!
            1 -> {
                val hazardYellow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.argb(175, 255, 192, 18)
                }
                val hazardDark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.argb(190, 14, 15, 20)
                }
                val stripL = wx(0.176f)
                val stripR = wx(0.204f)
                c.drawRect(stripL, wy(0.46f), stripR, wy(0.12f), hazardDark)
                val stripeStep = 28f
                var sy = wy(0.46f)
                while (sy < wy(0.11f)) {
                    val tri = Path().apply {
                        moveTo(stripL, sy)
                        lineTo(stripR, sy - 18f)
                        lineTo(stripR, sy - 4f)
                        lineTo(stripL, sy + 14f)
                        close()
                    }
                    c.drawPath(tri, hazardYellow)
                    sy += stripeStep
                }
                // Inner thin warning stripe along left edge of highway
                val innerStripL = wx(0.088f)
                val innerStripR = wx(0.098f)
                c.drawRect(innerStripL, wy(0.46f), innerStripR, wy(0.18f), hazardDark)
                sy = wy(0.46f)
                while (sy < wy(0.17f)) {
                    val tri = Path().apply {
                        moveTo(innerStripL, sy)
                        lineTo(innerStripR, sy - 8f)
                        lineTo(innerStripR, sy - 1f)
                        lineTo(innerStripL, sy + 7f)
                        close()
                    }
                    c.drawPath(tri, hazardYellow)
                    sy += 20f
                }
            }

            // Garo Gold: Molten solar-gold & ruby flame tongue accents along outer edge
            2 -> {
                val flamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 4.0f
                    color = Color.argb(115, 255, 188, 42)
                }
                for (i in 0 until 7) {
                    val fy = wy(0.435f - i * 0.045f)
                    val fx = wx(0.184f)
                    val flame = Path().apply {
                        moveTo(fx + 14f, fy - 18f)
                        quadTo(fx - 12f, fy, fx + 12f, fy + 20f)
                    }
                    c.drawPath(flame, flamePaint)
                }
            }

            // Ocean Paradise: Shimmering tropical wave highlights inside coral-gold runway
            3 -> {
                val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3.0f
                    color = Color.argb(105, 255, 246, 178)
                }
                for (i in 0 until 6) {
                    val wyPos = wy(0.430f - i * 0.052f)
                    val wave = Path().apply {
                        moveTo(wx(0.096f), wyPos)
                        quadTo(wx(0.128f), wyPos - 11f, wx(0.150f), wyPos)
                        quadTo(wx(0.172f), wyPos + 11f, wx(0.196f), wyPos)
                    }
                    c.drawPath(wave, wavePaint)
                }
            }

            // Neon Cyberpunk: Subtle vertical dual-tone cyber speed lines
            4 -> {
                val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.0f
                    color = Color.argb(85, 62, 248, 255)
                }
                c.drawLine(wx(0.104f), wy(0.448f), wx(0.104f), wy(0.175f), speedPaint)
                speedPaint.color = Color.argb(85, 255, 58, 172)
                c.drawLine(wx(0.184f), wy(0.448f), wx(0.184f), wy(0.145f), speedPaint)
            }

            // Stellar Angel: Delicate stained-glass celestial rose-gold & sapphire lancet arches
            9 -> {
                val archPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.6f
                    color = Color.argb(105, 255, 206, 224)
                }
                for (i in 0 until 6) {
                    val ay = wy(0.428f - i * 0.050f)
                    val ax = wx(0.146f)
                    val lancet = Path().apply {
                        moveTo(ax - 24f, ay + 14f)
                        quadTo(ax, ay - 22f, ax + 24f, ay + 14f)
                    }
                    c.drawPath(lancet, archPaint)
                }
            }

            // Raijin God: High-voltage electric zigzag lightning rails inside the right highway!
            10 -> {
                val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.8f
                    color = Color.argb(118, 48, 240, 255)
                }
                val bolt = Path().apply {
                    moveTo(wx(0.148f), wy(0.448f))
                    lineTo(wx(0.168f), wy(0.398f))
                    lineTo(wx(0.126f), wy(0.352f))
                    lineTo(wx(0.172f), wy(0.302f))
                    lineTo(wx(0.132f), wy(0.246f))
                    lineTo(wx(0.166f), wy(0.192f))
                }
                c.drawPath(bolt, boltPaint)
            }

            // Dragon Phoenix: Imperial overlapping jade & gold dragon-scale wave crests
            11 -> {
                val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f
                    color = Color.argb(110, 44, 242, 168)
                }
                for (i in 0 until 7) {
                    val sy = wy(0.432f - i * 0.044f)
                    val sx = wx(0.146f)
                    c.drawArc(RectF(sx - 28f, sy - 16f, sx + 28f, sy + 16f), 0f, 180f, false, scalePaint)
                }
            }

            // Crimson Valkyrie 00: Precision Orbital Mecha Twin-Laser Reticle Gates
            12 -> {
                val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f
                }
                for (i in 0 until 6) {
                    val sy = wy(0.438f - i * 0.048f)
                    val sx = wx(0.148f)
                    laserPaint.color = if (i % 2 == 0) Color.argb(118, 255, 52, 96) else Color.argb(102, 224, 240, 255)
                    c.drawLine(sx - 26f, sy - 8f, sx, sy + 10f, laserPaint)
                    c.drawLine(sx + 26f, sy - 8f, sx, sy + 10f, laserPaint)
                }
            }
        }
        c.restore()

        // Double-beveled metallic highway border rails
        p.style = Paint.Style.STROKE
        p.strokeWidth = 8.5f
        p.color = Color.argb(180, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround))
        c.drawPath(rightLanePath, p)

        p.strokeWidth = 4.6f
        p.color = pal.highwayRailOuter
        c.drawPath(rightLanePath, p)

        p.strokeWidth = 1.8f
        p.color = pal.highwayRailInner
        c.drawPath(rightLanePath, p)

        // Sleek glowing downward directional chevron arrow lane (clean graphic guidance, no debug text)
        val chevronGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 11.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val chevronCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val chevronYs = listOf(0.432f, 0.410f, 0.388f, 0.312f, 0.290f, 0.194f)
        chevronYs.forEachIndexed { idx, cyMeters ->
            val ax = wx(if (cyMeters < 0.21f) 0.132f else 0.148f)
            val ay = wy(cyMeters)
            val hw = wr(if (idx == 0) 0.025f else 0.020f)
            val hh = wr(if (idx == 0) 0.011f else 0.009f)
            val isAlt = idx % 2 == 1
            val baseColor = if (isAlt) pal.highwayChevronSecondary else pal.highwayChevronPrimary

            val chevPath = Path().apply {
                moveTo(ax - hw, ay - hh)
                lineTo(ax, ay + hh)
                lineTo(ax + hw, ay - hh)
            }
            chevronGlow.color = Color.argb(92, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            c.drawPath(chevPath, chevronGlow)
            chevronCore.color = Color.argb(240, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            c.drawPath(chevPath, chevronCore)
        }
    }

    // -------------------------------------------------------------------------
    // AUTHENTIC INLAID METALLIC MEDALLIONS & PARLOR GRAPHIC EMBLEMS
    // -------------------------------------------------------------------------

    /**
     * Authentic inlaid metallic START jewel medallion directly below the Heso pocket.
     */
    private fun drawStartJewelMedallion(c: Canvas, xMeters: Float, yMeters: Float, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val halfW = wr(0.044f)
        val halfH = wr(0.0135f)
        val outerRect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        val innerRect = RectF(cx - halfW + 4.5f, cy - halfH + 4.5f, cx + halfW - 4.5f, cy + halfH - 4.5f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Recessed shadow under medallion (strictly theme-derived, zero plum leak)
        p.style = Paint.Style.FILL
        p.color = Color.argb(180, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround))
        c.drawRoundRect(
            RectF(outerRect.left, outerRect.top + 3f, outerRect.right, outerRect.bottom + 4f),
            halfH, halfH, p
        )

        // Metallic beveled outer rim
        p.shader = LinearGradient(
            cx, outerRect.top, cx, outerRect.bottom,
            intArrayOf(pal.medalRimLight, pal.medalRimDark, pal.medalRimLight),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRoundRect(outerRect, halfH, halfH, p)
        p.shader = null

        // Deep dark enamel inner plate
        p.shader = LinearGradient(
            cx, innerRect.top, cx, innerRect.bottom,
            intArrayOf(pal.medalPlateTop, pal.medalPlateBot),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawRoundRect(innerRect, halfH - 4f, halfH - 4f, p)
        p.shader = null

        // Subtle glass-gloss top reflection highlight
        p.color = Color.argb(38, 255, 255, 255)
        val glossRect = RectF(innerRect.left + 8f, innerRect.top + 2f, innerRect.right - 8f, cy)
        c.drawRoundRect(glossRect, halfH * 0.5f, halfH * 0.5f, p)

        // Faceted jewel studs on left & right shoulders (100% machine-themed gem + shadow)
        // Reset alpha to 255 before radial gradient shader (glossRect above left alpha=38!)
        p.color = Color.WHITE
        val studOffset = halfW - halfH * 0.92f
        val studR = halfH * 0.36f
        val jewelDeep = Color.argb(
            235,
            Color.red(pal.medalPlateBot),
            Color.green(pal.medalPlateBot),
            Color.blue(pal.medalPlateBot)
        )
        for (dir in listOf(-1f, 1f)) {
            val sx = cx + dir * studOffset
            p.shader = RadialGradient(
                sx - studR * 0.25f, cy - studR * 0.25f, studR * 1.2f,
                intArrayOf(Color.WHITE, pal.medalJewel, jewelDeep),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(sx, cy, studR, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f
            p.color = pal.medalRimLight
            c.drawCircle(sx, cy, studR, p)
            p.style = Paint.Style.FILL
        }

        // Crisp engraved metallic START inscription
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 21f
            letterSpacing = 0.14f
        }
        val baseline = cy - (tp.descent() + tp.ascent()) * 0.5f
        tp.color = Color.argb(205, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround))
        c.drawText("START", cx, baseline + 1.5f, tp)
        tp.color = pal.medalText
        c.drawText("START", cx, baseline, tp)
    }

    /**
     * Compact backlit micro-emblem integrated directly into the top bezel of the スルー / 電チュー halo.
     */
    private fun drawHaloMicroEmblem(
        c: Canvas,
        xMeters: Float,
        yMeters: Float,
        label: String,
        accentColor: Int,
        plateBg: Int,
        rimColor: Int
    ) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 15.5f
            letterSpacing = 0.06f
        }
        val textW = tp.measureText(label)
        val halfW = textW * 0.5f + 13f
        val halfH = 11.5f
        val pill = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(228, Color.red(plateBg), Color.green(plateBg), Color.blue(plateBg))
        }
        c.drawRoundRect(pill, halfH, halfH, bg)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
            color = Color.argb(220, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        c.drawRoundRect(pill, halfH, halfH, border)

        // Tiny metallic specular accent ticks on left & right edge
        val pip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(215, Color.red(rimColor), Color.green(rimColor), Color.blue(rimColor))
        }
        c.drawCircle(pill.left + 6.5f, cy, 2.0f, pip)
        c.drawCircle(pill.right - 6.5f, cy, 2.0f, pip)

        val baseline = cy - (tp.descent() + tp.ascent()) * 0.5f
        tp.color = Color.argb(245, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        c.drawText(label, cx, baseline, tp)
    }

    /**
     * Graphic-only inlaid Warp Gate portal emblem (no floating text).
     */
    private fun drawWarpGateEmblem(c: Canvas, xMeters: Float, yMeters: Float, accent: Int, rim: Int) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val r = wr(0.017f)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, r * 1.45f,
            intArrayOf(
                Color.argb(140, Color.red(accent), Color.green(accent), Color.blue(accent)),
                Color.argb(0, Color.red(accent), Color.green(accent), Color.blue(accent))
            ),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 1.45f, p)
        p.shader = null

        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.4f
        p.color = Color.argb(215, Color.red(rim), Color.green(rim), Color.blue(rim))
        c.drawCircle(cx, cy, r, p)

        // Nested right-pointing warp entry chevrons
        p.strokeWidth = 3.0f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = Color.argb(235, Color.red(accent), Color.green(accent), Color.blue(accent))
        for (dx in listOf(-5.5f, 3.5f)) {
            val chev = Path().apply {
                moveTo(cx + dx - 5f, cy - 8f)
                lineTo(cx + dx + 4f, cy)
                lineTo(cx + dx - 5f, cy + 8f)
            }
            c.drawPath(chev, p)
        }
    }

    /**
     * Graphic-only beveled V-chevron jewel crest inside the V-Lamp halo.
     */
    private fun drawVLampJewelCrest(c: Canvas, xMeters: Float, yMeters: Float, accent: Int, rim: Int) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(235, Color.red(rim), Color.green(rim), Color.blue(rim))
        }
        val vPath = Path().apply {
            moveTo(cx - 10f, cy - 8f)
            lineTo(cx, cy + 9f)
            lineTo(cx + 10f, cy - 8f)
        }
        c.drawPath(vPath, p)
        p.strokeWidth = 1.8f
        p.color = Color.argb(245, Color.red(accent), Color.green(accent), Color.blue(accent))
        c.drawPath(vPath, p)
    }

    /**
     * Graphic-only armored metallic intake surround for the Giant Attacker (no floating text).
     */
    private fun drawAttackerArmoredFrame(c: Canvas, xMeters: Float, yMeters: Float, accent: Int, rim: Int) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val hw = wr(0.036f)
        val hh = wr(0.015f)
        val rect = RectF(cx - hw, cy - hh, cx + hw, cy + hh)

        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.0f
            color = Color.argb(215, Color.red(rim), Color.green(rim), Color.blue(rim))
        }
        c.drawRoundRect(rect, 10f, 10f, p)

        // Inner neon accent bars on top & bottom lip
        p.strokeWidth = 2.2f
        p.color = Color.argb(225, Color.red(accent), Color.green(accent), Color.blue(accent))
        c.drawLine(cx - hw * 0.62f, cy - hh + 4f, cx + hw * 0.62f, cy - hh + 4f, p)
        c.drawLine(cx - hw * 0.62f, cy + hh - 4f, cx + hw * 0.62f, cy + hh - 4f, p)
    }

    /**
     * Subtle sculpted metallic cradle arc under the center stage (no floating STAGE text).
     */
    private fun drawStageCradleAccent(c: Canvas, rim: Int, accent: Int) {
        val cx = wx(0f)
        val cy = wy(0.190f)
        val r = wr(0.056f)
        val oval = RectF(cx - r, cy - r * 0.55f, cx + r, cy + r * 0.55f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(155, Color.red(rim), Color.green(rim), Color.blue(rim))
        }
        c.drawArc(oval, 24f, 132f, false, p)
        p.strokeWidth = 1.6f
        p.color = Color.argb(140, Color.red(accent), Color.green(accent), Color.blue(accent))
        val innerOval = RectF(cx - r * 0.76f, cy - r * 0.42f, cx + r * 0.76f, cy + r * 0.42f)
        c.drawArc(innerOval, 34f, 112f, false, p)
    }

    /**
     * Recessed theme-matched dark bevel drain ring for the Out pocket (no floating OUT text).
     */
    private fun drawOutPocketDrainRing(c: Canvas, x: Float, y: Float, radiusM: Float, pal: BoardPalette) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                Color.argb(190, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround)),
                Color.argb(105, Color.red(pal.medalPlateTop), Color.green(pal.medalPlateTop), Color.blue(pal.medalPlateTop)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.0f
        p.color = Color.argb(135, Color.red(pal.medalRimDark), Color.green(pal.medalRimDark), Color.blue(pal.medalRimDark))
        c.drawCircle(cx, cy, r * 0.54f, p)
    }

    private fun drawPocketHalo(c: Canvas, x: Float, y: Float, radiusM: Float, inner: Int, outer: Int) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    Color.argb(188, Color.red(inner), Color.green(inner), Color.blue(inner)),
                    Color.argb(82, Color.red(outer), Color.green(outer), Color.blue(outer)),
                    Color.argb(0, Color.red(outer), Color.green(outer), Color.blue(outer))
                ),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(cx, cy, r, p)

        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = Color.argb(208, Color.red(inner), Color.green(inner), Color.blue(inner))
        }
        c.drawCircle(cx, cy, r * 0.54f, rim)
    }

    private fun drawWindmillRosette(c: Canvas, x: Float, y: Float, radiusM: Float, outerColor: Int, innerColor: Int) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = Color.argb(168, Color.red(outerColor), Color.green(outerColor), Color.blue(outerColor))
        }
        c.drawCircle(cx, cy, r, p)
        p.strokeWidth = 1.8f
        p.color = Color.argb(150, Color.red(innerColor), Color.green(innerColor), Color.blue(innerColor))
        c.drawCircle(cx, cy, r * 0.64f, p)

        // 8 refined radial compass ticks
        p.strokeWidth = 1.6f
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            c.drawLine(
                cx + (cos(a) * r * 0.72f).toFloat(),
                cy + (sin(a) * r * 0.72f).toFloat(),
                cx + (cos(a) * r * 0.96f).toFloat(),
                cy + (sin(a) * r * 0.96f).toFloat(),
                p
            )
        }
    }

    private fun drawRefinedAimGuide(
        c: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        startDeg: Float,
        endDeg: Float,
        arcColor: Int,
        tickColor: Int
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.2f
            strokeCap = Paint.Cap.ROUND
            color = arcColor
        }
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, startDeg, endDeg - startDeg, false, p)

        // Subtle graduated calibration ticks + center sweet-spot diamond pip
        p.strokeWidth = 2.2f
        p.color = tickColor
        val tickCount = 6
        for (i in 0..tickCount) {
            val deg = startDeg + (endDeg - startDeg) * (i / tickCount.toFloat())
            val rad = Math.toRadians(deg.toDouble())
            val tickLen = if (i == tickCount / 2) 13f else 7f
            c.drawLine(
                cx + (cos(rad) * (r - tickLen)).toFloat(),
                cy + (sin(rad) * (r - tickLen)).toFloat(),
                cx + (cos(rad) * (r + tickLen * 0.5f)).toFloat(),
                cy + (sin(rad) * (r + tickLen * 0.5f)).toFloat(),
                p
            )
        }
    }

    /**
     * Theme 5: P 羽根モノ・V-ZONE クラシック — Subtle Art-Deco radial brass fan rays & clockwork gear rings
     * strictly at alpha <= 32 over deep emerald-mahogany parlor velvet!
     */
    private fun drawHanemonoArtDecoBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Subtle Art-Deco sunburst fan arcs (brass gold alpha=26)
        p.color = Color.argb(26, 248, 206, 102)
        p.strokeWidth = 2.0f
        for (i in 0 until 18) {
            val a = i * (PI / 9.0)
            c.drawLine(
                cx + (cos(a) * r * 0.34f).toFloat(),
                cy + (sin(a) * r * 0.34f).toFloat(),
                cx + (cos(a) * r * 0.94f).toFloat(),
                cy + (sin(a) * r * 0.94f).toFloat(),
                p
            )
        }
        // Concentric Art-Deco gear guilloché rings (emerald & brass alpha<=30)
        p.color = Color.argb(30, 56, 228, 146)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.86f, p)
        p.color = Color.argb(28, 248, 206, 102)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.72f, p)
        // Subtle toothed gear pips around outer brass track
        for (i in 0 until 32) {
            val a = i * (2.0 * PI / 32.0)
            c.drawLine(
                cx + (cos(a) * r * 0.82f).toFloat(),
                cy + (sin(a) * r * 0.82f).toFloat(),
                cx + (cos(a) * r * 0.89f).toFloat(),
                cy + (sin(a) * r * 0.89f).toFloat(),
                p
            )
        }
    }

    /**
     * Symmetric Vintage Tokyo Hanemono Mechanical Playfield (Theme 5):
     * Zero Digipachi right-shooting stickers; instead authentic left/right 2-chucker brass lanes,
     * twin symmetric Windmill compass rosettes, central 1-chucker medallion, and the glowing
     * 3-Hole Kruun Velvet Sanctuary Circle with ruby V-Zone beacon at (0.0, 0.258)!
     */
    private fun drawHanemonoSymmetricPlayfield(c: Canvas, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Symmetric left & right mahogany-gold velvet side panels
        for (side in floatArrayOf(-1f, 1f)) {
            val x0 = if (side < 0f) wx(-0.196f) else wx(0.088f)
            val x1 = if (side < 0f) wx(-0.088f) else wx(0.196f)
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(
                x0, wy(0.455f), x1, wy(0.075f),
                intArrayOf(pal.leftTintTop, pal.leftTintMid, pal.leftTintBot),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(x0, wy(0.455f), x1, wy(0.075f), p)
            p.shader = null
        }

        // Graduated aiming guides on BOTH upper shoulders
        drawRefinedAimGuide(c, wx(0f), wy(0.335f), wr(0.172f), 202f, 238f, pal.aimArcColor, pal.aimTickColor)
        drawRefinedAimGuide(c, wx(0f), wy(0.335f), wr(0.172f), 302f, 338f, pal.aimArcColor, pal.aimTickColor)

        // Twin symmetric brass Windmill rosettes aligned with C++ board_layout.cpp (±0.134, 0.228)
        drawWindmillRosette(c, -0.134f, 0.228f, 0.024f, pal.windmillOuter, pal.windmillInner)
        drawWindmillRosette(c, +0.134f, 0.228f, 0.024f, pal.windmillOuter, pal.windmillInner)

        // Central 3-Hole Kruun Velvet Sanctuary Circle at (0.0, 0.258), R = 0.058 m (palette-driven per Hanemono machine!)
        val kcx = wx(0f)
        val kcy = wy(0.258f)
        val kr = wr(0.062f)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            kcx, kcy, kr,
            intArrayOf(
                Color.argb(190, Color.red(pal.medalPlateTop), Color.green(pal.medalPlateTop), Color.blue(pal.medalPlateTop)),
                Color.argb(150, Color.red(pal.baseMid), Color.green(pal.baseMid), Color.blue(pal.baseMid)),
                Color.argb(46, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.62f, 0.85f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(kcx, kcy, kr, p)
        p.shader = null

        // Art-Deco concentric brass/gold & jewel accent rings around Kruun sanctuary
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.6f
        p.color = Color.argb(224, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawCircle(kcx, kcy, wr(0.052f), p)
        p.strokeWidth = 1.8f
        p.color = Color.argb(190, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        c.drawCircle(kcx, kcy, wr(0.046f), p)

        // Blazing Ruby V-ZONE Halo right at the front-center V-Hole (0.0, 0.234) + subtle dark pits at (±0.021, 0.270)
        drawPocketHalo(c, 0.0f, 0.234f, 0.022f, Color.rgb(255, 48, 72), Color.rgb(196, 16, 36))
        drawOutPocketDrainRing(c, -0.021f, 0.270f, 0.014f, pal)
        drawOutPocketDrainRing(c, +0.021f, 0.270f, 0.014f, pal)
        // Positioned cleanly below the 3D Art-Deco brass Yakumono plinth (y=0.1915) with zero clipping!
        drawHaloMicroEmblem(c, 0.0f, 0.178f, "V-ZONE", Color.rgb(255, 224, 104), Color.rgb(72, 12, 16), pal.medalRimLight)

        // Mechanical Wings open indicator centered cleanly inside upper arch
        drawHaloMicroEmblem(c, 0.0f, 0.398f, "羽根開放", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)

        // Twin symmetric 2-Chucker side pocket halos + medallions aligned with C++ (±0.126, 0.134)
        drawPocketHalo(c, -0.126f, 0.134f, 0.028f, pal.throughInner, pal.throughOuter)
        drawHaloMicroEmblem(c, -0.126f, 0.162f, "2チャッカー", pal.throughInner, pal.medalPlateTop, pal.medalRimLight)
        drawPocketHalo(c, +0.126f, 0.134f, 0.028f, pal.throughInner, pal.throughOuter)
        drawHaloMicroEmblem(c, +0.126f, 0.162f, "2チャッカー", pal.throughInner, pal.medalPlateTop, pal.medalRimLight)

        // Central 1-Chucker Heso halo + inlaid START medallion + Out drain (clean spacing between Inochi nails & V-ZONE!)
        drawPocketHalo(c, 0.0f, 0.132f, 0.036f, pal.hesoInner, pal.hesoOuter)
        drawHaloMicroEmblem(c, 0.0f, 0.163f, "1チャッカー", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)
        drawOutPocketDrainRing(c, 0.0f, 0.056f, 0.022f, pal)
        drawStartJewelMedallion(c, 0.0f, 0.100f, pal)
    }

    /**
     * Theme 6: e 覇王・北斗拳王 BATTLE — Subtle volcanic fissures & golden Big Dipper 7-Star Constellation
     * strictly at alpha <= 35 over scorched obsidian-crimson steel!
     */
    private fun drawHaouSevenStarBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric scorched battle-arena shockwave rings
        p.color = Color.argb(30, 255, 86, 36)
        p.strokeWidth = 2.6f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 255, 198, 56)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.72f, p)

        // Radial volcanic energy cracks framing the outer playfield
        p.color = Color.argb(24, 255, 112, 34)
        p.strokeWidth = 2.0f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0) + 0.15
            c.drawLine(
                cx + (cos(a) * r * 0.48f).toFloat(),
                cy + (sin(a) * r * 0.48f).toFloat(),
                cx + (cos(a + 0.04) * r * 0.94f).toFloat(),
                cy + (sin(a + 0.04) * r * 0.94f).toFloat(),
                p
            )
        }

        // Subtle golden Big Dipper 7-Star Constellation (北斗七星) sweeping across upper-left & lower arena
        val stars = listOf(
            -0.145f to 0.395f,
            -0.118f to 0.422f,
            -0.088f to 0.436f,
            -0.056f to 0.428f,
            -0.042f to 0.396f,
            -0.072f to 0.382f,
            -0.098f to 0.398f
        )
        p.color = Color.argb(34, 255, 214, 88)
        p.strokeWidth = 2.2f
        val constPath = Path()
        stars.forEachIndexed { idx, (sx, sy) ->
            val px = wx(sx)
            val py = wy(sy)
            if (idx == 0) constPath.moveTo(px, py) else constPath.lineTo(px, py)
        }
        c.drawPath(constPath, p)
        val starFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(35, 255, 226, 112)
        }
        stars.forEach { (sx, sy) ->
            val px = wx(sx)
            val py = wy(sy)
            c.drawCircle(px, py, 6.5f, starFill)
        }
    }

    /**
     * Theme 7: P 怪盗ルパン・トリガー GOLD — Subtle Monte-Carlo Safe-Dial Rings & Emerald Laser Crosshair
     * strictly at alpha <= 32 over deep midnight casino emerald velvet!
     */
    private fun drawLupinVaultBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric gold combination safe-dial calibration rings
        p.color = Color.argb(30, 255, 218, 92)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 44, 248, 164)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.74f, p)

        // 24 safe-dial combination graduation ticks
        p.color = Color.argb(30, 255, 218, 92)
        p.strokeWidth = 2.0f
        for (i in 0 until 24) {
            val a = i * (2.0 * PI / 24.0)
            val rIn = if (i % 3 == 0) r * 0.80f else r * 0.84f
            c.drawLine(
                cx + (cos(a) * rIn).toFloat(),
                cy + (sin(a) * rIn).toFloat(),
                cx + (cos(a) * r * 0.90f).toFloat(),
                cy + (sin(a) * r * 0.90f).toFloat(),
                p
            )
        }

        // Subtle diagonal emerald security laser beams (alpha = 22)
        p.color = Color.argb(22, 42, 248, 168)
        p.strokeWidth = 1.8f
        c.drawLine(cx - r * 0.86f, cy - r * 0.42f, cx + r * 0.86f, cy + r * 0.34f, p)
        c.drawLine(cx - r * 0.82f, cy + r * 0.48f, cx + r * 0.82f, cy - r * 0.38f, p)
        // Subtle gold diamond-cut frame outline
        p.color = Color.argb(26, 255, 216, 86)
        p.strokeWidth = 2.0f
        val dPath = Path().apply {
            moveTo(cx, cy - r * 0.66f)
            lineTo(cx + r * 0.66f, cy)
            lineTo(cx, cy + r * 0.66f)
            lineTo(cx - r * 0.66f, cy)
            close()
        }
        c.drawPath(dPath, p)
    }

    /**
     * Theme 8: e 戦国・天下無双 斬 — Subtle Gold-Leaf Makie Seigaiha Waves, Katana Slash Arcs & Sakura Petals
     * strictly at alpha <= 32 over glossy Urushi black lacquer!
     */
    private fun drawSengokuMakieBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric gold-leaf Makie kamon lacquer rings
        p.color = Color.argb(30, 255, 210, 82)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 255, 58, 82)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.75f, p)

        // Sweeping curved Katana slash arcs framing left & right hemispheres
        p.color = Color.argb(28, 255, 218, 96)
        p.strokeWidth = 2.8f
        val leftArc = RectF(cx - r * 0.92f, cy - r * 0.78f, cx + r * 0.15f, cy + r * 0.78f)
        c.drawArc(leftArc, 130f, 100f, false, p)
        val rightArc = RectF(cx - r * 0.15f, cy - r * 0.78f, cx + r * 0.92f, cy + r * 0.78f)
        c.drawArc(rightArc, -50f, 100f, false, p)

        // Subtle falling crimson-sakura blossom petals (alpha = 28)
        val petalFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(28, 255, 118, 148)
        }
        val petals = listOf(
            -0.148f to 0.402f, -0.112f to 0.365f, -0.156f to 0.295f,
            -0.095f to 0.428f, -0.135f to 0.165f, 0.120f to 0.415f,
            0.152f to 0.312f, 0.105f to 0.185f
        )
        petals.forEachIndexed { idx, (px, py) ->
            val sx = wx(px)
            val sy = wy(py)
            c.save()
            c.rotate(idx * 38f + 18f, sx, sy)
            c.drawOval(RectF(sx - 8f, sy - 4f, sx + 8f, sy + 4f), petalFill)
            c.restore()
        }
    }

    /**
     * Theme 9: e 蒼星・アークエンジェル ∞ — Subtle Gothic Stained-Glass Rose Window & Celestial Halo Rings
     * strictly at alpha <= 32 over deep midnight sapphire velvet!
     */
    private fun drawStellarCathedralBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric celestial rose-gold halo rings
        p.color = Color.argb(30, 255, 212, 196)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 112, 194, 255)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.72f, p)

        // 12 stained-glass cathedral rose-window radial mullions
        p.color = Color.argb(26, 132, 206, 255)
        p.strokeWidth = 1.8f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            c.drawLine(
                cx + (cos(a) * r * 0.42f).toFloat(),
                cy + (sin(a) * r * 0.42f).toFloat(),
                cx + (cos(a) * r * 0.88f).toFloat(),
                cy + (sin(a) * r * 0.88f).toFloat(),
                p
            )
        }
        // Twin rose-gold seraphic compass arcs
        p.color = Color.argb(28, 255, 168, 204)
        p.strokeWidth = 2.0f
        c.drawCircle(cx, cy, r * 0.56f, p)
    }

    /**
     * Theme 10: P 雷神・サンダーボルト GOD — Subtle Storm-Cloud Tomoe Drum Rings & Electric Plasma Lightning Arcs
     * strictly at alpha <= 32 over deep obsidian indigo!
     */
    private fun drawRaijinThunderBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric Raijin thunder-drum halo rings
        p.color = Color.argb(30, 48, 238, 255)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 204, 82, 255)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.72f, p)

        // 8 subtle radial lightning discharge arcs around outer storm halo
        p.color = Color.argb(28, 255, 222, 84)
        p.strokeWidth = 2.0f
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            val r1 = r * 0.56f
            val r2 = r * 0.73f
            val r3 = r * 0.88f
            val zig = Path().apply {
                moveTo(cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat())
                lineTo(cx + (cos(a + 0.08) * r2).toFloat(), cy + (sin(a + 0.08) * r2).toFloat())
                lineTo(cx + (cos(a - 0.04) * r3).toFloat(), cy + (sin(a - 0.04) * r3).toFloat())
            }
            c.drawPath(zig, p)
        }
    }

    /**
     * Theme 11: e V-ZONE 龍凰・ミレニアム Ω — Subtle Imperial Cloud-Scroll Rings & Jade-Gold Bagua Lines
     * strictly at alpha <= 32 over deep imperial obsidian-jade!
     */
    private fun drawDragonPhoenixBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        p.color = Color.argb(30, 255, 214, 78)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 44, 242, 168)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.74f, p)
        p.color = Color.argb(24, 255, 68, 56)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.58f, p)

        // Octagonal imperial palace celestial compass spokes
        p.color = Color.argb(26, 255, 216, 86)
        for (i in 0 until 8) {
            val a = i * (PI / 4.0)
            c.drawLine(
                cx + (cos(a) * r * 0.44f).toFloat(),
                cy + (sin(a) * r * 0.44f).toFloat(),
                cx + (cos(a) * r * 0.88f).toFloat(),
                cy + (sin(a) * r * 0.88f).toFloat(),
                p
            )
        }
    }

    /**
     * Theme 12: e 紅蓮・ヴァルキリー 00 — Precision Orbital HUD Reticle & Twin-Swept Crimson Wing Vectors
     * strictly at alpha <= 32 over midnight obsidian-crimson!
     */
    private fun drawCrimsonValkyrieBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        p.color = Color.argb(28, 224, 238, 255)
        p.strokeWidth = 2.2f
        c.drawCircle(cx, cy, r * 0.86f, p)
        p.color = Color.argb(30, 255, 42, 88)
        p.strokeWidth = 2.0f
        c.drawCircle(cx, cy, r * 0.68f, p)
        // Twin swept mecha wing chevron rays left & right
        for (dir in floatArrayOf(-1f, 1f)) {
            for (k in 0..2) {
                val y0 = cy - r * (0.28f - k * 0.16f)
                val x0 = cx + dir * r * 0.42f
                val x1 = cx + dir * r * 0.86f
                val y1 = y0 - r * 0.14f
                p.color = if (k % 2 == 0) Color.argb(28, 255, 44, 92) else Color.argb(24, 218, 236, 255)
                c.drawLine(x0, y0, x1, y1, p)
            }
        }
    }

    /**
     * Theme 13: P 羽根モノ・ロイヤルファラオ 16R — Royal Egyptian Art-Deco Pyramid Sunburst & Lapis-Gold Cartouche Rings
     * strictly at alpha <= 32 over royal sapphire velvet!
     */
    private fun drawRoyalPharaohBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        p.color = Color.argb(30, 255, 214, 72)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 36, 232, 246)
        p.strokeWidth = 1.9f
        c.drawCircle(cx, cy, r * 0.72f, p)
        // Symmetrical Art-Deco Sunburst Rays radiating from the 3-Hole Kruun center
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            p.color = if (i % 2 == 0) Color.argb(26, 255, 214, 72) else Color.argb(22, 36, 232, 246)
            c.drawLine(
                cx + (cos(a) * r * 0.34f).toFloat(),
                cy + (sin(a) * r * 0.34f).toFloat(),
                cx + (cos(a) * r * 0.86f).toFloat(),
                cy + (sin(a) * r * 0.86f).toFloat(),
                p
            )
        }
    }
}
