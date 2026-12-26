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
 * Generates a high-resolution (1024x1280) flagship luxury pachinko board plate texture
 * ("VZone: CRIMSON SOVEREIGN") with brushed obsidian carbon weave, champagne-gold circuit
 * filigree, V-Zone crest watermark, glowing pocket target rings, and subtle aiming ticks.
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
        val argb = IntArray(pixelCount)
        bitmap.getPixels(argb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()

        // Filament SAMPLER_2D uploads top-to-bottom matching Canvas bitmap rows directly
        val buffer = ByteBuffer.allocateDirect(pixelCount * 4)
        for (row in 0 until TEX_H) {
            val srcRow = row * TEX_W
            for (col in 0 until TEX_W) {
                val c = argb[srcRow + col]
                buffer.put(((c ushr 16) and 0xFF).toByte())
                buffer.put(((c ushr 8) and 0xFF).toByte())
                buffer.put((c and 0xFF).toByte())
                buffer.put(((c ushr 24) and 0xFF).toByte())
            }
        }
        buffer.flip()

        val texture = Texture.Builder()
            .width(TEX_W)
            .height(TEX_H)
            .levels(4)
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

        // 1. Deep obsidian-navy metallic base gradient
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                wx(0f), wy(0.30f), wr(0.36f),
                intArrayOf(
                    Color.rgb(20, 28, 52),
                    Color.rgb(11, 15, 29),
                    Color.rgb(6, 8, 16)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawRect(0f, 0f, TEX_W.toFloat(), TEX_H.toFloat(), bgPaint)

        // 2. Subtle precision micro-carbon / guilloché diagonal texture
        val weavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(18, 140, 175, 235)
            strokeWidth = 1.5f
        }
        var offset = -TEX_H.toFloat()
        while (offset < TEX_W + TEX_H) {
            c.drawLine(offset, 0f, offset + TEX_H * 0.65f, TEX_H.toFloat(), weavePaint)
            c.drawLine(offset, TEX_H.toFloat(), offset + TEX_H * 0.65f, 0f, weavePaint)
            offset += 18f
        }

        // 3. Concentric dome guilloché rings radiating from the dome center (0, 0.335)
        val domeCx = wx(0f)
        val domeCy = wy(0.335f)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        for (i in 1..9) {
            val r = wr(0.030f + i * 0.0195f)
            ringPaint.strokeWidth = if (i % 3 == 0) 2.2f else 1.1f
            ringPaint.color = if (i % 3 == 0) {
                Color.argb(58, 224, 182, 92)
            } else {
                Color.argb(28, 86, 170, 230)
            }
            c.drawCircle(domeCx, domeCy, r, ringPaint)
        }

        // 4. Crimson & gold energy rays behind the central V-Zone Yakumono
        val vZoneCx = wx(0f)
        val vZoneCy = wy(0.295f)
        val vGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                vZoneCx, vZoneCy, wr(0.115f),
                intArrayOf(
                    Color.argb(135, 245, 178, 52),
                    Color.argb(72, 212, 42, 74),
                    Color.argb(0, 12, 16, 30)
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(vZoneCx, vZoneCy, wr(0.115f), vGlowPaint)

        // Subtle radial starburst lines behind V-Zone chamber
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(42, 244, 198, 102)
            strokeWidth = 2f
        }
        for (k in 0 until 24) {
            val ang = (k * 15.0) * PI / 180.0
            val r0 = wr(0.025f)
            val r1 = wr(0.095f)
            c.drawLine(
                vZoneCx + (cos(ang) * r0).toFloat(),
                vZoneCy + (sin(ang) * r0).toFloat(),
                vZoneCx + (cos(ang) * r1).toFloat(),
                vZoneCy + (sin(ang) * r1).toFloat(),
                rayPaint
            )
        }

        // 5. Metallic gold "V" emblem etched directly inside the central yakumono chamber
        val vPath = Path().apply {
            moveTo(wx(-0.034f), wy(0.342f))
            lineTo(wx(-0.017f), wy(0.342f))
            lineTo(wx(0.0f), wy(0.285f))
            lineTo(wx(0.017f), wy(0.342f))
            lineTo(wx(0.034f), wy(0.342f))
            lineTo(wx(0.008f), wy(0.264f))
            lineTo(wx(-0.008f), wy(0.264f))
            close()
        }
        val vFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                wx(0f), wy(0.345f), wx(0f), wy(0.260f),
                Color.argb(120, 255, 224, 130),
                Color.argb(150, 214, 120, 32),
                Shader.TileMode.CLAMP
            )
        }
        c.drawPath(vPath, vFillPaint)
        val vStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(180, 255, 228, 150)
        }
        c.drawPath(vPath, vStrokePaint)

        // 6. Luminous pocket halos (V-Zone gold, Heso crimson-ruby, Side cyan)
        drawPocketHalo(c, 0f, 0.268f, 0.026f, Color.rgb(255, 208, 70), Color.rgb(255, 110, 20))
        drawPocketHalo(c, 0f, 0.143f, 0.028f, Color.rgb(255, 58, 96), Color.rgb(180, 18, 62))
        drawPocketHalo(c, -0.118f, 0.128f, 0.022f, Color.rgb(52, 225, 255), Color.rgb(20, 105, 185))
        drawPocketHalo(c, 0.118f, 0.128f, 0.022f, Color.rgb(52, 225, 255), Color.rgb(20, 105, 185))

        // 7. Windmill decorative rosette rings (aligned 1:1 with C++ physics windmills at y=0.222m)
        drawWindmillRosette(c, -0.094f, 0.222f, 0.022f)
        drawWindmillRosette(c, 0.094f, 0.222f, 0.022f)

        // 8. Michi-kugi (道釘) golden guide chevron stripes leading toward Heso
        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, 234, 188, 92)
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
        }
        c.drawLine(wx(-0.116f), wy(0.192f), wx(-0.026f), wy(0.170f), stripePaint)
        c.drawLine(wx(0.116f), wy(0.192f), wx(0.026f), wy(0.170f), stripePaint)

        // 9. Subtle aiming markers for Bukkomi (10:30) and Right-Warp (2:30)
        drawAimArc(c, domeCx, domeCy, wr(0.174f), 205f, 228f, Color.argb(120, 96, 228, 255))
        drawAimArc(c, domeCx, domeCy, wr(0.174f), -32f, -8f, Color.argb(125, 255, 185, 65))

        // 10. Crisp metallic typography accents etched on acrylic face (unobstructed below Stage wings)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(205, 248, 214, 134)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.24f
            textSize = 21f
        }
        c.drawText("V-ZONE", wx(0f), wy(0.188f) + 5f, labelPaint)

        labelPaint.textSize = 18f
        labelPaint.color = Color.argb(185, 255, 122, 148)
        c.drawText("START", wx(0f), wy(0.116f) + 4f, labelPaint)

        labelPaint.textSize = 15f
        labelPaint.color = Color.argb(120, 150, 210, 255)
        c.drawText("SOVEREIGN EDITION", wx(0f), wy(0.415f), labelPaint)

        labelPaint.textSize = 14f
        labelPaint.color = Color.argb(105, 210, 225, 245)
        c.drawText("OUT", wx(0f), wy(0.058f), labelPaint)

        // 11. Subtle launch lane illuminated gauge strip on the far left
        val lanePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                wx(-0.193f), wy(0.05f), wx(-0.193f), wy(0.35f),
                Color.argb(75, 62, 186, 255),
                Color.argb(15, 62, 186, 255),
                Shader.TileMode.CLAMP
            )
            strokeWidth = 10f
        }
        c.drawLine(wx(-0.1926f), wy(0.055f), wx(-0.1926f), wy(0.335f), lanePaint)

        return bmp
    }

    private fun drawPocketHalo(c: Canvas, x: Float, y: Float, radiusM: Float, inner: Int, outer: Int) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    Color.argb(190, Color.red(inner), Color.green(inner), Color.blue(inner)),
                    Color.argb(95, Color.red(outer), Color.green(outer), Color.blue(outer)),
                    Color.argb(0, Color.red(outer), Color.green(outer), Color.blue(outer))
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(cx, cy, r, p)

        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(180, Color.red(inner), Color.green(inner), Color.blue(inner))
        }
        c.drawCircle(cx, cy, r * 0.55f, rim)
    }

    private fun drawWindmillRosette(c: Canvas, x: Float, y: Float, radiusM: Float) {
        val cx = wx(x)
        val cy = wy(y)
        val r = wr(radiusM)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(92, 118, 212, 255)
        }
        c.drawCircle(cx, cy, r, p)
        p.strokeWidth = 1.4f
        p.color = Color.argb(65, 240, 200, 108)
        c.drawCircle(cx, cy, r * 0.68f, p)
    }

    private fun drawAimArc(c: Canvas, cx: Float, cy: Float, r: Float, startDeg: Float, endDeg: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            this.color = color
        }
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, startDeg, endDeg - startDeg, false, p)
    }
}
