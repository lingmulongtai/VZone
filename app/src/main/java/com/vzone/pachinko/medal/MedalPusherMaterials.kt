package com.vzone.pachinko.medal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.filamat.MaterialBuilder
import com.google.android.filament.filamat.MaterialPackage
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin

/**
 * Runtime Filament 1.82.0 PBR material library for VZone's photoreal 3D arcade medal pusher.
 *
 * Compiles 4 focused materials:
 * 1. `texturedNormalMetalMaterial`: tangent-space normal-mapped & roughness-mapped satin metals
 *    (stamped silver/gold medals, horizontal hairline brushed stainless deck/apron, laminated backboard).
 * 2. `standardMetalMaterial`: clean metallic, glossy white cabinet, walnut wood-grain, and emissive LED PBR.
 * 3. `cellophaneWrapperMaterial`: glossy double-sided translucent candy-roll cellophane with Fresnel sheen.
 * 4. `clearAcrylicChuteMaterial`: crystal-clear double-sided optical acrylic coin entry chutes.
 *
 * Call [destroy] when tearing down the Filament scene to release all instances, materials, and textures.
 */
class MedalPusherMaterials(private val engine: Engine) {

    private val texturedNormalMetalMaterial: Material
    private val standardMetalMaterial: Material
    private val cellophaneWrapperMaterial: Material
    private val clearAcrylicChuteMaterial: Material
    private val ledConsoleStripMaterial: Material

    private val silverMedalTextures: MedalTextureSet
    private val gold10MedalTextures: MedalTextureSet
    private val stainlessTextures: MedalTextureSet
    private val cabinetSideWallTexture: Texture
    private val backboardTexture: Texture
    private val ledConsoleTexture: Texture
    private val ledConsoleBitmap: Bitmap
    private val ledConsoleCanvas: Canvas
    private val ledConsoleBuffer: ByteBuffer
    private var lastLedCredit: Long = -1L
    private var lastLedPayout: Int = -1
    private var lastLedSlotKey: Int = -1

    val silverMedalFreshA: MaterialInstance
    val silverMedalWornA: MaterialInstance
    val silverMedalFreshB: MaterialInstance
    val silverMedalTarnishedB: MaterialInstance
    val silverMedal: MaterialInstance
    val silverVariants: Array<MaterialInstance>
    val gold10Medal: MaterialInstance
    val candyRollCoreSilver: MaterialInstance
    val candyRollCoreGold: MaterialInstance
    val candyWrapperBlue: MaterialInstance
    val candyWrapperRed: MaterialInstance
    val brushedStainlessDeck: MaterialInstance
    val brushedStainlessApron: MaterialInstance
    val chromeHardware: MaterialInstance
    val goldTrimRail: MaterialInstance
    val acrylicChute: MaterialInstance
    val cabinetWhiteWall: MaterialInstance
    val cabinetPlainWhite: MaterialInstance
    val woodSideCheek: MaterialInstance
    val darkPayoutTrough: MaterialInstance
    val backboardPanel: MaterialInstance
    val checkerGlowLed: MaterialInstance
    val ledConsolePanel: MaterialInstance

    init {
        MaterialBuilder.init()
        try {
            texturedNormalMetalMaterial = buildTexturedNormalMetalMaterial()
            standardMetalMaterial = buildStandardMetalMaterial()
            cellophaneWrapperMaterial = buildCellophaneWrapperMaterial()
            clearAcrylicChuteMaterial = buildClearAcrylicChuteMaterial()
            ledConsoleStripMaterial = buildLedConsoleStripMaterial()
        } finally {
            MaterialBuilder.shutdown()
        }

        silverMedalTextures = MedalTextureGenerator.createSilverMedalTextures(engine)
        gold10MedalTextures = MedalTextureGenerator.createGold10MedalTextures(engine)
        stainlessTextures = MedalTextureGenerator.createBrushedStainlessTextures(engine)
        cabinetSideWallTexture = MedalTextureGenerator.createCabinetSideWallTexture(engine)
        backboardTexture = MedalTextureGenerator.createArcadeBackboardTexture(engine)

        // Live 512x64 physical 3D 7-segment red LED display strip mounted right above lower payout tray
        ledConsoleBitmap = Bitmap.createBitmap(512, 64, Bitmap.Config.ARGB_8888)
        ledConsoleCanvas = Canvas(ledConsoleBitmap)
        ledConsoleBuffer = ByteBuffer.allocateDirect(512 * 64 * 4)
        ledConsoleTexture = Texture.Builder()
            .width(512)
            .height(64)
            .levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT)
            .build(engine)

        val clampSampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE
        )
        val ledSampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE
        )
        val repeatSampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.REPEAT
        )

        // 1a-1d. Four Distinct Silver Medal Mint Designs & Circulation Patina Tiers!
        //        Base mesh V is symmetric [0.004, 0.996] (flipUV-safe); uvScale.y = 0.5 + uvOffset.y = 0.0 / 0.5
        //        cleanly selects Row 0 (Star + V Shield) vs Row 1 (Royal 3-Spire Crown + VZ Compass)!
        silverMedalFreshA = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", silverMedalTextures.albedo, clampSampler)
            setParameter("normalMap", silverMedalTextures.normalMap, clampSampler)
            setParameter("roughnessMap", silverMedalTextures.roughnessMap, clampSampler)
            setParameter("tint", 1.025f, 1.022f, 1.018f)
            setParameter("metallic", 0.96f)
            setParameter("roughnessScale", 0.74f)
            setParameter("reflectance", 0.99f)
            setParameter("clearCoat", 0.20f)
            setParameter("clearCoatRoughness", 0.12f)
            setParameter("normalStrength", 1.06f)
            setParameter("uvScale", 1.0f, 0.5f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }
        silverMedalWornA = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", silverMedalTextures.albedo, clampSampler)
            setParameter("normalMap", silverMedalTextures.normalMap, clampSampler)
            setParameter("roughnessMap", silverMedalTextures.roughnessMap, clampSampler)
            setParameter("tint", 0.945f, 0.938f, 0.924f)
            setParameter("metallic", 0.93f)
            setParameter("roughnessScale", 0.85f)
            setParameter("reflectance", 0.97f)
            setParameter("clearCoat", 0.12f)
            setParameter("clearCoatRoughness", 0.18f)
            setParameter("normalStrength", 1.00f)
            setParameter("uvScale", 1.0f, 0.5f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }
        silverMedalFreshB = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", silverMedalTextures.albedo, clampSampler)
            setParameter("normalMap", silverMedalTextures.normalMap, clampSampler)
            setParameter("roughnessMap", silverMedalTextures.roughnessMap, clampSampler)
            setParameter("tint", 1.005f, 0.994f, 0.972f)
            setParameter("metallic", 0.95f)
            setParameter("roughnessScale", 0.78f)
            setParameter("reflectance", 0.98f)
            setParameter("clearCoat", 0.18f)
            setParameter("clearCoatRoughness", 0.14f)
            setParameter("normalStrength", 1.08f)
            setParameter("uvScale", 1.0f, 0.5f)
            setParameter("uvOffset", 0.0f, 0.5f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }
        silverMedalTarnishedB = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", silverMedalTextures.albedo, clampSampler)
            setParameter("normalMap", silverMedalTextures.normalMap, clampSampler)
            setParameter("roughnessMap", silverMedalTextures.roughnessMap, clampSampler)
            setParameter("tint", 0.915f, 0.896f, 0.862f)
            setParameter("metallic", 0.91f)
            setParameter("roughnessScale", 0.88f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 0.10f)
            setParameter("clearCoatRoughness", 0.20f)
            setParameter("normalStrength", 1.02f)
            setParameter("uvScale", 1.0f, 0.5f)
            setParameter("uvOffset", 0.0f, 0.5f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }
        silverMedal = silverMedalFreshA
        silverVariants = arrayOf(silverMedalFreshA, silverMedalWornA, silverMedalFreshB, silverMedalTarnishedB)

        // 2. Warm 24K satin stamped "10" / "V10" gold medal (1024x512 full-V symmetric atlas!)
        gold10Medal = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", gold10MedalTextures.albedo, clampSampler)
            setParameter("normalMap", gold10MedalTextures.normalMap, clampSampler)
            setParameter("roughnessMap", gold10MedalTextures.roughnessMap, clampSampler)
            setParameter("tint", 1.00f, 0.95f, 0.82f)
            setParameter("metallic", 0.97f)
            setParameter("roughnessScale", 0.86f)
            setParameter("reflectance", 0.98f)
            setParameter("clearCoat", 0.18f)
            setParameter("clearCoatRoughness", 0.14f)
            setParameter("normalStrength", 1.00f)
            setParameter("uvScale", 1.0f, 1.0f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 3. Stacked silver coin core inside translucent candy roll wrapper
        candyRollCoreSilver = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.84f, 0.84f, 0.83f)
            setParameter("metallic", 0.97f)
            setParameter("roughness", 0.24f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 0.20f)
            setParameter("clearCoatRoughness", 0.16f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 4. Stacked gold coin core inside translucent red/gold candy roll wrapper
        candyRollCoreGold = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.92f, 0.74f, 0.30f)
            setParameter("metallic", 0.97f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 0.22f)
            setParameter("clearCoatRoughness", 0.15f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 5. High-gloss translucent cobalt-sapphire crinkled cellophane wrapper (metal coins shine through!)
        candyWrapperBlue = cellophaneWrapperMaterial.createInstance().apply {
            setParameter("tintColor", 0.04f, 0.30f, 0.92f)
            setParameter("opacity", 0.44f)
            setParameter("fresnelBoost", 0.44f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 6. High-gloss translucent crimson-ruby crinkled cellophane wrapper (metal coins shine through!)
        candyWrapperRed = cellophaneWrapperMaterial.createInstance().apply {
            setParameter("tintColor", 0.86f, 0.04f, 0.08f)
            setParameter("opacity", 0.44f)
            setParameter("fresnelBoost", 0.44f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 7. True metallic horizontal hairline brushed 304 stainless steel playfield & pusher deck!
        brushedStainlessDeck = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", stainlessTextures.albedo, repeatSampler)
            setParameter("normalMap", stainlessTextures.normalMap, repeatSampler)
            setParameter("roughnessMap", stainlessTextures.roughnessMap, repeatSampler)
            setParameter("tint", 0.96f, 0.958f, 0.952f)
            setParameter("metallic", 0.86f)
            setParameter("roughnessScale", 0.94f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 0.10f)
            setParameter("clearCoatRoughness", 0.22f)
            setParameter("normalStrength", 0.40f)
            setParameter("uvScale", 2.0f, 1.5f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 8. Front brushed 304 stainless apron (catches silky reflections of coins & bright chrome Phillips screws!)
        brushedStainlessApron = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", stainlessTextures.albedo, repeatSampler)
            setParameter("normalMap", stainlessTextures.normalMap, repeatSampler)
            setParameter("roughnessMap", stainlessTextures.roughnessMap, repeatSampler)
            setParameter("tint", 0.95f, 0.948f, 0.942f)
            setParameter("metallic", 0.82f)
            setParameter("roughnessScale", 0.94f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.12f)
            setParameter("clearCoatRoughness", 0.20f)
            setParameter("normalStrength", 0.42f)
            setParameter("uvScale", 2.0f, 0.8f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 9. Machined mirror-nickel chrome chute hinge clamps, hoppers & front Phillips screws!
        chromeHardware = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.86f, 0.87f, 0.89f)
            setParameter("metallic", 0.99f)
            setParameter("roughness", 0.13f)
            setParameter("reflectance", 1.00f)
            setParameter("clearCoat", 0.40f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 10. Rich warm anodized gold-brass front lip strip & playfield side guard rails
        goldTrimRail = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.88f, 0.60f, 0.16f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.18f)
            setParameter("reflectance", 0.98f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.08f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11. Crystal-clear optical polycarbonate coin entry chutes (razor Fresnel edges, zero milky haze!)
        acrylicChute = clearAcrylicChuteMaterial.createInstance().apply {
            setParameter("tintColor", 0.92f, 0.96f, 1.00f)
            setParameter("opacity", 0.075f)
            setParameter("fresnelBoost", 0.56f)
        }

        // 12. Glossy pearl-white arcade cabinet inner side walls with original VZone blue/gold stripe decals!
        cabinetWhiteWall = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", cabinetSideWallTexture, clampSampler)
            setParameter("normalMap", stainlessTextures.normalMap, repeatSampler)
            setParameter("roughnessMap", stainlessTextures.roughnessMap, repeatSampler)
            setParameter("tint", 0.98f, 0.98f, 0.975f)
            setParameter("metallic", 0.02f)
            setParameter("roughnessScale", 0.48f)
            setParameter("reflectance", 0.78f)
            setParameter("clearCoat", 0.88f)
            setParameter("clearCoatRoughness", 0.055f)
            setParameter("normalStrength", 0.02f)
            setParameter("uvScale", 1.0f, 1.0f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 12b. Clean glossy off-white Japanese arcade laminate for canopy, rear spine & front consoles (ZERO stripes!)
        cabinetPlainWhite = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.86f, 0.87f, 0.885f)
            setParameter("metallic", 0.03f)
            setParameter("roughness", 0.18f)
            setParameter("reflectance", 0.78f)
            setParameter("clearCoat", 0.84f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 13. Warm walnut-wood outer arcade cabinet cheek moldings (with procedural world-space grain!)
        woodSideCheek = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.46f, 0.28f, 0.14f)
            setParameter("metallic", 0.00f)
            setParameter("roughness", 0.32f)
            setParameter("reflectance", 0.58f)
            setParameter("clearCoat", 0.52f)
            setParameter("clearCoatRoughness", 0.14f)
            setParameter("woodGrainStrength", 1.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 14. Gleaming satin brushed-aluminum lower payout basin (matches real coin-pusher payout catch tray!)
        darkPayoutTrough = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.76f, 0.77f, 0.78f)
            setParameter("metallic", 0.80f)
            setParameter("roughness", 0.28f)
            setParameter("reflectance", 0.90f)
            setParameter("clearCoat", 0.18f)
            setParameter("clearCoatRoughness", 0.18f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 15. Glossy laminated arcade backboard fascia with gentle internal lightbox illumination
        backboardPanel = texturedNormalMetalMaterial.createInstance().apply {
            setParameter("albedoMap", backboardTexture, clampSampler)
            setParameter("normalMap", stainlessTextures.normalMap, repeatSampler)
            setParameter("roughnessMap", stainlessTextures.roughnessMap, repeatSampler)
            setParameter("tint", 1.0f, 1.0f, 1.0f)
            setParameter("metallic", 0.12f)
            setParameter("roughnessScale", 0.45f)
            setParameter("reflectance", 0.82f)
            setParameter("clearCoat", 0.92f)
            setParameter("clearCoatRoughness", 0.045f)
            setParameter("normalStrength", 0.04f)
            setParameter("uvScale", 1.0f, 1.0f)
            setParameter("uvOffset", 0.0f, 0.0f)
            setParameter("emissiveColor", 1.0f, 1.0f, 1.0f, 0.30f)
        }

        // 16. Compact warm amber-orange CHANCE indicator & illuminated `投入` pushbuttons
        checkerGlowLed = standardMetalMaterial.createInstance().apply {
            setParameter("baseColor", 0.98f, 0.56f, 0.12f)
            setParameter("metallic", 0.10f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 0.92f)
            setParameter("clearCoat", 0.90f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("woodGrainStrength", 0.0f)
            setParameter("emissiveColor", 1.00f, 0.52f, 0.10f, 1.35f)
        }

        // 17. Live physical 3D black-glass 7-segment LED display console right above payout tray!
        ledConsolePanel = ledConsoleStripMaterial.createInstance().apply {
            setParameter("ledMap", ledConsoleTexture, ledSampler)
            setParameter("glowGain", 1.55f)
        }
        updateLedConsoleDigits(credits = 300L, payout = 0, d0 = 7, d1 = 7, d2 = 7, jackpot = false)
    }

    /**
     * Re-renders the physical 3D cabinet 7-segment LED console strip only when displayed numbers change.
     */
    fun updateLedConsoleDigits(
        credits: Long,
        payout: Int,
        d0: Int,
        d1: Int,
        d2: Int,
        jackpot: Boolean
    ) {
        val slotKey = (d0 and 15) or ((d1 and 15) shl 4) or ((d2 and 15) shl 8) or (if (jackpot) 4096 else 0)
        if (credits == lastLedCredit && payout == lastLedPayout && slotKey == lastLedSlotKey) return
        lastLedCredit = credits
        lastLedPayout = payout
        lastLedSlotKey = slotKey

        val c = ledConsoleCanvas
        c.drawColor(Color.rgb(9, 10, 14))

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Subtle recessed inner dark glass bar border
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.5f
        p.color = Color.rgb(42, 48, 60)
        c.drawRoundRect(6f, 6f, 506f, 58f, 8f, 8f, p)

        // Small crisp labels: "MEDAL" (left), "SLOT" (center), "WIN" (right)
        p.style = Paint.Style.FILL
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = 11f
        p.textAlign = Paint.Align.LEFT
        p.color = Color.rgb(168, 178, 196)
        c.drawText("MEDAL", 18f, 22f, p)
        p.textAlign = Paint.Align.RIGHT
        c.drawText("WIN", 494f, 22f, p)

        // Glowing crimson 7-segment CREDIT (left) & PAYOUT (right) + amber 3-digit SLOT (center)
        p.typeface = Typeface.MONOSPACE
        p.textSize = 34f
        val creditStr = credits.coerceIn(0L, 9999L).toString().padStart(4, '0')
        val payoutStr = payout.coerceIn(0, 9999).toString().padStart(4, '0')

        // Ghosted unlit "8888" dark-red LED segments behind active digits for unmistakable real hardware feel!
        p.textAlign = Paint.Align.LEFT
        p.color = Color.rgb(46, 10, 12)
        c.drawText("8888", 18f, 52f, p)
        p.color = Color.rgb(255, 42, 46)
        c.drawText(creditStr, 18f, 52f, p)

        p.textAlign = Paint.Align.RIGHT
        p.color = Color.rgb(46, 10, 12)
        c.drawText("8888", 494f, 52f, p)
        p.color = Color.rgb(255, 42, 46)
        c.drawText(payoutStr, 494f, 52f, p)

        // Center 3-digit live slot counter window
        p.textAlign = Paint.Align.CENTER
        p.textSize = 30f
        p.color = if (jackpot) Color.rgb(255, 224, 72) else Color.rgb(255, 168, 36)
        c.drawText("$d0 $d1 $d2", 256f, 48f, p)

        ledConsoleBuffer.clear()
        ledConsoleBitmap.copyPixelsToBuffer(ledConsoleBuffer)
        ledConsoleBuffer.flip()
        @Suppress("DEPRECATION")
        val desc = Texture.PixelBufferDescriptor(
            ledConsoleBuffer,
            Texture.Format.RGBA,
            Texture.Type.UBYTE
        )
        ledConsoleTexture.setImage(engine, 0, desc)
    }

    /**
     * Updates subtle arcade cabinet illumination (`checkerGlowLed` and backlit `backboardPanel`)
     * without introducing artificial cartoon neon onto brushed metallic surfaces.
     */
    fun updateDynamicLights(
        timeSeconds: Float,
        checkerFlash: Float = 0f,
        jackpotIntensity: Float = 0f,
        insertButtonPulse: Float = 0f
    ) {
        val flash = checkerFlash.coerceIn(0f, 1f)
        val jp = jackpotIntensity.coerceIn(0f, 1f)
        val btn = insertButtonPulse.coerceIn(0f, 1f)

        val breath = 0.5f + 0.5f * sin(timeSeconds * 2.4f)
        val jpWave = 0.5f + 0.5f * sin(timeSeconds * (4.0f * PI.toFloat()))

        // Blend authentic warm amber CHANCE glow at idle -> crisp gold-cyan hit -> warm celebratory jackpot gold
        val r = (0.98f - 0.56f * flash + 0.02f * jp).coerceIn(0f, 1f)
        val g = (0.54f + 0.34f * flash + 0.30f * jp * (0.45f + 0.55f * jpWave) + 0.12f * btn).coerceIn(0f, 1f)
        val b = (0.12f + 0.86f * flash + 0.24f * jp * (1f - jpWave) + 0.10f * btn).coerceIn(0.08f, 1f)
        val intensity = (1.15f + 0.28f * breath + 2.10f * flash + 1.95f * jp * (0.55f + 0.45f * jpWave) + 0.75f * btn)
            .coerceIn(0.5f, 4.2f)

        checkerGlowLed.setParameter("baseColor", r, g, b)
        checkerGlowLed.setParameter("emissiveColor", r, g, b, intensity)

        // Subtle lightbox lift on the laminated backboard during START hits or JACKPOT payout
        val boardGlow = (0.31f + 0.03f * breath + 0.16f * flash + 0.24f * jp * (0.6f + 0.4f * jpWave))
            .coerceIn(0.24f, 0.72f)
        val boardR = 1.00f
        val boardG = (1.00f - 0.04f * jp * jpWave)
        val boardB = (1.00f - 0.14f * jp * jpWave)
        backboardPanel.setParameter("emissiveColor", boardR, boardG, boardB, boardGlow)
    }

    fun destroy() {
        val instances = listOf(
            silverMedalFreshA,
            silverMedalWornA,
            silverMedalFreshB,
            silverMedalTarnishedB,
            gold10Medal,
            candyRollCoreSilver,
            candyRollCoreGold,
            candyWrapperBlue,
            candyWrapperRed,
            brushedStainlessDeck,
            brushedStainlessApron,
            chromeHardware,
            goldTrimRail,
            acrylicChute,
            cabinetWhiteWall,
            cabinetPlainWhite,
            woodSideCheek,
            darkPayoutTrough,
            backboardPanel,
            checkerGlowLed,
            ledConsolePanel
        )
        instances.forEach { engine.destroyMaterialInstance(it) }

        engine.destroyMaterial(texturedNormalMetalMaterial)
        engine.destroyMaterial(standardMetalMaterial)
        engine.destroyMaterial(cellophaneWrapperMaterial)
        engine.destroyMaterial(clearAcrylicChuteMaterial)
        engine.destroyMaterial(ledConsoleStripMaterial)

        silverMedalTextures.destroy(engine)
        gold10MedalTextures.destroy(engine)
        stainlessTextures.destroy(engine)
        engine.destroyTexture(cabinetSideWallTexture)
        engine.destroyTexture(backboardTexture)
        engine.destroyTexture(ledConsoleTexture)
        ledConsoleBitmap.recycle()
    }

    // =========================================================================
    // Filament 1.82.0 Runtime Material Builders
    // =========================================================================

    private fun buildTexturedNormalMetalMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .specularAntiAliasingVariance(0.16f)
            .specularAntiAliasingThreshold(0.20f)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.BENT_NORMALS)
            .name("VZoneMedalNormalMetal")
            .shading(MaterialBuilder.Shading.LIT)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "albedoMap"
            )
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "normalMap"
            )
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "roughnessMap"
            )
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "tint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallic")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughnessScale")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "reflectance")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoat")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoatRoughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "normalStrength")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "uvScale")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "uvOffset")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "emissiveColor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    float2 uv = getUV0() * materialParams.uvScale + materialParams.uvOffset;
                    float3 nTex = texture(materialParams_normalMap, uv).xyz * 2.0 - 1.0;
                    nTex.xy *= materialParams.normalStrength;
                    material.normal = normalize(nTex);
                    prepareMaterial(material);

                    float3 albedo = texture(materialParams_albedoMap, uv).rgb * materialParams.tint;
                    float roughTex = texture(materialParams_roughnessMap, uv).r;
                    material.baseColor.rgb = albedo;
                    material.metallic = materialParams.metallic;
                    material.roughness = clamp(roughTex * materialParams.roughnessScale, 0.08, 0.96);
                    material.reflectance = materialParams.reflectance;
                    material.clearCoat = materialParams.clearCoat;
                    material.clearCoatRoughness = materialParams.clearCoatRoughness;
                    material.emissive = float4(
                        albedo * materialParams.emissiveColor.rgb * materialParams.emissiveColor.a,
                        0.0
                    );
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneMedalNormalMetal")
    }

    private fun buildStandardMetalMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .specularAntiAliasingVariance(0.15f)
            .specularAntiAliasingThreshold(0.20f)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.BENT_NORMALS)
            .name("VZoneMedalStandardPBR")
            .shading(MaterialBuilder.Shading.LIT)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallic")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "reflectance")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoat")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoatRoughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "woodGrainStrength")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "emissiveColor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 col = materialParams.baseColor;
                    float rough = materialParams.roughness;
                    if (materialParams.woodGrainStrength > 0.01) {
                        float3 wp = getWorldPosition();
                        float warp = sin(wp.y * 14.0 + wp.z * 7.5) * 0.45 + sin(wp.z * 32.0) * 0.18;
                        float ring = sin((wp.z * 56.0 + wp.y * 6.0 + warp * 4.2)) * 0.5 + 0.5;
                        float fine = sin(wp.z * 210.0 + wp.y * 18.0) * 0.5 + 0.5;
                        float grain = (ring * 0.72 + fine * 0.28) - 0.5;
                        float g = materialParams.woodGrainStrength;
                        col *= (1.0 + grain * 0.28 * g);
                        rough = clamp(rough - grain * 0.09 * g, 0.18, 0.65);
                    }
                    material.baseColor.rgb = col;
                    material.metallic = materialParams.metallic;
                    material.roughness = rough;
                    material.reflectance = materialParams.reflectance;
                    material.clearCoat = materialParams.clearCoat;
                    material.clearCoatRoughness = materialParams.clearCoatRoughness;
                    material.emissive = float4(
                        materialParams.emissiveColor.rgb * materialParams.emissiveColor.a,
                        0.0
                    );
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneMedalStandardPBR")
    }

    private fun buildCellophaneWrapperMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.SIMPLE)
            .name("VZoneCandyCellophane")
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "tintColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "opacity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "fresnelBoost")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "emissiveColor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 n = normalize(getWorldNormalVector());
                    float3 v = normalize(getWorldViewVector());
                    float3 wp = getWorldPosition();
                    float ndotv = clamp(abs(dot(n, v)), 0.0, 1.0);
                    float om = 1.0 - ndotv;
                    float fresnel = om * om * om;
                    // Subtle diagonal crinkled-cellophane film shimmer (authentic stretched polythene highlights!)
                    float crinkle = sin(wp.x * 360.0 + wp.y * 190.0 + sin(wp.z * 280.0) * 1.4) * 0.5 + 0.5;
                    float alpha = clamp(materialParams.opacity + fresnel * materialParams.fresnelBoost + crinkle * 0.05, 0.20, 0.84);
                    // Crisp glossy white-sheen grazing Fresnel edge while keeping translucent jewel core clear!
                    float3 rgb = mix(materialParams.tintColor, materialParams.tintColor * 0.45 + float3(0.55), fresnel * 0.52 + crinkle * 0.06);
                    material.baseColor = float4(rgb * alpha, alpha);
                    material.metallic = 0.03;
                    material.roughness = clamp(0.030 + crinkle * 0.025, 0.025, 0.075);
                    material.reflectance = 1.0;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.020;
                    material.emissive = float4(
                        materialParams.emissiveColor.rgb * materialParams.emissiveColor.a,
                        0.0
                    );
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneCandyCellophane")
    }

    private fun buildClearAcrylicChuteMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.SIMPLE)
            .name("VZoneClearAcrylicChute")
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .doubleSided(true)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "tintColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "opacity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "fresnelBoost")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float3 n = normalize(getWorldNormalVector());
                    float3 v = normalize(getWorldViewVector());
                    float ndotv = clamp(abs(dot(n, v)), 0.0, 1.0);
                    float om = 1.0 - ndotv;
                    float fresnel = om * om * om * om;
                    float alpha = clamp(materialParams.opacity + fresnel * materialParams.fresnelBoost, 0.05, 0.52);
                    float3 rgb = mix(materialParams.tintColor, float3(0.95, 0.98, 1.0), fresnel * 0.55);
                    material.baseColor = float4(rgb * alpha, alpha);
                    material.metallic = 0.02;
                    material.roughness = 0.04;
                    material.reflectance = 1.0;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.02;
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneClearAcrylicChute")
    }

    private fun buildLedConsoleStripMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .name("VZoneMedalLedConsole")
            .shading(MaterialBuilder.Shading.LIT)
            .require(MaterialBuilder.VertexAttribute.UV0)
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "ledMap"
            )
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "glowGain")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float3 tex = texture(materialParams_ledMap, uv).rgb;
                    float lum = dot(tex, float3(0.299, 0.587, 0.114));
                    // Dark gloss acrylic smoked display face with self-lit glowing red/amber 7-segment LEDs
                    material.baseColor.rgb = max(tex * 0.25, float3(0.015, 0.018, 0.024));
                    material.metallic = 0.04;
                    material.roughness = 0.06;
                    material.reflectance = 0.96;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.02;
                    float ledMask = smoothstep(0.06, 0.26, lum);
                    material.emissive = float4(tex * materialParams.glowGain * ledMask, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneMedalLedConsole")
    }

    private fun createFromPackage(pkg: MaterialPackage, label: String): Material {
        check(pkg.isValid) { "Failed to compile Filament runtime material: $label" }
        val buf = pkg.buffer
        return Material.Builder()
            .payload(buf, buf.remaining())
            .build(engine)
    }
}
