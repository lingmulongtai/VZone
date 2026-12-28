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
 * Generates high-resolution (1024x1280, 2x supersampled to 2048x2560) luxury pachinko playfield
 * backplate textures for all 22 flagship VZone machines, with 1:1 mode-matched factory cell-sheet
 * artwork across all 8 playfield architectures (`boardMode = 0..7`):
 *   0 — CLASSIC_STAGE (classic left warp, single windmill, diagonal Michi, curved stage)
 *   1 — HANEMONO_KRUUN (symmetric Hanemono 3-hole Kruun sanctuary)
 *   2 — OCEAN_WIDE (twin 34 mm ocean windmills, high wave warp, twin left pockets, wide 11-pin stadium Michi)
 *   3 — CYBER_SLALOM (twin angled slalom caution bumpers, central 3rd speed-diverter reticle, cyber diamond traces)
 *   4 — GOLD_MINIKRUUN (radiant golden Mini-Kruun mandala halo, twin vertical cascading tower lanes)
 *   5 — HANEMONO_ROULETTE (symmetric twin windmills, 6-sector precision roulette dial, upper V-gate protractor)
 *   6 — PINBALL_CHUTE (electromagnetic turbo bumper starburst, upper-left bypass warp, W-Stage twin-ramp lanes)
 *   7 — TRIPLE_KRUUN_TOWER (symmetric Hanemono base + 2-Tier Kruun Tower: 1st STAGE -> FINAL V-STAGE)
 *
 * Includes bespoke palettes and ornamental backdrops for all machines `0..21`, including
 * `20` (`CHRONOS_OVERDRIVE`) and `21` (`GOLD_TOWER_DESTINY`).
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
        val clampedTheme = themeIndex.coerceIn(0, maxOf(21, MachineId.entries.lastIndex))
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
        // 21: GOLD_TOWER_DESTINY — Pitch Onyx-Burgundy + 24K Molten Temple Gold + Imperial Ruby!
        21 -> BoardPalette(
            outerSurround = Color.rgb(10, 3, 5),
            baseCenter = Color.rgb(46, 10, 16),
            baseMid = Color.rgb(26, 6, 10),
            baseRim = Color.rgb(14, 3, 6),
            baseEdge = Color.rgb(8, 2, 4),
            leftTintTop = Color.argb(34, 255, 208, 58),
            leftTintMid = Color.argb(26, 238, 28, 56),
            leftTintBot = Color.argb(24, 255, 184, 42),
            aimArcColor = Color.argb(234, 255, 212, 64),
            aimTickColor = Color.argb(238, 242, 34, 62),
            warpAccent = Color.rgb(255, 212, 64),
            windmillOuter = Color.rgb(255, 210, 62),
            windmillInner = Color.rgb(240, 32, 58),
            highwayFillTop = Color.argb(134, 82, 12, 20),
            highwayFillMid = Color.argb(144, 152, 92, 16),
            highwayFillBot = Color.argb(140, 74, 10, 18),
            highwayRailOuter = Color.argb(248, 255, 222, 86),
            highwayRailInner = Color.argb(232, 242, 34, 60),
            highwayChevronPrimary = Color.rgb(255, 224, 82),
            highwayChevronSecondary = Color.rgb(242, 36, 62),
            throughInner = Color.rgb(255, 214, 68),
            throughOuter = Color.rgb(164, 96, 14),
            denchuInner = Color.rgb(244, 38, 66),
            denchuOuter = Color.rgb(154, 14, 30),
            attackerInner = Color.rgb(255, 220, 74),
            attackerOuter = Color.rgb(202, 24, 42),
            vLampInner = Color.rgb(255, 42, 68),
            vLampOuter = Color.rgb(168, 16, 32),
            hesoInner = Color.rgb(246, 36, 64),
            hesoOuter = Color.rgb(158, 12, 28),
            leftPocketInner = Color.rgb(255, 214, 68),
            leftPocketOuter = Color.rgb(156, 88, 16),
            stageGlowInner = Color.argb(122, 255, 214, 72),
            stageGlowOuter = Color.argb(58, 238, 28, 56),
            medalRimLight = Color.rgb(255, 238, 148),
            medalRimDark = Color.rgb(152, 96, 18),
            medalPlateTop = Color.rgb(44, 9, 15),
            medalPlateBot = Color.rgb(15, 3, 6),
            medalText = Color.rgb(255, 246, 206),
            medalJewel = Color.rgb(242, 26, 56),
            portalTrimOuter = Color.argb(248, 255, 218, 76),
            portalTrimInner = Color.argb(202, 240, 32, 58)
        )
        // 20: CHRONOS_OVERDRIVE — Deep Titanium-Obsidian + Electric Emerald #28F5B8 + 24K Chrono Gold!
        20 -> BoardPalette(
            outerSurround = Color.rgb(5, 8, 10),
            baseCenter = Color.rgb(18, 30, 32),
            baseMid = Color.rgb(11, 19, 22),
            baseRim = Color.rgb(7, 12, 16),
            baseEdge = Color.rgb(4, 7, 10),
            leftTintTop = Color.argb(34, 40, 245, 184),
            leftTintMid = Color.argb(26, 255, 212, 74),
            leftTintBot = Color.argb(24, 178, 202, 210),
            aimArcColor = Color.argb(234, 40, 245, 184),
            aimTickColor = Color.argb(238, 255, 214, 76),
            warpAccent = Color.rgb(40, 245, 184),
            windmillOuter = Color.rgb(40, 245, 184),
            windmillInner = Color.rgb(255, 212, 74),
            highwayFillTop = Color.argb(132, 12, 46, 42),
            highwayFillMid = Color.argb(140, 62, 48, 16),
            highwayFillBot = Color.argb(138, 10, 38, 38),
            highwayRailOuter = Color.argb(248, 255, 220, 92),
            highwayRailInner = Color.argb(234, 40, 245, 184),
            highwayChevronPrimary = Color.rgb(40, 245, 184),
            highwayChevronSecondary = Color.rgb(255, 216, 78),
            throughInner = Color.rgb(40, 245, 184),
            throughOuter = Color.rgb(14, 124, 96),
            denchuInner = Color.rgb(255, 214, 76),
            denchuOuter = Color.rgb(154, 102, 18),
            attackerInner = Color.rgb(48, 248, 188),
            attackerOuter = Color.rgb(168, 114, 22),
            vLampInner = Color.rgb(40, 245, 184),
            vLampOuter = Color.rgb(20, 132, 102),
            hesoInner = Color.rgb(40, 245, 184),
            hesoOuter = Color.rgb(16, 116, 88),
            leftPocketInner = Color.rgb(255, 214, 78),
            leftPocketOuter = Color.rgb(142, 94, 20),
            stageGlowInner = Color.argb(122, 40, 245, 184),
            stageGlowOuter = Color.argb(58, 255, 212, 74),
            medalRimLight = Color.rgb(255, 236, 146),
            medalRimDark = Color.rgb(88, 114, 112),
            medalPlateTop = Color.rgb(18, 28, 32),
            medalPlateBot = Color.rgb(8, 13, 16),
            medalText = Color.rgb(236, 255, 248),
            medalJewel = Color.rgb(40, 245, 184),
            portalTrimOuter = Color.argb(248, 255, 218, 86),
            portalTrimInner = Color.argb(204, 40, 245, 184)
        )
        // 19: P 紅玉カジノ・ミッドナイト・ルーレット 777 — Deep Burgundy-Black Velvet Lacquer + 24K Champagne-Gold + Emerald!
        19 -> BoardPalette(
            outerSurround = Color.rgb(10, 3, 6),
            baseCenter = Color.rgb(44, 10, 18),
            baseMid = Color.rgb(26, 6, 12),
            baseRim = Color.rgb(15, 4, 8),
            baseEdge = Color.rgb(9, 2, 5),
            leftTintTop = Color.argb(34, 255, 218, 104),
            leftTintMid = Color.argb(26, 36, 224, 138),
            leftTintBot = Color.argb(24, 228, 36, 68),
            aimArcColor = Color.argb(232, 255, 222, 108),
            aimTickColor = Color.argb(238, 38, 232, 144),
            warpAccent = Color.rgb(38, 232, 144),
            windmillOuter = Color.rgb(255, 220, 104),
            windmillInner = Color.rgb(38, 228, 142),
            highwayFillTop = Color.argb(132, 76, 12, 26),
            highwayFillMid = Color.argb(140, 14, 68, 44),
            highwayFillBot = Color.argb(138, 66, 10, 22),
            highwayRailOuter = Color.argb(246, 255, 226, 118),
            highwayRailInner = Color.argb(232, 38, 232, 144),
            highwayChevronPrimary = Color.rgb(255, 226, 114),
            highwayChevronSecondary = Color.rgb(40, 232, 146),
            throughInner = Color.rgb(40, 234, 148),
            throughOuter = Color.rgb(14, 118, 74),
            denchuInner = Color.rgb(255, 218, 102),
            denchuOuter = Color.rgb(156, 102, 22),
            attackerInner = Color.rgb(255, 224, 108),
            attackerOuter = Color.rgb(194, 24, 52),
            vLampInner = Color.rgb(255, 44, 78),
            vLampOuter = Color.rgb(156, 14, 36),
            hesoInner = Color.rgb(246, 38, 72),
            hesoOuter = Color.rgb(152, 12, 34),
            leftPocketInner = Color.rgb(255, 220, 108),
            leftPocketOuter = Color.rgb(148, 96, 24),
            stageGlowInner = Color.argb(118, 255, 220, 116),
            stageGlowOuter = Color.argb(56, 36, 224, 138),
            medalRimLight = Color.rgb(255, 238, 162),
            medalRimDark = Color.rgb(146, 102, 32),
            medalPlateTop = Color.rgb(42, 9, 17),
            medalPlateBot = Color.rgb(16, 4, 8),
            medalText = Color.rgb(255, 246, 214),
            medalJewel = Color.rgb(248, 36, 72),
            portalTrimOuter = Color.argb(246, 255, 224, 116),
            portalTrimInner = Color.argb(198, 38, 228, 142)
        )
        // 18: e 星海神・コスモレヴィアタン Ω — Deep Cosmic Obsidian-Sapphire Lacquer + Platinum-Silver + Cyan-Aurora!
        18 -> BoardPalette(
            outerSurround = Color.rgb(4, 7, 18),
            baseCenter = Color.rgb(14, 28, 66),
            baseMid = Color.rgb(9, 18, 46),
            baseRim = Color.rgb(5, 11, 30),
            baseEdge = Color.rgb(3, 7, 18),
            leftTintTop = Color.argb(34, 36, 236, 255),
            leftTintMid = Color.argb(26, 212, 228, 255),
            leftTintBot = Color.argb(24, 102, 86, 255),
            aimArcColor = Color.argb(232, 56, 240, 255),
            aimTickColor = Color.argb(238, 224, 238, 255),
            warpAccent = Color.rgb(36, 238, 255),
            windmillOuter = Color.rgb(220, 236, 255),
            windmillInner = Color.rgb(36, 238, 255),
            highwayFillTop = Color.argb(128, 10, 34, 78),
            highwayFillMid = Color.argb(138, 16, 58, 96),
            highwayFillBot = Color.argb(136, 22, 24, 74),
            highwayRailOuter = Color.argb(246, 224, 238, 255),
            highwayRailInner = Color.argb(232, 36, 238, 255),
            highwayChevronPrimary = Color.rgb(48, 242, 255),
            highwayChevronSecondary = Color.rgb(218, 234, 255),
            throughInner = Color.rgb(48, 242, 255),
            throughOuter = Color.rgb(16, 98, 186),
            denchuInner = Color.rgb(138, 112, 255),
            denchuOuter = Color.rgb(54, 42, 164),
            attackerInner = Color.rgb(56, 244, 255),
            attackerOuter = Color.rgb(38, 96, 204),
            vLampInner = Color.rgb(48, 240, 255),
            vLampOuter = Color.rgb(92, 74, 212),
            hesoInner = Color.rgb(42, 228, 255),
            hesoOuter = Color.rgb(20, 82, 192),
            leftPocketInner = Color.rgb(216, 234, 255),
            leftPocketOuter = Color.rgb(52, 86, 168),
            stageGlowInner = Color.argb(118, 48, 240, 255),
            stageGlowOuter = Color.argb(56, 126, 108, 255),
            medalRimLight = Color.rgb(232, 244, 255),
            medalRimDark = Color.rgb(72, 104, 164),
            medalPlateTop = Color.rgb(12, 24, 58),
            medalPlateBot = Color.rgb(6, 12, 30),
            medalText = Color.rgb(240, 250, 255),
            medalJewel = Color.rgb(36, 238, 255),
            portalTrimOuter = Color.argb(246, 224, 238, 255),
            portalTrimInner = Color.argb(200, 36, 238, 255)
        )
        // 17: P 羽根モノ・サイバークルーン NEO — Brushed Dark Titanium Slate + Electric Neon-Lime + Hot-Magenta Cyber Circuits!
        17 -> BoardPalette(
            outerSurround = Color.rgb(6, 9, 12),
            baseCenter = Color.rgb(24, 32, 38),
            baseMid = Color.rgb(16, 22, 28),
            baseRim = Color.rgb(10, 14, 19),
            baseEdge = Color.rgb(6, 9, 13),
            leftTintTop = Color.argb(34, 152, 255, 36),
            leftTintMid = Color.argb(26, 255, 42, 174),
            leftTintBot = Color.argb(24, 184, 202, 218),
            aimArcColor = Color.argb(232, 152, 255, 36),
            aimTickColor = Color.argb(238, 255, 42, 174),
            warpAccent = Color.rgb(152, 255, 36),
            windmillOuter = Color.rgb(152, 255, 36),
            windmillInner = Color.rgb(255, 42, 174),
            highwayFillTop = Color.argb(128, 20, 42, 24),
            highwayFillMid = Color.argb(138, 56, 16, 48),
            highwayFillBot = Color.argb(136, 18, 32, 38),
            highwayRailOuter = Color.argb(246, 210, 224, 236),
            highwayRailInner = Color.argb(232, 152, 255, 36),
            highwayChevronPrimary = Color.rgb(156, 255, 44),
            highwayChevronSecondary = Color.rgb(255, 42, 174),
            throughInner = Color.rgb(152, 255, 36),
            throughOuter = Color.rgb(58, 128, 18),
            denchuInner = Color.rgb(255, 42, 174),
            denchuOuter = Color.rgb(152, 14, 96),
            attackerInner = Color.rgb(162, 255, 48),
            attackerOuter = Color.rgb(186, 22, 124),
            vLampInner = Color.rgb(255, 48, 176),
            vLampOuter = Color.rgb(86, 168, 22),
            hesoInner = Color.rgb(152, 255, 36),
            hesoOuter = Color.rgb(54, 122, 18),
            leftPocketInner = Color.rgb(156, 255, 46),
            leftPocketOuter = Color.rgb(58, 118, 24),
            stageGlowInner = Color.argb(118, 152, 255, 36),
            stageGlowOuter = Color.argb(56, 255, 42, 174),
            medalRimLight = Color.rgb(218, 230, 242),
            medalRimDark = Color.rgb(78, 94, 108),
            medalPlateTop = Color.rgb(22, 30, 36),
            medalPlateBot = Color.rgb(10, 14, 18),
            medalText = Color.rgb(242, 255, 234),
            medalJewel = Color.rgb(255, 36, 168),
            portalTrimOuter = Color.argb(246, 212, 226, 238),
            portalTrimInner = Color.argb(202, 152, 255, 36)
        )
        // 16: e 天照・ソーラーエンペラー 777 — Warm Obsidian-Crimson + 24K Sunburst Gold + Celestial Ivory!
        16 -> BoardPalette(
            outerSurround = Color.rgb(12, 4, 4),
            baseCenter = Color.rgb(48, 14, 12),
            baseMid = Color.rgb(28, 8, 9),
            baseRim = Color.rgb(16, 4, 6),
            baseEdge = Color.rgb(10, 3, 4),
            leftTintTop = Color.argb(34, 255, 206, 56),
            leftTintMid = Color.argb(26, 255, 84, 36),
            leftTintBot = Color.argb(24, 246, 232, 196),
            aimArcColor = Color.argb(230, 255, 214, 64),
            aimTickColor = Color.argb(238, 255, 78, 38),
            warpAccent = Color.rgb(255, 212, 62),
            windmillOuter = Color.rgb(255, 214, 64),
            windmillInner = Color.rgb(255, 74, 38),
            highwayFillTop = Color.argb(132, 108, 22, 16),
            highwayFillMid = Color.argb(144, 168, 98, 16),
            highwayFillBot = Color.argb(138, 96, 16, 14),
            highwayRailOuter = Color.argb(246, 255, 224, 88),
            highwayRailInner = Color.argb(232, 255, 72, 38),
            highwayChevronPrimary = Color.rgb(255, 226, 86),
            highwayChevronSecondary = Color.rgb(255, 72, 38),
            throughInner = Color.rgb(255, 218, 74),
            throughOuter = Color.rgb(174, 92, 14),
            denchuInner = Color.rgb(255, 76, 40),
            denchuOuter = Color.rgb(162, 20, 14),
            attackerInner = Color.rgb(255, 226, 82),
            attackerOuter = Color.rgb(208, 38, 18),
            vLampInner = Color.rgb(255, 216, 68),
            vLampOuter = Color.rgb(186, 30, 18),
            hesoInner = Color.rgb(255, 68, 36),
            hesoOuter = Color.rgb(166, 18, 14),
            leftPocketInner = Color.rgb(255, 216, 78),
            leftPocketOuter = Color.rgb(156, 82, 16),
            stageGlowInner = Color.argb(118, 255, 218, 86),
            stageGlowOuter = Color.argb(56, 255, 72, 38),
            medalRimLight = Color.rgb(255, 238, 142),
            medalRimDark = Color.rgb(152, 92, 18),
            medalPlateTop = Color.rgb(44, 12, 12),
            medalPlateBot = Color.rgb(16, 4, 5),
            medalText = Color.rgb(255, 248, 216),
            medalJewel = Color.rgb(255, 58, 34),
            portalTrimOuter = Color.argb(246, 255, 220, 82),
            portalTrimInner = Color.argb(198, 255, 74, 38)
        )
        // 15: P 深淵海皇・アビスタイド Ω — Deep-Sea Trench Navy + Bioluminescent Teal + Molten Coral-Amber!
        15 -> BoardPalette(
            outerSurround = Color.rgb(4, 9, 18),
            baseCenter = Color.rgb(12, 34, 58),
            baseMid = Color.rgb(8, 22, 42),
            baseRim = Color.rgb(5, 14, 28),
            baseEdge = Color.rgb(3, 8, 18),
            leftTintTop = Color.argb(34, 0, 229, 184),
            leftTintMid = Color.argb(26, 255, 140, 36),
            leftTintBot = Color.argb(24, 18, 152, 186),
            aimArcColor = Color.argb(226, 0, 229, 184),
            aimTickColor = Color.argb(236, 255, 140, 36),
            warpAccent = Color.rgb(0, 229, 184),
            windmillOuter = Color.rgb(0, 229, 184),
            windmillInner = Color.rgb(255, 140, 36),
            highwayFillTop = Color.argb(128, 10, 46, 68),
            highwayFillMid = Color.argb(140, 62, 36, 18),
            highwayFillBot = Color.argb(136, 12, 38, 60),
            highwayRailOuter = Color.argb(246, 208, 230, 246),
            highwayRailInner = Color.argb(232, 0, 229, 184),
            highwayChevronPrimary = Color.rgb(0, 229, 184),
            highwayChevronSecondary = Color.rgb(255, 140, 36),
            throughInner = Color.rgb(0, 229, 184),
            throughOuter = Color.rgb(12, 118, 134),
            denchuInner = Color.rgb(255, 140, 36),
            denchuOuter = Color.rgb(168, 68, 14),
            attackerInner = Color.rgb(255, 168, 48),
            attackerOuter = Color.rgb(14, 132, 148),
            vLampInner = Color.rgb(0, 229, 184),
            vLampOuter = Color.rgb(22, 118, 146),
            hesoInner = Color.rgb(36, 224, 255),
            hesoOuter = Color.rgb(16, 108, 168),
            leftPocketInner = Color.rgb(0, 229, 184),
            leftPocketOuter = Color.rgb(14, 108, 134),
            stageGlowInner = Color.argb(118, 0, 229, 184),
            stageGlowOuter = Color.argb(56, 255, 140, 36),
            medalRimLight = Color.rgb(212, 234, 248),
            medalRimDark = Color.rgb(26, 118, 128),
            medalPlateTop = Color.rgb(10, 26, 48),
            medalPlateBot = Color.rgb(5, 13, 26),
            medalText = Color.rgb(236, 252, 255),
            medalJewel = Color.rgb(255, 140, 36),
            portalTrimOuter = Color.argb(244, 208, 230, 246),
            portalTrimInner = Color.argb(200, 0, 229, 184)
        )
        // 14: e V-ZONE プリズム・オーロラ ∞ — Iridescent Prism Indigo + Neon Magenta + Aurora Cyan!
        14 -> BoardPalette(
            outerSurround = Color.rgb(6, 5, 16),
            baseCenter = Color.rgb(24, 16, 58),
            baseMid = Color.rgb(14, 10, 38),
            baseRim = Color.rgb(8, 6, 24),
            baseEdge = Color.rgb(5, 4, 16),
            leftTintTop = Color.argb(34, 255, 64, 200),
            leftTintMid = Color.argb(26, 54, 245, 255),
            leftTintBot = Color.argb(24, 146, 98, 255),
            aimArcColor = Color.argb(226, 54, 245, 255),
            aimTickColor = Color.argb(236, 255, 72, 206),
            warpAccent = Color.rgb(54, 245, 255),
            windmillOuter = Color.rgb(54, 245, 255),
            windmillInner = Color.rgb(255, 72, 206),
            highwayFillTop = Color.argb(128, 34, 14, 72),
            highwayFillMid = Color.argb(140, 18, 52, 86),
            highwayFillBot = Color.argb(136, 52, 14, 68),
            highwayRailOuter = Color.argb(246, 224, 236, 255),
            highwayRailInner = Color.argb(232, 255, 72, 206),
            highwayChevronPrimary = Color.rgb(54, 245, 255),
            highwayChevronSecondary = Color.rgb(255, 72, 206),
            throughInner = Color.rgb(54, 245, 255),
            throughOuter = Color.rgb(24, 96, 178),
            denchuInner = Color.rgb(255, 72, 206),
            denchuOuter = Color.rgb(156, 20, 128),
            attackerInner = Color.rgb(255, 208, 72),
            attackerOuter = Color.rgb(176, 36, 148),
            vLampInner = Color.rgb(255, 72, 206),
            vLampOuter = Color.rgb(38, 128, 218),
            hesoInner = Color.rgb(255, 198, 64),
            hesoOuter = Color.rgb(168, 34, 146),
            leftPocketInner = Color.rgb(54, 245, 255),
            leftPocketOuter = Color.rgb(34, 98, 184),
            stageGlowInner = Color.argb(118, 54, 245, 255),
            stageGlowOuter = Color.argb(56, 255, 72, 206),
            medalRimLight = Color.rgb(238, 246, 255),
            medalRimDark = Color.rgb(112, 92, 168),
            medalPlateTop = Color.rgb(22, 14, 52),
            medalPlateBot = Color.rgb(9, 6, 24),
            medalText = Color.rgb(248, 252, 255),
            medalJewel = Color.rgb(255, 64, 200),
            portalTrimOuter = Color.argb(244, 224, 236, 255),
            portalTrimInner = Color.argb(200, 54, 245, 255)
        )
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
        // 8: e 戦国・覇刀乱舞 斬 — Glossy Urushi Black Lacquer + Vermilion Shrine + Antique Gold-Leaf Makie!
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
        // 7: P 怪盗ファントム・トリガー GOLD — Midnight Emerald Velvet + 24K Casino Gold + Diamond Laser Grid!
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
        // 6: e 覇王・紅蓮拳伝 BATTLE — Volcanic Obsidian + Blazing Crimson Steel + Crimson-Star Molten Gold!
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
        // 1: e 蒼穹のヴァルキリー IMPACT — Neon Acid-Green + Tactical Violet + Industrial Hazard Amber/Yellow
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

        // 2: P 黄金聖騎士・極限ブレイド GOLD — Molten 24K Gold + Deep Royal Crimson + Obsidian (ZERO cyan/pink!)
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

        // 3: P 蒼海伝説・トロピカル PARADISE — Crystal Aqua + Coral Orange + Sunlit Pearl Gold (ZERO dark pink!)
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

        // 0: e 鬼神・紅蓮ノ覚醒 2 — Royal Crimson + Champagne Gold + Violet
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

        // 2. Deep rich laminated acrylic playfield base (セル盤面):
        //    Preserves each machine's authentic rich theme lacquer & depth under clearcoat polycarbonate
        //    with subtle overhead parlor key-light falloff so brass pins & chrome steel balls pop clearly!
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            portalCx - wr(0.032f), wy(0.320f), portalR * 1.18f,
            intArrayOf(
                pal.baseCenter,
                pal.baseMid,
                darkenColor(pal.baseRim, 0.90f),
                darkenColor(pal.baseEdge, 0.85f)
            ),
            floatArrayOf(0f, 0.46f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, TEX_W.toFloat(), TEX_H.toFloat(), p)
        p.shader = null

        // Subtle brushed polycarbonate laminate micro-grain across the entire printed acrylic sheet
        drawLaminateMicroGrain(c, portalCx, portalCy, portalR)

        // 3. Bespoke low-contrast hot-stamped metallic foil theme artwork (embedded under clearcoat laminate!)
        when (themeIndex) {
            0 -> drawOnigakariFiligree(c, portalCx, portalCy, portalR)
            1 -> drawValkyrieHexBackdrop(c, portalCx, portalCy, portalR)
            2 -> drawGoldenKnightBackdrop(c, portalCx, portalCy, portalR)
            3 -> drawOceanLagoonBackdrop(c, portalCx, portalCy, portalR)
            4 -> drawNeonCyberBackdrop(c, portalCx, portalCy, portalR)
            5 -> drawHanemonoArtDecoBackdrop(c, portalCx, portalCy, portalR)
            6 -> drawHaouSevenStarBackdrop(c, portalCx, portalCy, portalR)
            7 -> drawPhantomVaultBackdrop(c, portalCx, portalCy, portalR)
            8 -> drawSengokuMakieBackdrop(c, portalCx, portalCy, portalR)
            9 -> drawStellarCathedralBackdrop(c, portalCx, portalCy, portalR)
            10 -> drawRaijinThunderBackdrop(c, portalCx, portalCy, portalR)
            11 -> drawDragonPhoenixBackdrop(c, portalCx, portalCy, portalR)
            12 -> drawCrimsonValkyrieBackdrop(c, portalCx, portalCy, portalR)
            13 -> drawRoyalPharaohBackdrop(c, portalCx, portalCy, portalR)
            14 -> drawPrismAuroraBackdrop(c, portalCx, portalCy, portalR)
            15 -> drawAbyssalTideBackdrop(c, portalCx, portalCy, portalR)
            16 -> drawSolarEmperorBackdrop(c, portalCx, portalCy, portalR)
            17 -> drawCyberKruunBackdrop(c, portalCx, portalCy, portalR)
            18 -> drawCosmicLeviathanBackdrop(c, portalCx, portalCy, portalR)
            19 -> drawMidnightJazzCasinoBackdrop(c, portalCx, portalCy, portalR)
            20 -> drawChronosOverdriveBackdrop(c, portalCx, portalCy, portalR)
            21 -> drawGoldTowerDestinyBackdrop(c, portalCx, portalCy, portalR)
        }

        val boardMode: Int = MachineId.entries.getOrNull(themeIndex)?.playfieldArch?.boardMode ?: when (themeIndex) {
            20 -> 6
            21 -> 7
            else -> 0
        }
        val isHanemono = boardMode == 1 || boardMode == 5 || boardMode == 7

        // 3b. Physical launch-channel brushed steel ball track + baked contact AO beneath 3D rails & housing!
        drawPhysicalRailChannelAndHardwareAo(c, boardMode, pal)

        if (isHanemono) {
            // 100% AUTHENTIC SYMMETRIC HANEMONO LAMINATED PLAYFIELD (Modes 1, 5, 7 — NO Digipachi Right-Highway!)
            drawHanemonoSymmetricPlayfield(c, boardMode, pal)
        } else {
            // 4. Mode-Matched Brushed-Metal & Dark Smoked-Acrylic Nail-Field Gauge Backing Plates (セル盤面ゲージ台座)
            drawDigipachiNailGaugePlates(c, boardMode, pal)

            // Crisp silkscreened graduated metallic Bukkomi aiming arc (graphic-only, no debug text)
            drawRefinedAimGuide(c, wx(0f), wy(0.335f), wr(0.172f), 202f, 238f, pal.aimArcColor, pal.aimTickColor)

            // Mode-matched left-playfield mechanical escutcheons, warps, bumpers & reticles (1:1 with board_layout.cpp!)
            when (boardMode) {
                2 -> {
                    // OCEAN_WIDE: Twin 34 mm Ocean Windmills at (-0.146, 0.258) & (-0.104, 0.206) + High Wave Warp (-0.095, 0.318)
                    drawWindmillRosette(c, -0.146f, 0.258f, 0.0265f, pal.windmillOuter, pal.windmillInner, pal)
                    drawWindmillRosette(c, -0.104f, 0.206f, 0.0265f, pal.windmillOuter, pal.windmillInner, pal)
                    drawWarpGateEmblem(c, -0.095f, 0.318f, pal.warpAccent, pal.medalRimLight, pal)
                }
                3 -> {
                    // CYBER_SLALOM: Twin angled slalom caution neon stripes + Left Mill (-0.144, 0.228) + 3rd Central Speed-Diverter Reticle (-0.044, 0.186)
                    drawCyberSlalomBumperGraphics(c, pal)
                    drawWindmillRosette(c, -0.144f, 0.228f, 0.0230f, pal.windmillOuter, pal.windmillInner, pal)
                    drawCyberDiverterReticle(c, -0.044f, 0.186f, pal)
                }
                4 -> {
                    // GOLD_MINIKRUUN: Left Temple Mill (-0.120, 0.244) + Golden Warp entry + Radiant Mini-Kruun Mandala Halo (0.0, 0.194)
                    drawWindmillRosette(c, -0.120f, 0.244f, 0.0240f, pal.windmillOuter, pal.windmillInner, pal)
                    drawWarpGateEmblem(c, -0.106f, 0.268f, pal.warpAccent, pal.medalRimLight, pal)
                }
                6 -> {
                    // PINBALL_CHUTE: Electromagnetic Turbo Bumper starburst (-0.138, 0.268) + Left Mill (-0.156, 0.204) + Dual Left+Bypass Warp arrows
                    drawPinballBypassWarpArrows(c, pal)
                    drawTurboBumperStarburstHalo(c, -0.138f, 0.268f, pal)
                    drawWindmillRosette(c, -0.156f, 0.204f, 0.0220f, pal.windmillOuter, pal.windmillInner, pal)
                    drawWarpGateEmblem(c, -0.106f, 0.272f, pal.warpAccent, pal.medalRimLight, pal)
                }
                else -> {
                    // CLASSIC_STAGE (0): Classic Left Windmill (-0.132, 0.218) + Classic Left Warp (-0.114, 0.272)
                    drawWindmillRosette(c, -0.132f, 0.218f, 0.0240f, pal.windmillOuter, pal.windmillInner, pal)
                    drawWarpGateEmblem(c, -0.114f, 0.272f, pal.warpAccent, pal.medalRimLight, pal)
                }
            }

            // 5. RECESSED BRUSHED-METAL RIGHT-SHOOTING HIGHWAY (x in [+0.090, +0.200])
            drawRightShootingHighway(c, themeIndex, pal)

            // 6. Recessed Physical Pocket Wells + Foil Trim Collars + Integrated Parlor Micro-Emblems
            drawPocketHalo(c, 0.148f, 0.352f, 0.028f, pal.throughInner, pal.throughOuter, pal)
            drawHaloMicroEmblem(c, 0.148f, 0.371f, "スルー", pal.throughInner, pal.medalPlateTop, pal.medalRimLight)

            drawPocketHalo(c, 0.144f, 0.228f, 0.030f, pal.denchuInner, pal.denchuOuter, pal)
            drawHaloMicroEmblem(c, 0.144f, 0.249f, "電チュー", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)

            drawPocketHalo(c, 0.162f, 0.180f, 0.024f, pal.vLampInner, pal.vLampOuter, pal)
            drawVLampJewelCrest(c, 0.162f, 0.180f, pal.vLampInner, pal.medalRimLight)

            drawPocketHalo(c, 0.126f, 0.142f, 0.044f, pal.attackerInner, pal.attackerOuter, pal)
            drawAttackerArmoredFrame(c, 0.126f, 0.142f, pal.attackerInner, pal.medalRimLight)

            // 7. CENTER LOWER STAGE / MINI-KRUUN / W-STAGE + RECESSED HESO WELL + INLAID START MEDALLION + OUT DRAIN
            drawCenterHesoMountingPlate(c, pal)
            when (boardMode) {
                2 -> drawOceanWideStageCradleAccent(c, pal)
                3 -> drawCyberSlalomStageAccent(c, pal)
                4 -> drawMiniKruunMandalaHalo(c, 0.0f, 0.194f, pal)
                6 -> drawWStageTwinRampChevrons(c, pal)
                else -> drawStageCradleAccent(c, pal.medalRimLight, pal.hesoInner)
            }

            drawPocketHalo(c, 0.0f, 0.132f, 0.033f, pal.hesoInner, pal.hesoOuter, pal)
            when (boardMode) {
                2 -> {
                    // Twin Left-Side Bonus Pockets aligned 1:1 with createOceanWideLayout()
                    drawPocketHalo(c, -0.152f, 0.162f, 0.023f, pal.leftPocketInner, pal.leftPocketOuter, pal)
                    drawPocketHalo(c, -0.118f, 0.112f, 0.023f, pal.leftPocketInner, pal.leftPocketOuter, pal)
                }
                3 -> drawPocketHalo(c, -0.134f, 0.116f, 0.024f, pal.leftPocketInner, pal.leftPocketOuter, pal)
                4 -> drawPocketHalo(c, -0.120f, 0.118f, 0.024f, pal.leftPocketInner, pal.leftPocketOuter, pal)
                6 -> drawPocketHalo(c, -0.144f, 0.132f, 0.024f, pal.leftPocketInner, pal.leftPocketOuter, pal)
                else -> drawPocketHalo(c, -0.128f, 0.118f, 0.024f, pal.leftPocketInner, pal.leftPocketOuter, pal)
            }
            drawOutPocketDrainRing(c, 0.0f, 0.056f, 0.022f, pal)

            // Authentic inlaid metallic START jewel medallion beneath Heso (aligned with 3D bezel & faceted jewels!)
            drawStartJewelMedallion(c, 0.0f, 0.100f, pal)
        }

        // 8. Laminated acrylic portal recessed edge shadow + double-beveled foil trim + perimeter mounting rivets
        drawPortalBezelAndPerimeterHardware(c, portalCx, portalCy, portalR, pal)

        c.restore()
        return bmp
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val f = factor.coerceIn(0f, 1f)
        return Color.argb(
            Color.alpha(color),
            (Color.red(color) * f).toInt().coerceIn(0, 255),
            (Color.green(color) * f).toInt().coerceIn(0, 255),
            (Color.blue(color) * f).toInt().coerceIn(0, 255)
        )
    }

    private fun blendColor(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) * (1f - f) + Color.red(b) * f).toInt().coerceIn(0, 255),
            (Color.green(a) * (1f - f) + Color.green(b) * f).toInt().coerceIn(0, 255),
            (Color.blue(a) * (1f - f) + Color.blue(b) * f).toInt().coerceIn(0, 255)
        )
    }

    /**
     * Subtle physical brushed-laminate grain & directional overhead sheen across the printed acrylic board,
     * breaking up flat digital gradients while staying ultra-clean beneath the clearcoat PBR layer.
     */
    private fun drawLaminateMicroGrain(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        val grain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val yTop = cy - portalR
        val yBot = cy + portalR
        var y = yTop
        var row = 0
        while (y <= yBot) {
            val alpha = if (row % 3 == 0) 9 else 5
            grain.color = if (row % 2 == 0) Color.argb(alpha, 255, 255, 255) else Color.argb(alpha + 2, 0, 0, 0)
            c.drawLine(cx - portalR, y, cx + portalR, y, grain)
            y += 4.5f
            row++
        }
    }

    /**
     * Bakes physically grounded contact ambient occlusion and brushed launch-rail tracks directly onto
     * the laminated board where the 3D steel launch rails, Center LCD frame / Yakumono house, and lower
     * collector gutter rails bolt down.
     */
    private fun drawPhysicalRailChannelAndHardwareAo(c: Canvas, boardMode: Int, pal: BoardPalette) {
        val isHanemono = boardMode == 1 || boardMode == 5 || boardMode == 7
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val domeCx = wx(0f)
        val domeCy = wy(0.335f)
        val rOutPx = wr(0.2020f)
        val rInPx = wr(0.1848f)
        val rMidPx = (rOutPx + rInPx) * 0.5f
        val laneWidthPx = (rOutPx - rInPx).coerceAtLeast(16f)

        // 1. Brushed stainless steel launch-channel ball track (left vertical lane + upper dome 180->132 deg)
        val channelPath = Path().apply {
            moveTo(wx(-0.1934f), wy(0.050f))
            lineTo(wx(-0.1934f), domeCy)
            arcTo(
                RectF(domeCx - rMidPx, domeCy - rMidPx, domeCx + rMidPx, domeCy + rMidPx),
                180f, 48f, false
            )
        }
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.BUTT
        p.strokeWidth = laneWidthPx * 0.96f
        p.color = Color.argb(145, 7, 9, 14)
        c.drawPath(channelPath, p)

        // Subtle satin metallic wear track from thousands of 11 mm steel balls rolling up the left shooter channel
        p.strokeWidth = laneWidthPx * 0.42f
        p.color = Color.argb(34, 198, 212, 232)
        c.drawPath(channelPath, p)
        p.strokeWidth = 1.6f
        p.color = Color.argb(72, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawPath(channelPath, p)

        // 2. Contact AO drop shadow along the full top outer steel rail dome (180 -> 0 deg) & lower gutters
        val outerDomeAo = Path().apply {
            moveTo(wx(-0.2020f), wy(0.050f))
            lineTo(wx(-0.2020f), domeCy)
            arcTo(
                RectF(domeCx - rOutPx, domeCy - rOutPx, domeCx + rOutPx, domeCy + rOutPx),
                180f, 180f, false
            )
            lineTo(wx(0.197f), wy(0.285f))
            lineTo(wx(0.193f), wy(0.220f))
            lineTo(wx(0.182f), wy(if (isHanemono) 0.100f else 0.145f))
        }
        p.strokeWidth = 14f
        p.color = Color.argb(92, 0, 0, 0)
        c.drawPath(outerDomeAo, p)

        // Lower sloped collector gutter rail contact shadows leading to Out pocket (0.0, 0.056)
        p.strokeWidth = 15f
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.argb(105, 0, 0, 0)
        c.drawLine(wx(-0.1848f), wy(0.100f), wx(-0.022f), wy(0.056f), p)
        c.drawLine(wx(0.182f), wy(if (isHanemono) 0.100f else 0.145f), wx(0.022f), wy(0.058f), p)

        // 3. Soft architectural contact AO beneath the Center LCD Frame (Digipachi) or Central Yakumono House (Hanemono)
        val housingPath = if (isHanemono) {
            val botSideY = when (boardMode) {
                7 -> 0.172f
                5 -> 0.194f
                else -> 0.198f
            }
            val botMidY = when (boardMode) {
                7 -> 0.176f
                5 -> 0.202f
                else -> 0.206f
            }
            Path().apply {
                moveTo(wx(-0.068f), wy(botSideY))
                lineTo(wx(-0.068f), wy(0.372f))
                lineTo(wx(-0.060f), wy(0.412f))
                lineTo(wx(0.0f), wy(0.430f))
                lineTo(wx(0.060f), wy(0.412f))
                lineTo(wx(0.068f), wy(0.372f))
                lineTo(wx(0.068f), wy(botSideY))
                lineTo(wx(0.0f), wy(botMidY))
                close()
            }
        } else {
            Path().apply {
                moveTo(wx(-0.088f), wy(0.222f))
                lineTo(wx(-0.088f), wy(0.422f))
                lineTo(wx(0.0f), wy(0.438f))
                lineTo(wx(0.088f), wy(0.422f))
                lineTo(wx(0.088f), wy(0.196f))
                lineTo(wx(0.072f), wy(0.214f))
                lineTo(wx(0.0f), wy(0.196f))
                lineTo(wx(-0.072f), wy(0.214f))
                close()
            }
        }
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = 24f
        p.color = Color.argb(72, 0, 0, 0)
        c.drawPath(housingPath, p)
        p.strokeWidth = 11f
        p.color = Color.argb(128, 0, 0, 0)
        c.drawPath(housingPath, p)
    }

    /**
     * Draws a physical laminated dark-acrylic / brushed-metallic gauge backing plate with realistic
     * directional cast shadow, fine horizontal brushed texture, beveled foil trim & inner hairline.
     */
    private fun drawBrushedGaugePlate(
        c: Canvas,
        platePath: Path,
        bounds: RectF,
        pal: BoardPalette,
        darkTint: Int = pal.medalPlateBot,
        tintBoost: Int = pal.medalPlateTop,
        rimAlpha: Int = 175
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Directional cast contact shadow (offset left-down matching key light (-0.24, -0.52, -0.82))
        c.save()
        c.translate(-2.4f, 4.2f)
        p.style = Paint.Style.FILL
        p.color = Color.argb(135, 0, 0, 0)
        c.drawPath(platePath, p)
        c.restore()

        // 2. Satin brushed anodized-metallic / tinted laminated backing fill:
        //    Distinct brushed metal lightness over the deep theme lacquer so physical gauge plates read
        //    like genuine Japanese pachinko cel-board hardware while keeping dark ball-contrast valleys!
        val plateTop = blendColor(tintBoost, pal.medalRimDark, 0.30f)
        val plateMid = blendColor(darkTint, pal.medalPlateTop, 0.42f)
        val plateBot = blendColor(pal.outerSurround, darkTint, 0.55f)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            bounds.left, bounds.top, bounds.right, bounds.bottom,
            intArrayOf(
                Color.argb(176, Color.red(plateTop), Color.green(plateTop), Color.blue(plateTop)),
                Color.argb(188, Color.red(plateMid), Color.green(plateMid), Color.blue(plateMid)),
                Color.argb(198, Color.red(plateBot), Color.green(plateBot), Color.blue(plateBot))
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(platePath, p)
        p.shader = null

        // 3. Crisp horizontal brushed-metallic laminate grain clipped strictly inside the plate
        c.save()
        c.clipPath(platePath)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        var sy = bounds.top
        var idx = 0
        while (sy <= bounds.bottom) {
            val a = if (idx % 4 == 0) 32 else 14
            brush.color = if (idx % 2 == 0) {
                Color.argb(a, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
            } else {
                Color.argb(a + 8, 0, 0, 0)
            }
            c.drawLine(bounds.left, sy, bounds.right, sy, brush)
            sy += 3.0f
            idx++
        }
        // Subtle glossy diagonal polycarbonate laminate reflection highlight across upper half of plate
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            bounds.left, bounds.top, bounds.right * 0.72f, bounds.top + bounds.height() * 0.56f,
            intArrayOf(Color.argb(34, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawRect(bounds, p)
        p.shader = null
        c.restore()

        // 4. Crisp machined bevel & silkscreen metallic foil double-hairline rim
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = 3.2f
        p.color = Color.argb(190, 0, 0, 0)
        c.drawPath(platePath, p)

        p.strokeWidth = 1.85f
        p.shader = LinearGradient(
            bounds.right, bounds.top, bounds.left, bounds.bottom,
            intArrayOf(
                Color.argb(rimAlpha, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight)),
                Color.argb((rimAlpha * 0.65f).toInt(), Color.red(pal.medalRimDark), Color.green(pal.medalRimDark), Color.blue(pal.medalRimDark)),
                Color.argb((rimAlpha * 0.88f).toInt(), Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(platePath, p)
        p.shader = null
    }

    /**
     * Draws a realistic recessed flush stainless/brass pan-head mounting screw or machined rivet
     * with counterbore recess, directional specular bevel & screw slot detail.
     */
    private fun drawMountingScrew(
        c: Canvas,
        xMeters: Float,
        yMeters: Float,
        radiusPx: Float,
        rimLight: Int,
        rimDark: Int,
        slotted: Boolean = true,
        slotAngleDeg: Float = 32f
    ) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Recessed dark counterbore shadow well
        p.style = Paint.Style.FILL
        p.color = Color.argb(195, 0, 0, 0)
        c.drawCircle(cx - radiusPx * 0.14f, cy + radiusPx * 0.24f, radiusPx * 1.42f, p)

        // Counterbore subtle outer bevel glint
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.9f
        p.color = Color.argb(115, Color.red(rimLight), Color.green(rimLight), Color.blue(rimLight))
        c.drawCircle(cx, cy, radiusPx * 1.32f, p)

        // Domed machined screw head (directional top-right studio specular catchlight -> bottom-left shadow)
        p.style = Paint.Style.FILL
        val screwHighlight = blendColor(rimLight, Color.WHITE, 0.45f)
        val screwMid = blendColor(rimLight, rimDark, 0.42f)
        val screwShadow = darkenColor(rimDark, 0.48f)
        p.shader = RadialGradient(
            cx + radiusPx * 0.30f, cy - radiusPx * 0.32f, radiusPx * 1.35f,
            intArrayOf(screwHighlight, screwMid, screwShadow),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, radiusPx, p)
        p.shader = null

        if (slotted) {
            // Precision machined screw slot groove + micro specular shoulder
            c.save()
            c.translate(cx, cy)
            c.rotate(slotAngleDeg)
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = (radiusPx * 0.34f).coerceAtLeast(1.1f)
            p.color = Color.argb(215, 8, 10, 14)
            c.drawLine(-radiusPx * 0.62f, 0f, radiusPx * 0.62f, 0f, p)
            p.strokeWidth = 0.7f
            p.color = Color.argb(145, 255, 255, 255)
            c.drawLine(-radiusPx * 0.55f, radiusPx * 0.20f, radiusPx * 0.55f, radiusPx * 0.20f, p)
            c.restore()
        } else {
            // Flush center dimple rivet
            p.style = Paint.Style.FILL
            p.color = Color.argb(140, 10, 12, 16)
            c.drawCircle(cx, cy, radiusPx * 0.30f, p)
        }
    }

    /**
     * Physical Japanese pachinko nail-gauge backing plates & crisp silkscreened hairlines for Digipachi
     * modes (`0, 2, 3, 4, 6`), aligned 1:1 with each mode's actual nail & yakumono architecture:
     * - Top crown (天釘) curved brushed-metal arch (shared)
     * - Left Bukkomi & Yori recessed dark-tinted acrylic nail field
     * - Mode-specific lower-left gauge plate:
     *   - Mode 0: Classic diagonal Michi ruler (`(-0.140, 0.184)->(-0.023, 0.157)`)
     *   - Mode 2: Sweeping curved wide 11-pin Stadium Arch Michi track
     *   - Mode 3: Subtle geometric cyber diamond circuit traces (no old Michi ruler)
     *   - Mode 4: Twin Vertical Cascading Tower Lanes at `x = -0.155` & `-0.085` (no old Michi ruler)
     *   - Mode 6: Pinball-chute lower approach gauge channel clearing Left Mill & Left Side Pocket
     */
    private fun drawDigipachiNailGaugePlates(c: Canvas, boardMode: Int, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Top Crown (天釘) Arched Gauge Backing Plate (y in [0.442, 0.496], x in [-0.072, +0.072])
        val tenBounds = RectF(wx(-0.074f), wy(0.498f), wx(0.074f), wy(0.440f))
        val tenPath = Path().apply {
            moveTo(wx(-0.070f), wy(0.448f))
            quadTo(wx(0f), wy(0.464f), wx(0.070f), wy(0.448f))
            lineTo(wx(0.064f), wy(0.478f))
            quadTo(wx(0f), wy(0.502f), wx(-0.064f), wy(0.478f))
            close()
        }
        drawBrushedGaugePlate(c, tenPath, tenBounds, pal, rimAlpha = 185)
        // Precision apex sightline tick beneath center 天釘 (0.0, 0.484)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.4f
        p.color = Color.argb(165, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawLine(wx(0f), wy(0.492f), wx(0f), wy(0.448f), p)
        drawMountingScrew(c, -0.056f, 0.466f, 3.8f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.056f, 0.466f, 3.8f, pal.medalRimLight, pal.medalRimDark, slotted = false)

        // 2. Left Bukkomi / Scatter / Yori Recessed Smoked-Acrylic Nail Bed (lets laminated theme motif breathe through!)
        val leftBedBounds = RectF(wx(-0.180f), wy(0.468f), wx(-0.094f), wy(0.192f))
        val leftBedPath = Path().apply {
            moveTo(wx(-0.175f), wy(0.360f))
            quadTo(wx(-0.164f), wy(0.446f), wx(-0.098f), wy(0.466f))
            lineTo(wx(-0.096f), wy(0.200f))
            lineTo(wx(-0.172f), wy(0.196f))
            close()
        }
        drawBrushedGaugePlate(
            c, leftBedPath, leftBedBounds, pal,
            darkTint = pal.baseRim,
            tintBoost = pal.baseCenter,
            rimAlpha = 180
        )
        // Subtle silkscreened vertical gauge reference hairlines inside the left nail bed
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.1f
        p.color = Color.argb(62, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        if (boardMode == 3) {
            // Subtle geometric cyber diamond circuit traces linking Bukkomi diamond & slalom corridor
            drawCyberDiamondCircuitTraces(c, pal)
        } else {
            c.drawLine(wx(-0.132f), wy(0.446f), wx(-0.132f), wy(0.244f), p)
            c.drawLine(wx(-0.106f), wy(0.452f), wx(-0.106f), wy(0.284f), p)
        }
        drawMountingScrew(c, -0.167f, 0.412f, 3.8f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = 22f)
        drawMountingScrew(c, -0.166f, 0.204f, 3.8f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = -35f)

        // 3. Mode-Matched Lower-Left Michi / Tower / Cyber Track Plate
        when (boardMode) {
            2 -> {
                // OCEAN_WIDE: Curved wide 11-pin Stadium Arch Michi track (-0.156, 0.194) -> (-0.022, 0.154)
                val archBounds = RectF(wx(-0.164f), wy(0.206f), wx(-0.016f), wy(0.120f))
                val archPath = Path().apply {
                    moveTo(wx(-0.160f), wy(0.202f))
                    quadTo(wx(-0.094f), wy(0.184f), wx(-0.018f), wy(0.163f))
                    lineTo(wx(-0.020f), wy(0.124f))
                    quadTo(wx(-0.088f), wy(0.138f), wx(-0.148f), wy(0.168f))
                    close()
                }
                drawBrushedGaugePlate(c, archPath, archBounds, pal, rimAlpha = 192)

                // Sweeping curved Stadium Arch centerline + 11 graduated wave calibration ticks
                val archCenter = Path().apply {
                    moveTo(wx(-0.156f), wy(0.192f))
                    quadTo(wx(-0.090f), wy(0.168f), wx(-0.022f), wy(0.152f))
                }
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.0f
                p.color = Color.argb(170, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
                c.drawPath(archCenter, p)

                val lowerArc = Path().apply {
                    moveTo(wx(-0.104f), wy(0.152f))
                    quadTo(wx(-0.064f), wy(0.139f), wx(-0.030f), wy(0.130f))
                }
                p.strokeWidth = 1.3f
                p.color = Color.argb(130, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
                c.drawPath(lowerArc, p)

                p.strokeWidth = 1.2f
                p.color = Color.argb(135, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
                for (i in 0..10) {
                    val t = i / 10f
                    val u = 1f - t
                    val mx = u * u * (-0.156f) + 2f * u * t * (-0.090f) + t * t * (-0.022f)
                    val my = u * u * (0.192f) + 2f * u * t * (0.168f) + t * t * (0.152f)
                    val tickHalf = if (i % 2 == 0) 0.0062f else 0.0040f
                    c.drawLine(wx(mx - 0.0012f), wy(my + tickHalf), wx(mx + 0.0012f), wy(my - tickHalf), p)
                }
                drawMountingScrew(c, -0.150f, 0.184f, 3.5f, pal.medalRimLight, pal.medalRimDark, slotted = false)
                drawMountingScrew(c, -0.088f, 0.136f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
            }
            3 -> {
                // CYBER_SLALOM: No old Michi ruler — crisp angled geometric cyber diamond lane leading to diverter & Heso
                val diamondBounds = RectF(wx(-0.146f), wy(0.192f), wx(-0.072f), wy(0.142f))
                val diamondPath = Path().apply {
                    moveTo(wx(-0.114f), wy(0.190f))
                    lineTo(wx(-0.082f), wy(0.168f))
                    lineTo(wx(-0.114f), wy(0.144f))
                    lineTo(wx(-0.144f), wy(0.168f))
                    close()
                }
                drawBrushedGaugePlate(c, diamondPath, diamondBounds, pal, rimAlpha = 185)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.5f
                p.color = Color.argb(155, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
                // Diamond crosshairs & lower conduit vector from diamond lattice toward (-0.044, 0.186) & Heso
                c.drawLine(wx(-0.114f), wy(0.186f), wx(-0.114f), wy(0.148f), p)
                c.drawLine(wx(-0.140f), wy(0.168f), wx(-0.086f), wy(0.168f), p)
                val conduit = Path().apply {
                    moveTo(wx(-0.082f), wy(0.168f))
                    lineTo(wx(-0.064f), wy(0.146f))
                    lineTo(wx(-0.042f), wy(0.138f))
                    lineTo(wx(-0.022f), wy(0.150f))
                }
                p.strokeWidth = 1.8f
                p.color = Color.argb(145, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
                c.drawPath(conduit, p)
            }
            4 -> {
                // GOLD_MINIKRUUN: No old Michi ruler — Twin Vertical Cascading Tower Lanes at x = -0.155 & -0.085!
                for (laneX in floatArrayOf(-0.155f, -0.085f)) {
                    val halfW = 0.0155f
                    val laneBounds = RectF(wx(laneX - halfW), wy(0.214f), wx(laneX + halfW), wy(0.106f))
                    val lanePath = Path().apply {
                        moveTo(wx(laneX - halfW), wy(0.212f))
                        lineTo(wx(laneX + halfW), wy(0.212f))
                        lineTo(wx(laneX + halfW), wy(0.114f))
                        lineTo(wx(laneX), wy(0.106f))
                        lineTo(wx(laneX - halfW), wy(0.114f))
                        close()
                    }
                    drawBrushedGaugePlate(c, lanePath, laneBounds, pal, rimAlpha = 195)

                    // Vertical cascade guide centerline + 6 staggered zig-zag gold drop chevrons
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 1.4f
                    p.color = Color.argb(150, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
                    c.drawLine(wx(laneX), wy(0.208f), wx(laneX), wy(0.114f), p)

                    p.strokeWidth = 1.6f
                    p.strokeCap = Paint.Cap.ROUND
                    p.strokeJoin = Paint.Join.ROUND
                    p.color = Color.argb(175, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
                    for (row in 0 until 6) {
                        val cy = 0.204f - row * 0.0175f
                        val cx = laneX + if (row % 2 == 0) -0.0032f else 0.0032f
                        val chev = Path().apply {
                            moveTo(wx(cx - 0.0055f), wy(cy + 0.0028f))
                            lineTo(wx(cx), wy(cy - 0.0030f))
                            lineTo(wx(cx + 0.0055f), wy(cy + 0.0028f))
                        }
                        c.drawPath(chev, p)
                    }
                    drawMountingScrew(c, laneX, 0.208f, 3.2f, pal.medalRimLight, pal.medalRimDark, slotted = false)
                    drawMountingScrew(c, laneX, 0.113f, 3.2f, pal.medalRimLight, pal.medalRimDark, slotted = false)
                }
            }
            6 -> {
                // PINBALL_CHUTE: Compact precision chronometer Michi lane clearing Left Mill (-0.156, 0.204) & Left Pocket (-0.144, 0.132)
                val pinballMichiBounds = RectF(wx(-0.130f), wy(0.194f), wx(-0.018f), wy(0.132f))
                val pinballMichiPath = Path().apply {
                    moveTo(wx(-0.126f), wy(0.190f))
                    lineTo(wx(-0.020f), wy(0.162f))
                    lineTo(wx(-0.022f), wy(0.134f))
                    lineTo(wx(-0.118f), wy(0.162f))
                    close()
                }
                drawBrushedGaugePlate(c, pinballMichiPath, pinballMichiBounds, pal, rimAlpha = 188)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.6f
                p.color = Color.argb(165, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
                c.drawLine(wx(-0.120f), wy(0.176f), wx(-0.024f), wy(0.148f), p)
                p.strokeWidth = 1.2f
                p.color = Color.argb(135, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
                for (i in 0..5) {
                    val t = i / 5f
                    val mx = -0.114f + t * 0.084f
                    val my = 0.174f - t * 0.024f
                    c.drawLine(wx(mx - 0.001f), wy(my + 0.005f), wx(mx + 0.001f), wy(my - 0.005f), p)
                }
            }
            else -> {
                // CLASSIC_STAGE (0): Left Michi Diagonal Brushed Gauge Channel (-0.140, 0.184)->(-0.023, 0.157)
                val michiBounds = RectF(wx(-0.156f), wy(0.196f), wx(-0.016f), wy(0.128f))
                val michiPath = Path().apply {
                    moveTo(wx(-0.152f), wy(0.192f))
                    lineTo(wx(-0.018f), wy(0.163f))
                    lineTo(wx(-0.020f), wy(0.132f))
                    lineTo(wx(-0.146f), wy(0.160f))
                    close()
                }
                drawBrushedGaugePlate(c, michiPath, michiBounds, pal, rimAlpha = 188)

                // Crisp silkscreened Michi flow-gauge centerline + 15 mm calibration hairlines
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.4f
                p.color = Color.argb(150, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
                c.drawLine(wx(-0.144f), wy(0.175f), wx(-0.024f), wy(0.148f), p)
                p.strokeWidth = 1.1f
                p.color = Color.argb(115, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
                for (i in 0..6) {
                    val t = i / 6f
                    val mx = -0.138f + t * 0.108f
                    val my = 0.174f - t * 0.025f
                    c.drawLine(wx(mx - 0.001f), wy(my + 0.0055f), wx(mx + 0.001f), wy(my - 0.0055f), p)
                }
                drawMountingScrew(c, -0.145f, 0.168f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = false)
            }
        }
    }

    /**
     * Recessed brushed-metal mounting cradle behind Center Heso (0.0, 0.132), Inochi gate (±0.0074, 0.156),
     * and the Stage drop chute centerline so the center start zone reads like a real precision-milled assembly.
     */
    private fun drawCenterHesoMountingPlate(c: Canvas, pal: BoardPalette) {
        val bounds = RectF(wx(-0.056f), wy(0.196f), wx(0.056f), wy(0.082f))
        val path = Path().apply {
            moveTo(wx(-0.044f), wy(0.188f))
            quadTo(wx(0f), wy(0.196f), wx(0.044f), wy(0.188f))
            lineTo(wx(0.054f), wy(0.142f))
            lineTo(wx(0.048f), wy(0.090f))
            quadTo(wx(0f), wy(0.082f), wx(-0.048f), wy(0.090f))
            lineTo(wx(-0.054f), wy(0.142f))
            close()
        }
        drawBrushedGaugePlate(c, path, bounds, pal, rimAlpha = 195)

        // Subtle silkscreened vertical drop-chute axis hairline connecting Stage spillway -> Inochi -> Heso
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.25f
            color = Color.argb(128, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        }
        c.drawLine(wx(0f), wy(0.188f), wx(0f), wy(0.148f), p)
        // Subtle twin foil bracket ticks framing the 命釘 (Inochi-kugi) start gate at (±0.0074, 0.156)
        p.color = Color.argb(175, Color.red(pal.hesoInner), Color.green(pal.hesoInner), Color.blue(pal.hesoInner))
        c.drawLine(wx(-0.015f), wy(0.160f), wx(-0.011f), wy(0.156f), p)
        c.drawLine(wx(0.015f), wy(0.160f), wx(0.011f), wy(0.156f), p)

        // Flush mounting screws well clear of the 3D Heso flange (±0.0212, 0.141/0.121) & START bezel!
        drawMountingScrew(c, -0.042f, 0.178f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = 40f)
        drawMountingScrew(c, +0.042f, 0.178f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = -40f)
        drawMountingScrew(c, -0.039f, 0.088f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.039f, 0.088f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
    }

    /**
     * Laminated polycarbonate circular perimeter bevel shadow, double-beveled foil rim & 12 flush bezel rivets.
     */
    private fun drawPortalBezelAndPerimeterHardware(c: Canvas, cx: Float, cy: Float, portalR: Float, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Deep recessed portal gasket shadow hugging the outer circular frame
        p.style = Paint.Style.STROKE
        p.strokeWidth = 24f
        p.color = Color.argb(128, 0, 0, 0)
        c.drawCircle(cx, cy, portalR - 6f, p)

        // Outer metallic foil trim ring
        p.strokeWidth = 5.5f
        p.color = pal.portalTrimOuter
        c.drawCircle(cx, cy, portalR - 4.5f, p)

        // Crisp dark hairline separator groove
        p.strokeWidth = 2.0f
        p.color = Color.argb(195, 0, 0, 0)
        c.drawCircle(cx, cy, portalR - 9.0f, p)

        // Inner fine silkscreen accent hairline
        p.strokeWidth = 1.6f
        p.color = pal.portalTrimInner
        c.drawCircle(cx, cy, portalR - 12.2f, p)

        // 12 subtle flush perimeter bezel rivets seated cleanly along the inner bezel shoulder
        val rivetOrbit = 0.1975f
        for (i in 0 until 12) {
            val ang = (i * 30.0 + 15.0) * PI / 180.0
            val rx = (cos(ang) * rivetOrbit).toFloat()
            val ry = 0.270f + (sin(ang) * rivetOrbit).toFloat()
            // Skip bottom-left launch channel exit so rivets never sit inside the steel ball chute
            if (rx < -0.170f && ry < 0.340f) continue
            drawMountingScrew(c, rx, ry, 3.3f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        }
    }

    // -------------------------------------------------------------------------
    // THEME 0: e 鬼神・紅蓮ノ覚醒 2 — Champagne-Gold Occult Magic Circle & Cherry-Crimson Filigree (alpha <= 35)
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
    // THEME 1: e 蒼穹のヴァルキリー IMPACT — Acid-Green Barrier Hex Grid + Tactical Violet Circuits (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawValkyrieHexBackdrop(c: Canvas, cx: Float, cy: Float, portalR: Float) {
        val hexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.argb(28, 46, 255, 118)
        }

        // Clean hexagonal tactical barrier honeycomb lattice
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

        // Concentric octagonal tactical barrier interference rings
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

        // Tactical violet precision circuit lines + terminal node pads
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
    // THEME 2: P 黄金聖騎士・極限ブレイド GOLD — 24K Sacred Knight Gold Runes & Dragon-Scale Border (alpha <= 35)
    // -------------------------------------------------------------------------
    private fun drawGoldenKnightBackdrop(c: Canvas, cx: Float, cy: Float, portalR: Float) {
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

        // Concentric sacred knight rune compass rings
        goldStroke.strokeWidth = 2.5f
        goldStroke.color = Color.argb(34, 255, 212, 86)
        val outerRuneR = wr(0.168f)
        val innerRuneR = wr(0.144f)
        c.drawCircle(cx, cy, outerRuneR, goldStroke)
        goldStroke.strokeWidth = 1.6f
        goldStroke.color = Color.argb(28, 255, 206, 78)
        c.drawCircle(cx, cy, innerRuneR, goldStroke)
        c.drawCircle(cx, cy, wr(0.116f), goldStroke)

        // 16 angular sacred knight rune glyphs engraved around the ring band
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

        // 4 cardinal sacred diamond crests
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
    // THEME 3: P 蒼海伝説・トロピカル PARADISE — Sunlit Aqua Caustics, Coral Silhouettes & Pearl Bubbles (alpha <= 35)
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
        val laneBounds = RectF(wx(0.062f), wy(0.452f), wx(0.200f), wy(0.062f))
        // Deep recessed dark brushed-metal right-highway backing plate (eliminates translucent flat neon wedge!)
        drawBrushedGaugePlate(
            c, rightLanePath, laneBounds, pal,
            darkTint = darkenColor(pal.outerSurround, 0.92f),
            tintBoost = darkenColor(pal.medalPlateTop, 0.86f),
            rimAlpha = 210
        )

        // Subtle restrained theme lacquer wash clipped inside the brushed metal highway track
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            wx(0.090f), wy(0.45f), wx(0.198f), wy(0.08f),
            intArrayOf(
                Color.argb(74, Color.red(pal.highwayFillTop), Color.green(pal.highwayFillTop), Color.blue(pal.highwayFillTop)),
                Color.argb(82, Color.red(pal.highwayFillMid), Color.green(pal.highwayFillMid), Color.blue(pal.highwayFillMid)),
                Color.argb(78, Color.red(pal.highwayFillBot), Color.green(pal.highwayFillBot), Color.blue(pal.highwayFillBot))
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(rightLanePath, p)
        p.shader = null

        // Theme-specific highway surface accent clipped inside the lane
        c.save()
        c.clipPath(rightLanePath)
        when (themeIndex) {
            // Valkyrie Impact: Industrial yellow-black CAUTION diagonal hazard edge stripes!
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

            // Golden Knight: Molten solar-gold & ruby flame tongue accents along outer edge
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

            // Prism Aurora: Diagonal iridescent prism refraction chevrons inside the right highway
            14 -> {
                val prismPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f
                    strokeCap = Paint.Cap.ROUND
                }
                for (i in 0 until 7) {
                    val sy = wy(0.436f - i * 0.044f)
                    val sx = wx(0.148f)
                    prismPaint.color = when (i % 3) {
                        0 -> Color.argb(118, 54, 245, 255)
                        1 -> Color.argb(112, 255, 72, 206)
                        else -> Color.argb(108, 255, 212, 86)
                    }
                    c.drawLine(sx - 24f, sy - 10f, sx, sy + 10f, prismPaint)
                    c.drawLine(sx + 24f, sy - 10f, sx, sy + 10f, prismPaint)
                }
            }

            // Abyssal Tide: Bioluminescent tidal sonar wave arcs inside the right highway
            15 -> {
                val sonarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f
                    strokeCap = Paint.Cap.ROUND
                }
                for (i in 0 until 7) {
                    val sy = wy(0.434f - i * 0.044f)
                    val sx = wx(0.148f)
                    sonarPaint.color = if (i % 2 == 0) Color.argb(118, 0, 229, 184) else Color.argb(106, 255, 140, 36)
                    c.drawArc(RectF(sx - 26f, sy - 14f, sx + 26f, sy + 14f), 195f, 150f, false, sonarPaint)
                }
            }

            // Solar Emperor: Radiant 24K sunburst rays & celestial crimson-gold chevron halos inside right highway
            16 -> {
                val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f
                    strokeCap = Paint.Cap.ROUND
                }
                for (i in 0 until 7) {
                    val sy = wy(0.436f - i * 0.044f)
                    val sx = wx(0.148f)
                    sunPaint.color = if (i % 2 == 0) Color.argb(122, 255, 214, 64) else Color.argb(108, 255, 76, 38)
                    c.drawArc(RectF(sx - 24f, sy - 16f, sx + 24f, sy + 16f), 15f, 150f, false, sunPaint)
                    sunPaint.strokeWidth = 1.6f
                    c.drawLine(sx - 22f, sy - 4f, sx + 22f, sy - 4f, sunPaint)
                    sunPaint.strokeWidth = 2.5f
                }
            }

            // Cosmic Leviathan: Electric cyan-aurora & platinum orbital right-highway chevron accents
            18 -> {
                val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                for (i in 0 until 7) {
                    val sy = wy(0.436f - i * 0.044f)
                    val sx = wx(0.148f)
                    auroraPaint.color = if (i % 2 == 0) {
                        Color.argb(122, 42, 240, 255)
                    } else {
                        Color.argb(106, 216, 234, 255)
                    }
                    c.drawLine(sx - 25f, sy - 10f, sx, sy + 11f, auroraPaint)
                    c.drawLine(sx + 25f, sy - 10f, sx, sy + 11f, auroraPaint)
                    auroraPaint.strokeWidth = 1.4f
                    c.drawArc(RectF(sx - 22f, sy - 16f, sx + 22f, sy + 6f), 205f, 130f, false, auroraPaint)
                    auroraPaint.strokeWidth = 2.4f
                }
            }

            // Midnight Jazz Casino: Art-deco champagne-gold & emerald VIP highway accents
            19 -> {
                val vipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.3f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                vipPaint.color = Color.argb(82, 255, 220, 112)
                c.drawLine(wx(0.104f), wy(0.448f), wx(0.104f), wy(0.175f), vipPaint)
                vipPaint.color = Color.argb(84, 38, 228, 142)
                c.drawLine(wx(0.184f), wy(0.448f), wx(0.184f), wy(0.145f), vipPaint)
                for (i in 0 until 7) {
                    val sy = wy(0.434f - i * 0.044f)
                    val sx = wx(0.148f)
                    vipPaint.color = if (i % 2 == 0) {
                        Color.argb(118, 255, 220, 108)
                    } else {
                        Color.argb(110, 38, 232, 146)
                    }
                    val diamond = Path().apply {
                        moveTo(sx, sy - 11f)
                        lineTo(sx + 20f, sy)
                        lineTo(sx, sy + 11f)
                        lineTo(sx - 20f, sy)
                        close()
                    }
                    c.drawPath(diamond, vipPaint)
                }
            }

            // Chronos Overdrive: Electric emerald #28F5B8 & 24K chrono-gold meridian escapement gate arcs
            20 -> {
                val chronoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.3f
                    strokeCap = Paint.Cap.ROUND
                }
                chronoPaint.color = Color.argb(88, 40, 245, 184)
                c.drawLine(wx(0.104f), wy(0.448f), wx(0.104f), wy(0.175f), chronoPaint)
                chronoPaint.color = Color.argb(86, 255, 214, 76)
                c.drawLine(wx(0.184f), wy(0.448f), wx(0.184f), wy(0.145f), chronoPaint)
                for (i in 0 until 7) {
                    val sy = wy(0.434f - i * 0.044f)
                    val sx = wx(0.148f)
                    chronoPaint.color = if (i % 2 == 0) {
                        Color.argb(124, 40, 245, 184)
                    } else {
                        Color.argb(114, 255, 214, 76)
                    }
                    c.drawArc(RectF(sx - 24f, sy - 12f, sx + 24f, sy + 12f), 15f, 150f, false, chronoPaint)
                    chronoPaint.strokeWidth = 1.4f
                    c.drawLine(sx - 20f, sy, sx - 12f, sy, chronoPaint)
                    c.drawLine(sx + 12f, sy, sx + 20f, sy, chronoPaint)
                    chronoPaint.strokeWidth = 2.3f
                }
            }
        }
        c.restore()

        // Double-beveled metallic foil highway border rails + inner contact groove
        p.style = Paint.Style.STROKE
        p.strokeWidth = 8.0f
        p.color = Color.argb(205, 4, 5, 9)
        c.drawPath(rightLanePath, p)

        p.strokeWidth = 3.8f
        p.color = pal.highwayRailOuter
        c.drawPath(rightLanePath, p)

        p.strokeWidth = 1.4f
        p.color = pal.highwayRailInner
        c.drawPath(rightLanePath, p)

        // Embossed metallic-foil directional flow chevrons (crisp inlaid foil with dark bevel shadow — NOT neon fog!)
        val chevronShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(185, 0, 0, 0)
        }
        val chevronCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val chevronHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(165, 255, 255, 255)
        }
        val chevronYs = listOf(0.432f, 0.410f, 0.388f, 0.312f, 0.290f, 0.194f)
        chevronYs.forEachIndexed { idx, cyMeters ->
            val ax = wx(if (cyMeters < 0.21f) 0.132f else 0.148f)
            val ay = wy(cyMeters)
            val hw = wr(if (idx == 0) 0.022f else 0.018f)
            val hh = wr(if (idx == 0) 0.0095f else 0.008f)
            val isAlt = idx % 2 == 1
            val baseColor = if (isAlt) pal.highwayChevronSecondary else pal.highwayChevronPrimary

            val shadowPath = Path().apply {
                moveTo(ax - hw - 1.2f, ay - hh + 2.2f)
                lineTo(ax - 1.2f, ay + hh + 2.2f)
                lineTo(ax + hw - 1.2f, ay - hh + 2.2f)
            }
            c.drawPath(shadowPath, chevronShadow)

            val chevPath = Path().apply {
                moveTo(ax - hw, ay - hh)
                lineTo(ax, ay + hh)
                lineTo(ax + hw, ay - hh)
            }
            chevronCore.color = Color.argb(225, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            c.drawPath(chevPath, chevronCore)
            c.drawPath(chevPath, chevronHighlight)
        }

        // Precision flush mounting screws securing the Right-Highway brushed channel plate
        drawMountingScrew(c, 0.100f, 0.440f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = 15f)
        drawMountingScrew(c, 0.184f, 0.340f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = -28f)
        drawMountingScrew(c, 0.100f, 0.205f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, 0.172f, 0.145f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = 42f)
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
     * Physical brushed-metal inlaid Warp Gate portal escutcheon (replaces flat radial glow blob!).
     */
    private fun drawWarpGateEmblem(c: Canvas, xMeters: Float, yMeters: Float, accent: Int, rim: Int, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val r = wr(0.017f)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Recessed dark pocket shadow well behind the warp portal collar
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx - 1.5f, cy + 2.5f, r * 1.38f,
            intArrayOf(Color.argb(225, 3, 4, 8), Color.argb(150, 5, 7, 12), Color.TRANSPARENT),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 1.38f, p)
        p.shader = null

        // Dark enamel plate core
        p.color = Color.argb(232, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot))
        c.drawCircle(cx, cy, r * 0.94f, p)

        // Beveled metallic foil rim
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.6f
        p.color = Color.argb(225, Color.red(rim), Color.green(rim), Color.blue(rim))
        c.drawCircle(cx, cy, r, p)
        p.strokeWidth = 1.2f
        p.color = Color.argb(175, Color.red(accent), Color.green(accent), Color.blue(accent))
        c.drawCircle(cx, cy, r * 0.78f, p)

        // Crisp embossed right-pointing warp entry chevrons
        p.strokeWidth = 2.6f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = Color.argb(235, Color.red(accent), Color.green(accent), Color.blue(accent))
        for (dx in listOf(-5.0f, 3.2f)) {
            val chev = Path().apply {
                moveTo(cx + dx - 4.5f, cy - 7.5f)
                lineTo(cx + dx + 3.8f, cy)
                lineTo(cx + dx - 4.5f, cy + 7.5f)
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

    /**
     * Authentic physical recessed pocket well + machined dark interior shadow + hot-stamped metallic
     * foil bezel rings (replaces flat blurry neon circles so every pocket looks physically mounted!).
     */
    private fun drawPocketHalo(
        c: Canvas,
        x: Float,
        y: Float,
        radiusM: Float,
        inner: Int,
        outer: Int,
        pal: BoardPalette
    ) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Soft recessed physical housing shadow well on the acrylic board (directional offset left-down)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx - 1.8f, cy + 3.0f, r * 1.15f,
            intArrayOf(
                Color.argb(236, 3, 4, 8),
                Color.argb(175, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround)),
                Color.argb(42, Color.red(outer), Color.green(outer), Color.blue(outer)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.46f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 1.15f, p)
        p.shader = null

        // 2. Subtle dark enamel recessed collar plate
        p.color = Color.argb(218, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot))
        c.drawCircle(cx, cy, r * 0.64f, p)

        // 3. Directional hot-stamped metallic foil outer bezel ring (bright top-right glint -> shaded bottom-left)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.2f
        p.shader = LinearGradient(
            cx + r * 0.55f, cy - r * 0.55f, cx - r * 0.55f, cy + r * 0.55f,
            intArrayOf(
                Color.argb(235, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight)),
                Color.argb(215, Color.red(inner), Color.green(inner), Color.blue(inner)),
                Color.argb(175, Color.red(pal.medalRimDark), Color.green(pal.medalRimDark), Color.blue(pal.medalRimDark))
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 0.68f, p)
        p.shader = null

        // 4. Crisp recessed inner enamel accent hairline framing the 3D pocket cup throat
        p.strokeWidth = 1.6f
        p.color = Color.argb(195, Color.red(inner), Color.green(inner), Color.blue(inner))
        c.drawCircle(cx, cy, r * 0.52f, p)

        // 5. Outer fine silkscreen registration ring
        p.strokeWidth = 1.0f
        p.color = Color.argb(110, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, cy, r * 0.86f, p)
    }

    private fun drawWindmillRosette(
        c: Canvas,
        x: Float,
        y: Float,
        radiusM: Float,
        outerColor: Int,
        innerColor: Int,
        pal: BoardPalette
    ) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Recessed dark bearing escutcheon plate behind the 6-vane crystal windmill
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx - 1.5f, cy + 2.5f, r * 1.18f,
            intArrayOf(Color.argb(235, 3, 4, 8), Color.argb(185, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot)), Color.TRANSPARENT),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 1.18f, p)
        p.shader = null

        // Beveled metallic foil bearing ring
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.6f
        p.color = Color.argb(205, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, cy, r, p)
        p.strokeWidth = 1.5f
        p.color = Color.argb(165, Color.red(outerColor), Color.green(outerColor), Color.blue(outerColor))
        c.drawCircle(cx, cy, r * 0.78f, p)
        p.strokeWidth = 1.3f
        p.color = Color.argb(145, Color.red(innerColor), Color.green(innerColor), Color.blue(innerColor))
        c.drawCircle(cx, cy, r * 0.56f, p)

        // 12 precision silkscreened bearing gauge ticks
        p.strokeWidth = 1.25f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            val r0 = if (i % 3 == 0) r * 0.62f else r * 0.78f
            c.drawLine(
                cx + (cos(a) * r0).toFloat(),
                cy + (sin(a) * r0).toFloat(),
                cx + (cos(a) * r * 0.94f).toFloat(),
                cy + (sin(a) * r * 0.94f).toFloat(),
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
            strokeCap = Paint.Cap.ROUND
        }
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        val innerOval = RectF(cx - r + 5.5f, cy - r + 5.5f, cx + r - 5.5f, cy + r - 5.5f)

        // Crisp dark bevel backing under the silkscreened foil aiming arc
        p.strokeWidth = 5.0f
        p.color = Color.argb(150, 0, 0, 0)
        c.drawArc(oval, startDeg, endDeg - startDeg, false, p)

        // Primary fine metallic foil gauge arc + secondary inner hairline
        p.strokeWidth = 2.6f
        p.color = arcColor
        c.drawArc(oval, startDeg, endDeg - startDeg, false, p)

        p.strokeWidth = 1.0f
        p.color = Color.argb(135, Color.red(arcColor), Color.green(arcColor), Color.blue(arcColor))
        c.drawArc(innerOval, startDeg + 2f, (endDeg - startDeg) - 4f, false, p)

        // Graduated silkscreen calibration ticks + crisp sweet-spot center index tick
        p.strokeWidth = 1.7f
        p.color = tickColor
        val tickCount = 8
        for (i in 0..tickCount) {
            val deg = startDeg + (endDeg - startDeg) * (i / tickCount.toFloat())
            val rad = Math.toRadians(deg.toDouble())
            val tickLen = if (i == tickCount / 2) 13f else if (i % 2 == 0) 8.5f else 5f
            c.drawLine(
                cx + (cos(rad) * (r - tickLen)).toFloat(),
                cy + (sin(rad) * (r - tickLen)).toFloat(),
                cx + (cos(rad) * (r + tickLen * 0.4f)).toFloat(),
                cy + (sin(rad) * (r + tickLen * 0.4f)).toFloat(),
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
     * Symmetric Mechanical Hanemono Playfield covering all 3 Hanemono architectures:
     * - `boardMode == 1` (`HANEMONO_KRUUN`): Twin windmills `(±0.134, 0.228)`, 3-Hole Kruun `(0.0, 0.258)`,
     *   twin 2-chuckers `(±0.126, 0.134)`, central 1-chucker `(0.0, 0.132)`.
     * - `boardMode == 5` (`HANEMONO_ROULETTE`): Twin windmills `(±0.144, 0.242)`, 6-Sector Precision
     *   Roulette Graduation Ring `(0.0, 0.254)`, upper oscillating V-gate protractor arc `(0.0, 0.332)`,
     *   twin 2-chuckers `(±0.132, 0.128)`.
     * - `boardMode == 7` (`TRIPLE_KRUUN_TOWER`): Twin windmills `(±0.144, 0.242)`, dramatic 2-Tier Kruun
     *   Tower vertical sanctuary (`1st STAGE` `(0.0, 0.296)` -> golden conduit arrows -> `FINAL V-STAGE`
     *   crimson-gold halo `(0.0, 0.214)` -> `一撃 6,000発` plaque), upper V-gate protractor `(0.0, 0.344)`.
     */
    private fun drawHanemonoSymmetricPlayfield(c: Canvas, boardMode: Int, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Top Crown (天釘) Arched Brass-Foil Backing Plate
        val tenBounds = RectF(wx(-0.074f), wy(0.498f), wx(0.074f), wy(0.436f))
        val tenPath = Path().apply {
            moveTo(wx(-0.070f), wy(0.442f))
            quadTo(wx(0f), wy(0.456f), wx(0.070f), wy(0.442f))
            lineTo(wx(0.064f), wy(0.478f))
            quadTo(wx(0f), wy(0.502f), wx(-0.064f), wy(0.478f))
            close()
        }
        drawBrushedGaugePlate(c, tenPath, tenBounds, pal, rimAlpha = 190)
        drawMountingScrew(c, -0.056f, 0.464f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.056f, 0.464f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = false)

        // 2. Symmetric left & right contoured deep smoked-acrylic nail-field backing panels + diagonal Michi gauge tracks
        for (side in floatArrayOf(-1f, 1f)) {
            val xOuter = side * 0.176f
            val xInner = side * 0.084f
            val panelBounds = RectF(
                minOf(wx(xOuter), wx(xInner)),
                wy(0.466f),
                maxOf(wx(xOuter), wx(xInner)),
                wy(0.118f)
            )
            val panelPath = Path().apply {
                moveTo(wx(side * 0.172f), wy(0.362f))
                quadTo(wx(side * 0.160f), wy(0.444f), wx(side * 0.086f), wy(0.464f))
                lineTo(wx(side * 0.084f), wy(0.194f))
                lineTo(wx(side * 0.168f), wy(0.194f))
                close()
            }
            drawBrushedGaugePlate(
                c, panelPath, panelBounds, pal,
                darkTint = pal.baseRim,
                tintBoost = pal.baseCenter,
                rimAlpha = 185
            )
            drawMountingScrew(c, side * 0.164f, 0.408f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = true, slotAngleDeg = side * 24f)
            drawMountingScrew(c, side * 0.162f, 0.204f, 3.6f, pal.medalRimLight, pal.medalRimDark, slotted = false)

            // Symmetric lower Michi brushed gauge channel guiding balls into 2-chucker & center 1-chucker
            val mBounds = RectF(
                minOf(wx(side * 0.162f), wx(side * 0.024f)),
                wy(0.202f),
                maxOf(wx(side * 0.162f), wx(side * 0.024f)),
                wy(0.128f)
            )
            val mPath = Path().apply {
                moveTo(wx(side * 0.160f), wy(0.200f))
                lineTo(wx(side * 0.026f), wy(0.168f))
                lineTo(wx(side * 0.026f), wy(0.136f))
                lineTo(wx(side * 0.156f), wy(0.170f))
                close()
            }
            drawBrushedGaugePlate(c, mPath, mBounds, pal, rimAlpha = 185)
        }

        // Graduated metallic foil aiming guides on BOTH upper shoulders
        drawRefinedAimGuide(c, wx(0f), wy(0.335f), wr(0.172f), 202f, 238f, pal.aimArcColor, pal.aimTickColor)
        drawRefinedAimGuide(c, wx(0f), wy(0.335f), wr(0.172f), 302f, 338f, pal.aimArcColor, pal.aimTickColor)

        // Mode-matched symmetric twin Windmill rosettes (Mode 1: ±0.134, 0.228; Modes 5 & 7: ±0.144, 0.242)
        val millX = if (boardMode == 1) 0.134f else 0.144f
        val millY = if (boardMode == 1) 0.228f else 0.242f
        val millR = if (boardMode == 1) 0.0240f else 0.0255f
        drawWindmillRosette(c, -millX, millY, millR, pal.windmillOuter, pal.windmillInner, pal)
        drawWindmillRosette(c, +millX, millY, millR, pal.windmillOuter, pal.windmillInner, pal)

        // Central Yakumono Sanctuary Graphic matched 1:1 to boardMode (1, 5, or 7)
        when (boardMode) {
            5 -> {
                // HANEMONO_ROULETTE: 6-Sector Precision Roulette Graduation Ring (0.0, 0.254) + Upper V-Gate Protractor Arc (0.0, 0.332)
                drawRouletteGraduationRing(c, 0.0f, 0.254f, pal)
                drawVGateProtractorArc(c, 0.0f, 0.332f, 0.024f, pal)
                drawHaloMicroEmblem(c, 0.0f, 0.176f, "V-ZONE", Color.rgb(255, 224, 104), pal.medalPlateTop, pal.medalRimLight)
                drawHaloMicroEmblem(c, 0.0f, 0.398f, "羽根開放", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)
            }
            7 -> {
                // TRIPLE_KRUUN_TOWER: Dramatic 2-Tier Kruun Tower Sanctuary (1st STAGE 0.296 -> conduit -> FINAL V-STAGE 0.214 -> 一撃 6,000発)
                drawTripleKruunTowerSanctuary(c, pal)
                drawVGateProtractorArc(c, 0.0f, 0.344f, 0.020f, pal)
                drawHaloMicroEmblem(c, 0.0f, 0.402f, "羽根開放", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)
            }
            else -> {
                // HANEMONO_KRUUN (Mode 1): Classic 3-Hole Kruun Velvet Sanctuary Circle at (0.0, 0.258)
                val kcx = wx(0f)
                val kcy = wy(0.258f)
                val kr = wr(0.062f)
                p.style = Paint.Style.FILL
                p.shader = RadialGradient(
                    kcx, kcy, kr,
                    intArrayOf(
                        Color.argb(232, Color.red(pal.medalPlateTop), Color.green(pal.medalPlateTop), Color.blue(pal.medalPlateTop)),
                        Color.argb(215, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot)),
                        Color.argb(95, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.64f, 0.86f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawCircle(kcx, kcy, kr, p)
                p.shader = null

                // Art-Deco concentric brass/gold & jewel accent rings around Kruun sanctuary
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3.6f
                p.color = Color.argb(224, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
                c.drawCircle(kcx, kcy, wr(0.052f), p)
                p.strokeWidth = 1.6f
                p.color = Color.argb(190, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
                c.drawCircle(kcx, kcy, wr(0.046f), p)
                // 4 flush brass sanctuary corner rivets
                drawMountingScrew(c, -0.052f, 0.308f, 3.5f, pal.medalRimLight, pal.medalRimDark, slotted = false)
                drawMountingScrew(c, +0.052f, 0.308f, 3.5f, pal.medalRimLight, pal.medalRimDark, slotted = false)
                drawMountingScrew(c, -0.052f, 0.208f, 3.5f, pal.medalRimLight, pal.medalRimDark, slotted = false)
                drawMountingScrew(c, +0.052f, 0.208f, 3.5f, pal.medalRimLight, pal.medalRimDark, slotted = false)

                // Blazing Ruby V-ZONE Recessed Well right at the front-center V-Hole (0.0, 0.234) + subtle dark pits at (±0.021, 0.270)
                drawPocketHalo(c, 0.0f, 0.234f, 0.020f, Color.rgb(255, 58, 78), Color.rgb(196, 16, 36), pal)
                drawOutPocketDrainRing(c, -0.021f, 0.270f, 0.014f, pal)
                drawOutPocketDrainRing(c, +0.021f, 0.270f, 0.014f, pal)
                drawHaloMicroEmblem(c, 0.0f, 0.178f, "V-ZONE", Color.rgb(255, 224, 104), Color.rgb(72, 12, 16), pal.medalRimLight)
                drawHaloMicroEmblem(c, 0.0f, 0.398f, "羽根開放", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)
            }
        }

        // Twin symmetric 2-Chucker side pocket recessed wells + medallions aligned with C++
        val chuckerX = if (boardMode == 1) 0.126f else 0.132f
        val chuckerY = if (boardMode == 1) 0.134f else 0.128f
        val chuckerBadgeY = chuckerY + 0.028f
        drawPocketHalo(c, -chuckerX, chuckerY, 0.026f, pal.throughInner, pal.throughOuter, pal)
        drawHaloMicroEmblem(c, -chuckerX, chuckerBadgeY, "2チャッカー", pal.throughInner, pal.medalPlateTop, pal.medalRimLight)
        drawPocketHalo(c, +chuckerX, chuckerY, 0.026f, pal.throughInner, pal.throughOuter, pal)
        drawHaloMicroEmblem(c, +chuckerX, chuckerBadgeY, "2チャッカー", pal.throughInner, pal.medalPlateTop, pal.medalRimLight)

        // Central 1-Chucker Heso mounting cradle + recessed well + inlaid START medallion + Out drain
        drawCenterHesoMountingPlate(c, pal)
        drawPocketHalo(c, 0.0f, 0.132f, 0.033f, pal.hesoInner, pal.hesoOuter, pal)
        if (boardMode == 7) {
            // Mode 7 displays the dramatic 一撃 6,000発 plaque right beneath the Final V-Stage Kruun!
            drawGoldTowerOneShotPlaque(c, 0.0f, 0.165f, pal)
        } else {
            drawHaloMicroEmblem(c, 0.0f, 0.163f, "1チャッカー", pal.denchuInner, pal.medalPlateTop, pal.medalRimLight)
        }
        drawOutPocketDrainRing(c, 0.0f, 0.056f, 0.022f, pal)
        drawStartJewelMedallion(c, 0.0f, 0.100f, pal)
    }

    // -------------------------------------------------------------------------
    // MODE-MATCHED PLAYFIELD ARCHITECTURE GRAPHICS (Modes 2, 3, 4, 5, 6, 7)
    // -------------------------------------------------------------------------

    /** Mode 2 (OCEAN_WIDE): Extra-wide sweeping Ocean Stage cradle accent (`x in [-0.080, +0.080]`). */
    private fun drawOceanWideStageCradleAccent(c: Canvas, pal: BoardPalette) {
        val cx = wx(0f)
        val cy = wy(0.194f)
        val rx = wr(0.076f)
        val ry = wr(0.034f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        p.strokeWidth = 3.2f
        p.color = Color.argb(175, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawArc(RectF(cx - rx, cy - ry, cx + rx, cy + ry), 16f, 148f, false, p)
        p.strokeWidth = 1.9f
        p.color = Color.argb(165, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawArc(RectF(cx - rx * 0.80f, cy - ry * 0.78f, cx + rx * 0.80f, cy + ry * 0.78f), 26f, 128f, false, p)
        // Subtle twin scalloped wave pips framing the wide drop throat
        p.strokeWidth = 1.6f
        p.color = Color.argb(150, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        for (dir in floatArrayOf(-1f, 1f)) {
            c.drawArc(RectF(wx(dir * 0.046f) - 18f, wy(0.204f) - 8f, wx(dir * 0.046f) + 18f, wy(0.204f) + 8f), 15f, 150f, false, p)
        }
    }

    /** Mode 3 (CYBER_SLALOM): Subtle geometric cyber diamond circuit traces in the left field. */
    private fun drawCyberDiamondCircuitTraces(c: Canvas, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            strokeCap = Paint.Cap.SQUARE
            color = Color.argb(92, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        }
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(115, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        }
        // Upper Bukkomi cyber diamond outline ((-0.128, 0.448) -> (-0.106, 0.432) -> (-0.128, 0.412) -> (-0.150, 0.432))
        val upperDia = Path().apply {
            moveTo(wx(-0.128f), wy(0.448f))
            lineTo(wx(-0.106f), wy(0.432f))
            lineTo(wx(-0.128f), wy(0.412f))
            lineTo(wx(-0.150f), wy(0.432f))
            close()
        }
        c.drawPath(upperDia, p)
        // Slalom circuit bus routing cleanly between both angled bumpers into Left Mill (-0.144, 0.228)
        val bus = Path().apply {
            moveTo(wx(-0.128f), wy(0.412f))
            lineTo(wx(-0.104f), wy(0.354f))
            lineTo(wx(-0.134f), wy(0.318f))
            lineTo(wx(-0.166f), wy(0.256f))
            lineTo(wx(-0.144f), wy(0.228f))
        }
        p.color = Color.argb(84, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        c.drawPath(bus, p)
        for ((nx, ny) in listOf(-0.128f to 0.448f, -0.104f to 0.354f, -0.134f to 0.318f, -0.166f to 0.256f)) {
            c.drawCircle(wx(nx), wy(ny), 3.6f, nodePaint)
        }
    }

    /** Mode 3 (CYBER_SLALOM): Twin angled slalom caution neon stripes aligned 1:1 with the bumper bars. */
    private fun drawCyberSlalomBumperGraphics(c: Canvas, pal: BoardPalette) {
        val bumpers = listOf(
            Pair(-0.162f to 0.376f, -0.124f to 0.348f),
            Pair(-0.112f to 0.312f, -0.152f to 0.284f)
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((idx, seg) in bumpers.withIndex()) {
            val (ax, ay) = seg.first
            val (bx, by) = seg.second
            val pax = wx(ax); val pay = wy(ay)
            val pbx = wx(bx); val pby = wy(by)
            val cx = (pax + pbx) * 0.5f
            val cy = (pay + pby) * 0.5f
            val len = sqrt((pbx - pax) * (pbx - pax) + (pby - pay) * (pby - pay))
            val angDeg = Math.toDegrees(kotlin.math.atan2((pby - pay).toDouble(), (pbx - pax).toDouble())).toFloat()
            val halfL = len * 0.5f + 10f
            val halfW = 14f

            c.save()
            c.translate(cx, cy)
            c.rotate(angDeg)

            val padRect = RectF(-halfL, -halfW, halfL, halfW)
            // Dark armored backing pad
            p.style = Paint.Style.FILL
            p.color = Color.argb(215, 10, 12, 18)
            c.drawRoundRect(padRect, 7f, 7f, p)

            // Diagonal caution neon hazard stripes clipped inside bumper pad
            c.save()
            val clipP = Path().apply { addRoundRect(padRect, 7f, 7f, Path.Direction.CW) }
            c.clipPath(clipP)
            val stripeColor = if (idx == 0) pal.aimTickColor else pal.aimArcColor
            p.color = Color.argb(168, Color.red(stripeColor), Color.green(stripeColor), Color.blue(stripeColor))
            var sx = -halfL - halfW
            while (sx < halfL + halfW) {
                val tri = Path().apply {
                    moveTo(sx, -halfW)
                    lineTo(sx + 10f, -halfW)
                    lineTo(sx - 2f, halfW)
                    lineTo(sx - 12f, halfW)
                    close()
                }
                c.drawPath(tri, p)
                sx += 22f
            }
            c.restore()

            // Crisp neon bezel frame + outer directional rebound indicator lines
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.4f
            p.color = Color.argb(228, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
            c.drawRoundRect(padRect, 7f, 7f, p)
            p.strokeWidth = 1.6f
            p.color = Color.argb(185, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
            c.drawLine(-halfL * 0.72f, -halfW - 4.5f, halfL * 0.72f, -halfW - 4.5f, p)
            c.restore()
        }
    }

    /** Mode 3 (CYBER_SLALOM): 3rd Central Speed-Diverter Targeting Reticle at exact (-0.044, 0.186). */
    private fun drawCyberDiverterReticle(c: Canvas, xMeters: Float, yMeters: Float, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val r = wr(0.0225f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Recessed dark HUD targeting well
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, r * 1.25f,
            intArrayOf(
                Color.argb(228, 6, 10, 18),
                Color.argb(150, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r * 1.25f, p)
        p.shader = null

        // Outer segmented HUD targeting arcs (4x60 deg brackets)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 2.6f
        p.color = Color.argb(220, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        val outerOval = RectF(cx - r, cy - r, cx + r, cy + r)
        for (k in 0 until 4) {
            c.drawArc(outerOval, k * 90f + 16f, 58f, false, p)
        }

        // Inner high-contrast spin reticle ring + 6-blade speed-diverter index ticks
        p.strokeWidth = 1.6f
        p.color = Color.argb(210, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        c.drawCircle(cx, cy, r * 0.68f, p)
        for (i in 0 until 6) {
            val a = i * (PI / 3.0)
            c.drawLine(
                cx + (cos(a) * r * 0.56f).toFloat(),
                cy + (sin(a) * r * 0.56f).toFloat(),
                cx + (cos(a) * r * 0.88f).toFloat(),
                cy + (sin(a) * r * 0.88f).toFloat(),
                p
            )
        }

        // 4 cardinal cyber crosshair sightlines
        p.strokeWidth = 1.8f
        p.color = Color.argb(205, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        for (k in 0 until 4) {
            val a = k * (PI * 0.5)
            c.drawLine(
                cx + (cos(a) * r * 0.84f).toFloat(),
                cy + (sin(a) * r * 0.84f).toFloat(),
                cx + (cos(a) * r * 1.18f).toFloat(),
                cy + (sin(a) * r * 1.18f).toFloat(),
                p
            )
        }
    }

    /** Mode 3 (CYBER_SLALOM): Angular stealth chevron accent beneath center LCD (replaces curved stage glow). */
    private fun drawCyberSlalomStageAccent(c: Canvas, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.MITER
        }
        val chev = Path().apply {
            moveTo(wx(-0.072f), wy(0.214f))
            lineTo(wx(-0.044f), wy(0.206f))
            lineTo(wx(0.0f), wy(0.194f))
            lineTo(wx(0.044f), wy(0.206f))
            lineTo(wx(0.072f), wy(0.214f))
        }
        p.strokeWidth = 2.8f
        p.color = Color.argb(165, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawPath(chev, p)
        p.strokeWidth = 1.5f
        p.color = Color.argb(155, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        val innerChev = Path().apply {
            moveTo(wx(-0.048f), wy(0.202f))
            lineTo(wx(0.0f), wy(0.188f))
            lineTo(wx(0.048f), wy(0.202f))
        }
        c.drawPath(innerChev, p)
    }

    /** Mode 4 (GOLD_MINIKRUUN): Radiant Golden Mini-Kruun Mandala Halo at (0.0, 0.194) + crisp downward arrow to Heso! */
    private fun drawMiniKruunMandalaHalo(c: Canvas, xMeters: Float, yMeters: Float, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val rHalo = wr(0.039f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Radiant golden sacred mandala backing well centered directly behind the 56 mm Mini-Kruun saucer
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, rHalo * 1.18f,
            intArrayOf(
                Color.argb(232, Color.red(pal.medalPlateTop), Color.green(pal.medalPlateTop), Color.blue(pal.medalPlateTop)),
                Color.argb(198, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot)),
                Color.argb(95, Color.red(pal.stageGlowInner), Color.green(pal.stageGlowInner), Color.blue(pal.stageGlowInner)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.56f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, rHalo * 1.18f, p)
        p.shader = null

        // Concentric 24K golden mandala rings + 12 radiant lotus sunburst petals
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.2f
        p.color = Color.argb(230, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, cy, wr(0.0345f), p)
        p.strokeWidth = 1.8f
        p.color = Color.argb(200, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawCircle(cx, cy, wr(0.0300f), p)

        p.strokeWidth = 1.6f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            val rIn = wr(0.0295f)
            val rOut = if (i % 2 == 0) wr(0.0395f) else wr(0.0365f)
            p.color = if (i % 2 == 0) {
                Color.argb(215, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
            } else {
                Color.argb(175, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
            }
            c.drawLine(
                cx + (cos(a) * rIn).toFloat(),
                cy + (sin(a) * rIn).toFloat(),
                cx + (cos(a) * rOut).toFloat(),
                cy + (sin(a) * rOut).toFloat(),
                p
            )
        }

        // Crisp downward golden-crimson delivery arrow from Mini-Kruun front gate (0.0, 0.178) straight toward Heso!
        val arrowTopY = wy(0.166f)
        val arrowBotY = wy(0.150f)
        val arrowShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.0f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(195, 0, 0, 0)
        }
        val arrowPath = Path().apply {
            moveTo(cx - 12f, arrowTopY)
            lineTo(cx, arrowBotY)
            lineTo(cx + 12f, arrowTopY)
        }
        c.drawPath(arrowPath, arrowShadow)
        p.strokeWidth = 2.8f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = Color.argb(242, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawPath(arrowPath, p)
        p.strokeWidth = 1.5f
        p.color = Color.argb(235, Color.red(pal.hesoInner), Color.green(pal.hesoInner), Color.blue(pal.hesoInner))
        val arrowInner = Path().apply {
            moveTo(cx - 8f, arrowTopY - 6f)
            lineTo(cx, arrowBotY - 6f)
            lineTo(cx + 8f, arrowTopY - 6f)
        }
        c.drawPath(arrowInner, p)
    }

    /** Mode 6 (PINBALL_CHUTE): Electromagnetic Turbo Bumper Starburst Halo at exact (-0.138, 0.268). */
    private fun drawTurboBumperStarburstHalo(c: Canvas, xMeters: Float, yMeters: Float, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val rInner = wr(0.0135f)
        val rOuter = wr(0.0285f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Deep electromagnetic solenoid shockwave halo
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, rOuter * 1.15f,
            intArrayOf(
                Color.argb(238, 6, 12, 14),
                Color.argb(165, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor)),
                Color.argb(58, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.44f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, rOuter * 1.15f, p)
        p.shader = null

        // 12-point electric starburst polygon + concentric solenoid coil rings
        val burstPath = Path()
        val points = 24
        for (i in 0 until points) {
            val a = i * (2.0 * PI / points)
            val rad = if (i % 2 == 0) rOuter else rOuter * 0.68f
            val vx = cx + (cos(a) * rad).toFloat()
            val vy = cy + (sin(a) * rad).toFloat()
            if (i == 0) burstPath.moveTo(vx, vy) else burstPath.lineTo(vx, vy)
        }
        burstPath.close()
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.MITER
        p.strokeWidth = 2.4f
        p.color = Color.argb(228, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawPath(burstPath, p)

        p.strokeWidth = 2.8f
        p.color = Color.argb(235, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, cy, rInner * 1.24f, p)
        p.strokeWidth = 1.6f
        p.color = Color.argb(215, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        c.drawCircle(cx, cy, rInner * 1.56f, p)
    }

    /** Mode 6 (PINBALL_CHUTE): Dual Left + Upper-Left Bypass Warp directional arrow track aligned 1:1 with (-0.116, 0.344)->(-0.107, 0.296). */
    private fun drawPinballBypassWarpArrows(c: Canvas, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val trackPath = Path().apply {
            moveTo(wx(-0.106f), wy(0.352f))
            quadTo(wx(-0.102f), wy(0.320f), wx(-0.098f), wy(0.284f))
        }
        p.strokeWidth = 14f
        p.color = Color.argb(95, 5, 10, 12)
        c.drawPath(trackPath, p)
        p.strokeWidth = 2.2f
        p.color = Color.argb(185, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawPath(trackPath, p)

        // 3 embossed downward bypass warp chevrons channeling right along the bypass chute into Left Warp
        val stations = listOf(
            Triple(-0.105f, 0.342f, 80f),
            Triple(-0.102f, 0.318f, 82f),
            Triple(-0.099f, 0.294f, 84f)
        )
        for ((sx, sy, rotDeg) in stations) {
            c.save()
            c.translate(wx(sx), wy(sy))
            c.rotate(rotDeg)
            val chev = Path().apply {
                moveTo(-6f, -8f)
                lineTo(5f, 0f)
                lineTo(-6f, 8f)
            }
            p.strokeWidth = 4.2f
            p.color = Color.argb(190, 0, 0, 0)
            c.drawPath(chev, p)
            p.strokeWidth = 2.4f
            p.color = Color.argb(235, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
            c.drawPath(chev, p)
            c.restore()
        }
    }

    /** Mode 6 (PINBALL_CHUTE): W-Stage Twin-Ramp (`W字ステージ`) chevron lane graphic synced 1:1 with C++ deck. */
    private fun drawWStageTwinRampChevrons(c: Canvas, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        // Sculpted W-profile glowing lane outline matching (-0.078,0.218)->(-0.044,0.2045)->(-0.024,0.2050)->(-0.011,0.200)
        val wPath = Path().apply {
            moveTo(wx(-0.078f), wy(0.218f))
            lineTo(wx(-0.044f), wy(0.2045f))
            lineTo(wx(-0.024f), wy(0.2050f))
            lineTo(wx(-0.011f), wy(0.200f))
            lineTo(wx(0.0f), wy(0.194f))
            lineTo(wx(0.011f), wy(0.200f))
            lineTo(wx(0.024f), wy(0.2050f))
            lineTo(wx(0.044f), wy(0.2045f))
            lineTo(wx(0.078f), wy(0.218f))
        }
        p.strokeWidth = 5.4f
        p.color = Color.argb(175, 0, 0, 0)
        c.drawPath(wPath, p)
        p.strokeWidth = 2.8f
        p.color = Color.argb(225, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawPath(wPath, p)

        // Secondary twin inward chevron lanes converging from left & right ramps toward the central drop throat
        p.strokeWidth = 2.0f
        p.color = Color.argb(215, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
        for (dir in floatArrayOf(-1f, 1f)) {
            for (k in 0..1) {
                val ax = dir * (0.056f - k * 0.020f)
                val ay = 0.209f - k * 0.0045f
                val cx = wx(ax); val cy = wy(ay)
                val chev = Path().apply {
                    moveTo(cx + dir * 7f, cy - 6f)
                    lineTo(cx - dir * 4f, cy + 2f)
                    lineTo(cx + dir * 5f, cy + 8f)
                }
                c.drawPath(chev, p)
            }
        }
    }

    /** Modes 5 & 7: Precision graduated mechanical protractor arc framing the upper oscillating V-gate blade. */
    private fun drawVGateProtractorArc(c: Canvas, pivotX: Float, pivotY: Float, radiusM: Float, pal: BoardPalette) {
        val cx = wx(pivotX)
        val cy = wy(pivotY)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        // In Android Canvas (+Y down), straight downward is +90 deg; oscillating sweep is 90 ± 42 deg!
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        p.strokeWidth = 4.4f
        p.color = Color.argb(165, 0, 0, 0)
        c.drawArc(oval, 48f, 84f, false, p)

        p.strokeWidth = 2.2f
        p.color = Color.argb(215, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawArc(oval, 48f, 84f, false, p)

        // Graduated 7-tick vernier scale showing left/center/right diverter throw angles
        p.strokeWidth = 1.6f
        for (i in 0..6) {
            val deg = 48.0 + (84.0 * i / 6.0)
            val rad = Math.toRadians(deg)
            val tickIn = if (i == 3) r * 0.74f else r * 0.84f
            p.color = if (i == 3) {
                Color.argb(235, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
            } else {
                Color.argb(195, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
            }
            c.drawLine(
                cx + (cos(rad) * tickIn).toFloat(),
                cy + (sin(rad) * tickIn).toFloat(),
                cx + (cos(rad) * r * 1.08f).toFloat(),
                cy + (sin(rad) * r * 1.08f).toFloat(),
                p
            )
        }
        // Pivot axle collar dot
        p.style = Paint.Style.FILL
        p.color = Color.argb(225, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, cy, 4.2f, p)
    }

    /** Mode 5 (HANEMONO_ROULETTE): 6-Sector Precision Roulette Graduation Ring around exact (0.0, 0.254). */
    private fun drawRouletteGraduationRing(c: Canvas, xMeters: Float, yMeters: Float, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val rWell = wr(0.058f)
        val rDial = wr(0.0485f)
        val rInner = wr(0.0430f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Deep recessed circular turntable well
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, cy, rWell,
            intArrayOf(
                Color.argb(238, Color.red(pal.medalPlateTop), Color.green(pal.medalPlateTop), Color.blue(pal.medalPlateTop)),
                Color.argb(224, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot)),
                Color.argb(105, Color.red(pal.outerSurround), Color.green(pal.outerSurround), Color.blue(pal.outerSurround)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.68f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, rWell, p)
        p.shader = null

        // Concentric outer & inner precision roulette dial bezel rings
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.6f
        p.color = Color.argb(232, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, cy, rDial, p)
        p.strokeWidth = 1.8f
        p.color = Color.argb(205, Color.red(pal.aimArcColor), Color.green(pal.aimArcColor), Color.blue(pal.aimArcColor))
        c.drawCircle(cx, cy, rInner, p)

        // 6 bold 60-degree roulette sector dividers + 36 fine vernier graduation ticks around perimeter
        for (i in 0 until 36) {
            val a = i * (2.0 * PI / 36.0)
            val isSector = i % 6 == 0
            p.strokeWidth = if (isSector) 2.8f else 1.2f
            p.color = if (isSector) {
                Color.argb(232, Color.red(pal.aimTickColor), Color.green(pal.aimTickColor), Color.blue(pal.aimTickColor))
            } else {
                Color.argb(145, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
            }
            val r0 = if (isSector) rInner * 0.86f else rInner
            val r1 = if (isSector) rDial * 1.08f else rDial
            c.drawLine(
                cx + (cos(a) * r0).toFloat(),
                cy + (sin(a) * r0).toFloat(),
                cx + (cos(a) * r1).toFloat(),
                cy + (sin(a) * r1).toFloat(),
                p
            )
        }

        // 4 flush mounting screws flanking the roulette arena corners
        drawMountingScrew(c, -0.053f, 0.302f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.053f, 0.302f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, -0.053f, 0.204f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.053f, 0.204f, 3.4f, pal.medalRimLight, pal.medalRimDark, slotted = false)
    }

    /**
     * Mode 7 (TRIPLE_KRUUN_TOWER): Dramatic 2-Tier Kruun Tower vertical sanctuary graphic:
     * - `1st STAGE` golden halo around Upper Kruun `(0.0, 0.296)` (`R = 0.032 m`)
     * - Golden conduit arrows cascading vertically into Lower Final V-Kruun
     * - `FINAL V-STAGE` crimson-gold halo around Lower Kruun `(0.0, 0.214)` (`R = 0.036 m`)
     */
    private fun drawTripleKruunTowerSanctuary(c: Canvas, pal: BoardPalette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = wx(0f)

        // 1. Stepped Golden Vertical Sanctuary Column backing both Kruun tiers (x in [-0.056, +0.056], y in [0.174, 0.342])
        val towerBounds = RectF(wx(-0.056f), wy(0.342f), wx(0.056f), wy(0.174f))
        val towerPath = Path().apply {
            moveTo(wx(-0.044f), wy(0.340f))
            lineTo(wx(0.044f), wy(0.340f))
            lineTo(wx(0.050f), wy(0.296f))
            lineTo(wx(0.042f), wy(0.256f))
            lineTo(wx(0.056f), wy(0.214f))
            lineTo(wx(0.046f), wy(0.174f))
            lineTo(wx(-0.046f), wy(0.174f))
            lineTo(wx(-0.056f), wy(0.214f))
            lineTo(wx(-0.042f), wy(0.256f))
            lineTo(wx(-0.050f), wy(0.296f))
            close()
        }
        drawBrushedGaugePlate(c, towerPath, towerBounds, pal, rimAlpha = 215)

        // 2. Upper Tier: 1st STAGE Golden Halo around (0.0, 0.296), R = 0.032 m
        val uCy = wy(0.296f)
        val uR = wr(0.0375f)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, uCy, uR * 1.16f,
            intArrayOf(
                Color.argb(235, Color.red(pal.medalPlateTop), Color.green(pal.medalPlateTop), Color.blue(pal.medalPlateTop)),
                Color.argb(185, Color.red(pal.medalPlateBot), Color.green(pal.medalPlateBot), Color.blue(pal.medalPlateBot)),
                Color.argb(85, 255, 208, 62),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.62f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, uCy, uR * 1.16f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.2f
        p.color = Color.argb(235, 255, 214, 72)
        c.drawCircle(cx, uCy, wr(0.0355f), p)
        p.strokeWidth = 1.6f
        p.color = Color.argb(195, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawCircle(cx, uCy, wr(0.0325f), p)
        // 1st STAGE inlaid plaque cleanly above the upper oscillating V-gate at (0.0, 0.362)
        drawHaloMicroEmblem(c, 0.0f, 0.362f, "1st STAGE", Color.rgb(255, 224, 92), pal.medalPlateTop, pal.medalRimLight)

        // 3. Golden Conduit Arrows cascading from Upper Kruun (0.296) -> Lower Final V-Kruun (0.214)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        for (cyM in floatArrayOf(0.264f, 0.256f)) {
            val ay = wy(cyM)
            val arrow = Path().apply {
                moveTo(cx - 14f, ay - 6f)
                lineTo(cx, ay + 6f)
                lineTo(cx + 14f, ay - 6f)
            }
            p.strokeWidth = 4.6f
            p.color = Color.argb(195, 0, 0, 0)
            c.drawPath(arrow, p)
            p.strokeWidth = 2.6f
            p.color = Color.argb(242, 255, 222, 84)
            c.drawPath(arrow, p)
        }

        // 4. Lower Tier: FINAL V-STAGE Crimson-Gold Mandala Halo around (0.0, 0.214), R = 0.036 m
        val lCy = wy(0.214f)
        val lR = wr(0.0435f)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, lCy, lR * 1.15f,
            intArrayOf(
                Color.argb(240, 56, 8, 16),
                Color.argb(215, 28, 4, 9),
                Color.argb(122, 244, 34, 62),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.58f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, lCy, lR * 1.15f, p)
        p.shader = null

        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.8f
        p.color = Color.argb(242, 255, 212, 66)
        c.drawCircle(cx, lCy, wr(0.0405f), p)
        p.strokeWidth = 2.2f
        p.color = Color.argb(228, 248, 38, 66)
        c.drawCircle(cx, lCy, wr(0.0372f), p)

        // 16 radiant crimson-gold sunburst crown ticks around the Final V-Stage saucer
        p.strokeWidth = 1.7f
        for (i in 0 until 16) {
            val a = i * (PI / 8.0)
            p.color = if (i % 2 == 0) Color.argb(228, 255, 224, 92) else Color.argb(205, 246, 36, 66)
            c.drawLine(
                cx + (cos(a) * wr(0.0375f)).toFloat(),
                lCy + (sin(a) * wr(0.0375f)).toFloat(),
                cx + (cos(a) * wr(0.0438f)).toFloat(),
                lCy + (sin(a) * wr(0.0438f)).toFloat(),
                p
            )
        }
        // FINAL V-STAGE emblem seated cleanly on the golden conduit bridge between both Kruuns
        drawHaloMicroEmblem(c, 0.0f, 0.256f, "FINAL V-STAGE", Color.rgb(255, 226, 98), Color.rgb(86, 10, 20), pal.medalRimLight)

        // 4 flush golden corner rivets anchoring the 2-Tier Tower Sanctuary column
        drawMountingScrew(c, -0.048f, 0.322f, 3.3f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.048f, 0.322f, 3.3f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, -0.050f, 0.184f, 3.3f, pal.medalRimLight, pal.medalRimDark, slotted = false)
        drawMountingScrew(c, +0.050f, 0.184f, 3.3f, pal.medalRimLight, pal.medalRimDark, slotted = false)
    }

    /** Mode 7 (TRIPLE_KRUUN_TOWER): Imperial crimson-gold `一撃 6,000発` plaque beneath Final V-Stage! */
    private fun drawGoldTowerOneShotPlaque(c: Canvas, xMeters: Float, yMeters: Float, pal: BoardPalette) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val label = "一撃 6,000発"
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 15.5f
            letterSpacing = 0.05f
        }
        val halfW = tp.measureText(label) * 0.5f + 16f
        val halfH = 12.2f
        val rect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Cast drop shadow
        p.style = Paint.Style.FILL
        p.color = Color.argb(200, 0, 0, 0)
        c.drawRoundRect(RectF(rect.left, rect.top + 2.5f, rect.right, rect.bottom + 3f), halfH, halfH, p)

        // Imperial ruby lacquer fill
        p.shader = LinearGradient(
            cx, rect.top, cx, rect.bottom,
            intArrayOf(Color.rgb(124, 14, 28), Color.rgb(52, 6, 12)),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawRoundRect(rect, halfH, halfH, p)
        p.shader = null

        // Double 24K molten-gold chamfered bezel rim
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.6f
        p.color = Color.rgb(255, 218, 78)
        c.drawRoundRect(rect, halfH, halfH, p)
        p.strokeWidth = 1.0f
        p.color = Color.argb(190, Color.red(pal.medalRimLight), Color.green(pal.medalRimLight), Color.blue(pal.medalRimLight))
        c.drawRoundRect(RectF(rect.left + 3f, rect.top + 3f, rect.right - 3f, rect.bottom - 3f), halfH - 3f, halfH - 3f, p)

        val baseline = cy - (tp.descent() + tp.ascent()) * 0.5f
        tp.color = Color.argb(210, 12, 2, 4)
        c.drawText(label, cx, baseline + 1.4f, tp)
        tp.color = Color.rgb(255, 240, 168)
        c.drawText(label, cx, baseline, tp)
    }

    /**
     * Theme 6: e 覇王・紅蓮拳伝 BATTLE — Subtle volcanic fissures & golden star constellation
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

        // Subtle golden star constellation sweeping across upper-left & lower arena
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
     * Theme 7: P 怪盗ファントム・トリガー GOLD — Subtle Monte-Carlo Safe-Dial Rings & Emerald Laser Crosshair
     * strictly at alpha <= 32 over deep midnight casino emerald velvet!
     */
    private fun drawPhantomVaultBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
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
     * Theme 8: e 戦国・覇刀乱舞 斬 — Subtle Gold-Leaf Makie Seigaiha Waves, Katana Slash Arcs & Sakura Petals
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

    /**
     * Theme 14: e V-ZONE プリズム・オーロラ ∞ — Concentric prism refraction rings & aurora rays
     * strictly at alpha <= 32 over deep iridescent prism indigo!
     */
    private fun drawPrismAuroraBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric prism refraction rings (magenta / cyan / violet alpha <= 30)
        p.color = Color.argb(30, 54, 245, 255)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(28, 255, 72, 206)
        p.strokeWidth = 1.9f
        c.drawCircle(cx, cy, r * 0.72f, p)
        p.color = Color.argb(24, 178, 122, 255)
        p.strokeWidth = 1.6f
        c.drawCircle(cx, cy, r * 0.56f, p)

        // 8-point prism refraction aurora rays + octagonal crystal facet grid
        for (i in 0 until 16) {
            val a = i * (PI / 8.0)
            p.color = when (i % 3) {
                0 -> Color.argb(26, 54, 245, 255)
                1 -> Color.argb(24, 255, 72, 206)
                else -> Color.argb(22, 255, 218, 96)
            }
            p.strokeWidth = if (i % 2 == 0) 2.1f else 1.3f
            c.drawLine(
                cx + (cos(a) * r * 0.36f).toFloat(),
                cy + (sin(a) * r * 0.36f).toFloat(),
                cx + (cos(a) * r * 0.88f).toFloat(),
                cy + (sin(a) * r * 0.88f).toFloat(),
                p
            )
        }
        p.color = Color.argb(24, 232, 244, 255)
        p.strokeWidth = 1.5f
        val oct = Path()
        for (k in 0 until 8) {
            val a = Math.toRadians(k * 45.0 + 22.5)
            val vx = cx + (cos(a) * r * 0.72f).toFloat()
            val vy = cy + (sin(a) * r * 0.72f).toFloat()
            if (k == 0) oct.moveTo(vx, vy) else oct.lineTo(vx, vy)
        }
        oct.close()
        c.drawPath(oct, p)
    }

    /**
     * Theme 15: P 深淵海皇・アビスタイド Ω — Bioluminescent sonar pulse rings & geometric trident fins
     * strictly at alpha <= 32 over deep-sea trench navy!
     */
    private fun drawAbyssalTideBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        // Concentric deep-sea sonar pulse rings (alpha <= 30)
        p.color = Color.argb(30, 0, 229, 184)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.88f, p)
        p.color = Color.argb(26, 255, 140, 36)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.72f, p)
        p.color = Color.argb(24, 36, 224, 255)
        p.strokeWidth = 1.6f
        c.drawCircle(cx, cy, r * 0.56f, p)

        // Geometric trident hydro-fin arcs flanking left & right hemispheres
        for (dir in floatArrayOf(-1f, 1f)) {
            for (k in 0..2) {
                val rFin = r * (0.58f + k * 0.13f)
                p.color = if (k % 2 == 0) Color.argb(28, 0, 229, 184) else Color.argb(24, 255, 140, 36)
                p.strokeWidth = 2.0f
                val arcRect = RectF(cx - rFin, cy - rFin, cx + rFin, cy + rFin)
                val startDeg = if (dir < 0f) 140f else -40f
                c.drawArc(arcRect, startDeg, 80f, false, p)
            }
        }
        // Subtle 12-tick sonar bearing marks
        p.color = Color.argb(26, 0, 229, 184)
        p.strokeWidth = 1.6f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            c.drawLine(
                cx + (cos(a) * r * 0.82f).toFloat(),
                cy + (sin(a) * r * 0.82f).toFloat(),
                cx + (cos(a) * r * 0.90f).toFloat(),
                cy + (sin(a) * r * 0.90f).toFloat(),
                p
            )
        }
    }

    /**
     * Theme 16: e 天照・ソーラーエンペラー 777 — Warm obsidian-crimson & 24K sunburst gold geometric rays,
     * ancient celestial concentric rings, and radiant sun medallions (strictly alpha <= 34 for pin contrast!).
     */
    private fun drawSolarEmperorBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        // Ancient celestial concentric rings in 24K solar gold & warm shrine crimson
        p.color = Color.argb(32, 255, 214, 68)
        p.strokeWidth = 2.6f
        c.drawCircle(cx, cy, r * 0.89f, p)
        p.color = Color.argb(26, 255, 86, 40)
        p.strokeWidth = 1.9f
        c.drawCircle(cx, cy, r * 0.77f, p)
        p.color = Color.argb(28, 255, 224, 96)
        p.strokeWidth = 1.7f
        c.drawCircle(cx, cy, r * 0.63f, p)
        p.color = Color.argb(22, 255, 240, 184)
        p.strokeWidth = 1.4f
        c.drawCircle(cx, cy, r * 0.49f, p)

        // 24 alternating 24K sunburst gold geometric rays radiating cleanly from the center
        for (i in 0 until 24) {
            val a = i * (PI / 12.0)
            val isMajor = i % 2 == 0
            p.color = if (isMajor) Color.argb(30, 255, 216, 72) else Color.argb(22, 255, 112, 42)
            p.strokeWidth = if (isMajor) 2.2f else 1.3f
            val rIn = if (isMajor) r * 0.34f else r * 0.48f
            val rOut = if (isMajor) r * 0.91f else r * 0.85f
            c.drawLine(
                cx + (cos(a) * rIn).toFloat(),
                cy + (sin(a) * rIn).toFloat(),
                cx + (cos(a) * rOut).toFloat(),
                cy + (sin(a) * rOut).toFloat(),
                p
            )
        }

        // 24 engraved celestial ring graduation ticks between r*0.77 and r*0.89
        p.color = Color.argb(28, 255, 232, 124)
        p.strokeWidth = 1.6f
        for (i in 0 until 24) {
            val a = (i + 0.5) * (PI / 12.0)
            c.drawLine(
                cx + (cos(a) * r * 0.79f).toFloat(),
                cy + (sin(a) * r * 0.79f).toFloat(),
                cx + (cos(a) * r * 0.87f).toFloat(),
                cy + (sin(a) * r * 0.87f).toFloat(),
                p
            )
        }

        // 4 radiant celestial sun medallions anchored at the diagonal compass quadrants
        val medalOrbit = r * 0.70f
        val medalR = wr(0.020f)
        for (k in 0 until 4) {
            val a = Math.toRadians(k * 90.0 + 45.0)
            val mx = cx + (cos(a) * medalOrbit).toFloat()
            val my = cy + (sin(a) * medalOrbit).toFloat()
            p.color = Color.argb(32, 255, 218, 76)
            p.strokeWidth = 2.0f
            c.drawCircle(mx, my, medalR, p)
            p.color = Color.argb(26, 255, 92, 42)
            p.strokeWidth = 1.5f
            c.drawCircle(mx, my, medalR * 0.56f, p)
            // 8 miniature radiant sun-flares around each medallion
            p.color = Color.argb(28, 255, 224, 96)
            p.strokeWidth = 1.4f
            for (s in 0 until 8) {
                val sa = s * (PI / 4.0)
                c.drawLine(
                    mx + (cos(sa) * medalR * 1.06f).toFloat(),
                    my + (sin(sa) * medalR * 1.06f).toFloat(),
                    mx + (cos(sa) * medalR * 1.48f).toFloat(),
                    my + (sin(sa) * medalR * 1.48f).toFloat(),
                    p
                )
            }
        }
    }

    /**
     * Theme 17: P 羽根モノ・サイバークルーン NEO — Brushed dark titanium slate with neon-lime &
     * hot-magenta precision circuit traces, hexagonal reactor gridlines, and Kruun-aligned radial markers
     * (strictly alpha <= 34 so brass pins & chrome steel balls pop with razor clarity!).
     */
    private fun drawCyberKruunBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        // 1. Hexagonal reactor gridlines across the brushed dark titanium slate portal
        val hexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.45f
            color = Color.argb(24, 152, 255, 36)
        }
        val hexR = 36f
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
                if (distSq <= (r + hexR) * (r + hexR)) {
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

        // 2. Symmetric neon-lime & hot-magenta 45°-routed precision circuit traces + terminal nodes
        val limeCircuit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.3f
            strokeCap = Paint.Cap.SQUARE
            color = Color.argb(32, 152, 255, 36)
        }
        val magentaCircuit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.1f
            strokeCap = Paint.Cap.SQUARE
            color = Color.argb(30, 255, 42, 174)
        }
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        for (side in floatArrayOf(-1f, 1f)) {
            val upperTrace = Path().apply {
                moveTo(wx(side * 0.184f), wy(0.368f))
                lineTo(wx(side * 0.150f), wy(0.334f))
                lineTo(wx(side * 0.150f), wy(0.258f))
                lineTo(wx(side * 0.118f), wy(0.226f))
            }
            c.drawPath(upperTrace, limeCircuit)
            nodePaint.color = Color.argb(34, 152, 255, 36)
            c.drawCircle(wx(side * 0.118f), wy(0.226f), 5.2f, nodePaint)

            val lowerTrace = Path().apply {
                moveTo(wx(side * 0.178f), wy(0.182f))
                lineTo(wx(side * 0.146f), wy(0.150f))
                lineTo(wx(side * 0.088f), wy(0.150f))
                lineTo(wx(side * 0.064f), wy(0.126f))
            }
            c.drawPath(lowerTrace, magentaCircuit)
            nodePaint.color = Color.argb(34, 255, 42, 174)
            c.drawCircle(wx(side * 0.064f), wy(0.126f), 5.0f, nodePaint)

            val crownTrace = Path().apply {
                moveTo(wx(side * 0.128f), wy(0.436f))
                lineTo(wx(side * 0.096f), wy(0.404f))
                lineTo(wx(side * 0.052f), wy(0.404f))
            }
            c.drawPath(crownTrace, limeCircuit)
            nodePaint.color = Color.argb(34, 152, 255, 36)
            c.drawCircle(wx(side * 0.052f), wy(0.404f), 4.6f, nodePaint)
        }

        // 3. Sleek Kruun-aligned radial reactor markers centered directly on the 3-Hole Kruun (0.0, 0.258)
        val kcx = wx(0f)
        val kcy = wy(0.258f)
        val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        markerPaint.color = Color.argb(30, 152, 255, 36)
        markerPaint.strokeWidth = 2.2f
        c.drawCircle(kcx, kcy, r * 0.84f, markerPaint)
        markerPaint.color = Color.argb(26, 255, 42, 174)
        markerPaint.strokeWidth = 1.7f
        c.drawCircle(kcx, kcy, r * 0.68f, markerPaint)

        // 3 Kruun-hole aligned 120° radial alignment vectors (front V-hole at +90° screen down + upper twin holes)
        for (k in 0 until 3) {
            val a = Math.toRadians(90.0 + k * 120.0)
            markerPaint.color = if (k == 0) Color.argb(32, 255, 42, 174) else Color.argb(28, 152, 255, 36)
            markerPaint.strokeWidth = 2.2f
            c.drawLine(
                kcx + (cos(a) * wr(0.068f)).toFloat(),
                kcy + (sin(a) * wr(0.068f)).toFloat(),
                kcx + (cos(a) * r * 0.84f).toFloat(),
                kcy + (sin(a) * r * 0.84f).toFloat(),
                markerPaint
            )
        }
        // 12 precision cyber azimuth tick marks around outer reactor ring
        markerPaint.color = Color.argb(26, 206, 224, 240)
        markerPaint.strokeWidth = 1.5f
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            c.drawLine(
                kcx + (cos(a) * r * 0.78f).toFloat(),
                kcy + (sin(a) * r * 0.78f).toFloat(),
                kcx + (cos(a) * r * 0.86f).toFloat(),
                kcy + (sin(a) * r * 0.86f).toFloat(),
                markerPaint
            )
        }
    }

    /**
     * Theme 18: e 星海神・コスモレヴィアタン Ω — Deep cosmic obsidian-sapphire lacquer with faint
     * platinum star-chart orbital filigree, tilted planetary ellipses, and 12-star constellation chords
     * (strictly alpha <= 34 so brass pins & chrome steel balls pop cleanly!).
     */
    private fun drawCosmicLeviathanBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        // Concentric celestial star-chart orbital latitude rings
        p.color = Color.argb(32, 218, 234, 255)
        p.strokeWidth = 2.4f
        c.drawCircle(cx, cy, r * 0.89f, p)
        p.color = Color.argb(28, 36, 236, 255)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.75f, p)
        p.color = Color.argb(24, 206, 226, 255)
        p.strokeWidth = 1.5f
        c.drawCircle(cx, cy, r * 0.60f, p)
        p.color = Color.argb(22, 118, 102, 255)
        p.strokeWidth = 1.4f
        c.drawCircle(cx, cy, r * 0.45f, p)

        // Twin tilted platinum & cyan-aurora planetary orbit ellipses
        for (tilt in floatArrayOf(-28f, 28f)) {
            c.save()
            c.translate(cx, cy)
            c.rotate(tilt)
            p.color = if (tilt < 0f) Color.argb(26, 220, 236, 255) else Color.argb(26, 42, 238, 255)
            p.strokeWidth = 1.8f
            c.drawOval(RectF(-r * 0.88f, -r * 0.40f, r * 0.88f, r * 0.40f), p)
            c.restore()
        }

        // 24 celestial degree ticks between r*0.82 and r*0.89
        p.color = Color.argb(28, 214, 232, 255)
        p.strokeWidth = 1.5f
        for (i in 0 until 24) {
            val a = i * (PI / 12.0)
            val rIn = if (i % 2 == 0) r * 0.81f else r * 0.84f
            c.drawLine(
                cx + (cos(a) * rIn).toFloat(),
                cy + (sin(a) * rIn).toFloat(),
                cx + (cos(a) * r * 0.89f).toFloat(),
                cy + (sin(a) * r * 0.89f).toFloat(),
                p
            )
        }

        // 12-star constellation ring linked by faint platinum chords + micro star pips
        val starRingR = r * 0.75f
        val chordPath = Path()
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            val sx = cx + (cos(a) * starRingR).toFloat()
            val sy = cy + (sin(a) * starRingR).toFloat()
            if (i == 0) chordPath.moveTo(sx, sy) else chordPath.lineTo(sx, sy)
        }
        chordPath.close()
        p.color = Color.argb(22, 212, 230, 255)
        p.strokeWidth = 1.4f
        c.drawPath(chordPath, p)

        val starFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (i in 0 until 12) {
            val a = i * (PI / 6.0)
            val sx = cx + (cos(a) * starRingR).toFloat()
            val sy = cy + (sin(a) * starRingR).toFloat()
            starFill.color = if (i % 2 == 0) Color.argb(34, 232, 246, 255) else Color.argb(32, 48, 240, 255)
            c.drawCircle(sx, sy, if (i % 2 == 0) 5.2f else 3.8f, starFill)
            p.color = Color.argb(26, 224, 242, 255)
            p.strokeWidth = 1.2f
            val cross = if (i % 2 == 0) 11f else 7.5f
            c.drawLine(sx - cross, sy, sx + cross, sy, p)
            c.drawLine(sx, sy - cross, sx, sy + cross, p)
        }
    }

    /**
     * Theme 19: P 紅玉カジノ・ミッドナイト・ルーレット 777 — Deep burgundy-black velvet lacquer with
     * faint art-deco roulette sector geometry, radial champagne-gold frets, and subtle emerald pocket pips
     * (strictly alpha <= 34 so brass pins & chrome steel balls pop cleanly!).
     */
    private fun drawMidnightJazzCasinoBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        // Concentric VIP roulette wheel brass-champagne & emerald velvet rings
        p.color = Color.argb(32, 255, 220, 112)
        p.strokeWidth = 2.5f
        c.drawCircle(cx, cy, r * 0.89f, p)
        p.color = Color.argb(26, 38, 228, 142)
        p.strokeWidth = 1.8f
        c.drawCircle(cx, cy, r * 0.77f, p)
        p.color = Color.argb(28, 255, 214, 102)
        p.strokeWidth = 1.7f
        c.drawCircle(cx, cy, r * 0.63f, p)
        p.color = Color.argb(22, 240, 56, 86)
        p.strokeWidth = 1.4f
        c.drawCircle(cx, cy, r * 0.48f, p)

        // 18 radial roulette sector divider frets between r*0.63 and r*0.89
        val fretCount = 18
        for (i in 0 until fretCount) {
            val a = i * (2.0 * PI / fretCount)
            p.color = if (i % 3 == 0) Color.argb(30, 255, 222, 114) else Color.argb(22, 255, 206, 98)
            p.strokeWidth = if (i % 3 == 0) 2.1f else 1.4f
            c.drawLine(
                cx + (cos(a) * r * 0.63f).toFloat(),
                cy + (sin(a) * r * 0.63f).toFloat(),
                cx + (cos(a) * r * 0.89f).toFloat(),
                cy + (sin(a) * r * 0.89f).toFloat(),
                p
            )
        }

        // Subtle alternating art-deco diamond roulette pocket inlays around mid-track (r*0.70)
        val pipOrbit = r * 0.70f
        for (i in 0 until fretCount) {
            val a = (i + 0.5) * (2.0 * PI / fretCount)
            val px = cx + (cos(a) * pipOrbit).toFloat()
            val py = cy + (sin(a) * pipOrbit).toFloat()
            p.color = when {
                i % 3 == 0 -> Color.argb(30, 38, 232, 144)
                i % 2 == 1 -> Color.argb(28, 255, 220, 112)
                else -> Color.argb(26, 244, 58, 88)
            }
            p.strokeWidth = 1.5f
            val dPath = Path().apply {
                moveTo(px, py - 7.5f)
                lineTo(px + 6.0f, py)
                lineTo(px, py + 7.5f)
                lineTo(px - 6.0f, py)
                close()
            }
            c.drawPath(dPath, p)
        }

        // 8 art-deco scalloped fan arches around the outer velvet track
        p.color = Color.argb(24, 255, 218, 108)
        p.strokeWidth = 1.8f
        val fanOrbit = r * 0.83f
        val fanR = wr(0.036f)
        for (k in 0 until 8) {
            val a = k * (PI / 4.0)
            val fx = cx + (cos(a) * fanOrbit).toFloat()
            val fy = cy + (sin(a) * fanOrbit).toFloat()
            val deg = Math.toDegrees(a).toFloat()
            c.drawArc(RectF(fx - fanR, fy - fanR, fx + fanR, fy + fanR), deg + 115f, 130f, false, p)
        }
    }

    /**
     * Theme 20: CHRONOS_OVERDRIVE — Deep titanium-obsidian lacquer with faint Electric Emerald #28F5B8
     * and 24K chrono-gold interlocking clockwork gear rings, 60 meridian ticks, and crossed celestial
     * horological compass axes (strictly alpha <= 34 so brass nails & chrome balls pop cleanly!).
     */
    private fun drawChronosOverdriveBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        // Concentric chronometer chapter rings & clockwork gear rims
        p.color = Color.argb(32, 40, 245, 184)
        p.strokeWidth = 2.5f
        c.drawCircle(cx, cy, r * 0.89f, p)
        p.color = Color.argb(28, 255, 212, 74)
        p.strokeWidth = 1.9f
        c.drawCircle(cx, cy, r * 0.77f, p)
        p.color = Color.argb(24, 40, 245, 184)
        p.strokeWidth = 1.6f
        c.drawCircle(cx, cy, r * 0.62f, p)
        p.color = Color.argb(22, 210, 232, 228)
        p.strokeWidth = 1.4f
        c.drawCircle(cx, cy, r * 0.48f, p)

        // 60 fine meridian ticks + 12 bold Roman-hour radial gear teeth between r*0.77 and r*0.89
        for (i in 0 until 60) {
            val a = i * (2.0 * PI / 60.0)
            val isHour = i % 5 == 0
            p.strokeWidth = if (isHour) 2.4f else 1.1f
            p.color = if (isHour) {
                Color.argb(32, 255, 216, 78)
            } else {
                Color.argb(22, 40, 245, 184)
            }
            val r0 = if (isHour) r * 0.77f else r * 0.835f
            val r1 = if (isHour) r * 0.915f else r * 0.885f
            c.drawLine(
                cx + (cos(a) * r0).toFloat(),
                cy + (sin(a) * r0).toFloat(),
                cx + (cos(a) * r1).toFloat(),
                cy + (sin(a) * r1).toFloat(),
                p
            )
        }

        // Twin off-center meshed escapement gear rings on upper-left & lower-left quadrants
        for ((gx, gy, gr) in listOf(
            Triple(-0.125f, 0.355f, 0.044f),
            Triple(-0.118f, 0.165f, 0.036f),
            Triple(0.118f, 0.365f, 0.040f)
        )) {
            val px = wx(gx); val py = wy(gy); val pr = wr(gr)
            p.color = Color.argb(24, 40, 245, 184)
            p.strokeWidth = 1.6f
            c.drawCircle(px, py, pr, p)
            c.drawCircle(px, py, pr * 0.62f, p)
            p.color = Color.argb(22, 255, 212, 74)
            p.strokeWidth = 1.4f
            for (t in 0 until 12) {
                val a = t * (PI / 6.0)
                c.drawLine(
                    px + (cos(a) * pr * 0.96f).toFloat(),
                    py + (sin(a) * pr * 0.96f).toFloat(),
                    px + (cos(a) * pr * 1.14f).toFloat(),
                    py + (sin(a) * pr * 1.14f).toFloat(),
                    p
                )
            }
        }

        // Subtle meridian cross-axis sightlines
        p.color = Color.argb(20, 214, 238, 232)
        p.strokeWidth = 1.4f
        c.drawLine(cx - r * 0.88f, cy, cx + r * 0.88f, cy, p)
        c.drawLine(cx, cy - r * 0.88f, cx, cy + r * 0.88f, p)
    }

    /**
     * Theme 21: GOLD_TOWER_DESTINY — Pitch onyx-burgundy lacquer with faint 24K molten temple gold
     * and imperial ruby stepped sanctuary chevron filigree, concentric altar halos, and diamond seals
     * (strictly alpha <= 34 so brass pins & chrome balls pop cleanly!).
     */
    private fun drawGoldTowerDestinyBackdrop(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        // Concentric temple sanctum rings in 24K molten gold & imperial ruby
        p.color = Color.argb(32, 255, 208, 58)
        p.strokeWidth = 2.6f
        c.drawCircle(cx, cy, r * 0.89f, p)
        p.color = Color.argb(26, 238, 28, 56)
        p.strokeWidth = 1.9f
        c.drawCircle(cx, cy, r * 0.77f, p)
        p.color = Color.argb(28, 255, 218, 86)
        p.strokeWidth = 1.6f
        c.drawCircle(cx, cy, r * 0.64f, p)

        // Stepped sanctuary pyramid chevron filigree ascending symmetrically up the board
        for (tier in 0 until 6) {
            val baseY = cy + r * (0.58f - tier * 0.22f)
            val halfSpan = r * (0.78f - tier * 0.08f)
            val rise = r * 0.20f
            val chevron = Path().apply {
                moveTo(cx - halfSpan, baseY)
                lineTo(cx - halfSpan * 0.56f, baseY - rise * 0.44f)
                lineTo(cx - halfSpan * 0.42f, baseY - rise * 0.44f)
                lineTo(cx, baseY - rise)
                lineTo(cx + halfSpan * 0.42f, baseY - rise * 0.44f)
                lineTo(cx + halfSpan * 0.56f, baseY - rise * 0.44f)
                lineTo(cx + halfSpan, baseY)
            }
            p.color = if (tier % 2 == 0) {
                Color.argb(28, 255, 212, 64)
            } else {
                Color.argb(24, 240, 32, 58)
            }
            p.strokeWidth = if (tier % 2 == 0) 2.0f else 1.5f
            c.drawPath(chevron, p)
        }

        // 16 subtle outer sanctuary diamond seals around the perimeter ring
        val sealOrbit = r * 0.83f
        for (i in 0 until 16) {
            val a = i * (PI / 8.0)
            val sx = cx + (cos(a) * sealOrbit).toFloat()
            val sy = cy + (sin(a) * sealOrbit).toFloat()
            p.color = if (i % 2 == 0) Color.argb(30, 255, 216, 74) else Color.argb(26, 242, 34, 62)
            p.strokeWidth = 1.5f
            val dPath = Path().apply {
                moveTo(sx, sy - 8.5f)
                lineTo(sx + 6.5f, sy)
                lineTo(sx, sy + 8.5f)
                lineTo(sx - 6.5f, sy)
                close()
            }
            c.drawPath(dPath, p)
        }
    }
}
