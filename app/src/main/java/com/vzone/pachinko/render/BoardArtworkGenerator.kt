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
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates a high-resolution (1024x1280) ornate Re:Zero Onigakari 2 inspired playfield texture:
 * - Bright luminous pearl-ivory / champagne-gold / crimson-magenta lattice artwork so every brass nail
 *   and mirror-chrome steel ball pops with crisp real-parlor contrast
 * - Asymmetric layout with unmistakable left Bukkomi / Stage / Heso zone AND a dedicated brightly-marked
 *   RIGHT-SHOOTING HIGHWAY (スルー -> 電チュー -> 58mm 大型アタッカー -> V告知ランプ)
 */
object BoardArtworkGenerator {

    private const val TEX_W = 1024
    private const val TEX_H = 1280
    private const val BOARD_W = 0.428f
    private const val BOARD_H = 0.548f
    private const val BOARD_CENTER_Y = 0.270f

    fun createBoardTexture(engine: Engine): Texture {
        val bitmap = renderBoardBitmap()
        val pixelCount = bitmap.width * bitmap.height
        val buffer = ByteBuffer.allocateDirect(pixelCount * 4)
        bitmap.copyPixelsToBuffer(buffer)
        buffer.flip()
        bitmap.recycle()

        val texture = Texture.Builder()
            .width(TEX_W)
            .height(TEX_H)
            .levels(0xFF)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)

        texture.setImage(
            engine,
            0,
            Texture.PixelBufferDescriptor(
                buffer,
                Texture.Format.RGBA,
                Texture.Type.UBYTE
            )
        )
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

    private fun renderBoardBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(TEX_W, TEX_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Rich Luminous Champagne-Ivory -> Deep Plum-Gold Base Gradient (authentic bright parlor board!)
        p.shader = RadialGradient(
            wx(0f), wy(0.28f), TEX_W * 0.62f,
            intArrayOf(
                Color.rgb(66, 44, 72),
                Color.rgb(42, 30, 56),
                Color.rgb(24, 18, 34),
                Color.rgb(12, 10, 20)
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, TEX_W.toFloat(), TEX_H.toFloat(), p)
        p.shader = null

        // 2. Bright Ornate Pearl-Gold & Ivory Diamond Lattice inside the Circular Glass Portal
        val portalCx = wx(0f)
        val portalCy = wy(0.270f)
        val portalR = wr(0.205f)
        c.save()
        val portalClip = Path().apply { addCircle(portalCx, portalCy, portalR, Path.Direction.CW) }
        c.clipPath(portalClip)

        // Warm illuminated pearl-champagne backdrop gradient inside playfield
        p.shader = LinearGradient(
            0f, wy(0.49f), TEX_W.toFloat(), wy(0.05f),
            intArrayOf(
                Color.rgb(86, 62, 76),
                Color.rgb(122, 92, 82),
                Color.rgb(78, 52, 74),
                Color.rgb(46, 32, 54)
            ),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, TEX_W.toFloat(), TEX_H.toFloat(), p)
        p.shader = null

        // Radiant sunburst filigree behind center LCD & lower stage
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.2f
        p.color = Color.argb(62, 255, 224, 140)
        for (i in 0 until 36) {
            val ang = (i * 10.0) * PI / 180.0
            c.drawLine(
                portalCx + (cos(ang) * wr(0.06f)).toFloat(),
                portalCy + (sin(ang) * wr(0.06f)).toFloat(),
                portalCx + (cos(ang) * wr(0.21f)).toFloat(),
                portalCy + (sin(ang) * wr(0.21f)).toFloat(),
                p
            )
        }

        // Fine gold-ivory diamond lattice pattern
        p.strokeWidth = 1.6f
        p.color = Color.argb(46, 255, 232, 178)
        val step = 36f
        for (x in -TEX_H..TEX_W + TEX_H step step.toInt()) {
            c.drawLine(x.toFloat(), 0f, (x + TEX_H).toFloat(), TEX_H.toFloat(), p)
            c.drawLine(x.toFloat(), 0f, (x - TEX_H).toFloat(), TEX_H.toFloat(), p)
        }

        // 3. LEFT NORMAL SHOOTING ZONE (Pearl-Ivory & Azure-Cyan accents: x in [-0.195, -0.090])
        val leftZoneRect = RectF(wx(-0.195f), wy(0.45f), wx(-0.090f), wy(0.08f))
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            leftZoneRect.left, leftZoneRect.top, leftZoneRect.right, leftZoneRect.bottom,
            Color.argb(72, 130, 215, 255),
            Color.argb(38, 255, 228, 165),
            Shader.TileMode.CLAMP
        )
        c.drawRect(leftZoneRect, p)
        p.shader = null

        // Bukkomi aim guide arc on upper-left
        drawAimArc(c, wx(0f), wy(0.335f), wr(0.172f), 202f, 238f, Color.argb(170, 95, 240, 255))

        // Left Windmill rosette at (-0.132, 0.218)
        drawWindmillRosette(c, -0.132f, 0.218f, 0.022f)

        // Left Warp Gate indicator at (-0.090, 0.268)
        drawZoneBadge(c, -0.114f, 0.272f, "WARP ▶", Color.rgb(120, 235, 255), 18f)

        // 4. DEDICATED RIGHT-SHOOTING HIGHWAY (x in [+0.090, +0.196]) — UNMISTAKABLE CRIMSON-GOLD LANE!
        val rightLanePath = Path().apply {
            moveTo(wx(0.090f), wy(0.448f))
            lineTo(wx(0.198f), wy(0.448f))
            lineTo(wx(0.198f), wy(0.140f))
            lineTo(wx(0.065f), wy(0.065f))
            lineTo(wx(0.090f), wy(0.195f))
            close()
        }
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            wx(0.090f), wy(0.44f), wx(0.196f), wy(0.09f),
            intArrayOf(
                Color.argb(145, 255, 42, 118),
                Color.argb(165, 255, 162, 24),
                Color.argb(175, 235, 22, 76)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawPath(rightLanePath, p)
        p.shader = null

        // Bright golden track border framing the right highway
        p.style = Paint.Style.STROKE
        p.strokeWidth = 4.5f
        p.color = Color.argb(220, 255, 224, 92)
        c.drawPath(rightLanePath, p)

        // Repeating downward neon chevron arrows along the right-shooting highway!
        p.style = Paint.Style.STROKE
        p.strokeWidth = 5.5f
        p.strokeCap = Paint.Cap.ROUND
        for (cyMeters in listOf(0.415f, 0.388f, 0.312f, 0.285f, 0.188f)) {
            val ax = wx(0.148f)
            val ay = wy(cyMeters)
            val hw = wr(0.020f)
            val hh = wr(0.008f)
            p.color = Color.argb(215, 255, 242, 135)
            c.drawLine(ax - hw, ay - hh, ax, ay + hh, p)
            c.drawLine(ax + hw, ay - hh, ax, ay + hh, p)
        }

        // Bold Japanese & English Right-Highway Station Labels (readable through glass!)
        drawZoneBadge(c, 0.148f, 0.432f, "▼ 右打ち ▼", Color.rgb(255, 245, 130), 21f)
        drawZoneBadge(c, 0.148f, 0.369f, "スルー", Color.rgb(140, 245, 255), 20f)
        drawZoneBadge(c, 0.144f, 0.252f, "電チュー", Color.rgb(255, 180, 255), 20f)
        drawZoneBadge(c, 0.126f, 0.168f, "ATTACKER", Color.rgb(255, 235, 100), 19f)
        drawZoneBadge(c, 0.162f, 0.200f, "V-LAMP", Color.rgb(255, 120, 160), 16f)

        // Glowing station halos along Right Highway
        drawPocketHalo(c, 0.148f, 0.352f, 0.028f, Color.rgb(90, 235, 255), Color.rgb(20, 120, 220))
        drawPocketHalo(c, 0.144f, 0.228f, 0.030f, Color.rgb(255, 120, 240), Color.rgb(175, 24, 155))
        drawPocketHalo(c, 0.126f, 0.142f, 0.044f, Color.rgb(255, 214, 64), Color.rgb(220, 42, 32))
        drawPocketHalo(c, 0.162f, 0.180f, 0.024f, Color.rgb(255, 65, 118), Color.rgb(165, 12, 48))

        // 5. CENTER LOWER STAGE + SAKURA START / HESO EMBLEM + OUT
        // Ornate pearl-gold curved arch under the Center Stage (y in [0.145, 0.205])
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            wx(0f), wy(0.145f), wr(0.085f),
            intArrayOf(Color.argb(145, 255, 228, 170), Color.argb(40, 255, 140, 180), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(wx(0f), wy(0.145f), wr(0.085f), p)
        p.shader = null

        drawPocketHalo(c, 0.0f, 0.132f, 0.034f, Color.rgb(255, 86, 132), Color.rgb(185, 20, 62))
        drawPocketHalo(c, -0.128f, 0.118f, 0.024f, Color.rgb(86, 215, 255), Color.rgb(18, 92, 175))
        drawPocketHalo(c, 0.0f, 0.056f, 0.024f, Color.rgb(95, 108, 138), Color.rgb(32, 38, 56))

        drawZoneBadge(c, 0.0f, 0.172f, "STAGE", Color.rgb(245, 248, 255), 18f)
        drawZoneBadge(c, 0.0f, 0.104f, "START", Color.rgb(255, 165, 195), 22f)
        drawZoneBadge(c, 0.0f, 0.075f, "OUT", Color.rgb(185, 198, 224), 16f)

        // Subtle outer portal gold rim
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = Color.argb(215, 255, 218, 118)
        c.drawCircle(portalCx, portalCy, portalR - 4f, p)

        c.restore()
        return bmp
    }

    private fun drawZoneBadge(c: Canvas, xMeters: Float, yMeters: Float, text: String, color: Int, sizePx: Float) {
        val cx = wx(xMeters)
        val cy = wy(yMeters)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = sizePx
        }
        tp.style = Paint.Style.STROKE
        tp.strokeWidth = 5f
        tp.color = Color.argb(220, 14, 8, 24)
        c.drawText(text, cx, cy, tp)
        tp.style = Paint.Style.FILL
        tp.color = color
        c.drawText(text, cx, cy, tp)
    }

    private fun drawPocketHalo(c: Canvas, x: Float, y: Float, radiusM: Float, inner: Int, outer: Int) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    Color.argb(185, Color.red(inner), Color.green(inner), Color.blue(inner)),
                    Color.argb(85, Color.red(outer), Color.green(outer), Color.blue(outer)),
                    Color.argb(0, Color.red(outer), Color.green(outer), Color.blue(outer))
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(cx, cy, r, p)

        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(190, Color.red(inner), Color.green(inner), Color.blue(inner))
        }
        c.drawCircle(cx, cy, r * 0.55f, rim)
    }

    private fun drawWindmillRosette(c: Canvas, x: Float, y: Float, radiusM: Float) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(145, 165, 240, 255)
        }
        c.drawCircle(cx, cy, r, p)
        p.strokeWidth = 1.8f
        p.color = Color.argb(120, 255, 224, 130)
        c.drawCircle(cx, cy, r * 0.65f, p)
    }

    private fun drawAimArc(c: Canvas, cx: Float, cy: Float, r: Float, startDeg: Float, endDeg: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
            strokeCap = Paint.Cap.ROUND
            this.color = color
        }
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, startDeg, endDeg - startDeg, false, p)
    }
}
