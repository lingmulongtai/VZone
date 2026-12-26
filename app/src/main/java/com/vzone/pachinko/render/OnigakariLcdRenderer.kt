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
import androidx.core.content.res.ResourcesCompat
import com.google.android.filament.Engine
import com.google.android.filament.Texture
import com.vzone.pachinko.R
import com.vzone.pachinko.game.GameLoopState
import com.vzone.pachinko.game.MachineId
import com.vzone.pachinko.game.PachinkoMachineCatalog
import com.vzone.pachinko.game.ReserveGrade
import com.vzone.pachinko.game.SpinPhase
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 5-Machine Bespoke High-Dopamine 3D Center LCD Engine ("ドパがき液晶"):
 * Zero Re:Zero visual leakage across machines!
 * - ONIGAKARI_2: Moonlit Castle -> White Leviathan -> Oni Awakening -> Heroine Cut-In -> RUSH Hyperspace
 * - EVA_IMPACT: Tokyo-3 AT-Field Cyber -> Hexagonal AT-Field Shatter -> "ATフィールド全開!!" -> 暴走 RUSH
 * - GARO_GOLD: 24K Wolf-Knight Eclipse -> Molten Gold Makai Slash -> "陰我を断ち斬る!!" -> 神域 RUSH
 * - OCEAN_PARADISE: Sunlit Coral Reef -> Animated 魚群予告 (Fish Swarm!) -> "魚群到来!!" -> 南国 RUSH
 * - NEON_CYBER: Neo-Tokyo Holo-Stage -> Neon Laser Wings -> "絶唱覚醒!!" -> 神速 OVERDRIVE RUSH
 */
class OnigakariLcdRenderer(context: Context, private val engine: Engine) {

    companion object {
        private const val LCD_W = 512
        private const val LCD_H = 512
        private const val PARTICLE_COUNT = 38
    }

    val texture: Texture

    private val surfaceBmp = Bitmap.createBitmap(LCD_W, LCD_H, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(surfaceBmp)
    private val uploadBuffer = ByteBuffer.allocateDirect(LCD_W * LCD_H * 4)
    private var lastPhase: SpinPhase = SpinPhase.IDLE
    private var lastMachine: MachineId = MachineId.ONIGAKARI_2

    private val bgNormal: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_bg_normal)
    private val bgOni: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_oni_awakening)
    private val bgBeast: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_beast_battle)
    private val bgRush: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_rush_hyperspace)
    private val bgCutIn: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_heroine_cutin)
    private val bgEva: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_eva_cyber)
    private val bgGaro: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_garo_sanctuary)
    private val bgOcean: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_ocean_reef)
    private val bgCyber: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_cyber_stage)
    private val bgHanemono: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_hanemono_classic)
    private val bgHaou: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_haou_battle)
    private val bgLupin: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_lupin_heist)
    private val bgSengoku: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_sengoku_zan)
    private val bgStellar: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_stellar_angel)
    private val bgRaijin: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_raijin_god)
    private val bgDragon: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_dragon_phoenix)
    private val bgValkyrie: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_crimson_valkyrie)
    private val bgPharaoh: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_royal_pharaoh)

    private val dstRect = Rect(0, 0, LCD_W, LCD_H)
    private val imgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val displayTypeface: Typeface = runCatching {
        ResourcesCompat.getFont(context, R.font.dela_gothic_one)
    }.getOrNull() ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    private val displayItalicTypeface: Typeface = Typeface.create(displayTypeface, Typeface.ITALIC)

    private val impactTypeface: Typeface = runCatching {
        ResourcesCompat.getFont(context, R.font.reggae_one)
    }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)

    private data class FishPalette(
        val bodyTop: Int,
        val bodyBot: Int,
        val dorsalGlow: Int,
        val finTint: Int,
        val auraCol: Int
    )

    private data class OrbPalette(
        val haloCol: Int,
        val specCol: Int,
        val midCol: Int,
        val deepCol: Int,
        val bounceCol: Int,
        val rimCol: Int
    )

    private data class CalloutStyle(
        val topCol: Int,
        val botCol: Int,
        val outlineCol: Int,
        val ribbonAccent: Int
    )

    private var frameCounter = 0

    init {
        texture = Texture.Builder()
            .width(LCD_W)
            .height(LCD_H)
            .levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(engine)
        render(GameLoopState(), timeSec = 0f, forceUpload = true)
    }

    fun render(state: GameLoopState, timeSec: Float, forceUpload: Boolean = false) {
        frameCounter++
        val changed = state.phase != lastPhase || state.machineId != lastMachine
        lastPhase = state.phase
        lastMachine = state.machineId
        if (!forceUpload && !changed && frameCounter % 3 != 0) {
            return
        }

        if (state.phase == SpinPhase.BLACKOUT_FREEZE) {
            canvas.drawColor(Color.BLACK)
            if (state.phaseElapsed < 0.18f) {
                fillPaint.shader = null
                fillPaint.color = Color.WHITE
                canvas.drawRect(0f, LCD_H * 0.49f, LCD_W.toFloat(), LCD_H * 0.51f, fillPaint)
            }
            uploadFrame()
            return
        }

        drawBackdrop(state, timeSec)
        drawCinematicEffects(state, timeSec)
        drawLcdParticles(state, timeSec)

        // Ocean Paradise iconic "魚群予告" (Animated Fish Swarm streaming across the reef LCD!)
        if (state.fishSwarmProgress > 0.01f) {
            drawFishSwarm(state.fishSwarmProgress, timeSec)
        }

        // Machine-specific 激アツ Cut-In (NEVER leaks Re:Zero text/art into other machines!)
        if (state.cutInFlash > 0.05f) {
            drawMachineSpecificCutIn(state, timeSec)
        }

        drawGiantReels(state, timeSec)
        drawPhaseGraphics(state, timeSec)

        if (state.glassShatterFlash > 0.02f) {
            drawGlassShatter(state.glassShatterFlash)
        }

        drawReserveTray(state, timeSec)
        uploadFrame()
    }

    private fun uploadFrame() {
        uploadBuffer.clear()
        surfaceBmp.copyPixelsToBuffer(uploadBuffer)
        uploadBuffer.flip()
        @Suppress("DEPRECATION") // Filament 1.82.0 Texture.setImage still requires Texture.PixelBufferDescriptor
        val descriptor = Texture.PixelBufferDescriptor(uploadBuffer, Texture.Format.RGBA, Texture.Type.UBYTE)
        texture.setImage(engine, 0, descriptor)
    }

    fun destroy() {
        engine.destroyTexture(texture)
        surfaceBmp.recycle()
        listOf(bgNormal, bgOni, bgBeast, bgRush, bgCutIn, bgEva, bgGaro, bgOcean, bgCyber, bgHanemono, bgHaou, bgLupin, bgSengoku, bgStellar, bgRaijin, bgDragon, bgValkyrie, bgPharaoh).forEach { it?.recycle() }
    }

    private fun drawBackdrop(state: GameLoopState, timeSec: Float) {
        // Strict per-machine visual identity — zero cross-machine fallback leakage!
        val activeBmp = when (state.machineId) {
            MachineId.ONIGAKARI_2 -> when {
                state.phase == SpinPhase.RUSH_ST -> bgRush ?: bgNormal
                state.phase == SpinPhase.SP_REACH_BATTLE || state.phase == SpinPhase.PUSH_CLIMAX -> bgBeast ?: bgOni
                state.isFeverActive || state.phase == SpinPhase.PSEUDO_3 || state.sakiBareFlash > 0.1f -> bgOni ?: bgNormal
                else -> bgNormal
            }
            MachineId.EVA_IMPACT -> bgEva ?: bgRush
            MachineId.GARO_GOLD -> bgGaro ?: bgOni
            MachineId.OCEAN_PARADISE -> bgOcean ?: bgNormal
            MachineId.NEON_CYBER -> if (state.phase == SpinPhase.RUSH_ST) bgRush ?: bgCyber else bgCyber
            MachineId.HANEMONO_CLASSIC -> bgHanemono ?: bgNormal
            MachineId.HAOU_FIST -> bgHaou ?: bgOni
            MachineId.LUPIN_TRIGGER -> bgLupin ?: bgGaro
            MachineId.SENGOKU_ZAN -> bgSengoku ?: bgGaro
            MachineId.STELLAR_ANGEL -> bgStellar ?: bgNormal
            MachineId.RAIJIN_GOD -> bgRaijin ?: bgCyber
            MachineId.DRAGON_PHOENIX -> bgDragon ?: bgGaro
            MachineId.CRIMSON_VALKYRIE -> bgValkyrie ?: bgCyber
            MachineId.ROYAL_PHARAOH -> bgPharaoh ?: bgHanemono ?: bgGaro
        }

        if (activeBmp != null) {
            val zoom = if (state.isFeverActive || state.isHotSpin) 1.07f + 0.04f * sin(timeSec * 9f) else 1.01f
            canvas.save()
            canvas.scale(zoom, zoom, LCD_W * 0.5f, LCD_H * 0.5f)
            canvas.drawBitmap(activeBmp, null, dstRect, imgPaint)
            canvas.restore()
        } else {
            canvas.drawColor(Color.rgb(10, 12, 26))
        }

        // Dynamic phase color tint for non-Onigakari machines during SP / FEVER so every stage shifts mood vividly!
        if (state.machineId != MachineId.ONIGAKARI_2 && (state.isFeverActive || state.isHotSpin)) {
            val tint = when (state.machineId) {
                MachineId.EVA_IMPACT -> Color.argb(65, 42, 255, 118)
                MachineId.GARO_GOLD -> Color.argb(72, 255, 165, 16)
                MachineId.OCEAN_PARADISE -> Color.argb(65, 255, 130, 32)
                MachineId.NEON_CYBER -> Color.argb(70, 255, 24, 150)
                MachineId.HANEMONO_CLASSIC -> Color.argb(66, 255, 198, 52)
                MachineId.HAOU_FIST -> Color.argb(76, 255, 58, 22)
                MachineId.LUPIN_TRIGGER -> Color.argb(68, 28, 232, 150)
                MachineId.SENGOKU_ZAN -> Color.argb(76, 255, 42, 74)
                MachineId.STELLAR_ANGEL -> Color.argb(68, 72, 168, 255)
                MachineId.RAIJIN_GOD -> Color.argb(76, 36, 232, 255)
                MachineId.DRAGON_PHOENIX -> Color.argb(76, 255, 186, 36)
                MachineId.CRIMSON_VALKYRIE -> Color.argb(78, 255, 32, 74)
                MachineId.ROYAL_PHARAOH -> Color.argb(70, 255, 206, 56)
                MachineId.ONIGAKARI_2 -> Color.TRANSPARENT
            }
            fillPaint.shader = null
            fillPaint.color = tint
            canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
        }

        val scrimAlpha = when {
            state.isFeverActive -> 48
            state.isHotSpin -> 68
            else -> 88
        }
        fillPaint.shader = null
        fillPaint.color = Color.argb(scrimAlpha, 6, 4, 16)
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
    }

    /**
     * Iconic Sanyo Umi Monogatari style 魚群予告:
     * 42 layered tropical fish (turquoise, sunlit gold, coral-orange, neon-cyan) with glowing dorsal
     * highlights, animated sweeping fins, and 28 sparkling rising water bubbles streaming diagonally
     * right-to-left across the entire reef LCD.
     */
    private fun drawFishSwarm(progress: Float, timeSec: Float) {
        val p = progress.coerceIn(0f, 1f)
        val schoolCenterX = (LCD_W + 210f) - p * (LCD_W + 440f)
        val schoolCenterY = 215f + p * 85f

        // Subtle sunlit aqua-gold underwater current wake illuminating the reef as the school sweeps through
        fillPaint.shader = RadialGradient(
            schoolCenterX, schoolCenterY, 270f,
            intArrayOf(
                Color.argb(85, 86, 245, 255),
                Color.argb(42, 255, 214, 96),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(schoolCenterX, schoolCenterY, 270f, fillPaint)
        fillPaint.shader = null

        // 28 sparkling rising water bubbles across the reef
        for (b in 0 until 28) {
            val seed = (b * 1.6180339f) % 1f
            val bxBase = ((b * 97 + 43) % (LCD_W - 44)) + 22f
            val bx = bxBase + sin(timeSec * (3.2f + (b % 4) * 0.65f) + b * 1.7f) * (7f + (b % 3) * 3f)
            val riseSpeed = 110f + (b % 5) * 34f
            val by = LCD_H - ((timeSec * riseSpeed + p * 260f + b * 61f) % (LCD_H + 36f)) + 18f
            val br = 3.2f + seed * 6.8f
            val bAlpha = (155 + (b % 4) * 24).coerceAtMost(235)

            fillPaint.shader = RadialGradient(
                bx - br * 0.3f, by - br * 0.3f, br * 1.2f,
                intArrayOf(
                    Color.argb((bAlpha * 0.65f).toInt(), 240, 255, 255),
                    Color.argb((bAlpha * 0.25f).toInt(), 92, 238, 255),
                    Color.argb((bAlpha * 0.08f).toInt(), 30, 175, 235)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(bx, by, br, fillPaint)
            fillPaint.shader = null

            strokePaint.color = Color.argb(bAlpha, 212, 252, 255)
            strokePaint.strokeWidth = 1.4f
            canvas.drawCircle(bx, by, br, strokePaint)

            // Crisp bubble specular sparkle
            fillPaint.color = Color.argb(240, 255, 255, 255)
            canvas.drawCircle(bx - br * 0.34f, by - br * 0.34f, (br * 0.28f).coerceAtLeast(1.1f), fillPaint)
            if (b % 4 == 0) {
                // 4-point sparkle glint on hero bubbles
                val glintR = br * 0.72f
                strokePaint.color = Color.argb(215, 255, 254, 215)
                strokePaint.strokeWidth = 1.2f
                canvas.drawLine(bx - glintR, by, bx + glintR, by, strokePaint)
                canvas.drawLine(bx, by - glintR, bx, by + glintR, strokePaint)
            }
        }

        // 42 dense diagonal tropical fish layered back-to-front for rich 3D reef depth
        val fishBodyPath = Path()
        val fishTailPath = Path()
        val dorsalFinPath = Path()
        val ventralFinPath = Path()
        val dorsalHighlightPath = Path()

        for (i in 0 until 42) {
            // Layer 0 (0..13): far depth, Layer 1 (14..29): mid-school, Layer 2 (30..41): hero foreground
            val layer = when {
                i < 14 -> 0
                i < 30 -> 1
                else -> 2
            }
            val depthScale = when (layer) {
                0 -> 0.72f + (i % 3) * 0.06f
                1 -> 0.96f + (i % 4) * 0.07f
                else -> 1.18f + (i % 3) * 0.11f
            }
            val depthAlpha = when (layer) {
                0 -> 185
                1 -> 232
                else -> 255
            }

            // Organic dense diagonal oval school formation (tight, unmistakable 魚群 stream!)
            val h1 = sin(i * 12.9898f + 1.3f) * 43758.5453f
            val u = (h1 - kotlin.math.floor(h1.toDouble()).toFloat()) * 2f - 1f // -1..1 along stream
            val h2 = sin(i * 78.233f + 4.7f) * 19341.1234f
            val v = (h2 - kotlin.math.floor(h2.toDouble()).toFloat()) * 2f - 1f // -1..1 across stream

            val streamAlong = u * 185f + (i % 7 - 3) * 18f
            val streamAcross = v * 122f + (i % 5 - 2) * 14f
            val wag = sin(timeSec * (11f + (i % 4) * 2.2f) + i * 0.9f)
            val fx = schoolCenterX + streamAlong + wag * 5f
            // Diagonal right-to-left stream angle (upper-right descending smoothly toward lower-left)
            val fy = schoolCenterY - streamAlong * 0.34f + streamAcross + sin(timeSec * 8.5f + i * 1.15f) * 10f

            if (fx < -65f || fx > LCD_W + 65f || fy < 40f || fy > LCD_H - 55f) continue

            // 4 vibrant tropical colorways: Turquoise, Sunlit Gold, Coral-Orange, Neon-Cyan
            val pal = when (i % 4) {
                0 -> FishPalette(
                    bodyTop = Color.argb(depthAlpha, 42, 244, 224),
                    bodyBot = Color.argb(depthAlpha, 4, 134, 168),
                    dorsalGlow = Color.argb(depthAlpha, 206, 255, 250),
                    finTint = Color.argb((depthAlpha * 0.88f).toInt(), 92, 255, 240),
                    auraCol = Color.argb((depthAlpha * 0.32f).toInt(), 38, 248, 232)
                )
                1 -> FishPalette(
                    bodyTop = Color.argb(depthAlpha, 255, 230, 82),
                    bodyBot = Color.argb(depthAlpha, 232, 128, 12),
                    dorsalGlow = Color.argb(depthAlpha, 255, 254, 210),
                    finTint = Color.argb((depthAlpha * 0.90f).toInt(), 255, 198, 46),
                    auraCol = Color.argb((depthAlpha * 0.36f).toInt(), 255, 224, 72)
                )
                2 -> FishPalette(
                    bodyTop = Color.argb(depthAlpha, 255, 136, 62),
                    bodyBot = Color.argb(depthAlpha, 214, 48, 28),
                    dorsalGlow = Color.argb(depthAlpha, 255, 228, 178),
                    finTint = Color.argb((depthAlpha * 0.88f).toInt(), 255, 168, 86),
                    auraCol = Color.argb((depthAlpha * 0.32f).toInt(), 255, 120, 48)
                )
                else -> FishPalette(
                    bodyTop = Color.argb(depthAlpha, 68, 244, 255),
                    bodyBot = Color.argb(depthAlpha, 12, 118, 236),
                    dorsalGlow = Color.argb(depthAlpha, 226, 254, 255),
                    finTint = Color.argb((depthAlpha * 0.88f).toInt(), 118, 248, 255),
                    auraCol = Color.argb((depthAlpha * 0.34f).toInt(), 46, 236, 255)
                )
            }
            val (bodyTop, bodyBot, dorsalGlow, finTint, auraCol) = pal

            val halfLen = 19.5f * depthScale
            val halfH = 9.5f * depthScale
            val tailWag = sin(timeSec * 22f + i * 1.4f) * 3.8f * depthScale

            canvas.save()
            canvas.translate(fx, fy)
            // Nose points diagonally slightly down-left along stream direction
            canvas.rotate(-16f + wag * 4.5f)

            // Bioluminescent fish aura
            fillPaint.shader = RadialGradient(
                0f, 0f, halfLen * 1.45f,
                intArrayOf(auraCol, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, halfLen * 1.45f, fillPaint)
            fillPaint.shader = null

            // Sweeping dorsal & ventral fins
            dorsalFinPath.reset()
            dorsalFinPath.moveTo(-halfLen * 0.25f, -halfH * 0.78f)
            dorsalFinPath.quadTo(halfLen * 0.25f, -halfH * 1.85f, halfLen * 0.72f, -halfH * 0.55f)
            dorsalFinPath.lineTo(halfLen * 0.15f, -halfH * 0.45f)
            dorsalFinPath.close()

            ventralFinPath.reset()
            ventralFinPath.moveTo(-halfLen * 0.10f, halfH * 0.72f)
            ventralFinPath.quadTo(halfLen * 0.28f, halfH * 1.65f, halfLen * 0.62f, halfH * 0.55f)
            ventralFinPath.lineTo(halfLen * 0.10f, halfH * 0.42f)
            ventralFinPath.close()

            fillPaint.color = finTint
            canvas.drawPath(dorsalFinPath, fillPaint)
            canvas.drawPath(ventralFinPath, fillPaint)

            // Sweeping forked caudal tail fin
            fishTailPath.reset()
            fishTailPath.moveTo(halfLen * 0.72f, 0f)
            fishTailPath.quadTo(halfLen * 1.25f, -halfH * 0.65f + tailWag * 0.5f, halfLen * 1.56f, -halfH * 1.22f + tailWag)
            fishTailPath.lineTo(halfLen * 1.18f, tailWag * 0.45f)
            fishTailPath.lineTo(halfLen * 1.56f, halfH * 1.22f + tailWag)
            fishTailPath.quadTo(halfLen * 1.25f, halfH * 0.65f + tailWag * 0.5f, halfLen * 0.72f, 0f)
            fishTailPath.close()
            fillPaint.color = finTint
            canvas.drawPath(fishTailPath, fillPaint)

            // Sleek tropical fish body silhouette with top-to-bottom reef lighting gradient
            fishBodyPath.reset()
            fishBodyPath.moveTo(-halfLen, 0f)
            fishBodyPath.quadTo(-halfLen * 0.15f, -halfH * 1.22f, halfLen * 0.84f, 0f)
            fishBodyPath.quadTo(-halfLen * 0.15f, halfH * 1.18f, -halfLen, 0f)
            fishBodyPath.close()

            fillPaint.shader = LinearGradient(
                0f, -halfH, 0f, halfH,
                bodyTop, bodyBot,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(fishBodyPath, fillPaint)
            fillPaint.shader = null

            // Glowing dorsal highlight ridge along the upper back
            dorsalHighlightPath.reset()
            dorsalHighlightPath.moveTo(-halfLen * 0.68f, -halfH * 0.22f)
            dorsalHighlightPath.quadTo(-halfLen * 0.05f, -halfH * 0.88f, halfLen * 0.54f, -halfH * 0.18f)
            strokePaint.color = dorsalGlow
            strokePaint.strokeWidth = 2.4f * depthScale
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(dorsalHighlightPath, strokePaint)

            // Crisp tropical eye + white glint on mid & foreground fish
            if (layer >= 1) {
                val eyeX = -halfLen * 0.54f
                val eyeY = -halfH * 0.12f
                val eyeR = 2.0f * depthScale
                fillPaint.color = Color.argb(depthAlpha, 8, 20, 42)
                canvas.drawCircle(eyeX, eyeY, eyeR, fillPaint)
                fillPaint.color = Color.argb(depthAlpha, 255, 255, 255)
                canvas.drawCircle(eyeX - eyeR * 0.35f, eyeY - eyeR * 0.35f, eyeR * 0.42f, fillPaint)
            }

            canvas.restore()
        }
    }

    private fun drawMachineSpecificCutIn(state: GameLoopState, timeSec: Float) {
        val m = PachinkoMachineCatalog.byId(state.machineId)
        val intensity = state.cutInFlash.coerceIn(0f, 1f)
        val alpha = (intensity * 235f).toInt().coerceIn(0, 235)
        val slide = (1f - intensity) * 45f

        val cutPath = Path().apply {
            moveTo(0f, 128f - slide * 0.3f)
            lineTo(LCD_W.toFloat(), 84f - slide * 0.3f)
            lineTo(LCD_W.toFloat(), 328f + slide * 0.3f)
            lineTo(0f, 372f + slide * 0.3f)
            close()
        }

        canvas.save()
        canvas.clipPath(cutPath)
        when (state.machineId) {
            MachineId.ONIGAKARI_2 -> {
                bgCutIn?.let {
                    imgPaint.alpha = alpha
                    canvas.drawBitmap(it, null, Rect(0, 60, LCD_W, 400), imgPaint)
                    imgPaint.alpha = 255
                }
            }
            MachineId.EVA_IMPACT -> {
                // Glowing octagonal AT-Field energy wall burst!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 230f, 240f,
                    intArrayOf(Color.argb(alpha, 255, 195, 50), Color.argb(alpha, 32, 255, 118), Color.argb(alpha, 56, 16, 118)),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
                strokePaint.color = Color.argb(alpha, 255, 224, 96)
                strokePaint.strokeWidth = 6f
                for (r in listOf(65f, 115f, 165f)) {
                    val hex = Path()
                    for (k in 0..6) {
                        val a = (k * 60.0 + timeSec * 45.0) * PI / 180.0
                        val hx = LCD_W * 0.5f + (cos(a) * r).toFloat()
                        val hy = 225f + (sin(a) * r).toFloat()
                        if (k == 0) hex.moveTo(hx, hy) else hex.lineTo(hx, hy)
                    }
                    canvas.drawPath(hex, strokePaint)
                }
            }
            MachineId.GARO_GOLD -> {
                fillPaint.shader = LinearGradient(
                    0f, 90f, LCD_W.toFloat(), 360f,
                    intArrayOf(Color.argb(alpha, 120, 12, 16), Color.argb(alpha, 255, 195, 24), Color.argb(alpha, 95, 8, 12)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.OCEAN_PARADISE -> {
                fillPaint.shader = LinearGradient(
                    0f, 90f, LCD_W.toFloat(), 360f,
                    intArrayOf(Color.argb(alpha, 12, 165, 245), Color.argb(alpha, 255, 138, 32), Color.argb(alpha, 255, 232, 95)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.NEON_CYBER -> {
                fillPaint.shader = LinearGradient(
                    0f, 90f, LCD_W.toFloat(), 360f,
                    intArrayOf(Color.argb(alpha, 0, 224, 255), Color.argb(alpha, 255, 28, 156), Color.argb(alpha, 82, 18, 175)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.HANEMONO_CLASSIC -> {
                // Vintage Art-Deco Emerald-Velvet & Molten Antique Brass spotlight burst!
                fillPaint.shader = LinearGradient(
                    0f, 90f, LCD_W.toFloat(), 360f,
                    intArrayOf(Color.argb(alpha, 24, 148, 92), Color.argb(alpha, 255, 206, 68), Color.argb(alpha, 132, 24, 34)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.HAOU_FIST -> {
                // Blazing Seven-Star Crimson-Orange Martial Shockwave!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 225f, 245f,
                    intArrayOf(Color.argb(alpha, 255, 232, 118), Color.argb(alpha, 255, 68, 20), Color.argb(alpha, 96, 8, 8)),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.LUPIN_TRIGGER -> {
                // Monte-Carlo Emerald Diamond Spotlight & 24K Gold Vault Sweep!
                fillPaint.shader = LinearGradient(
                    0f, 90f, LCD_W.toFloat(), 360f,
                    intArrayOf(Color.argb(alpha, 12, 178, 118), Color.argb(alpha, 255, 218, 72), Color.argb(alpha, 14, 108, 82)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.SENGOKU_ZAN -> {
                // Sengoku Urushi Crimson Katana Flash & Antique Gold-Leaf Makie Slash!
                fillPaint.shader = LinearGradient(
                    0f, 70f, LCD_W.toFloat(), 390f,
                    intArrayOf(Color.argb(alpha, 168, 12, 28), Color.argb(alpha, 255, 216, 78), Color.argb(alpha, 228, 28, 56)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.STELLAR_ANGEL -> {
                // Celestial Cathedral Sapphire & Rose-Gold Seraphic Aurora Sweep!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 225f, 245f,
                    intArrayOf(Color.argb(alpha, 255, 240, 248), Color.argb(alpha, 82, 174, 255), Color.argb(alpha, 18, 34, 96)),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.RAIJIN_GOD -> {
                // Blazing High-Voltage Cyan-Violet Thunderbolt Surge!
                fillPaint.shader = LinearGradient(
                    0f, 70f, LCD_W.toFloat(), 390f,
                    intArrayOf(Color.argb(alpha, 24, 232, 255), Color.argb(alpha, 255, 232, 92), Color.argb(alpha, 188, 52, 255)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.DRAGON_PHOENIX -> {
                // Imperial Dragon-Crimson & Jade-Phoenix 24K Gold Millennium Halo!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 225f, 250f,
                    intArrayOf(Color.argb(alpha, 255, 244, 168), Color.argb(alpha, 255, 58, 42), Color.argb(alpha, 18, 138, 108)),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.CRIMSON_VALKYRIE -> {
                // Orbital Crimson-Ruby Plasma Wings & Liquid Platinum Shockwave!
                fillPaint.shader = LinearGradient(
                    0f, 70f, LCD_W.toFloat(), 390f,
                    intArrayOf(Color.argb(alpha, 255, 28, 76), Color.argb(alpha, 238, 246, 255), Color.argb(alpha, 184, 12, 52)),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.ROYAL_PHARAOH -> {
                // Royal Lapis-Sapphire & 24K Egyptian Gold Sunburst Vault!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 225f, 250f,
                    intArrayOf(Color.argb(alpha, 255, 238, 134), Color.argb(alpha, 34, 228, 244), Color.argb(alpha, 14, 28, 92)),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
        }
        canvas.restore()

        strokePaint.strokeWidth = 7f
        strokePaint.color = when (state.machineId) {
            MachineId.EVA_IMPACT -> Color.argb(alpha, 82, 255, 148)
            MachineId.OCEAN_PARADISE -> Color.argb(alpha, 128, 248, 255)
            MachineId.NEON_CYBER -> Color.argb(alpha, 48, 246, 255)
            else -> Color.argb(alpha, 255, 234, 118)
        }
        canvas.drawPath(cutPath, strokePaint)
    }

    private fun drawLcdParticles(state: GameLoopState, timeSec: Float) {
        val intense = state.isFeverActive || state.isHotSpin || state.sakiBareFlash > 0.08f
        val count = if (intense) PARTICLE_COUNT else 16
        fillPaint.shader = null
        for (i in 0 until count) {
            val seed = i * 1.6180339f
            val speed = if (intense) 160f + (i % 5) * 44f else 40f + (i % 4) * 14f
            val py = ((LCD_H - ((timeSec * speed + i * 73f) % (LCD_H + 40f))) + 20f)
            val px = ((sin(seed * 7.3f + timeSec * (1.2f + (i % 3) * 0.5f)) * 0.45f + 0.5f) * LCD_W)
            val radius = if (intense) 3.5f + (i % 4) * 2.2f else 2.4f + (i % 3) * 1.4f
            fillPaint.color = when {
                state.rainbowStrobe -> Color.HSVToColor(225, floatArrayOf((timeSec * 260f + i * 28f) % 360f, 0.92f, 1.0f))
                state.sakiBareFlash > 0.08f -> Color.argb(230, 255, 36 + (i % 4) * 35, 72)
                state.isFeverActive -> Color.argb(225, 255, 215, 65)
                state.machineId == MachineId.EVA_IMPACT -> Color.argb(185, 58, 255, 130)
                state.machineId == MachineId.GARO_GOLD -> Color.argb(195, 255, 206, 56)
                state.machineId == MachineId.OCEAN_PARADISE -> Color.argb(185, 170, 248, 255)
                state.machineId == MachineId.NEON_CYBER -> Color.argb(195, 255, 68, 198)
                state.machineId == MachineId.LUPIN_TRIGGER -> Color.argb(200, 44, 248, 168)
                state.machineId == MachineId.SENGOKU_ZAN -> Color.argb(210, 255, 134, 164)
                state.machineId == MachineId.STELLAR_ANGEL -> Color.argb(215, 148, 212, 255)
                state.machineId == MachineId.HAOU_FIST -> Color.argb(210, 255, 108, 42)
                state.machineId == MachineId.HANEMONO_CLASSIC -> Color.argb(200, 56, 236, 152)
                state.machineId == MachineId.RAIJIN_GOD -> Color.argb(215, 42, 238, 255)
                state.machineId == MachineId.DRAGON_PHOENIX -> Color.argb(215, 48, 244, 174)
                state.machineId == MachineId.CRIMSON_VALKYRIE -> Color.argb(218, 255, 48, 96)
                state.machineId == MachineId.ROYAL_PHARAOH -> Color.argb(215, 255, 214, 72)
                else -> Color.argb(150, 255, 175, 225)
            }
            canvas.drawCircle(px, py, radius, fillPaint)
        }
    }

    private fun drawCinematicEffects(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = LCD_H * 0.46f

        if (state.isFeverActive || state.isHotSpin || state.phase == SpinPhase.PSEUDO_2 || state.sakiBareFlash > 0.05f) {
            val rays = 28
            strokePaint.strokeWidth = 3.8f
            for (k in 0 until rays) {
                val lineColor = when {
                    state.rainbowStrobe -> Color.HSVToColor(200, floatArrayOf((timeSec * 300f + k * 14f) % 360f, 0.95f, 1.0f))
                    state.sakiBareFlash > 0.1f -> Color.argb(185, 255, 28, 68)
                    state.phase == SpinPhase.RUSH_ST -> when (state.machineId) {
                        MachineId.EVA_IMPACT -> Color.argb(175, 52, 255, 132)
                        MachineId.GARO_GOLD -> Color.argb(180, 255, 206, 56)
                        MachineId.OCEAN_PARADISE -> Color.argb(175, 86, 242, 255)
                        MachineId.NEON_CYBER -> Color.argb(175, 28, 242, 255)
                        MachineId.HANEMONO_CLASSIC -> Color.argb(175, 58, 234, 156)
                        MachineId.HAOU_FIST -> Color.argb(180, 255, 84, 34)
                        MachineId.LUPIN_TRIGGER -> Color.argb(178, 42, 244, 164)
                        MachineId.SENGOKU_ZAN -> Color.argb(180, 255, 56, 84)
                        MachineId.STELLAR_ANGEL -> Color.argb(178, 96, 188, 255)
                        MachineId.RAIJIN_GOD -> Color.argb(182, 38, 238, 255)
                        MachineId.DRAGON_PHOENIX -> Color.argb(180, 44, 244, 172)
                        MachineId.CRIMSON_VALKYRIE -> Color.argb(185, 255, 42, 92)
                        MachineId.ROYAL_PHARAOH -> Color.argb(182, 255, 214, 68)
                        MachineId.ONIGAKARI_2 -> Color.argb(170, 224, 68, 255)
                    }
                    state.isFeverActive -> Color.argb(180, 255, 212, 54)
                    state.machineId == MachineId.EVA_IMPACT -> Color.argb(175, 52, 255, 132)
                    state.machineId == MachineId.OCEAN_PARADISE -> Color.argb(175, 255, 196, 62)
                    state.machineId == MachineId.NEON_CYBER -> Color.argb(175, 0, 238, 255)
                    else -> Color.argb(155, 255, 128, 42)
                }
                strokePaint.color = lineColor
                val ang = (k * (360.0 / rays) + timeSec * 68.0) * PI / 180.0
                val r0 = 96f + 22f * sin(timeSec * 14f + k)
                val r1 = 350f
                canvas.drawLine(
                    cx + (cos(ang) * r0).toFloat(),
                    cy + (sin(ang) * r0).toFloat(),
                    cx + (cos(ang) * r1).toFloat(),
                    cy + (sin(ang) * r1).toFloat(),
                    strokePaint
                )
            }
        }

        if (state.phase == SpinPhase.SP_REACH_BATTLE || state.phase == SpinPhase.PUSH_CLIMAX ||
            state.phase == SpinPhase.GIMMICK_CRASH || state.phase == SpinPhase.BONUS_UPGRADE
        ) {
            val boltPath = Path()
            val seed = (timeSec * 20f).toInt()
            boltPath.moveTo(40f + (seed * 37 % 120), 0f)
            var bx = 90f + (seed * 53 % 180)
            var by = 90f
            for (step in 1..5) {
                bx += if ((seed + step) % 2 == 0) 52f else -52f
                by = step * 95f
                boltPath.lineTo(bx.coerceIn(30f, LCD_W - 30f), by)
            }
            strokePaint.color = when (state.machineId) {
                MachineId.EVA_IMPACT -> Color.argb(235, 82, 255, 145)
                MachineId.NEON_CYBER -> Color.argb(235, 42, 245, 255)
                else -> Color.argb(230, 255, 236, 118)
            }
            strokePaint.strokeWidth = 5.5f
            canvas.drawPath(boltPath, strokePaint)
        }

        if (state.sakiBareFlash > 0.02f) {
            val radius = (1f - state.sakiBareFlash) * 330f + 36f
            strokePaint.color = Color.argb((state.sakiBareFlash * 255).toInt(), 255, 18, 58)
            strokePaint.strokeWidth = 15f * state.sakiBareFlash + 2f
            canvas.drawCircle(cx, cy, radius, strokePaint)
        }
    }

    private fun drawGiantReels(state: GameLoopState, timeSec: Float) {
        if (state.phase == SpinPhase.BONUS_PAYOUT || state.phase == SpinPhase.GIMMICK_CRASH ||
            state.phase == SpinPhase.BONUS_UPGRADE
        ) {
            return
        }

        val digits = listOf(state.reelDigits.first, state.reelDigits.second, state.reelDigits.third)
        val xs = listOf(LCD_W * 0.22f, LCD_W * 0.50f, LCD_W * 0.78f)
        // During RUSH_ST, lower reel centerline & clip cleanly below "ST 残り XX 回" (y=176) so ghost digits NEVER collide!
        val isRush = state.phase == SpinPhase.RUSH_ST
        val baseY = if (isRush) LCD_H * 0.555f else LCD_H * 0.50f
        val clipTop = if (isRush) 178f else baseY - 106f
        val clipBot = if (isRush) 372f else baseY + 106f

        val isSpinningAll = state.phase == SpinPhase.SPINNING || state.phase == SpinPhase.RUSH_ST
        val isCenterSpin = isSpinningAll || state.phase == SpinPhase.PSEUDO_2 ||
            state.phase == SpinPhase.PSEUDO_3 || state.phase == SpinPhase.SP_REACH_BATTLE

        for (i in 0..2) {
            val spinning = if (i == 1) isCenterSpin else isSpinningAll
            val scrollY = if (spinning) ((state.reelScrollOffset - 0.5f) * (if (isRush) 64f else 86f)) else 0f
            val digit = digits[i]
            val scale = if (i == 1 && state.isHotSpin) 1.13f + 0.05f * sin(timeSec * 15f) else if (isRush) 0.90f else 1.0f

            canvas.save()
            canvas.clipRect(xs[i] - 78f, clipTop, xs[i] + 78f, clipBot)
            if (spinning && !isRush) {
                val prevDigit = ((digit + 7) % 9) + 1
                val nextDigit = (digit % 9) + 1
                drawSingleReelDigit(prevDigit, xs[i], baseY + scrollY - 126f, scale * 0.85f, alpha = 85, state.machineId, timeSec)
                drawSingleReelDigit(nextDigit, xs[i], baseY + scrollY + 126f, scale * 0.85f, alpha = 85, state.machineId, timeSec)
            }
            drawSingleReelDigit(digit, xs[i], baseY + scrollY, scale, alpha = 255, state.machineId, timeSec)
            canvas.restore()
        }
    }

    /**
     * 5-Layer 3D Beveled Japanese Pachinko Reel Figure (Gemini Cycle 10 #3):
     * 1. Extruded drop-shadow depth offset
     * 2. Pitch-dark outer armor contour
     * 3. Metallic 24K Gold / Platinum beveled rim gradient
     * 4. Fiery multi-stop core fill
     * 5. Animated diagonal gloss light-sweep shining across the figure!
     */
    private fun drawSingleReelDigit(
        digit: Int,
        x: Float,
        y: Float,
        scale: Float,
        alpha: Int,
        machineId: MachineId,
        timeSec: Float
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)

        val digitStr = digit.toString()
        val isOdd = digit % 2 == 1
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND
        textPaint.typeface = when (machineId) {
            MachineId.EVA_IMPACT, MachineId.NEON_CYBER -> displayItalicTypeface
            else -> displayTypeface
        }
        textPaint.textSize = fitTextSize(digitStr, 142f, 134f, strokeFactor = 0.16f)

        // Layer 1: Extruded 3D drop shadow off LCD backdrop
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = 20f
        textPaint.shader = null
        textPaint.color = Color.argb((alpha * 0.72f).toInt(), 4, 2, 10)
        canvas.drawText(digitStr, 4f, 57f, textPaint)

        // Layer 2: Heavy pitch-dark armor outline
        textPaint.strokeWidth = 18f
        textPaint.color = when {
            machineId == MachineId.EVA_IMPACT -> Color.argb(alpha, 24, 4, 52)
            machineId == MachineId.OCEAN_PARADISE -> Color.argb(alpha, 6, 30, 74)
            machineId == MachineId.NEON_CYBER -> Color.argb(alpha, 18, 4, 46)
            isOdd -> Color.argb(alpha, 72, 4, 14)
            else -> Color.argb(alpha, 8, 14, 38)
        }
        canvas.drawText(digitStr, 0f, 50f, textPaint)

        // Layer 3: Sculpted metallic 24K Gold / Platinum beveled rim gradient
        textPaint.strokeWidth = 8.5f
        val rimColors = when {
            machineId == MachineId.EVA_IMPACT && isOdd ->
                intArrayOf(Color.argb(alpha, 232, 255, 236), Color.argb(alpha, 88, 255, 148), Color.argb(alpha, 28, 134, 72), Color.argb(alpha, 185, 255, 208))
            machineId == MachineId.NEON_CYBER && isOdd ->
                intArrayOf(Color.argb(alpha, 240, 255, 255), Color.argb(alpha, 64, 244, 255), Color.argb(alpha, 24, 110, 188), Color.argb(alpha, 210, 252, 255))
            isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 224), Color.argb(alpha, 255, 222, 92), Color.argb(alpha, 168, 96, 12), Color.argb(alpha, 255, 244, 168))
            else ->
                intArrayOf(Color.argb(alpha, 244, 252, 255), Color.argb(alpha, 168, 228, 255), Color.argb(alpha, 56, 108, 178), Color.argb(alpha, 224, 246, 255))
        }
        textPaint.shader = LinearGradient(0f, -72f, 0f, 58f, rimColors, floatArrayOf(0f, 0.36f, 0.72f, 1f), Shader.TileMode.CLAMP)
        canvas.drawText(digitStr, 0f, 50f, textPaint)

        // Layer 4: Multi-stop fiery / sapphire metallic core fill
        textPaint.style = Paint.Style.FILL
        val grad = when {
            machineId == MachineId.EVA_IMPACT && isOdd ->
                intArrayOf(Color.argb(alpha, 242, 255, 244), Color.argb(alpha, 56, 255, 132), Color.argb(alpha, 16, 152, 82), Color.argb(alpha, 98, 28, 195))
            machineId == MachineId.OCEAN_PARADISE && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 208), Color.argb(alpha, 255, 164, 38), Color.argb(alpha, 245, 58, 96), Color.argb(alpha, 178, 18, 62))
            machineId == MachineId.NEON_CYBER && isOdd ->
                intArrayOf(Color.argb(alpha, 242, 255, 255), Color.argb(alpha, 18, 242, 255), Color.argb(alpha, 196, 36, 212), Color.argb(alpha, 255, 26, 148))
            isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 214), Color.argb(alpha, 255, 202, 42), Color.argb(alpha, 244, 58, 24), Color.argb(alpha, 168, 8, 28))
            else ->
                intArrayOf(Color.argb(alpha, 242, 252, 255), Color.argb(alpha, 108, 206, 255), Color.argb(alpha, 34, 102, 216), Color.argb(alpha, 16, 42, 128))
        }
        textPaint.shader = LinearGradient(0f, -76f, 0f, 62f, grad, floatArrayOf(0f, 0.34f, 0.68f, 1f), Shader.TileMode.CLAMP)
        canvas.drawText(digitStr, 0f, 50f, textPaint)

        // Layer 5: Animated diagonal specular gloss sheen sweeping cleanly across the beveled digit face
        if (alpha >= 200) {
            val sweepPos = (((timeSec * 0.72f + digit * 0.19f) % 1.8f) - 0.4f) * 140f
            textPaint.shader = LinearGradient(
                sweepPos - 36f, -66f, sweepPos + 36f, 52f,
                intArrayOf(Color.TRANSPARENT, Color.argb(128, 255, 255, 244), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(digitStr, 0f, 50f, textPaint)
        }
        textPaint.shader = null
        canvas.restore()
    }

    private fun drawPhaseGraphics(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val machine = PachinkoMachineCatalog.byId(state.machineId)

        when (state.phase) {
            SpinPhase.GIMMICK_CRASH, SpinPhase.BONUS_UPGRADE, SpinPhase.BONUS_PAYOUT -> {
                val displayBalls = if (state.phase == SpinPhase.BONUS_UPGRADE) state.bonusDisplayBalls else state.bonusTargetBalls
                val pulse = 1.0f + 0.045f * sin(timeSec * 16f)

                fillPaint.shader = RadialGradient(
                    cx, LCD_H * 0.43f, 248f,
                    intArrayOf(
                        if (state.rainbowStrobe) Color.HSVToColor(210, floatArrayOf((timeSec * 320f) % 360f, 0.85f, 1.0f))
                        else Color.argb(215, 255, 214, 64),
                        Color.argb(128, 225, 42, 92),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.54f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, LCD_H * 0.43f, 248f, fillPaint)
                fillPaint.shader = null

                // Subtle dark backing vignette behind the giant payout digits so gold typography pops at 100% clarity
                fillPaint.shader = RadialGradient(
                    cx, 232f, 185f,
                    intArrayOf(Color.argb(150, 12, 4, 2), Color.argb(65, 16, 6, 4), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.62f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawOval(RectF(cx - 218f, 146f, cx + 218f, 326f), fillPaint)
                fillPaint.shader = null

                // P0-1: During the brief 0.45s 3D gimmick impact peak, let the gleaming 3D sculpture own the center
                // with zero colliding digits behind it; zoom the molten-gold BONUS numbers in as it retracts!
                val gimmickOccupyingCenter = state.phase == SpinPhase.GIMMICK_CRASH && state.gimmickDropProgress > 0.35f
                if (!gimmickOccupyingCenter) {
                    val revealZoom = if (state.phase == SpinPhase.GIMMICK_CRASH) {
                        val t = ((0.35f - state.gimmickDropProgress) / 0.35f).coerceIn(0f, 1f)
                        0.72f + 0.28f * t
                    } else 1.0f
                    canvas.save()
                    canvas.scale(pulse * revealZoom, pulse * revealZoom, cx, 236f)
                    val topBanner = when {
                        state.phase == SpinPhase.BONUS_UPGRADE -> "⚡ 超昇格!! ⚡"
                        displayBalls >= 12000 -> if (state.machineId == MachineId.ONIGAKARI_2) "超鬼がかり!!" else "超極限 12000!!"
                        displayBalls >= 10500 -> if (state.machineId == MachineId.DRAGON_PHOENIX) "龍凰Ω 10500!!" else "極限 10500!!"
                        displayBalls >= 9000 -> if (state.machineId == MachineId.STELLAR_ANGEL) "蒼星∞ 極限!!" else "神域極限!!"
                        displayBalls >= 7500 -> if (state.machineId == MachineId.RAIJIN_GOD) "雷神 7500!!" else "超 7500!!"
                        displayBalls >= 6000 -> when (state.machineId) {
                            MachineId.SENGOKU_ZAN -> "天下無双 6000!!"
                            MachineId.CRIMSON_VALKYRIE -> "紅蓮00 6000!!"
                            else -> "超 6000!!"
                        }
                        else -> "大当り!!"
                    }
                    drawCalligraphyText(
                        text = topBanner,
                        x = cx,
                        y = 120f,
                        size = 50f,
                        topColor = Color.rgb(255, 254, 200),
                        botColor = Color.rgb(255, 48, 108),
                        outlineColor = Color.rgb(42, 0, 14),
                        maxWidth = 414f
                    )
                    drawBonusGoldDigits(
                        text = "$displayBalls",
                        x = cx,
                        y = 265f,
                        baseSize = if (displayBalls >= 10000) 132f else 146f,
                        maxWidth = 414f,
                        timeSec = timeSec,
                        isMega = displayBalls >= 6000
                    )
                    drawCalligraphyText(
                        text = "BONUS!!",
                        x = cx,
                        y = 334f,
                        size = 54f,
                        topColor = Color.rgb(255, 246, 152),
                        botColor = Color.rgb(255, 118, 28),
                        outlineColor = Color.rgb(34, 6, 0),
                        maxWidth = 414f,
                        useImpactFont = false
                    )
                    canvas.restore()
                }

                drawRightShootArrowBar(timeSec, y = 404f)
            }

            SpinPhase.RUSH_ST -> {
                drawCalligraphyText(
                    text = machine.rushTitle,
                    x = cx,
                    y = 104f,
                    size = 44f,
                    topColor = Color.rgb(255, 240, 255),
                    botColor = when (state.machineId) {
                        MachineId.EVA_IMPACT -> Color.rgb(42, 255, 130)
                        MachineId.GARO_GOLD -> Color.rgb(255, 204, 48)
                        MachineId.OCEAN_PARADISE -> Color.rgb(255, 168, 32)
                        MachineId.NEON_CYBER -> Color.rgb(18, 242, 255)
                        MachineId.HANEMONO_CLASSIC -> Color.rgb(52, 232, 152)
                        MachineId.HAOU_FIST -> Color.rgb(255, 86, 36)
                        MachineId.LUPIN_TRIGGER -> Color.rgb(38, 242, 162)
                        MachineId.SENGOKU_ZAN -> Color.rgb(255, 58, 84)
                        MachineId.STELLAR_ANGEL -> Color.rgb(86, 184, 255)
                        MachineId.RAIJIN_GOD -> Color.rgb(36, 236, 255)
                        MachineId.DRAGON_PHOENIX -> Color.rgb(44, 244, 172)
                        MachineId.CRIMSON_VALKYRIE -> Color.rgb(255, 42, 92)
                        MachineId.ROYAL_PHARAOH -> Color.rgb(255, 214, 68)
                        MachineId.ONIGAKARI_2 -> Color.rgb(224, 32, 255)
                    },
                    outlineColor = Color.rgb(32, 4, 48),
                    maxWidth = 440f
                )
                drawCalligraphyText(
                    text = "ST 残り ${state.rushSpinsLeft} 回",
                    x = cx,
                    y = 158f,
                    size = 34f,
                    topColor = Color.rgb(255, 250, 170),
                    botColor = Color.rgb(255, 165, 20),
                    outlineColor = Color.rgb(48, 12, 0),
                    maxWidth = 440f,
                    useImpactFont = false
                )
                drawRightShootArrowBar(timeSec, y = 404f)
            }

            SpinPhase.PUSH_CLIMAX -> {
                val pScale = 1.0f + 0.08f * sin(timeSec * 24f)
                canvas.save()
                canvas.scale(pScale, pScale, cx, 145f)
                drawCalligraphyText(
                    text = if (state.pushIsMashMode) "連打 PUSH!!" else "一撃 PUSH!!",
                    x = cx,
                    y = 148f,
                    size = 62f,
                    topColor = Color.rgb(255, 254, 190),
                    botColor = Color.rgb(255, 22, 68),
                    outlineColor = Color.rgb(58, 0, 14),
                    maxWidth = 405f
                )
                canvas.restore()

                if (state.pushIsMashMode) {
                    val g = state.pushMashGauge.coerceIn(0f, 1f)
                    val gCol = when {
                        g >= 0.85f -> Color.HSVToColor(floatArrayOf((timeSec * 360f) % 360f, 0.95f, 1.0f))
                        g >= 0.55f -> Color.rgb(255, 36, 68)
                        g >= 0.25f -> Color.rgb(46, 238, 130)
                        else -> Color.rgb(58, 196, 255)
                    }
                    fillPaint.color = Color.argb(200, 14, 10, 26)
                    canvas.drawRoundRect(RectF(cx - 175f, 356f, cx + 175f, 392f), 14f, 14f, fillPaint)
                    fillPaint.color = gCol
                    canvas.drawRoundRect(RectF(cx - 172f, 359f, cx - 172f + 344f * g, 389f), 11f, 11f, fillPaint)
                    strokePaint.color = Color.rgb(255, 236, 130)
                    strokePaint.strokeWidth = 3f
                    canvas.drawRoundRect(RectF(cx - 175f, 356f, cx + 175f, 392f), 14f, 14f, strokePaint)
                } else {
                    val barW = 320f * state.pushCountdown
                    fillPaint.color = Color.argb(180, 18, 8, 28)
                    canvas.drawRoundRect(RectF(cx - 160f, 366f, cx + 160f, 388f), 10f, 10f, fillPaint)
                    fillPaint.color = Color.rgb(255, 48, 86)
                    canvas.drawRoundRect(RectF(cx - 160f, 366f, cx - 160f + barW, 388f), 10f, 10f, fillPaint)
                }
            }

            else -> {
                // P0-5 Deduplication:
                // When sakiBareFlash > 0.25f, the top Compose banner already displays the 先バレ headline.
                // Keep the top of the LCD clean and show ONE big bold centered machine cut-in callout ONLY ONCE!
                val sakiBannerActive = state.sakiBareFlash > 0.25f
                val showSingleCutInCallout = sakiBannerActive ||
                    state.cutInFlash > 0.30f ||
                    state.sublineText == machine.cutInCallout

                val hasSpHeadline = !sakiBannerActive && state.headlineText.isNotEmpty() && state.headlineText != machine.sakiBareCallout
                val hasSpSubline = !sakiBannerActive &&
                    state.sublineText.isNotEmpty() &&
                    state.sublineText != machine.cutInCallout &&
                    state.sublineText != state.headlineText

                // Dark translucent gothic backing ribbon behind SP title & subtitle so gold lettering
                // stays 100% legible over bright stained-glass / battle LCD backdrops!
                if (hasSpHeadline || hasSpSubline) {
                    val bandTop = 48f
                    val bandBot = if (hasSpSubline) 140f else 106f
                    fillPaint.shader = LinearGradient(
                        0f, bandTop, LCD_W.toFloat(), bandTop,
                        intArrayOf(Color.argb(95, 2, 3, 10), Color.argb(246, 3, 5, 15), Color.argb(246, 3, 5, 15), Color.argb(95, 2, 3, 10)),
                        floatArrayOf(0f, 0.10f, 0.90f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, bandTop, LCD_W.toFloat(), bandBot, fillPaint)
                    fillPaint.shader = null
                    strokePaint.strokeWidth = 2.4f
                    strokePaint.color = Color.argb(215, 255, 228, 132)
                    canvas.drawLine(28f, bandTop + 1f, LCD_W - 28f, bandTop + 1f, strokePaint)
                    canvas.drawLine(28f, bandBot - 1f, LCD_W - 28f, bandBot - 1f, strokePaint)
                }

                if (hasSpHeadline) {
                    drawCalligraphyText(
                        text = state.headlineText,
                        x = cx,
                        y = 86f,
                        size = 30.5f,
                        topColor = Color.rgb(255, 240, 178),
                        botColor = if (state.phase == SpinPhase.PSEUDO_3) {
                            Color.rgb(255, 42, 82)
                        } else {
                            Color.rgb(248, 172, 34)
                        },
                        outlineColor = Color.rgb(6, 2, 8),
                        maxWidth = 404f
                    )
                }

                if (hasSpSubline) {
                    drawCalligraphyText(
                        text = state.sublineText,
                        x = cx,
                        y = 123f,
                        size = 21f,
                        topColor = Color.WHITE,
                        botColor = Color.rgb(175, 234, 255),
                        outlineColor = Color.rgb(8, 12, 28),
                        maxWidth = 408f,
                        useImpactFont = false
                    )
                }

                if (showSingleCutInCallout) {
                    drawSingleCutInCallout(state, machine.cutInCallout, timeSec)
                }
            }
        }
    }

    private fun drawSingleCutInCallout(state: GameLoopState, callout: String, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val yBandCenter = 362f
        val jitterX = if (state.cutInFlash > 0.35f || state.sakiBareFlash > 0.35f) sin(timeSec * 28f) * 2.5f else 0f

        val (topCol, botCol, outlineCol, ribbonAccent) = when (state.machineId) {
            MachineId.EVA_IMPACT -> CalloutStyle(
                Color.rgb(236, 255, 224),
                Color.rgb(42, 255, 122),
                Color.rgb(22, 6, 48),
                Color.rgb(52, 248, 126)
            )
            MachineId.GARO_GOLD -> CalloutStyle(
                Color.rgb(255, 254, 212),
                Color.rgb(255, 178, 22),
                Color.rgb(44, 6, 8),
                Color.rgb(255, 206, 68)
            )
            MachineId.OCEAN_PARADISE -> CalloutStyle(
                Color.rgb(255, 254, 215),
                Color.rgb(255, 124, 34),
                Color.rgb(8, 34, 68),
                Color.rgb(86, 244, 255)
            )
            MachineId.NEON_CYBER -> CalloutStyle(
                Color.rgb(236, 255, 255),
                Color.rgb(255, 44, 168),
                Color.rgb(16, 6, 46),
                Color.rgb(34, 244, 255)
            )
            MachineId.HANEMONO_CLASSIC -> CalloutStyle(
                Color.rgb(255, 252, 212),
                Color.rgb(66, 238, 152),
                Color.rgb(36, 12, 12),
                Color.rgb(255, 212, 88)
            )
            MachineId.HAOU_FIST -> CalloutStyle(
                Color.rgb(255, 252, 198),
                Color.rgb(255, 64, 24),
                Color.rgb(42, 4, 4),
                Color.rgb(255, 186, 42)
            )
            MachineId.LUPIN_TRIGGER -> CalloutStyle(
                Color.rgb(244, 255, 226),
                Color.rgb(40, 244, 162),
                Color.rgb(8, 36, 26),
                Color.rgb(255, 216, 78)
            )
            MachineId.SENGOKU_ZAN -> CalloutStyle(
                Color.rgb(255, 248, 204),
                Color.rgb(255, 38, 68),
                Color.rgb(34, 4, 10),
                Color.rgb(255, 206, 72)
            )
            MachineId.STELLAR_ANGEL -> CalloutStyle(
                Color.rgb(244, 250, 255),
                Color.rgb(86, 176, 255),
                Color.rgb(12, 22, 58),
                Color.rgb(255, 162, 202)
            )
            MachineId.RAIJIN_GOD -> CalloutStyle(
                Color.rgb(236, 254, 255),
                Color.rgb(36, 236, 255),
                Color.rgb(12, 10, 42),
                Color.rgb(255, 224, 82)
            )
            MachineId.DRAGON_PHOENIX -> CalloutStyle(
                Color.rgb(255, 252, 206),
                Color.rgb(255, 62, 42),
                Color.rgb(18, 8, 6),
                Color.rgb(42, 242, 178)
            )
            MachineId.CRIMSON_VALKYRIE -> CalloutStyle(
                Color.rgb(246, 250, 255),
                Color.rgb(255, 34, 82),
                Color.rgb(28, 4, 14),
                Color.rgb(220, 238, 255)
            )
            MachineId.ROYAL_PHARAOH -> CalloutStyle(
                Color.rgb(255, 248, 198),
                Color.rgb(255, 196, 36),
                Color.rgb(12, 20, 54),
                Color.rgb(36, 232, 246)
            )
            else -> CalloutStyle(
                Color.rgb(255, 254, 198),
                Color.rgb(255, 44, 108),
                Color.rgb(42, 0, 18),
                Color.rgb(255, 216, 112)
            )
        }

        // Sleek dark-velvet glowing ribbon behind the callout so it reads unmistakably over reels/effects
        fillPaint.shader = LinearGradient(
            24f, yBandCenter, LCD_W - 24f, yBandCenter,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(195, 10, 6, 22),
                Color.argb(210, 10, 6, 22),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.14f, 0.86f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(24f, yBandCenter - 32f, LCD_W - 24f, yBandCenter + 26f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 2.2f
        strokePaint.color = Color.argb(210, Color.red(ribbonAccent), Color.green(ribbonAccent), Color.blue(ribbonAccent))
        canvas.drawLine(46f, yBandCenter - 30f, LCD_W - 46f, yBandCenter - 30f, strokePaint)
        canvas.drawLine(46f, yBandCenter + 24f, LCD_W - 46f, yBandCenter + 24f, strokePaint)

        drawCalligraphyText(
            text = callout,
            x = cx + jitterX,
            y = yBandCenter + 12f,
            size = 44f,
            topColor = topCol,
            botColor = botCol,
            outlineColor = outlineCol,
            maxWidth = 434f
        )
    }

    /**
     * Giant blazing 24K gold payout digits for BONUS_UPGRADE / BONUS_PAYOUT / GIMMICK_CRASH
     * with heavy pitch-dark outline + champagne bevel + molten gold gradient, guaranteed inside [36, 476].
     */
    private fun drawBonusGoldDigits(
        text: String,
        x: Float,
        y: Float,
        baseSize: Float,
        maxWidth: Float,
        timeSec: Float,
        isMega: Boolean
    ) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = displayTypeface
        val size = fitTextSize(text, baseSize, maxWidth, strokeFactor = 0.28f)
        textPaint.textSize = size
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND

        // Soft ambient golden glow behind digits
        fillPaint.shader = RadialGradient(
            x, y - size * 0.34f, maxWidth * 0.48f,
            intArrayOf(Color.argb(110, 255, 214, 62), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y - size * 0.34f, maxWidth * 0.48f, fillPaint)
        fillPaint.shader = null

        // Layer 1: Heavy pitch-dark outer outline + drop shadow for 100% legibility
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = size * 0.27f
        textPaint.shader = null
        textPaint.color = Color.rgb(16, 4, 0)
        canvas.drawText(text, x, y + 4f, textPaint)
        canvas.drawText(text, x, y, textPaint)

        // Layer 2: Rich dark-amber inner contour
        textPaint.strokeWidth = size * 0.14f
        textPaint.color = Color.rgb(112, 34, 0)
        canvas.drawText(text, x, y, textPaint)

        // Layer 3: Crisp champagne-gold bevel rim
        textPaint.strokeWidth = size * 0.065f
        textPaint.color = Color.rgb(255, 250, 206)
        canvas.drawText(text, x, y, textPaint)

        // Layer 4: Blazing molten-gold vertical gradient fill (with animated sunlit highlight shimmer for mega payouts)
        val shimmerShift = if (isMega) (0.38f + 0.14f * sin(timeSec * 10f)) else 0.42f
        textPaint.style = Paint.Style.FILL
        textPaint.shader = LinearGradient(
            x, y - size * 0.88f, x, y + size * 0.12f,
            intArrayOf(
                Color.rgb(255, 255, 232),
                Color.rgb(255, 234, 108),
                Color.rgb(255, 174, 16),
                Color.rgb(218, 92, 0)
            ),
            floatArrayOf(0f, shimmerShift, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawText(text, x, y, textPaint)
        textPaint.shader = null
    }

    private fun drawRightShootArrowBar(timeSec: Float, y: Float) {
        val shift = ((timeSec * 135f) % 42f)
        fillPaint.color = Color.argb(205, 58, 8, 22)
        canvas.drawRoundRect(RectF(36f, y - 24f, LCD_W - 36f, y + 20f), 12f, 12f, fillPaint)
        strokePaint.color = Color.rgb(255, 220, 74)
        strokePaint.strokeWidth = 3.5f
        canvas.drawRoundRect(RectF(36f, y - 24f, LCD_W - 36f, y + 20f), 12f, 12f, strokePaint)

        drawCalligraphyText(
            text = "▶▶ 右打ち!! ▶▶",
            x = LCD_W * 0.5f + (shift - 21f) * 0.4f,
            y = y + 8f,
            size = 31f,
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
        fillPaint.color = Color.argb((intensity * 135).toInt(), 255, 250, 230)
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
    }

    /**
     * P0-6: Alive Glowing 3D Pachinko Reserve Orbs (y ~ 438..486):
     * - BLUE: glossy sapphire orb with specular highlight dot & soft cyan halo
     * - GREEN: luminous emerald orb with bright mint glow
     * - RED: blazing pulsing crimson orb with outer red aura + animated spark rays
     * - GOLD_ONI: radiant molten-gold/rainbow orb with pulsing star halo + crisp 鬼/激/★ crest
     * - BONUS_UPGRADE / BONUS_PAYOUT / RUSH_ST: synchronized golden/rainbow running chase glow across sockets!
     */
    private fun drawReserveTray(state: GameLoopState, timeSec: Float) {
        val cy = 462f
        val step = 62f
        val startX = LCD_W * 0.5f - step * 1.5f
        val trayRect = RectF(startX - 44f, 435f, startX + step * 3f + 44f, 489f)

        val isFeverChase = state.phase == SpinPhase.BONUS_UPGRADE ||
            state.phase == SpinPhase.BONUS_PAYOUT ||
            state.phase == SpinPhase.RUSH_ST
        val isRainbowChase = isFeverChase && (state.rainbowStrobe || state.phase == SpinPhase.RUSH_ST)

        // Deep obsidian outer shadow + dark translucent capsule so the leftmost 激 orb pops cleanly over busy LCD art!
        fillPaint.shader = null
        fillPaint.color = Color.argb(150, 2, 3, 8)
        canvas.drawRoundRect(
            RectF(trayRect.left - 3f, trayRect.top - 2f, trayRect.right + 3f, trayRect.bottom + 4f),
            27f, 27f, fillPaint
        )

        // Recessed luminous glass tray base
        fillPaint.shader = LinearGradient(
            trayRect.left, trayRect.top, trayRect.left, trayRect.bottom,
            intArrayOf(Color.argb(242, 10, 14, 28), Color.argb(250, 4, 6, 14)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(trayRect, 26f, 26f, fillPaint)
        fillPaint.shader = null

        // Fever chase rim illumination along tray bezel
        val trayRimColor = when {
            isRainbowChase -> Color.HSVToColor(230, floatArrayOf((timeSec * 240f) % 360f, 0.85f, 1.0f))
            isFeverChase -> Color.argb(235, 255, 214, 78)
            else -> when (state.machineId) {
                MachineId.EVA_IMPACT -> Color.argb(185, 72, 248, 138)
                MachineId.GARO_GOLD -> Color.argb(195, 255, 208, 86)
                MachineId.OCEAN_PARADISE -> Color.argb(190, 102, 244, 255)
                MachineId.NEON_CYBER -> Color.argb(190, 56, 244, 255)
                MachineId.HANEMONO_CLASSIC -> Color.argb(190, 58, 234, 156)
                MachineId.HAOU_FIST -> Color.argb(195, 255, 92, 42)
                MachineId.LUPIN_TRIGGER -> Color.argb(195, 44, 240, 164)
                MachineId.SENGOKU_ZAN -> Color.argb(195, 255, 72, 94)
                MachineId.STELLAR_ANGEL -> Color.argb(195, 96, 188, 255)
                MachineId.RAIJIN_GOD -> Color.argb(195, 42, 238, 255)
                MachineId.DRAGON_PHOENIX -> Color.argb(195, 48, 242, 174)
                MachineId.CRIMSON_VALKYRIE -> Color.argb(200, 255, 58, 102)
                MachineId.ROYAL_PHARAOH -> Color.argb(200, 255, 214, 72)
                MachineId.ONIGAKARI_2 -> Color.argb(180, 232, 198, 132)
            }
        }
        strokePaint.color = trayRimColor
        strokePaint.strokeWidth = if (isFeverChase) 3.0f else 2.2f
        canvas.drawRoundRect(trayRect, 24f, 24f, strokePaint)

        for (slot in 0 until 4) {
            val cx = startX + slot * step
            val grade = state.reserveGrades.getOrNull(slot)

            // Synchronized running chase pulse during FEVER (BONUS_UPGRADE / BONUS_PAYOUT / RUSH_ST)
            val chaseWave = 0.5f + 0.5f * sin(timeSec * 8.5f - slot * 1.15f)
            if (isFeverChase) {
                val chaseColor = if (isRainbowChase) {
                    Color.HSVToColor(
                        (115 + chaseWave * 115).toInt(),
                        floatArrayOf((timeSec * 260f + slot * 72f) % 360f, 0.90f, 1.0f)
                    )
                } else {
                    Color.argb((110 + chaseWave * 120).toInt(), 255, 214, 76)
                }
                val haloR = 23f + chaseWave * 5f
                fillPaint.shader = RadialGradient(
                    cx, cy, haloR,
                    intArrayOf(chaseColor, Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, haloR, fillPaint)
                fillPaint.shader = null
            }

            if (grade == null) {
                // Polished backlit glass socket cup (brightly chases gold/rainbow during FEVER!)
                val cupR = 14.5f
                if (isFeverChase) {
                    val coreCol = if (isRainbowChase) {
                        Color.HSVToColor(220, floatArrayOf((timeSec * 260f + slot * 72f) % 360f, 0.72f, 1.0f))
                    } else {
                        Color.argb((175 + chaseWave * 75).toInt(), 255, 224, 108)
                    }
                    fillPaint.shader = RadialGradient(
                        cx - 3f, cy - 3f, cupR * 1.15f,
                        intArrayOf(Color.argb((185 + chaseWave * 65).toInt(), 255, 252, 226), coreCol, Color.argb(190, 96, 48, 8)),
                        floatArrayOf(0f, 0.52f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, cupR, fillPaint)
                    fillPaint.shader = null
                    strokePaint.color = Color.argb(235, 255, 248, 198)
                    strokePaint.strokeWidth = 2.2f
                    canvas.drawCircle(cx, cy, cupR, strokePaint)
                    // Specular crystal bead highlight
                    fillPaint.color = Color.argb(225, 255, 255, 255)
                    canvas.drawCircle(cx - 4.5f, cy - 4.5f, 3.2f, fillPaint)
                } else {
                    fillPaint.shader = RadialGradient(
                        cx - 3f, cy - 3f, cupR * 1.1f,
                        intArrayOf(Color.argb(175, 58, 76, 118), Color.argb(200, 18, 24, 46)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(cx, cy, cupR, fillPaint)
                    fillPaint.shader = null
                    strokePaint.color = Color.argb(175, 142, 178, 232)
                    strokePaint.strokeWidth = 2.0f
                    canvas.drawCircle(cx, cy, cupR, strokePaint)
                    fillPaint.color = Color.argb(95, 220, 240, 255)
                    canvas.drawCircle(cx - 4.2f, cy - 4.2f, 2.2f, fillPaint)
                }
            } else {
                drawLuminousReserveOrb(cx, cy, grade, state.machineId, timeSec, slot)
            }
        }
    }

    private fun drawLuminousReserveOrb(
        cx: Float,
        cy: Float,
        grade: ReserveGrade,
        machineId: MachineId,
        timeSec: Float,
        slot: Int
    ) {
        val pulse = when (grade) {
            ReserveGrade.RED -> 2.4f * sin(timeSec * 14f + slot)
            ReserveGrade.GOLD_ONI -> 2.8f * sin(timeSec * 16f + slot)
            else -> 0.7f * sin(timeSec * 5f + slot)
        }
        val r = 16.5f + pulse

        val (haloCol, specCol, midCol, deepCol, bounceCol, rimCol) = when (grade) {
            ReserveGrade.BLUE -> OrbPalette(
                Color.argb(145, 52, 224, 255),
                Color.rgb(232, 252, 255),
                Color.rgb(44, 184, 255),
                Color.rgb(10, 62, 196),
                Color.argb(145, 130, 242, 255),
                Color.rgb(185, 246, 255)
            )
            ReserveGrade.GREEN -> OrbPalette(
                Color.argb(155, 62, 255, 168),
                Color.rgb(236, 255, 244),
                Color.rgb(34, 236, 136),
                Color.rgb(8, 118, 62),
                Color.argb(155, 148, 255, 198),
                Color.rgb(196, 255, 224)
            )
            ReserveGrade.RED -> OrbPalette(
                Color.argb(205, 255, 32, 62),
                Color.rgb(255, 236, 240),
                Color.rgb(255, 38, 72),
                Color.rgb(132, 4, 24),
                Color.argb(175, 255, 140, 120),
                Color.rgb(255, 212, 218)
            )
            ReserveGrade.GOLD_ONI -> {
                val rainbowRim = Color.HSVToColor(255, floatArrayOf((timeSec * 240f + slot * 45f) % 360f, 0.55f, 1.0f))
                OrbPalette(
                    Color.argb(220, 255, 214, 58),
                    Color.rgb(255, 255, 238),
                    Color.rgb(255, 206, 42),
                    Color.rgb(184, 82, 4),
                    Color.argb(190, 255, 246, 148),
                    rainbowRim
                )
            }
        }

        // 1. Soft luminous outer aura illuminating the tray
        val haloR = r * if (grade == ReserveGrade.RED || grade == ReserveGrade.GOLD_ONI) 2.15f else 1.82f
        fillPaint.shader = RadialGradient(
            cx, cy, haloR,
            intArrayOf(haloCol, Color.TRANSPARENT),
            floatArrayOf(0.28f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, haloR, fillPaint)
        fillPaint.shader = null

        // 2. Grade-specific animated radiant effects behind/around the orb
        if (grade == ReserveGrade.RED) {
            // Tiny glowing crimson-gold spark rays around blazing RED orb
            strokePaint.strokeCap = Paint.Cap.ROUND
            for (k in 0 until 8) {
                val ang = (k * 45.0 + timeSec * 72.0) * PI / 180.0
                val innerR = r * 0.96f
                val outerR = r + 5.5f + 3.2f * sin(timeSec * 18f + k * 1.4f)
                strokePaint.strokeWidth = if (k % 2 == 0) 2.2f else 1.5f
                strokePaint.color = if (k % 2 == 0) Color.argb(235, 255, 198, 92) else Color.argb(225, 255, 58, 86)
                canvas.drawLine(
                    cx + (cos(ang) * innerR).toFloat(),
                    cy + (sin(ang) * innerR).toFloat(),
                    cx + (cos(ang) * outerR).toFloat(),
                    cy + (sin(ang) * outerR).toFloat(),
                    strokePaint
                )
            }
        } else if (grade == ReserveGrade.GOLD_ONI) {
            // Radiant pulsing 8-point rainbow-gold star halo
            strokePaint.strokeCap = Paint.Cap.ROUND
            for (k in 0 until 8) {
                val ang = (k * 45.0 + timeSec * 55.0) * PI / 180.0
                val outerR = r + (if (k % 2 == 0) 9.5f else 5.8f) + 2.2f * sin(timeSec * 14f + k)
                strokePaint.strokeWidth = if (k % 2 == 0) 2.8f else 1.8f
                strokePaint.color = if (k % 2 == 0) {
                    Color.argb(245, 255, 246, 168)
                } else {
                    Color.HSVToColor(235, floatArrayOf((timeSec * 280f + k * 45f) % 360f, 0.85f, 1.0f))
                }
                canvas.drawLine(
                    cx + (cos(ang) * (r * 0.90f)).toFloat(),
                    cy + (sin(ang) * (r * 0.90f)).toFloat(),
                    cx + (cos(ang) * outerR).toFloat(),
                    cy + (sin(ang) * outerR).toFloat(),
                    strokePaint
                )
            }
        }

        // 3. 3D glossy spherical jewel body
        fillPaint.shader = RadialGradient(
            cx - r * 0.32f, cy - r * 0.34f, r * 1.38f,
            intArrayOf(specCol, midCol, deepCol),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, fillPaint)
        fillPaint.shader = null

        // 4. Subsurface bottom caustic bounce crescent
        strokePaint.color = bounceCol
        strokePaint.strokeWidth = 2.4f
        canvas.drawArc(
            RectF(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f),
            32f, 116f, false, strokePaint
        )

        // 5. Polished glossy outer rim
        strokePaint.color = rimCol
        strokePaint.strokeWidth = 2.4f
        canvas.drawCircle(cx, cy, r, strokePaint)

        // 6. Crisp 3D glass specular highlight dot + secondary catchlight
        fillPaint.color = Color.argb(242, 255, 255, 255)
        canvas.drawOval(
            RectF(cx - r * 0.56f, cy - r * 0.62f, cx - r * 0.14f, cy - r * 0.26f),
            fillPaint
        )
        fillPaint.color = Color.argb(190, 255, 255, 255)
        canvas.drawCircle(cx - r * 0.08f, cy - r * 0.58f, 1.6f, fillPaint)

        // 7. Crisp emblem crest on GOLD_ONI orb (鬼 / 激 / ★ tailored to machine!)
        if (grade == ReserveGrade.GOLD_ONI) {
            val crest = when {
                machineId == MachineId.ONIGAKARI_2 -> "鬼"
                machineId == MachineId.OCEAN_PARADISE -> "★"
                machineId.isHanemono -> "V"
                else -> "激"
            }
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = impactTypeface
            textPaint.textSize = 18.5f
            textPaint.shader = null
            val baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f + 0.5f
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = 4.2f
            textPaint.color = Color.rgb(74, 16, 0)
            canvas.drawText(crest, cx, baseline, textPaint)
            textPaint.style = Paint.Style.FILL
            textPaint.color = Color.rgb(255, 252, 224)
            canvas.drawText(crest, cx, baseline, textPaint)
        }
    }

    private fun fitTextSize(text: String, desiredSize: Float, maxWidth: Float, strokeFactor: Float = 0.22f): Float {
        if (text.isEmpty()) return desiredSize
        textPaint.textSize = desiredSize
        val measured = textPaint.measureText(text) + desiredSize * strokeFactor
        return if (measured > maxWidth && measured > 0f) {
            (desiredSize * (maxWidth / measured)).coerceAtLeast(14f)
        } else {
            desiredSize
        }
    }

    private fun drawCalligraphyText(
        text: String,
        x: Float,
        y: Float,
        size: Float,
        topColor: Int,
        botColor: Int,
        outlineColor: Int,
        maxWidth: Float = 440f,
        useImpactFont: Boolean = true
    ) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = if (useImpactFont) impactTypeface else displayTypeface
        val fittedSize = fitTextSize(text, size, maxWidth, strokeFactor = 0.24f)
        textPaint.textSize = fittedSize
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND

        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = fittedSize * 0.22f
        textPaint.shader = null
        textPaint.color = outlineColor
        canvas.drawText(text, x, y, textPaint)

        textPaint.strokeWidth = fittedSize * 0.08f
        textPaint.color = Color.rgb(255, 240, 175)
        canvas.drawText(text, x, y, textPaint)

        textPaint.style = Paint.Style.FILL
        textPaint.shader = LinearGradient(x, y - fittedSize, x, y + fittedSize * 0.2f, topColor, botColor, Shader.TileMode.CLAMP)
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
