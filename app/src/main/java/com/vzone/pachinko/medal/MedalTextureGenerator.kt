package com.vzone.pachinko.medal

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
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Bundled PBR texture triplet (sRGB albedo + linear tangent-space normal + linear roughness)
 * for photoreal metallic medals and brushed stainless arcade surfaces.
 */
data class MedalTextureSet(
    val albedo: Texture,
    val normalMap: Texture,
    val roughnessMap: Texture
) {
    fun destroy(engine: Engine) {
        engine.destroyTexture(albedo)
        engine.destroyTexture(normalMap)
        engine.destroyTexture(roughnessMap)
    }
}

/**
 * Procedural 512×512 / 1024×512 PBR texture generator for VZone's original arcade medal pusher.
 *
 * - Silver & Gold-10 embossed arcade medals with Sobel tangent-space normal maps, milled denticles,
 *   satin brushed metallic grain, crevice patina, and worn circulation micro-scratches.
 * - Tileable horizontal hairline brushed 304 stainless steel maps (`roughness ~ 0.24..0.38`) with
 *   subtle directional normal streaks for the reciprocating pusher sled, lower deck, and front apron.
 * - 1024×512 original VZone Japanese game-center backboard fascia (`V-ZONE MEDAL`, metallic `JACKPOT`,
 *   blue starry medal-wheel backdrop, glowing `START` checker frame, `メダル` badges — 100% original IP).
 */
object MedalTextureGenerator {

    private const val MEDAL_TEX_SIZE = 512
    private const val STEEL_TEX_SIZE = 512
    private const val BACKBOARD_W = 1024
    private const val BACKBOARD_H = 512

    // -------------------------------------------------------------------------
    // 1. Silver Embossed V-Star Arcade Medal (512x512 Albedo + Normal + Roughness)
    // -------------------------------------------------------------------------

    fun createSilverMedalTextures(engine: Engine): MedalTextureSet {
        val size = MEDAL_TEX_SIZE
        val height = buildSilverMedalHeightfield(size)
        val scratchMask = rasterizeMedalScratches(size, seed = 0x51A7E201L, count = 78)
        applyScratchesToHeight(height, scratchMask, depth = 0.065f)

        val albedoPixels = IntArray(size * size)
        val roughPixels = IntArray(size * size)
        val invHalf = 2f / size

        for (y in 0 until size) {
            val ny = (y + 0.5f) * invHalf - 1f
            val rowOff = y * size
            for (x in 0 until size) {
                val nx = (x + 0.5f) * invHalf - 1f
                val idx = rowOff + x
                val r = sqrt(nx * nx + ny * ny)
                val ang = atan2(ny.toDouble(), nx.toDouble()).toFloat()
                val h = height[idx]
                val sc = scratchMask[idx]

                // Subtle circular brushed satin grain + fine radial turning marks
                val radialGrain = sin(r * 240f + hashFloat(x, y, 11) * 1.4f) * 0.5f +
                    sin(ang * 36f + r * 45f) * 0.25f
                val fineNoise = (hashFloat(x, y, 29) - 0.5f) * 0.055f

                // Sharp slope-based engraved outline darkening (makes minted relief pop like DSLR macro!)
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(size - 1)
                val ym = (y - 1).coerceAtLeast(0)
                val yp = (y + 1).coerceAtMost(size - 1)
                val slope = abs(height[rowOff + xp] - height[rowOff + xm]) +
                    abs(height[yp * size + x] - height[ym * size + x])
                val engravedLineAo = 1f - (slope * 1.15f).coerceIn(0f, 0.28f)

                // Realistic satin nickel-silver faces with subtle metallic stamped relief (never black ink!)
                val crest = smoothstep(0.32f, 0.84f, h)
                val creviceAo = (0.76f + 0.24f * smoothstep(0.08f, 0.42f, h)) * engravedLineAo
                // Outer rim margin (sampled by milled side band!) gets crisp milled steel layer contrast
                val outerEdgeContrast = if (r > 0.958f) {
                    0.50f + 0.34f * smoothstep(-0.3f, 0.5f, cos(ang * 96f))
                } else {
                    1f - 0.07f * smoothstep(0.76f, 0.952f, r) * (1f - crest)
                }

                val lum = (0.815f + 0.105f * crest + radialGrain * 0.024f + fineNoise + sc * 0.080f) *
                    creviceAo * outerEdgeContrast
                // Authentic Japanese cupronickel satin silver (cool pewter-silver metal, crisp stamped relief!)
                val cr = clampByte((lum * 0.984f) * 255f)
                val cg = clampByte((lum * 0.994f) * 255f)
                val cb = clampByte((lum * 1.012f) * 255f)
                albedoPixels[idx] = packArgb(255, cr, cg, cb)

                // Calibrated satin coin roughness ~ 0.24..0.38 (burnished flats metallic, engraved grooves satin)
                val rough = (0.335f - 0.085f * crest + slope * 0.24f + radialGrain * 0.015f + fineNoise * 0.24f - sc * 0.065f)
                    .coerceIn(0.22f, 0.42f)
                val rb = clampByte(rough * 255f)
                roughPixels[idx] = packArgb(255, rb, rb, rb)
            }
        }

        val normalPixels = heightfieldToSobelNormalPixels(height, size, size, strength = 3.15f, tileable = false)
        return uploadTextureSet(engine, size, size, albedoPixels, normalPixels, roughPixels)
    }

    // -------------------------------------------------------------------------
    // 2. Gold "10" Embossed Arcade Medal (512x512 Albedo + Normal + Roughness)
    // -------------------------------------------------------------------------

    fun createGold10MedalTextures(engine: Engine): MedalTextureSet {
        val size = MEDAL_TEX_SIZE
        val height = buildGold10MedalHeightfield(size)
        val scratchMask = rasterizeMedalScratches(size, seed = 0x601D1042L, count = 66)
        applyScratchesToHeight(height, scratchMask, depth = 0.055f)

        val albedoPixels = IntArray(size * size)
        val roughPixels = IntArray(size * size)
        val invHalf = 2f / size

        for (y in 0 until size) {
            val ny = (y + 0.5f) * invHalf - 1f
            val rowOff = y * size
            for (x in 0 until size) {
                val nx = (x + 0.5f) * invHalf - 1f
                val idx = rowOff + x
                val r = sqrt(nx * nx + ny * ny)
                val h = height[idx]
                val sc = scratchMask[idx]

                val radialGrain = sin(r * 220f + hashFloat(x, y, 47) * 1.2f) * 0.5f
                val fineNoise = (hashFloat(x, y, 73) - 0.5f) * 0.055f
                val xm = (x - 1).coerceAtLeast(0)
                val xp = (x + 1).coerceAtMost(size - 1)
                val ym = (y - 1).coerceAtLeast(0)
                val yp = (y + 1).coerceAtMost(size - 1)
                val slope = abs(height[rowOff + xp] - height[rowOff + xm]) +
                    abs(height[yp * size + x] - height[ym * size + x])
                val engravedLineAo = 1f - (slope * 1.35f).coerceIn(0f, 0.32f)
                val crest = smoothstep(0.32f, 0.86f, h)
                val creviceAo = (0.72f + 0.28f * smoothstep(0.05f, 0.44f, h)) * engravedLineAo

                // Warm bright 24K satin arcade gold: gleaming burnished crests, rich bronze engraved crevices
                val baseR = (0.94f + 0.06f * crest + radialGrain * 0.018f + fineNoise + sc * 0.05f) * creviceAo
                val baseG = (0.74f + 0.12f * crest + radialGrain * 0.016f + fineNoise * 0.8f + sc * 0.05f) * creviceAo
                val baseB = (0.26f + 0.10f * crest + radialGrain * 0.010f + sc * 0.04f) * creviceAo
                albedoPixels[idx] = packArgb(
                    255,
                    clampByte(baseR * 255f),
                    clampByte(baseG * 255f),
                    clampByte(baseB * 255f)
                )

                // Satin gold roughness ~ 0.20..0.36
                val rough = (0.315f - 0.085f * crest + slope * 0.22f + radialGrain * 0.014f + fineNoise * 0.25f - sc * 0.060f)
                    .coerceIn(0.19f, 0.39f)
                val rb = clampByte(rough * 255f)
                roughPixels[idx] = packArgb(255, rb, rb, rb)
            }
        }

        val normalPixels = heightfieldToSobelNormalPixels(height, size, size, strength = 3.20f, tileable = false)
        return uploadTextureSet(engine, size, size, albedoPixels, normalPixels, roughPixels)
    }

    // -------------------------------------------------------------------------
    // 3. Tileable Horizontal Hairline Brushed Stainless Steel (512x512)
    // -------------------------------------------------------------------------

    fun createBrushedStainlessTextures(engine: Engine): MedalTextureSet {
        val size = STEEL_TEX_SIZE
        val height = buildBrushedStainlessHeightfield(size)
        val albedoPixels = IntArray(size * size)
        val roughPixels = IntArray(size * size)

        for (y in 0 until size) {
            val rowOff = y * size
            // Macro subtle rolling-mill satin band modulation (periodic in Y)
            val macroBand = 0.5f + 0.5f * sin(2f * PI.toFloat() * y / size * 3f + 0.7f)
            for (x in 0 until size) {
                val idx = rowOff + x
                val h = height[idx] // centered ~0.5 in [0..1]
                val delta = h - 0.5f

                // Authentic mid-bright 304 hairline brushed stainless steel (silver-gray satin, never dark charcoal!)
                val lum = (0.780f + delta * 0.130f + (macroBand - 0.5f) * 0.026f).coerceIn(0.64f, 0.89f)
                val cr = clampByte((lum * 0.988f) * 255f)
                val cg = clampByte((lum * 0.996f) * 255f)
                val cb = clampByte((lum * 1.008f) * 255f)
                albedoPixels[idx] = packArgb(255, cr, cg, cb)

                // Calibrated brushed stainless roughness strictly within ~0.26..0.39
                val rough = (0.325f - delta * 0.105f + (macroBand - 0.5f) * 0.024f).coerceIn(0.26f, 0.39f)
                val rb = clampByte(rough * 255f)
                roughPixels[idx] = packArgb(255, rb, rb, rb)
            }
        }

        val normalPixels = heightfieldToSobelNormalPixels(height, size, size, strength = 1.45f, tileable = true)
        return uploadTextureSet(engine, size, size, albedoPixels, normalPixels, roughPixels)
    }

    // -------------------------------------------------------------------------
    // 3b. Glossy White Arcade Cabinet Interior Side-Wall Decal Texture (512x512)
    //     Original VZone geometric cobalt-blue & warm-gold sweeping racing stripes + stars!
    // -------------------------------------------------------------------------

    fun createCabinetSideWallTexture(engine: Engine): Texture {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Bright glossy pearl-white arcade panel base with ultra-subtle vertical studio falloff
        p.shader = LinearGradient(
            0f, 0f, 0f, size.toFloat(),
            intArrayOf(
                Color.rgb(246, 247, 250),
                Color.rgb(238, 240, 244),
                Color.rgb(228, 231, 236)
            ),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.shader = null

        // Sweeping diagonal Japanese game-center blue & warm-gold kinetic ribbon stripes across upper wall
        // (u = 0 rear -> u = 1 front; bitmap y = 0 top -> y = 512 bottom)
        fun drawSweepingRibbon(yRear: Float, yFront: Float, widthPx: Float, colorTop: Int, colorBot: Int) {
            val path = Path().apply {
                moveTo(-24f, yRear)
                cubicTo(size * 0.32f, yRear + 28f, size * 0.68f, yFront - 36f, size + 24f, yFront)
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = widthPx
            p.strokeCap = Paint.Cap.ROUND
            p.shader = LinearGradient(0f, yRear, size.toFloat(), yFront, colorTop, colorBot, Shader.TileMode.CLAMP)
            c.drawPath(path, p)
            p.shader = null
        }

        drawSweepingRibbon(16f, 206f, 22f, Color.rgb(34, 138, 236), Color.rgb(24, 96, 198))
        drawSweepingRibbon(48f, 242f, 11f, Color.rgb(102, 196, 255), Color.rgb(52, 152, 242))
        drawSweepingRibbon(72f, 272f, 14f, Color.rgb(246, 194, 62), Color.rgb(218, 152, 34))
        drawSweepingRibbon(96f, 298f, 6f, Color.rgb(70, 174, 248), Color.rgb(32, 118, 214))

        // Crisp 5-point arcade accent stars floating cleanly along the white gloss field
        fun drawFiveStar(cx: Float, cy: Float, outerR: Float, color: Int) {
            val path = Path()
            val innerR = outerR * 0.42f
            for (i in 0 until 10) {
                val ang = -PI * 0.5 + i * (PI / 5.0)
                val rad = if (i % 2 == 0) outerR else innerR
                val px = cx + cos(ang).toFloat() * rad
                val py = cy + sin(ang).toFloat() * rad
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            p.style = Paint.Style.FILL
            p.color = color
            c.drawPath(path, p)
        }
        drawFiveStar(345f, 196f, 20f, Color.rgb(32, 132, 232))
        drawFiveStar(210f, 255f, 11f, Color.rgb(238, 184, 52))
        drawFiveStar(118f, 198f, 9f, Color.rgb(74, 176, 248))

        // Subtle recessed chrome mounting rivet studs along rear & mid panel edges
        val rivetCoords = arrayOf(
            38f to 42f, 38f to 280f, 38f to 440f,
            245f to 42f, 245f to 310f
        )
        for ((rx, ry) in rivetCoords) {
            p.style = Paint.Style.FILL
            p.color = Color.argb(46, 24, 32, 48)
            c.drawCircle(rx + 1.5f, ry + 2f, 7.5f, p)
            p.shader = RadialGradient(
                rx - 2f, ry - 2f, 8f,
                intArrayOf(Color.rgb(248, 250, 255), Color.rgb(174, 182, 194), Color.rgb(112, 120, 134)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(rx, ry, 6.8f, p)
            p.shader = null
        }

        return uploadBitmapToTexture(engine, bmp, Texture.InternalFormat.SRGB8_A8)
    }

    // -------------------------------------------------------------------------
    // 4. 1024x512 Original VZone Arcade Backboard Fascia Artwork
    // -------------------------------------------------------------------------

    /** Alias for [createArcadeBackboardTexture] matching the coordinate contract reference. */
    fun createBackboardTexture(engine: Engine): Texture =
        createArcadeBackboardTexture(engine)

    fun createArcadeBackboardTexture(engine: Engine): Texture {
        val w = BACKBOARD_W
        val h = BACKBOARD_H
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 4a. Deep glossy midnight-sapphire & royal cobalt Japanese game-center fascia gradient
        p.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.rgb(12, 34, 84),
                Color.rgb(22, 62, 134),
                Color.rgb(14, 40, 96),
                Color.rgb(8, 20, 54)
            ),
            floatArrayOf(0f, 0.36f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // 4b. Warm-blue overhead marquee spotlight wash & radiant center medal-wheel aura
        val cx = w * 0.5f
        val wheelCy = h * 0.44f
        p.shader = RadialGradient(
            cx, wheelCy, w * 0.42f,
            intArrayOf(
                Color.argb(145, 76, 168, 255),
                Color.argb(72, 38, 112, 224),
                Color.argb(0, 10, 26, 68)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // 4c. Ornamental rotating-style 16-spoke golden-sapphire arcade medal wheel backdrop
        val wheelR = 212f
        val spokeCount = 16
        for (i in 0 until spokeCount) {
            val a0 = (i * 360f / spokeCount)
            val sweep = 360f / spokeCount
            p.style = Paint.Style.FILL
            p.color = if (i % 2 == 0) Color.argb(56, 255, 212, 92) else Color.argb(46, 36, 138, 255)
            c.drawArc(
                RectF(cx - wheelR, wheelCy - wheelR, cx + wheelR, wheelCy + wheelR),
                a0, sweep, true, p
            )
        }
        // Concentric brushed-gold wheel rim rings & 32 decorative perimeter bulbs
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = Color.argb(195, 242, 198, 86)
        c.drawCircle(cx, wheelCy, wheelR, p)
        p.strokeWidth = 2.5f
        p.color = Color.argb(130, 172, 224, 255)
        c.drawCircle(cx, wheelCy, wheelR - 14f, p)
        c.drawCircle(cx, wheelCy, wheelR * 0.68f, p)

        p.style = Paint.Style.FILL
        for (i in 0 until 32) {
            val ang = 2.0 * PI * i / 32
            val bx = cx + cos(ang).toFloat() * (wheelR - 7f)
            val by = wheelCy + sin(ang).toFloat() * (wheelR - 7f)
            p.color = if (i % 2 == 0) Color.rgb(255, 232, 146) else Color.rgb(122, 218, 255)
            c.drawCircle(bx, by, 3.6f, p)
        }

        // 4d. Crisp starry arcade sparkle field across upper sapphire fascia
        for (s in 0 until 88) {
            val sx = hashFloat(s, 17, 101) * (w - 40f) + 20f
            val sy = hashFloat(s, 31, 211) * (h - 40f) + 20f
            val sr = 1.4f + hashFloat(s, 53, 307) * 3.4f
            val alpha = (110 + hashFloat(s, 79, 409) * 140).toInt().coerceIn(80, 250)
            p.color = if (s % 3 == 0) Color.argb(alpha, 255, 234, 152) else Color.argb(alpha, 196, 232, 255)
            drawFourPointStar(c, sx, sy, sr * 2.2f, sr * 0.55f, p)
        }

        // 4e. Twin chrome-ringed hopper mounting sockets aligned 1:1 with 3D hoppers at (±0.105, 0.215)
        //     (u = 0.256 -> x = 262px, u = 0.744 -> x = 762px; normY = 0.836 -> y = 84px!)
        for (hx in floatArrayOf(262f, 762f)) {
            val hy = 84f
            p.style = Paint.Style.FILL
            p.color = Color.argb(180, 10, 20, 44)
            c.drawCircle(hx, hy, 52f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 6f
            p.color = Color.rgb(214, 224, 238)
            c.drawCircle(hx, hy, 50f, p)
            p.strokeWidth = 2.5f
            p.color = Color.rgb(242, 196, 86)
            c.drawCircle(hx, hy, 56f, p)
        }

        // 4f. Bold Metallic Beveled "V-ZONE MEDAL" Marquee Header Banner (100% Original VZone IP)
        val headerRect = RectF(cx - 210f, 22f, cx + 210f, 96f)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            0f, headerRect.top, 0f, headerRect.bottom,
            intArrayOf(Color.rgb(28, 52, 108), Color.rgb(10, 22, 54)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRoundRect(headerRect, 16f, 16f, p)
        p.shader = null

        p.style = Paint.Style.STROKE
        p.strokeWidth = 5f
        p.shader = LinearGradient(
            headerRect.left, headerRect.top, headerRect.left, headerRect.bottom,
            intArrayOf(Color.rgb(255, 238, 168), Color.rgb(212, 152, 42), Color.rgb(255, 228, 128)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRoundRect(headerRect, 16f, 16f, p)
        p.shader = null

        drawMetallicText(
            canvas = c,
            text = "V-ZONE MEDAL",
            cx = cx,
            cy = 61f,
            textSize = 42f,
            topColor = Color.rgb(255, 250, 224),
            midColor = Color.rgb(246, 204, 88),
            botColor = Color.rgb(176, 112, 22),
            strokeColor = Color.rgb(12, 22, 48)
        )

        // 4g. Dramatic Center Beveled Metallic "JACKPOT" Plaque
        val jpRect = RectF(cx - 236f, 118f, cx + 236f, 224f)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            0f, jpRect.top, 0f, jpRect.bottom,
            intArrayOf(Color.rgb(128, 24, 38), Color.rgb(74, 12, 24), Color.rgb(36, 8, 18)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRoundRect(jpRect, 22f, 22f, p)
        p.shader = null

        p.style = Paint.Style.STROKE
        p.strokeWidth = 7f
        p.shader = LinearGradient(
            0f, jpRect.top, 0f, jpRect.bottom,
            intArrayOf(Color.rgb(255, 244, 182), Color.rgb(226, 164, 44), Color.rgb(255, 224, 112)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRoundRect(jpRect, 22f, 22f, p)
        p.shader = null

        drawMetallicText(
            canvas = c,
            text = "JACKPOT",
            cx = cx,
            cy = 175f,
            textSize = 72f,
            topColor = Color.rgb(255, 252, 226),
            midColor = Color.rgb(255, 208, 66),
            botColor = Color.rgb(194, 108, 16),
            strokeColor = Color.rgb(34, 8, 14)
        )

        // Subtitle ribbon directly below JACKPOT
        drawMetallicText(
            canvas = c,
            text = "CHANCE & FEVER",
            cx = cx,
            cy = 248f,
            textSize = 22f,
            topColor = Color.rgb(224, 246, 255),
            midColor = Color.rgb(108, 204, 255),
            botColor = Color.rgb(42, 124, 214),
            strokeColor = Color.rgb(8, 20, 48)
        )

        // 4h. Twin Left & Right Original Japanese Arcade "メダル" Circular Crest Badges
        for (bx in floatArrayOf(134f, w - 134f)) {
            val by = 286f
            val br = 74f
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                bx - 16f, by - 18f, br * 1.15f,
                intArrayOf(Color.rgb(255, 232, 134), Color.rgb(212, 152, 38), Color.rgb(122, 76, 14)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(bx, by, br, p)
            p.shader = null

            p.color = Color.rgb(14, 38, 86)
            c.drawCircle(bx, by, br - 10f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f
            p.color = Color.rgb(255, 228, 126)
            c.drawCircle(bx, by, br - 15f, p)

            drawMetallicText(
                canvas = c,
                text = "メダル",
                cx = bx,
                cy = by + 4f,
                textSize = 32f,
                topColor = Color.rgb(255, 250, 228),
                midColor = Color.rgb(250, 212, 92),
                botColor = Color.rgb(184, 120, 22),
                strokeColor = Color.rgb(8, 18, 42)
            )
        }

        // 4i. Glowing Center "START" Checker Gate Frame aligned 1:1 with MedalWorld checker (y in [0.102..0.132] -> y_px ~ 318!)
        val startRect = RectF(cx - 122f, 272f, cx + 122f, 370f)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx, 321f, 148f,
            intArrayOf(Color.argb(145, 42, 198, 255), Color.argb(0, 12, 42, 108)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRoundRect(
            RectF(startRect.left - 24f, startRect.top - 14f, startRect.right + 24f, startRect.bottom + 14f),
            24f, 24f, p
        )
        p.shader = null

        p.color = Color.rgb(10, 26, 62)
        c.drawRoundRect(startRect, 16f, 16f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = Color.rgb(92, 222, 255)
        c.drawRoundRect(startRect, 16f, 16f, p)
        p.strokeWidth = 2.5f
        p.color = Color.rgb(255, 226, 118)
        c.drawRoundRect(
            RectF(startRect.left + 7f, startRect.top + 7f, startRect.right - 7f, startRect.bottom - 7f),
            12f, 12f, p
        )

        drawMetallicText(
            canvas = c,
            text = "START",
            cx = cx,
            cy = 314f,
            textSize = 40f,
            topColor = Color.rgb(240, 252, 255),
            midColor = Color.rgb(112, 224, 255),
            botColor = Color.rgb(26, 134, 228),
            strokeColor = Color.rgb(6, 18, 44)
        )
        drawMetallicText(
            canvas = c,
            text = "▼ CHECKER ▼",
            cx = cx,
            cy = 352f,
            textSize = 18f,
            topColor = Color.rgb(255, 244, 184),
            midColor = Color.rgb(248, 198, 68),
            botColor = Color.rgb(196, 118, 20),
            strokeColor = Color.rgb(8, 18, 44)
        )

        // Lower arcade pusher lane chevron bar directly above the upper reciprocating stainless table
        val lowerBanner = RectF(cx - 260f, 412f, cx + 260f, 474f)
        p.style = Paint.Style.FILL
        p.color = Color.argb(175, 10, 24, 58)
        c.drawRoundRect(lowerBanner, 12f, 12f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = Color.rgb(228, 184, 72)
        c.drawRoundRect(lowerBanner, 12f, 12f, p)
        drawMetallicText(
            canvas = c,
            text = "★ DROP & PUSH MEDAL FIELD ★",
            cx = cx,
            cy = 445f,
            textSize = 24f,
            topColor = Color.rgb(255, 248, 212),
            midColor = Color.rgb(242, 196, 78),
            botColor = Color.rgb(176, 116, 20),
            strokeColor = Color.rgb(8, 18, 42)
        )

        // 4j. Crisp metallic double-pinstripe cabinet perimeter framing
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = Color.rgb(228, 186, 78)
        c.drawRoundRect(RectF(14f, 14f, w - 14f, h - 14f), 16f, 16f, p)
        p.strokeWidth = 2f
        p.color = Color.argb(175, 168, 214, 255)
        c.drawRoundRect(RectF(24f, 24f, w - 24f, h - 24f), 12f, 12f, p)

        return uploadBitmapToTexture(engine, bitmap, Texture.InternalFormat.SRGB8_A8)
    }

    // =========================================================================
    // Procedural Heightfields, Sobel Normal Map & Texture Upload Helpers
    // =========================================================================

    private fun buildSilverMedalHeightfield(size: Int): FloatArray {
        val h = FloatArray(size * size)
        val invHalf = 2f / size

        for (y in 0 until size) {
            val py = (y + 0.5f) * invHalf - 1f
            val rowOff = y * size
            for (x in 0 until size) {
                val px = (x + 0.5f) * invHalf - 1f
                val r = sqrt(px * px + py * py)
                val ang = atan2(py.toDouble(), px.toDouble()).toFloat()

                // 1. Base recessed field + subtle radial sunray guilloché
                val sunray = 0.032f * (0.5f + 0.5f * sin(ang * 24f)) * smoothstep(0.66f, 0.25f, r)
                var valH = 0.14f + sunray

                // 2. Raised outer coin protective collar rim (r in [0.86..0.97])
                val outerRim = smoothstep(0.845f, 0.880f, r) * (1f - smoothstep(0.955f, 0.990f, r))
                valH = max(valH, 0.14f + 0.78f * outerRim)

                // 3. 72 crisp milled inner edge denticles (r in [0.79..0.855])
                if (r in 0.78f..0.865f) {
                    val radialMask = smoothstep(0.785f, 0.808f, r) * (1f - smoothstep(0.842f, 0.862f, r))
                    val tooth = smoothstep(-0.2f, 0.45f, cos(ang * 72f))
                    valH = max(valH, 0.14f + 0.44f * radialMask * tooth)
                }

                // 4. Inner raised decorative beading ring (r ~ 0.725) with 24 stamped dots
                val ringBand = smoothstep(0.700f, 0.718f, r) * (1f - smoothstep(0.735f, 0.752f, r))
                val beadMod = 0.55f + 0.45f * smoothstep(-0.15f, 0.65f, cos(ang * 24f))
                valH = max(valH, 0.14f + 0.42f * ringBand * beadMod)

                // 5. Raised 5-point faceted geometric star crest (r < 0.64)
                //    Note: bitmap y increases downward, so upright top star point is at py < 0 (ang = -PI/2)
                val starDist = signedDistanceFivePointStar(px, -py, outerR = 0.59f, innerR = 0.255f)
                if (starDist < 0.045f) {
                    val bevel = smoothstep(0.035f, -0.048f, starDist)
                    // Faceted crown ridge from star center to each star tip
                    val sectorAng = ((ang + PI.toFloat() * 0.5f + 2f * PI.toFloat()) % (2f * PI.toFloat() / 5f))
                    val ridge = 1f - abs(sectorAng - PI.toFloat() / 5f) / (PI.toFloat() / 5f)
                    valH = max(valH, 0.16f + bevel * (0.50f + 0.16f * (1f - ridge)))
                }

                // 6. Bold raised geometric "V" chevron emblem stamped proudly in the coin center
                val vDist = signedDistanceVEmblem(px, -py)
                if (vDist < 0.035f) {
                    val vBevel = smoothstep(0.028f, -0.028f, vDist)
                    valH = max(valH, 0.18f + 0.74f * vBevel)
                }

                // Subtle fine brushed radial micro-texture
                val micro = (sin(r * 310f) * 0.010f) + (hashFloat(x, y, 5) - 0.5f) * 0.014f
                h[rowOff + x] = (valH + micro).coerceIn(0f, 1f)
            }
        }
        return h
    }

    private fun buildGold10MedalHeightfield(size: Int): FloatArray {
        // Render bold "10" stamped typography mask via Android Canvas and soften edges into a bevel ramp!
        val textMask = renderStampTextHeightMask(size, "10", textScale = 0.47f, yOffsetFrac = 0.03f)
        val h = FloatArray(size * size)
        val invHalf = 2f / size

        for (y in 0 until size) {
            val py = (y + 0.5f) * invHalf - 1f
            val rowOff = y * size
            for (x in 0 until size) {
                val px = (x + 0.5f) * invHalf - 1f
                val idx = rowOff + x
                val r = sqrt(px * px + py * py)
                val ang = atan2(py.toDouble(), px.toDouble()).toFloat()

                var valH = 0.13f

                // 1. Raised double-stepped outer gold rim (r in [0.85..0.975])
                val outerRim = smoothstep(0.845f, 0.878f, r) * (1f - smoothstep(0.955f, 0.990f, r))
                valH = max(valH, 0.13f + 0.80f * outerRim)

                // 2. 64 crisp edge denticles
                if (r in 0.785f..0.86f) {
                    val radialMask = smoothstep(0.788f, 0.810f, r) * (1f - smoothstep(0.840f, 0.858f, r))
                    val tooth = smoothstep(-0.2f, 0.45f, cos(ang * 64f))
                    valH = max(valH, 0.13f + 0.42f * radialMask * tooth)
                }

                // 3. Star wreath ring (12 crisp diamond stars around r = 0.695)
                if (r in 0.58f..0.79f) {
                    val wreathBand = smoothstep(0.678f, 0.692f, r) * (1f - smoothstep(0.706f, 0.720f, r))
                    valH = max(valH, 0.13f + 0.24f * wreathBand)
                    val sector = 2f * PI.toFloat() / 12f
                    val k = kotlin.math.round(ang / sector)
                    val scAng = k * sector
                    val sx = cos(scAng) * 0.695f
                    val sy = sin(scAng) * 0.695f
                    val dx = abs(px - sx)
                    val dy = abs(py - sy)
                    val starD = (dx + dy) * 0.707f
                    if (starD < 0.068f) {
                        val starH = smoothstep(0.062f, 0.012f, starD)
                        valH = max(valH, 0.16f + 0.56f * starH)
                    }
                }

                // 4. Inner framing ring around the central "10" medallion field (r ~ 0.555)
                val innerFrame = smoothstep(0.540f, 0.552f, r) * (1f - smoothstep(0.568f, 0.580f, r))
                valH = max(valH, 0.13f + 0.36f * innerFrame)

                // 5. Bold stamped "10" metallic bevel relief
                val tVal = textMask[idx]
                if (tVal > 0.02f) {
                    valH = max(valH, 0.15f + 0.78f * tVal)
                }

                val micro = (sin(r * 280f) * 0.009f) + (hashFloat(x, y, 13) - 0.5f) * 0.013f
                h[rowOff + x] = (valH + micro).coerceIn(0f, 1f)
            }
        }
        return h
    }

    private fun buildBrushedStainlessHeightfield(size: Int): FloatArray {
        val h = FloatArray(size * size)
        val twoPi = (2.0 * PI).toFloat()

        // Precompute periodic per-row brush streak base + horizontal phase jitter
        val rowBase = FloatArray(size)
        val rowAmp = FloatArray(size)
        val rowPhase = FloatArray(size)
        for (y in 0 until size) {
            val h1 = hashFloat(0, y, 19) - 0.5f
            val h2 = hashFloat(1, y / 2, 37) - 0.5f
            val h3 = hashFloat(2, y / 4, 71) - 0.5f
            rowBase[y] = h1 * 0.42f + h2 * 0.36f + h3 * 0.22f
            rowAmp[y] = 0.08f + hashFloat(3, y, 97) * 0.14f
            rowPhase[y] = hashFloat(4, y, 131) * twoPi
        }

        // Lightly smooth rows vertically with a tiny [0.2, 0.6, 0.2] kernel so hairlines don't alias on mip 0
        val smoothRow = FloatArray(size)
        for (y in 0 until size) {
            val ym = (y - 1 + size) % size
            val yp = (y + 1) % size
            smoothRow[y] = rowBase[ym] * 0.20f + rowBase[y] * 0.60f + rowBase[yp] * 0.20f
        }

        for (y in 0 until size) {
            val rowOff = y * size
            val rb = smoothRow[y]
            val ra = rowAmp[y]
            val rp = rowPhase[y]
            for (x in 0 until size) {
                val u = x.toFloat() / size
                // Periodic long horizontal brush striations (1x, 2x, 5x harmonics along U)
                val along = sin(twoPi * u + rp) * 0.55f +
                    sin(twoPi * 2f * u + rp * 1.7f) * 0.30f +
                    sin(twoPi * 5f * u - rp * 0.9f) * 0.15f
                val micro = (hashFloat(x, y, 151) - 0.5f) * 0.06f
                h[rowOff + x] = (0.50f + rb * 0.44f + along * ra + micro).coerceIn(0f, 1f)
            }
        }

        // Add subtle periodic horizontal coin-slide micro-scuffs (wrap around X cleanly!)
        var state = 0x30457EE1L
        fun nextRand(): Float {
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 40).toInt() and 0xFFFFFF) / 16777215f
        }
        repeat(42) {
            val y0 = (nextRand() * size).toInt()
            val x0 = (nextRand() * size).toInt()
            val len = 36 + (nextRand() * 140).toInt()
            val slope = (nextRand() - 0.5f) * 0.08f
            val strength = 0.06f + nextRand() * 0.08f
            for (k in 0 until len) {
                val sx = (x0 + k) % size
                val sy = ((y0 + (k * slope).toInt()) % size + size) % size
                val fade = sin(PI.toFloat() * k / len)
                val idx = sy * size + sx
                h[idx] = (h[idx] - strength * fade).coerceIn(0f, 1f)
            }
        }
        return h
    }

    private fun renderStampTextHeightMask(
        size: Int,
        text: String,
        textScale: Float,
        yOffsetFrac: Float
    ): FloatArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = size * textScale
            letterSpacing = -0.04f
        }
        val cy = size * (0.5f + yOffsetFrac) - (tp.descent() + tp.ascent()) * 0.5f
        c.drawText(text, size * 0.5f, cy, tp)

        val px = IntArray(size * size)
        bmp.getPixels(px, 0, size, 0, 0, size, size)
        bmp.recycle()

        val raw = FloatArray(size * size) { i -> (Color.red(px[i]) / 255f) }
        // Fast separable 2-pass blur turns crisp glyph silhouette into a realistic stamped metallic bevel ramp!
        val tmp = FloatArray(size * size)
        val out = FloatArray(size * size)
        val radius = 5
        val invKernel = 1f / (radius * 2 + 1)
        for (y in 0 until size) {
            val rowOff = y * size
            for (x in 0 until size) {
                var sum = 0f
                for (dx in -radius..radius) {
                    val sx = (x + dx).coerceIn(0, size - 1)
                    sum += raw[rowOff + sx]
                }
                tmp[rowOff + x] = sum * invKernel
            }
        }
        for (y in 0 until size) {
            val rowOff = y * size
            for (x in 0 until size) {
                var sum = 0f
                for (dy in -radius..radius) {
                    val sy = (y + dy).coerceIn(0, size - 1)
                    sum += tmp[sy * size + x]
                }
                // Slight plateau shaping so raised "10" top face stays crisp & flat while walls bevel cleanly
                out[rowOff + x] = smoothstep(0.08f, 0.78f, sum * invKernel)
            }
        }
        return out
    }

    private fun rasterizeMedalScratches(size: Int, seed: Long, count: Int): FloatArray {
        val mask = FloatArray(size * size)
        var state = seed
        fun nextRand(): Float {
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 40).toInt() and 0xFFFFFF) / 16777215f
        }
        val half = size * 0.5f
        repeat(count) {
            val ang = nextRand() * 2f * PI.toFloat()
            val dist = sqrt(nextRand()) * half * 0.88f
            val cx = half + cos(ang) * dist
            val cy = half + sin(ang) * dist
            val dir = nextRand() * 2f * PI.toFloat()
            val len = 18f + nextRand() * 95f
            val intensity = 0.25f + nextRand() * 0.75f
            val steps = len.toInt().coerceAtLeast(8)
            val dx = cos(dir)
            val dy = sin(dir)
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val px = (cx + dx * (t - 0.5f) * len).toInt()
                val py = (cy + dy * (t - 0.5f) * len).toInt()
                if (px in 1 until size - 1 && py in 1 until size - 1) {
                    val env = sin(PI.toFloat() * t) * intensity
                    val idx = py * size + px
                    mask[idx] = max(mask[idx], env)
                }
            }
        }
        return mask
    }

    private fun applyScratchesToHeight(height: FloatArray, scratches: FloatArray, depth: Float) {
        for (i in height.indices) {
            val sc = scratches[i]
            if (sc > 0f) {
                height[i] = (height[i] - sc * depth).coerceIn(0f, 1f)
            }
        }
    }

    /**
     * Converts a `[0..1]` float heightfield into a standard OpenGL/Filament tangent-space RGB normal map
     * using a 3×3 Sobel gradient kernel (`+X` right = `+T`, `+Y` up in UV / `-y_px` in Bitmap = `+B`).
     */
    internal fun heightfieldToSobelNormalPixels(
        height: FloatArray,
        width: Int,
        heightPx: Int,
        strength: Float,
        tileable: Boolean
    ): IntArray {
        val out = IntArray(width * heightPx)
        fun sample(x: Int, y: Int): Float {
            val sx = if (tileable) ((x % width) + width) % width else x.coerceIn(0, width - 1)
            val sy = if (tileable) ((y % heightPx) + heightPx) % heightPx else y.coerceIn(0, heightPx - 1)
            return height[sy * width + sx]
        }

        for (y in 0 until heightPx) {
            val rowOff = y * width
            for (x in 0 until width) {
                val tl = sample(x - 1, y - 1)
                val tc = sample(x, y - 1)
                val tr = sample(x + 1, y - 1)
                val ml = sample(x - 1, y)
                val mr = sample(x + 1, y)
                val bl = sample(x - 1, y + 1)
                val bc = sample(x, y + 1)
                val br = sample(x + 1, y + 1)

                val gx = (-tl + tr - 2f * ml + 2f * mr - bl + br) * 0.25f
                val gy = (-tl - 2f * tc - tr + bl + 2f * bc + br) * 0.25f

                // OpenGL tangent-space convention with Filament flipUV = true:
                // nx = -dh/du = -gx, ny = -dh/dv = +dh/dy_px = +gy, nz = +1
                val nx = -gx * strength
                val ny = gy * strength
                val nz = 1.0f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz)

                val r = clampByte((nx * invLen * 0.5f + 0.5f) * 255f)
                val g = clampByte((ny * invLen * 0.5f + 0.5f) * 255f)
                val b = clampByte((nz * invLen * 0.5f + 0.5f) * 255f)
                out[rowOff + x] = packArgb(255, r, g, b)
            }
        }
        return out
    }

    private fun uploadTextureSet(
        engine: Engine,
        width: Int,
        height: Int,
        albedoPixels: IntArray,
        normalPixels: IntArray,
        roughPixels: IntArray
    ): MedalTextureSet {
        val albedo = uploadPixelsToTexture(engine, width, height, albedoPixels, Texture.InternalFormat.SRGB8_A8)
        val normalMap = uploadPixelsToTexture(engine, width, height, normalPixels, Texture.InternalFormat.RGBA8)
        val roughnessMap = uploadPixelsToTexture(engine, width, height, roughPixels, Texture.InternalFormat.RGBA8)
        return MedalTextureSet(albedo = albedo, normalMap = normalMap, roughnessMap = roughnessMap)
    }

    private fun uploadPixelsToTexture(
        engine: Engine,
        width: Int,
        height: Int,
        argbPixels: IntArray,
        format: Texture.InternalFormat
    ): Texture {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(argbPixels, 0, width, 0, 0, width, height)
        return uploadBitmapToTexture(engine, bitmap, format)
    }

    private fun uploadBitmapToTexture(
        engine: Engine,
        bitmap: Bitmap,
        format: Texture.InternalFormat
    ): Texture {
        val texW = bitmap.width
        val texH = bitmap.height
        val buffer = ByteBuffer.allocateDirect(texW * texH * 4)
        bitmap.copyPixelsToBuffer(buffer)
        buffer.flip()
        bitmap.recycle()

        val texture = Texture.Builder()
            .width(texW)
            .height(texH)
            .levels(0xFF)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(format)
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

    // =========================================================================
    // Analytic 2D SDF & Vector Artwork Helpers
    // =========================================================================

    private fun signedDistanceFivePointStar(x: Float, y: Float, outerR: Float, innerR: Float): Float {
        // 5-fold rotational symmetry around upright +Y peak (angle = PI/2)
        val sector = (2.0 * PI / 5.0).toFloat()
        val halfSector = sector * 0.5f
        val r = sqrt(x * x + y * y)
        if (r < 1e-6f) return -innerR
        var ang = atan2(y.toDouble(), x.toDouble()).toFloat() - (PI * 0.5).toFloat()
        ang = ((ang % sector) + sector) % sector
        if (ang > halfSector) ang = sector - ang

        // Local coordinates in one half-sector where outer tip is (0, outerR) and valley is (innerR sin(hs), innerR cos(hs))
        val lx = r * sin(ang)
        val ly = r * cos(ang)
        val ax = 0f; val ay = outerR
        val bx = innerR * sin(halfSector); val by = innerR * cos(halfSector)

        val ex = bx - ax; val ey = by - ay
        val wx = lx - ax; val wy = ly - ay
        val len2 = (ex * ex + ey * ey).coerceAtLeast(1e-8f)
        val t = ((wx * ex + wy * ey) / len2).coerceIn(0f, 1f)
        val dx = wx - ex * t
        val dy = wy - ey * t
        val dist = sqrt(dx * dx + dy * dy)
        // Cross product determines inside (< 0) vs outside (> 0)
        val cross = ex * wy - ey * wx
        return if (cross > 0f) -dist else dist
    }

    private fun signedDistanceVEmblem(x: Float, y: Float): Float {
        // Bold symmetric geometric "V" shield chevron centered in the medal
        val ax = abs(x)
        // Diagonal stroke from (0.0, -0.24) up-outward to (0.24, +0.24)
        val d1 = distToSegment(ax, y, 0.00f, -0.22f, 0.23f, 0.22f) - 0.052f
        // Crisp top serif wings on the V arms
        val d2 = distToSegment(ax, y, 0.17f, 0.22f, 0.29f, 0.22f) - 0.030f
        return min(d1, d2)
    }

    private fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val ex = bx - ax; val ey = by - ay
        val wx = px - ax; val wy = py - ay
        val len2 = (ex * ex + ey * ey).coerceAtLeast(1e-8f)
        val t = ((wx * ex + wy * ey) / len2).coerceIn(0f, 1f)
        val dx = wx - ex * t
        val dy = wy - ey * t
        return sqrt(dx * dx + dy * dy)
    }

    private fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, outerR: Float, innerR: Float, paint: Paint) {
        val path = Path()
        for (i in 0 until 8) {
            val ang = i * (PI * 0.25)
            val rad = if (i % 2 == 0) outerR else innerR
            val px = cx + cos(ang).toFloat() * rad
            val py = cy + sin(ang).toFloat() * rad
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    private fun drawMetallicText(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        textSize: Float,
        topColor: Int,
        midColor: Int,
        botColor: Int,
        strokeColor: Int
    ) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.04f
        }
        val baseline = cy - (tp.descent() + tp.ascent()) * 0.5f

        // Deep 3D drop bevel shadow
        tp.style = Paint.Style.FILL
        tp.color = Color.argb(180, 4, 10, 24)
        canvas.drawText(text, cx + 3f, baseline + 5f, tp)

        // Crisp dark outline stroke
        tp.style = Paint.Style.STROKE
        tp.strokeWidth = max(4f, textSize * 0.12f)
        tp.strokeJoin = Paint.Join.ROUND
        tp.color = strokeColor
        canvas.drawText(text, cx, baseline, tp)

        // Metallic gradient face fill
        tp.style = Paint.Style.FILL
        tp.shader = LinearGradient(
            0f, cy - textSize * 0.52f, 0f, cy + textSize * 0.48f,
            intArrayOf(topColor, midColor, botColor),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawText(text, cx, baseline, tp)
        tp.shader = null
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val denom = edge1 - edge0
        if (abs(denom) < 1e-6f) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / denom).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun hashFloat(x: Int, y: Int, seed: Int): Float {
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7FFFFFFF) / 2147483647f
    }

    private fun clampByte(v: Float): Int = v.toInt().coerceIn(0, 255)

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
}
