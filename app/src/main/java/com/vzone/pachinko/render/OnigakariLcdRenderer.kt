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
import com.vzone.pachinko.game.SpReachArchetype
import com.vzone.pachinko.game.SpinPhase
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 22-Machine Bespoke Original Homage 3D Center LCD Engine:
 * Zero cross-machine visual leakage across machines!
 * All in-machine telemetry (bonus totals, live round progress, round title cards, V-STOCK orbs,
 * ST countdown, combo count, right-shoot guides, left-shoot hazard alerts, saki-bare callouts,
 * SU1..SU4 step-up foreshadowing, mid-spin 保留変化 lightning, 3-archetype SP story/battle/long
 * cinema, SP 5-star expectation meter, プレミア全回転フリーズ cinema, and 3D PUSH console)
 * renders directly inside the 512x512 recessed 3D cabinet LCD screen.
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
    private var lastLeftShootWarning: Boolean = false
    private var lastPushPromptActive: Boolean = false
    private var lastBonusPaidBalls: Int = -1
    private var lastBonusRoundNow: Int = -1
    private var lastBonusDisplayBalls: Int = -1
    private var lastRushSpinsLeft: Int = -1
    private var lastPushMashStep: Int = -1
    private var lastSakiBareActive: Boolean = false
    private var lastReserveUpgradeActive: Boolean = false
    private var lastSpExpectationStars: Int = 0
    private var lastZenkaitenStep: Int = -1
    private var lastReelStopMask: Int = 7
    private var lastSpActStage: Int = 0
    private var lastSpTitleColorTier: Int = 0
    private var lastChanceUpActive: Boolean = false
    private var lastIsRevivalReveal: Boolean = false
    private var lastStepUpLevel: Int = 0
    private var lastSpArchetype: SpReachArchetype = SpReachArchetype.BATTLE_CLASH
    private var lastSpStoryCaption: String = ""
    private var lastBonusRoundTitle: String = ""
    private var lastBonusVStockCount: Int = 0
    private var lastReelDigits: Triple<Int, Int, Int> = Triple(7, 7, 7)
    private var upgradeFlashTimer: Float = 0f
    private var lastRenderTimeSec: Float = -1f

    private val scratchRect = RectF()
    private val scratchPath = Path()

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
    private val bgPrism: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_prism_aurora)
    private val bgAbyssal: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_abyssal_tide)
    private val bgSolar: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_solar_emperor)
    private val bgCyberKruun: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_cyber_kruun)
    private val bgCosmic: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_cosmic_leviathan)
    private val bgCasino: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_midnight_casino)
    private val bgChronos: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_chronos_overdrive)
    private val bgGoldTower: Bitmap? = loadScaledDrawable(context, R.drawable.lcd_gold_tower_destiny)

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

    private data class StarPalette(
        val haloCol: Int,
        val topCol: Int,
        val midCol: Int,
        val botCol: Int,
        val rimCol: Int
    )

    private data class UpgradeStrikePalette(
        val glowCol: Int,
        val coreCol: Int,
        val badgeTop: Int,
        val badgeBot: Int,
        val badgeOutline: Int
    )

    private data class SpTitleStyle(
        val tierBadge: String,
        val bgTop: Int,
        val bgBot: Int,
        val borderCol: Int,
        val textTop: Int,
        val textBot: Int,
        val textOutline: Int,
        val badgeTop: Int,
        val badgeBot: Int,
        val isRainbow: Boolean = false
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
        val dt = if (lastRenderTimeSec >= 0f) (timeSec - lastRenderTimeSec).coerceIn(0f, 0.1f) else 0f
        lastRenderTimeSec = timeSec
        val pushMashStep = (state.pushMashGauge * 24f).toInt()
        val sakiBareActive = state.sakiBareFlash > 0.05f
        val reserveUpgradeActive = state.reserveUpgradeFlash > 0.02f
        val chanceUpActive = state.chanceUpFlash > 0.02f
        val zenkaitenActive = state.phase == SpinPhase.ZENKAITEN_FREEZE
        val zenkaitenStep = (state.zenkaitenProgress * 120f).toInt()
        val reelBounceActive = state.reelBounceTimers.first > 0.005f ||
            state.reelBounceTimers.second > 0.005f ||
            state.reelBounceTimers.third > 0.005f
        val reelScrollActive = state.phase == SpinPhase.SPINNING ||
            state.phase == SpinPhase.PSEUDO_2 ||
            state.phase == SpinPhase.PSEUDO_3 ||
            state.phase == SpinPhase.SP_REACH_BATTLE ||
            state.phase == SpinPhase.RUSH_ST
        val nearMissActive = state.phase == SpinPhase.NEAR_MISS_REVEAL
        val revivalGlassActive = state.phase == SpinPhase.GIMMICK_CRASH &&
            state.isRevivalReveal &&
            state.phaseElapsed < 1.45f
        if (state.phase == SpinPhase.BONUS_UPGRADE) {
            if (state.phase != lastPhase || state.bonusDisplayBalls != lastBonusDisplayBalls) {
                upgradeFlashTimer = 0.28f
            } else {
                upgradeFlashTimer = (upgradeFlashTimer - dt).coerceAtLeast(0f)
            }
        } else {
            upgradeFlashTimer = 0f
        }
        val impactFlashActive = upgradeFlashTimer > 0f ||
            (state.phase == SpinPhase.GIMMICK_CRASH && state.phaseElapsed < 0.30f)
        val changed = state.phase != lastPhase ||
            state.machineId != lastMachine ||
            state.leftShootWarningActive != lastLeftShootWarning ||
            state.pushPromptActive != lastPushPromptActive ||
            state.bonusPaidBalls != lastBonusPaidBalls ||
            state.bonusRoundNow != lastBonusRoundNow ||
            state.bonusDisplayBalls != lastBonusDisplayBalls ||
            state.rushSpinsLeft != lastRushSpinsLeft ||
            pushMashStep != lastPushMashStep ||
            sakiBareActive != lastSakiBareActive ||
            reserveUpgradeActive ||
            reserveUpgradeActive != lastReserveUpgradeActive ||
            state.spExpectationStars != lastSpExpectationStars ||
            zenkaitenActive ||
            zenkaitenStep != lastZenkaitenStep ||
            state.reelStopMask != lastReelStopMask ||
            state.spActStage != lastSpActStage ||
            state.spTitleColorTier != lastSpTitleColorTier ||
            chanceUpActive ||
            chanceUpActive != lastChanceUpActive ||
            state.isRevivalReveal != lastIsRevivalReveal ||
            state.stepUpLevel != lastStepUpLevel ||
            state.spArchetype != lastSpArchetype ||
            state.spStoryCaption != lastSpStoryCaption ||
            state.bonusRoundTitle != lastBonusRoundTitle ||
            state.bonusVStockCount != lastBonusVStockCount ||
            state.reelDigits != lastReelDigits ||
            reelBounceActive ||
            impactFlashActive
        lastPhase = state.phase
        lastMachine = state.machineId
        lastLeftShootWarning = state.leftShootWarningActive
        lastPushPromptActive = state.pushPromptActive
        lastBonusPaidBalls = state.bonusPaidBalls
        lastBonusRoundNow = state.bonusRoundNow
        lastBonusDisplayBalls = state.bonusDisplayBalls
        lastRushSpinsLeft = state.rushSpinsLeft
        lastPushMashStep = pushMashStep
        lastSakiBareActive = sakiBareActive
        lastReserveUpgradeActive = reserveUpgradeActive
        lastSpExpectationStars = state.spExpectationStars
        lastZenkaitenStep = zenkaitenStep
        lastReelStopMask = state.reelStopMask
        lastSpActStage = state.spActStage
        lastSpTitleColorTier = state.spTitleColorTier
        lastChanceUpActive = chanceUpActive
        lastIsRevivalReveal = state.isRevivalReveal
        lastStepUpLevel = state.stepUpLevel
        lastSpArchetype = state.spArchetype
        lastSpStoryCaption = state.spStoryCaption
        lastBonusRoundTitle = state.bonusRoundTitle
        lastBonusVStockCount = state.bonusVStockCount
        lastReelDigits = state.reelDigits
        val throttleMod = if (reelScrollActive || nearMissActive || revivalGlassActive) 2 else 3
        if (!forceUpload && !changed && frameCounter % throttleMod != 0) {
            return
        }

        if (state.phase == SpinPhase.BLACKOUT_FREEZE) {
            canvas.drawColor(Color.BLACK)
            if (state.phaseElapsed < 0.22f) {
                val u = (state.phaseElapsed / 0.22f).coerceIn(0f, 1f)
                val halfH = ((1f - u) * 9f + 1.5f)
                val halfW = LCD_W * 0.5f * (1f - u * 0.82f)
                fillPaint.shader = null
                fillPaint.color = Color.WHITE
                canvas.drawRect(
                    LCD_W * 0.5f - halfW,
                    LCD_H * 0.5f - halfH,
                    LCD_W * 0.5f + halfW,
                    LCD_H * 0.5f + halfH,
                    fillPaint
                )
            } else {
                drawCalligraphyText(
                    text = "プチュン…",
                    x = LCD_W * 0.5f,
                    y = LCD_H * 0.52f,
                    size = 42f,
                    topColor = Color.rgb(255, 244, 248),
                    botColor = Color.rgb(255, 118, 156),
                    outlineColor = Color.rgb(36, 0, 12),
                    maxWidth = 360f
                )
            }
            uploadFrame()
            return
        }

        drawBackdrop(state, timeSec)
        drawCinematicEffects(state, timeSec)
        drawLcdParticles(state, timeSec)

        // Tropical Reef iconic "輝魚群予告" (Animated Fish Swarm streaming across the reef LCD!)
        if (state.fishSwarmProgress > 0.01f) {
            drawFishSwarm(state.fishSwarmProgress, timeSec)
        }

        // Machine-specific 激アツ Cut-In (strictly isolated per machine, zero cross-machine leakage!)
        if (state.cutInFlash > 0.05f) {
            drawMachineSpecificCutIn(state, timeSec)
        }

        drawGiantReels(state, timeSec)
        drawPhaseGraphics(state, timeSec)

        // Real-machine SP 5-star expectation meter cleanly anchored above the reserve tray
        if ((state.phase == SpinPhase.PSEUDO_3 || state.phase == SpinPhase.SP_REACH_BATTLE) &&
            state.spExpectationStars in 2..5 &&
            !state.pushPromptActive
        ) {
            drawSpExpectationMeter(state, timeSec)
        }

        // Fallback 3D-beveled PUSH console if pushPromptActive is raised outside PUSH_CLIMAX
        if (state.pushPromptActive && state.phase != SpinPhase.PUSH_CLIMAX) {
            drawPushPromptConsole(state, timeSec)
        }

        if (state.glassShatterFlash > 0.02f) {
            drawGlassShatter(state.glassShatterFlash)
        }

        // Authentic real-machine in-LCD caution overlay when right-shooting during normal play
        if (state.leftShootWarningActive) {
            drawLeftShootWarningOverlay(timeSec)
        }

        drawReserveTray(state, timeSec)

        // Mid-spin 保留変化 lightning strike slamming straight into the active reserve orb!
        if (state.reserveUpgradeFlash > 0.02f) {
            drawReserveUpgradeStrike(state, timeSec)
        }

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
        listOf(
            bgNormal, bgOni, bgBeast, bgRush, bgCutIn, bgEva, bgGaro, bgOcean, bgCyber,
            bgHanemono, bgHaou, bgLupin, bgSengoku, bgStellar, bgRaijin, bgDragon,
            bgValkyrie, bgPharaoh, bgPrism, bgAbyssal, bgSolar, bgCyberKruun,
            bgCosmic, bgCasino, bgChronos, bgGoldTower
        ).forEach { it?.recycle() }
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
            MachineId.PRISM_AURORA -> bgPrism ?: bgCyber
            MachineId.ABYSSAL_TIDE -> bgAbyssal ?: bgOcean
            MachineId.SOLAR_EMPEROR -> bgSolar ?: bgGaro
            MachineId.CYBER_KRUUN -> bgCyberKruun ?: bgCyber
            MachineId.COSMIC_LEVIATHAN -> bgCosmic ?: bgStellar ?: bgRush
            MachineId.MIDNIGHT_JAZZ_CASINO -> bgCasino ?: bgGaro ?: bgLupin
            MachineId.CHRONOS_OVERDRIVE -> bgChronos ?: bgCyber ?: bgRush
            MachineId.GOLD_TOWER_DESTINY -> bgGoldTower ?: bgGaro ?: bgHanemono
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

        // Dynamic phase color tint for other machines during SP / FEVER so every stage shifts mood vividly!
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
                MachineId.PRISM_AURORA -> Color.argb(78, 255, 64, 200)
                MachineId.ABYSSAL_TIDE -> Color.argb(74, 0, 229, 184)
                MachineId.SOLAR_EMPEROR -> Color.argb(76, 255, 198, 42)
                MachineId.CYBER_KRUUN -> Color.argb(74, 152, 255, 36)
                MachineId.COSMIC_LEVIATHAN -> Color.argb(74, 36, 236, 255)
                MachineId.MIDNIGHT_JAZZ_CASINO -> Color.argb(76, 255, 206, 78)
                MachineId.CHRONOS_OVERDRIVE -> Color.argb(74, 40, 245, 184)
                MachineId.GOLD_TOWER_DESTINY -> Color.argb(76, 255, 208, 70)
                MachineId.ONIGAKARI_2 -> Color.TRANSPARENT
            }
            fillPaint.shader = null
            fillPaint.color = tint
            canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
        }

        val scrimAlpha = when {
            state.phase == SpinPhase.ZENKAITEN_FREEZE -> 118
            state.isFeverActive -> 48
            state.isHotSpin -> 68
            else -> 88
        }
        fillPaint.shader = null
        fillPaint.color = Color.argb(scrimAlpha, 6, 4, 16)
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
    }

    /**
     * Iconic tropical reef 輝魚群予告 (Fish Swarm):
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
                // Glowing octagonal barrier energy wall burst!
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
                // Royal Lapis-Sapphire & 24K Gold Sunburst Vault!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 225f, 250f,
                    intArrayOf(Color.argb(alpha, 255, 238, 134), Color.argb(alpha, 34, 228, 244), Color.argb(alpha, 14, 28, 92)),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
            }
            MachineId.PRISM_AURORA -> {
                // Iridescent Hologram Prism Aurora Crystal Refraction Sweep!
                val hBase = (timeSec * 210f) % 360f
                fillPaint.shader = LinearGradient(
                    0f, 70f, LCD_W.toFloat(), 390f,
                    intArrayOf(
                        Color.HSVToColor(alpha, floatArrayOf(hBase, 0.88f, 1.0f)),
                        Color.HSVToColor(alpha, floatArrayOf((hBase + 120f) % 360f, 0.85f, 1.0f)),
                        Color.HSVToColor(alpha, floatArrayOf((hBase + 240f) % 360f, 0.90f, 1.0f))
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
                strokePaint.color = Color.argb(alpha, 255, 248, 255)
                strokePaint.strokeWidth = 5.5f
                for (r in listOf(72f, 128f)) {
                    val diamond = Path().apply {
                        moveTo(LCD_W * 0.5f, 225f - r)
                        lineTo(LCD_W * 0.5f + r * 1.15f, 225f)
                        lineTo(LCD_W * 0.5f, 225f + r)
                        lineTo(LCD_W * 0.5f - r * 1.15f, 225f)
                        close()
                    }
                    canvas.drawPath(diamond, strokePaint)
                }
            }
            MachineId.ABYSSAL_TIDE -> {
                // Bioluminescent Deep-Sea Trench Teal & Molten Coral Sonar Burst!
                fillPaint.shader = RadialGradient(
                    LCD_W * 0.5f, 225f, 250f,
                    intArrayOf(Color.argb(alpha, 0, 229, 184), Color.argb(alpha, 255, 140, 36), Color.argb(alpha, 8, 28, 56)),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null
                strokePaint.color = Color.argb(alpha, 128, 255, 232)
                strokePaint.strokeWidth = 4.5f
                canvas.drawCircle(LCD_W * 0.5f, 225f, 74f + 16f * sin(timeSec * 12f), strokePaint)
                canvas.drawCircle(LCD_W * 0.5f, 225f, 134f, strokePaint)
            }
            MachineId.SOLAR_EMPEROR -> {
                // Radiant 12-Ray Golden Solar Eclipse & Celestial Shrine Motif!
                val cx = LCD_W * 0.5f
                val cy = 225f
                fillPaint.shader = RadialGradient(
                    cx, cy, 265f,
                    intArrayOf(
                        Color.argb(alpha, 255, 252, 214),
                        Color.argb(alpha, 255, 198, 42),
                        Color.argb(alpha, 168, 24, 18),
                        Color.argb(alpha, 42, 6, 8)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null

                // 12 rotating tapered solar flare rays
                for (ray in 0 until 12) {
                    val ang = (ray * 30.0 + timeSec * 36.0) * PI / 180.0
                    val halfSpread = if (ray % 2 == 0) 0.11 else 0.065
                    val rayLen = if (ray % 2 == 0) 255f else 205f
                    scratchPath.reset()
                    scratchPath.moveTo(cx, cy)
                    scratchPath.lineTo(cx + (cos(ang - halfSpread) * rayLen).toFloat(), cy + (sin(ang - halfSpread) * rayLen).toFloat())
                    scratchPath.lineTo(cx + (cos(ang + halfSpread) * rayLen).toFloat(), cy + (sin(ang + halfSpread) * rayLen).toFloat())
                    scratchPath.close()
                    fillPaint.color = if (ray % 2 == 0) {
                        Color.argb((alpha * 0.42f).toInt(), 255, 244, 168)
                    } else {
                        Color.argb((alpha * 0.30f).toInt(), 255, 126, 32)
                    }
                    canvas.drawPath(scratchPath, fillPaint)
                }

                // Celestial shrine silhouette twin pillars & curved lintel arch
                strokePaint.color = Color.argb((alpha * 0.75f).toInt(), 255, 232, 138)
                strokePaint.strokeWidth = 6.5f
                val lintel = Path().apply {
                    moveTo(cx - 175f, 142f)
                    quadTo(cx, 158f, cx + 175f, 142f)
                }
                canvas.drawPath(lintel, strokePaint)
                strokePaint.strokeWidth = 4.2f
                canvas.drawLine(cx - 134f, 164f, cx + 134f, 164f, strokePaint)
                canvas.drawLine(cx - 112f, 148f, cx - 122f, 340f, strokePaint)
                canvas.drawLine(cx + 112f, 148f, cx + 122f, 340f, strokePaint)

                // Golden solar eclipse disc + blazing ivory corona rings
                val eclipseR = 62f + 4f * sin(timeSec * 12f)
                fillPaint.shader = RadialGradient(
                    cx, cy, eclipseR * 1.45f,
                    intArrayOf(
                        Color.argb(alpha, 34, 6, 8),
                        Color.argb(alpha, 64, 14, 12),
                        Color.argb(alpha, 255, 250, 206),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.56f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, eclipseR * 1.45f, fillPaint)
                fillPaint.shader = null
                strokePaint.color = Color.argb(alpha, 255, 252, 224)
                strokePaint.strokeWidth = 5.0f
                canvas.drawCircle(cx, cy, eclipseR, strokePaint)
                strokePaint.color = Color.argb((alpha * 0.75f).toInt(), 255, 206, 56)
                strokePaint.strokeWidth = 2.6f
                canvas.drawCircle(cx, cy, eclipseR + 28f, strokePaint)
            }
            MachineId.CYBER_KRUUN -> {
                // Holographic Hexagonal Neon Gyro-Reactor Grid!
                val cx = LCD_W * 0.5f
                val cy = 225f
                fillPaint.shader = LinearGradient(
                    0f, 80f, LCD_W.toFloat(), 380f,
                    intArrayOf(
                        Color.argb(alpha, 14, 24, 30),
                        Color.argb(alpha, 68, 152, 22),
                        Color.argb(alpha, 164, 18, 108),
                        Color.argb(alpha, 14, 22, 30)
                    ),
                    floatArrayOf(0f, 0.36f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null

                // Holographic hexagonal reactor grid across the cut-in sweep
                strokePaint.color = Color.argb((alpha * 0.45f).toInt(), 152, 255, 36)
                strokePaint.strokeWidth = 2.0f
                val hexR = 32f
                val dx = hexR * 1.5f
                val dy = hexR * 1.732f
                var col = 0
                var hx = 16f
                while (hx < LCD_W + hexR) {
                    var hy = 84f + if (col % 2 == 0) 0f else dy * 0.5f
                    while (hy < 372f) {
                        scratchPath.reset()
                        for (k in 0 until 6) {
                            val a = k * 60.0 * PI / 180.0
                            val vx = hx + (cos(a) * hexR).toFloat()
                            val vy = hy + (sin(a) * hexR).toFloat()
                            if (k == 0) scratchPath.moveTo(vx, vy) else scratchPath.lineTo(vx, vy)
                        }
                        scratchPath.close()
                        canvas.drawPath(scratchPath, strokePaint)
                        hy += dy
                    }
                    hx += dx
                    col++
                }

                // Counter-rotating dual neon gyro-reactor rings + 3 Kruun reactor nodes at 120° intervals
                for (ring in 0..1) {
                    val rr = if (ring == 0) 76f else 132f
                    val spin = timeSec * (if (ring == 0) 110.0 else -72.0)
                    strokePaint.strokeWidth = if (ring == 0) 5.5f else 3.8f
                    strokePaint.color = if (ring == 0) {
                        Color.argb(alpha, 156, 255, 42)
                    } else {
                        Color.argb(alpha, 255, 42, 174)
                    }
                    scratchPath.reset()
                    for (k in 0 until 6) {
                        val a = (k * 60.0 + spin) * PI / 180.0
                        val vx = cx + (cos(a) * rr).toFloat()
                        val vy = cy + (sin(a) * rr).toFloat()
                        if (k == 0) scratchPath.moveTo(vx, vy) else scratchPath.lineTo(vx, vy)
                    }
                    scratchPath.close()
                    canvas.drawPath(scratchPath, strokePaint)
                }

                // 3 orbital Kruun reactor nodes (front V-core in hot-magenta, twin shoulders in neon-lime)
                for (node in 0 until 3) {
                    val a = (node * 120.0 + 90.0 + timeSec * 85.0) * PI / 180.0
                    val nx = cx + (cos(a) * 98f).toFloat()
                    val ny = cy + (sin(a) * 98f).toFloat()
                    fillPaint.color = if (node == 0) {
                        Color.argb(alpha, 255, 42, 174)
                    } else {
                        Color.argb(alpha, 156, 255, 42)
                    }
                    canvas.drawCircle(nx, ny, 12f, fillPaint)
                    strokePaint.color = Color.argb(alpha, 240, 255, 232)
                    strokePaint.strokeWidth = 2.6f
                    canvas.drawCircle(nx, ny, 16f, strokePaint)
                }
            }
            MachineId.COSMIC_LEVIATHAN -> {
                // Celestial Constellation 12-Star Ring & Electric Cyan-Aurora Nebula Cut-In!
                val cx = LCD_W * 0.5f
                val cy = 225f
                fillPaint.shader = RadialGradient(
                    cx, cy, 265f,
                    intArrayOf(
                        Color.argb(alpha, 224, 248, 255),
                        Color.argb(alpha, 36, 236, 255),
                        Color.argb(alpha, 22, 54, 152),
                        Color.argb(alpha, 8, 14, 42)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null

                // Twin tilted platinum-silver & cyan-aurora orbital ellipses
                for (tilt in listOf(-24f, 24f)) {
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(tilt + timeSec * (if (tilt < 0f) 18f else -14f))
                    strokePaint.strokeWidth = 3.2f
                    strokePaint.color = if (tilt < 0f) {
                        Color.argb((alpha * 0.85f).toInt(), 220, 236, 255)
                    } else {
                        Color.argb((alpha * 0.82f).toInt(), 42, 242, 255)
                    }
                    canvas.drawOval(RectF(-172f, -66f, 172f, 66f), strokePaint)
                    canvas.restore()
                }

                // Celestial 12-star constellation ring connected with luminous platinum chords
                val ringR = 118f
                val innerR = 68f
                strokePaint.color = Color.argb((alpha * 0.72f).toInt(), 206, 232, 255)
                strokePaint.strokeWidth = 2.4f
                canvas.drawCircle(cx, cy, ringR, strokePaint)
                strokePaint.color = Color.argb((alpha * 0.55f).toInt(), 48, 240, 255)
                strokePaint.strokeWidth = 1.8f
                canvas.drawCircle(cx, cy, innerR, strokePaint)

                scratchPath.reset()
                for (s in 0 until 12) {
                    val a = (s * 30.0 + timeSec * 34.0) * PI / 180.0
                    val sx = cx + (cos(a) * ringR).toFloat()
                    val sy = cy + (sin(a) * ringR).toFloat()
                    if (s == 0) scratchPath.moveTo(sx, sy) else scratchPath.lineTo(sx, sy)
                }
                scratchPath.close()
                strokePaint.color = Color.argb((alpha * 0.85f).toInt(), 228, 244, 255)
                strokePaint.strokeWidth = 2.0f
                canvas.drawPath(scratchPath, strokePaint)

                for (s in 0 until 12) {
                    val a = (s * 30.0 + timeSec * 34.0) * PI / 180.0
                    val sx = cx + (cos(a) * ringR).toFloat()
                    val sy = cy + (sin(a) * ringR).toFloat()
                    val glintR = if (s % 2 == 0) 11.5f else 7.5f
                    val starCol = if (s % 2 == 0) {
                        Color.argb(alpha, 242, 252, 255)
                    } else {
                        Color.argb(alpha, 48, 244, 255)
                    }
                    drawFourPointSparkle(sx, sy, glintR, starCol)
                }
            }
            MachineId.MIDNIGHT_JAZZ_CASINO -> {
                // Spinning Golden VIP Roulette-Crown Cut-In!
                val cx = LCD_W * 0.5f
                val cy = 225f
                fillPaint.shader = RadialGradient(
                    cx, cy, 265f,
                    intArrayOf(
                        Color.argb(alpha, 255, 226, 128),
                        Color.argb(alpha, 178, 16, 44),
                        Color.argb(alpha, 12, 74, 48),
                        Color.argb(alpha, 22, 6, 12)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null

                // Spinning 18-pocket luxury roulette wheel (alternating ruby-crimson & emerald-obsidian)
                val wheelR = 128f
                val innerWheelR = 86f
                val spinDeg = timeSec * 64.0
                val pocketSweep = 360.0 / 18.0
                val wheelRect = RectF(cx - wheelR, cy - wheelR, cx + wheelR, cy + wheelR)
                for (k in 0 until 18) {
                    val startA = (spinDeg + k * pocketSweep).toFloat()
                    fillPaint.color = when {
                        k == 0 -> Color.argb((alpha * 0.88f).toInt(), 24, 178, 108)
                        k % 2 == 1 -> Color.argb((alpha * 0.85f).toInt(), 196, 18, 48)
                        else -> Color.argb((alpha * 0.88f).toInt(), 18, 14, 24)
                    }
                    canvas.drawArc(wheelRect, startA, pocketSweep.toFloat(), true, fillPaint)
                }

                // Gleaming 24K champagne-gold radial pocket frets & concentric roulette rings
                strokePaint.color = Color.argb(alpha, 255, 224, 118)
                strokePaint.strokeWidth = 2.2f
                for (k in 0 until 18) {
                    val a = (spinDeg + k * pocketSweep) * PI / 180.0
                    canvas.drawLine(
                        cx + (cos(a) * innerWheelR).toFloat(),
                        cy + (sin(a) * innerWheelR).toFloat(),
                        cx + (cos(a) * wheelR).toFloat(),
                        cy + (sin(a) * wheelR).toFloat(),
                        strokePaint
                    )
                }
                strokePaint.strokeWidth = 5.2f
                canvas.drawCircle(cx, cy, wheelR, strokePaint)
                strokePaint.strokeWidth = 3.2f
                canvas.drawCircle(cx, cy, innerWheelR, strokePaint)

                // Dark velvet hub backing behind sculpted 24K VIP Crown
                fillPaint.shader = RadialGradient(
                    cx, cy, innerWheelR,
                    intArrayOf(
                        Color.argb(alpha, 56, 8, 20),
                        Color.argb(alpha, 22, 4, 10)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, innerWheelR - 2f, fillPaint)
                fillPaint.shader = null

                // Spinning ivory roulette ball orbiting the outer champagne track
                val ballAng = (-timeSec * 140.0) * PI / 180.0
                val bx = cx + (cos(ballAng) * (wheelR - 14f)).toFloat()
                val by = cy + (sin(ballAng) * (wheelR - 14f)).toFloat()
                fillPaint.color = Color.argb(alpha, 255, 254, 240)
                canvas.drawCircle(bx, by, 7.5f, fillPaint)

                // Sculpted 24K champagne-gold VIP Crown silhouette centered inside hub
                scratchPath.reset()
                scratchPath.moveTo(cx - 46f, cy + 24f)
                scratchPath.lineTo(cx - 52f, cy - 16f)
                scratchPath.lineTo(cx - 24f, cy + 4f)
                scratchPath.lineTo(cx, cy - 34f)
                scratchPath.lineTo(cx + 24f, cy + 4f)
                scratchPath.lineTo(cx + 52f, cy - 16f)
                scratchPath.lineTo(cx + 46f, cy + 24f)
                scratchPath.close()
                fillPaint.shader = LinearGradient(
                    cx, cy - 34f, cx, cy + 26f,
                    intArrayOf(
                        Color.argb(alpha, 255, 252, 212),
                        Color.argb(alpha, 255, 212, 86),
                        Color.argb(alpha, 186, 122, 24)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(scratchPath, fillPaint)
                fillPaint.shader = null
                strokePaint.color = Color.argb(alpha, 255, 248, 204)
                strokePaint.strokeWidth = 2.6f
                canvas.drawPath(scratchPath, strokePaint)

                // Ruby & emerald crown jewels
                fillPaint.color = Color.argb(alpha, 255, 36, 74)
                canvas.drawCircle(cx, cy + 12f, 6.2f, fillPaint)
                fillPaint.color = Color.argb(alpha, 34, 232, 142)
                canvas.drawCircle(cx - 24f, cy + 14f, 4.6f, fillPaint)
                canvas.drawCircle(cx + 24f, cy + 14f, 4.6f, fillPaint)
            }
            MachineId.CHRONOS_OVERDRIVE -> {
                // Electric-Emerald & 24K Gold Celestial Chronometer Gears & Time-Blade Cut-In!
                val cx = LCD_W * 0.5f
                val cy = 225f
                fillPaint.shader = RadialGradient(
                    cx, cy, 265f,
                    intArrayOf(
                        Color.argb(alpha, 224, 255, 244),
                        Color.argb(alpha, 40, 245, 184),
                        Color.argb(alpha, 16, 68, 62),
                        Color.argb(alpha, 10, 14, 20)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null

                // Outer 12-hour chronometer dial rings + golden clock ticks
                val outerR = 132f
                val innerR = 84f
                strokePaint.strokeWidth = 4.6f
                strokePaint.color = Color.argb(alpha, 255, 212, 74)
                canvas.drawCircle(cx, cy, outerR, strokePaint)
                strokePaint.strokeWidth = 2.8f
                strokePaint.color = Color.argb(alpha, 48, 248, 192)
                canvas.drawCircle(cx, cy, innerR, strokePaint)

                for (h in 0 until 12) {
                    val a = (h * 30.0 + timeSec * 42.0) * PI / 180.0
                    val r0 = if (h % 3 == 0) outerR - 22f else outerR - 13f
                    strokePaint.strokeWidth = if (h % 3 == 0) 4.4f else 2.2f
                    strokePaint.color = if (h % 3 == 0) {
                        Color.argb(alpha, 255, 246, 178)
                    } else {
                        Color.argb(alpha, 56, 248, 196)
                    }
                    canvas.drawLine(
                        cx + (cos(a) * r0).toFloat(),
                        cy + (sin(a) * r0).toFloat(),
                        cx + (cos(a) * (outerR - 3f)).toFloat(),
                        cy + (sin(a) * (outerR - 3f)).toFloat(),
                        strokePaint
                    )
                }

                // Counter-rotating inner gear teeth
                for (tooth in 0 until 16) {
                    val a = (tooth * 22.5 - timeSec * 68.0) * PI / 180.0
                    strokePaint.strokeWidth = 3.2f
                    strokePaint.color = Color.argb((alpha * 0.85f).toInt(), 255, 214, 78)
                    canvas.drawLine(
                        cx + (cos(a) * (innerR - 10f)).toFloat(),
                        cy + (sin(a) * (innerR - 10f)).toFloat(),
                        cx + (cos(a) * (innerR + 10f)).toFloat(),
                        cy + (sin(a) * (innerR + 10f)).toFloat(),
                        strokePaint
                    )
                }

                // Sweeping twin golden time-blade clock hands
                strokePaint.strokeCap = Paint.Cap.ROUND
                val minuteAng = (timeSec * 145.0) * PI / 180.0
                val hourAng = (-timeSec * 52.0 - 45.0) * PI / 180.0
                strokePaint.strokeWidth = 6.2f
                strokePaint.color = Color.argb(alpha, 255, 244, 174)
                canvas.drawLine(
                    cx, cy,
                    cx + (cos(minuteAng) * 110f).toFloat(),
                    cy + (sin(minuteAng) * 110f).toFloat(),
                    strokePaint
                )
                strokePaint.strokeWidth = 7.4f
                strokePaint.color = Color.argb(alpha, 42, 248, 188)
                canvas.drawLine(
                    cx, cy,
                    cx + (cos(hourAng) * 74f).toFloat(),
                    cy + (sin(hourAng) * 74f).toFloat(),
                    strokePaint
                )
                fillPaint.color = Color.argb(alpha, 255, 252, 214)
                canvas.drawCircle(cx, cy, 11f, fillPaint)
            }
            MachineId.GOLD_TOWER_DESTINY -> {
                // Obsidian-Onyx & 24K Gold Double-Tier Kruun Temple Pyramid Cut-In!
                val cx = LCD_W * 0.5f
                val cy = 225f
                fillPaint.shader = RadialGradient(
                    cx, cy, 265f,
                    intArrayOf(
                        Color.argb(alpha, 255, 244, 178),
                        Color.argb(alpha, 255, 198, 48),
                        Color.argb(alpha, 128, 18, 42),
                        Color.argb(alpha, 16, 12, 18)
                    ),
                    floatArrayOf(0f, 0.34f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 60f, LCD_W.toFloat(), 400f, fillPaint)
                fillPaint.shader = null

                // Stepped 24K gold monumental tower pyramid silhouette
                scratchPath.reset()
                scratchPath.moveTo(cx, 108f)
                scratchPath.lineTo(cx + 148f, 342f)
                scratchPath.lineTo(cx - 148f, 342f)
                scratchPath.close()
                fillPaint.shader = LinearGradient(
                    cx, 108f, cx, 342f,
                    intArrayOf(
                        Color.argb((alpha * 0.92f).toInt(), 255, 232, 126),
                        Color.argb((alpha * 0.88f).toInt(), 188, 126, 22),
                        Color.argb((alpha * 0.94f).toInt(), 26, 16, 24)
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(scratchPath, fillPaint)
                fillPaint.shader = null
                strokePaint.strokeWidth = 4.6f
                strokePaint.color = Color.argb(alpha, 255, 238, 148)
                canvas.drawPath(scratchPath, strokePaint)

                // Twin tier Kruun orbital rings (Upper stage y=198, Lower destiny stage y=282)
                for (tier in 0..1) {
                    val ty = if (tier == 0) 196f else 284f
                    val rx = if (tier == 0) 58f else 98f
                    val ry = if (tier == 0) 20f else 30f
                    strokePaint.strokeWidth = if (tier == 0) 3.4f else 4.4f
                    strokePaint.color = if (tier == 0) {
                        Color.argb(alpha, 255, 224, 96)
                    } else {
                        Color.argb(alpha, 255, 56, 96)
                    }
                    canvas.drawOval(RectF(cx - rx, ty - ry, cx + rx, ty + ry), strokePaint)
                }

                // Glowing Crimson-Ruby Destiny V-Portal at center of lower Kruun + 4-point crown flare
                val vPulse = 14f + 4f * sin(timeSec * 16f)
                fillPaint.color = Color.argb(alpha, 255, 42, 86)
                canvas.drawCircle(cx, 284f, vPulse, fillPaint)
                strokePaint.strokeWidth = 3.0f
                strokePaint.color = Color.argb(alpha, 255, 246, 178)
                canvas.drawCircle(cx, 284f, vPulse + 5f, strokePaint)
                drawFourPointSparkle(cx, 128f, 16f + 5f * sin(timeSec * 14f), Color.argb(alpha, 255, 252, 212))
            }
        }
        canvas.restore()

        strokePaint.strokeWidth = 7f
        strokePaint.color = when (state.machineId) {
            MachineId.EVA_IMPACT -> Color.argb(alpha, 82, 255, 148)
            MachineId.OCEAN_PARADISE -> Color.argb(alpha, 128, 248, 255)
            MachineId.NEON_CYBER -> Color.argb(alpha, 48, 246, 255)
            MachineId.PRISM_AURORA -> Color.argb(alpha, 255, 118, 228)
            MachineId.ABYSSAL_TIDE -> Color.argb(alpha, 42, 248, 208)
            MachineId.SOLAR_EMPEROR -> Color.argb(alpha, 255, 224, 92)
            MachineId.CYBER_KRUUN -> Color.argb(alpha, 156, 255, 48)
            MachineId.COSMIC_LEVIATHAN -> Color.argb(alpha, 64, 242, 255)
            MachineId.MIDNIGHT_JAZZ_CASINO -> Color.argb(alpha, 255, 220, 112)
            MachineId.CHRONOS_OVERDRIVE -> Color.argb(alpha, 48, 248, 192)
            MachineId.GOLD_TOWER_DESTINY -> Color.argb(alpha, 255, 214, 78)
            else -> Color.argb(alpha, 255, 234, 118)
        }
        canvas.drawPath(cutPath, strokePaint)
    }

    private fun drawLcdParticles(state: GameLoopState, timeSec: Float) {
        if (state.phase == SpinPhase.ZENKAITEN_FREEZE || state.phase == SpinPhase.NEAR_MISS_REVEAL) {
            return
        }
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
                state.machineId == MachineId.PRISM_AURORA -> Color.HSVToColor(220, floatArrayOf((timeSec * 220f + i * 32f) % 360f, 0.85f, 1.0f))
                state.machineId == MachineId.ABYSSAL_TIDE -> if (i % 3 == 0) Color.argb(215, 255, 140, 36) else Color.argb(215, 0, 229, 184)
                state.machineId == MachineId.SOLAR_EMPEROR -> if (i % 3 == 0) Color.argb(220, 255, 86, 48) else Color.argb(220, 255, 222, 86)
                state.machineId == MachineId.CYBER_KRUUN -> if (i % 3 == 0) Color.argb(215, 255, 42, 174) else Color.argb(218, 156, 255, 42)
                state.machineId == MachineId.COSMIC_LEVIATHAN -> if (i % 3 == 0) Color.argb(220, 218, 236, 255) else Color.argb(220, 36, 236, 255)
                state.machineId == MachineId.MIDNIGHT_JAZZ_CASINO -> when (i % 3) {
                    0 -> Color.argb(222, 255, 220, 112)
                    1 -> Color.argb(215, 248, 48, 82)
                    else -> Color.argb(215, 36, 228, 142)
                }
                state.machineId == MachineId.CHRONOS_OVERDRIVE -> if (i % 3 == 0) Color.argb(222, 255, 212, 74) else Color.argb(220, 40, 245, 184)
                state.machineId == MachineId.GOLD_TOWER_DESTINY -> if (i % 3 == 0) Color.argb(218, 255, 56, 96) else Color.argb(222, 255, 212, 72)
                else -> Color.argb(150, 255, 175, 225)
            }
            canvas.drawCircle(px, py, radius, fillPaint)
        }
    }

    private fun drawCinematicEffects(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = LCD_H * 0.46f

        val isJackpotCinema = state.phase == SpinPhase.GIMMICK_CRASH ||
            state.phase == SpinPhase.BONUS_UPGRADE ||
            state.phase == SpinPhase.BONUS_PAYOUT

        if (state.phase == SpinPhase.ZENKAITEN_FREEZE) {
            drawZenkaitenCinemaBackdrop(state, timeSec)
        } else if (state.phase == SpinPhase.NEAR_MISS_REVEAL) {
            // Moody deep-shadow dramatic vignette isolating the agonizing ±1 center reel
            val tensionPulse = 0.5f + 0.5f * sin(timeSec * 8.5f)
            fillPaint.shader = RadialGradient(
                cx, 248f, 330f,
                intArrayOf(
                    Color.argb(72, 26, 18, 42),
                    Color.argb(176, 8, 6, 18),
                    Color.argb(232, 3, 2, 10)
                ),
                floatArrayOf(0f, 0.44f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
            fillPaint.shader = null

            // Subtle cold-silver / ember heartbeat halo behind center column
            fillPaint.shader = RadialGradient(
                cx, 248f, 128f,
                intArrayOf(
                    Color.argb((44 + 28 * tensionPulse).toInt(), 255, 62, 86),
                    Color.argb((28 + 20 * tensionPulse).toInt(), 110, 152, 218),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, 248f, 128f, fillPaint)
            fillPaint.shader = null
        } else if (isJackpotCinema) {
            drawJackpotRainbowStarburst(state, timeSec)
        } else if (state.phase == SpinPhase.RUSH_ST) {
            drawRushHyperVortex(state, timeSec)
        } else if (state.isHotSpin || state.phase == SpinPhase.PSEUDO_2 || state.sakiBareFlash > 0.05f) {
            val rays = 28
            strokePaint.strokeWidth = 3.8f
            for (k in 0 until rays) {
                val lineColor = when {
                    state.rainbowStrobe -> Color.HSVToColor(200, floatArrayOf((timeSec * 300f + k * 14f) % 360f, 0.95f, 1.0f))
                    state.sakiBareFlash > 0.05f -> Color.argb(195, 255, 28, 68)
                    state.machineId == MachineId.EVA_IMPACT -> Color.argb(175, 52, 255, 132)
                    state.machineId == MachineId.OCEAN_PARADISE -> Color.argb(175, 255, 196, 62)
                    state.machineId == MachineId.NEON_CYBER -> Color.argb(175, 0, 238, 255)
                    state.machineId == MachineId.SOLAR_EMPEROR -> Color.argb(185, 255, 212, 56)
                    state.machineId == MachineId.CYBER_KRUUN -> Color.argb(185, 152, 255, 42)
                    state.machineId == MachineId.COSMIC_LEVIATHAN -> Color.argb(185, 48, 238, 255)
                    state.machineId == MachineId.MIDNIGHT_JAZZ_CASINO -> Color.argb(185, 255, 216, 102)
                    state.machineId == MachineId.CHRONOS_OVERDRIVE -> Color.argb(185, 40, 245, 184)
                    state.machineId == MachineId.GOLD_TOWER_DESTINY -> Color.argb(185, 255, 210, 72)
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
            scratchPath.reset()
            val seed = (timeSec * 20f).toInt()
            scratchPath.moveTo(40f + (seed * 37 % 120), 0f)
            var bx = 90f + (seed * 53 % 180)
            var by = 90f
            for (step in 1..5) {
                bx += if ((seed + step) % 2 == 0) 52f else -52f
                by = step * 95f
                scratchPath.lineTo(bx.coerceIn(30f, LCD_W - 30f), by)
            }
            strokePaint.color = when (state.machineId) {
                MachineId.EVA_IMPACT -> Color.argb(235, 82, 255, 145)
                MachineId.NEON_CYBER -> Color.argb(235, 42, 245, 255)
                MachineId.SOLAR_EMPEROR -> Color.argb(235, 255, 232, 108)
                MachineId.CYBER_KRUUN -> Color.argb(235, 158, 255, 52)
                MachineId.COSMIC_LEVIATHAN -> Color.argb(235, 118, 246, 255)
                MachineId.MIDNIGHT_JAZZ_CASINO -> Color.argb(235, 255, 224, 118)
                MachineId.CHRONOS_OVERDRIVE -> Color.argb(235, 72, 255, 204)
                MachineId.GOLD_TOWER_DESTINY -> Color.argb(235, 255, 224, 92)
                else -> Color.argb(230, 255, 236, 118)
            }
            strokePaint.strokeWidth = 5.5f
            canvas.drawPath(scratchPath, strokePaint)
        }

        // Act 2 mid-reach CHANCE UP radial diagonal golden-crimson speed-rays across upper-mid LCD
        if (state.chanceUpFlash > 0.02f) {
            val f = state.chanceUpFlash.coerceIn(0f, 1f)
            val rayCx = LCD_W * 0.5f
            val rayCy = 178f
            strokePaint.strokeCap = Paint.Cap.ROUND
            for (k in 0 until 20) {
                val ang = (k * 18.0 + timeSec * 72.0) * PI / 180.0
                val r0 = 38f + (1f - f) * 52f
                val r1 = 320f
                strokePaint.strokeWidth = if (k % 2 == 0) (5.5f * f + 1.5f) else (3.0f * f + 1.0f)
                strokePaint.color = if (k % 2 == 0) {
                    Color.argb((215 * f).toInt().coerceIn(0, 255), 255, 214, 62)
                } else {
                    Color.argb((195 * f).toInt().coerceIn(0, 255), 255, 38, 72)
                }
                canvas.drawLine(
                    rayCx + (cos(ang) * r0).toFloat(),
                    rayCy + (sin(ang) * r0).toFloat(),
                    rayCx + (cos(ang) * r1).toFloat(),
                    rayCy + (sin(ang) * r1).toFloat(),
                    strokePaint
                )
            }
            // Golden-crimson upper-mid flash surge bloom
            fillPaint.shader = RadialGradient(
                rayCx, rayCy, 255f,
                intArrayOf(
                    Color.argb((155 * f).toInt().coerceIn(0, 255), 255, 244, 178),
                    Color.argb((95 * f).toInt().coerceIn(0, 255), 255, 58, 68),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(rayCx, rayCy, 255f, fillPaint)
            fillPaint.shader = null
        }

        // Act 3 SP Climax Duel intense outer vignette + battle flank focus beams
        if (state.phase == SpinPhase.SP_REACH_BATTLE && state.spActStage == 3) {
            val duelPulse = 0.5f + 0.5f * sin(timeSec * 18f)
            fillPaint.shader = RadialGradient(
                cx, 248f, 345f,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb((84 + 34 * duelPulse).toInt(), 36, 4, 16),
                    Color.argb((182 + 42 * duelPulse).toInt(), 12, 2, 10)
                ),
                floatArrayOf(0.24f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
            fillPaint.shader = null
        }

        // Blazing crimson/gold in-LCD 先バレ!! shockwave rings + volumetric burst
        if (state.sakiBareFlash > 0.05f) {
            val f = state.sakiBareFlash.coerceIn(0f, 1f)
            fillPaint.shader = RadialGradient(
                cx, cy, 285f,
                intArrayOf(
                    Color.argb((f * 135).toInt(), 255, 46, 84),
                    Color.argb((f * 78).toInt(), 255, 196, 48),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, 285f, fillPaint)
            fillPaint.shader = null

            val r1 = (1f - f) * 320f + 40f
            strokePaint.color = Color.argb((f * 165).toInt(), 255, 16, 48)
            strokePaint.strokeWidth = 24f * f + 6f
            canvas.drawCircle(cx, cy, r1, strokePaint)

            strokePaint.color = Color.argb((f * 255).toInt(), 255, 32, 74)
            strokePaint.strokeWidth = 10f * f + 2.5f
            canvas.drawCircle(cx, cy, r1, strokePaint)

            strokePaint.color = Color.argb((f * 245).toInt(), 255, 244, 178)
            strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = 3.2f * f + 1f
            canvas.drawCircle(cx, cy, r1, strokePaint)

            val r2 = ((1f - f) * 235f + 18f)
            strokePaint.color = Color.argb((f * 225).toInt(), 255, 212, 64)
            strokePaint.strokeWidth = 6.5f * f + 1.5f
            canvas.drawCircle(cx, cy, r2, strokePaint)
        }
    }

    /**
     * Ultra-premium "全回転フリーズ (SpinPhase.ZENKAITEN_FREEZE)" theatrical backdrop drawn behind the
     * 3 synchronized giant reels:
     * - Deep royal-crimson/midnight theatrical depth scrim (prevents white blowout!)
     * - Majestic rotating golden-rainbow celestial sunburst rays
     * - Ascending 3D helical gold-diamond particle vortex
     * - Luminous concentric pulsing golden corona rings centered behind all 3 reels
     */
    private fun drawZenkaitenCinemaBackdrop(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = 252f
        val progress = state.zenkaitenProgress.coerceIn(0f, 1f)
        val isLocked = progress >= 0.78f

        // 1. Theatrical deep crimson-obsidian radial depth vignette so golden/rainbow FX shine without white blowout
        fillPaint.shader = RadialGradient(
            cx, cy, 340f,
            intArrayOf(
                Color.argb(122, 42, 12, 26),
                Color.argb(168, 18, 6, 24),
                Color.argb(212, 6, 3, 14)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
        fillPaint.shader = null

        // 2. Majestic golden-rainbow celestial sunburst rotating smoothly behind the synchronized reels
        val rayCount = 24
        val outerR = 390f
        val rotSpeed = if (isLocked) 28.0 else 15.0
        val baseAngleDeg = timeSec * rotSpeed
        for (i in 0 until rayCount) {
            val aCenter = (baseAngleDeg + i * (360.0 / rayCount)) * PI / 180.0
            val halfSpread = if (i % 2 == 0) 0.076 else 0.046
            val isGoldRay = i % 2 == 0
            val innerCol = if (isGoldRay) {
                Color.argb(if (isLocked) 128 else 104, 255, 224, 96)
            } else {
                val hue = ((timeSec * 120f + i * 18f) % 360f + 360f) % 360f
                Color.HSVToColor(if (isLocked) 96 else 76, floatArrayOf(hue, 0.78f, 1.0f))
            }
            val midCol = if (isGoldRay) {
                Color.argb(if (isLocked) 78 else 58, 242, 162, 24)
            } else {
                val hue = ((timeSec * 120f + i * 18f + 32f) % 360f + 360f) % 360f
                Color.HSVToColor(46, floatArrayOf(hue, 0.85f, 0.95f))
            }

            scratchPath.reset()
            scratchPath.moveTo(cx, cy)
            scratchPath.lineTo(
                cx + (cos(aCenter - halfSpread) * outerR).toFloat(),
                cy + (sin(aCenter - halfSpread) * outerR).toFloat()
            )
            scratchPath.lineTo(
                cx + (cos(aCenter + halfSpread) * outerR).toFloat(),
                cy + (sin(aCenter + halfSpread) * outerR).toFloat()
            )
            scratchPath.close()

            fillPaint.shader = RadialGradient(
                cx, cy, outerR,
                intArrayOf(innerCol, midCol, Color.TRANSPARENT),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(scratchPath, fillPaint)
        }
        fillPaint.shader = null

        // Controlled warm amber-gold celestial core bloom (rich glow, zero white blowout)
        val corePulse = 186f + 12f * sin(timeSec * 7.5f)
        fillPaint.shader = RadialGradient(
            cx, cy, corePulse,
            intArrayOf(
                Color.argb(if (isLocked) 132 else 98, 255, 224, 108),
                Color.argb(if (isLocked) 68 else 46, 232, 134, 22),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, corePulse, fillPaint)
        fillPaint.shader = null

        // 3. Ascending 3D helical gold-diamond particle vortex rising across the entire celestial stage
        val diamondCount = 36
        for (i in 0 until diamondCount) {
            val seed = i * 1.6180339f
            val riseSpeed = 76f + (i % 5) * 20f
            val ySpan = 380f
            val py = 426f - ((timeSec * riseSpeed + i * 31f) % ySpan)
            val normH = ((426f - py) / ySpan).coerceIn(0f, 1f)
            val helixAngle = timeSec * (1.7f + (i % 3) * 0.35f) + seed * 5.2f + normH * 3.8f
            val orbitRadius = (72f + (i % 5) * 38f) * (0.76f + 0.34f * sin(normH * PI).toFloat())
            val px = cx + cos(helixAngle) * orbitRadius
            val depth = 0.5f + 0.5f * sin(helixAngle)
            val halfW = (3.4f + (i % 3) * 1.6f) * (0.72f + 0.55f * depth)
            val halfH = halfW * 1.48f
            val alpha = (115 + 125 * depth).toInt().coerceIn(90, 240)

            scratchPath.reset()
            scratchPath.moveTo(px, py - halfH)
            scratchPath.lineTo(px + halfW, py)
            scratchPath.lineTo(px, py + halfH)
            scratchPath.lineTo(px - halfW, py)
            scratchPath.close()

            fillPaint.shader = null
            fillPaint.color = when {
                i % 6 == 0 -> Color.HSVToColor(alpha, floatArrayOf((timeSec * 180f + i * 36f) % 360f, 0.52f, 1.0f))
                i % 2 == 0 -> Color.argb(alpha, 255, 224, 96)
                else -> Color.argb(alpha, 255, 246, 198)
            }
            canvas.drawPath(scratchPath, fillPaint)

            strokePaint.strokeWidth = 1.0f
            strokePaint.color = Color.argb((alpha * 0.85f).toInt(), 255, 252, 228)
            canvas.drawPath(scratchPath, strokePaint)
        }

        // 4. Grand unifying golden-rainbow corona ring embracing all 3 synchronized giant reels
        val grandPulse = 4.5f * sin(timeSec * 6.5f)
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = 3.2f
        val grandHue = (timeSec * 150f) % 360f
        strokePaint.shader = LinearGradient(
            cx - 228f, cy - 102f, cx + 228f, cy + 102f,
            intArrayOf(
                Color.argb(190, 255, 224, 96),
                Color.HSVToColor(185, floatArrayOf(grandHue, 0.65f, 1.0f)),
                Color.argb(215, 255, 244, 178),
                Color.HSVToColor(185, floatArrayOf((grandHue + 140f) % 360f, 0.65f, 1.0f)),
                Color.argb(190, 255, 206, 72)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(
            RectF(cx - 228f - grandPulse, cy - 100f - grandPulse * 0.5f, cx + 228f + grandPulse, cy + 100f + grandPulse * 0.5f),
            strokePaint
        )
        strokePaint.shader = null

        // 5. Luminous concentric golden corona rings pulsing directly behind each of the 3 reels
        val reelXs = listOf(LCD_W * 0.22f, LCD_W * 0.50f, LCD_W * 0.78f)
        for (idx in 0..2) {
            val rx = reelXs[idx]
            val pulse = 0.5f + 0.5f * sin(timeSec * (if (isLocked) 14f else 8f) - idx * 0.85f)
            val auraR = (if (isLocked) 84f else 74f) + pulse * 8f

            // Soft golden corona aura behind reel digit
            fillPaint.shader = RadialGradient(
                rx, cy, auraR,
                intArrayOf(
                    Color.argb((if (isLocked) 136 else 96 + (32 * pulse).toInt()), 255, 224, 102),
                    Color.argb(56, 238, 152, 24),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(rx, cy, auraR, fillPaint)
            fillPaint.shader = null

            // Inner solid pulsing 24K gold corona ring
            val innerR = 52f + pulse * 4.5f
            strokePaint.strokeWidth = if (isLocked) 3.6f else 2.8f
            strokePaint.color = Color.argb((175 + 65 * pulse).toInt().coerceIn(0, 255), 255, 232, 124)
            canvas.drawCircle(rx, cy, innerR, strokePaint)

            // Outer rotating 3-arc celestial golden halo
            val outerCoronaR = 68f + pulse * 5.5f
            val spinBase = timeSec * (if (idx == 1) -68f else 54f) + idx * 40f
            scratchRect.set(rx - outerCoronaR, cy - outerCoronaR, rx + outerCoronaR, cy + outerCoronaR)
            strokePaint.strokeWidth = 2.4f
            strokePaint.color = Color.argb((150 + 70 * pulse).toInt().coerceIn(0, 255), 255, 206, 68)
            for (seg in 0 until 3) {
                canvas.drawArc(scratchRect, spinBase + seg * 120f, 82f, false, strokePaint)
            }

            // 8 subtle radial corona flare ticks
            strokePaint.strokeWidth = 1.6f
            strokePaint.color = Color.argb((130 + 60 * pulse).toInt().coerceIn(0, 255), 255, 248, 198)
            for (k in 0 until 8) {
                val a = (k * 45.0 + timeSec * 24.0) * PI / 180.0
                val r0 = innerR + 3f
                val r1 = outerCoronaR + 6f
                canvas.drawLine(
                    rx + (cos(a) * r0).toFloat(),
                    cy + (sin(a) * r0).toFloat(),
                    rx + (cos(a) * r1).toFloat(),
                    cy + (sin(a) * r1).toFloat(),
                    strokePaint
                )
            }
        }
    }

    /**
     * Full-screen radial rainbow starburst & high-velocity speedline explosion for
     * GIMMICK_CRASH / BONUS_UPGRADE / BONUS_PAYOUT jackpot lock-in cinema.
     */
    private fun drawJackpotRainbowStarburst(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = 204f
        val wedgeCount = 24
        val outerR = 395f
        val rotSpeed = if (state.phase == SpinPhase.GIMMICK_CRASH || state.rainbowStrobe) 52.0 else 30.0
        val baseAngleDeg = timeSec * rotSpeed

        // 1. Alternating wide prismatic rainbow starburst wedges rotating cleanly across the entire LCD
        for (i in 0 until wedgeCount) {
            val aCenter = (baseAngleDeg + i * (360.0 / wedgeCount)) * PI / 180.0
            val halfSpread = if (i % 2 == 0) 0.082 else 0.048
            val hue = ((timeSec * 190f + i * (360f / wedgeCount)) % 360f + 360f) % 360f
            val alphaInner = if (state.rainbowStrobe || state.phase == SpinPhase.GIMMICK_CRASH) 168 else 132
            val wedgeCol = Color.HSVToColor(alphaInner, floatArrayOf(hue, 0.90f, 1.0f))
            val tipCol = Color.HSVToColor(32, floatArrayOf((hue + 24f) % 360f, 0.95f, 1.0f))

            scratchPath.reset()
            scratchPath.moveTo(cx, cy)
            scratchPath.lineTo(
                cx + (cos(aCenter - halfSpread) * outerR).toFloat(),
                cy + (sin(aCenter - halfSpread) * outerR).toFloat()
            )
            scratchPath.lineTo(
                cx + (cos(aCenter + halfSpread) * outerR).toFloat(),
                cy + (sin(aCenter + halfSpread) * outerR).toFloat()
            )
            scratchPath.close()

            fillPaint.shader = RadialGradient(
                cx, cy, outerR,
                intArrayOf(Color.argb(alphaInner + 40, 255, 252, 212), wedgeCol, tipCol),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(scratchPath, fillPaint)
        }
        fillPaint.shader = null

        // 2. High-velocity razor speedlines shooting outward over the starburst
        val streakCount = 32
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (k in 0 until streakCount) {
            val ang = (k * (360.0 / streakCount) - timeSec * 82.0) * PI / 180.0
            val phase = ((timeSec * 3.4f + k * 0.27f) % 1.0f)
            val r0 = 56f + phase * 110f
            val r1 = (r0 + 145f + (k % 3) * 45f).coerceAtMost(385f)
            strokePaint.strokeWidth = if (k % 3 == 0) 4.2f else 2.2f
            strokePaint.color = if (k % 4 == 0) {
                Color.argb(235, 255, 254, 224)
            } else {
                val hue = ((timeSec * 280f + k * 22f) % 360f + 360f) % 360f
                Color.HSVToColor(215, floatArrayOf(hue, 0.85f, 1.0f))
            }
            canvas.drawLine(
                cx + (cos(ang) * r0).toFloat(),
                cy + (sin(ang) * r0).toFloat(),
                cx + (cos(ang) * r1).toFloat(),
                cy + (sin(ang) * r1).toFloat(),
                strokePaint
            )
        }

        // 3. Blazing white-gold detonation core + outer sparkling prismatic glints
        val coreR = 178f + 16f * sin(timeSec * 15f)
        fillPaint.shader = RadialGradient(
            cx, cy, coreR,
            intArrayOf(
                Color.argb(195, 255, 254, 224),
                Color.argb(128, 255, 206, 58),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR, fillPaint)
        fillPaint.shader = null

        // 4. Radial prism reticle burst + decaying blinding white-to-rainbow starburst flash
        //    on GIMMICK_CRASH (phaseElapsed < 0.30f) and BONUS_UPGRADE step transitions
        val crashFlash = if (state.phase == SpinPhase.GIMMICK_CRASH && state.phaseElapsed < 0.30f) {
            (1f - state.phaseElapsed / 0.30f).coerceIn(0f, 1f)
        } else 0f
        val stepFlash = if (state.phase == SpinPhase.BONUS_UPGRADE && upgradeFlashTimer > 0f) {
            (upgradeFlashTimer / 0.28f).coerceIn(0f, 1f)
        } else 0f
        val impactFlash = maxOf(crashFlash, stepFlash)
        if (impactFlash > 0.01f) {
            val reticleR = 96f + (1f - impactFlash) * 145f
            val reticleHue = (timeSec * 420f) % 360f
            strokePaint.strokeCap = Paint.Cap.ROUND
            strokePaint.strokeWidth = 4.2f * impactFlash + 1.4f
            strokePaint.color = Color.HSVToColor((235 * impactFlash).toInt().coerceIn(0, 255), floatArrayOf(reticleHue, 0.85f, 1.0f))
            canvas.drawCircle(cx, cy, reticleR, strokePaint)
            strokePaint.strokeWidth = 2.4f * impactFlash + 1.0f
            strokePaint.color = Color.argb((245 * impactFlash).toInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawCircle(cx, cy, reticleR * 0.64f, strokePaint)

            // 8 radial prism reticle crosshair ticks
            for (t in 0 until 8) {
                val a = (t * 45.0 + timeSec * 120.0) * PI / 180.0
                val rIn = reticleR * 0.48f
                val rOut = reticleR * 1.18f
                strokePaint.color = if (t % 2 == 0) {
                    Color.argb((240 * impactFlash).toInt().coerceIn(0, 255), 255, 255, 255)
                } else {
                    Color.HSVToColor((220 * impactFlash).toInt().coerceIn(0, 255), floatArrayOf((reticleHue + t * 45f) % 360f, 0.90f, 1.0f))
                }
                canvas.drawLine(
                    cx + (cos(a) * rIn).toFloat(),
                    cy + (sin(a) * rIn).toFloat(),
                    cx + (cos(a) * rOut).toFloat(),
                    cy + (sin(a) * rOut).toFloat(),
                    strokePaint
                )
            }

            // Blinding white-to-rainbow starburst flash behind hero digits
            val burstR = 340f
            fillPaint.shader = RadialGradient(
                cx, cy, burstR,
                intArrayOf(
                    Color.argb((245 * impactFlash).toInt().coerceIn(0, 255), 255, 255, 255),
                    Color.HSVToColor((195 * impactFlash).toInt().coerceIn(0, 255), floatArrayOf(reticleHue, 0.72f, 1.0f)),
                    Color.HSVToColor((115 * impactFlash).toInt().coerceIn(0, 255), floatArrayOf((reticleHue + 120f) % 360f, 0.90f, 1.0f)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.34f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, burstR, fillPaint)
            fillPaint.shader = null
        }

        for (s in 0 until 10) {
            val sa = (s * 36.0 + timeSec * 42.0) * PI / 180.0
            val sr = 185f + (s % 3) * 42f
            val sx = cx + (cos(sa) * sr).toFloat()
            val sy = cy + (sin(sa) * sr * 0.78f).toFloat()
            if (sx in 20f..492f && sy in 24f..420f) {
                val starR = 6f + 4f * (0.5f + 0.5f * sin(timeSec * 16f + s * 1.7f))
                drawFourPointSparkle(sx, sy, starR, Color.argb(235, 255, 254, 218))
            }
        }
    }

    /**
     * Hyper-energy rotating vortex & dense radial speedlines for SpinPhase.RUSH_ST.
     */
    private fun drawRushHyperVortex(state: GameLoopState, timeSec: Float) {
        val cx = 224f
        val cy = 266f
        val accentCol = rushAccentColor(state.machineId)
        val rA = Color.red(accentCol)
        val gA = Color.green(accentCol)
        val bA = Color.blue(accentCol)

        // 1. Swirling concentric energy vortex arcs pulsing rapidly outward
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (ring in 0 until 5) {
            val phase = ((timeSec * 1.85f + ring * 0.20f) % 1.0f)
            val rad = 52f + phase * 245f
            val alpha = ((1f - phase) * 195f).toInt().coerceIn(28, 195)
            val startDeg = (timeSec * (140f + ring * 34f) + ring * 68f) % 360f
            scratchRect.set(cx - rad, cy - rad * 0.86f, cx + rad, cy + rad * 0.86f)
            strokePaint.strokeWidth = 6.5f - phase * 3.5f
            strokePaint.color = if (ring % 2 == 0) {
                Color.argb(alpha, rA, gA, bA)
            } else {
                Color.argb(alpha, 255, 218, 86)
            }
            canvas.drawArc(scratchRect, startDeg, 125f, false, strokePaint)
            canvas.drawArc(scratchRect, startDeg + 180f, 115f, false, strokePaint)
        }

        // 2. Dense high-velocity radial speedlines streaming out of the hyperspace core
        val rays = 36
        for (k in 0 until rays) {
            val ang = (k * (360.0 / rays) + timeSec * 108.0) * PI / 180.0
            val burst = ((timeSec * 4.2f + k * 0.19f) % 1.0f)
            val r0 = 74f + burst * 68f
            val r1 = 360f
            strokePaint.strokeWidth = if (k % 3 == 0) 4.4f else 2.4f
            strokePaint.color = when {
                state.rainbowStrobe -> Color.HSVToColor(215, floatArrayOf((timeSec * 320f + k * 14f) % 360f, 0.92f, 1.0f))
                k % 4 == 0 -> Color.argb(210, 255, 246, 178)
                else -> Color.argb(185, rA, gA, bA)
            }
            canvas.drawLine(
                cx + (cos(ang) * r0).toFloat(),
                cy + (sin(ang) * r0).toFloat(),
                cx + (cos(ang) * r1).toFloat(),
                cy + (sin(ang) * r1).toFloat(),
                strokePaint
            )
        }
    }

    private fun drawGiantReels(state: GameLoopState, timeSec: Float) {
        if (state.phase == SpinPhase.BONUS_PAYOUT || state.phase == SpinPhase.GIMMICK_CRASH ||
            state.phase == SpinPhase.BONUS_UPGRADE
        ) {
            return
        }

        val digits = listOf(state.reelDigits.first, state.reelDigits.second, state.reelDigits.third)
        val bounceTimers = listOf(
            state.reelBounceTimers.first.coerceIn(0f, 1f),
            state.reelBounceTimers.second.coerceIn(0f, 1f),
            state.reelBounceTimers.third.coerceIn(0f, 1f)
        )
        val isZenkaiten = state.phase == SpinPhase.ZENKAITEN_FREEZE
        val isRush = state.phase == SpinPhase.RUSH_ST
        val isPushLayout = state.phase == SpinPhase.PUSH_CLIMAX || state.pushPromptActive
        val isNearMiss = state.phase == SpinPhase.NEAR_MISS_REVEAL
        val isAct3SlowCrawl = state.phase == SpinPhase.SP_REACH_BATTLE && state.spActStage == 3
        // During RUSH_ST, center reels cleanly inside [18..430] left of the vertical right-shoot rail
        // and strictly between ST Countdown (y<=210) and bottom RUSH guide strip (y>=374)!
        // During PUSH_CLIMAX / pushPromptActive, elevate reels cleanly above the lower-center 3D PUSH console!
        // During ZENKAITEN_FREEZE, seat synchronized giant reels cleanly between top header (y<=126)
        // and lower climax callout (y>=368)!
        val xs = if (isRush) {
            listOf(96f, 224f, 352f)
        } else {
            listOf(LCD_W * 0.22f, LCD_W * 0.50f, LCD_W * 0.78f)
        }
        val baseY = when {
            isZenkaiten -> 252f
            isRush -> 296f
            isPushLayout -> 170f
            else -> 248f
        }
        val clipTop = when {
            isZenkaiten -> 144f
            isRush -> 224f
            isPushLayout -> 92f
            else -> 145f
        }
        val clipBot = when {
            isZenkaiten -> 358f
            isRush -> 368f
            isPushLayout -> 248f
            else -> 345f
        }
        val clipHalfW = if (isRush) 62f else 78f

        if (isZenkaiten) {
            val progress = state.zenkaitenProgress.coerceIn(0f, 1f)
            val isLocked = progress >= 0.78f
            val rawStep = if (isLocked) 6f else (progress / 0.78f) * 6f
            val frac = if (isLocked) 0f else (rawStep - kotlin.math.floor(rawStep.toDouble()).toFloat()).coerceIn(0f, 1f)
            val glideY = frac * 126f
            val lockScale = if (isLocked) {
                val lockT = ((progress - 0.78f) / 0.22f).coerceIn(0f, 1f)
                if (lockT < 0.28f) {
                    1.04f + 0.14f * sin((lockT / 0.28f) * PI).toFloat()
                } else {
                    1.04f + 0.03f * sin(timeSec * 14f)
                }
            } else {
                1.00f
            }

            for (i in 0..2) {
                val digit = digits[i]
                canvas.save()
                canvas.clipRect(xs[i] - clipHalfW, clipTop, xs[i] + clipHalfW, clipBot)
                if (!isLocked) {
                    val nextDigit = (digit % 9) + 1
                    val prevDigit = ((digit + 7) % 9) + 1
                    val incomingAlpha = (180 + (75f * frac).toInt()).coerceIn(180, 255)
                    val leavingAlpha = (255 - (80f * frac).toInt()).coerceIn(175, 255)
                    drawSingleReelDigit(
                        digit = nextDigit,
                        x = xs[i],
                        y = baseY - 126f + glideY,
                        scale = 0.96f + 0.04f * frac,
                        alpha = incomingAlpha,
                        machineId = state.machineId,
                        timeSec = timeSec,
                        jewelSparkle = (nextDigit == 7),
                        hotRainbow = true
                    )
                    drawSingleReelDigit(
                        digit = digit,
                        x = xs[i],
                        y = baseY + glideY,
                        scale = 1.0f - 0.04f * frac,
                        alpha = leavingAlpha,
                        machineId = state.machineId,
                        timeSec = timeSec,
                        jewelSparkle = (digit == 7),
                        hotRainbow = true
                    )
                    drawSingleReelDigit(
                        digit = prevDigit,
                        x = xs[i],
                        y = baseY + 126f + glideY,
                        scale = 0.90f,
                        alpha = 110,
                        machineId = state.machineId,
                        timeSec = timeSec,
                        hotRainbow = true
                    )
                } else {
                    drawSingleReelDigit(
                        digit = digit,
                        x = xs[i],
                        y = baseY,
                        scale = lockScale,
                        alpha = 255,
                        machineId = state.machineId,
                        timeSec = timeSec,
                        jewelSparkle = true,
                        hotRainbow = true
                    )
                }
                canvas.restore()
            }
            return
        }

        val forceAllStopped = state.phase == SpinPhase.IDLE ||
            state.phase == SpinPhase.GIMMICK_CRASH ||
            state.phase == SpinPhase.BONUS_UPGRADE ||
            state.phase == SpinPhase.BONUS_PAYOUT ||
            state.phase == SpinPhase.NEAR_MISS_REVEAL ||
            state.phase == SpinPhase.PUSH_CLIMAX
        val stripStep = when {
            isRush -> 96f
            isPushLayout -> 102f
            else -> 124f
        }

        for (col in 0..2) {
            val stopped = forceAllStopped || ((state.reelStopMask and (1 shl col)) != 0)
            val digit = digits[col]
            val colX = xs[col]
            val baseScale = when {
                isRush -> 0.74f
                isPushLayout -> 0.78f + if (col == 1) 0.04f * sin(timeSec * 18f) else 0f
                isNearMiss && col == 1 -> 1.07f + 0.03f * sin(timeSec * 14f)
                col == 1 && state.isHotSpin -> 1.11f + 0.04f * sin(timeSec * 15f)
                else -> 1.0f
            }

            canvas.save()
            canvas.clipRect(colX - clipHalfW, clipTop, colX + clipHalfW, clipBot)

            if (!stopped) {
                // Smooth continuous vertical strip scrolling with per-column phase offsets
                val colPhaseOffset = when (col) {
                    0 -> 0.0f
                    1 -> 0.37f
                    else -> 0.71f
                }
                val stripPhase = if (isAct3SlowCrawl && col == 1) {
                    val act3Elapsed = (state.phaseElapsed - 3.30f).coerceAtLeast(0f)
                    val slowTravel = if (act3Elapsed > 0.001f) {
                        act3Elapsed * 2.25f - act3Elapsed * act3Elapsed * 0.32f
                    } else {
                        state.reelScrollOffset * 0.35f
                    }
                    ((slowTravel + colPhaseOffset) % 1.0f + 1.0f) % 1.0f
                } else {
                    ((state.reelScrollOffset + colPhaseOffset) % 1.0f + 1.0f) % 1.0f
                }

                // Faint vertical speed streaks inside spinning column strip window
                val streakAlpha = if (isAct3SlowCrawl && col == 1) 26 else 58
                val streakCount = if (isAct3SlowCrawl && col == 1) 3 else 6
                strokePaint.strokeCap = Paint.Cap.ROUND
                for (s in 0 until streakCount) {
                    val sx = colX + ((s - (streakCount - 1) * 0.5f) * (clipHalfW * 0.32f))
                    val sPhase = ((stripPhase * 1.8f + s * 0.23f + col * 0.17f) % 1.0f)
                    val sy0 = clipTop + sPhase * (clipBot - clipTop) - 24f
                    val sLen = if (isAct3SlowCrawl && col == 1) 24f else 52f
                    strokePaint.strokeWidth = if (s % 2 == 0) 2.2f else 1.2f
                    strokePaint.color = Color.argb(streakAlpha, 232, 246, 255)
                    canvas.drawLine(sx, sy0, sx, sy0 + sLen, strokePaint)
                }

                val glideY = stripPhase * stripStep
                val motionScaleY = if (isAct3SlowCrawl && col == 1) 1.02f else 1.10f
                val upperDigit = (digit % 9) + 1       // d + 1 gliding in from top
                val lowerDigit = ((digit + 7) % 9) + 1 // d - 1 gliding out bottom
                val stripEntries = listOf(
                    upperDigit to (baseY - stripStep + glideY),
                    digit to (baseY + glideY),
                    lowerDigit to (baseY + stripStep + glideY)
                )
                val baseAlpha = if (isAct3SlowCrawl && col == 1) 252 else 224
                for ((dVal, drawY) in stripEntries) {
                    if (drawY < clipTop - 92f || drawY > clipBot + 92f) continue
                    val distNorm = (kotlin.math.abs(drawY - baseY) / (stripStep * 1.15f)).coerceIn(0f, 1f)
                    val itemAlpha = (baseAlpha * (1f - distNorm * 0.45f)).toInt().coerceIn(92, 255)
                    drawSingleReelDigit(
                        digit = dVal,
                        x = colX,
                        y = drawY,
                        scale = baseScale,
                        alpha = itemAlpha,
                        machineId = state.machineId,
                        timeSec = timeSec,
                        jewelSparkle = (dVal == 7 && (state.isHotSpin || isRush) && distNorm < 0.35f),
                        hotRainbow = state.isHotSpin || isRush || state.rainbowStrobe,
                        scaleYMult = motionScaleY
                    )
                }
            } else {
                // Mechanical overshoot-rebound spring bounce-stop on reel lock!
                val bounceT = bounceTimers[col]
                val bounceDy = if (bounceT > 0.001f) {
                    (sin(bounceT * PI * 2.2) * 15.0 * bounceT).toFloat()
                } else {
                    0f
                }
                val bounceScaleY = 1.0f + 0.08f * bounceT

                // Subtle lock-impact flare behind column when Left/Right/Center slams into place
                if (bounceT > 0.04f) {
                    fillPaint.shader = RadialGradient(
                        colX, baseY, 72f,
                        intArrayOf(
                            Color.argb((125 * bounceT).toInt().coerceIn(0, 255), 255, 248, 198),
                            Color.argb((60 * bounceT).toInt().coerceIn(0, 255), 255, 192, 56),
                            Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(colX, baseY, 72f, fillPaint)
                    fillPaint.shader = null
                }

                // Agonizing subtle quiver pulse on center reel during NEAR_MISS_REVEAL (±1 slot off)
                val quiverWeight = if (isNearMiss && col == 1) (1f - bounceT).coerceIn(0f, 1f) else 0f
                val quiverX = if (quiverWeight > 0f) sin(timeSec * 36f) * 1.9f * quiverWeight else 0f
                val quiverY = if (quiverWeight > 0f) cos(timeSec * 31f) * 1.3f * quiverWeight else 0f
                val lockedAlpha = if (isNearMiss && col != 1) 204 else 255

                drawSingleReelDigit(
                    digit = digit,
                    x = colX + quiverX,
                    y = baseY + bounceDy + quiverY,
                    scale = baseScale,
                    alpha = lockedAlpha,
                    machineId = state.machineId,
                    timeSec = timeSec,
                    jewelSparkle = (digit == 7 && (state.isHotSpin || isRush || (isNearMiss && col != 1))),
                    hotRainbow = state.isHotSpin || isRush || state.rainbowStrobe,
                    scaleYMult = bounceScaleY
                )
            }
            canvas.restore()
        }
    }

    /**
     * 5-Layer 3D Beveled Japanese Pachinko Reel Figure:
     * 1. Deepened extruded drop-shadow + inner bevel ridge offset
     * 2. Pitch-dark outer armor contour
     * 3. Metallic 24K Gold / Chrome-Rainbow beveled rim gradient
     * 4. Fiery multi-stop core fill
     * 5. Bright animated chrome/rainbow diagonal gloss light-sweep + jewel diamond glint!
     */
    private fun drawSingleReelDigit(
        digit: Int,
        x: Float,
        y: Float,
        scale: Float,
        alpha: Int,
        machineId: MachineId,
        timeSec: Float,
        jewelSparkle: Boolean = false,
        hotRainbow: Boolean = false,
        scaleYMult: Float = 1.0f
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale * scaleYMult)

        val digitStr = digit.toString()
        val isOdd = digit % 2 == 1
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND
        textPaint.typeface = when (machineId) {
            MachineId.EVA_IMPACT, MachineId.NEON_CYBER, MachineId.PRISM_AURORA, MachineId.CYBER_KRUUN,
            MachineId.COSMIC_LEVIATHAN, MachineId.CHRONOS_OVERDRIVE -> displayItalicTypeface
            else -> displayTypeface
        }
        textPaint.textSize = fitTextSize(digitStr, 142f, 134f, strokeFactor = 0.16f)

        // Layer 1: Deepened extruded 3D drop shadow + stepped bevel ridge off LCD backdrop
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = 22f
        textPaint.shader = null
        textPaint.color = Color.argb((alpha * 0.78f).toInt(), 4, 2, 10)
        canvas.drawText(digitStr, 5f, 59f, textPaint)
        textPaint.strokeWidth = 19f
        textPaint.color = Color.argb((alpha * 0.55f).toInt(), 36, 16, 48)
        canvas.drawText(digitStr, 2.5f, 54.5f, textPaint)

        // Layer 2: Heavy pitch-dark armor outline
        textPaint.strokeWidth = 18f
        textPaint.color = when {
            machineId == MachineId.EVA_IMPACT -> Color.argb(alpha, 24, 4, 52)
            machineId == MachineId.OCEAN_PARADISE -> Color.argb(alpha, 6, 30, 74)
            machineId == MachineId.NEON_CYBER -> Color.argb(alpha, 18, 4, 46)
            machineId == MachineId.PRISM_AURORA -> Color.argb(alpha, 26, 6, 54)
            machineId == MachineId.ABYSSAL_TIDE -> Color.argb(alpha, 4, 20, 44)
            machineId == MachineId.SOLAR_EMPEROR -> Color.argb(alpha, 58, 8, 6)
            machineId == MachineId.CYBER_KRUUN -> Color.argb(alpha, 12, 20, 26)
            machineId == MachineId.COSMIC_LEVIATHAN -> Color.argb(alpha, 6, 16, 48)
            machineId == MachineId.MIDNIGHT_JAZZ_CASINO -> Color.argb(alpha, 46, 6, 16)
            machineId == MachineId.CHRONOS_OVERDRIVE -> Color.argb(alpha, 6, 30, 28)
            machineId == MachineId.GOLD_TOWER_DESTINY -> Color.argb(alpha, 46, 12, 8)
            isOdd -> Color.argb(alpha, 72, 4, 14)
            else -> Color.argb(alpha, 8, 14, 38)
        }
        canvas.drawText(digitStr, 0f, 50f, textPaint)

        // Layer 3: Sculpted metallic 24K Gold / Chrome-Rainbow beveled rim gradient
        textPaint.strokeWidth = if (jewelSparkle || hotRainbow) 9.8f else 8.5f
        val rimColors = when {
            jewelSparkle -> {
                val h = (timeSec * 240f) % 360f
                intArrayOf(
                    Color.argb(alpha, 255, 255, 244),
                    Color.HSVToColor(alpha, floatArrayOf(h, 0.55f, 1.0f)),
                    Color.argb(alpha, 212, 120, 12),
                    Color.argb(alpha, 255, 250, 202)
                )
            }
            hotRainbow -> {
                val h = (timeSec * 210f) % 360f
                intArrayOf(
                    Color.argb(alpha, 255, 255, 255),
                    Color.HSVToColor(alpha, floatArrayOf(h, 0.65f, 1.0f)),
                    Color.HSVToColor(alpha, floatArrayOf((h + 120f) % 360f, 0.72f, 0.92f)),
                    Color.argb(alpha, 245, 252, 255)
                )
            }
            machineId == MachineId.EVA_IMPACT && isOdd ->
                intArrayOf(Color.argb(alpha, 232, 255, 236), Color.argb(alpha, 88, 255, 148), Color.argb(alpha, 28, 134, 72), Color.argb(alpha, 185, 255, 208))
            machineId == MachineId.NEON_CYBER && isOdd ->
                intArrayOf(Color.argb(alpha, 240, 255, 255), Color.argb(alpha, 64, 244, 255), Color.argb(alpha, 24, 110, 188), Color.argb(alpha, 210, 252, 255))
            machineId == MachineId.SOLAR_EMPEROR && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 232), Color.argb(alpha, 255, 224, 76), Color.argb(alpha, 198, 92, 12), Color.argb(alpha, 255, 244, 184))
            machineId == MachineId.SOLAR_EMPEROR ->
                intArrayOf(Color.argb(alpha, 255, 252, 240), Color.argb(alpha, 248, 218, 138), Color.argb(alpha, 146, 78, 24), Color.argb(alpha, 255, 242, 206))
            machineId == MachineId.CYBER_KRUUN && isOdd ->
                intArrayOf(Color.argb(alpha, 238, 255, 220), Color.argb(alpha, 152, 255, 36), Color.argb(alpha, 58, 126, 24), Color.argb(alpha, 220, 238, 250))
            machineId == MachineId.CYBER_KRUUN ->
                intArrayOf(Color.argb(alpha, 240, 248, 255), Color.argb(alpha, 178, 196, 214), Color.argb(alpha, 158, 24, 108), Color.argb(alpha, 228, 240, 252))
            machineId == MachineId.COSMIC_LEVIATHAN && isOdd ->
                intArrayOf(Color.argb(alpha, 242, 252, 255), Color.argb(alpha, 146, 244, 255), Color.argb(alpha, 34, 146, 232), Color.argb(alpha, 224, 238, 255))
            machineId == MachineId.COSMIC_LEVIATHAN ->
                intArrayOf(Color.argb(alpha, 238, 246, 255), Color.argb(alpha, 186, 212, 246), Color.argb(alpha, 46, 78, 168), Color.argb(alpha, 220, 236, 255))
            machineId == MachineId.MIDNIGHT_JAZZ_CASINO && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 252, 226), Color.argb(alpha, 255, 222, 112), Color.argb(alpha, 182, 124, 28), Color.argb(alpha, 255, 244, 186))
            machineId == MachineId.MIDNIGHT_JAZZ_CASINO ->
                intArrayOf(Color.argb(alpha, 255, 250, 222), Color.argb(alpha, 238, 208, 122), Color.argb(alpha, 24, 134, 86), Color.argb(alpha, 255, 238, 174))
            machineId == MachineId.CHRONOS_OVERDRIVE && isOdd ->
                intArrayOf(Color.argb(alpha, 234, 255, 248), Color.argb(alpha, 48, 248, 192), Color.argb(alpha, 24, 124, 96), Color.argb(alpha, 255, 232, 134))
            machineId == MachineId.CHRONOS_OVERDRIVE ->
                intArrayOf(Color.argb(alpha, 244, 255, 250), Color.argb(alpha, 168, 236, 218), Color.argb(alpha, 34, 82, 92), Color.argb(alpha, 220, 248, 240))
            machineId == MachineId.GOLD_TOWER_DESTINY && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 228), Color.argb(alpha, 255, 214, 72), Color.argb(alpha, 182, 94, 14), Color.argb(alpha, 255, 244, 178))
            machineId == MachineId.GOLD_TOWER_DESTINY ->
                intArrayOf(Color.argb(alpha, 255, 246, 232), Color.argb(alpha, 255, 186, 86), Color.argb(alpha, 152, 24, 48), Color.argb(alpha, 255, 232, 162))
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
            machineId == MachineId.PRISM_AURORA && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 248, 255), Color.argb(alpha, 255, 92, 214), Color.argb(alpha, 54, 224, 255), Color.argb(alpha, 128, 42, 228))
            machineId == MachineId.ABYSSAL_TIDE && isOdd ->
                intArrayOf(Color.argb(alpha, 232, 255, 250), Color.argb(alpha, 16, 236, 192), Color.argb(alpha, 255, 142, 36), Color.argb(alpha, 18, 68, 138))
            machineId == MachineId.SOLAR_EMPEROR && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 234), Color.argb(alpha, 255, 214, 58), Color.argb(alpha, 238, 68, 24), Color.argb(alpha, 158, 14, 20))
            machineId == MachineId.SOLAR_EMPEROR ->
                intArrayOf(Color.argb(alpha, 255, 252, 238), Color.argb(alpha, 255, 224, 132), Color.argb(alpha, 212, 128, 32), Color.argb(alpha, 134, 38, 18))
            machineId == MachineId.CYBER_KRUUN && isOdd ->
                intArrayOf(Color.argb(alpha, 240, 255, 224), Color.argb(alpha, 152, 255, 36), Color.argb(alpha, 78, 198, 96), Color.argb(alpha, 255, 36, 168))
            machineId == MachineId.CYBER_KRUUN ->
                intArrayOf(Color.argb(alpha, 238, 246, 255), Color.argb(alpha, 168, 188, 208), Color.argb(alpha, 72, 118, 138), Color.argb(alpha, 212, 26, 142))
            machineId == MachineId.COSMIC_LEVIATHAN && isOdd ->
                intArrayOf(Color.argb(alpha, 238, 254, 255), Color.argb(alpha, 48, 240, 255), Color.argb(alpha, 32, 108, 236), Color.argb(alpha, 14, 28, 112))
            machineId == MachineId.COSMIC_LEVIATHAN ->
                intArrayOf(Color.argb(alpha, 240, 248, 255), Color.argb(alpha, 164, 206, 248), Color.argb(alpha, 52, 90, 186), Color.argb(alpha, 16, 24, 86))
            machineId == MachineId.MIDNIGHT_JAZZ_CASINO && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 250, 214), Color.argb(alpha, 255, 208, 92), Color.argb(alpha, 224, 34, 68), Color.argb(alpha, 118, 8, 30))
            machineId == MachineId.MIDNIGHT_JAZZ_CASINO ->
                intArrayOf(Color.argb(alpha, 242, 255, 236), Color.argb(alpha, 62, 228, 146), Color.argb(alpha, 14, 128, 78), Color.argb(alpha, 8, 56, 38))
            machineId == MachineId.CHRONOS_OVERDRIVE && isOdd ->
                intArrayOf(Color.argb(alpha, 238, 255, 248), Color.argb(alpha, 40, 245, 184), Color.argb(alpha, 255, 210, 74), Color.argb(alpha, 16, 98, 84))
            machineId == MachineId.CHRONOS_OVERDRIVE ->
                intArrayOf(Color.argb(alpha, 236, 252, 250), Color.argb(alpha, 118, 218, 206), Color.argb(alpha, 34, 108, 126), Color.argb(alpha, 14, 38, 56))
            machineId == MachineId.GOLD_TOWER_DESTINY && isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 224), Color.argb(alpha, 255, 212, 68), Color.argb(alpha, 238, 52, 86), Color.argb(alpha, 128, 10, 28))
            machineId == MachineId.GOLD_TOWER_DESTINY ->
                intArrayOf(Color.argb(alpha, 255, 250, 226), Color.argb(alpha, 248, 202, 92), Color.argb(alpha, 176, 108, 24), Color.argb(alpha, 82, 20, 24))
            isOdd ->
                intArrayOf(Color.argb(alpha, 255, 254, 214), Color.argb(alpha, 255, 202, 42), Color.argb(alpha, 244, 58, 24), Color.argb(alpha, 168, 8, 28))
            else ->
                intArrayOf(Color.argb(alpha, 242, 252, 255), Color.argb(alpha, 108, 206, 255), Color.argb(alpha, 34, 102, 216), Color.argb(alpha, 16, 42, 128))
        }
        textPaint.shader = LinearGradient(0f, -76f, 0f, 62f, grad, floatArrayOf(0f, 0.34f, 0.68f, 1f), Shader.TileMode.CLAMP)
        canvas.drawText(digitStr, 0f, 50f, textPaint)

        // Layer 5: Brighter animated chrome/rainbow diagonal specular gloss sheen
        if (alpha >= 200) {
            val speed = if (jewelSparkle || hotRainbow) 1.08f else 0.72f
            val sweepPos = (((timeSec * speed + digit * 0.19f) % 1.8f) - 0.4f) * 140f
            val sheenAlpha = if (jewelSparkle || hotRainbow) 220 else 135
            val rainbowTint = Color.HSVToColor(
                if (jewelSparkle || hotRainbow) 150 else 55,
                floatArrayOf((timeSec * 300f + digit * 40f) % 360f, 0.70f, 1.0f)
            )
            textPaint.shader = LinearGradient(
                sweepPos - 42f, -66f, sweepPos + 42f, 52f,
                intArrayOf(
                    Color.TRANSPARENT,
                    rainbowTint,
                    Color.argb(sheenAlpha, 255, 255, 250),
                    rainbowTint,
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.28f, 0.5f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(digitStr, 0f, 50f, textPaint)
        }
        textPaint.shader = null

        if (jewelSparkle && alpha >= 200) {
            val glintR = 14f + 6f * (0.5f + 0.5f * sin(timeSec * 16f + x * 0.03f))
            drawFourPointSparkle(-22f, -34f, glintR, Color.argb(245, 255, 254, 224))
            drawFourPointSparkle(24f, 22f, glintR * 0.68f, Color.argb(225, 255, 232, 136))
        }
        canvas.restore()
    }

    private fun drawPhaseGraphics(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val machine = PachinkoMachineCatalog.byId(state.machineId)

        when (state.phase) {
            SpinPhase.ZENKAITEN_FREEZE -> {
                drawZenkaitenCinemaOverlay(state, timeSec)
            }

            SpinPhase.GIMMICK_CRASH, SpinPhase.BONUS_UPGRADE, SpinPhase.BONUS_PAYOUT -> {
                drawBonusCinema(state, timeSec)
            }

            SpinPhase.RUSH_ST -> {
                drawRushStCinema(state, machine, timeSec)
            }

            SpinPhase.PUSH_CLIMAX -> {
                drawPushClimaxHeader(state, timeSec)
                drawPushPromptConsole(state, timeSec)
            }

            SpinPhase.SP_REACH_BATTLE -> {
                drawSpReachThreeActCinema(state, machine, timeSec)
            }

            SpinPhase.NEAR_MISS_REVEAL -> {
                drawNearMissRevealOverlay(state, timeSec)
            }

            else -> {
                val sakiActive = state.sakiBareFlash > 0.05f
                val stepUpPhase = state.phase == SpinPhase.SPINNING ||
                    state.phase == SpinPhase.PSEUDO_2 ||
                    state.phase == SpinPhase.PSEUDO_3
                val stepUpLevel = if (stepUpPhase) state.stepUpLevel.coerceIn(0, 4) else 0

                if (stepUpLevel in 1..4) {
                    drawStepUpEdgeFrame(stepUpLevel, timeSec)
                }

                if (sakiActive) {
                    drawSakiBareExplosionBanner(machine.sakiBareCallout, state.sakiBareFlash, timeSec)
                }

                val hasSpHeadline = !sakiActive && state.headlineText.isNotEmpty() && state.headlineText != machine.sakiBareCallout
                val hasSpSubline = !sakiActive &&
                    state.sublineText.isNotEmpty() &&
                    state.sublineText != machine.cutInCallout &&
                    state.sublineText != state.headlineText

                if (stepUpLevel in 1..4 && !sakiActive) {
                    drawStepUpBadge(
                        level = stepUpLevel,
                        timeSec = timeSec,
                        compact = hasSpHeadline
                    )
                }

                // Dark translucent gothic backing ribbon behind SP title & subtitle so gold lettering
                // stays 100% legible over bright stained-glass / battle LCD backdrops!
                if (hasSpHeadline || hasSpSubline) {
                    if (stepUpLevel in 1..4) {
                        // Shift cleanly right under the Step-Up Badge (y = 66..96) while strictly clearing reels (y >= 145)
                        val bandTop = 100f
                        val bandBot = 138f
                        fillPaint.shader = LinearGradient(
                            0f, bandTop, LCD_W.toFloat(), bandTop,
                            intArrayOf(Color.argb(95, 2, 3, 10), Color.argb(246, 3, 5, 15), Color.argb(246, 3, 5, 15), Color.argb(95, 2, 3, 10)),
                            floatArrayOf(0f, 0.10f, 0.90f, 1f),
                            Shader.TileMode.CLAMP
                        )
                        canvas.drawRect(0f, bandTop, LCD_W.toFloat(), bandBot, fillPaint)
                        fillPaint.shader = null
                        strokePaint.strokeWidth = 2.0f
                        strokePaint.color = Color.argb(215, 255, 228, 132)
                        canvas.drawLine(32f, bandTop + 1f, LCD_W - 32f, bandTop + 1f, strokePaint)
                        canvas.drawLine(32f, bandBot - 1f, LCD_W - 32f, bandBot - 1f, strokePaint)

                        if (hasSpHeadline) {
                            drawCalligraphyText(
                                text = state.headlineText,
                                x = cx,
                                y = 128f,
                                size = 25.5f,
                                topColor = Color.rgb(255, 240, 178),
                                botColor = if (state.phase == SpinPhase.PSEUDO_3) {
                                    Color.rgb(255, 42, 82)
                                } else {
                                    Color.rgb(248, 172, 34)
                                },
                                outlineColor = Color.rgb(6, 2, 8),
                                maxWidth = 412f
                            )
                        }
                    } else {
                        val bandTop = 44f
                        val bandBot = if (hasSpSubline) 138f else 104f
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

                        if (hasSpHeadline) {
                            drawCalligraphyText(
                                text = state.headlineText,
                                x = cx,
                                y = 84f,
                                size = 31f,
                                topColor = Color.rgb(255, 240, 178),
                                botColor = if (state.phase == SpinPhase.PSEUDO_3) {
                                    Color.rgb(255, 42, 82)
                                } else {
                                    Color.rgb(248, 172, 34)
                                },
                                outlineColor = Color.rgb(6, 2, 8),
                                maxWidth = 408f
                            )
                        }

                        if (hasSpSubline) {
                            drawCalligraphyText(
                                text = state.sublineText,
                                x = cx,
                                y = 122f,
                                size = 21.5f,
                                topColor = Color.WHITE,
                                botColor = Color.rgb(175, 234, 255),
                                outlineColor = Color.rgb(8, 12, 28),
                                maxWidth = 412f,
                                useImpactFont = false
                            )
                        }
                    }
                }

                val showSingleCutInCallout = !state.pushPromptActive &&
                    state.reserveUpgradeFlash <= 0.08f && (
                        state.cutInFlash > 0.25f || state.sublineText == machine.cutInCallout
                    )
                if (showSingleCutInCallout) {
                    drawSingleCutInCallout(state, machine.cutInCallout, timeSec)
                }
            }
        }
    }

    /**
     * Authentic Pachinko Step-Up Foreshadowing Edge Frame (SU1..SU4) during SPINNING / PSEUDO_2 / PSEUDO_3:
     * - SU1: Brushed metallic silver sheen perimeter
     * - SU2: Electric cyan energy rim + corner power chevrons
     * - SU3: Blazing crimson-orange flame border + rising flank embers
     * - SU4: Molten 24K gold & rainbow shimmering prismatic aura + 4-corner diamond sparkles
     */
    private fun drawStepUpEdgeFrame(level: Int, timeSec: Float) {
        val pulse = 0.5f + 0.5f * sin(timeSec * (8f + level * 3.5f))
        val prismHue = (timeSec * 290f) % 360f
        scratchRect.set(7f, 7f, LCD_W - 7f, LCD_H - 7f)

        when (level) {
            1 -> {
                // SU1: Brushed metallic silver sheen border
                strokePaint.strokeWidth = 5.5f
                strokePaint.color = Color.argb((68 + 38 * pulse).toInt(), 216, 228, 245)
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

                val sheenX = ((timeSec * 240f) % (LCD_W + 180f)) - 90f
                strokePaint.strokeWidth = 2.6f
                strokePaint.shader = LinearGradient(
                    sheenX - 90f, 0f, sheenX + 90f, LCD_H.toFloat(),
                    intArrayOf(
                        Color.argb(175, 162, 178, 204),
                        Color.argb(245, 250, 252, 255),
                        Color.argb(175, 148, 166, 194)
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)
                strokePaint.shader = null
            }
            2 -> {
                // SU2: Electric Cyan energy rim
                strokePaint.strokeWidth = 10.5f
                strokePaint.color = Color.argb((84 + 52 * pulse).toInt(), 18, 224, 255)
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

                strokePaint.strokeWidth = 3.6f
                strokePaint.shader = LinearGradient(
                    0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(),
                    intArrayOf(
                        Color.rgb(184, 252, 255),
                        Color.rgb(28, 232, 255),
                        Color.rgb(42, 146, 255),
                        Color.rgb(184, 252, 255)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)
                strokePaint.shader = null

                // Electric cyan corner bracket accents
                strokePaint.strokeWidth = 4.2f
                strokePaint.strokeCap = Paint.Cap.ROUND
                strokePaint.color = Color.argb((190 + 65 * pulse).toInt(), 218, 254, 255)
                val len = 28f
                canvas.drawLine(14f, 14f + len, 14f, 14f, strokePaint)
                canvas.drawLine(14f, 14f, 14f + len, 14f, strokePaint)
                canvas.drawLine(LCD_W - 14f - len, 14f, LCD_W - 14f, 14f, strokePaint)
                canvas.drawLine(LCD_W - 14f, 14f, LCD_W - 14f, 14f + len, strokePaint)
                canvas.drawLine(14f, LCD_H - 14f - len, 14f, LCD_H - 14f, strokePaint)
                canvas.drawLine(14f, LCD_H - 14f, 14f + len, LCD_H - 14f, strokePaint)
                canvas.drawLine(LCD_W - 14f - len, LCD_H - 14f, LCD_W - 14f, LCD_H - 14f, strokePaint)
                canvas.drawLine(LCD_W - 14f, LCD_H - 14f, LCD_W - 14f, LCD_H - 14f - len, strokePaint)
            }
            3 -> {
                // SU3: Blazing Crimson-Orange flame border + rising flank embers
                strokePaint.strokeWidth = 14f
                strokePaint.color = Color.argb((110 + 62 * pulse).toInt(), 255, 42, 24)
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

                strokePaint.strokeWidth = 4.8f
                strokePaint.shader = LinearGradient(
                    0f, LCD_H.toFloat(), 0f, 0f,
                    intArrayOf(
                        Color.rgb(255, 224, 96),
                        Color.rgb(255, 118, 22),
                        Color.rgb(255, 28, 52),
                        Color.rgb(255, 152, 34)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)
                strokePaint.shader = null

                // Flickering flame tongues rising along left & right frame borders
                fillPaint.shader = null
                for (f in 0 until 10) {
                    val sideX = if (f % 2 == 0) 11f else LCD_W - 11f
                    val fy = LCD_H - ((timeSec * (170f + (f % 3) * 45f) + f * 64f) % (LCD_H - 40f)) - 20f
                    val fr = 5.5f + (f % 3) * 2.4f + 1.8f * pulse
                    fillPaint.color = if (f % 3 == 0) Color.argb(210, 255, 232, 112) else Color.argb(200, 255, 76, 28)
                    canvas.drawCircle(sideX, fy, fr, fillPaint)
                }
            }
            else -> {
                // SU4: Molten 24K Gold / Rainbow shimmering aura + corner diamond sparkles
                strokePaint.strokeWidth = 18f
                strokePaint.shader = LinearGradient(
                    0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(),
                    intArrayOf(
                        Color.HSVToColor((130 + 60 * pulse).toInt(), floatArrayOf(prismHue, 0.88f, 1.0f)),
                        Color.argb((150 + 60 * pulse).toInt(), 255, 214, 58),
                        Color.HSVToColor((130 + 60 * pulse).toInt(), floatArrayOf((prismHue + 150f) % 360f, 0.88f, 1.0f))
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

                strokePaint.strokeWidth = 5.6f
                strokePaint.shader = LinearGradient(
                    0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(),
                    intArrayOf(
                        Color.rgb(255, 254, 218),
                        Color.HSVToColor(255, floatArrayOf(prismHue, 0.78f, 1.0f)),
                        Color.rgb(255, 206, 48),
                        Color.HSVToColor(255, floatArrayOf((prismHue + 140f) % 360f, 0.78f, 1.0f)),
                        Color.rgb(255, 248, 198)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)
                strokePaint.shader = null

                strokePaint.strokeWidth = 2.0f
                strokePaint.color = Color.argb(235, 255, 255, 232)
                canvas.drawRoundRect(RectF(12f, 12f, LCD_W - 12f, LCD_H - 12f), 11f, 11f, strokePaint)

                val cornerGlint = 11f + 4.5f * pulse
                drawFourPointSparkle(22f, 22f, cornerGlint, Color.argb(245, 255, 254, 218))
                drawFourPointSparkle(LCD_W - 22f, 22f, cornerGlint, Color.HSVToColor(240, floatArrayOf(prismHue, 0.65f, 1.0f)))
                drawFourPointSparkle(22f, LCD_H - 22f, cornerGlint, Color.HSVToColor(240, floatArrayOf((prismHue + 180f) % 360f, 0.65f, 1.0f)))
                drawFourPointSparkle(LCD_W - 22f, LCD_H - 22f, cornerGlint, Color.argb(245, 255, 254, 218))
            }
        }
    }

    /**
     * Crisp Step-Up Badge (`y = 66..102`, or compact `y = 66..96` when paired with a PSEUDO headline),
     * strictly clearing both the top 3D halo gear and giant reels!
     */
    private fun drawStepUpBadge(level: Int, timeSec: Float, compact: Boolean) {
        val cx = LCD_W * 0.5f
        val prismHue = (timeSec * 290f) % 360f
        val pulse = 0.5f + 0.5f * sin(timeSec * (10f + level * 4f))
        val top = 66f
        val bot = if (compact) 96f else 102f
        val halfW = when (level) {
            1 -> 124f
            2 -> 178f
            3 -> 186f
            else -> 212f
        }
        val left = cx - halfW
        val right = cx + halfW

        val label = when (level) {
            1 -> "STEP UP 1"
            2 -> "STEP UP 2 · チャンス"
            3 -> "STEP UP 3 · 熱!!"
            else -> "★ STEP UP 4 · 激アツ!! ★"
        }

        val scale = if (level >= 3) 1.0f + (if (level == 4) 0.036f else 0.022f) * pulse else 1.0f
        canvas.save()
        canvas.scale(scale, scale, cx, (top + bot) * 0.5f)

        // Subtle outer glow bloom for SU2..SU4
        if (level >= 2) {
            scratchRect.set(left - 3f, top - 2f, right + 3f, bot + 2f)
            fillPaint.shader = null
            fillPaint.color = when (level) {
                2 -> Color.argb((72 + 48 * pulse).toInt(), 24, 224, 255)
                3 -> Color.argb((105 + 58 * pulse).toInt(), 255, 58, 28)
                else -> Color.HSVToColor((128 + 64 * pulse).toInt(), floatArrayOf(prismHue, 0.85f, 1.0f))
            }
            canvas.drawRoundRect(scratchRect, 14f, 14f, fillPaint)
        }

        // Main dark metallic beveled pill plate
        scratchRect.set(left, top, right, bot)
        fillPaint.shader = LinearGradient(
            left, top, left, bot,
            when (level) {
                1 -> intArrayOf(Color.argb(238, 42, 48, 64), Color.argb(246, 16, 20, 32))
                2 -> intArrayOf(Color.argb(242, 10, 56, 86), Color.argb(248, 6, 18, 38))
                3 -> intArrayOf(Color.argb(246, 146, 24, 18), Color.argb(250, 48, 6, 10))
                else -> intArrayOf(Color.argb(248, 128, 72, 10), Color.argb(252, 42, 10, 26))
            },
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 11f, 11f, fillPaint)
        fillPaint.shader = null

        // Animated specular sweep across SU3 / SU4 badge
        if (level >= 3) {
            canvas.save()
            scratchPath.reset()
            scratchPath.addRoundRect(scratchRect, 11f, 11f, Path.Direction.CW)
            canvas.clipPath(scratchPath)
            val sheenX = left + (((timeSec * 290f) % ((right - left) + 120f)) - 60f)
            fillPaint.shader = LinearGradient(
                sheenX - 36f, top, sheenX + 36f, bot,
                intArrayOf(Color.TRANSPARENT, Color.argb(140, 255, 254, 214), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(scratchRect, fillPaint)
            fillPaint.shader = null
            canvas.restore()
        }

        // Tier-styled outer rim
        strokePaint.strokeWidth = if (level >= 3) 2.8f else 2.2f
        if (level == 4) {
            strokePaint.shader = LinearGradient(
                left, top, right, bot,
                intArrayOf(
                    Color.HSVToColor(255, floatArrayOf(prismHue, 0.82f, 1.0f)),
                    Color.rgb(255, 252, 206),
                    Color.HSVToColor(255, floatArrayOf((prismHue + 145f) % 360f, 0.82f, 1.0f))
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = when (level) {
                1 -> Color.rgb(214, 224, 240)
                2 -> Color.rgb(54, 240, 255)
                else -> Color.rgb(255, 174, 48)
            }
        }
        canvas.drawRoundRect(scratchRect, 11f, 11f, strokePaint)
        strokePaint.shader = null

        val (topCol, botCol, outCol) = when (level) {
            1 -> Triple(Color.rgb(250, 252, 255), Color.rgb(184, 198, 220), Color.rgb(14, 18, 30))
            2 -> Triple(Color.rgb(236, 254, 255), Color.rgb(42, 234, 255), Color.rgb(6, 22, 46))
            3 -> Triple(Color.rgb(255, 250, 212), Color.rgb(255, 96, 36), Color.rgb(48, 4, 8))
            else -> Triple(Color.rgb(255, 255, 232), Color.rgb(255, 206, 48), Color.rgb(46, 10, 0))
        }

        drawCalligraphyText(
            text = label,
            x = cx,
            y = if (compact) 88.5f else 92.5f,
            size = if (compact) 19.5f else 22.5f,
            topColor = topCol,
            botColor = botCol,
            outlineColor = outCol,
            maxWidth = (right - left) - 24f,
            useImpactFont = level >= 3
        )

        if (level == 4) {
            val spR = 7.0f + 3.0f * pulse
            drawFourPointSparkle(left + 12f, (top + bot) * 0.5f, spR, Color.argb(245, 255, 254, 220))
            drawFourPointSparkle(right - 12f, (top + bot) * 0.5f, spR, Color.argb(245, 255, 254, 220))
        }
        canvas.restore()
    }

    /**
     * Foreground choreography for "全回転フリーズ (SpinPhase.ZENKAITEN_FREEZE)":
     * - Radiant golden burst flash & shockwave ring upon 7-7-7 lock (zenkaitenProgress >= 0.78f)
     * - Top calligraphy header strictly clearing top 3D halo gear (y ≈ 92..118):
     *   "★ プレミア全回転フリーズ ★" in 24K gold-ivory bevel over dark crimson-obsidian backing ribbon
     * - Lower climax callout strictly above reserve tray (y <= 415):
     *   "全図柄同期 · 超大当り濃厚!!" shifting to "7 7 7 降臨!! 祝・全回転!!" once locked!
     */
    private fun drawZenkaitenCinemaOverlay(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = 252f
        val progress = state.zenkaitenProgress.coerceIn(0f, 1f)
        val isLocked = progress >= 0.78f
        val prismHue = (timeSec * 220f) % 360f

        // 1. Radiant golden burst flash & celebratory glints when all 3 reels lock onto 7-7-7
        if (isLocked) {
            val lockAge = ((progress - 0.78f) / 0.18f).coerceIn(0f, 1f)
            val lockFlash = (1f - lockAge).coerceIn(0f, 1f)
            if (lockFlash > 0.01f) {
                // Controlled warm 24K-gold radial burst (rich luxury radiance without blowing out white)
                val burstR = 290f
                fillPaint.shader = RadialGradient(
                    cx, cy, burstR,
                    intArrayOf(
                        Color.argb((148 * lockFlash).toInt().coerceIn(0, 255), 255, 250, 212),
                        Color.argb((118 * lockFlash).toInt().coerceIn(0, 255), 255, 206, 56),
                        Color.HSVToColor((68 * lockFlash).toInt().coerceIn(0, 255), floatArrayOf(prismHue, 0.78f, 1.0f)),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.36f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, burstR, fillPaint)
                fillPaint.shader = null

                // Expanding golden-champagne lock shockwave ring
                val shockR = 64f + lockAge * 225f
                strokePaint.strokeCap = Paint.Cap.ROUND
                strokePaint.strokeWidth = 7.5f * lockFlash + 1.8f
                strokePaint.color = Color.argb((230 * lockFlash).toInt().coerceIn(0, 255), 255, 218, 86)
                canvas.drawCircle(cx, cy, shockR, strokePaint)
                strokePaint.strokeWidth = 3.0f * lockFlash + 1.0f
                strokePaint.color = Color.argb((240 * lockFlash).toInt().coerceIn(0, 255), 255, 254, 228)
                canvas.drawCircle(cx, cy, shockR * 0.76f, strokePaint)

                // 16 radiant golden burst needles radiating from the locked 7-7-7 triplet
                for (k in 0 until 16) {
                    val a = (k * 22.5 + timeSec * 45.0) * PI / 180.0
                    val r0 = 76f + lockAge * 42f
                    val r1 = r0 + 72f + (k % 2) * 44f
                    strokePaint.strokeWidth = if (k % 2 == 0) 3.0f * lockFlash + 0.8f else 1.8f * lockFlash + 0.5f
                    strokePaint.color = Color.argb((225 * lockFlash).toInt().coerceIn(0, 255), 255, 244, 178)
                    canvas.drawLine(
                        cx + (cos(a) * r0).toFloat(),
                        cy + (sin(a) * r0).toFloat(),
                        cx + (cos(a) * r1).toFloat(),
                        cy + (sin(a) * r1).toFloat(),
                        strokePaint
                    )
                }
            }

            // Celebratory diamond glints sparkling around the locked 7-7-7 reels
            val reelXs = listOf(LCD_W * 0.22f, LCD_W * 0.50f, LCD_W * 0.78f)
            for (idx in 0..2) {
                val sparkA = 10f + 5f * (0.5f + 0.5f * sin(timeSec * 16f + idx * 1.9f))
                drawFourPointSparkle(reelXs[idx] - 34f, cy - 48f, sparkA, Color.argb(240, 255, 252, 218))
                drawFourPointSparkle(reelXs[idx] + 36f, cy + 44f, sparkA * 0.78f, Color.argb(230, 255, 218, 92))
            }
        }

        // 2. Top Calligraphy Header (strictly clearing top 3D halo gear, text spans y ≈ 90..118 inside y = 84..126)
        scratchRect.set(18f, 84f, LCD_W - 18f, 126f)
        fillPaint.shader = LinearGradient(
            18f, 84f, 18f, 126f,
            intArrayOf(
                Color.argb(244, 54, 6, 18),
                Color.argb(250, 22, 4, 12),
                Color.argb(246, 42, 6, 16)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
        fillPaint.shader = null

        // Double-beveled 24K gold & subtle rainbow rim around top ribbon
        strokePaint.strokeWidth = 3.2f
        strokePaint.shader = LinearGradient(
            18f, 84f, LCD_W - 18f, 126f,
            intArrayOf(
                Color.rgb(255, 236, 148),
                Color.rgb(255, 206, 62),
                Color.HSVToColor(245, floatArrayOf(prismHue, 0.52f, 1.0f)),
                Color.rgb(255, 206, 62),
                Color.rgb(255, 242, 168)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)
        strokePaint.shader = null

        drawCalligraphyText(
            text = "★ プレミア全回転フリーズ ★",
            x = cx,
            y = 114f,
            size = 28.5f,
            topColor = Color.rgb(255, 254, 232),
            botColor = Color.rgb(255, 198, 52),
            outlineColor = Color.rgb(44, 6, 12),
            maxWidth = 436f
        )
        val topGlint = 7.5f + 3.0f * (0.5f + 0.5f * sin(timeSec * 14f))
        drawFourPointSparkle(36f, 105f, topGlint, Color.argb(235, 255, 250, 212))
        drawFourPointSparkle(LCD_W - 36f, 105f, topGlint, Color.argb(235, 255, 250, 212))

        // 3. Lower Climax Callout (strictly above reserve tray: y = 368..414 <= 415, zero overlap with y = 435..489!)
        scratchRect.set(20f, 368f, LCD_W - 20f, 414f)
        fillPaint.shader = LinearGradient(
            20f, 368f, 20f, 414f,
            if (isLocked) {
                intArrayOf(Color.argb(246, 82, 8, 26), Color.argb(252, 28, 4, 14))
            } else {
                intArrayOf(Color.argb(242, 46, 8, 20), Color.argb(248, 16, 4, 12))
            },
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = if (isLocked) 3.4f else 2.8f
        if (isLocked) {
            strokePaint.shader = LinearGradient(
                20f, 368f, LCD_W - 20f, 414f,
                intArrayOf(
                    Color.HSVToColor(255, floatArrayOf(prismHue, 0.76f, 1.0f)),
                    Color.rgb(255, 248, 194),
                    Color.HSVToColor(255, floatArrayOf((prismHue + 150f) % 360f, 0.76f, 1.0f))
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = Color.rgb(255, 218, 88)
        }
        canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)
        strokePaint.shader = null

        val climaxText = if (isLocked) "7 7 7 降臨!! 祝・全回転!!" else "全図柄同期 · 超大当り濃厚!!"
        val climaxScale = if (isLocked) 1.0f + 0.036f * sin(timeSec * 16f) else 1.0f
        canvas.save()
        canvas.scale(climaxScale, climaxScale, cx, 391f)
        drawCalligraphyText(
            text = climaxText,
            x = cx,
            y = 401f,
            size = if (isLocked) 29.5f else 26.5f,
            topColor = Color.rgb(255, 255, 234),
            botColor = if (isLocked) Color.rgb(255, 92, 118) else Color.rgb(255, 204, 62),
            outlineColor = Color.rgb(42, 4, 12),
            maxWidth = 436f
        )
        canvas.restore()
    }

    /**
     * Full In-LCD Bonus, Upgrade & Jackpot Lock-In Cinema (GIMMICK_CRASH / BONUS_UPGRADE / BONUS_PAYOUT):
     * - Gleaming gold "★ Congratulations!! ★" ribbon + top tier badge plate (超鬼神覚醒!! / 龍凰Ω 10500!! / ⚡ 超昇格!! ⚡)
     * - Giant 3D beveled metallic-jewel locked digits (7 7 7) + molten-gold comma-formatted total (12,000 / 3,000 / 1,500)
     * - Live Round Badge (ROUND 4 / 10) + glowing rainbow/gold meter bar + 獲得 4,500 / 12,000発
     * - Pulsing bottom-right Right-Shoot Guide Strip (▶▶ 右打ち!! ▶▶ / ▶ 羽根狙い!! ▶) pointing toward the Right Highway!
     */
    private fun drawBonusCinema(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val displayBalls = if (state.phase == SpinPhase.BONUS_UPGRADE) state.bonusDisplayBalls else state.bonusTargetBalls
        val pulse = 1.0f + 0.036f * sin(timeSec * 16f)
        val isRainbow = state.rainbowStrobe || displayBalls >= 6000 || state.phase == SpinPhase.BONUS_UPGRADE

        // Dark radial vignette behind hero center typography so gold pops with razor contrast over the rainbow starburst
        fillPaint.shader = RadialGradient(
            cx, 198f, 224f,
            intArrayOf(Color.argb(168, 12, 3, 8), Color.argb(95, 16, 5, 10), Color.TRANSPARENT),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(RectF(24f, 84f, LCD_W - 24f, 304f), fillPaint)
        fillPaint.shader = null

        // 1. Arched/sweeping multi-stop metallic gold & rainbow-rimmed eyebrow crest (y = 46..72, zero overlap with y = 75..116!)
        val archPath = Path().apply {
            moveTo(34f, 70f)
            quadTo(cx, 44f, LCD_W - 34f, 70f)
            lineTo(LCD_W - 44f, 72f)
            quadTo(cx, 54f, 44f, 72f)
            close()
        }
        fillPaint.shader = LinearGradient(
            34f, 46f, LCD_W - 34f, 72f,
            intArrayOf(
                Color.argb(60, 42, 12, 24),
                Color.argb(236, 136, 68, 8),
                Color.argb(246, 255, 224, 92),
                Color.argb(236, 136, 68, 8),
                Color.argb(60, 42, 12, 24)
            ),
            floatArrayOf(0f, 0.22f, 0.5f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(archPath, fillPaint)
        fillPaint.shader = null

        val eyehue = (timeSec * 280f) % 360f
        strokePaint.strokeWidth = 2.0f
        strokePaint.shader = LinearGradient(
            34f, 46f, LCD_W - 34f, 72f,
            intArrayOf(
                Color.HSVToColor(220, floatArrayOf(eyehue, 0.85f, 1.0f)),
                Color.argb(245, 255, 250, 210),
                Color.HSVToColor(220, floatArrayOf((eyehue + 140f) % 360f, 0.85f, 1.0f))
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(archPath, strokePaint)
        strokePaint.shader = null

        val eyebrowText = when {
            state.phase == SpinPhase.GIMMICK_CRASH && state.isRevivalReveal -> "⚡ REVIVAL JACKPOT!! ⚡"
            state.phase == SpinPhase.GIMMICK_CRASH -> "★ V-ZONE IMPACT!! ★"
            else -> "★ CONGRATULATIONS!! ★"
        }
        drawCalligraphyText(
            text = eyebrowText,
            x = cx,
            y = 66f,
            size = 19.5f,
            topColor = Color.rgb(255, 255, 240),
            botColor = Color.rgb(255, 206, 56),
            outlineColor = Color.rgb(42, 8, 0),
            maxWidth = 376f,
            useImpactFont = false,
            italic = true
        )
        val glintA = 7.5f + 3.5f * (0.5f + 0.5f * sin(timeSec * 15f))
        drawFourPointSparkle(62f, 60f, glintA, Color.argb(240, 255, 252, 210))
        drawFourPointSparkle(LCD_W - 62f, 60f, glintA, Color.HSVToColor(235, floatArrayOf((eyehue + 90f) % 360f, 0.65f, 1.0f)))

        // Explosive Revival shattering-glass + blazing 24K-gold-and-crimson banner above the 7-7-7 detonation!
        val isRevivalCrash = state.phase == SpinPhase.GIMMICK_CRASH && state.isRevivalReveal
        if (isRevivalCrash) {
            drawRevivalGlassExplosion(state.phaseElapsed, timeSec)
        }

        // 2. Top Tier Badge Plate (y = 75..116, or blazing Revival banner y = 73..122)
        val topBanner = when {
            isRevivalCrash -> "★ 衝撃!! 復活大当り!! ★"
            state.phase == SpinPhase.BONUS_UPGRADE -> "⚡ 超昇格!! ⚡"
            displayBalls >= 12000 -> when (state.machineId) {
                MachineId.ONIGAKARI_2 -> "超鬼神覚醒!!"
                MachineId.PRISM_AURORA -> "プリズム∞ 12,000!!"
                MachineId.SOLAR_EMPEROR -> "天照 12,000!!"
                MachineId.COSMIC_LEVIATHAN -> "星海神 Ω 12,000!!"
                MachineId.CHRONOS_OVERDRIVE -> "クロノス 12,000!!"
                else -> "超極限 12,000!!"
            }
            displayBalls >= 10500 -> if (state.machineId == MachineId.DRAGON_PHOENIX) "龍凰Ω 10500!!" else "極限 10,500!!"
            displayBalls >= 9000 -> when (state.machineId) {
                MachineId.STELLAR_ANGEL -> "蒼星∞ 極限!!"
                MachineId.ABYSSAL_TIDE -> "深淵海皇 9,000!!"
                else -> "神域極限 9,000!!"
            }
            displayBalls >= 7500 -> if (state.machineId == MachineId.RAIJIN_GOD) "雷神 7500!!" else "超 7,500!!"
            displayBalls >= 6000 -> when (state.machineId) {
                MachineId.SENGOKU_ZAN -> "覇刀乱舞 6000!!"
                MachineId.CRIMSON_VALKYRIE -> "紅蓮00 6000!!"
                MachineId.MIDNIGHT_JAZZ_CASINO -> "紅玉VIP 6,000!!"
                MachineId.CHRONOS_OVERDRIVE -> "クロノス 6,000!!"
                MachineId.GOLD_TOWER_DESTINY -> "ゴールドタワー 6,000!!"
                else -> "超 6,000!!"
            }
            displayBalls >= 4800 -> when (state.machineId) {
                MachineId.CYBER_KRUUN -> "電脳16R 4,800!!"
                else -> "16R 4,800 BONUS!!"
            }
            displayBalls >= 4500 -> when (state.machineId) {
                MachineId.LUPIN_TRIGGER -> "怪盗GOLD 4500!!"
                MachineId.HAOU_FIST -> "覇王覚醒 4500!!"
                MachineId.EVA_IMPACT -> "IMPACT 4500!!"
                else -> "超 4,500!!"
            }
            displayBalls >= 3000 -> "超 3,000 BONUS!!"
            else -> "大当り!!"
        }

        if (isRevivalCrash) {
            val revivalPulse = 1.0f + 0.045f * sin(timeSec * 22f)
            canvas.save()
            canvas.scale(revivalPulse, revivalPulse, cx, 98f)
            // Outer blazing molten-gold & crimson aura behind the revival banner
            scratchRect.set(12f, 70f, LCD_W - 12f, 125f)
            fillPaint.shader = LinearGradient(
                12f, 70f, LCD_W - 12f, 125f,
                intArrayOf(Color.argb(185, 255, 204, 42), Color.argb(215, 255, 28, 62), Color.argb(185, 255, 204, 42)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(scratchRect, 14f, 14f, fillPaint)
            fillPaint.shader = null

            // Inner deep crimson-obsidian & molten gold metallic plate
            scratchRect.set(16f, 74f, LCD_W - 16f, 121f)
            fillPaint.shader = LinearGradient(
                16f, 74f, LCD_W - 16f, 121f,
                intArrayOf(
                    Color.argb(248, 124, 8, 28),
                    Color.argb(252, 206, 22, 48),
                    Color.argb(252, 176, 84, 8),
                    Color.argb(248, 118, 6, 26)
                ),
                floatArrayOf(0f, 0.34f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
            fillPaint.shader = null

            // Animated blazing diagonal gold gloss sheen across the revival banner
            canvas.save()
            scratchPath.reset()
            scratchPath.addRoundRect(scratchRect, 12f, 12f, Path.Direction.CW)
            canvas.clipPath(scratchPath)
            val sheenX = ((timeSec * 360f) % (LCD_W + 160f)) - 80f
            fillPaint.shader = LinearGradient(
                sheenX - 48f, 74f, sheenX + 48f, 121f,
                intArrayOf(Color.TRANSPARENT, Color.argb(170, 255, 252, 208), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(scratchRect, fillPaint)
            fillPaint.shader = null
            canvas.restore()

            strokePaint.strokeWidth = 3.8f
            strokePaint.shader = LinearGradient(
                16f, 74f, LCD_W - 16f, 121f,
                intArrayOf(
                    Color.rgb(255, 254, 212),
                    Color.rgb(255, 206, 46),
                    Color.rgb(255, 255, 232),
                    Color.rgb(255, 198, 42),
                    Color.rgb(255, 254, 212)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)
            strokePaint.shader = null

            drawCalligraphyText(
                text = topBanner,
                x = cx,
                y = 109f,
                size = 33f,
                topColor = Color.rgb(255, 255, 224),
                botColor = Color.rgb(255, 206, 46),
                outlineColor = Color.rgb(48, 2, 10),
                maxWidth = 446f
            )
            val revSpark = 8.5f + 4.0f * (0.5f + 0.5f * sin(timeSec * 19f))
            drawFourPointSparkle(32f, 97f, revSpark, Color.argb(245, 255, 254, 224))
            drawFourPointSparkle(LCD_W - 32f, 97f, revSpark, Color.argb(245, 255, 254, 224))
            canvas.restore()
        } else {
            scratchRect.set(22f, 75f, LCD_W - 22f, 116f)
            fillPaint.shader = LinearGradient(
                22f, 75f, 22f, 116f,
                intArrayOf(Color.argb(238, 42, 6, 18), Color.argb(246, 16, 3, 10)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
            fillPaint.shader = null
            strokePaint.strokeWidth = 3.0f
            strokePaint.color = if (isRainbow) {
                Color.HSVToColor(255, floatArrayOf((timeSec * 300f) % 360f, 0.80f, 1.0f))
            } else {
                Color.rgb(255, 224, 92)
            }
            canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)

            drawCalligraphyText(
                text = topBanner,
                x = cx,
                y = 106f,
                size = 31f,
                topColor = Color.rgb(255, 254, 210),
                botColor = if (state.phase == SpinPhase.BONUS_UPGRADE) Color.rgb(255, 72, 146) else Color.rgb(255, 64, 98),
                outlineColor = Color.rgb(36, 0, 12),
                maxWidth = 434f
            )
        }

        // 3. Center Jackpot Reveal (respects P0-1: during brief peak of 3D drop gimmick, let 3D sculpture own center!)
        val gimmickOccupyingCenter = state.phase == SpinPhase.GIMMICK_CRASH && state.gimmickDropProgress > 0.35f
        if (!gimmickOccupyingCenter) {
            val revealZoom = if (state.phase == SpinPhase.GIMMICK_CRASH) {
                val t = ((0.35f - state.gimmickDropProgress) / 0.35f).coerceIn(0f, 1f)
                0.76f + 0.24f * t
            } else 1.0f

            val d1 = state.reelDigits.first
            val d2 = state.reelDigits.second
            val d3 = state.reelDigits.third

            when (state.phase) {
                SpinPhase.GIMMICK_CRASH -> {
                    // Jackpot lock-in climax: Giant 3D beveled metallic-jewel digits (7 7 7) + 大当り!! & total!
                    canvas.save()
                    canvas.scale(pulse * revealZoom, pulse * revealZoom, cx, 232f)
                    val xs = listOf(122f, cx, LCD_W - 122f)
                    val locked = listOf(d1, d2, d3)
                    for (idx in 0..2) {
                        drawSingleReelDigit(
                            digit = locked[idx],
                            x = xs[idx],
                            y = 176f,
                            scale = 0.70f,
                            alpha = 255,
                            machineId = state.machineId,
                            timeSec = timeSec,
                            jewelSparkle = true
                        )
                    }
                    drawCalligraphyText(
                        text = "大当り!!",
                        x = cx,
                        y = 272f,
                        size = 38f,
                        topColor = Color.rgb(255, 254, 204),
                        botColor = Color.rgb(255, 58, 92),
                        outlineColor = Color.rgb(42, 0, 10),
                        maxWidth = 410f
                    )
                    drawBonusGoldDigits(
                        text = formatBalls(displayBalls),
                        x = cx,
                        y = 354f,
                        baseSize = if (displayBalls >= 10000) 82f else 90f,
                        maxWidth = 424f,
                        timeSec = timeSec,
                        isMega = displayBalls >= 6000
                    )
                    canvas.restore()
                }

                SpinPhase.BONUS_UPGRADE -> {
                    // Escalating BONUS Upgrade Roulette: 3D jewel triplet + huge molten-gold digits + upgrade bar!
                    canvas.save()
                    canvas.scale(pulse, pulse, cx, 218f)
                    val xs = listOf(170f, cx, LCD_W - 170f)
                    val locked = listOf(d1, d2, d3)
                    for (idx in 0..2) {
                        drawSingleReelDigit(
                            digit = locked[idx],
                            x = xs[idx],
                            y = 144f,
                            scale = 0.35f,
                            alpha = 255,
                            machineId = state.machineId,
                            timeSec = timeSec,
                            jewelSparkle = true
                        )
                    }
                    drawBonusGoldDigits(
                        text = formatBalls(displayBalls),
                        x = cx,
                        y = 260f,
                        baseSize = if (displayBalls >= 10000) 96f else 104f,
                        maxWidth = 434f,
                        timeSec = timeSec,
                        isMega = displayBalls >= 6000
                    )
                    drawCalligraphyText(
                        text = "BONUS!!",
                        x = cx,
                        y = 304f,
                        size = 31f,
                        topColor = Color.rgb(255, 248, 168),
                        botColor = Color.rgb(255, 134, 24),
                        outlineColor = Color.rgb(36, 6, 0),
                        maxWidth = 380f,
                        useImpactFont = false
                    )
                    canvas.restore()

                    scratchRect.set(42f, 314f, LCD_W - 42f, 360f)
                    fillPaint.color = Color.argb(232, 32, 6, 22)
                    canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
                    strokePaint.strokeWidth = 3.0f
                    strokePaint.color = Color.HSVToColor(255, floatArrayOf((timeSec * 360f) % 360f, 0.85f, 1.0f))
                    canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)
                    drawCalligraphyText(
                        text = "⚡ まだまだ上乗せ!! ⚡",
                        x = cx,
                        y = 347f,
                        size = 26f,
                        topColor = Color.rgb(255, 254, 212),
                        botColor = Color.rgb(255, 206, 48),
                        outlineColor = Color.rgb(42, 4, 18),
                        maxWidth = 400f
                    )
                }

                else -> {
                    // BONUS_PAYOUT: Gleaming 3D jewel 7 7 7 + giant molten-gold total + round title card + V-STOCK orb + progress gauge!
                    val hasRoundTitle = state.bonusRoundTitle.isNotEmpty()
                    val hasVStock = state.bonusVStockCount > 0
                    val xs = if (hasVStock) listOf(182f, cx, 330f) else listOf(172f, cx, LCD_W - 172f)
                    val locked = listOf(d1, d2, d3)
                    for (idx in 0..2) {
                        drawSingleReelDigit(
                            digit = locked[idx],
                            x = xs[idx],
                            y = if (hasRoundTitle) 132f else 140f,
                            scale = if (hasRoundTitle) 0.25f else 0.31f,
                            alpha = 255,
                            machineId = state.machineId,
                            timeSec = timeSec,
                            jewelSparkle = true
                        )
                    }
                    canvas.save()
                    canvas.scale(pulse, pulse, cx, if (hasRoundTitle) 190f else 210f)
                    drawBonusGoldDigits(
                        text = formatBalls(displayBalls),
                        x = cx,
                        y = if (hasRoundTitle) 214f else 240f,
                        baseSize = if (hasRoundTitle) {
                            if (displayBalls >= 10000) 72f else 78f
                        } else {
                            if (displayBalls >= 10000) 80f else 86f
                        },
                        maxWidth = if (hasVStock) 356f else 438f,
                        timeSec = timeSec,
                        isMega = displayBalls >= 6000
                    )
                    canvas.restore()

                    if (hasVStock) {
                        drawBonusVStockOrb(state.bonusVStockCount, timeSec)
                    }
                    if (hasRoundTitle) {
                        drawBonusRoundTitleRibbon(state.bonusRoundTitle, hasVStock, timeSec)
                    }

                    drawBonusRoundProgressPanel(
                        state = state,
                        timeSec = timeSec,
                        isRainbow = isRainbow,
                        panelTop = if (hasRoundTitle) 258f else 254f
                    )
                }
            }
        }

        // 4. Pulsing Bottom-Right In-LCD Right-Shoot Guide Strip (y = 374..424, x = 132..496)
        drawRightShootGuideStrip(
            timeSec = timeSec,
            isHanemono = state.machineId.isHanemono,
            left = 132f,
            right = 496f,
            top = 374f,
            bottom = 424f,
            isRushContinue = false
        )

        // 5. Decaying blinding white-to-rainbow punch flash on GIMMICK_CRASH (< 0.30s) or BONUS_UPGRADE step
        val bonusCrashFlash = if (state.phase == SpinPhase.GIMMICK_CRASH && state.phaseElapsed < 0.30f) {
            (1f - state.phaseElapsed / 0.30f).coerceIn(0f, 1f)
        } else if (state.phase == SpinPhase.BONUS_UPGRADE && upgradeFlashTimer > 0f) {
            (upgradeFlashTimer / 0.28f).coerceIn(0f, 1f)
        } else 0f
        if (bonusCrashFlash > 0.02f) {
            val h = (timeSec * 400f) % 360f
            fillPaint.shader = RadialGradient(
                cx, 208f, 340f,
                intArrayOf(
                    Color.argb((175 * bonusCrashFlash).toInt().coerceIn(0, 255), 255, 255, 255),
                    Color.HSVToColor((120 * bonusCrashFlash).toInt().coerceIn(0, 255), floatArrayOf(h, 0.78f, 1.0f)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 20f, LCD_W.toFloat(), 430f, fillPaint)
            fillPaint.shader = null
        }
    }

    /**
     * Sleek glowing gold-trimmed ribbon pill rendering `state.bonusRoundTitle` inside BONUS_PAYOUT
     * (y = 223..253 — zero overlap with giant ball counter above or ROUND X/Y panel below!).
     */
    private fun drawBonusRoundTitleRibbon(title: String, isVStock: Boolean, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val prismHue = (timeSec * 290f) % 360f
        val pulse = 0.5f + 0.5f * sin(timeSec * 14f)

        scratchRect.set(28f, 223f, LCD_W - 28f, 253f)
        fillPaint.shader = LinearGradient(
            28f, 223f, LCD_W - 28f, 253f,
            if (isVStock) {
                intArrayOf(
                    Color.argb(242, 118, 52, 8),
                    Color.argb(248, 178, 22, 62),
                    Color.argb(242, 118, 52, 8)
                )
            } else {
                intArrayOf(
                    Color.argb(232, 30, 12, 22),
                    Color.argb(246, 86, 28, 14),
                    Color.argb(232, 30, 12, 22)
                )
            },
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 14f, 14f, fillPaint)
        fillPaint.shader = null

        // Specular sheen glide
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(scratchRect, 14f, 14f, Path.Direction.CW)
        canvas.clipPath(scratchPath)
        val sheenX = 28f + (((timeSec * 260f) % 560f) - 52f)
        fillPaint.shader = LinearGradient(
            sheenX - 38f, 223f, sheenX + 38f, 253f,
            intArrayOf(Color.TRANSPARENT, Color.argb(120, 255, 252, 210), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(scratchRect, fillPaint)
        fillPaint.shader = null
        canvas.restore()

        strokePaint.strokeWidth = 2.4f
        if (isVStock) {
            strokePaint.shader = LinearGradient(
                28f, 223f, LCD_W - 28f, 253f,
                intArrayOf(
                    Color.HSVToColor(255, floatArrayOf(prismHue, 0.80f, 1.0f)),
                    Color.rgb(255, 252, 206),
                    Color.HSVToColor(255, floatArrayOf((prismHue + 145f) % 360f, 0.80f, 1.0f))
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = Color.argb((210 + 45 * pulse).toInt(), 255, 224, 96)
        }
        canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)
        strokePaint.shader = null

        drawCalligraphyText(
            text = title,
            x = cx,
            y = 245.5f,
            size = 19.5f,
            topColor = Color.rgb(255, 255, 232),
            botColor = if (isVStock) Color.rgb(255, 214, 62) else Color.rgb(255, 206, 86),
            outlineColor = Color.rgb(36, 6, 8),
            maxWidth = 428f,
            useImpactFont = isVStock
        )
    }

    /**
     * Pulsing gleaming golden `★ V-STOCK ×N ★` orb(s) anchored in the upper-right inside BONUS_PAYOUT
     * (x = 372..504, y = 118..176 — strictly clear of top banner, 7-7-7 triplet, and giant counter!).
     */
    private fun drawBonusVStockOrb(stockCount: Int, timeSec: Float) {
        val count = stockCount.coerceAtLeast(1)
        val ox = 442f
        val oy = 142f
        val pulse = 0.5f + 0.5f * sin(timeSec * 14f)
        val orbR = 20.5f + 2.2f * pulse
        val prismHue = (timeSec * 280f) % 360f

        // Additional mini golden stock orbs flanking upper-left/right when count >= 2
        val extraCount = (count - 1).coerceAtMost(3)
        for (e in 0 until extraCount) {
            val angle = (-150.0 + e * 38.0) * PI / 180.0
            val mx = ox + (cos(angle) * 32f).toFloat()
            val my = oy + (sin(angle) * 24f).toFloat()
            val mr = 8.5f + 1.2f * sin(timeSec * 12f + e)
            fillPaint.shader = RadialGradient(
                mx - 2f, my - 2f, mr * 1.4f,
                intArrayOf(Color.rgb(255, 255, 232), Color.rgb(255, 206, 46), Color.rgb(168, 72, 6)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(mx, my, mr, fillPaint)
            fillPaint.shader = null
            strokePaint.strokeWidth = 1.6f
            strokePaint.color = Color.rgb(255, 248, 194)
            canvas.drawCircle(mx, my, mr, strokePaint)
        }

        // Radiant molten-gold & rainbow outer halo
        val haloR = orbR * 1.95f
        fillPaint.shader = RadialGradient(
            ox, oy, haloR,
            intArrayOf(
                Color.argb(235, 255, 252, 206),
                Color.argb(175, 255, 198, 42),
                Color.HSVToColor(90, floatArrayOf(prismHue, 0.85f, 1.0f)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.15f, 0.48f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(ox, oy, haloR, fillPaint)
        fillPaint.shader = null

        // Rotating 8-ray golden burst needles
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (k in 0 until 8) {
            val a = (k * 45.0 + timeSec * 65.0) * PI / 180.0
            val rOut = orbR + (if (k % 2 == 0) 9.5f else 5.5f) + 2.0f * pulse
            strokePaint.strokeWidth = if (k % 2 == 0) 2.4f else 1.5f
            strokePaint.color = Color.argb(235, 255, 246, 168)
            canvas.drawLine(
                ox + (cos(a) * (orbR * 0.92f)).toFloat(),
                oy + (sin(a) * (orbR * 0.92f)).toFloat(),
                ox + (cos(a) * rOut).toFloat(),
                oy + (sin(a) * rOut).toFloat(),
                strokePaint
            )
        }

        // 3D glossy molten-gold sphere body
        fillPaint.shader = RadialGradient(
            ox - orbR * 0.30f, oy - orbR * 0.34f, orbR * 1.42f,
            intArrayOf(Color.rgb(255, 255, 238), Color.rgb(255, 214, 52), Color.rgb(184, 78, 6)),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(ox, oy, orbR, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 2.6f
        strokePaint.color = Color.HSVToColor(255, floatArrayOf(prismHue, 0.45f, 1.0f))
        canvas.drawCircle(ox, oy, orbR, strokePaint)

        // Specular jewel gloss highlight
        fillPaint.color = Color.argb(235, 255, 255, 255)
        canvas.drawOval(RectF(ox - orbR * 0.56f, oy - orbR * 0.60f, ox - orbR * 0.14f, oy - orbR * 0.24f), fillPaint)

        // Crisp embossed golden "V" emblem inside orb
        drawCalligraphyText(
            text = "V",
            x = ox,
            y = oy + 8.5f,
            size = 24f,
            topColor = Color.rgb(255, 255, 236),
            botColor = Color.rgb(255, 198, 42),
            outlineColor = Color.rgb(74, 14, 0),
            maxWidth = 32f
        )

        // Gleaming lower pill badge: "★ V-STOCK ×N ★"
        scratchRect.set(374f, 155f, 504f, 177f)
        fillPaint.shader = LinearGradient(
            374f, 155f, 504f, 177f,
            intArrayOf(Color.argb(246, 78, 12, 24), Color.argb(252, 134, 48, 8), Color.argb(246, 78, 12, 24)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = 2.0f
        strokePaint.color = Color.rgb(255, 236, 124)
        canvas.drawRoundRect(scratchRect, 9f, 9f, strokePaint)

        drawCalligraphyText(
            text = "★ V-STOCK ×$count ★",
            x = 439f,
            y = 171.5f,
            size = 14.5f,
            topColor = Color.rgb(255, 255, 230),
            botColor = Color.rgb(255, 210, 56),
            outlineColor = Color.rgb(42, 6, 8),
            maxWidth = 122f,
            useImpactFont = false
        )
    }

    /**
     * Live Round Badge & Real-Time Payout Progress Gauge rendered directly inside the 3D LCD:
     * - ROUND 4 / 10 badge + combo & 10C attacker count badges
     * - Glowing rainbow / molten-gold meter bar with round division ticks & animated specular sweep
     * - Crisp real-time ball tally: "獲得 4,500 / 12,000発"
     */
    private fun drawBonusRoundProgressPanel(
        state: GameLoopState,
        timeSec: Float,
        isRainbow: Boolean,
        panelTop: Float = 254f
    ) {
        val roundMax = state.bonusRoundMax.coerceAtLeast(1)
        val roundNow = state.bonusRoundNow.coerceIn(1, roundMax)
        val inRound = state.attackerBallCountInRound.coerceIn(0, 10)
        val targetBalls = state.bonusTargetBalls.coerceAtLeast(1)
        val paidBalls = state.bonusPaidBalls.coerceIn(0, targetBalls)
        val ratio = (paidBalls.toFloat() / targetBalls.toFloat()).coerceIn(0f, 1f)
        val yOff = panelTop - 254f
        val panelBot = 364f + yOff

        // Outer beveled obsidian-gold HUD plate
        scratchRect.set(20f, panelTop, LCD_W - 20f, panelBot)
        fillPaint.shader = LinearGradient(
            20f, panelTop, 20f, panelBot,
            intArrayOf(Color.argb(238, 28, 8, 18), Color.argb(246, 14, 7, 10)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 14f, 14f, fillPaint)
        fillPaint.shader = null

        val borderCol = if (isRainbow) {
            Color.HSVToColor(255, floatArrayOf((timeSec * 280f) % 360f, 0.78f, 1.0f))
        } else {
            Color.rgb(255, 214, 74)
        }
        strokePaint.strokeWidth = 2.8f
        strokePaint.color = borderCol
        canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

        val rowTop = 263f + yOff
        val rowBot = 301f + yOff
        val rowTextY = 291f + yOff

        // Top Row Left: Live ROUND X / Y badge pill
        scratchRect.set(32f, rowTop, 252f, rowBot)
        fillPaint.shader = LinearGradient(
            32f, rowTop, 252f, rowBot,
            intArrayOf(Color.rgb(176, 16, 48), Color.rgb(228, 114, 14)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = 2.0f
        strokePaint.color = Color.rgb(255, 238, 148)
        canvas.drawRoundRect(scratchRect, 9f, 9f, strokePaint)

        drawCalligraphyText(
            text = "ROUND $roundNow / $roundMax",
            x = 142f,
            y = rowTextY,
            size = 24f,
            topColor = Color.rgb(255, 255, 234),
            botColor = Color.rgb(255, 224, 96),
            outlineColor = Color.rgb(38, 4, 8),
            maxWidth = 204f,
            useImpactFont = false
        )

        // Top Row Right: Combo + 10C count badges
        if (state.feverCombo >= 2) {
            scratchRect.set(260f, rowTop, 376f, rowBot)
            fillPaint.shader = LinearGradient(
                260f, rowTop, 376f, rowBot,
                intArrayOf(Color.rgb(196, 18, 92), Color.rgb(122, 12, 168)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
            fillPaint.shader = null
            strokePaint.strokeWidth = 1.8f
            strokePaint.color = Color.rgb(255, 224, 118)
            canvas.drawRoundRect(scratchRect, 9f, 9f, strokePaint)
            drawCalligraphyText(
                text = "${state.feverCombo}連!!",
                x = 318f,
                y = rowTextY,
                size = 23f,
                topColor = Color.rgb(255, 254, 212),
                botColor = Color.rgb(255, 184, 52),
                outlineColor = Color.rgb(42, 0, 22),
                maxWidth = 104f
            )

            scratchRect.set(384f, rowTop, 480f, rowBot)
            fillPaint.color = Color.argb(230, 16, 32, 54)
            canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
            strokePaint.strokeWidth = 1.8f
            strokePaint.color = Color.rgb(106, 232, 255)
            canvas.drawRoundRect(scratchRect, 9f, 9f, strokePaint)
            drawCalligraphyText(
                text = "${inRound}/10C",
                x = 432f,
                y = rowTextY - 1f,
                size = 20f,
                topColor = Color.rgb(232, 254, 255),
                botColor = Color.rgb(72, 224, 255),
                outlineColor = Color.rgb(6, 18, 36),
                maxWidth = 86f,
                useImpactFont = false
            )
        } else {
            scratchRect.set(266f, rowTop, 480f, rowBot)
            fillPaint.color = Color.argb(230, 28, 22, 46)
            canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
            strokePaint.strokeWidth = 1.8f
            strokePaint.color = Color.rgb(255, 212, 92)
            canvas.drawRoundRect(scratchRect, 9f, 9f, strokePaint)
            drawCalligraphyText(
                text = "COUNT ${inRound} / 10C",
                x = 373f,
                y = rowTextY - 1f,
                size = 21f,
                topColor = Color.rgb(255, 252, 220),
                botColor = Color.rgb(122, 236, 255),
                outlineColor = Color.rgb(10, 14, 32),
                maxWidth = 198f,
                useImpactFont = false
            )
        }

        // Middle Row: Glowing Rainbow / Molten-Gold Payout Progress Meter Bar
        val barLeft = 32f
        val barRight = LCD_W - 32f
        val barTop = 310f + yOff
        val barBot = 330f + yOff
        val barW = barRight - barLeft

        scratchRect.set(barLeft, barTop, barRight, barBot)
        fillPaint.color = Color.argb(230, 8, 5, 16)
        canvas.drawRoundRect(scratchRect, 10f, 10f, fillPaint)

        val fillW = (barW * ratio).coerceAtLeast(if (paidBalls > 0) 16f else 8f).coerceAtMost(barW)
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(scratchRect, 10f, 10f, Path.Direction.CW)
        canvas.clipPath(scratchPath)

        val fillRect = RectF(barLeft, barTop, barLeft + fillW, barBot)
        fillPaint.shader = if (isRainbow) {
            val h0 = (timeSec * 240f) % 360f
            LinearGradient(
                barLeft, barTop, barRight, barTop,
                intArrayOf(
                    Color.HSVToColor(floatArrayOf(h0, 0.92f, 1.0f)),
                    Color.HSVToColor(floatArrayOf((h0 + 90f) % 360f, 0.92f, 1.0f)),
                    Color.HSVToColor(floatArrayOf((h0 + 180f) % 360f, 0.92f, 1.0f)),
                    Color.HSVToColor(floatArrayOf((h0 + 270f) % 360f, 0.92f, 1.0f))
                ),
                null,
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                barLeft, barTop, barRight, barTop,
                intArrayOf(Color.rgb(255, 42, 76), Color.rgb(255, 174, 18), Color.rgb(255, 248, 148)),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(fillRect, fillPaint)
        fillPaint.shader = null

        // Glossy top highlight & animated light sweep across filled meter
        fillPaint.color = Color.argb(95, 255, 255, 255)
        canvas.drawRect(barLeft, barTop, barLeft + fillW, barTop + 6f, fillPaint)

        val sweepX = barLeft + (((timeSec * 220f) % (barW + 120f)) - 60f)
        fillPaint.shader = LinearGradient(
            sweepX - 38f, barTop, sweepX + 38f, barBot,
            intArrayOf(Color.TRANSPARENT, Color.argb(175, 255, 255, 244), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(fillRect, fillPaint)
        fillPaint.shader = null

        // Round division tick marks along meter bar
        strokePaint.strokeWidth = 1.6f
        strokePaint.color = Color.argb(135, 12, 6, 18)
        for (r in 1 until roundMax) {
            val tx = barLeft + barW * (r.toFloat() / roundMax.toFloat())
            canvas.drawLine(tx, barTop, tx, barBot, strokePaint)
        }
        canvas.restore()

        strokePaint.strokeWidth = 2.0f
        strokePaint.color = Color.rgb(255, 232, 134)
        canvas.drawRoundRect(scratchRect, 10f, 10f, strokePaint)

        // Bottom Row: Real-time ball tally ("獲得 4,500 / 12,000発")
        drawCalligraphyText(
            text = "獲得 ${formatBalls(paidBalls)} / ${formatBalls(targetBalls)}発",
            x = LCD_W * 0.5f,
            y = 355f + yOff,
            size = 23.5f,
            topColor = Color.rgb(255, 255, 244),
            botColor = Color.rgb(255, 224, 104),
            outlineColor = Color.rgb(18, 4, 8),
            maxWidth = 442f,
            useImpactFont = false
        )
    }

    /**
     * In-LCD RUSH / ST Cinema (SpinPhase.RUSH_ST):
     * - Top Machine RUSH Title Ribbon (flashes crimson on in-RUSH saki-bare!)
     * - Giant Flaming "ST 残 144" (or Hanemono "羽根RUSH 残 32") + Combo Counter Badge "3連チャン!!" + ST progress bar
     * - Right-Edge Vertical Pulsing Highway Guide Rail + Bottom Horizontal "▶▶ 右打ち継続!! ▶▶" strip
     */
    private fun drawRushStCinema(
        state: GameLoopState,
        machine: com.vzone.pachinko.game.MachineDefinition,
        timeSec: Float
    ) {
        val cx = LCD_W * 0.5f
        val cxRush = 224f
        val accentCol = rushAccentColor(state.machineId)
        val isHanemono = state.machineId.isHanemono
        val sakiFlash = state.sakiBareFlash > 0.05f

        // 1. Top Machine RUSH Title Ribbon (y = 56..98, cleanly below top 3D halo gear!)
        scratchRect.set(18f, 56f, LCD_W - 18f, 98f)
        fillPaint.shader = LinearGradient(
            18f, 56f, LCD_W - 18f, 98f,
            if (sakiFlash) {
                intArrayOf(Color.argb(238, 168, 8, 34), Color.argb(248, 228, 24, 58), Color.argb(238, 168, 8, 34))
            } else {
                intArrayOf(Color.argb(226, 12, 8, 28), Color.argb(242, 24, 10, 44), Color.argb(226, 12, 8, 28))
            },
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 11f, 11f, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = 2.6f
        strokePaint.color = if (sakiFlash) Color.rgb(255, 232, 118) else accentCol
        canvas.drawRoundRect(scratchRect, 11f, 11f, strokePaint)

        if (sakiFlash) {
            drawCalligraphyText(
                text = "⚡ 先バレ!! ${machine.sakiBareCallout}",
                x = cx,
                y = 88f,
                size = 25f,
                topColor = Color.rgb(255, 250, 226),
                botColor = Color.rgb(255, 208, 64),
                outlineColor = Color.rgb(24, 2, 34),
                maxWidth = 448f
            )
        } else {
            // Glowing HYPER RUSH crest prefix badge (left) + machine.rushTitle (right)
            val crestRect = RectF(24f, 61f, 150f, 93f)
            val rushHue = (timeSec * 240f) % 360f
            fillPaint.shader = LinearGradient(
                crestRect.left, crestRect.top, crestRect.right, crestRect.bottom,
                intArrayOf(
                    Color.HSVToColor(240, floatArrayOf(rushHue, 0.90f, 0.95f)),
                    accentCol,
                    Color.rgb(255, 198, 48)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(crestRect, 8f, 8f, fillPaint)
            fillPaint.shader = null
            strokePaint.strokeWidth = 1.8f
            strokePaint.color = Color.rgb(255, 248, 198)
            canvas.drawRoundRect(crestRect, 8f, 8f, strokePaint)
            drawCalligraphyText(
                text = "HYPER RUSH",
                x = crestRect.centerX(),
                y = 84f,
                size = 18f,
                topColor = Color.WHITE,
                botColor = Color.rgb(255, 236, 148),
                outlineColor = Color.rgb(28, 4, 16),
                maxWidth = 116f,
                useImpactFont = false,
                italic = true
            )
            val rushHeaderTitle = when (state.machineId) {
                MachineId.SOLAR_EMPEROR -> "SOLAR EMPEROR RUSH 89%"
                MachineId.CYBER_KRUUN -> "CYBER KRUUN 16R RUSH"
                MachineId.COSMIC_LEVIATHAN -> "星海神 Ω RUSH 91%"
                MachineId.MIDNIGHT_JAZZ_CASINO -> "MIDNIGHT VIP RUSH 82%"
                MachineId.CHRONOS_OVERDRIVE -> "CHRONOS OVERDRIVE RUSH 88.5%"
                MachineId.GOLD_TOWER_DESTINY -> "DESTINY TOWER 6000 FEVER"
                else -> machine.rushTitle
            }
            drawCalligraphyText(
                text = rushHeaderTitle,
                x = 320f,
                y = 88f,
                size = 27f,
                topColor = Color.rgb(255, 250, 226),
                botColor = accentCol,
                outlineColor = Color.rgb(24, 2, 34),
                maxWidth = 324f
            )
        }

        // 2. Left-Center Flaming ST Countdown + Combo Counter HUD Plate (x = 18..430, y = 104..218)
        val isUrgent = state.rushSpinsLeft in 1..10
        scratchRect.set(18f, 104f, 430f, 218f)
        fillPaint.shader = LinearGradient(
            18f, 104f, 18f, 218f,
            intArrayOf(
                if (isUrgent) Color.argb(242, 62, 6, 16) else Color.argb(234, 24, 8, 32),
                Color.argb(246, 10, 4, 18)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 13f, 13f, fillPaint)
        fillPaint.shader = null

        // Fiery radial flame aura behind the giant countdown digits
        val flamePulse = 0.72f + 0.28f * sin(timeSec * (if (isUrgent) 22f else 13f))
        fillPaint.shader = RadialGradient(
            cxRush, 174f, 160f,
            intArrayOf(
                Color.argb((125 * flamePulse).toInt(), 255, if (isUrgent) 32 else 118, 22),
                Color.argb((58 * flamePulse).toInt(), 255, 28, 62),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(RectF(36f, 126f, 412f, 214f), fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 2.8f
        strokePaint.color = if (isUrgent) {
            Color.argb((180 + 75 * flamePulse).toInt(), 255, 58, 68)
        } else {
            Color.rgb(255, 198, 62)
        }
        canvas.drawRoundRect(scratchRect, 13f, 13f, strokePaint)

        // 2a. Combo Counter Badge ("3連チャン!!" / "1連 · RUSH継続!!")
        val comboText = if (state.feverCombo >= 2) {
            "${state.feverCombo}連チャン!!"
        } else {
            "1連 · RUSH突入!!"
        }
        scratchRect.set(92f, 110f, 356f, 138f)
        fillPaint.shader = LinearGradient(
            92f, 110f, 356f, 138f,
            intArrayOf(Color.rgb(176, 12, 46), Color.rgb(236, 106, 12), Color.rgb(176, 12, 46)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = 1.8f
        strokePaint.color = Color.rgb(255, 242, 158)
        canvas.drawRoundRect(scratchRect, 9f, 9f, strokePaint)
        drawCalligraphyText(
            text = comboText,
            x = cxRush,
            y = 132f,
            size = 20f,
            topColor = Color.rgb(255, 255, 224),
            botColor = Color.rgb(255, 214, 72),
            outlineColor = Color.rgb(46, 2, 10),
            maxWidth = 244f
        )

        // 2b. Giant Flaming "ST 残 144" (or Hanemono "羽根RUSH 残 32")
        val prefix = if (isHanemono) "羽根RUSH 残" else "ST 残"
        val numStr = "${state.rushSpinsLeft}"
        val prefixDesired = if (isHanemono) 25f else 32f
        val numDesired = if (isHanemono) 50f else 58f

        textPaint.typeface = impactTypeface
        textPaint.textSize = prefixDesired
        val prefixRawW = textPaint.measureText(prefix) + prefixDesired * 0.24f
        textPaint.typeface = displayTypeface
        textPaint.textSize = numDesired
        val numRawW = textPaint.measureText(numStr) + numDesired * 0.28f
        val rawGap = 14f
        val totalRawW = prefixRawW + rawGap + numRawW
        val fitScale = if (totalRawW > 382f) (382f / totalRawW) else 1f

        val prefixSize = prefixDesired * fitScale
        val numSize = numDesired * fitScale
        val prefixW = prefixRawW * fitScale
        val numW = numRawW * fitScale
        val gap = rawGap * fitScale
        val groupLeft = cxRush - (prefixW + gap + numW) * 0.5f
        val countScale = 1f + (if (isUrgent) 0.055f else 0.025f) * sin(timeSec * (if (isUrgent) 22f else 12f))

        canvas.save()
        canvas.scale(countScale, countScale, cxRush, 176f)
        drawCalligraphyText(
            text = prefix,
            x = groupLeft + prefixW * 0.5f,
            y = 190f,
            size = prefixSize,
            topColor = Color.rgb(255, 248, 194),
            botColor = Color.rgb(255, 118, 22),
            outlineColor = Color.rgb(48, 6, 0),
            maxWidth = prefixW + 8f
        )

        // Giant flaming ST countdown digits with molten flame shimmer
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = displayTypeface
        textPaint.textSize = numSize
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND
        val numCenterX = groupLeft + prefixW + gap + numW * 0.5f
        val numBaseline = 196f

        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = numSize * 0.26f
        textPaint.shader = null
        textPaint.color = Color.rgb(28, 2, 4)
        canvas.drawText(numStr, numCenterX, numBaseline + 3f, textPaint)
        canvas.drawText(numStr, numCenterX, numBaseline, textPaint)

        textPaint.strokeWidth = numSize * 0.11f
        textPaint.color = if (isUrgent) Color.rgb(255, 42, 68) else Color.rgb(255, 224, 96)
        canvas.drawText(numStr, numCenterX, numBaseline, textPaint)

        val shimmer = 0.36f + 0.16f * sin(timeSec * 14f)
        textPaint.style = Paint.Style.FILL
        textPaint.shader = LinearGradient(
            numCenterX, numBaseline - numSize * 0.85f, numCenterX, numBaseline + numSize * 0.12f,
            if (isUrgent) {
                intArrayOf(Color.WHITE, Color.rgb(255, 232, 134), Color.rgb(255, 42, 68), Color.rgb(176, 0, 28))
            } else {
                intArrayOf(Color.rgb(255, 255, 228), Color.rgb(255, 228, 86), Color.rgb(255, 108, 16), Color.rgb(206, 22, 24))
            },
            floatArrayOf(0f, shimmer, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawText(numStr, numCenterX, numBaseline, textPaint)
        textPaint.shader = null
        canvas.restore()

        // 2c. Slim glowing ST remaining progress bar (y = 205..212)
        val stRatio = (state.rushSpinsLeft.toFloat() / machine.stSpins.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        scratchRect.set(32f, 205f, 416f, 212f)
        fillPaint.color = Color.argb(210, 12, 8, 22)
        canvas.drawRoundRect(scratchRect, 4f, 4f, fillPaint)
        val stFillW = (384f * stRatio).coerceAtLeast(if (state.rushSpinsLeft > 0) 8f else 0f)
        if (stFillW > 0f) {
            fillPaint.shader = LinearGradient(
                32f, 205f, 416f, 205f,
                intArrayOf(Color.rgb(255, 46, 68), Color.rgb(255, 198, 42), accentCol),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(RectF(32f, 205f, 32f + stFillW, 212f), 4f, 4f, fillPaint)
            fillPaint.shader = null
        }

        // 3. Right-Edge Vertical Pulsing Highway Guide Rail (x = 438..504, y = 104..422)
        drawRightEdgeRushRail(timeSec, isHanemono)

        // 4. Bottom Horizontal Pulsing "▶▶ 右打ち継続!! ▶▶" Guide Strip (x = 18..430, y = 374..422)
        drawRightShootGuideStrip(
            timeSec = timeSec,
            isHanemono = isHanemono,
            left = 18f,
            right = 430f,
            top = 374f,
            bottom = 422f,
            isRushContinue = true
        )
    }

    /**
     * Vertical right-edge neon RUSH guide rail anchored flush against the Right-Shooting Highway (x = 438..504).
     */
    private fun drawRightEdgeRushRail(timeSec: Float, isHanemono: Boolean) {
        val pulse = 0.55f + 0.45f * sin(timeSec * 14f)
        scratchRect.set(438f, 104f, 504f, 422f)
        fillPaint.shader = LinearGradient(
            438f, 104f, 504f, 422f,
            if (isHanemono) {
                intArrayOf(Color.argb(236, 8, 86, 54), Color.argb(244, 16, 128, 76), Color.argb(236, 8, 72, 46))
            } else {
                intArrayOf(Color.argb(238, 128, 10, 32), Color.argb(246, 186, 22, 48), Color.argb(238, 114, 8, 28))
            },
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 2.8f
        strokePaint.color = Color.argb((195 + 60 * pulse).toInt(), 255, 226, 88)
        canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)

        val railCx = 471f
        val shiftX = ((timeSec * 28f) % 10f) - 5f
        val chars = if (isHanemono) listOf("羽", "根", "狙", "い", "継", "続") else listOf("右", "打", "ち", "継", "続")

        // Top chasing chevrons pointing right
        drawCalligraphyText(
            text = "▶▶",
            x = railCx + shiftX * 0.65f,
            y = 132f,
            size = 24f,
            topColor = Color.rgb(255, 255, 200),
            botColor = Color.rgb(255, 194, 34),
            outlineColor = Color.rgb(52, 8, 0),
            maxWidth = 56f,
            useImpactFont = false
        )

        // Vertical upright Japanese characters with descending neon chase highlight
        val startY = if (isHanemono) 170f else 178f
        val stepY = if (isHanemono) 39f else 45f
        chars.forEachIndexed { idx, ch ->
            val wave = 0.5f + 0.5f * sin(timeSec * 10f - idx * 0.85f)
            val topC = if (wave > 0.72f) Color.WHITE else Color.rgb(255, 250, 198)
            val botC = if (wave > 0.72f) Color.rgb(255, 232, 92) else Color.rgb(255, 168, 26)
            drawCalligraphyText(
                text = ch,
                x = railCx,
                y = startY + idx * stepY,
                size = if (isHanemono) 27f else 31f,
                topColor = topC,
                botColor = botC,
                outlineColor = Color.rgb(42, 4, 8),
                maxWidth = 54f
            )
        }

        // Bottom chasing chevrons pointing right toward the Right-Shooting Highway
        drawCalligraphyText(
            text = "▶▶",
            x = railCx + shiftX * 0.65f,
            y = 408f,
            size = 24f,
            topColor = Color.rgb(255, 255, 200),
            botColor = Color.rgb(255, 194, 34),
            outlineColor = Color.rgb(52, 8, 0),
            maxWidth = 56f,
            useImpactFont = false
        )
    }

    /**
     * 3-Act SP_REACH_BATTLE Cinema across all 3 SP Episode Archetypes (kept inside y = 90..424,
     * clear of top 3D halo gear & bottom reserve tray!):
     * - `STORY_CLIMAX`: Widescreen theatrical gold-trimmed dark letterbox frame + calligraphic Japanese
     *   chapter subtitle (`第一章` -> `第二章` -> `最終章`) glowing above the expectation meter
     * - `BATTLE_CLASH`: Live VS Tension Clash Bar (`spBattleClashGauge`, emerald/gold hero vs crimson
     *   rival with central collision spark!) + crisp `spStoryCaption` banner right beneath it
     * - `NORMAL_LONG`: Classic tense focused center-reel crawl + crisp `spStoryCaption` banner
     */
    private fun drawSpReachThreeActCinema(
        state: GameLoopState,
        machine: com.vzone.pachinko.game.MachineDefinition,
        timeSec: Float
    ) {
        val cx = LCD_W * 0.5f
        val actStage = if (state.spActStage in 1..3) state.spActStage else 1
        val prismHue = (timeSec * 280f) % 360f
        val archetype = state.spArchetype

        // 0. Archetype Framing Layer:
        //    STORY_CLIMAX draws an ultra-cinematic widescreen gold-trimmed dark letterbox frame;
        //    NORMAL_LONG draws a classic focused center-column spotlight!
        when (archetype) {
            SpReachArchetype.STORY_CLIMAX -> drawStoryClimaxLetterboxFrame(actStage, timeSec)
            SpReachArchetype.NORMAL_LONG -> drawNormalLongFocusSpotlight(actStage, timeSec)
            SpReachArchetype.BATTLE_CLASH -> Unit
        }

        // 1. Dramatic SP Title Plaque strictly at y = 90..136 (clear of top 3D halo gear & clear of reels y >= 145)
        val style = when (state.spTitleColorTier) {
            1 -> SpTitleStyle(
                tierBadge = when (archetype) {
                    SpReachArchetype.STORY_CLIMAX -> "★ ストーリー · 赤タイトル ★"
                    SpReachArchetype.NORMAL_LONG -> "ロングリーチ · 赤タイトル"
                    SpReachArchetype.BATTLE_CLASH -> "赤タイトル · チャンス!!"
                },
                bgTop = Color.argb(244, 122, 10, 28),
                bgBot = Color.argb(252, 40, 4, 14),
                borderCol = Color.rgb(255, 62, 88),
                textTop = Color.rgb(255, 240, 236),
                textBot = Color.rgb(255, 54, 76),
                textOutline = Color.rgb(46, 2, 10),
                badgeTop = Color.rgb(255, 248, 222),
                badgeBot = Color.rgb(255, 86, 106)
            )
            2 -> SpTitleStyle(
                tierBadge = when (archetype) {
                    SpReachArchetype.STORY_CLIMAX -> "★ ストーリー · 金タイトル 激アツ!! ★"
                    SpReachArchetype.NORMAL_LONG -> "ロングリーチ · 金タイトル!!"
                    SpReachArchetype.BATTLE_CLASH -> "金タイトル · 激アツ!!"
                },
                bgTop = Color.argb(246, 126, 72, 8),
                bgBot = Color.argb(252, 36, 16, 4),
                borderCol = Color.rgb(255, 224, 82),
                textTop = Color.rgb(255, 255, 224),
                textBot = Color.rgb(255, 192, 30),
                textOutline = Color.rgb(48, 16, 0),
                badgeTop = Color.rgb(255, 255, 232),
                badgeBot = Color.rgb(255, 212, 56)
            )
            3 -> SpTitleStyle(
                tierBadge = when (archetype) {
                    SpReachArchetype.STORY_CLIMAX -> "★ 虹ストーリー · 歓喜濃厚!! ★"
                    SpReachArchetype.NORMAL_LONG -> "★ 虹ロング · 大当り濃厚!! ★"
                    SpReachArchetype.BATTLE_CLASH -> "虹タイトル · 大当り濃厚!!"
                },
                bgTop = Color.argb(246, 56, 12, 78),
                bgBot = Color.argb(252, 16, 6, 30),
                borderCol = Color.HSVToColor(255, floatArrayOf(prismHue, 0.86f, 1.0f)),
                textTop = Color.rgb(255, 255, 246),
                textBot = Color.HSVToColor(255, floatArrayOf((prismHue + 48f) % 360f, 0.72f, 1.0f)),
                textOutline = Color.rgb(28, 4, 44),
                badgeTop = Color.rgb(255, 255, 246),
                badgeBot = Color.HSVToColor(255, floatArrayOf((prismHue + 120f) % 360f, 0.78f, 1.0f)),
                isRainbow = true
            )
            else -> SpTitleStyle(
                tierBadge = when (archetype) {
                    SpReachArchetype.STORY_CLIMAX -> "★ ストーリーリーチ ★"
                    SpReachArchetype.NORMAL_LONG -> "ロングリーチ"
                    SpReachArchetype.BATTLE_CLASH -> "白タイトル"
                },
                bgTop = Color.argb(242, 34, 42, 58),
                bgBot = Color.argb(250, 12, 16, 28),
                borderCol = Color.rgb(228, 236, 248),
                textTop = Color.rgb(255, 255, 255),
                textBot = Color.rgb(196, 210, 232),
                textOutline = Color.rgb(10, 14, 28),
                badgeTop = Color.rgb(255, 255, 255),
                badgeBot = Color.rgb(186, 202, 224)
            )
        }

        val act1IntroPop = if (actStage == 1 && state.phaseElapsed < 0.34f) {
            val u = (state.phaseElapsed / 0.34f).coerceIn(0f, 1f)
            1.11f - 0.11f * u * u
        } else {
            1.0f
        }

        canvas.save()
        canvas.scale(act1IntroPop, act1IntroPop, cx, 113f)

        // Outer soft glow behind SP Title Plaque (strongest on Gold / Rainbow / Act 1 entrance)
        if (state.spTitleColorTier >= 1) {
            scratchRect.set(16f, 88f, LCD_W - 16f, 138f)
            fillPaint.shader = null
            fillPaint.color = Color.argb(
                if (state.spTitleColorTier >= 2) 105 else 72,
                Color.red(style.borderCol),
                Color.green(style.borderCol),
                Color.blue(style.borderCol)
            )
            canvas.drawRoundRect(scratchRect, 14f, 14f, fillPaint)
        }

        // Main plaque plate (y = 90..136)
        scratchRect.set(20f, 90f, LCD_W - 20f, 136f)
        fillPaint.shader = LinearGradient(
            20f, 90f, 20f, 136f,
            intArrayOf(style.bgTop, style.bgBot),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 11f, 11f, fillPaint)
        fillPaint.shader = null

        // Metallic diagonal gloss sweep for Gold / Rainbow titles
        if (state.spTitleColorTier >= 2) {
            canvas.save()
            scratchPath.reset()
            scratchPath.addRoundRect(scratchRect, 11f, 11f, Path.Direction.CW)
            canvas.clipPath(scratchPath)
            val sheenX = ((timeSec * 290f) % (LCD_W + 140f)) - 70f
            fillPaint.shader = LinearGradient(
                sheenX - 44f, 90f, sheenX + 44f, 136f,
                intArrayOf(Color.TRANSPARENT, Color.argb(135, 255, 254, 220), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(scratchRect, fillPaint)
            fillPaint.shader = null
            canvas.restore()
        }

        strokePaint.strokeWidth = if (state.spTitleColorTier >= 2) 3.0f else 2.4f
        if (style.isRainbow) {
            strokePaint.shader = LinearGradient(
                20f, 90f, LCD_W - 20f, 136f,
                intArrayOf(
                    Color.HSVToColor(255, floatArrayOf(prismHue, 0.85f, 1.0f)),
                    Color.rgb(255, 252, 212),
                    Color.HSVToColor(255, floatArrayOf((prismHue + 135f) % 360f, 0.85f, 1.0f)),
                    Color.HSVToColor(255, floatArrayOf((prismHue + 250f) % 360f, 0.85f, 1.0f))
                ),
                null,
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = style.borderCol
        }
        canvas.drawRoundRect(scratchRect, 11f, 11f, strokePaint)
        strokePaint.shader = null

        // Upper tier indicator line inside plaque (y ≈ 107)
        drawCalligraphyText(
            text = style.tierBadge,
            x = cx,
            y = 107f,
            size = 15.5f,
            topColor = style.badgeTop,
            botColor = style.badgeBot,
            outlineColor = style.textOutline,
            maxWidth = 428f,
            useImpactFont = false
        )

        // Subtle luminous hairline divider
        strokePaint.strokeWidth = 1.2f
        strokePaint.color = Color.argb(145, Color.red(style.borderCol), Color.green(style.borderCol), Color.blue(style.borderCol))
        canvas.drawLine(46f, 111f, LCD_W - 46f, 111f, strokePaint)

        // Main machine SP Reach Title (y ≈ 131)
        drawCalligraphyText(
            text = machine.spReachTitle,
            x = cx,
            y = 131f,
            size = 21.5f,
            topColor = style.textTop,
            botColor = style.textBot,
            outlineColor = style.textOutline,
            maxWidth = 434f
        )

        if (state.spTitleColorTier >= 2) {
            val spSpark = 7.0f + 3.0f * (0.5f + 0.5f * sin(timeSec * 16f))
            drawFourPointSparkle(34f, 113f, spSpark, Color.argb(240, 255, 252, 218))
            drawFourPointSparkle(LCD_W - 34f, 113f, spSpark, Color.argb(240, 255, 252, 218))
        }
        canvas.restore()

        // 2. Act 2 Mid-Reach CHANCE UP!! golden-crimson flash band across the upper-mid screen
        if (state.chanceUpFlash > 0.02f) {
            val f = state.chanceUpFlash.coerceIn(0f, 1f)
            val bandAlpha = (f / 0.25f).coerceIn(0f, 1f)
            val popScale = 1.0f + 0.14f * (f * f)
            val bandMidY = 178f

            canvas.save()
            canvas.scale(popScale, popScale, cx, bandMidY)

            // Diagonal golden-crimson velocity slash band slicing across upper-mid LCD
            scratchPath.reset()
            scratchPath.moveTo(0f, bandMidY - 22f)
            scratchPath.lineTo(LCD_W.toFloat(), bandMidY - 36f)
            scratchPath.lineTo(LCD_W.toFloat(), bandMidY + 24f)
            scratchPath.lineTo(0f, bandMidY + 38f)
            scratchPath.close()

            fillPaint.shader = LinearGradient(
                0f, bandMidY - 34f, LCD_W.toFloat(), bandMidY + 34f,
                intArrayOf(
                    Color.argb((235 * bandAlpha).toInt(), 156, 10, 32),
                    Color.argb((248 * bandAlpha).toInt(), 238, 34, 58),
                    Color.argb((248 * bandAlpha).toInt(), 218, 128, 12),
                    Color.argb((235 * bandAlpha).toInt(), 156, 10, 32)
                ),
                floatArrayOf(0f, 0.34f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(scratchPath, fillPaint)
            fillPaint.shader = null

            strokePaint.strokeWidth = 3.8f
            strokePaint.color = Color.argb((250 * bandAlpha).toInt(), 255, 234, 104)
            canvas.drawPath(scratchPath, strokePaint)

            val aInt = (255 * bandAlpha).toInt().coerceIn(0, 255)
            drawCalligraphyText(
                text = "★ CHANCE UP!! ★",
                x = cx,
                y = bandMidY + 14f,
                size = 38f,
                topColor = Color.argb(aInt, 255, 255, 224),
                botColor = Color.argb(aInt, 255, 206, 48),
                outlineColor = Color.argb(aInt, 56, 2, 12),
                maxWidth = 444f
            )
            val cuSpark = 9.0f + 4.0f * (0.5f + 0.5f * sin(timeSec * 22f))
            drawFourPointSparkle(44f, bandMidY + 2f, cuSpark, Color.argb(aInt, 255, 254, 224))
            drawFourPointSparkle(LCD_W - 44f, bandMidY - 4f, cuSpark, Color.argb(aInt, 255, 254, 224))
            canvas.restore()
        }

        // 3. Act 3 Climax Duel glowing target focus frame around the crawling center reel (コマ送り!!)
        if (actStage == 3) {
            val pulse = 0.5f + 0.5f * sin(timeSec * 18f)
            val lockInset = 3.0f * pulse
            val frameL = 176f + lockInset
            val frameR = 336f - lockInset
            val frameT = 145f + lockInset
            val frameB = if (archetype == SpReachArchetype.BATTLE_CLASH) 318f - lockInset else 338f - lockInset
            val frameCol = if (state.spTitleColorTier >= 3) {
                Color.HSVToColor(255, floatArrayOf(prismHue, 0.85f, 1.0f))
            } else {
                Color.rgb(255, (186 + 54 * pulse).toInt().coerceAtMost(255), 54)
            }

            // Glowing soft target border around crawling center reel
            scratchRect.set(frameL, frameT, frameR, frameB)
            strokePaint.strokeWidth = 7.5f
            strokePaint.color = Color.argb((88 + 64 * pulse).toInt(), 255, 42, 74)
            canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

            strokePaint.strokeWidth = 2.6f
            strokePaint.color = frameCol
            canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

            // Machined corner L-reticle brackets locking onto the center reel
            val cornerLen = 24f
            strokePaint.strokeWidth = 4.4f
            strokePaint.strokeCap = Paint.Cap.ROUND
            strokePaint.color = Color.rgb(255, 250, 206)
            // Top-left
            canvas.drawLine(frameL, frameT + cornerLen, frameL, frameT, strokePaint)
            canvas.drawLine(frameL, frameT, frameL + cornerLen, frameT, strokePaint)
            // Top-right
            canvas.drawLine(frameR - cornerLen, frameT, frameR, frameT, strokePaint)
            canvas.drawLine(frameR, frameT, frameR, frameT + cornerLen, strokePaint)
            // Bottom-left
            canvas.drawLine(frameL, frameB - cornerLen, frameL, frameB, strokePaint)
            canvas.drawLine(frameL, frameB, frameL + cornerLen, frameB, strokePaint)
            // Bottom-right
            canvas.drawLine(frameR - cornerLen, frameB, frameR, frameB, strokePaint)
            canvas.drawLine(frameR, frameB, frameR, frameB - cornerLen, strokePaint)

            // Center payline targeting arrows aimed straight at y = 248f
            fillPaint.shader = null
            fillPaint.color = frameCol
            scratchPath.reset()
            scratchPath.moveTo(frameL - 12f, 240f)
            scratchPath.lineTo(frameL + 4f, 248f)
            scratchPath.lineTo(frameL - 12f, 256f)
            scratchPath.close()
            canvas.drawPath(scratchPath, fillPaint)

            scratchPath.reset()
            scratchPath.moveTo(frameR + 12f, 240f)
            scratchPath.lineTo(frameR - 4f, 248f)
            scratchPath.lineTo(frameR + 12f, 256f)
            scratchPath.close()
            canvas.drawPath(scratchPath, fillPaint)

            // Blazing compact "コマ送り!!" pill anchored cleanly at top edge of focus frame (y = 139..163)
            scratchRect.set(cx - 64f, 139f, cx + 64f, 163f)
            fillPaint.shader = LinearGradient(
                cx - 64f, 139f, cx + 64f, 163f,
                intArrayOf(Color.argb(242, 164, 12, 34), Color.argb(246, 222, 62, 18)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(scratchRect, 8f, 8f, fillPaint)
            fillPaint.shader = null
            strokePaint.strokeWidth = 2.0f
            strokePaint.color = Color.rgb(255, 242, 148)
            canvas.drawRoundRect(scratchRect, 8f, 8f, strokePaint)

            drawCalligraphyText(
                text = "コマ送り!!",
                x = cx,
                y = 157.5f,
                size = 16.5f,
                topColor = Color.rgb(255, 255, 224),
                botColor = Color.rgb(255, 212, 64),
                outlineColor = Color.rgb(42, 4, 8),
                maxWidth = 114f,
                useImpactFont = false
            )
        }

        // 4. Archetype-Specific Lower Cinema Zone (strictly y = 322..386, cleanly above SP 5-star meter y = 390..428!)
        val showSingleCutInCallout = !state.pushPromptActive &&
            state.reserveUpgradeFlash <= 0.08f &&
            state.cutInFlash > 0.25f
        val captionText = state.spStoryCaption.ifEmpty { state.sublineText }

        when (archetype) {
            SpReachArchetype.BATTLE_CLASH -> {
                // Live VS Tension Clash Bar (y = 323..347): emerald/gold hero vs crimson rival + collision spark!
                drawBattleClashTensionBar(state.spBattleClashGauge, timeSec)
                if (showSingleCutInCallout) {
                    drawSingleCutInCallout(state, machine.cutInCallout, timeSec, compactUnderBar = true)
                } else if (state.reserveUpgradeFlash <= 0.08f && captionText.isNotEmpty()) {
                    drawSpNarrativeCaptionBanner(
                        caption = captionText,
                        top = 351f,
                        bot = 385f,
                        accentCol = if (actStage >= 3) Color.rgb(255, 86, 102) else Color.rgb(48, 245, 186),
                        useCalligraphy = false
                    )
                }
            }
            SpReachArchetype.STORY_CLIMAX -> {
                // Dramatic Japanese calligraphic narrative subtitle inside the bottom widescreen letterbox (y = 346..386)
                if (state.reserveUpgradeFlash <= 0.08f && captionText.isNotEmpty()) {
                    drawStoryClimaxNarrativeSubtitle(captionText, actStage, timeSec)
                }
            }
            SpReachArchetype.NORMAL_LONG -> {
                if (showSingleCutInCallout) {
                    drawSingleCutInCallout(state, machine.cutInCallout, timeSec)
                } else if (state.reserveUpgradeFlash <= 0.08f && captionText.isNotEmpty()) {
                    drawSpNarrativeCaptionBanner(
                        caption = captionText,
                        top = 350f,
                        bot = 385f,
                        accentCol = if (state.chanceUpFlash > 0.02f || actStage >= 3) {
                            Color.rgb(255, 208, 86)
                        } else {
                            Color.rgb(142, 206, 255)
                        },
                        useCalligraphy = false
                    )
                }
            }
        }
    }

    /**
     * Live VS Tension Clash Bar for `SpReachArchetype.BATTLE_CLASH` (y = 323..347, x = 24..488):
     * Emerald/24K-gold hero side pushing left-to-right against blazing crimson rival side,
     * crowned with a vibrant central collision spark & jagged arcs right at `splitX`!
     */
    private fun drawBattleClashTensionBar(gaugeRaw: Float, timeSec: Float) {
        val barL = 24f
        val barR = LCD_W - 24f
        val barT = 323f
        val barB = 347f
        val barCy = (barT + barB) * 0.5f
        val innerL = barL + 4f
        val innerR = barR - 4f
        val innerT = barT + 3f
        val innerB = barB - 3f
        val innerW = innerR - innerL
        val g = gaugeRaw.coerceIn(0.14f, 0.86f)
        val splitX = innerL + innerW * g
        val pulse = 0.5f + 0.5f * sin(timeSec * 24f)

        // Outer beveled obsidian metallic bar housing
        scratchRect.set(barL, barT, barR, barB)
        fillPaint.shader = null
        fillPaint.color = Color.argb(242, 10, 8, 18)
        canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)

        // Clipped hero vs rival colliding energy bars
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(RectF(innerL, innerT, innerR, innerB), 9f, 9f, Path.Direction.CW)
        canvas.clipPath(scratchPath)

        // Left Hero side: electric emerald -> 24K molten gold pushing right
        fillPaint.shader = LinearGradient(
            innerL, barCy, splitX, barCy,
            intArrayOf(
                Color.rgb(14, 168, 126),
                Color.rgb(40, 245, 184),
                Color.rgb(255, 224, 92)
            ),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(innerL, innerT, splitX, innerB, fillPaint)

        // Right Rival side: deep crimson -> blazing ruby pushing left
        fillPaint.shader = LinearGradient(
            splitX, barCy, innerR, barCy,
            intArrayOf(
                Color.rgb(255, 92, 62),
                Color.rgb(236, 22, 56),
                Color.rgb(108, 6, 24)
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(splitX, innerT, innerR, innerB, fillPaint)
        fillPaint.shader = null

        // Animated surge highlight streaks streaming toward collision point from both sides
        val heroSurgeX = innerL + ((timeSec * 220f) % (splitX - innerL).coerceAtLeast(24f))
        fillPaint.shader = LinearGradient(
            heroSurgeX - 24f, barCy, heroSurgeX + 24f, barCy,
            intArrayOf(Color.TRANSPARENT, Color.argb(170, 255, 255, 224), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(innerL, innerT, splitX, innerB, fillPaint)

        val rivalSpan = (innerR - splitX).coerceAtLeast(24f)
        val rivalSurgeX = innerR - ((timeSec * 220f) % rivalSpan)
        fillPaint.shader = LinearGradient(
            rivalSurgeX - 24f, barCy, rivalSurgeX + 24f, barCy,
            intArrayOf(Color.TRANSPARENT, Color.argb(150, 255, 210, 198), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(splitX, innerT, innerR, innerB, fillPaint)
        fillPaint.shader = null

        // Upper glass gloss rim across bar
        fillPaint.color = Color.argb(72, 255, 255, 255)
        canvas.drawRect(innerL, innerT, innerR, innerT + 5.5f, fillPaint)
        canvas.restore()

        // Outer gold-metallic rim
        strokePaint.strokeWidth = 2.2f
        strokePaint.color = Color.rgb(255, 224, 118)
        canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)

        // Compact end-cap tactical labels ("▶ 攻" left, "敵 ◀" right)
        drawCalligraphyText(
            text = "▶ 攻",
            x = innerL + 28f,
            y = barCy + 5.5f,
            size = 13.5f,
            topColor = Color.rgb(244, 255, 248),
            botColor = Color.rgb(176, 255, 224),
            outlineColor = Color.rgb(6, 36, 28),
            maxWidth = 48f,
            useImpactFont = false
        )
        drawCalligraphyText(
            text = "敵 ◀",
            x = innerR - 28f,
            y = barCy + 5.5f,
            size = 13.5f,
            topColor = Color.rgb(255, 244, 244),
            botColor = Color.rgb(255, 178, 178),
            outlineColor = Color.rgb(54, 4, 14),
            maxWidth = 48f,
            useImpactFont = false
        )

        // Central Glowing Collision Spark directly at splitX!
        val sparkR = 20f + 5.5f * pulse
        fillPaint.shader = RadialGradient(
            splitX, barCy, sparkR,
            intArrayOf(
                Color.argb(255, 255, 255, 244),
                Color.argb(220, 255, 228, 92),
                Color.argb(115, 255, 82, 48),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.34f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(splitX, barCy, sparkR, fillPaint)
        fillPaint.shader = null

        // Electric clash lightning arcs erupting from the collision seam
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (k in 0 until 6) {
            val a = (k * 60.0 + timeSec * 195.0) * PI / 180.0
            val len = 10f + (k % 2) * 6f + 4f * pulse
            strokePaint.strokeWidth = if (k % 2 == 0) 2.4f else 1.5f
            strokePaint.color = if (k % 2 == 0) Color.argb(245, 255, 254, 224) else Color.argb(225, 255, 206, 72)
            canvas.drawLine(
                splitX, barCy,
                splitX + (cos(a) * len).toFloat(),
                barCy + (sin(a) * len * 0.72f).toFloat(),
                strokePaint
            )
        }
        drawFourPointSparkle(splitX, barCy, 11.5f + 3.5f * pulse, Color.argb(255, 255, 255, 244))
    }

    /**
     * Ultra-cinematic Widescreen Letterbox Story Frame for `SpReachArchetype.STORY_CLIMAX`:
     * Subtle top (`y = 0..88`) and bottom (`y = 342..428`) theatrical gold-trimmed dark letterbox strips
     * plus fine vertical cinema gold rules framing the central story stage.
     */
    private fun drawStoryClimaxLetterboxFrame(actStage: Int, timeSec: Float) {
        val pulse = 0.5f + 0.5f * sin(timeSec * 8f)
        val goldAlpha = (185 + 60 * pulse).toInt().coerceIn(0, 255)

        // Top cinema letterbox strip (y = 0..88, seamlessly sitting right above SP Title Plaque y = 90..136)
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, 88f,
            intArrayOf(Color.argb(242, 4, 3, 10), Color.argb(214, 10, 6, 18)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), 88f, fillPaint)

        // Bottom cinema letterbox strip (y = 342..428, housing calligraphic chapter subtitle + SP expectation meter!)
        fillPaint.shader = LinearGradient(
            0f, 342f, 0f, 428f,
            intArrayOf(Color.argb(218, 12, 6, 20), Color.argb(244, 5, 3, 10)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 342f, LCD_W.toFloat(), 428f, fillPaint)
        fillPaint.shader = null

        // Double theatrical 24K gold trim rules along both widescreen letterbox edges
        strokePaint.strokeWidth = 2.6f
        strokePaint.shader = LinearGradient(
            18f, 87f, LCD_W - 18f, 87f,
            intArrayOf(
                Color.argb(60, 255, 206, 72),
                Color.argb(goldAlpha, 255, 232, 126),
                Color.argb(250, 255, 250, 206),
                Color.argb(goldAlpha, 255, 232, 126),
                Color.argb(60, 255, 206, 72)
            ),
            floatArrayOf(0f, 0.22f, 0.5f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawLine(14f, 87f, LCD_W - 14f, 87f, strokePaint)
        canvas.drawLine(14f, 343f, LCD_W - 14f, 343f, strokePaint)
        strokePaint.shader = null

        strokePaint.strokeWidth = 1.2f
        strokePaint.color = Color.argb(120, 255, 214, 96)
        canvas.drawLine(24f, 82f, LCD_W - 24f, 82f, strokePaint)
        canvas.drawLine(24f, 427f, LCD_W - 24f, 427f, strokePaint)

        // Subtle theatrical side vignette columns & golden framing hairlines
        strokePaint.color = Color.argb(if (actStage >= 3) 145 else 90, 255, 218, 110)
        canvas.drawLine(14f, 87f, 14f, 343f, strokePaint)
        canvas.drawLine(LCD_W - 14f, 87f, LCD_W - 14f, 343f, strokePaint)
    }

    /**
     * Dramatic calligraphic Japanese narrative subtitle (`第一章` -> `第二章` -> `最終章`)
     * glowing cleanly inside the lower widescreen letterbox (y = 346..388, strictly above SP meter y = 390..428!).
     */
    private fun drawStoryClimaxNarrativeSubtitle(caption: String, actStage: Int, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val pulse = 0.5f + 0.5f * sin(timeSec * 10f)

        // Warm golden spotlight glow behind chapter subtitle
        fillPaint.shader = RadialGradient(
            cx, 367f, 210f,
            intArrayOf(
                Color.argb(if (actStage >= 3) 92 else 64, 255, 196, 56),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawOval(RectF(36f, 344f, LCD_W - 36f, 390f), fillPaint)
        fillPaint.shader = null

        drawCalligraphyText(
            text = caption,
            x = cx,
            y = 376f,
            size = if (actStage >= 3) 26f else 23.5f,
            topColor = Color.rgb(255, 255, 236),
            botColor = if (actStage >= 3) Color.rgb(255, 198, 48) else Color.rgb(255, 224, 122),
            outlineColor = Color.rgb(24, 6, 12),
            maxWidth = 444f,
            useImpactFont = true
        )

        val glintR = 6.5f + 2.5f * pulse
        drawFourPointSparkle(26f, 366f, glintR, Color.argb(235, 255, 244, 186))
        drawFourPointSparkle(LCD_W - 26f, 366f, glintR, Color.argb(235, 255, 244, 186))
    }

    /**
     * Classic tense center-reel focus spotlight for `SpReachArchetype.NORMAL_LONG`.
     */
    private fun drawNormalLongFocusSpotlight(actStage: Int, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val pulse = 0.5f + 0.5f * sin(timeSec * 12f)
        fillPaint.shader = RadialGradient(
            cx, 248f, 134f,
            intArrayOf(
                Color.argb((46 + 26 * pulse).toInt(), 112, 206, 255),
                Color.argb(24, 255, 214, 108),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, 248f, 134f, fillPaint)
        fillPaint.shader = null

        // Subtle twin vertical focus rails framing the crawling center column
        strokePaint.strokeWidth = 2.0f
        strokePaint.color = Color.argb((95 + 65 * pulse).toInt(), 168, 224, 255)
        canvas.drawLine(178f, 148f, 178f, 342f, strokePaint)
        canvas.drawLine(334f, 148f, 334f, 342f, strokePaint)
        if (actStage >= 2) {
            strokePaint.strokeWidth = 1.4f
            strokePaint.color = Color.argb((75 + 55 * pulse).toInt(), 255, 216, 98)
            canvas.drawLine(172f, 156f, 172f, 334f, strokePaint)
            canvas.drawLine(340f, 156f, 340f, 334f, strokePaint)
        }
    }

    private fun drawSpNarrativeCaptionBanner(
        caption: String,
        top: Float,
        bot: Float,
        accentCol: Int,
        useCalligraphy: Boolean
    ) {
        val cx = LCD_W * 0.5f
        scratchRect.set(24f, top, LCD_W - 24f, bot)
        fillPaint.shader = LinearGradient(
            24f, top, LCD_W - 24f, top,
            intArrayOf(
                Color.argb(56, 8, 6, 20),
                Color.argb(232, 12, 8, 26),
                Color.argb(232, 12, 8, 26),
                Color.argb(56, 8, 6, 20)
            ),
            floatArrayOf(0f, 0.12f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 9f, 9f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 1.6f
        strokePaint.color = Color.argb(200, Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol))
        canvas.drawLine(40f, top + 1f, LCD_W - 40f, top + 1f, strokePaint)
        canvas.drawLine(40f, bot - 1f, LCD_W - 40f, bot - 1f, strokePaint)

        drawCalligraphyText(
            text = caption,
            x = cx,
            y = bot - 9.5f,
            size = 20f,
            topColor = Color.rgb(255, 254, 232),
            botColor = accentCol,
            outlineColor = Color.rgb(16, 6, 18),
            maxWidth = 432f,
            useImpactFont = useCalligraphy
        )
    }

    /**
     * Heart-stopping SpinPhase.NEAR_MISS_REVEAL (±1コマ惜しいハズレ):
     * - Moody shadow spotlight reticle framing the agonizingly close center reel (7-6-7 / 7-8-7)
     * - Understated tense calligraphy at y ≈ 368 (`…あと1コマ!!`) + smaller subtitle (`まだ終わらない…!?`)
     *   strictly above the reserve tray (y = 435..489)!
     */
    private fun drawNearMissRevealOverlay(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val pulse = 0.5f + 0.5f * sin(timeSec * 10f)

        // 1. Moody shadow spotlight frame highlighting the center reel sitting ±1 slot off
        val frameL = 178f
        val frameR = 334f
        val frameT = 146f
        val frameB = 344f
        scratchRect.set(frameL, frameT, frameR, frameB)
        strokePaint.strokeWidth = 5.5f
        strokePaint.color = Color.argb((42 + 46 * pulse).toInt(), 255, 42, 74)
        canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

        strokePaint.strokeWidth = 2.0f
        strokePaint.color = Color.argb((125 + 85 * pulse).toInt(), 218, 226, 246)
        canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

        // Subtle ±1 slot nudge indicators above & below the center reel hinting how close it landed
        val targetD = state.reelDigits.first
        val centerD = state.reelDigits.second
        val isOneBelow = ((centerD % 9) + 1) == targetD
        val arrowAlpha = (145 + 95 * pulse).toInt().coerceIn(0, 255)
        fillPaint.shader = null
        fillPaint.color = Color.argb(arrowAlpha, 255, 118, 134)
        if (isOneBelow) {
            // One slot short — subtle upward nudge chevron at top of center frame
            scratchPath.reset()
            scratchPath.moveTo(cx, frameT - 10f)
            scratchPath.lineTo(cx - 10f, frameT + 2f)
            scratchPath.lineTo(cx + 10f, frameT + 2f)
            scratchPath.close()
            canvas.drawPath(scratchPath, fillPaint)
        } else {
            // One slot past — subtle downward nudge chevron at bottom of center frame
            scratchPath.reset()
            scratchPath.moveTo(cx, frameB + 10f)
            scratchPath.lineTo(cx - 10f, frameB - 2f)
            scratchPath.lineTo(cx + 10f, frameB - 2f)
            scratchPath.close()
            canvas.drawPath(scratchPath, fillPaint)
        }

        // 2. Understated dark misty ribbon for tense near-miss calligraphy (y = 342..422, above y = 435 reserve tray)
        fillPaint.shader = LinearGradient(
            24f, 382f, LCD_W - 24f, 382f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(195, 6, 4, 14),
                Color.argb(210, 6, 4, 14),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.16f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(24f, 340f, LCD_W - 24f, 422f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 1.4f
        strokePaint.color = Color.argb((95 + 65 * pulse).toInt(), 220, 178, 186)
        canvas.drawLine(64f, 342f, LCD_W - 64f, 342f, strokePaint)
        canvas.drawLine(64f, 420f, LCD_W - 64f, 420f, strokePaint)

        // Understated tense calligraphy at y ≈ 368: "…あと1コマ!!"
        drawCalligraphyText(
            text = "…あと1コマ!!",
            x = cx,
            y = 374f,
            size = 31f,
            topColor = Color.rgb(244, 246, 255),
            botColor = Color.rgb(255, 166, 176),
            outlineColor = Color.rgb(16, 4, 14),
            maxWidth = 396f
        )

        // Smaller breathless anticipation subtitle: "まだ終わらない…!?"
        val subAlpha = (180 + 75 * pulse).toInt().coerceIn(160, 255)
        drawCalligraphyText(
            text = "まだ終わらない…!?",
            x = cx,
            y = 408f,
            size = 20f,
            topColor = Color.argb(subAlpha, 232, 240, 255),
            botColor = Color.argb(subAlpha, 255, 214, 128),
            outlineColor = Color.argb(subAlpha, 12, 8, 22),
            maxWidth = 376f,
            useImpactFont = false
        )
    }

    /**
     * Shattering-glass explosion & flying crystalline shards for Revival GIMMICK_CRASH (`isRevivalReveal == true`).
     */
    private fun drawRevivalGlassExplosion(phaseElapsed: Float, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val cy = 224f
        val fade = (1f - (phaseElapsed / 1.45f)).coerceIn(0f, 1f)
        if (fade <= 0.02f) return

        // Crisp radiating shattering-glass fracture web across the screen
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (k in 0 until 16) {
            val a = (k * 22.5 + 8.0) * PI / 180.0
            val rMid = 64f + (k % 3) * 34f
            val rEnd = 295f + (k % 2) * 55f
            scratchPath.reset()
            scratchPath.moveTo(cx, cy)
            scratchPath.lineTo(cx + (cos(a) * rMid).toFloat(), cy + (sin(a) * rMid).toFloat())
            scratchPath.lineTo(cx + (cos(a + 0.14) * rEnd).toFloat(), cy + (sin(a + 0.14) * rEnd).toFloat())
            strokePaint.strokeWidth = if (k % 2 == 0) 3.4f * fade + 1.0f else 2.0f * fade + 0.6f
            strokePaint.color = if (k % 3 == 0) {
                Color.argb((225 * fade).toInt(), 255, 234, 148)
            } else {
                Color.argb((235 * fade).toInt(), 238, 250, 255)
            }
            canvas.drawPath(scratchPath, strokePaint)
        }

        // Flying spinning triangular crystalline glass shards exploding outward
        val burstProgress = (phaseElapsed / 1.35f).coerceIn(0f, 1f)
        for (s in 0 until 18) {
            val a = (s * 20.0 + 11.0) * PI / 180.0
            val dist = 48f + burstProgress * (175f + (s % 4) * 48f)
            val sx = cx + (cos(a) * dist).toFloat()
            val sy = cy + (sin(a) * dist * 0.85f).toFloat()
            if (sx < -20f || sx > LCD_W + 20f || sy < 40f || sy > 430f) continue
            val shardR = (10f + (s % 3) * 5f) * (0.55f + 0.45f * fade)
            val rot = timeSec * (180f + (s % 5) * 60f) * (if (s % 2 == 0) 1f else -1f) + s * 37f

            canvas.save()
            canvas.translate(sx, sy)
            canvas.rotate(rot)
            scratchPath.reset()
            scratchPath.moveTo(0f, -shardR)
            scratchPath.lineTo(shardR * 0.72f, shardR * 0.55f)
            scratchPath.lineTo(-shardR * 0.62f, shardR * 0.80f)
            scratchPath.close()

            fillPaint.shader = null
            fillPaint.color = if (s % 3 == 0) {
                Color.argb((195 * fade).toInt(), 255, 226, 118)
            } else {
                Color.argb((185 * fade).toInt(), 224, 246, 255)
            }
            canvas.drawPath(scratchPath, fillPaint)
            strokePaint.strokeWidth = 1.6f
            strokePaint.color = Color.argb((235 * fade).toInt(), 255, 255, 255)
            canvas.drawPath(scratchPath, strokePaint)
            canvas.restore()
        }
    }

    /**
     * Blazing Crimson/Gold In-LCD 先バレ!! Explosion Plate (y = 36..144).
     */
    private fun drawSakiBareExplosionBanner(callout: String, flash: Float, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val f = flash.coerceIn(0f, 1f)
        val scale = 1.0f + 0.065f * f + 0.02f * sin(timeSec * 28f)
        val jitterX = if (f > 0.35f) sin(timeSec * 44f) * 3.0f * f else 0f

        canvas.save()
        canvas.translate(jitterX, 0f)
        canvas.scale(scale, scale, cx, 90f)

        // Outer crimson-gold explosion aura
        scratchRect.set(16f, 34f, LCD_W - 16f, 146f)
        fillPaint.color = Color.argb((145 + 90 * f).toInt().coerceAtMost(235), 255, 18, 52)
        canvas.drawRoundRect(scratchRect, 16f, 16f, fillPaint)

        // Main blazing crimson-obsidian plate
        scratchRect.set(20f, 38f, LCD_W - 20f, 142f)
        fillPaint.shader = RadialGradient(
            cx, 90f, 240f,
            intArrayOf(Color.argb(246, 178, 8, 34), Color.argb(248, 56, 4, 16), Color.argb(248, 22, 2, 10)),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 14f, 14f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 3.6f
        strokePaint.color = Color.rgb(255, 232, 104)
        canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

        // Top explosive callout: "⚡ 先バレ!! ⚡"
        drawCalligraphyText(
            text = "⚡ 先バレ!! ⚡",
            x = cx,
            y = 84f,
            size = 42f,
            topColor = Color.rgb(255, 255, 214),
            botColor = Color.rgb(255, 42, 76),
            outlineColor = Color.rgb(38, 0, 8),
            maxWidth = 434f
        )

        // Bottom machine-specific saki-bare callout (m.sakiBareCallout)
        drawCalligraphyText(
            text = callout,
            x = cx,
            y = 128f,
            size = 24f,
            topColor = Color.WHITE,
            botColor = Color.rgb(255, 224, 96),
            outlineColor = Color.rgb(24, 2, 8),
            maxWidth = 442f,
            useImpactFont = false
        )
        canvas.restore()
    }

    private fun drawPushClimaxHeader(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val pulse = 0.55f + 0.45f * sin(timeSec * 20f)
        scratchRect.set(24f, 26f, LCD_W - 24f, 82f)
        fillPaint.shader = LinearGradient(
            24f, 26f, LCD_W - 24f, 82f,
            intArrayOf(Color.argb(232, 34, 4, 14), Color.argb(244, 96, 8, 26), Color.argb(232, 34, 4, 14)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
        fillPaint.shader = null
        strokePaint.strokeWidth = 2.6f
        strokePaint.color = Color.argb((185 + 70 * pulse).toInt(), 255, 224, 96)
        canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)

        drawCalligraphyText(
            text = if (state.pushIsMashMode) "⚡ 限界まで連打せよ!! ⚡" else "🔥 運命の一撃!! 🔥",
            x = cx,
            y = 66f,
            size = 32f,
            topColor = Color.rgb(255, 254, 212),
            botColor = Color.rgb(255, 92, 42),
            outlineColor = Color.rgb(42, 0, 10),
            maxWidth = 434f
        )
    }

    /**
     * Iconic Real-Machine 3D-Beveled Rainbow-Metallic PUSH Console & Live Segmented Mash/Countdown Gauge
     * strictly inside y = 250..424 (zero overlap with reserve tray y = 435..489!).
     */
    private fun drawPushPromptConsole(state: GameLoopState, timeSec: Float) {
        val cx = LCD_W * 0.5f
        val isMash = state.pushIsMashMode
        val gauge = state.pushMashGauge.coerceIn(0f, 1f)
        val pulse = 0.5f + 0.5f * sin(timeSec * 24f)
        val isRainbowMax = isMash && gauge >= 0.85f
        val prismHue = (timeSec * 300f) % 360f

        // 1. Radiating crimson/rainbow light beams + pulsing aura behind the 3D PUSH console (clipped strictly above y=428)
        canvas.save()
        canvas.clipRect(0f, 240f, LCD_W.toFloat(), 430f)
        val beamCx = cx
        val beamCy = 312f
        val beamCount = 16
        for (b in 0 until beamCount) {
            val ang = (b * (360.0 / beamCount) + timeSec * 56.0) * PI / 180.0
            val halfW = if (b % 2 == 0) 0.095 else 0.055
            val beamCol = if (b % 2 == 0) {
                Color.HSVToColor(if (isRainbowMax) 138 else 96, floatArrayOf((prismHue + b * 22f) % 360f, 0.92f, 1.0f))
            } else {
                Color.argb((82 + 65 * pulse).toInt(), 255, 28, 72)
            }
            scratchPath.reset()
            scratchPath.moveTo(beamCx, beamCy)
            scratchPath.lineTo(beamCx + (cos(ang - halfW) * 290f).toFloat(), beamCy + (sin(ang - halfW) * 145f).toFloat())
            scratchPath.lineTo(beamCx + (cos(ang + halfW) * 290f).toFloat(), beamCy + (sin(ang + halfW) * 145f).toFloat())
            scratchPath.close()
            fillPaint.shader = RadialGradient(
                beamCx, beamCy, 250f,
                intArrayOf(beamCol, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(scratchPath, fillPaint)
        }
        fillPaint.shader = null
        canvas.restore()

        // 2. Beveled obsidian-crimson metallic console housing (y = 250..424)
        scratchRect.set(34f, 250f, LCD_W - 34f, 424f)
        fillPaint.shader = LinearGradient(
            34f, 250f, 34f, 424f,
            intArrayOf(Color.argb(242, 32, 6, 18), Color.argb(250, 10, 3, 12)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 20f, 20f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = 3.2f
        strokePaint.color = if (isRainbowMax) {
            Color.HSVToColor(255, floatArrayOf(prismHue, 0.85f, 1.0f))
        } else {
            Color.argb((195 + 60 * pulse).toInt(), 255, 218, 96)
        }
        canvas.drawRoundRect(scratchRect, 20f, 20f, strokePaint)

        // 3. Sculpted 3D-Beveled Crystal PUSH Button Cap (y = 260..356) with spinning prismatic vortex core emblem!
        val bounceY = 3.0f * pulse
        val capLeft = 58f
        val capRight = LCD_W - 58f
        val capTop = 260f + bounceY
        val capBot = 350f + bounceY
        val capMidY = (capTop + capBot) * 0.5f

        // 3a. 3D Extruded metallic base depth lip beneath the cap
        scratchRect.set(capLeft, capTop + 7f, capRight, capBot + 7f)
        fillPaint.shader = LinearGradient(
            capLeft, capTop + 7f, capLeft, capBot + 7f,
            intArrayOf(Color.rgb(122, 68, 8), Color.rgb(46, 12, 6)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 38f, 38f, fillPaint)
        fillPaint.shader = null

        // 3b. Domed translucent crimson-rainbow crystal cap face
        scratchRect.set(capLeft, capTop, capRight, capBot)
        fillPaint.shader = if (isRainbowMax) {
            LinearGradient(
                capLeft, capTop, capRight, capBot,
                intArrayOf(
                    Color.HSVToColor(floatArrayOf(prismHue, 0.85f, 1.0f)),
                    Color.HSVToColor(floatArrayOf((prismHue + 110f) % 360f, 0.90f, 1.0f)),
                    Color.HSVToColor(floatArrayOf((prismHue + 220f) % 360f, 0.90f, 1.0f))
                ),
                null,
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                cx, capTop, cx, capBot,
                intArrayOf(Color.rgb(255, 118, 138), Color.rgb(236, 18, 56), Color.rgb(138, 4, 28)),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(scratchRect, 38f, 38f, fillPaint)
        fillPaint.shader = null

        // 3c. Spinning prismatic vortex core emblem embedded inside the cap behind "P U S H"
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(scratchRect, 38f, 38f, Path.Direction.CW)
        canvas.clipPath(scratchPath)

        val vortexR = 40f
        strokePaint.strokeCap = Paint.Cap.ROUND
        for (ring in 0..1) {
            val rr = vortexR - ring * 13f
            val baseDeg = timeSec * (if (ring == 0) 210f else -280f)
            for (seg in 0..3) {
                val segHue = (prismHue + seg * 90f + ring * 45f) % 360f
                strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = 3.2f
                strokePaint.color = Color.HSVToColor(200, floatArrayOf(segHue, 0.88f, 1.0f))
                canvas.drawArc(
                    RectF(cx - rr, capMidY - rr, cx + rr, capMidY + rr),
                    baseDeg + seg * 90f,
                    56f,
                    false,
                    strokePaint
                )
            }
        }
        // Spinning inner 6-point prism star core
        val starPath = Path()
        for (k in 0..11) {
            val a = (k * 30.0 + timeSec * 150.0) * PI / 180.0
            val sr = if (k % 2 == 0) 22f else 9f
            val sx = cx + (cos(a) * sr).toFloat()
            val sy = capMidY + (sin(a) * sr).toFloat()
            if (k == 0) starPath.moveTo(sx, sy) else starPath.lineTo(sx, sy)
        }
        starPath.close()
        fillPaint.color = Color.argb(120, 255, 252, 224)
        canvas.drawPath(starPath, fillPaint)

        // Curved upper crystal glass specular sheen
        fillPaint.shader = LinearGradient(
            cx, capTop + 4f, cx, capTop + 34f,
            intArrayOf(Color.argb(180, 255, 255, 255), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(RectF(capLeft + 18f, capTop + 5f, capRight - 18f, capTop + 34f), 18f, 18f, fillPaint)
        fillPaint.shader = null
        canvas.restore()

        // 3d. Machined 24K gold & rainbow beveled outer ring around the crystal cap
        strokePaint.strokeWidth = 5.0f
        strokePaint.shader = LinearGradient(
            capLeft, capTop, capRight, capBot,
            intArrayOf(
                Color.rgb(255, 254, 218),
                Color.HSVToColor(floatArrayOf(prismHue, 0.65f, 1.0f)),
                Color.rgb(255, 206, 62),
                Color.HSVToColor(floatArrayOf((prismHue + 160f) % 360f, 0.65f, 1.0f)),
                Color.rgb(255, 236, 146)
            ),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 38f, 38f, strokePaint)
        strokePaint.shader = null

        // 3e. Oversized 3D beveled rainbow-metallic "P U S H" typography + mode tag
        val capScale = 1.0f + 0.048f * pulse
        canvas.save()
        canvas.scale(capScale, capScale, cx, capMidY)
        val pushTitle = "P U S H"
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = displayItalicTypeface
        textPaint.textSize = fitTextSize(pushTitle, 52f, 310f, strokeFactor = 0.24f)
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND
        val textY = capMidY + 13f

        // 3D extruded shadow + dark contour
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = 14f
        textPaint.shader = null
        textPaint.color = Color.rgb(34, 0, 12)
        canvas.drawText(pushTitle, cx + 3f, textY + 4f, textPaint)
        canvas.drawText(pushTitle, cx, textY, textPaint)

        // Metallic rainbow-chrome bevel rim
        textPaint.strokeWidth = 6.5f
        textPaint.shader = LinearGradient(
            cx - 120f, textY - 40f, cx + 120f, textY + 10f,
            intArrayOf(
                Color.rgb(255, 255, 238),
                Color.HSVToColor(floatArrayOf(prismHue, 0.75f, 1.0f)),
                Color.HSVToColor(floatArrayOf((prismHue + 120f) % 360f, 0.75f, 1.0f)),
                Color.rgb(255, 236, 148)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawText(pushTitle, cx, textY, textPaint)

        // Multi-stop rainbow-metallic core fill
        textPaint.style = Paint.Style.FILL
        textPaint.shader = LinearGradient(
            cx - 110f, textY - 36f, cx + 110f, textY + 8f,
            intArrayOf(
                Color.rgb(255, 255, 244),
                Color.HSVToColor(floatArrayOf((prismHue + 40f) % 360f, 0.60f, 1.0f)),
                Color.rgb(255, 218, 86),
                Color.HSVToColor(floatArrayOf((prismHue + 200f) % 360f, 0.65f, 1.0f)),
                Color.rgb(255, 248, 212)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawText(pushTitle, cx, textY, textPaint)
        textPaint.shader = null

        // Crisp compact mode sub-label right under P U S H inside the cap
        drawCalligraphyText(
            text = if (isMash) "⚡ 連打チャージ!! ⚡" else "🔥 運命の一撃!! 🔥",
            x = cx,
            y = capBot - 8f,
            size = 16.5f,
            topColor = Color.rgb(255, 255, 224),
            botColor = Color.rgb(255, 214, 76),
            outlineColor = Color.rgb(42, 0, 12),
            maxWidth = 280f,
            useImpactFont = false
        )
        canvas.restore()

        // 4. Lower Live Mash Segmented Gauge ([████░░]) OR One-Shot Countdown Bar (y = 372..410)
        val barLeft = 56f
        val barRight = LCD_W - 56f
        val barTop = 372f
        val barBot = 408f
        scratchRect.set(barLeft, barTop, barRight, barBot)
        fillPaint.color = Color.argb(235, 8, 6, 18)
        canvas.drawRoundRect(scratchRect, 10f, 10f, fillPaint)

        if (isMash) {
            val segments = 12
            val innerPad = 6f
            val gap = 4.5f
            val availW = (barRight - barLeft) - innerPad * 2f - gap * (segments - 1)
            val segW = availW / segments
            val filledFloat = gauge * segments
            val segColor = when {
                gauge >= 0.85f -> Color.HSVToColor(floatArrayOf((timeSec * 360f) % 360f, 0.94f, 1.0f))
                gauge >= 0.55f -> Color.rgb(255, 34, 68)
                gauge >= 0.25f -> Color.rgb(46, 238, 132)
                else -> Color.rgb(54, 198, 255)
            }
            for (s in 0 until segments) {
                val sx0 = barLeft + innerPad + s * (segW + gap)
                val sx1 = sx0 + segW
                val segRect = RectF(sx0, barTop + 5f, sx1, barBot - 5f)
                val lit = (filledFloat - s).coerceIn(0f, 1f)
                if (lit > 0.04f) {
                    val col = if (gauge >= 0.85f) {
                        Color.HSVToColor(floatArrayOf((timeSec * 360f + s * 28f) % 360f, 0.92f, 1.0f))
                    } else {
                        segColor
                    }
                    fillPaint.color = Color.argb((85 + 170 * lit).toInt(), Color.red(col), Color.green(col), Color.blue(col))
                    canvas.drawRoundRect(segRect, 4f, 4f, fillPaint)
                    fillPaint.color = Color.argb((125 * lit).toInt(), 255, 255, 255)
                    canvas.drawRoundRect(RectF(sx0 + 2f, barTop + 6.5f, sx1 - 2f, barTop + 13f), 3f, 3f, fillPaint)
                } else {
                    fillPaint.color = Color.argb(150, 32, 34, 54)
                    canvas.drawRoundRect(segRect, 4f, 4f, fillPaint)
                }
            }
        } else {
            val ratio = state.pushCountdown.coerceIn(0f, 1f)
            val fillW = ((barRight - barLeft) - 8f) * ratio
            if (fillW > 2f) {
                val fillRect = RectF(barLeft + 4f, barTop + 4f, barLeft + 4f + fillW, barBot - 4f)
                fillPaint.shader = LinearGradient(
                    barLeft, barTop, barRight, barTop,
                    intArrayOf(Color.rgb(255, 36, 72), Color.rgb(255, 168, 24), Color.rgb(255, 244, 134)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(fillRect, 7f, 7f, fillPaint)
                fillPaint.shader = null
            }
            drawCalligraphyText(
                text = "PUSH ボタンを押せ!!",
                x = cx,
                y = 398f,
                size = 19f,
                topColor = Color.WHITE,
                botColor = Color.rgb(255, 242, 188),
                outlineColor = Color.rgb(36, 2, 10),
                maxWidth = 360f,
                useImpactFont = false
            )
        }

        strokePaint.strokeWidth = 2.4f
        strokePaint.color = Color.rgb(255, 232, 128)
        canvas.drawRoundRect(scratchRect, 10f, 10f, strokePaint)
    }

    /**
     * Authentic Real-Machine In-LCD Hazard Overlay ("⚠ 左打ちに戻してください!!"):
     * Black-and-amber diagonal animated caution-stripe frame across the upper-middle of the 3D LCD
     * with thick reggaeTypeface warning headline + animated leftward-chasing "◀◀◀ 左打ち ◀◀◀" chevrons.
     */
    private fun drawLeftShootWarningOverlay(timeSec: Float) {
        val cx = LCD_W * 0.5f
        val pulse = 0.5f + 0.5f * sin(timeSec * 16f)

        // 0. Dark translucent dimming scrim across upper/mid LCD (strictly above y=435..489 reserve tray!)
        //    Cleanly subdues idle 7 7 7 reels behind the caution banner so zero bright reel stubs poke out.
        fillPaint.shader = null
        fillPaint.color = Color.argb(175, 8, 2, 10)
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), 428f, fillPaint)

        // 1. Subtle perimeter crimson alarm vignette framing the whole LCD
        fillPaint.shader = RadialGradient(
            cx, LCD_H * 0.5f, 360f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((64 + 48 * pulse).toInt(), 255, 16, 48)),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, LCD_W.toFloat(), LCD_H.toFloat(), fillPaint)
        fillPaint.shader = null

        val boxLeft = 18f
        val boxTop = 144f
        val boxRight = LCD_W - 18f
        val boxBot = 308f
        val boxH = boxBot - boxTop

        // 2. Heavy outer shadow behind hazard banner
        scratchRect.set(boxLeft - 4f, boxTop - 2f, boxRight + 4f, boxBot + 6f)
        fillPaint.color = Color.argb(195, 0, 0, 0)
        canvas.drawRoundRect(scratchRect, 16f, 16f, fillPaint)

        // 3. Animated black-and-amber 45° diagonal caution-stripe outer frame
        scratchRect.set(boxLeft, boxTop, boxRight, boxBot)
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(scratchRect, 14f, 14f, Path.Direction.CW)
        canvas.clipPath(scratchPath)

        fillPaint.color = Color.rgb(16, 16, 22)
        canvas.drawRect(scratchRect, fillPaint)

        val stripeW = 22f
        val period = stripeW * 2f
        val scroll = (timeSec * 88f) % period
        fillPaint.color = Color.rgb(255, 200, 20)
        var sx = boxLeft - boxH - period - scroll
        while (sx < boxRight + boxH + period) {
            scratchPath.reset()
            scratchPath.moveTo(sx, boxBot)
            scratchPath.lineTo(sx + stripeW, boxBot)
            scratchPath.lineTo(sx + stripeW + boxH, boxTop)
            scratchPath.lineTo(sx + boxH, boxTop)
            scratchPath.close()
            canvas.drawPath(scratchPath, fillPaint)
            sx += period
        }

        // Subtle crimson warning flash wash across top/bottom edges of caution frame
        fillPaint.shader = LinearGradient(
            cx, boxTop, cx, boxBot,
            intArrayOf(
                Color.argb((78 * (0.55f + 0.45f * pulse)).toInt(), 255, 20, 52),
                Color.TRANSPARENT,
                Color.argb((78 * (0.55f + 0.45f * pulse)).toInt(), 255, 20, 52)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(scratchRect, fillPaint)
        fillPaint.shader = null
        canvas.restore()

        strokePaint.strokeWidth = 3.8f
        strokePaint.color = if (pulse > 0.5f) Color.rgb(255, 36, 72) else Color.rgb(255, 226, 92)
        canvas.drawRoundRect(scratchRect, 14f, 14f, strokePaint)

        // 4. Inner deep crimson-obsidian warning plate inset inside the caution stripes
        scratchRect.set(boxLeft + 14f, boxTop + 14f, boxRight - 14f, boxBot - 14f)
        fillPaint.shader = LinearGradient(
            cx, boxTop + 14f, cx, boxBot - 14f,
            intArrayOf(Color.argb(246, 46, 4, 12), Color.argb(252, 20, 2, 7), Color.argb(246, 46, 4, 12)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 10f, 10f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 2.4f
        strokePaint.color = Color.argb((190 + 65 * pulse).toInt(), 255, 224, 92)
        canvas.drawRoundRect(scratchRect, 10f, 10f, strokePaint)

        // 5. Thick reggaeTypeface headline: "⚠ 左打ちに戻してください!!"
        val titleScale = 1.0f + 0.025f * sin(timeSec * 18f)
        canvas.save()
        canvas.scale(titleScale, titleScale, cx, 200f)
        drawCalligraphyText(
            text = "⚠ 左打ちに戻してください!!",
            x = cx,
            y = 210f,
            size = 34f,
            topColor = Color.rgb(255, 252, 212),
            botColor = Color.rgb(255, 192, 36),
            outlineColor = Color.rgb(54, 0, 10),
            maxWidth = 424f
        )
        canvas.restore()

        // Glowing hairline separator
        strokePaint.strokeWidth = 1.8f
        strokePaint.color = Color.argb(180, 255, 196, 62)
        canvas.drawLine(58f, 227f, LCD_W - 58f, 227f, strokePaint)

        // 6. Pulsing leftward directional strip: "◀◀◀ 左打ち ◀◀◀"
        scratchRect.set(54f, 236f, LCD_W - 54f, 284f)
        fillPaint.color = Color.argb(215, 58, 10, 14)
        canvas.drawRoundRect(scratchRect, 10f, 10f, fillPaint)
        strokePaint.strokeWidth = 1.8f
        strokePaint.color = Color.argb(215, 255, 212, 68)
        canvas.drawRoundRect(scratchRect, 10f, 10f, strokePaint)

        drawCalligraphyText(
            text = "左打ち",
            x = cx,
            y = 272f,
            size = 33f,
            topColor = Color.rgb(255, 255, 216),
            botColor = Color.rgb(255, 194, 28),
            outlineColor = Color.rgb(42, 4, 4),
            maxWidth = 140f,
            useImpactFont = true
        )

        // Animated right-to-left chasing golden "◀◀◀" chevrons on both sides
        val shiftLeft = -((timeSec * 34f) % 12f)
        val chevronOffsets = listOf(-142f, -114f, -86f, 86f, 114f, 142f)
        chevronOffsets.forEachIndexed { idx, dx ->
            val chaseIdx = (5 - idx)
            val wave = 0.40f + 0.60f * (0.5f + 0.5f * sin(timeSec * 15f - chaseIdx * 0.95f))
            val alpha = (115 + 140 * wave).toInt().coerceIn(115, 255)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = displayTypeface
            textPaint.textSize = 27f
            textPaint.shader = null
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = 5.0f
            textPaint.color = Color.argb(alpha, 56, 6, 4)
            canvas.drawText("◀", cx + dx + shiftLeft * 0.55f, 271f, textPaint)
            textPaint.style = Paint.Style.FILL
            textPaint.color = Color.argb(alpha, 255, (196 + 56 * wave).toInt().coerceAtMost(255), (36 + 140 * wave).toInt().coerceAtMost(255))
            canvas.drawText("◀", cx + dx + shiftLeft * 0.55f, 271f, textPaint)
        }
    }

    /**
     * Pulsing In-LCD Arrow-Beveled Right-Shoot Guide Strip pointing directly toward the Right-Shooting Highway:
     * - Bonus: "▶▶ 右打ち!! ▶▶" (or "▶ 羽根狙い!! ▶" on Hanemono)
     * - RUSH_ST: "▶▶ 右打ち継続!! ▶▶" (or "▶ 羽根狙い継続!! ▶" on Hanemono)
     */
    private fun drawRightShootGuideStrip(
        timeSec: Float,
        isHanemono: Boolean,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        isRushContinue: Boolean
    ) {
        val pulse = 0.5f + 0.5f * sin(timeSec * 16f)
        val midY = (top + bottom) * 0.5f
        val arrowTip = 16f

        // Right-pointing metallic arrow-bevel plate
        scratchPath.reset()
        scratchPath.moveTo(left + 10f, top)
        scratchPath.lineTo(right - arrowTip, top)
        scratchPath.lineTo(right, midY)
        scratchPath.lineTo(right - arrowTip, bottom)
        scratchPath.lineTo(left + 10f, bottom)
        scratchPath.quadTo(left, bottom, left, bottom - 10f)
        scratchPath.lineTo(left, top + 10f)
        scratchPath.quadTo(left, top, left + 10f, top)
        scratchPath.close()

        fillPaint.shader = LinearGradient(
            left, top, right, bottom,
            if (isHanemono) {
                intArrayOf(Color.argb(236, 8, 92, 56), Color.argb(246, 22, 152, 86), Color.argb(242, 206, 148, 22))
            } else {
                intArrayOf(Color.argb(238, 126, 8, 28), Color.argb(248, 212, 24, 58), Color.argb(244, 226, 128, 16))
            },
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(scratchPath, fillPaint)
        fillPaint.shader = null

        // Sliding rightward golden light-wave sheen inside the strip
        canvas.save()
        canvas.clipPath(scratchPath)
        val stripW = right - left
        val sheenX = left + (((timeSec * 240f) % (stripW + 120f)) - 60f)
        fillPaint.shader = LinearGradient(
            sheenX - 42f, top, sheenX + 42f, bottom,
            intArrayOf(Color.TRANSPARENT, Color.argb(145, 255, 248, 178), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(left, top, right, bottom, fillPaint)
        fillPaint.shader = null
        canvas.restore()

        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = 3.2f
        strokePaint.color = Color.argb((200 + 55 * pulse).toInt(), 255, 234, 96)
        canvas.drawPath(scratchPath, strokePaint)

        val shiftRight = ((timeSec * 46f) % 14f) - 7f
        val label = when {
            isHanemono && isRushContinue -> "▶ 羽根狙い継続!! ▶"
            isHanemono -> "▶ 羽根狙い!! ▶"
            isRushContinue -> "▶▶ 右打ち継続!! ▶▶"
            else -> "▶▶ 右打ち!! ▶▶"
        }
        drawCalligraphyText(
            text = label,
            x = (left + right - arrowTip * 0.4f) * 0.5f + shiftRight * 0.45f,
            y = midY + 11f,
            size = if (isRushContinue) 29f else 31f,
            topColor = Color.rgb(255, 255, 212),
            botColor = Color.rgb(255, 194, 34),
            outlineColor = Color.rgb(58, 6, 0),
            maxWidth = (right - left) - 34f
        )
    }

    private fun rushAccentColor(machineId: MachineId): Int = when (machineId) {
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
        MachineId.PRISM_AURORA -> Color.rgb(255, 64, 200)
        MachineId.ABYSSAL_TIDE -> Color.rgb(0, 229, 184)
        MachineId.SOLAR_EMPEROR -> Color.rgb(255, 201, 54)
        MachineId.CYBER_KRUUN -> Color.rgb(152, 255, 36)
        MachineId.COSMIC_LEVIATHAN -> Color.rgb(36, 236, 255)
        MachineId.MIDNIGHT_JAZZ_CASINO -> Color.rgb(255, 214, 96)
        MachineId.CHRONOS_OVERDRIVE -> Color.rgb(40, 245, 184)
        MachineId.GOLD_TOWER_DESTINY -> Color.rgb(255, 208, 70)
        MachineId.ONIGAKARI_2 -> Color.rgb(224, 52, 255)
    }

    private fun drawFourPointSparkle(cx: Float, cy: Float, radius: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = (radius * 0.22f).coerceIn(1.4f, 3.4f)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, strokePaint)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, strokePaint)
        val diag = radius * 0.45f
        strokePaint.strokeWidth = (radius * 0.14f).coerceIn(1.0f, 2.2f)
        canvas.drawLine(cx - diag, cy - diag, cx + diag, cy + diag, strokePaint)
        canvas.drawLine(cx - diag, cy + diag, cx + diag, cy - diag, strokePaint)
        fillPaint.shader = null
        fillPaint.color = color
        canvas.drawCircle(cx, cy, (radius * 0.22f).coerceAtLeast(1.8f), fillPaint)
    }

    private fun formatBalls(amount: Int): String = String.format(Locale.US, "%,d", amount)

    private fun drawSingleCutInCallout(
        state: GameLoopState,
        callout: String,
        timeSec: Float,
        compactUnderBar: Boolean = false
    ) {
        val cx = LCD_W * 0.5f
        val yBandCenter = if (compactUnderBar) 368f else 362f
        val bandTopOff = if (compactUnderBar) 18f else 32f
        val bandBotOff = if (compactUnderBar) 18f else 26f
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
            MachineId.PRISM_AURORA -> CalloutStyle(
                Color.rgb(255, 248, 255),
                Color.rgb(255, 64, 200),
                Color.rgb(34, 8, 56),
                Color.rgb(54, 245, 255)
            )
            MachineId.ABYSSAL_TIDE -> CalloutStyle(
                Color.rgb(230, 255, 248),
                Color.rgb(0, 229, 184),
                Color.rgb(6, 22, 42),
                Color.rgb(255, 140, 36)
            )
            MachineId.SOLAR_EMPEROR -> CalloutStyle(
                Color.rgb(255, 254, 224),
                Color.rgb(255, 186, 36),
                Color.rgb(54, 8, 6),
                Color.rgb(255, 72, 38)
            )
            MachineId.CYBER_KRUUN -> CalloutStyle(
                Color.rgb(238, 255, 214),
                Color.rgb(152, 255, 36),
                Color.rgb(12, 20, 26),
                Color.rgb(255, 42, 174)
            )
            MachineId.COSMIC_LEVIATHAN -> CalloutStyle(
                Color.rgb(236, 252, 255),
                Color.rgb(36, 236, 255),
                Color.rgb(10, 20, 62),
                Color.rgb(212, 228, 255)
            )
            MachineId.MIDNIGHT_JAZZ_CASINO -> CalloutStyle(
                Color.rgb(255, 252, 218),
                Color.rgb(255, 198, 72),
                Color.rgb(48, 6, 16),
                Color.rgb(242, 46, 78)
            )
            MachineId.CHRONOS_OVERDRIVE -> CalloutStyle(
                Color.rgb(236, 255, 248),
                Color.rgb(40, 245, 184),
                Color.rgb(8, 34, 30),
                Color.rgb(255, 210, 74)
            )
            MachineId.GOLD_TOWER_DESTINY -> CalloutStyle(
                Color.rgb(255, 254, 222),
                Color.rgb(255, 208, 70),
                Color.rgb(46, 8, 14),
                Color.rgb(255, 56, 96)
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
        canvas.drawRect(24f, yBandCenter - bandTopOff, LCD_W - 24f, yBandCenter + bandBotOff, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = if (compactUnderBar) 1.8f else 2.2f
        strokePaint.color = Color.argb(210, Color.red(ribbonAccent), Color.green(ribbonAccent), Color.blue(ribbonAccent))
        canvas.drawLine(46f, yBandCenter - bandTopOff + 1.5f, LCD_W - 46f, yBandCenter - bandTopOff + 1.5f, strokePaint)
        canvas.drawLine(46f, yBandCenter + bandBotOff - 1.5f, LCD_W - 46f, yBandCenter + bandBotOff - 1.5f, strokePaint)

        drawCalligraphyText(
            text = callout,
            x = cx + jitterX,
            y = if (compactUnderBar) yBandCenter + 9.5f else yBandCenter + 12f,
            size = if (compactUnderBar) 28f else 44f,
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

        val isFeverChase = state.phase == SpinPhase.ZENKAITEN_FREEZE ||
            state.phase == SpinPhase.BONUS_UPGRADE ||
            state.phase == SpinPhase.BONUS_PAYOUT ||
            state.phase == SpinPhase.RUSH_ST
        val isRainbowChase = isFeverChase && (
            state.rainbowStrobe || state.phase == SpinPhase.RUSH_ST || state.phase == SpinPhase.ZENKAITEN_FREEZE
        )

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
                MachineId.PRISM_AURORA -> Color.argb(200, 255, 92, 220)
                MachineId.ABYSSAL_TIDE -> Color.argb(200, 0, 229, 184)
                MachineId.SOLAR_EMPEROR -> Color.argb(205, 255, 206, 62)
                MachineId.CYBER_KRUUN -> Color.argb(205, 152, 255, 38)
                MachineId.COSMIC_LEVIATHAN -> Color.argb(205, 56, 238, 255)
                MachineId.MIDNIGHT_JAZZ_CASINO -> Color.argb(205, 255, 214, 96)
                MachineId.CHRONOS_OVERDRIVE -> Color.argb(205, 40, 245, 184)
                MachineId.GOLD_TOWER_DESTINY -> Color.argb(205, 255, 208, 70)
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

        // Kinetic micro-jitter on blazing RED and GOLD_ONI orbs
        val jitterAmp = when (grade) {
            ReserveGrade.GOLD_ONI -> 1.65f
            ReserveGrade.RED -> 1.15f
            else -> 0f
        }
        val ox = cx + if (jitterAmp > 0f) sin(timeSec * 41f + slot * 2.1f) * jitterAmp else 0f
        val oy = cy + if (jitterAmp > 0f) cos(timeSec * 37f + slot * 1.7f) * jitterAmp else 0f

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

        // 1. Soft luminous outer aura illuminating the tray (with rainbow prism halo on GOLD_ONI)
        val haloR = r * if (grade == ReserveGrade.RED || grade == ReserveGrade.GOLD_ONI) 2.25f else 1.82f
        if (grade == ReserveGrade.GOLD_ONI) {
            val h0 = (timeSec * 260f + slot * 45f) % 360f
            fillPaint.shader = RadialGradient(
                ox, oy, haloR,
                intArrayOf(
                    Color.argb(235, 255, 252, 214),
                    Color.HSVToColor(180, floatArrayOf(h0, 0.88f, 1.0f)),
                    Color.HSVToColor(95, floatArrayOf((h0 + 130f) % 360f, 0.92f, 1.0f)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.18f, 0.48f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            fillPaint.shader = RadialGradient(
                ox, oy, haloR,
                intArrayOf(haloCol, Color.TRANSPARENT),
                floatArrayOf(0.28f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(ox, oy, haloR, fillPaint)
        fillPaint.shader = null

        // 2. Grade-specific animated radiant effects & orbiting plasma ring behind/around the orb
        if (grade == ReserveGrade.RED || grade == ReserveGrade.GOLD_ONI) {
            val orbitDeg = timeSec * (if (grade == ReserveGrade.GOLD_ONI) 195f else 145f) + slot * 55f
            canvas.save()
            canvas.translate(ox, oy)
            canvas.rotate(orbitDeg)
            val orbitRx = r + 6.5f
            val orbitRy = (r + 6.5f) * 0.48f
            strokePaint.strokeCap = Paint.Cap.ROUND
            strokePaint.strokeWidth = 2.4f
            strokePaint.color = if (grade == ReserveGrade.GOLD_ONI) {
                Color.HSVToColor(235, floatArrayOf((timeSec * 300f + slot * 60f) % 360f, 0.88f, 1.0f))
            } else {
                Color.argb(225, 255, 168, 72)
            }
            canvas.drawOval(RectF(-orbitRx, -orbitRy, orbitRx, orbitRy), strokePaint)
            // Orbiting plasma bead
            fillPaint.color = Color.argb(245, 255, 255, 232)
            canvas.drawCircle(orbitRx, 0f, 2.3f, fillPaint)
            canvas.restore()
        }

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
                    ox + (cos(ang) * innerR).toFloat(),
                    oy + (sin(ang) * innerR).toFloat(),
                    ox + (cos(ang) * outerR).toFloat(),
                    oy + (sin(ang) * outerR).toFloat(),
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
                    ox + (cos(ang) * (r * 0.90f)).toFloat(),
                    oy + (sin(ang) * (r * 0.90f)).toFloat(),
                    ox + (cos(ang) * outerR).toFloat(),
                    oy + (sin(ang) * outerR).toFloat(),
                    strokePaint
                )
            }
        }

        // 3. 3D glossy spherical jewel body
        fillPaint.shader = RadialGradient(
            ox - r * 0.32f, oy - r * 0.34f, r * 1.38f,
            intArrayOf(specCol, midCol, deepCol),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(ox, oy, r, fillPaint)
        fillPaint.shader = null

        // 4. Subsurface bottom caustic bounce crescent
        strokePaint.color = bounceCol
        strokePaint.strokeWidth = 2.4f
        canvas.drawArc(
            RectF(ox - r * 0.72f, oy - r * 0.72f, ox + r * 0.72f, oy + r * 0.72f),
            32f, 116f, false, strokePaint
        )

        // 5. Polished glossy outer rim
        strokePaint.color = rimCol
        strokePaint.strokeWidth = 2.4f
        canvas.drawCircle(ox, oy, r, strokePaint)

        // 6. Crisp 3D glass specular highlight dot + secondary catchlight
        fillPaint.color = Color.argb(242, 255, 255, 255)
        canvas.drawOval(
            RectF(ox - r * 0.56f, oy - r * 0.62f, ox - r * 0.14f, oy - r * 0.26f),
            fillPaint
        )
        fillPaint.color = Color.argb(190, 255, 255, 255)
        canvas.drawCircle(ox - r * 0.08f, oy - r * 0.58f, 1.6f, fillPaint)

        // 7. Crisp emblem crest on GOLD_ONI orb (鬼 / 激 / ★ / ∞ / Ω / 天 / V tailored to machine!)
        if (grade == ReserveGrade.GOLD_ONI) {
            val crest = when {
                machineId == MachineId.ONIGAKARI_2 -> "鬼"
                machineId == MachineId.OCEAN_PARADISE -> "★"
                machineId == MachineId.PRISM_AURORA -> "∞"
                machineId == MachineId.ABYSSAL_TIDE -> "Ω"
                machineId == MachineId.SOLAR_EMPEROR -> "天"
                machineId == MachineId.COSMIC_LEVIATHAN -> "星"
                machineId == MachineId.MIDNIGHT_JAZZ_CASINO -> "紅"
                machineId == MachineId.CHRONOS_OVERDRIVE -> "刻"
                machineId == MachineId.GOLD_TOWER_DESTINY -> "V"
                machineId.isHanemono -> "V"
                else -> "激"
            }
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = impactTypeface
            textPaint.textSize = 18.5f
            textPaint.shader = null
            val baseline = oy - (textPaint.descent() + textPaint.ascent()) * 0.5f + 0.5f
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = 4.2f
            textPaint.color = Color.rgb(74, 16, 0)
            canvas.drawText(crest, ox, baseline, textPaint)
            textPaint.style = Paint.Style.FILL
            textPaint.color = Color.rgb(255, 252, 224)
            canvas.drawText(crest, ox, baseline, textPaint)
        }
    }

    /**
     * Real-Machine SP 5-Star Expectation Meter (`期待度 ★★★★☆`):
     * Anchored strictly in y = 390..428 (cleanly above the y = 435..489 reserve tray and below
     * the giant reels & cut-in callout ribbon, never shown during PUSH_CLIMAX).
     */
    private fun drawSpExpectationMeter(state: GameLoopState, timeSec: Float) {
        val stars = state.spExpectationStars.coerceIn(2, 5)
        val barLeft = 72f
        val barRight = LCD_W - 72f
        val barTop = 390f
        val barBot = 428f
        val barCy = (barTop + barBot) * 0.5f
        val isMaxFive = stars >= 5
        val prismHue = (timeSec * 280f) % 360f

        // Drop shadow behind translucent dark-gold expectation bar
        fillPaint.shader = null
        fillPaint.color = Color.argb(145, 2, 2, 8)
        canvas.drawRoundRect(
            RectF(barLeft - 2f, barTop - 1f, barRight + 2f, barBot + 3f),
            13f, 13f, fillPaint
        )

        // Translucent dark-gold beveled backing plate
        scratchRect.set(barLeft, barTop, barRight, barBot)
        fillPaint.shader = LinearGradient(
            barLeft, barTop, barLeft, barBot,
            intArrayOf(Color.argb(232, 30, 20, 14), Color.argb(244, 10, 7, 14)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 12f, 12f, fillPaint)
        fillPaint.shader = null

        // Subtle upper glass specular sheen
        fillPaint.color = Color.argb(28, 255, 246, 208)
        canvas.drawRoundRect(RectF(barLeft + 6f, barTop + 2f, barRight - 6f, barCy - 1f), 8f, 8f, fillPaint)

        // Escalating gold / rainbow-gold outer bevel border
        strokePaint.strokeWidth = 2.4f
        if (isMaxFive) {
            strokePaint.shader = LinearGradient(
                barLeft, barTop, barRight, barTop,
                intArrayOf(
                    Color.HSVToColor(245, floatArrayOf(prismHue, 0.82f, 1.0f)),
                    Color.rgb(255, 246, 178),
                    Color.HSVToColor(245, floatArrayOf((prismHue + 135f) % 360f, 0.82f, 1.0f))
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = when (stars) {
                2 -> Color.rgb(64, 224, 204)
                3 -> Color.rgb(66, 244, 142)
                else -> Color.rgb(255, 198, 72)
            }
        }
        canvas.drawRoundRect(scratchRect, 12f, 12f, strokePaint)
        strokePaint.shader = null

        // Crisp beveled "期待度" label on left
        drawCalligraphyText(
            text = "期待度",
            x = barLeft + 46f,
            y = barCy + 7.5f,
            size = 19.5f,
            topColor = Color.rgb(255, 252, 222),
            botColor = Color.rgb(255, 206, 72),
            outlineColor = Color.rgb(24, 10, 4),
            maxWidth = 76f,
            useImpactFont = false
        )

        // Vertical hairline divider
        strokePaint.strokeWidth = 1.6f
        strokePaint.color = Color.argb(145, 255, 224, 126)
        canvas.drawLine(barLeft + 92f, barTop + 7f, barLeft + 92f, barBot - 7f, strokePaint)

        // 5 glowing beveled geometric stars centered symmetrically across [barLeft + 92 .. barRight]
        val starStartX = barLeft + 130f
        val starStep = 50f
        for (idx in 0 until 5) {
            val sx = starStartX + idx * starStep
            val lit = idx < stars
            val wave = if (lit) 1.0f + 0.08f * sin(timeSec * 12f - idx * 0.72f) else 1.0f
            val outerR = 13.5f * wave
            val innerR = 5.8f * wave

            if (lit) {
                val (haloCol, topCol, midCol, botCol, rimCol) = when (stars) {
                    2 -> StarPalette(
                        Color.argb(150, 48, 240, 216),
                        Color.rgb(228, 255, 250),
                        Color.rgb(36, 232, 200),
                        Color.rgb(12, 134, 148),
                        Color.rgb(198, 255, 246)
                    )
                    3 -> StarPalette(
                        Color.argb(165, 56, 255, 136),
                        Color.rgb(232, 255, 238),
                        Color.rgb(46, 245, 124),
                        Color.rgb(14, 142, 68),
                        Color.rgb(210, 255, 224)
                    )
                    4 -> StarPalette(
                        Color.argb(190, 255, 58, 72),
                        Color.rgb(255, 252, 212),
                        Color.rgb(255, 152, 36),
                        Color.rgb(216, 18, 46),
                        Color.rgb(255, 234, 142)
                    )
                    else -> {
                        val h = (prismHue + idx * 54f) % 360f
                        StarPalette(
                            Color.HSVToColor(205, floatArrayOf(h, 0.88f, 1.0f)),
                            Color.rgb(255, 255, 238),
                            Color.HSVToColor(255, floatArrayOf(h, 0.68f, 1.0f)),
                            Color.rgb(245, 168, 24),
                            Color.rgb(255, 252, 214)
                        )
                    }
                }

                // Soft radial glow halo behind each lit star
                fillPaint.shader = RadialGradient(
                    sx, barCy, outerR * 1.65f,
                    intArrayOf(haloCol, Color.TRANSPARENT),
                    floatArrayOf(0.15f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(sx, barCy, outerR * 1.65f, fillPaint)
                fillPaint.shader = null

                buildFivePointStarPath(scratchPath, sx, barCy, outerR, innerR)

                // Dark contour for high contrast
                strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = 3.2f
                strokePaint.strokeJoin = Paint.Join.ROUND
                strokePaint.color = Color.rgb(18, 6, 10)
                canvas.drawPath(scratchPath, strokePaint)

                // Beveled metallic star gradient fill
                fillPaint.shader = LinearGradient(
                    sx, barCy - outerR, sx, barCy + outerR,
                    intArrayOf(topCol, midCol, botCol),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(scratchPath, fillPaint)
                fillPaint.shader = null

                // Specular rim highlight
                strokePaint.strokeWidth = 1.4f
                strokePaint.color = rimCol
                canvas.drawPath(scratchPath, strokePaint)

                if (isMaxFive) {
                    val sparkR = 4.6f + 2.2f * (0.5f + 0.5f * sin(timeSec * 18f + idx * 1.3f))
                    drawFourPointSparkle(sx - outerR * 0.42f, barCy - outerR * 0.44f, sparkR, Color.argb(240, 255, 255, 232))
                }
            } else {
                // Recessed unlit star socket
                buildFivePointStarPath(scratchPath, sx, barCy, 11.8f, 5.1f)
                fillPaint.shader = null
                fillPaint.color = Color.argb(175, 26, 22, 34)
                canvas.drawPath(scratchPath, fillPaint)
                strokePaint.strokeWidth = 1.6f
                strokePaint.strokeJoin = Paint.Join.ROUND
                strokePaint.color = Color.argb(145, 138, 118, 86)
                canvas.drawPath(scratchPath, strokePaint)
            }
        }
    }

    private fun buildFivePointStarPath(outPath: Path, cx: Float, cy: Float, outerR: Float, innerR: Float) {
        outPath.reset()
        for (k in 0 until 10) {
            val a = (-90.0 + k * 36.0) * PI / 180.0
            val r = if (k % 2 == 0) outerR else innerR
            val vx = cx + (cos(a) * r).toFloat()
            val vy = cy + (sin(a) * r).toFloat()
            if (k == 0) outPath.moveTo(vx, vy) else outPath.lineTo(vx, vy)
        }
        outPath.close()
    }

    /**
     * Mid-Spin 保留変化 Choreography:
     * Razor-crisp animated jagged lightning bolt / prism energy slash arcing from upper-center
     * straight into the active reserve orb in the bottom tray, bursting into a radial ring flash
     * + glowing callout badge `⚡ 保留変化!! ⚡` colored in the target grade!
     */
    private fun drawReserveUpgradeStrike(state: GameLoopState, timeSec: Float) {
        val f = state.reserveUpgradeFlash.coerceIn(0f, 1f)
        if (f <= 0.02f) return

        val grade = state.reserveUpgradedTo ?: ReserveGrade.RED
        val isGoldRainbow = grade == ReserveGrade.GOLD_ONI
        val prismHue = (timeSec * 340f) % 360f

        val (glowCol, coreCol, badgeTop, badgeBot, badgeOutline) = when (grade) {
            ReserveGrade.GREEN -> UpgradeStrikePalette(
                Color.rgb(18, 228, 118),
                Color.rgb(92, 255, 162),
                Color.rgb(236, 255, 242),
                Color.rgb(34, 242, 132),
                Color.rgb(6, 48, 24)
            )
            ReserveGrade.RED -> UpgradeStrikePalette(
                Color.rgb(255, 24, 62),
                Color.rgb(255, 76, 108),
                Color.rgb(255, 250, 218),
                Color.rgb(255, 36, 74),
                Color.rgb(64, 4, 16)
            )
            ReserveGrade.GOLD_ONI -> UpgradeStrikePalette(
                Color.HSVToColor(floatArrayOf(prismHue, 0.90f, 1.0f)),
                Color.rgb(255, 224, 72),
                Color.rgb(255, 255, 232),
                Color.HSVToColor(floatArrayOf((prismHue + 40f) % 360f, 0.78f, 1.0f)),
                Color.rgb(58, 18, 0)
            )
            ReserveGrade.BLUE -> UpgradeStrikePalette(
                Color.rgb(34, 198, 255),
                Color.rgb(122, 234, 255),
                Color.rgb(236, 252, 255),
                Color.rgb(44, 194, 255),
                Color.rgb(8, 28, 64)
            )
        }

        // Exact coordinates of the active reserve orb (slot 0) in drawReserveTray()
        val step = 62f
        val slot0X = LCD_W * 0.5f - step * 1.5f
        val targetX = if (state.reserveGrades.isNotEmpty()) slot0X else LCD_W * 0.5f
        val targetY = 462f

        val startX = LCD_W * 0.5f + sin(timeSec * 22f) * 30f
        val startY = 46f

        // 1. Jagged high-voltage lightning bolt arcing from upper-center straight down into the active orb
        val tick = (timeSec * 28f).toInt()
        val segments = 8
        val boltPointsX = FloatArray(segments + 1)
        val boltPointsY = FloatArray(segments + 1)
        for (i in 0..segments) {
            val t = i.toFloat() / segments.toFloat()
            val baseX = startX + (targetX - startX) * t
            val baseY = startY + (targetY - startY) * t
            val envelope = sin(t * PI).toFloat()
            val jitter = if (i == 0 || i == segments) {
                0f
            } else {
                val sign = if ((i + tick) % 2 == 0) 1f else -1f
                val mag = 26f + ((i * 37 + tick * 19) % 28)
                sign * mag * envelope
            }
            boltPointsX[i] = (baseX + jitter).coerceIn(22f, LCD_W - 22f)
            boltPointsY[i] = baseY
        }

        scratchPath.reset()
        scratchPath.moveTo(boltPointsX[0], boltPointsY[0])
        for (i in 1..segments) {
            scratchPath.lineTo(boltPointsX[i], boltPointsY[i])
        }

        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.BEVEL

        // Layer A: Wide volumetric energy bloom
        strokePaint.strokeWidth = 20f * f + 5f
        strokePaint.color = Color.argb((135 * f).toInt().coerceIn(0, 255), Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol))
        canvas.drawPath(scratchPath, strokePaint)

        // Layer B: Crisp vibrant energy core (prismatic gradient on GOLD_ONI)
        strokePaint.strokeWidth = 8.0f * f + 2.4f
        if (isGoldRainbow) {
            strokePaint.shader = LinearGradient(
                startX, startY, targetX, targetY,
                intArrayOf(
                    Color.HSVToColor((245 * f).toInt().coerceIn(0, 255), floatArrayOf(prismHue, 0.88f, 1.0f)),
                    Color.argb((250 * f).toInt().coerceIn(0, 255), 255, 224, 72),
                    Color.HSVToColor((245 * f).toInt().coerceIn(0, 255), floatArrayOf((prismHue + 140f) % 360f, 0.90f, 1.0f))
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = Color.argb((245 * f).toInt().coerceIn(0, 255), Color.red(coreCol), Color.green(coreCol), Color.blue(coreCol))
        }
        canvas.drawPath(scratchPath, strokePaint)
        strokePaint.shader = null

        // Layer C: Blinding white-hot inner filament
        strokePaint.strokeWidth = 3.0f * f + 1.2f
        strokePaint.color = Color.argb((252 * f).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawPath(scratchPath, strokePaint)

        // Twin forked side lightning tendrils branching off mid-bolt
        for (branchIdx in intArrayOf(2, 5)) {
            val bx0 = boltPointsX[branchIdx]
            val by0 = boltPointsY[branchIdx]
            val dir = if (branchIdx == 2) -1f else 1f
            val bx1 = (bx0 + dir * 44f).coerceIn(18f, LCD_W - 18f)
            val by1 = by0 + 38f
            val bx2 = (bx1 + dir * 24f).coerceIn(18f, LCD_W - 18f)
            val by2 = by1 + 42f
            strokePaint.strokeWidth = 4.2f * f + 1.2f
            strokePaint.color = Color.argb((195 * f).toInt().coerceIn(0, 255), Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol))
            canvas.drawLine(bx0, by0, bx1, by1, strokePaint)
            canvas.drawLine(bx1, by1, bx2, by2, strokePaint)
            strokePaint.strokeWidth = 1.8f * f + 0.6f
            strokePaint.color = Color.argb((235 * f).toInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawLine(bx0, by0, bx1, by1, strokePaint)
        }

        // 2. Radial energy burst + expanding impact ring flash directly centered on the active reserve orb!
        val ringR = 18f + (1f - f) * 86f
        val ringR2 = 12f + (1f - f) * 52f
        val burstR = 46f + f * 48f
        fillPaint.shader = RadialGradient(
            targetX, targetY, burstR,
            intArrayOf(
                Color.argb((235 * f).toInt().coerceIn(0, 255), 255, 255, 244),
                Color.argb((185 * f).toInt().coerceIn(0, 255), Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(targetX, targetY, burstR, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeWidth = 6.5f * f + 1.8f
        strokePaint.color = Color.argb((235 * f).toInt().coerceIn(0, 255), Color.red(coreCol), Color.green(coreCol), Color.blue(coreCol))
        canvas.drawCircle(targetX, targetY, ringR, strokePaint)

        strokePaint.strokeWidth = 3.0f * f + 1.0f
        strokePaint.color = Color.argb((245 * f).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawCircle(targetX, targetY, ringR2, strokePaint)

        // 8 sharp radial impact sparks shooting out from the orb
        for (k in 0 until 8) {
            val a = (k * 45.0 + timeSec * 140.0) * PI / 180.0
            val rIn = 18f + (1f - f) * 26f
            val rOut = rIn + 16f + f * 24f
            strokePaint.strokeWidth = if (k % 2 == 0) 2.8f * f + 0.8f else 1.8f * f + 0.5f
            strokePaint.color = if (isGoldRainbow && k % 2 == 1) {
                Color.HSVToColor((235 * f).toInt().coerceIn(0, 255), floatArrayOf((prismHue + k * 45f) % 360f, 0.90f, 1.0f))
            } else {
                Color.argb((235 * f).toInt().coerceIn(0, 255), 255, 252, 224)
            }
            canvas.drawLine(
                targetX + (cos(a) * rIn).toFloat(),
                targetY + (sin(a) * rIn).toFloat(),
                targetX + (cos(a) * rOut).toFloat(),
                targetY + (sin(a) * rOut).toFloat(),
                strokePaint
            )
        }

        // 3. Crisp Glowing Callout Badge: "⚡ 保留変化!! ⚡" cleanly above SP meter (y = 330..382)
        val badgeAlpha = (f / 0.25f).coerceIn(0f, 1f)
        val popScale = 1.0f + 0.14f * (f * f)
        val badgeCx = LCD_W * 0.5f
        val badgeCy = 356f

        canvas.save()
        canvas.scale(popScale, popScale, badgeCx, badgeCy)

        // Outer badge aura glow
        scratchRect.set(82f, 326f, LCD_W - 82f, 386f)
        fillPaint.shader = null
        fillPaint.color = Color.argb((125 * badgeAlpha).toInt(), Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol))
        canvas.drawRoundRect(scratchRect, 16f, 16f, fillPaint)

        // Dark beveled metallic badge body
        scratchRect.set(88f, 331f, LCD_W - 88f, 381f)
        fillPaint.shader = LinearGradient(
            88f, 331f, 88f, 381f,
            intArrayOf(
                Color.argb((242 * badgeAlpha).toInt(), 24, 10, 20),
                Color.argb((248 * badgeAlpha).toInt(), 8, 4, 12)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(scratchRect, 13f, 13f, fillPaint)
        fillPaint.shader = null

        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = 3.2f
        if (isGoldRainbow) {
            strokePaint.shader = LinearGradient(
                88f, 331f, LCD_W - 88f, 381f,
                intArrayOf(
                    Color.HSVToColor((250 * badgeAlpha).toInt(), floatArrayOf(prismHue, 0.88f, 1.0f)),
                    Color.argb((255 * badgeAlpha).toInt(), 255, 246, 172),
                    Color.HSVToColor((250 * badgeAlpha).toInt(), floatArrayOf((prismHue + 150f) % 360f, 0.88f, 1.0f))
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            strokePaint.shader = null
            strokePaint.color = Color.argb((250 * badgeAlpha).toInt(), Color.red(coreCol), Color.green(coreCol), Color.blue(coreCol))
        }
        canvas.drawRoundRect(scratchRect, 13f, 13f, strokePaint)
        strokePaint.shader = null

        val aInt = (255 * badgeAlpha).toInt().coerceIn(0, 255)
        drawCalligraphyText(
            text = "⚡ 保留変化!! ⚡",
            x = badgeCx,
            y = 368f,
            size = 33f,
            topColor = Color.argb(aInt, Color.red(badgeTop), Color.green(badgeTop), Color.blue(badgeTop)),
            botColor = Color.argb(aInt, Color.red(badgeBot), Color.green(badgeBot), Color.blue(badgeBot)),
            outlineColor = Color.argb(aInt, Color.red(badgeOutline), Color.green(badgeOutline), Color.blue(badgeOutline)),
            maxWidth = 312f
        )
        canvas.restore()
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
        useImpactFont: Boolean = true,
        italic: Boolean = false
    ) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = when {
            italic && !useImpactFont -> displayItalicTypeface
            useImpactFont -> impactTypeface
            else -> displayTypeface
        }
        val fittedSize = fitTextSize(text, size, maxWidth, strokeFactor = 0.24f)
        textPaint.textSize = fittedSize
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND

        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = if (fittedSize < 42f) fittedSize * 0.13f else fittedSize * 0.22f
        textPaint.shader = null
        textPaint.color = outlineColor
        canvas.drawText(text, x, y, textPaint)

        // Apply inner cream-gold bevel stroke ONLY on large headlines/digits (>= 42f) so small kanji stay razor-sharp!
        if (fittedSize >= 42f) {
            textPaint.strokeWidth = fittedSize * 0.06f
            textPaint.color = Color.rgb(255, 240, 175)
            canvas.drawText(text, x, y, textPaint)
        }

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
