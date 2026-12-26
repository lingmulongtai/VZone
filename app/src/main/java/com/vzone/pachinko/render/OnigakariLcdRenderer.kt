package com.vzone.pachinko.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.google.android.filament.Engine
import com.google.android.filament.Texture
import com.vzone.pachinko.R
import com.vzone.pachinko.game.GameLoopState
import com.vzone.pachinko.game.ReserveGrade
import com.vzone.pachinko.game.SpinPhase
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 60 FPS Live Center LCD Renderer embedded directly inside the 3D Filament pachinko board!
 * Composites our anime-cinematic key visuals with real-time spinning 3D-beveled metallic reels,
 * shattering glass shards, crackling lightning arcs, blazing calligraphic Japanese cut-ins,
 * 4 glowing reserve orbs, PUSH climax rings, and right-shooting RUSH/3000/6000 BONUS fireworks.
 */
class OnigakariLcdRenderer(context: Context, private val engine: Engine) {

    companion object {
        private const val LCD_W = 512
        private const val LCD_H = 512
    }

    val texture: Texture

    private val surfaceBmp = Bitmap.createBitmap(LCD_W, LCD_H, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(surfaceBmp)
    private val uploadBuffer = ByteBuffer.allocateDirect(LCD_W * LCD_H * 4)
    private var lastPhase: SpinPhase = SpinPhase.IDLE

    private val bgNormal: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_bg_normal)
    private val bgOni: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_oni_awakening)
    private val bgBeast: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_beast_battle)

    private val dstRect = Rect(0, 0, LCD_W, LCD_H)
    private val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var frameCounter = 0

    init {
        texture = Texture.Builder()
            .width(LCD_W)
            .height(LCD_H)
            .levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(engine)
        // Upload initial crisp frame immediately
        render(GameLoopState(), timeSec = 0f, forceUpload = true)
    }

    fun render(state: GameLoopState, timeSec: Float, forceUpload: Boolean = false) {
        // Update LCD at crisp ~24 FPS (every 3rd 60Hz frame, or immediately on phase transition)
        // for zero frame-time spike even during heavy physics & Bloom rendering.
        frameCounter++
        val phaseChanged = state.phase != lastPhase
        lastPhase = state.phase
        if (!forceUpload && !phaseChanged && frameCounter % 3 != 0) {
            return
        }

        // 1. Anime Cinematic Backdrop Layer
        drawBackdrop(state, timeSec)

        // 2. Dynamic Energy Aura / Speed Lines / Lightning
        drawCinematicEffects(state, timeSec)

        // 3. Giant 3-Digit Metallic Beveled Pachinko Reels
        drawGiantReels(state, timeSec)

        // 4. Dramatic Calligraphic Headlines / 3000 & 6000 BONUS / Right-Shoot Arrows
        drawPhaseGraphics(state, timeSec)

        // 5. Shattering Glass Overlay (擬似連 x2/x3 & Gimmick Crash!)
        if (state.glassShatterFlash > 0.02f) {
            drawGlassShatter(state.glassShatterFlash)
        }

        // 6. Bottom 4 Glowing Reserve Orbs (保留)
        drawReserveBar(state, timeSec)

        // Zero-loop native RGBA8 memcpy directly from Android ARGB_8888 Bitmap (kRGBA_8888 memory order)
        uploadBuffer.clear()
        surfaceBmp.copyPixelsToBuffer(uploadBuffer)
        uploadBuffer.flip()
        texture.setImage(
            engine,
            0,
            Texture.PixelBufferDescriptor(uploadBuffer, Texture.Format.RGBA, Texture.Type.UBYTE)
        )
    }

    fun destroy() {
        engine.destroyTexture(texture)
        surfaceBmp.recycle()
        bgNormal?.recycle()
        bgOni?.recycle()
        bgBeast?.recycle()
    }

    private fun drawBackdrop(state: GameLoopState, timeSec: Float) {
        val activeBmp = when {
            state.phase == SpinPhase.SP_REACH_BATTLE || state.phase == SpinPhase.PUSH_CLIMAX -> bgBeast ?: bgOni ?: bgNormal
            state.isFeverActive || state.phase == SpinPhase.PSEUDO_3 || state.sakiBareFlash > 0.1f -> bgOni ?: bgNormal
            else -> bgNormal
        }

        if (activeBmp != null) {
            // Subtle cinematic zoom pulse during hot scenes
            val zoom = if (state.isFeverActive || state.isHotSpin) 1.04f + 0.03f * sin(timeSec * 8f) else 1.0f
            canvas.save()
            canvas.scale(zoom, zoom, LCD_W * 0.5f, LCD_H * 0.5f)
            canvas.drawBitmap(activeBmp, null, dstRect, imgPaint)
            canvas.restore()
        } else {
            canvas.drawColor(Color.rgb(10, 12, 26))
        }

        // Subtle atmospheric darken scrim so giant numerals & calligraphy always pop with blinding clarity
        val scrimAlpha = when {
            state.isFeverActive -> 65
            state.isHotSpin -> 78
            else -> 115
        }
        fillPaint.shader = null
        fillPaint.color = Color.argb(scrimAlpha, 6, 4, 16)
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
    }

    private fun drawCinematicEffects(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = LCD_H * 0.46f

        // Blazing radial anime speed-lines during PSEUDO_2/3, SP_REACH, PUSH, BONUS, RUSH!
        if (state.isFeverActive || state.isHotSpin || state.phase == SpinPhase.PSEUDO_2 || state.sakiBareFlash > 0.05f) {
            val lineColor = when {
                state.sakiBareFlash > 0.1f -> Color.rgb(255, 36, 78)
                state.phase == SpinPhase.RUSH_ST -> Color.rgb(218, 66, 255)
                state.isFeverActive -> Color.rgb(255, 206, 54)
                state.phase == SpinPhase.SP_REACH_BATTLE -> Color.rgb(110, 215, 255)
                else -> Color.rgb(255, 118, 42)
            }
            strokePaint.color = Color.argb(150, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor))
            strokePaint.strokeWidth = 3.5f
            val rays = 24
            for (k in 0 until rays) {
                val ang = (k * (360.0 / rays) + timeSec * 55.0) * PI / 180.0
                val r0 = 105f + 22f * sin(timeSec * 12f + k)
                val r1 = 340f
                canvas.drawLine(
                    cx + (cos(ang) * r0).toFloat(),
                    cy + (sin(ang) * r0).toFloat(),
                    cx + (cos(ang) * r1).toFloat(),
                    cy + (sin(ang) * r1).toFloat(),
                    strokePaint
                )
            }
        }

        // Crackling lightning bolts during SP Reach / Push / Gimmick Crash
        if (state.phase == SpinPhase.SP_REACH_BATTLE || state.phase == SpinPhase.PUSH_CLIMAX || state.phase == SpinPhase.GIMMICK_CRASH) {
            val boltPath = Path()
            val seed = (timeSec * 18f).toInt()
            boltPath.moveTo(40f + (seed * 37 % 120), 0f)
            var bx = 90f + (seed * 53 % 180)
            var by = 90f
            for (step in 1..5) {
                bx += if ((seed + step) % 2 == 0) 48f else -48f
                by = step * 95f
                boltPath.lineTo(bx.coerceIn(30f, LCD_W - 30f), by)
            }
            strokePaint.color = Color.argb(215, 255, 232, 115)
            strokePaint.strokeWidth = 5f
            canvas.drawPath(boltPath, strokePaint)
        }

        // Crimson 先バレ shockwave ring!
        if (state.sakiBareFlash > 0.02f) {
            val radius = (1f - state.sakiBareFlash) * 320f + 40f
            strokePaint.color = Color.argb((state.sakiBareFlash * 255).toInt(), 255, 20, 62)
            strokePaint.strokeWidth = 14f * state.sakiBareFlash + 2f
            canvas.drawCircle(cx, cy, radius, strokePaint)
        }
    }

    private fun drawGiantReels(state: GameLoopState, timeSec: Float) {
        if (state.phase == SpinPhase.BONUS_PAYOUT || state.phase == SpinPhase.GIMMICK_CRASH) {
            return // Full-screen 3000/6000 BONUS explosion takes over the entire LCD!
        }

        val digits = listOf(state.reelDigits.first, state.reelDigits.second, state.reelDigits.third)
        // Positioned cleanly inside the central Yakumono gold arch window (u in [0.24, 0.76]) with ZERO rail overlap!
        val xs = listOf(LCD_W * 0.315f, LCD_W * 0.500f, LCD_W * 0.685f)
        val baseY = LCD_H * 0.47f

        val isSpinningAll = state.phase == SpinPhase.SPINNING || state.phase == SpinPhase.RUSH_ST
        val isCenterSpin = isSpinningAll || state.phase == SpinPhase.PSEUDO_2 ||
            state.phase == SpinPhase.PSEUDO_3 || state.phase == SpinPhase.SP_REACH_BATTLE

        for (i in 0..2) {
            val spinning = if (i == 1) isCenterSpin else isSpinningAll
            val yJitter = if (spinning) ((state.reelScrollOffset - 0.5f) * 28f) else 0f
            val digit = digits[i]
            val scale = if (i == 1 && state.isHotSpin) 1.10f + 0.04f * sin(timeSec * 14f) else 1.0f

            canvas.save()
            canvas.translate(xs[i], baseY + yJitter)
            canvas.scale(scale, scale)

            // Dark metallic bevel backing behind each huge numeral
            val digitStr = digit.toString()
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
            textPaint.textSize = 116f

            // Heavy outer crimson/obsidian outline
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = 14f
            textPaint.shader = null
            textPaint.color = if (digit == 7 || digit == 3) Color.rgb(92, 6, 22) else Color.rgb(10, 18, 44)
            canvas.drawText(digitStr, 0f, 40f, textPaint)

            // Secondary bright gold rim stroke
            textPaint.strokeWidth = 5.5f
            textPaint.color = if (digit == 7 || digit == 3) Color.rgb(255, 224, 96) else Color.rgb(142, 220, 255)
            canvas.drawText(digitStr, 0f, 40f, textPaint)

            // Rich metallic gradient fill (fiery crimson-gold for 7/3, icy sapphire-silver for even)
            textPaint.style = Paint.Style.FILL
            textPaint.shader = LinearGradient(
                0f, -64f, 0f, 52f,
                if (digit == 7 || digit == 3) {
                    intArrayOf(Color.rgb(255, 250, 180), Color.rgb(255, 162, 24), Color.rgb(232, 18, 52))
                } else {
                    intArrayOf(Color.rgb(235, 250, 255), Color.rgb(92, 188, 255), Color.rgb(28, 72, 178))
                },
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(digitStr, 0f, 40f, textPaint)
            textPaint.shader = null
            canvas.restore()
        }
    }

    private fun drawPhaseGraphics(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f

        when (state.phase) {
            SpinPhase.GIMMICK_CRASH, SpinPhase.BONUS_PAYOUT -> {
                val is6000 = state.bonusTargetBalls >= 6000
                val is3000 = state.bonusTargetBalls >= 3000
                val pulse = 1.0f + 0.05f * sin(timeSec * 16f)

                // Blazing golden sunburst behind 3000 / 6000 numerals
                fillPaint.shader = RadialGradient(
                    cx, LCD_H * 0.44f, 220f,
                    intArrayOf(Color.argb(210, 255, 215, 70), Color.argb(120, 255, 45, 115), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, LCD_H * 0.44f, 220f, fillPaint)
                fillPaint.shader = null

                canvas.save()
                canvas.scale(pulse, pulse, cx, LCD_H * 0.40f)
                drawCalligraphyText(
                    text = if (is6000) "鬼がかり!!" else if (is3000) "鬼がかり!!" else "大当り!!",
                    x = cx,
                    y = 140f,
                    size = 46f,
                    topColor = Color.rgb(255, 252, 195),
                    botColor = Color.rgb(255, 42, 108),
                    outlineColor = Color.rgb(68, 0, 20)
                )
                drawCalligraphyText(
                    text = "${state.bonusTargetBalls}",
                    x = cx,
                    y = 258f,
                    size = 112f,
                    topColor = Color.rgb(255, 255, 215),
                    botColor = Color.rgb(255, 152, 0),
                    outlineColor = Color.rgb(92, 18, 0)
                )
                drawCalligraphyText(
                    text = "BONUS!!",
                    x = cx,
                    y = 316f,
                    size = 46f,
                    topColor = Color.rgb(255, 240, 140),
                    botColor = Color.rgb(255, 72, 130),
                    outlineColor = Color.rgb(48, 0, 24)
                )
                canvas.restore()

                // Right-shoot directional animated chevron bar cleanly above bottom reserve row
                drawRightShootArrowBar(timeSec, y = 432f)
            }

            SpinPhase.RUSH_ST -> {
                drawCalligraphyText(
                    text = "脳が震える RUSH",
                    x = cx,
                    y = 104f,
                    size = 44f,
                    topColor = Color.rgb(255, 215, 255),
                    botColor = Color.rgb(220, 32, 255),
                    outlineColor = Color.rgb(45, 0, 72)
                )
                drawCalligraphyText(
                    text = "ST 残り ${state.rushSpinsLeft} 回",
                    x = cx,
                    y = 158f,
                    size = 34f,
                    topColor = Color.rgb(255, 250, 170),
                    botColor = Color.rgb(255, 165, 20),
                    outlineColor = Color.rgb(48, 12, 0)
                )
                drawRightShootArrowBar(timeSec, y = 402f)
            }

            SpinPhase.PUSH_CLIMAX -> {
                val pScale = 1.0f + 0.08f * sin(timeSec * 22f)
                canvas.save()
                canvas.scale(pScale, pScale, cx, 145f)
                drawCalligraphyText(
                    text = "一撃 PUSH!!",
                    x = cx,
                    y = 148f,
                    size = 64f,
                    topColor = Color.rgb(255, 252, 185),
                    botColor = Color.rgb(255, 26, 68),
                    outlineColor = Color.rgb(75, 0, 16)
                )
                canvas.restore()

                // Countdown progress bar under PUSH prompt
                val barW = 320f * state.pushCountdown
                fillPaint.color = Color.argb(180, 18, 8, 28)
                canvas.drawRoundRect(RectF(cx - 160f, 366f, cx + 160f, 388f), 10f, 10f, fillPaint)
                fillPaint.color = Color.rgb(255, 48, 86)
                canvas.drawRoundRect(RectF(cx - 160f, 366f, cx - 160f + barW, 388f), 10f, 10f, fillPaint)
            }

            else -> {
                if (state.headlineText.isNotEmpty()) {
                    drawCalligraphyText(
                        text = state.headlineText,
                        x = cx,
                        y = 112f,
                        size = 40f,
                        topColor = Color.rgb(255, 248, 185),
                        botColor = if (state.sakiBareFlash > 0.1f || state.phase == SpinPhase.PSEUDO_3) {
                            Color.rgb(255, 28, 72)
                        } else {
                            Color.rgb(255, 168, 28)
                        },
                        outlineColor = Color.rgb(42, 6, 18)
                    )
                }
                if (state.sublineText.isNotEmpty()) {
                    drawCalligraphyText(
                        text = state.sublineText,
                        x = cx,
                        y = 160f,
                        size = 26f,
                        topColor = Color.WHITE,
                        botColor = Color.rgb(165, 228, 255),
                        outlineColor = Color.rgb(12, 18, 42)
                    )
                }
            }
        }
    }

    private fun drawRightShootArrowBar(timeSec: Float, y: Float) {
        val shift = ((timeSec * 120f) % 40f)
        fillPaint.color = Color.argb(190, 48, 10, 18)
        canvas.drawRoundRect(RectF(36f, y - 24f, LCD_W - 36f, y + 20f), 12f, 12f, fillPaint)
        strokePaint.color = Color.rgb(255, 212, 68)
        strokePaint.strokeWidth = 3f
        canvas.drawRoundRect(RectF(36f, y - 24f, LCD_W - 36f, y + 20f), 12f, 12f, strokePaint)

        drawCalligraphyText(
            text = "▶▶ 右打ち!! ▶▶",
            x = LCD_W * 0.5f + (shift - 20f) * 0.35f,
            y = y + 8f,
            size = 30f,
            topColor = Color.rgb(255, 252, 180),
            botColor = Color.rgb(255, 148, 16),
            outlineColor = Color.rgb(64, 8, 0)
        )
    }

    private fun drawGlassShatter(intensity: Float) {
        val cx = LCD_W * 0.5f
        val cy = LCD_H * 0.48f
        val alpha = (intensity * 240).toInt().coerceIn(0, 240)
        strokePaint.color = Color.argb(alpha, 235, 248, 255)
        strokePaint.strokeWidth = 4.5f
        for (k in 0 until 14) {
            val a = (k * 25.7) * PI / 180.0
            val rMid = 95f + (k % 3) * 35f
            val rEnd = 340f
            val p = Path()
            p.moveTo(cx, cy)
            p.lineTo(cx + (cos(a) * rMid).toFloat(), cy + (sin(a) * rMid).toFloat())
            p.lineTo(cx + (cos(a + 0.12) * rEnd).toFloat(), cy + (sin(a + 0.12) * rEnd).toFloat())
            canvas.drawPath(p, strokePaint)
        }
        // Flash veil
        fillPaint.color = Color.argb((intensity * 135).toInt(), 255, 250, 230)
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
    }

    private fun drawReserveBar(state: GameLoopState, timeSec: Float) {
        val cy = LCD_H - 28f
        val startX = LCD_W * 0.5f - 69f
        val step = 46f
        for (slot in 0 until 4) {
            val cx = startX + slot * step
            val grade = state.reserveGrades.getOrNull(slot)
            if (grade == null) {
                fillPaint.color = Color.argb(120, 18, 26, 48)
                canvas.drawCircle(cx, cy, 13f, fillPaint)
                strokePaint.color = Color.argb(110, 95, 130, 190)
                strokePaint.strokeWidth = 2.0f
                canvas.drawCircle(cx, cy, 13f, strokePaint)
            } else {
                val (inner, outer) = when (grade) {
                    ReserveGrade.BLUE -> Color.rgb(120, 232, 255) to Color.rgb(24, 118, 235)
                    ReserveGrade.GREEN -> Color.rgb(140, 255, 195) to Color.rgb(18, 185, 108)
                    ReserveGrade.RED -> Color.rgb(255, 140, 160) to Color.rgb(240, 16, 56)
                    ReserveGrade.GOLD_ONI -> Color.rgb(255, 252, 180) to Color.rgb(255, 162, 12)
                }
                val r = 14.5f + if (grade == ReserveGrade.RED || grade == ReserveGrade.GOLD_ONI) {
                    2.8f * sin(timeSec * 14f)
                } else 0f
                fillPaint.shader = RadialGradient(cx - 3f, cy - 3f, r * 1.3f, inner, outer, Shader.TileMode.CLAMP)
                canvas.drawCircle(cx, cy, r, fillPaint)
                fillPaint.shader = null
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = 2.2f
                canvas.drawCircle(cx, cy, r, strokePaint)
            }
        }
    }

    private fun drawCalligraphyText(
        text: String,
        x: Float,
        y: Float,
        size: Float,
        topColor: Int,
        botColor: Int,
        outlineColor: Int
    ) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textPaint.textSize = size

        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = size * 0.22f
        textPaint.shader = null
        textPaint.color = outlineColor
        canvas.drawText(text, x, y, textPaint)

        textPaint.strokeWidth = size * 0.08f
        textPaint.color = Color.rgb(255, 240, 175)
        canvas.drawText(text, x, y, textPaint)

        textPaint.style = Paint.Style.FILL
        textPaint.shader = LinearGradient(x, y - size, x, y + size * 0.2f, topColor, botColor, Shader.TileMode.CLAMP)
        canvas.drawText(text, x, y, textPaint)
        textPaint.shader = null
    }

    private fun loadScaledDrawable(context: Context, resId: Int): Bitmap? {
        return try {
            val raw = BitmapFactory.decodeResource(context.resources, resId) ?: return null
            val scaled = Bitmap.createScaledBitmap(raw, LCD_W, LCD_H, true)
            if (scaled !== raw) raw.recycle()
            scaled
        } catch (_: Exception) {
            null
        }
    }
}
