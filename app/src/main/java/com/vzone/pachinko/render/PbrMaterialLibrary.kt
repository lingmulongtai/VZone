package com.vzone.pachinko.render

import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.filamat.MaterialBuilder
import com.google.android.filament.filamat.MaterialPackage

/**
 * Compiles and manages runtime PBR materials via filamat-android for the flagship VZone machine:
 * - Standard metallic/clearcoat PBR (chrome steel balls, polished brass pins, brushed steel rails,
 *   gold yakumono crown, faceted windmills, obsidian cabinet bezel)
 * - Textured clearcoat dark acrylic board plate
 * - Physical transparent tempered front glass with subtle Fresnel reflections
 * - HDR emissive LED strip & V-Zone / Heso ring glow feeding Filament Bloom
 */
class PbrMaterialLibrary(private val engine: Engine) {

    private val pbrMaterial: Material
    private val boardTexturedMaterial: Material
    private val lcdScreenMaterial: Material
    private val glassMaterial: Material
    private val clearAcrylicMaterial: Material
    private val ledEmissiveMaterial: Material
    private val ballTrailMaterial: Material
    private val ballContactShadowMaterial: Material

    val chromeBall: MaterialInstance
    val brassPin: MaterialInstance
    val brassInochiPin: MaterialInstance
    val steelRail: MaterialInstance
    val innerRail: MaterialInstance
    val yakumonoAcrylic: MaterialInstance
    val yakumonoGold: MaterialInstance
    val giantGimmick: MaterialInstance
    val gimmickCrystalGem: MaterialInstance
    val crystalSideJewel: MaterialInstance
    val hesoOpticalLens: MaterialInstance
    val attackerFlap: MaterialInstance
    val topCrown: MaterialInstance
    val windmillBlade: MaterialInstance
    val vGateBlade: MaterialInstance
    val pocketHeso: MaterialInstance
    val pocketVZone: MaterialInstance
    val pocketSide: MaterialInstance
    val pocketOut: MaterialInstance
    val cabinetBezel: MaterialInstance
    val kruunDish: MaterialInstance
    val kruunHolesTrim: MaterialInstance
    val stageDeck: MaterialInstance
    val pinHighlightRing: MaterialInstance
    // GRAPHICA Full-Body 3D Cabinet & Right-Highway Materials
    val cabinetChassisObsidian: MaterialInstance
    val opticalBoreBlack: MaterialInstance
    val upperBallTrayMetal: MaterialInstance
    val upperTrayClearGuard: MaterialInstance
    val ballTrail: MaterialInstance
    val ballContactShadow: MaterialInstance
    val graphicaPearlWhite: MaterialInstance
    val graphicaMatteBlack: MaterialInstance
    val graphicaChromeHardware: MaterialInstance
    val graphicaUpperGold: MaterialInstance
    val crystalPushHousing: MaterialInstance
    val crystalPushCoreLed: MaterialInstance
    val crystalPushCap: MaterialInstance
    val graphicaHandleKnob: MaterialInstance
    val throughGateNeon: MaterialInstance
    val denchuWing: MaterialInstance
    val starVLamp: MaterialInstance
    val dualShutter: MaterialInstance
    val parlorIslandFrame: MaterialInstance
    val sparkShard: MaterialInstance
    val boardPlate: MaterialInstance
    val lcdScreen: MaterialInstance
    val frontGlass: MaterialInstance
    val ledStrips: MaterialInstance

    private var idleLedA = floatArrayOf(0.52f, 0.84f, 1.0f)
    private var idleLedB = floatArrayOf(0.92f, 0.44f, 1.0f)
    private var idlePushCore = floatArrayOf(0.74f, 0.84f, 1.0f)

    init {
        MaterialBuilder.init()
        try {
            pbrMaterial = buildStandardPbrMaterial()
            boardTexturedMaterial = buildTexturedBoardMaterial()
            lcdScreenMaterial = buildCenterLcdMaterial()
            glassMaterial = buildFrontGlassMaterial()
            clearAcrylicMaterial = buildClearAcrylicMaterial()
            ledEmissiveMaterial = buildLedEmissiveMaterial()
            ballTrailMaterial = buildBallTrailMaterial()
            ballContactShadowMaterial = buildBallContactShadowMaterial()
        } finally {
            MaterialBuilder.shutdown()
        }

        // 1. Photoreal machined liquid-mirror chrome steel ball (SUJ2 bearing steel, ZERO fake emissive!)
        chromeBall = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.96f, 0.975f, 1.0f)
            setParameter("metallic", 1.0f)
            setParameter("roughness", 0.045f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.60f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 2. Machined lathe-turned C3604 brass nail (pure metallic Cycles optics, zero flat self-glow!)
        //    Roughness 0.145 catches broad overhead studio softbox lobes cleanly across every 3.6 mm turned cap!
        brassPin = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 1.0f, 0.84f, 0.38f)
            setParameter("metallic", 0.99f)
            setParameter("roughness", 0.145f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.55f)
            setParameter("clearCoatRoughness", 0.055f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 3. Mirror-polished warm 24K brass for 命釘 (Inochi-kugi) start-gate pair
        brassInochiPin = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 1.0f, 0.88f, 0.44f)
            setParameter("metallic", 1.0f)
            setParameter("roughness", 0.115f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.65f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 4. Outer chrome-steel guide rail
        steelRail = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.80f, 0.84f, 0.90f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.9f)
            setParameter("clearCoat", 0.30f)
            setParameter("clearCoatRoughness", 0.10f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 5. Inner gunmetal-chrome rail
        innerRail = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.58f, 0.64f, 0.74f)
            setParameter("metallic", 0.92f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.25f)
            setParameter("clearCoatRoughness", 0.12f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 6. Central Yakumono dark smoked acrylic + ruby tint
        yakumonoAcrylic = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.18f, 0.06f, 0.12f)
            setParameter("metallic", 0.25f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.25f, 0.03f, 0.09f, 0.25f)
        }

        // 7. Ornate V-Crown brushed champagne gold
        yakumonoGold = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.95f, 0.74f, 0.26f)
            setParameter("metallic", 0.98f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.35f, 0.22f, 0.03f, 0.25f)
        }

        // 7b. Giant sculpted 3D drop-down Oni-V gimmick (high-gloss champagne gold + subtle crimson gleam)
        giantGimmick = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.98f, 0.78f, 0.28f)
            setParameter("metallic", 0.98f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.92f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.85f, 0.24f, 0.12f, 0.12f)
        }

        // 7b2. Dedicated Chromatic Articulated Crystal Wing PBR Material (high facet contrast, zero ACES white-clip!)
        gimmickCrystalGem = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.12f, 0.44f, 0.86f)
            setParameter("metallic", 0.68f)
            setParameter("roughness", 0.06f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 0.16f, 0.58f, 1.0f, 0.24f)
        }

        // 7b3. Separate Swarovski-Cut Side-Frame Diamond & START 16-Facet Gemstone Material
        // (Higher metallic facet contrast + restrained emissive so crisp crystal cuts NEVER blow out during SP!)
        crystalSideJewel = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.10f, 0.42f, 0.82f)
            setParameter("metallic", 0.78f)
            setParameter("roughness", 0.05f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 0.16f, 0.62f, 1.0f, 0.18f)
        }

        // 7b4. Dedicated Curved Optical IR Sensor Lens Dome inside the Velvet-Black Heso Drop-Chute Bore
        // (Optical glass clearcoat glint at idle; pulses vivid laser flash the instant a physical 11mm ball triggers Heso!)
        hesoOpticalLens = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.12f, 0.48f, 0.88f)
            setParameter("metallic", 0.28f)
            setParameter("roughness", 0.03f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.01f)
            setParameter("emissiveColor", 0.18f, 0.72f, 1.0f, 0.28f)
        }

        // 7c. Motorized lower-right Attacker flap (machined brushed gold alloy)
        attackerFlap = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.94f, 0.72f, 0.24f)
            setParameter("metallic", 0.95f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 0.72f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.85f, 0.52f, 0.12f, 0.08f)
        }

        // 7d. Heavy 3D parlor top speaker crown & side pillars (anodized gunmetal-obsidian chrome, NEVER washed out!)
        topCrown = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.12f, 0.13f, 0.19f)
            setParameter("metallic", 0.92f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.85f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 8. Faceted jewel-like crystal acrylic windmill turbine (風車 — ultra-glossy optical sheen!)
        windmillBlade = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.22f, 0.84f, 0.98f)
            setParameter("metallic", 0.22f)
            setParameter("roughness", 0.06f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.025f)
            setParameter("emissiveColor", 0.06f, 0.36f, 0.58f, 0.30f)
        }

        // 9. Oscillating V-Gate jewel crimson/gold blade
        vGateBlade = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.98f, 0.24f, 0.38f)
            setParameter("metallic", 0.65f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.85f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.85f, 0.12f, 0.24f, 0.55f)
        }

        // 10. Pocket cups (Heso ruby, V-Zone radiant gold, Side cyan, Out dark steel)
        pocketHeso = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.88f, 0.12f, 0.28f)
            setParameter("metallic", 0.72f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.9f)
            setParameter("clearCoat", 0.8f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.95f, 0.14f, 0.30f, 0.55f)
        }
        pocketVZone = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 1.0f, 0.78f, 0.22f)
            setParameter("metallic", 0.95f)
            setParameter("roughness", 0.10f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.9f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 1.0f, 0.68f, 0.12f, 1.35f)
        }
        pocketSide = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.14f, 0.62f, 0.86f)
            setParameter("metallic", 0.75f)
            setParameter("roughness", 0.18f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.7f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.08f, 0.45f, 0.75f, 0.40f)
        }
        pocketOut = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.12f, 0.14f, 0.19f)
            setParameter("metallic", 0.65f)
            setParameter("roughness", 0.38f)
            setParameter("reflectance", 0.5f)
            setParameter("clearCoat", 0.15f)
            setParameter("clearCoatRoughness", 0.25f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11. Luxury obsidian-anodized cabinet frame bezel
        cabinetBezel = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.055f, 0.065f, 0.095f)
            setParameter("metallic", 0.85f)
            setParameter("roughness", 0.26f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.65f)
            setParameter("clearCoatRoughness", 0.10f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11b. Smoked crystal-champagne 3-hole Kruun saucer dish
        kruunDish = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.14f, 0.10f, 0.18f)
            setParameter("metallic", 0.72f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 0.95f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.35f, 0.18f, 0.06f, 0.18f)
        }

        // 11c. Brushed champagne-gold / platinum Kruun 3-hole collar trim
        kruunHolesTrim = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.96f, 0.78f, 0.32f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.85f, 0.56f, 0.12f, 0.45f)
        }

        // 11d. Sleek smoked-sapphire metallic Lower Stage deck
        stageDeck = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.12f, 0.22f, 0.34f)
            setParameter("metallic", 0.82f)
            setParameter("roughness", 0.20f)
            setParameter("reflectance", 0.90f)
            setParameter("clearCoat", 0.75f)
            setParameter("clearCoatRoughness", 0.08f)
            setParameter("emissiveColor", 0.06f, 0.32f, 0.55f, 0.22f)
        }

        // 11e. Nail Lab 0.1mm glowing saturated cyan pin highlight ring (tuned below ACES white clip!)
        pinHighlightRing = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.0f, 0.86f, 1.0f)
            setParameter("metallic", 0.15f)
            setParameter("roughness", 0.18f)
            setParameter("reflectance", 0.8f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.08f)
            setParameter("emissiveColor", 0.0f, 0.85f, 1.0f, 1.05f)
        }

        // 11e2. Permanent Dark Anodized Obsidian for Chassis Box & Lower Speaker Skirt (NEVER recolored neon!)
        cabinetChassisObsidian = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.045f, 0.050f, 0.068f)
            setParameter("metallic", 0.65f)
            setParameter("roughness", 0.34f)
            setParameter("reflectance", 0.72f)
            setParameter("clearCoat", 0.25f)
            setParameter("clearCoatRoughness", 0.16f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11e2b. Dedicated Ultra-Matte Pitch-Black Optical Drop-Chute Bore (Codex P1: zero metallic/gray bounce!)
        opticalBoreBlack = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.010f, 0.012f, 0.016f)
            setParameter("metallic", 0.0f)
            setParameter("roughness", 0.96f)
            setParameter("reflectance", 0.04f)
            setParameter("clearCoat", 0.0f)
            setParameter("clearCoatRoughness", 0.90f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11e3. Smoked Dark Gunmetal Steel for Real 3D Upper Ball Tray (makes chrome balls POP with contrast!)
        upperBallTrayMetal = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.07f, 0.09f, 0.13f)
            setParameter("metallic", 0.92f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.55f)
            setParameter("clearCoatRoughness", 0.08f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11e4. Smoked Crystal Translucent Acrylic Front Guard Rail for 3D Upper Ball Tray!
        upperTrayClearGuard = clearAcrylicMaterial.createInstance().apply {
            setParameter("tintColor", 0.74f, 0.84f, 0.98f)
            setParameter("opacity", 0.24f)
        }

        // 11e5. True Feathered Translucent Motion-Blur Streak (delicate optical blur, zero opaque cone!)
        ballTrail = ballTrailMaterial.createInstance().apply {
            setParameter("trailColor", 0.88f, 0.95f, 1.0f)
            setParameter("trailAlpha", 0.30f)
        }

        // 11e6. Photoreal Per-Ball Contact Shadow (grounds every 11 mm steel ball onto the acrylic playfield!)
        ballContactShadow = createBallContactShadowInstance()

        // 11f. GRAPHICA Iconic Glossy Pearl-White / Metallic Automotive Clearcoat Lower Armor
        graphicaPearlWhite = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.92f, 0.94f, 0.98f)
            setParameter("metallic", 0.24f)
            setParameter("roughness", 0.15f)
            setParameter("reflectance", 0.98f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11g. GRAPHICA Anodized High-Gloss Armor Accent Inlays (never flat plastic!)
        graphicaMatteBlack = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.045f, 0.052f, 0.068f)
            setParameter("metallic", 0.78f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 0.92f)
            setParameter("clearCoat", 0.92f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11h. Stainless Mirror Chrome Hinges, Portal Ring & Hardware
        graphicaChromeHardware = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.88f, 0.91f, 0.96f)
            setParameter("metallic", 1.0f)
            setParameter("roughness", 0.11f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11i. Electroplated Metallic Upper Frame Wings (refined roughness 0.19 prevents corner white-clip!)
        graphicaUpperGold = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.84f, 0.68f, 0.30f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.19f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.92f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11j. Optical Clear Polycarbonate PUSH Tower Housing (crisp crystal clarity — zero chalky haze!)
        crystalPushHousing = clearAcrylicMaterial.createInstance().apply {
            setParameter("tintColor", 0.78f, 0.90f, 1.0f)
            setParameter("opacity", 0.09f)
        }

        // 11k. Internal Glowing Prism Core inside 3D Crystal PUSH Tower (Ice White -> Blinding Crimson 先バレ!)
        crystalPushCoreLed = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.92f, 0.95f, 1.0f)
            setParameter("metallic", 0.45f)
            setParameter("roughness", 0.08f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.03f)
            setParameter("emissiveColor", 0.78f, 0.86f, 1.0f, 1.9f)
        }

        // 11l. Precision CNC-Machined Gunmetal-Chrome 3D PUSH Cap (high metallic contrast + deep recess shadows!)
        crystalPushCap = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.62f, 0.66f, 0.74f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.96f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.65f, 0.78f, 1.0f, 0.02f)
        }

        // 11m. Iconic Bottom-Right Pearl-White & Chrome Rotary Handle Knob
        graphicaHandleKnob = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.93f, 0.95f, 0.98f)
            setParameter("metallic", 0.25f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11n. Right-Highway Glowing Cyan/Gold Through-Gate Neon Arch
        throughGateNeon = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.26f, 0.92f, 1.0f)
            setParameter("metallic", 0.45f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.9f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.22f, 0.88f, 1.0f, 1.45f)
        }

        // 11o. Motorized Right-Highway Denchu Wing (Vibrant Magenta-Gold)
        denchuWing = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.96f, 0.24f, 0.78f)
            setParameter("metallic", 0.75f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.85f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.95f, 0.18f, 0.74f, 0.45f)
        }

        // 11p. Bottom-Right 3D Crystal Star V-Lamp (explodes crimson-white on 3000/6000 BONUS!)
        starVLamp = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.95f, 0.96f, 1.0f)
            setParameter("metallic", 0.35f)
            setParameter("roughness", 0.10f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.03f)
            setParameter("emissiveColor", 0.85f, 0.88f, 1.0f, 0.35f)
        }

        // 11q. Heavy Forged Aerospace Metallic 3D Dual Sliding Shutters (inside LCD opening!)
        dualShutter = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.16f, 0.15f, 0.22f)
            setParameter("metallic", 0.94f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.98f)
            setParameter("clearCoat", 0.90f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.95f, 0.20f, 0.42f, 0.18f)
        }

        // 11r. Tokyo Parlor Island Side Dividers (brushed gunmetal-obsidian steel framing the machine)
        parlorIslandFrame = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.06f, 0.07f, 0.11f)
            setParameter("metallic", 0.86f)
            setParameter("roughness", 0.28f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.12f)
            setParameter("emissiveColor", 0.08f, 0.14f, 0.28f, 0.06f)
        }

        // 11s. Real-time 3D GPU Spark Shards bursting from pins, Through-Gate, Attacker, PUSH & Gimmick!
        sparkShard = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 1.0f, 0.92f, 0.55f)
            setParameter("metallic", 0.2f)
            setParameter("roughness", 0.1f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.5f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 1.0f, 0.84f, 0.32f, 5.2f)
        }

        // 12. Laminated clearcoat acrylic & brushed-foil playfield backplate (セル盤面)
        boardPlate = boardTexturedMaterial.createInstance().apply {
            setParameter("roughness", 0.34f)
            setParameter("metallic", 0.06f)
            setParameter("clearCoat", 0.86f)
            setParameter("clearCoatRoughness", 0.055f)
        }

        // 12b. Live 60 FPS Center OLED/IPS Pachinko LCD Panel embedded behind glass & steel balls!
        lcdScreen = lcdScreenMaterial.createInstance().apply {
            setParameter("brightness", 1.16f)
        }

        // 13. Front tempered glass pane (crisp subtle specular reflection streaks, zero milky haze)
        frontGlass = glassMaterial.createInstance().apply {
            setParameter("glassTint", 0.84f, 0.93f, 1.0f)
            setParameter("baseOpacity", 0.012f)
        }

        // 14. Dynamic HDR emissive LED light bars (5-mode synchronized choreography!)
        ledStrips = ledEmissiveMaterial.createInstance().apply {
            setParameter("ledColorA", 0.12f, 0.74f, 1.0f)
            setParameter("ledColorB", 0.96f, 0.24f, 0.46f)
            setParameter("ledIntensity", 2.4f)
            setParameter("ledPhase", 0.0f)
            setParameter("ledPattern", 0.0f)
        }
    }

    fun createBallContactShadowInstance(): MaterialInstance =
        ballContactShadowMaterial.createInstance().apply {
            setParameter("shadowColor", 0.012f, 0.014f, 0.022f)
            setParameter("shadowOpacity", 0.78f)
            setParameter("shadowSoftness", 1.0f)
            setParameter("shadowOffset", -0.09f, -0.19f)
        }

    fun bindBoardTexture(texture: Texture) {
        val sampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE
        )
        boardPlate.setParameter("albedoMap", texture, sampler)
    }

    fun bindLcdTexture(texture: Texture) {
        val sampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE
        )
        lcdScreen.setParameter("lcdMap", texture, sampler)
    }

    fun applyMachineTheme(theme: com.vzone.pachinko.game.CabinetThemeColors) {
        val ap = theme.armorPrimary
        val aa = theme.armorAccent
        val uf = theme.upperFrame
        val gm = theme.gimmickMetal
        val hk = theme.handleKnob
        val tc = theme.throughColor
        val dc = theme.denchuColor
        val hc = theme.hesoColor

        graphicaPearlWhite.setParameter("baseColor", ap[0], ap[1], ap[2])
        // Automotive pearl clearcoat + glossy anodized metallic lower armor (eliminates flat-plastic feel!)
        val isPearlWhite = ap[0] > 0.85f && ap[1] > 0.85f && ap[2] > 0.85f
        val primaryMetallic = if (isPearlWhite) 0.42f else if (ap[0] > 0.85f && ap[2] < 0.4f) 0.95f else 0.78f
        val primaryRoughness = if (isPearlWhite) 0.12f else 0.15f
        graphicaPearlWhite.setParameter("metallic", primaryMetallic)
        graphicaPearlWhite.setParameter("roughness", primaryRoughness)
        graphicaPearlWhite.setParameter("clearCoat", 1.0f)
        graphicaPearlWhite.setParameter("clearCoatRoughness", 0.04f)

        // Cycle 12: Deep automotive candy-metallic clearcoat inlays (ZERO flat self-emission so real shadows & bevels carve depth!)
        graphicaMatteBlack.setParameter("baseColor", aa[0] * 0.50f, aa[1] * 0.50f, aa[2] * 0.50f)
        graphicaMatteBlack.setParameter("metallic", 0.88f)
        graphicaMatteBlack.setParameter("roughness", 0.19f)
        graphicaMatteBlack.setParameter("clearCoat", 1.0f)
        graphicaMatteBlack.setParameter("clearCoatRoughness", 0.03f)
        graphicaMatteBlack.setParameter("emissiveColor", 0f, 0f, 0f, 0f)

        // Clamp upper frame gold/platinum base slightly <= 0.86 so corners keep rich metallic shading without white-clip!
        graphicaUpperGold.setParameter(
            "baseColor",
            (uf[0] * 0.85f).coerceAtMost(0.86f),
            (uf[1] * 0.85f).coerceAtMost(0.86f),
            (uf[2] * 0.85f).coerceAtMost(0.86f)
        )
        giantGimmick.setParameter("baseColor", gm[0], gm[1], gm[2])
        // Deep chromatic jewel baseColors contrasting richly against the gold skeleton with crisp specular facets
        gimmickCrystalGem.setParameter("baseColor", theme.ledIdleA[0] * 0.76f, theme.ledIdleA[1] * 0.76f, theme.ledIdleA[2] * 0.76f)
        gimmickCrystalGem.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.24f)
        crystalSideJewel.setParameter("baseColor", theme.ledIdleA[0] * 0.68f, theme.ledIdleA[1] * 0.68f, theme.ledIdleA[2] * 0.68f)
        crystalSideJewel.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.18f)
        hesoOpticalLens.setParameter("baseColor", theme.ledIdleA[0] * 0.62f, theme.ledIdleA[1] * 0.62f, theme.ledIdleA[2] * 0.62f)
        hesoOpticalLens.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.28f)
        yakumonoGold.setParameter("baseColor", uf[0], uf[1], uf[2])
        graphicaHandleKnob.setParameter("baseColor", hk[0], hk[1], hk[2])

        // P1-3: Theme ALL playfield hardware (Through, Denchu, Heso, Windmill, Side Pocket, Yakumono, Shutters!) per machine!
        throughGateNeon.setParameter("baseColor", tc[0], tc[1], tc[2])
        denchuWing.setParameter("baseColor", dc[0], dc[1], dc[2])
        pocketHeso.setParameter("baseColor", hc[0] * 0.78f, hc[1] * 0.78f, hc[2] * 0.78f)
        pocketHeso.setParameter("metallic", 0.86f)
        pocketHeso.setParameter("roughness", 0.14f)
        yakumonoAcrylic.setParameter("baseColor", uf[0] * 0.24f + 0.04f, uf[1] * 0.24f + 0.04f, uf[2] * 0.24f + 0.05f)
        yakumonoAcrylic.setParameter("emissiveColor", tc[0], tc[1], tc[2], 0.08f)
        windmillBlade.setParameter("baseColor", tc[0], tc[1], tc[2])
        windmillBlade.setParameter("emissiveColor", tc[0], tc[1], tc[2], 0.22f)
        pocketSide.setParameter("baseColor", tc[0] * 0.85f, tc[1] * 0.85f, tc[2] * 0.85f)
        pocketSide.setParameter("emissiveColor", tc[0], tc[1], tc[2], 0.24f)
        dualShutter.setParameter("baseColor", uf[0] * 0.28f + 0.08f, uf[1] * 0.28f + 0.08f, uf[2] * 0.28f + 0.10f)
        dualShutter.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.22f)

        idleLedA = theme.ledIdleA
        idleLedB = theme.ledIdleB
        idlePushCore = theme.pushCoreIdle
    }

    fun updateDynamicLights(
        timeSec: Float,
        hesoGlow: Float,
        vZoneGlow: Float,
        kruunGlow: Float,
        feverActive: Boolean,
        sakiBareFlash: Float,
        gimmickDropProgress: Float = 0f,
        attackerOpen: Boolean = false,
        throughGlow: Float = 0f,
        denchuOpen: Boolean = false,
        denchuGlow: Float = 0f,
        pushPromptActive: Boolean = false,
        vLampLit: Boolean = false,
        rightShootGuided: Boolean = false,
        rainbowStrobe: Boolean = false,
        hotSpin: Boolean = false
    ) {
        // Animate GRAPHICA 20-prism LED wings & diamond crystal lenses smoothly (LIVE reaction on SP_REACH / hotSpin!)
        val pulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 14f)
        val hueR = 0.55f + 0.45f * kotlin.math.sin(timeSec * 8.5f)
        val hueG = 0.55f + 0.45f * kotlin.math.sin(timeSec * 8.5f + 2.094f)
        val hueB = 0.55f + 0.45f * kotlin.math.sin(timeSec * 8.5f + 4.188f)
        when {
            sakiBareFlash > 0.05f -> {
                ledStrips.setParameter("ledColorA", 1.0f, 0.04f, 0.12f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.32f, 0.08f)
                ledStrips.setParameter("ledIntensity", 3.8f + 6.8f * sakiBareFlash)
                ledStrips.setParameter("ledPhase", timeSec * 11.5f)
                ledStrips.setParameter("ledPattern", 4.0f)
            }
            rainbowStrobe -> {
                ledStrips.setParameter("ledColorA", hueR, hueG, hueB)
                ledStrips.setParameter("ledColorB", hueB, hueR, hueG)
                ledStrips.setParameter("ledIntensity", 5.6f + 3.4f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 12.0f)
                ledStrips.setParameter("ledPattern", 4.0f)
            }
            pushPromptActive -> {
                ledStrips.setParameter("ledColorA", 1.0f, 0.12f, 0.28f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.82f, 0.16f)
                ledStrips.setParameter("ledIntensity", 4.6f + 3.0f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 8.5f)
                ledStrips.setParameter("ledPattern", 2.0f)
            }
            hotSpin -> {
                // Cycle 11: Rapid directional crimson-gold racing wave across all 20 prism LEDs + side diamonds!
                ledStrips.setParameter("ledColorA", 1.0f, 0.06f, 0.14f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.84f, 0.10f)
                ledStrips.setParameter("ledIntensity", 5.4f + 2.6f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 9.8f)
                ledStrips.setParameter("ledPattern", 3.0f)
            }
            feverActive -> {
                ledStrips.setParameter("ledColorA", 1.0f, 0.72f + 0.24f * pulse, 0.14f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.16f, 0.68f)
                ledStrips.setParameter("ledIntensity", 4.8f + 2.6f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 7.2f)
                ledStrips.setParameter("ledPattern", 4.0f)
            }
            hesoGlow > 0.12f || throughGlow > 0.12f -> {
                // Heso / Through entry bright upward prism ripple!
                val ripple = maxOf(hesoGlow, throughGlow)
                ledStrips.setParameter("ledColorA", idleLedA[0], idleLedA[1], idleLedA[2])
                ledStrips.setParameter("ledColorB", 1.0f, 0.88f, 0.36f)
                ledStrips.setParameter("ledIntensity", 2.2f + ripple * 3.6f)
                ledStrips.setParameter("ledPhase", timeSec * 6.4f)
                ledStrips.setParameter("ledPattern", 1.0f)
            }
            else -> {
                val breathe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 1.9f)
                ledStrips.setParameter("ledColorA", idleLedA[0], idleLedA[1], idleLedA[2])
                ledStrips.setParameter("ledColorB", idleLedB[0], idleLedB[1], idleLedB[2])
                ledStrips.setParameter("ledIntensity", 1.65f + 0.55f * breathe + hesoGlow * 2.4f)
                ledStrips.setParameter("ledPhase", timeSec * 0.9f)
                ledStrips.setParameter("ledPattern", 0.0f)
            }
        }

        // HERO 3D CRYSTAL PUSH TOWER CORE LED:
        // Core blazes vividly underneath, while CNC PUSH Cap stays sculptural chrome (low emissive <= 0.24)
        when {
            sakiBareFlash > 0.04f -> {
                crystalPushCoreLed.setParameter("emissiveColor", 1.0f, 0.04f, 0.14f, 3.4f + 7.2f * sakiBareFlash)
                crystalPushCap.setParameter("emissiveColor", 1.0f, 0.08f, 0.18f, 0.16f + 0.28f * sakiBareFlash)
            }
            rainbowStrobe -> {
                crystalPushCoreLed.setParameter("emissiveColor", hueR, hueG, hueB, 4.2f + 3.2f * pulse)
                crystalPushCap.setParameter("emissiveColor", hueB, hueR, hueG, 0.14f + 0.12f * pulse)
            }
            pushPromptActive -> {
                crystalPushCoreLed.setParameter("emissiveColor", 1.0f, 0.18f, 0.22f, 3.8f + 3.4f * pulse)
                crystalPushCap.setParameter("emissiveColor", 1.0f, 0.48f, 0.14f, 0.16f + 0.16f * pulse)
            }
            hotSpin -> {
                // Keep CNC engraving relief razor-sharp (restrained cap tint) while internal crystal core blazes crimson-gold!
                crystalPushCoreLed.setParameter("emissiveColor", 1.0f, 0.16f, 0.10f, 5.4f + 2.8f * pulse)
                crystalPushCap.setParameter("emissiveColor", 1.0f, 0.24f, 0.12f, 0.10f + 0.08f * pulse)
            }
            feverActive -> {
                crystalPushCoreLed.setParameter("emissiveColor", 1.0f, 0.74f, 0.18f, 2.8f + 2.2f * pulse)
                crystalPushCap.setParameter("emissiveColor", 1.0f, 0.62f, 0.18f, 0.10f + 0.08f * pulse)
            }
            else -> {
                val breathe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 2.2f)
                crystalPushCoreLed.setParameter("emissiveColor", idlePushCore[0], idlePushCore[1], idlePushCore[2], 1.65f + 0.55f * breathe)
                crystalPushCap.setParameter("emissiveColor", idlePushCore[0], idlePushCore[1], idlePushCore[2], 0.03f + 0.02f * breathe)
            }
        }

        // Dynamic Spark Shard color (gold-white normally -> electric rainbow during mega-bonus!)
        if (rainbowStrobe) {
            sparkShard.setParameter("emissiveColor", hueR, hueG, hueB, 6.2f)
        } else if (sakiBareFlash > 0.1f) {
            sparkShard.setParameter("emissiveColor", 1.0f, 0.22f, 0.34f, 6.4f)
        } else {
            sparkShard.setParameter("emissiveColor", 1.0f, 0.86f, 0.36f, 5.2f)
        }

        // Bottom-Right 3D Rotary Handle subtle highlight when Right-Shooting is guided!
        if (rightShootGuided) {
            graphicaHandleKnob.setParameter("emissiveColor", 1.0f, 0.42f, 0.18f, 0.18f + 0.22f * pulse)
        } else {
            graphicaHandleKnob.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // Right-Shooting Highway Stations: Machine-themed Through-Gate Neon, Denchu Wing, Attacker, Star V-Lamp!
        throughGateNeon.setParameter(
            "emissiveColor",
            if (throughGlow > 0.08f) 1.0f else idleLedA[0],
            if (throughGlow > 0.08f) 0.90f else idleLedA[1],
            if (throughGlow > 0.08f) 0.25f else idleLedA[2],
            1.15f + throughGlow * 5.0f + if (rightShootGuided) 0.85f * pulse else 0f
        )
        denchuWing.setParameter(
            "emissiveColor",
            idleLedB[0],
            if (denchuOpen) minOf(1f, idleLedB[1] + 0.25f * pulse) else idleLedB[1],
            idleLedB[2],
            (if (denchuOpen) 1.55f + 0.85f * pulse else 0.26f) + denchuGlow * 4.5f
        )
        if (attackerOpen) {
            attackerFlap.setParameter("emissiveColor", 1.0f, 0.68f, 0.14f, 0.52f + 0.35f * pulse)
        } else {
            attackerFlap.setParameter("emissiveColor", 0.35f, 0.24f, 0.08f, 0.05f)
        }
        starVLamp.setParameter(
            "emissiveColor",
            if (vLampLit || feverActive) 1.0f else 0.78f,
            if (vLampLit) 0.16f + 0.45f * pulse else 0.82f,
            if (vLampLit) 0.34f else 0.98f,
            if (vLampLit) 3.8f + 2.6f * pulse else if (feverActive) 1.8f + 1.0f * pulse else 0.28f
        )

        // Dynamic V-Zone & Yakumono gold trim
        val feverBaseV = if (feverActive) 2.8f else 1.15f
        pocketVZone.setParameter("emissiveColor", 1.0f, 0.74f, 0.16f, feverBaseV + vZoneGlow * 4.5f)
        yakumonoGold.setParameter("emissiveColor", 0.98f, 0.68f, 0.12f, (if (feverActive) 0.65f else 0.14f) + vZoneGlow * 1.8f)

        // Giant 3D Drop-Down Gimmick: crisp metallic bevels preserved + fiery HDR glow during hotSpin / SP Reach!
        val gPulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 16f)
        val gimmickEmissive = 0.06f + gimmickDropProgress * (0.48f + 0.28f * gPulse) +
            sakiBareFlash * 0.42f + if (hotSpin) 0.58f + 0.36f * gPulse else 0f
        giantGimmick.setParameter(
            "emissiveColor",
            1.0f,
            if (gimmickDropProgress > 0.35f || hotSpin) 0.58f + 0.22f * gPulse else 0.28f,
            if (feverActive) 0.16f + 0.22f * (1f - gPulse) else 0.10f,
            gimmickEmissive
        )
        // Chromatic HDR-restrained crystal materials so faceted edges & vivid cyan/sapphire saturation NEVER white-clip!
        if (rainbowStrobe) {
            gimmickCrystalGem.setParameter("emissiveColor", hueR, hueG, hueB, 1.85f)
            crystalSideJewel.setParameter("emissiveColor", hueR, hueG, hueB, 1.05f)
        } else {
            val wingGemBoost = (0.24f + gimmickDropProgress * 1.25f + sakiBareFlash * 0.72f +
                (if (hotSpin) 0.68f + 0.32f * gPulse else 0f) +
                (if (feverActive) 0.56f + 0.28f * gPulse else 0f)).coerceAtMost(1.75f)
            gimmickCrystalGem.setParameter("emissiveColor", idleLedA[0], idleLedA[1], idleLedA[2], wingGemBoost)

            val sideGemBoost = (0.18f + gimmickDropProgress * 0.65f + sakiBareFlash * 0.48f +
                (if (hotSpin) 0.38f + 0.22f * gPulse else 0f) +
                (if (feverActive) 0.42f + 0.20f * gPulse else 0f)).coerceAtMost(0.95f)
            crystalSideJewel.setParameter("emissiveColor", idleLedA[0], idleLedA[1], idleLedA[2], sideGemBoost)
        }

        // LCD subtle HDR brightness lift during climax/FEVER
        lcdScreen.setParameter(
            "brightness",
            if (feverActive) 1.32f else if (sakiBareFlash > 0.1f || hotSpin) 1.26f else 1.16f
        )

        // Dynamic Heso cup glow (restrained idle 0.12f so 5.14 mm deep concave optical bore stays shadowed & crisp!)
        val hBoost = 0.12f + hesoGlow * 3.6f + sakiBareFlash * 3.8f
        pocketHeso.setParameter("emissiveColor", idleLedA[0], idleLedA[1], idleLedA[2], hBoost)

        // Dynamic Optical IR Sensor Lens Dome pulse (crisp optical glint at idle -> bright laser burst on physical Heso entry!)
        val lensBurst = (0.28f + hesoGlow * 4.2f + sakiBareFlash * 2.4f).coerceAtMost(4.8f)
        if (hesoGlow > 0.15f) {
            hesoOpticalLens.setParameter("emissiveColor", 1.0f, 0.94f, 0.68f, lensBurst)
        } else {
            hesoOpticalLens.setParameter("emissiveColor", idleLedA[0], idleLedA[1], idleLedA[2], lensBurst)
        }
    }

    fun destroy() {
        val instances = listOf(
            chromeBall, brassPin, brassInochiPin, steelRail, innerRail,
            yakumonoAcrylic, yakumonoGold, giantGimmick, gimmickCrystalGem, crystalSideJewel, hesoOpticalLens, attackerFlap, topCrown,
            windmillBlade, vGateBlade,
            pocketHeso, pocketVZone, pocketSide, pocketOut,
            cabinetBezel, kruunDish, kruunHolesTrim, stageDeck, pinHighlightRing,
            cabinetChassisObsidian, opticalBoreBlack, upperBallTrayMetal, upperTrayClearGuard, ballTrail, ballContactShadow,
            graphicaPearlWhite, graphicaMatteBlack, graphicaChromeHardware, graphicaUpperGold,
            crystalPushHousing, crystalPushCoreLed, crystalPushCap, graphicaHandleKnob,
            throughGateNeon, denchuWing, starVLamp, dualShutter,
            parlorIslandFrame, sparkShard,
            boardPlate, lcdScreen, frontGlass, ledStrips
        )
        instances.forEach { engine.destroyMaterialInstance(it) }
        engine.destroyMaterial(pbrMaterial)
        engine.destroyMaterial(boardTexturedMaterial)
        engine.destroyMaterial(lcdScreenMaterial)
        engine.destroyMaterial(glassMaterial)
        engine.destroyMaterial(clearAcrylicMaterial)
        engine.destroyMaterial(ledEmissiveMaterial)
        engine.destroyMaterial(ballTrailMaterial)
        engine.destroyMaterial(ballContactShadowMaterial)
    }

    private fun buildStandardPbrMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .specularAntiAliasingVariance(0.15f)
            .specularAntiAliasingThreshold(0.20f)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.BENT_NORMALS)
            .name("VZoneStandardPBR")
            .shading(MaterialBuilder.Shading.LIT)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallic")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "reflectance")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoat")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoatRoughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "emissiveColor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    material.baseColor.rgb = materialParams.baseColor;
                    material.metallic = materialParams.metallic;
                    material.roughness = materialParams.roughness;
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
        return createFromPackage(pkg, "VZoneStandardPBR")
    }

    private fun buildTexturedBoardMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .specularAntiAliasingVariance(0.12f)
            .specularAntiAliasingThreshold(0.18f)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.BENT_NORMALS)
            .name("VZoneBoardPlate")
            .shading(MaterialBuilder.Shading.LIT)
            .require(VertexAttributeUv0())
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "albedoMap"
            )
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallic")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoat")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoatRoughness")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float4 tex = texture(materialParams_albedoMap, uv);
                    float3 col = pow(max(tex.rgb, float3(0.0)), float3(0.86)) * 1.16;
                    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
                    float maxC = max(col.r, max(col.g, col.b));
                    float minC = min(col.r, min(col.g, col.b));
                    float sat = (maxC > 0.001) ? ((maxC - minC) / maxC) : 0.0;

                    // Procedural silkscreen metallic foil & brushed gauge plate mask:
                    // Deep dark laminated acrylic nail beds stay low-metallic with glossy polycarbonate clearcoat,
                    // while brighter gold/platinum trim rings, gauge hairlines & brushed plates catch crisp metal sheen!
                    float foilMask = smoothstep(0.16, 0.54, lum);
                    float chromeSheen = smoothstep(0.44, 0.82, lum) * (1.0 - sat * 0.45);

                    // Fine horizontal brushed-metal micro-grain on foil plates + ultra-fine polycarbonate laminate texture
                    float brushFine = sin(uv.y * 1680.0 + sin(uv.x * 165.0) * 1.3) * 0.5 + 0.5;
                    float brushCoarse = sin(uv.y * 410.0 + uv.x * 22.0) * 0.5 + 0.5;
                    float brushGrain = (brushFine * 0.65 + brushCoarse * 0.35) - 0.5;
                    float acrylicMicro = sin(uv.x * 620.0) * sin(uv.y * 760.0) * 0.5;

                    // Subtle recessed perimeter ambient occlusion where the acrylic board seats inside the portal bezel
                    float2 centered = (uv - float2(0.5, 0.5)) * float2(1.0, 1.28037);
                    float portalRad = length(centered);
                    float rimAo = 1.0 - smoothstep(0.415, 0.486, portalRad) * 0.44;

                    material.baseColor.rgb = min(col * (1.0 + brushGrain * (0.048 * foilMask + 0.014)), float3(1.0));
                    material.metallic = clamp(materialParams.metallic + foilMask * 0.60 + chromeSheen * 0.18, 0.04, 0.86);
                    material.roughness = clamp(
                        mix(materialParams.roughness, 0.18, foilMask) + brushGrain * (0.055 * foilMask) + acrylicMicro * 0.016,
                        0.11,
                        0.50
                    );
                    material.reflectance = mix(0.64, 0.94, foilMask);
                    material.clearCoat = clamp(materialParams.clearCoat - foilMask * 0.14, 0.58, 0.96);
                    material.clearCoatRoughness = clamp(
                        materialParams.clearCoatRoughness + abs(acrylicMicro) * 0.014,
                        0.035,
                        0.14
                    );
                    material.ambientOcclusion = rimAo;
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneBoardPlate")
    }

    private fun buildCenterLcdMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneCenterLcd")
            .shading(MaterialBuilder.Shading.UNLIT)
            .require(VertexAttributeUv0())
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "lcdMap"
            )
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "brightness")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float4 tex = texture(materialParams_lcdMap, uv);
                    // Subtle OLED bevel vignette around outer 4% edge of the embedded LCD screen
                    float edgeX = smoothstep(0.0, 0.04, uv.x) * smoothstep(0.0, 0.04, 1.0 - uv.x);
                    float edgeY = smoothstep(0.0, 0.04, uv.y) * smoothstep(0.0, 0.04, 1.0 - uv.y);
                    float bezelMask = 0.55 + 0.45 * (edgeX * edgeY);
                    float3 col = tex.rgb * materialParams.brightness * bezelMask;
                    material.baseColor = float4(col, 1.0);
                    material.emissive = float4(col * 0.42, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneCenterLcd")
    }

    private fun buildFrontGlassMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneFrontGlass")
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "glassTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "baseOpacity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float2 centered = uv - float2(0.5, 0.5);
                    float rad = length(centered);
                    // True standard Schlick 5th-power Fresnel glass optics (F0 = 0.04 for tempered glass, UNLIT-safe!)
                    float3 viewDir = normalize(getWorldCameraPosition() - getWorldPosition());
                    float ndotv = clamp(abs(viewDir.z), 0.0, 1.0);
                    float om = 1.0 - ndotv;
                    float om2 = om * om;
                    float schlick = 0.04 + 0.96 * (om2 * om2 * om);
                    float viewFresnel = (schlick - 0.04) * 0.26;
                    // Gyro/camera-coupled Tokyo parlor overhead fluorescent ceiling bar specular reflection
                    float3 refl = reflect(-viewDir, float3(0.0, 0.0, 1.0));
                    float viewShift = refl.x * 0.22 + refl.y * 0.18;
                    float diag = uv.x * 0.72 + uv.y * 0.64;
                    float d1 = abs(diag - (0.94 + viewShift));
                    float bar1 = (1.0 - smoothstep(0.0, 0.048, d1)) * 0.068;
                    float d2 = abs(diag - (0.81 + viewShift));
                    float bar2 = (1.0 - smoothstep(0.0, 0.015, d2)) * 0.046;
                    // Grazing upper-arch specular sheen from parlor island overhead LED canopy
                    float canopySheen = smoothstep(0.28, 0.495, uv.y) * (1.0 - smoothstep(0.36, 0.50, rad)) * 0.028;
                    // Authentic soda-lime tempered glass green-cyan bevel edge refraction along 96-seg circular rim
                    float circleRim = smoothstep(0.455, 0.50, rad) * 0.125;
                    float edgeRefract = smoothstep(0.474, 0.498, rad) * 0.145;
                    float alpha = clamp(materialParams.baseOpacity + viewFresnel + bar1 + bar2 + canopySheen + circleRim + edgeRefract, 0.0, 0.26);
                    float3 edgeColor = float3(0.58, 0.96, 0.92);
                    float3 finalRgb = mix(materialParams.glassTint, edgeColor, clamp(edgeRefract * 4.5, 0.0, 0.85));
                    material.baseColor = float4(finalRgb * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneFrontGlass")
    }

    private fun buildClearAcrylicMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.SIMPLE)
            .name("VZoneClearAcrylic")
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "tintColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "opacity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float a = clamp(materialParams.opacity, 0.05, 0.85);
                    material.baseColor = float4(materialParams.tintColor * a, a);
                    material.metallic = 0.15;
                    material.roughness = 0.08;
                    material.reflectance = 1.0;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.03;
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneClearAcrylic")
    }

    private fun buildLedEmissiveMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneLedEmissive")
            .shading(MaterialBuilder.Shading.UNLIT)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "ledColorA")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "ledColorB")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "ledIntensity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "ledPhase")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "ledPattern")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float pat = materialParams.ledPattern;
                    float phase = materialParams.ledPhase;
                    // Default Mode 0: Smooth idle breathing gradient
                    float wave = 0.5 + 0.5 * sin(uv.x * 18.84955 + phase);
                    float energy = 1.0;
                    if (pat > 3.5) {
                        // Mode 4: FEVER / Rainbow / Saki-Bare high-energy cascading strobe wave
                        float c1 = 0.5 + 0.5 * sin(uv.x * 31.4159 - phase * 1.35 + uv.y * 6.28318);
                        float strobe = 0.72 + 0.28 * sin(phase * 2.4 + uv.x * 12.56637);
                        wave = c1;
                        energy = (0.68 + 0.62 * c1) * strobe;
                    } else if (pat > 2.5) {
                        // Mode 3: Hot SP Racing Gold/Crimson high-contrast traveling chevron pulse
                        float runner = 0.5 + 0.5 * sin(uv.x * 25.1327 - phase * 1.65);
                        float sharp = smoothstep(0.18, 0.88, runner);
                        wave = sharp;
                        energy = 0.42 + 0.95 * sharp;
                    } else if (pat > 1.5) {
                        // Mode 2: Reach / PUSH alternating theater chase across individual prism blocks
                        float alt = step(0.0, sin(uv.x * 37.6991 + phase * 1.2));
                        wave = alt;
                        energy = 0.55 + 0.65 * alt;
                    } else if (pat > 0.5) {
                        // Mode 1: Heso / Through entry bright upward prism ripple
                        float rip = 0.5 + 0.5 * sin(uv.x * 22.0 - phase * 1.4);
                        float crest = smoothstep(0.35, 0.95, rip);
                        wave = crest;
                        energy = 0.75 + 0.55 * crest;
                    }
                    float3 col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                    // Crisp optical light-guide prism flutes so LED wings never look flat blown-out white!
                    float flutes = 0.78 + 0.22 * sin(uv.x * 94.0);
                    float core = (0.64 + 0.36 * sin(uv.y * 3.14159)) * flutes * energy;
                    material.baseColor = float4(col * core, 1.0);
                    material.emissive = float4(col * core * materialParams.ledIntensity, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneLedEmissive")
    }

    /**
     * Feathered translucent optical motion-blur streak behind fast 11 mm chrome steel balls:
     * UV.x = 0 at tail -> 1 at leading ball edge; UV.y = 0.5 along center spine.
     * Smooth longitudinal falloff + Gaussian cross-section eliminates any opaque polygon/cursor edge!
     */
    private fun buildBallTrailMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneBallMotionBlur")
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "trailColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "trailAlpha")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float along = pow(clamp(uv.x, 0.0, 1.0), 2.1) * (1.0 - smoothstep(0.86, 1.0, uv.x));
                    float dy = (uv.y - 0.5) * 2.0;
                    float across = exp(-5.2 * dy * dy);
                    float specCore = exp(-18.0 * dy * dy) * along * 0.65;
                    float alpha = clamp((along * across * materialParams.trailAlpha) + specCore * 0.35, 0.0, 0.58);
                    float3 col = mix(materialParams.trailColor, float3(1.0, 0.96, 0.84), specCore);
                    material.baseColor = float4(col * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneBallMotionBlur")
    }

    /**
     * Soft dual-lobe radial contact shadow rendered on the acrylic playfield directly beneath each
     * 11 mm steel ball: tight contact-AO umbra directly under the touch point + softer penumbra
     * shifted along the key-light direction, fading smoothly as ball Z lifts off the board!
     */
    private fun buildBallContactShadowMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneBallContactShadow")
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .depthWrite(false)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "shadowColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "shadowOpacity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "shadowSoftness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "shadowOffset")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 p = (getUV0() - float2(0.5, 0.5)) * 2.0;
                    float soft = clamp(materialParams.shadowSoftness, 0.65, 2.2);

                    // 1. Tight physical contact-AO umbra right underneath the sphere's board contact point
                    float r2Core = dot(p, p);
                    float coreUmbra = exp(-6.8 * r2Core / soft);

                    // 2. Soft area-light penumbra shifted along key-light shadow projection
                    float2 pShift = p - materialParams.shadowOffset;
                    float r2Cast = dot(pShift, pShift);
                    float castPenumbra = exp(-3.4 * r2Cast / soft);

                    // Smooth radial edge taper guarantees alpha hits 0.0 cleanly before the quad boundary
                    float edgeFade = 1.0 - smoothstep(0.68, 0.98, length(p));
                    float shape = clamp(coreUmbra * 0.72 + castPenumbra * 0.56, 0.0, 1.0) * edgeFade;
                    float alpha = clamp(shape * materialParams.shadowOpacity, 0.0, 0.90);
                    material.baseColor = float4(materialParams.shadowColor * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneBallContactShadow")
    }

    private fun VertexAttributeUv0() = MaterialBuilder.VertexAttribute.UV0

    private fun createFromPackage(pkg: MaterialPackage, label: String): Material {
        check(pkg.isValid) { "Failed to compile Filament runtime material: $label" }
        val buf = pkg.buffer
        return Material.Builder()
            .payload(buf, buf.remaining())
            .build(engine)
    }
}
