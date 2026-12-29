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
    private val patoDomeMaterial: Material
    private val pushPrismCoreMaterial: Material
    private val ledEmissiveMaterial: Material
    private val ballTrailMaterial: Material
    private val ballContactShadowMaterial: Material
    private val pinCastShadowMaterial: Material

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
    // VZone Full-Body 3D Cabinet & Right-Highway Materials
    val cabinetChassisObsidian: MaterialInstance
    val opticalBoreBlack: MaterialInstance
    val upperBallTrayMetal: MaterialInstance
    val upperTrayClearGuard: MaterialInstance
    val ballTrail: MaterialInstance
    val ballContactShadow: MaterialInstance
    val pinCastShadow: MaterialInstance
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
    val parlorWalnutCounter: MaterialInstance
    val parlorSandChassis: MaterialInstance
    val parlorSandLed: MaterialInstance
    val parlorBanknote: MaterialInstance
    val parlorIcCard: MaterialInstance
    val parlorBeverageCan: MaterialInstance
    val parlorAcrylicPartition: MaterialInstance
    val parlorNeighborCabinet: MaterialInstance
    val parlorNeighborLed: MaterialInstance
    val parlorDolubakoCrate: MaterialInstance
    val parlorDolubakoBalls: MaterialInstance
    val parlorCallBeacon: MaterialInstance
    val trajectoryBead: MaterialInstance
    val sparkShard: MaterialInstance
    val sideInterlockClaw: MaterialInstance
    val rotatingHaloGear: MaterialInstance
    val patoBeaconDome: MaterialInstance
    val patoReflectorVane: MaterialInstance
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
            patoDomeMaterial = buildPatoDomeMaterial()
            pushPrismCoreMaterial = buildPushPrismCoreMaterial()
            ledEmissiveMaterial = buildLedEmissiveMaterial()
            ballTrailMaterial = buildBallTrailMaterial()
            ballContactShadowMaterial = buildBallContactShadowMaterial()
            pinCastShadowMaterial = buildPinCastShadowMaterial()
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

        // 11f. VZone Iconic Glossy Pearl-White / Metallic Automotive Clearcoat Lower Armor
        graphicaPearlWhite = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.92f, 0.94f, 0.98f)
            setParameter("metallic", 0.24f)
            setParameter("roughness", 0.15f)
            setParameter("reflectance", 0.98f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11g. VZone Anodized High-Gloss Armor Accent Inlays (never flat plastic!)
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

        // 11i. Electroplated Satin-Brushed Metallic Upper Frame Wings (machined micro-grain kills CG blob look!)
        graphicaUpperGold = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.80f, 0.64f, 0.28f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.76f)
            setParameter("clearCoatRoughness", 0.055f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11j. Optical Clear Polycarbonate PUSH Tower Housing (crisp crystal clarity — zero chalky haze!)
        crystalPushHousing = clearAcrylicMaterial.createInstance().apply {
            setParameter("tintColor", 0.78f, 0.90f, 1.0f)
            setParameter("opacity", 0.09f)
        }

        // 11k. Internal Glowing Faceted RGB Disco-Crystal Prism Core inside 3D Crystal PUSH Tower
        crystalPushCoreLed = pushPrismCoreMaterial.createInstance().apply {
            setParameter("baseColor", 0.92f, 0.95f, 1.0f)
            setParameter("coreColorA", 0.74f, 0.84f, 1.0f)
            setParameter("coreColorB", 0.92f, 0.44f, 1.0f)
            setParameter("coreIntensity", 1.85f)
            setParameter("corePhase", 0.0f)
            setParameter("corePrismMode", 0.0f)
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

        // 11m. Tactile Satin Gunmetal-Graphite Rotary Handle Grip (real rubberized/metallic parlor hardware!)
        graphicaHandleKnob = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.18f, 0.19f, 0.22f)
            setParameter("metallic", 0.42f)
            setParameter("roughness", 0.34f)
            setParameter("reflectance", 0.82f)
            setParameter("clearCoat", 0.38f)
            setParameter("clearCoatRoughness", 0.14f)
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

        // 11t. Sculpted 24K-Gold / Titanium Articulated Side Interlock Blade-Claws (合体ギミック!!)
        sideInterlockClaw = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.96f, 0.78f, 0.30f)
            setParameter("metallic", 0.98f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.035f)
            setParameter("emissiveColor", 1.0f, 0.62f, 0.16f, 0.02f)
        }

        // 11u. Top-Center 12-Tooth Rotating Mechanical Halo Gear + Faceted V Crest
        rotatingHaloGear = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.94f, 0.80f, 0.36f)
            setParameter("metallic", 0.99f)
            setParameter("roughness", 0.11f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.96f)
            setParameter("clearCoatRoughness", 0.03f)
            setParameter("emissiveColor", 1.0f, 0.74f, 0.22f, 0.02f)
        }

        // 11v. Iconic Crown Pato-Light Fluted Translucent Ruby/Gold Siren Dome (dark ruby at idle -> blazing HDR!)
        patoBeaconDome = patoDomeMaterial.createInstance().apply {
            setParameter("tintColor", 0.42f, 0.02f, 0.05f)
            setParameter("opacity", 0.62f)
            setParameter("emissiveColor", 0.55f, 0.02f, 0.05f, 0.10f)
        }

        // 11w. Spinning Parabolic Mirror Reflector Vane + Halogen Core inside Crown Pato-Light
        patoReflectorVane = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.98f, 0.94f, 0.82f)
            setParameter("metallic", 1.0f)
            setParameter("roughness", 0.06f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.85f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 1.0f, 0.88f, 0.42f, 0.0f)
        }

        // 11x. Luxury Satin Dark-Walnut Parlor Island Counter Desk
        parlorWalnutCounter = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.145f, 0.082f, 0.048f)
            setParameter("metallic", 0.04f)
            setParameter("roughness", 0.34f)
            setParameter("reflectance", 0.68f)
            setParameter("clearCoat", 0.55f)
            setParameter("clearCoatRoughness", 0.14f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11y. Brushed Dark Gunmetal Anodized Aluminum Inter-Machine Smart Sand Unit (台間サンド)
        parlorSandChassis = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.075f, 0.084f, 0.105f)
            setParameter("metallic", 0.86f)
            setParameter("roughness", 0.28f)
            setParameter("reflectance", 0.90f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.12f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11z. Dynamic Emissive Smart Sand Status LED (emerald active / amber standby / call beacon)
        parlorSandLed = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.10f, 0.92f, 0.62f)
            setParameter("metallic", 0.14f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.90f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.10f, 0.94f, 0.64f, 2.25f)
        }

        // 11aa. Crisp Warm Gold/Emerald Japanese-Style Paper Banknote Satin Sheen + Subtle Hologram Glint
        parlorBanknote = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.86f, 0.80f, 0.64f)
            setParameter("metallic", 0.12f)
            setParameter("roughness", 0.52f)
            setParameter("reflectance", 0.58f)
            setParameter("clearCoat", 0.18f)
            setParameter("clearCoatRoughness", 0.28f)
            setParameter("emissiveColor", 0.82f, 0.72f, 0.40f, 0.14f)
        }

        // 11ab. Sleek Pearl-Obsidian IC Smart Card with Subtle Gold Metallic Sheen
        parlorIcCard = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.13f, 0.14f, 0.19f)
            setParameter("metallic", 0.72f)
            setParameter("roughness", 0.18f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.85f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.90f, 0.74f, 0.28f, 0.06f)
        }

        // 11ac. Chilled Brushed Metallic Sapphire/Silver Parlor Canned Coffee Aluminum
        parlorBeverageCan = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.18f, 0.36f, 0.68f)
            setParameter("metallic", 0.94f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.70f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11ad. Smoked Translucent Glass/Acrylic Inter-Seat Privacy Divider Panels (分煙ボード)
        parlorAcrylicPartition = glassMaterial.createInstance().apply {
            setParameter("glassTint", 0.24f, 0.30f, 0.40f)
            setParameter("baseOpacity", 0.16f)
        }

        // 11ae. Dark Obsidian Matte-Metallic Neighboring Parlor Island Cabinet Frames & Hall Plinths
        parlorNeighborCabinet = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.055f, 0.062f, 0.084f)
            setParameter("metallic", 0.78f)
            setParameter("roughness", 0.32f)
            setParameter("reflectance", 0.80f)
            setParameter("clearCoat", 0.35f)
            setParameter("clearCoatRoughness", 0.14f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11af. Softly Breathing Neighbor Parlor Ambient Neon Strips & Warm Canopy Downlight Strips
        parlorNeighborLed = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.88f, 0.74f, 0.54f)
            setParameter("metallic", 0.20f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.90f)
            setParameter("clearCoat", 0.75f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.94f, 0.72f, 0.42f, 1.30f)
        }

        // 11ag. Physical Stackable Dolubako Translucent Ruby-Amber Polycarbonate Ball Crate (玉箱 / ドル箱)
        parlorDolubakoCrate = clearAcrylicMaterial.createInstance().apply {
            setParameter("tintColor", 0.92f, 0.24f, 0.12f)
            setParameter("opacity", 0.48f)
        }

        // 11ah. Gleaming Liquid-Mirror SUJ2 Chrome Steel Dolubako Ball Mound (matches chromeBall optics)
        parlorDolubakoBalls = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.96f, 0.975f, 1.0f)
            setParameter("metallic", 1.0f)
            setParameter("roughness", 0.045f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.60f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 0.0f, 0.0f, 0.0f, 0.0f)
        }

        // 11ai. Physical 3D Overhead Seat Data-Lamp Call Beacon Turret Dome (sleek cool cyan-white idle glow)
        parlorCallBeacon = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.72f, 0.90f, 1.0f)
            setParameter("metallic", 0.18f)
            setParameter("roughness", 0.06f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 0.62f, 0.88f, 1.0f, 0.55f)
        }

        // 11aj. Luminous Crisp 3D Launch Trajectory Guide Bead with HDR Emissive
        trajectoryBead = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.32f, 0.92f, 1.0f)
            setParameter("metallic", 0.12f)
            setParameter("roughness", 0.08f)
            setParameter("reflectance", 0.96f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.02f)
            setParameter("emissiveColor", 0.28f, 0.90f, 1.0f, 2.60f)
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

        // 13. Front 3 mm tempered glass pane (authentic subtle diagonal parlor ceiling reflection, zero milkiness!)
        frontGlass = glassMaterial.createInstance().apply {
            setParameter("glassTint", 0.86f, 0.94f, 1.0f)
            setParameter("baseOpacity", 0.015f)
        }

        // 13b. Analytical directional cast shadow under every protruding 13.2 mm brass playfield pin
        pinCastShadow = pinCastShadowMaterial.createInstance().apply {
            setParameter("shadowColor", 0.012f, 0.014f, 0.024f)
            setParameter("shadowOpacity", 0.72f)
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
            setParameter("shadowColor", 0.010f, 0.012f, 0.020f)
            setParameter("shadowOpacity", 0.86f)
            setParameter("shadowSoftness", 0.96f)
            setParameter("shadowOffset", -0.10f, -0.21f)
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
        sideInterlockClaw.setParameter(
            "baseColor",
            (gm[0] * 0.65f + uf[0] * 0.35f).coerceIn(0.35f, 0.98f),
            (gm[1] * 0.65f + uf[1] * 0.35f).coerceIn(0.28f, 0.92f),
            (gm[2] * 0.65f + uf[2] * 0.35f).coerceIn(0.18f, 0.94f)
        )
        rotatingHaloGear.setParameter(
            "baseColor",
            (uf[0] * 0.60f + 0.38f).coerceAtMost(0.98f),
            (uf[1] * 0.60f + 0.32f).coerceAtMost(0.94f),
            (uf[2] * 0.60f + 0.22f).coerceAtMost(0.96f)
        )
        crystalPushCoreLed.setParameter("baseColor", theme.pushCoreIdle[0], theme.pushCoreIdle[1], theme.pushCoreIdle[2])
        // Deep chromatic jewel baseColors contrasting richly against the gold skeleton with crisp specular facets
        gimmickCrystalGem.setParameter("baseColor", theme.ledIdleA[0] * 0.76f, theme.ledIdleA[1] * 0.76f, theme.ledIdleA[2] * 0.76f)
        gimmickCrystalGem.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.24f)
        crystalSideJewel.setParameter("baseColor", theme.ledIdleA[0] * 0.68f, theme.ledIdleA[1] * 0.68f, theme.ledIdleA[2] * 0.68f)
        crystalSideJewel.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.18f)
        hesoOpticalLens.setParameter("baseColor", theme.ledIdleA[0] * 0.62f, theme.ledIdleA[1] * 0.62f, theme.ledIdleA[2] * 0.62f)
        hesoOpticalLens.setParameter("emissiveColor", theme.ledIdleA[0], theme.ledIdleA[1], theme.ledIdleA[2], 0.28f)
        yakumonoGold.setParameter("baseColor", uf[0], uf[1], uf[2])
        // Tactile satin dark-graphite rotary handle tinted subtly (32%) by machine theme — never flat bubblegum plastic!
        graphicaHandleKnob.setParameter(
            "baseColor",
            0.14f + hk[0] * 0.32f,
            0.15f + hk[1] * 0.32f,
            0.17f + hk[2] * 0.32f
        )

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
        hotSpin: Boolean = false,
        blackoutActive: Boolean = false,
        clawEngage: Float = 0f,
        haloSpinEnergy: Float = 0f,
        patoActive: Boolean = false
    ) {
        // Dramatic pitch-black "プチュン" blackout freeze contrast: drop ALL cabinet emissives to near-zero
        // right before the nuclear rainbow/gold jackpot detonation!
        if (blackoutActive) {
            ledStrips.setParameter("ledColorA", 0.04f, 0.05f, 0.08f)
            ledStrips.setParameter("ledColorB", 0.02f, 0.02f, 0.04f)
            ledStrips.setParameter("ledIntensity", 0.02f)
            ledStrips.setParameter("ledPhase", 0.0f)
            ledStrips.setParameter("ledPattern", 0.0f)
            crystalPushCoreLed.setParameter("coreColorA", 0.05f, 0.05f, 0.08f)
            crystalPushCoreLed.setParameter("coreColorB", 0.02f, 0.02f, 0.04f)
            crystalPushCoreLed.setParameter("coreIntensity", 0.02f)
            crystalPushCoreLed.setParameter("corePhase", 0.0f)
            crystalPushCoreLed.setParameter("corePrismMode", 0.0f)
            crystalPushCap.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            sparkShard.setParameter("emissiveColor", 0.1f, 0.1f, 0.15f, 0.1f)
            graphicaHandleKnob.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            throughGateNeon.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            denchuWing.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            attackerFlap.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            starVLamp.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            pocketVZone.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            yakumonoGold.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            yakumonoAcrylic.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            stageDeck.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            giantGimmick.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            gimmickCrystalGem.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            crystalSideJewel.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            sideInterlockClaw.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            rotatingHaloGear.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            patoBeaconDome.setParameter("tintColor", 0.18f, 0.01f, 0.02f)
            patoBeaconDome.setParameter("opacity", 0.72f)
            patoBeaconDome.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            patoReflectorVane.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            pocketHeso.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            hesoOpticalLens.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            kruunHolesTrim.setParameter("emissiveColor", 0f, 0f, 0f, 0f)
            lcdScreen.setParameter("brightness", 0.85f)
            return
        }

        // High-energy synchronized parlor light-show choreography across 20-prism LED wings,
        // 12 side diamonds, RGB disco-crystal PUSH dome, stage apron under-glow & mechanical gimmicks!
        val pulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 15.5f)
        val fastStrobe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 26.0f)
        val hueR = 0.52f + 0.48f * kotlin.math.sin(timeSec * 10.5f)
        val hueG = 0.52f + 0.48f * kotlin.math.sin(timeSec * 10.5f + 2.094f)
        val hueB = 0.52f + 0.48f * kotlin.math.sin(timeSec * 10.5f + 4.188f)
        val climaxExplode = gimmickDropProgress > 0.15f
        when {
            sakiBareFlash > 0.05f -> {
                ledStrips.setParameter("ledColorA", 1.0f, 0.04f, 0.14f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.62f, 0.08f)
                ledStrips.setParameter("ledIntensity", 5.2f + 8.6f * sakiBareFlash)
                ledStrips.setParameter("ledPhase", timeSec * 15.0f)
                ledStrips.setParameter("ledPattern", 4.0f)
            }
            rainbowStrobe || climaxExplode -> {
                // Full-spectrum ultra-rapid rainbow chase across all 20 crystal prism blocks!
                ledStrips.setParameter("ledColorA", hueR, hueG, hueB)
                ledStrips.setParameter("ledColorB", hueB, hueR, hueG)
                ledStrips.setParameter("ledIntensity", 7.6f + 4.8f * pulse + gimmickDropProgress * 2.4f)
                ledStrips.setParameter("ledPhase", timeSec * 16.5f)
                ledStrips.setParameter("ledPattern", 5.0f)
            }
            pushPromptActive -> {
                ledStrips.setParameter("ledColorA", 1.0f, 0.10f, 0.28f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.86f, 0.14f)
                ledStrips.setParameter("ledIntensity", 6.2f + 4.0f * fastStrobe)
                ledStrips.setParameter("ledPhase", timeSec * 11.5f)
                ledStrips.setParameter("ledPattern", 2.0f)
            }
            hotSpin -> {
                // Rapid directional crimson-gold-magenta racing wave across all 20 prism LEDs + side diamonds!
                ledStrips.setParameter("ledColorA", 1.0f, 0.08f, 0.22f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.86f, 0.12f)
                ledStrips.setParameter("ledIntensity", 6.4f + 3.4f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 12.0f)
                ledStrips.setParameter("ledPattern", 3.0f)
            }
            feverActive -> {
                // High-energy rainbow-gold parlor fever chase across all 20 prism blocks!
                ledStrips.setParameter("ledColorA", 1.0f, 0.76f + 0.22f * pulse, 0.14f)
                ledStrips.setParameter("ledColorB", hueR, hueG, hueB)
                ledStrips.setParameter("ledIntensity", 6.2f + 3.8f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 12.5f)
                ledStrips.setParameter("ledPattern", 5.0f)
            }
            hesoGlow > 0.12f || throughGlow > 0.12f -> {
                // Heso / Through entry bright upward prism ripple!
                val ripple = maxOf(hesoGlow, throughGlow)
                ledStrips.setParameter("ledColorA", idleLedA[0], idleLedA[1], idleLedA[2])
                ledStrips.setParameter("ledColorB", 1.0f, 0.88f, 0.36f)
                ledStrips.setParameter("ledIntensity", 2.4f + ripple * 4.4f)
                ledStrips.setParameter("ledPhase", timeSec * 7.5f)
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

        // HERO 3D CRYSTAL PUSH DOME: Multi-color shimmering RGB disco-crystal prism sparkle on reach/jackpot,
        // blinding crimson on 先バレ, and serene ice-crystal breathing at idle (CNC cap stays crisp sculptural chrome!)
        val capHueAng = timeSec * 8.5f
        val capPrismR = 0.55f + 0.45f * kotlin.math.cos(capHueAng)
        val capPrismG = 0.55f + 0.45f * kotlin.math.cos(capHueAng + 2.094f)
        val capPrismB = 0.55f + 0.45f * kotlin.math.cos(capHueAng + 4.188f)
        when {
            sakiBareFlash > 0.04f -> {
                crystalPushCoreLed.setParameter("coreColorA", 1.0f, 0.04f, 0.14f)
                crystalPushCoreLed.setParameter("coreColorB", 1.0f, 0.52f, 0.10f)
                crystalPushCoreLed.setParameter("coreIntensity", 4.6f + 8.6f * sakiBareFlash)
                crystalPushCoreLed.setParameter("corePhase", timeSec * 16.0f)
                crystalPushCoreLed.setParameter("corePrismMode", 1.0f)
                crystalPushCap.setParameter("emissiveColor", 1.0f, 0.08f, 0.18f, 0.18f + 0.30f * sakiBareFlash)
            }
            rainbowStrobe || climaxExplode -> {
                crystalPushCoreLed.setParameter("coreColorA", hueR, hueG, hueB)
                crystalPushCoreLed.setParameter("coreColorB", hueB, hueR, hueG)
                crystalPushCoreLed.setParameter("coreIntensity", 6.8f + 4.4f * fastStrobe + gimmickDropProgress * 2.4f)
                crystalPushCoreLed.setParameter("corePhase", timeSec * 15.5f)
                crystalPushCoreLed.setParameter("corePrismMode", 2.0f)
                crystalPushCap.setParameter("emissiveColor", capPrismR, capPrismG, capPrismB, 0.20f + 0.18f * pulse)
            }
            pushPromptActive -> {
                crystalPushCoreLed.setParameter("coreColorA", 1.0f, 0.14f, 0.24f)
                crystalPushCoreLed.setParameter("coreColorB", capPrismR, capPrismG, capPrismB)
                crystalPushCoreLed.setParameter("coreIntensity", 5.8f + 4.2f * fastStrobe)
                crystalPushCoreLed.setParameter("corePhase", timeSec * 13.5f)
                crystalPushCoreLed.setParameter("corePrismMode", 2.0f)
                crystalPushCap.setParameter(
                    "emissiveColor",
                    0.55f + 0.45f * capPrismR,
                    0.35f * capPrismG + 0.25f,
                    0.45f * capPrismB + 0.10f,
                    0.20f + 0.18f * fastStrobe
                )
            }
            hotSpin -> {
                crystalPushCoreLed.setParameter("coreColorA", 1.0f, 0.16f, 0.32f)
                crystalPushCoreLed.setParameter("coreColorB", capPrismB, capPrismR, capPrismG)
                crystalPushCoreLed.setParameter("coreIntensity", 5.1f + 3.2f * pulse)
                crystalPushCoreLed.setParameter("corePhase", timeSec * 11.2f)
                crystalPushCoreLed.setParameter("corePrismMode", 2.0f)
                crystalPushCap.setParameter(
                    "emissiveColor",
                    0.5f + 0.5f * capPrismR,
                    0.24f + 0.30f * capPrismG,
                    0.18f + 0.35f * capPrismB,
                    0.14f + 0.12f * pulse
                )
            }
            feverActive -> {
                crystalPushCoreLed.setParameter("coreColorA", 1.0f, 0.78f, 0.18f)
                crystalPushCoreLed.setParameter("coreColorB", capPrismR, capPrismG, capPrismB)
                crystalPushCoreLed.setParameter("coreIntensity", 5.6f + 3.6f * pulse)
                crystalPushCoreLed.setParameter("corePhase", timeSec * 12.5f)
                crystalPushCoreLed.setParameter("corePrismMode", 2.0f)
                crystalPushCap.setParameter(
                    "emissiveColor",
                    0.45f + 0.55f * capPrismR,
                    0.35f + 0.45f * capPrismG,
                    0.20f + 0.55f * capPrismB,
                    0.15f + 0.13f * pulse
                )
            }
            else -> {
                val breathe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 2.2f)
                crystalPushCoreLed.setParameter("coreColorA", idlePushCore[0], idlePushCore[1], idlePushCore[2])
                crystalPushCoreLed.setParameter("coreColorB", idleLedA[0], idleLedA[1], idleLedA[2])
                crystalPushCoreLed.setParameter("coreIntensity", 1.65f + 0.55f * breathe)
                crystalPushCoreLed.setParameter("corePhase", timeSec * 1.4f)
                crystalPushCoreLed.setParameter("corePrismMode", 0.0f)
                crystalPushCap.setParameter("emissiveColor", idlePushCore[0], idlePushCore[1], idlePushCore[2], 0.03f + 0.02f * breathe)
            }
        }

        // Dynamic Spark Shard color (gold-white normally -> electric rainbow during mega-bonus!)
        if (rainbowStrobe || climaxExplode) {
            sparkShard.setParameter("emissiveColor", hueR, hueG, hueB, 7.6f)
        } else if (sakiBareFlash > 0.1f) {
            sparkShard.setParameter("emissiveColor", 1.0f, 0.22f, 0.34f, 7.4f)
        } else {
            sparkShard.setParameter("emissiveColor", 1.0f, 0.86f, 0.36f, 5.4f)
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

        // Dynamic V-Zone, Kruun & Under-Lit Stage Apron / Yakumono Acrylic Backlighting
        val feverBaseV = if (feverActive) 3.2f else 1.15f
        pocketVZone.setParameter("emissiveColor", 1.0f, 0.74f, 0.16f, feverBaseV + vZoneGlow * 4.8f)
        kruunHolesTrim.setParameter("emissiveColor", 0.96f, 0.68f, 0.18f, 0.45f + kruunGlow * 3.8f + if (feverActive) 0.95f * pulse else 0f)
        yakumonoGold.setParameter("emissiveColor", 0.98f, 0.68f, 0.12f, (if (feverActive) 0.95f else 0.14f) + vZoneGlow * 2.0f)

        // Under-lit translucent stage apron & acrylic backlighting (vivid cyan -> magenta -> gold during climax/FEVER!)
        val underMix = 0.5f + 0.5f * kotlin.math.sin(timeSec * 5.2f)
        val underR = if (rainbowStrobe || climaxExplode) hueR else (0.14f + 0.84f * underMix)
        val underG = if (rainbowStrobe || climaxExplode) hueG else (0.88f - 0.56f * underMix)
        val underB = if (rainbowStrobe || climaxExplode) hueB else (1.0f - 0.35f * (1f - underMix))
        val underEnergy = when {
            sakiBareFlash > 0.05f -> 1.85f + 2.4f * sakiBareFlash
            rainbowStrobe || climaxExplode -> 2.1f + 1.4f * pulse
            feverActive -> 1.45f + 0.95f * pulse
            hotSpin || pushPromptActive -> 1.15f + 0.75f * pulse
            else -> 0.24f + hesoGlow * 1.4f
        }
        stageDeck.setParameter("emissiveColor", underR, underG, underB, underEnergy)
        yakumonoAcrylic.setParameter("emissiveColor", underR, underG, underB, (underEnergy * 0.55f).coerceAtLeast(0.10f))

        // Giant 3D Drop-Down Gimmick: crisp metallic bevels preserved + fiery HDR glow during hotSpin / SP Reach!
        val gPulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 16f)
        val gimmickEmissive = 0.06f + gimmickDropProgress * (0.95f + 0.65f * gPulse) +
            sakiBareFlash * 0.65f + if (hotSpin) 0.72f + 0.48f * gPulse else 0f
        giantGimmick.setParameter(
            "emissiveColor",
            if (rainbowStrobe) hueR else 1.0f,
            if (rainbowStrobe) hueG else if (gimmickDropProgress > 0.35f || hotSpin) 0.62f + 0.24f * gPulse else 0.28f,
            if (rainbowStrobe) hueB else if (feverActive) 0.16f + 0.22f * (1f - gPulse) else 0.10f,
            gimmickEmissive
        )

        // Articulated Side Interlock Claws (合体ギミック!!): restrained metallic bevels so rainbow strobe never looks flat neon!
        val clawBoost = 0.02f + clawEngage * (0.55f + 0.65f * pulse) +
            gimmickDropProgress * 1.10f + sakiBareFlash * 1.05f +
            (if (rainbowStrobe) 0.72f * fastStrobe else 0f)
        when {
            rainbowStrobe -> sideInterlockClaw.setParameter("emissiveColor", hueR, hueG, hueB, clawBoost.coerceAtMost(1.85f))
            sakiBareFlash > 0.06f -> sideInterlockClaw.setParameter("emissiveColor", 1.0f, 0.12f, 0.18f, clawBoost.coerceAtMost(2.15f))
            else -> sideInterlockClaw.setParameter("emissiveColor", 1.0f, 0.68f, 0.16f, clawBoost.coerceAtMost(1.85f))
        }

        // Top-Center 12-Tooth Rotating Halo Gear + V Crest: metallic machined teeth preserved even under FEVER!
        val haloBoost = 0.02f + haloSpinEnergy * (0.65f + 0.55f * pulse) +
            gimmickDropProgress * 1.05f + sakiBareFlash * 1.10f
        when {
            rainbowStrobe -> rotatingHaloGear.setParameter("emissiveColor", hueB, hueR, hueG, haloBoost.coerceAtMost(1.95f))
            sakiBareFlash > 0.06f -> rotatingHaloGear.setParameter("emissiveColor", 1.0f, 0.14f, 0.16f, haloBoost.coerceAtMost(2.20f))
            else -> rotatingHaloGear.setParameter("emissiveColor", 1.0f, 0.78f, 0.22f, haloBoost.coerceAtMost(1.95f))
        }

        // Iconic Crown 3D Revolving Pato-Light Siren Dome + Spinning Inner Parabolic Reflector Vane!
        if (patoActive) {
            val sirenBeat = 0.55f + 0.45f * kotlin.math.sin(timeSec * 25.13f)
            val domeR = if (rainbowStrobe) (0.75f + 0.25f * hueR) else 1.0f
            val domeG = if (rainbowStrobe) (0.32f + 0.58f * hueG) else (0.08f + 0.34f * sirenBeat)
            val domeB = if (rainbowStrobe) (0.20f + 0.72f * hueB) else 0.04f
            patoBeaconDome.setParameter("tintColor", domeR, domeG * 0.55f + 0.06f, domeB * 0.55f + 0.04f)
            patoBeaconDome.setParameter("opacity", 0.50f)
            patoBeaconDome.setParameter(
                "emissiveColor",
                domeR,
                domeG,
                domeB,
                (5.2f + 4.4f * sirenBeat + sakiBareFlash * 3.2f + gimmickDropProgress * 2.4f).coerceAtMost(11.0f)
            )
            patoReflectorVane.setParameter(
                "emissiveColor",
                1.0f,
                if (rainbowStrobe) 0.92f else 0.84f,
                if (rainbowStrobe) 0.85f else 0.36f,
                8.2f + 3.8f * sirenBeat
            )
        } else {
            patoBeaconDome.setParameter("tintColor", 0.42f, 0.02f, 0.05f)
            patoBeaconDome.setParameter("opacity", 0.62f)
            patoBeaconDome.setParameter("emissiveColor", 0.55f, 0.02f, 0.05f, 0.10f)
            patoReflectorVane.setParameter("emissiveColor", 1.0f, 0.88f, 0.42f, 0.0f)
        }

        // Chromatic HDR-restrained crystal wings + blazing synchronized 12 side-frame diamonds!
        if (rainbowStrobe || climaxExplode) {
            gimmickCrystalGem.setParameter("emissiveColor", hueR, hueG, hueB, 2.45f + 0.85f * pulse)
            crystalSideJewel.setParameter("emissiveColor", hueB, hueR, hueG, 2.15f + 1.15f * fastStrobe)
        } else if (sakiBareFlash > 0.06f) {
            gimmickCrystalGem.setParameter("emissiveColor", 1.0f, 0.14f, 0.22f, 2.2f + 1.2f * sakiBareFlash)
            crystalSideJewel.setParameter("emissiveColor", 1.0f, 0.08f, 0.18f, 1.85f + 1.65f * sakiBareFlash)
        } else {
            val wingGemBoost = (0.24f + gimmickDropProgress * 1.45f +
                (if (hotSpin || pushPromptActive) 0.95f + 0.55f * gPulse else 0f) +
                (if (feverActive) 0.90f + 0.55f * gPulse else 0f)).coerceAtMost(2.35f)
            gimmickCrystalGem.setParameter("emissiveColor", idleLedA[0], idleLedA[1], idleLedA[2], wingGemBoost)

            val sideGemBoost = (0.18f + gimmickDropProgress * 1.05f +
                (if (hotSpin || pushPromptActive) 0.95f + 0.65f * fastStrobe else 0f) +
                (if (feverActive) 1.05f + 0.70f * pulse else 0f)).coerceAtMost(2.35f)
            val sideR = if (hotSpin || pushPromptActive) 1.0f else if (feverActive) underR else idleLedA[0]
            val sideG = if (hotSpin || pushPromptActive) (0.28f + 0.52f * pulse) else if (feverActive) underG else idleLedA[1]
            val sideB = if (hotSpin || pushPromptActive) 0.18f else if (feverActive) underB else idleLedA[2]
            crystalSideJewel.setParameter("emissiveColor", sideR, sideG, sideB, sideGemBoost)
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

    /**
     * Drives the physical left inter-machine Smart Sand Unit (台間サンド) status light strips:
     * staff-call urgent amber/crimson beacon, banknote feeding emerald-gold surge,
     * active IC-card inserted emerald glow, or calm amber standby breathing.
     */
    fun setSandLedState(
        inserted: Boolean,
        feedingBill: Boolean,
        staffCallActive: Boolean,
        pulse: Float
    ) {
        val p = pulse.coerceIn(0f, 1f)
        when {
            staffCallActive -> {
                val r = 1.0f
                val g = 0.20f + 0.54f * p
                val b = 0.06f
                parlorSandLed.setParameter("baseColor", r, g, b)
                parlorSandLed.setParameter("emissiveColor", r, g, b, 3.4f + 4.2f * p)
            }
            feedingBill -> {
                val r = 0.18f + 0.74f * p
                val g = 1.0f
                val b = 0.36f + 0.24f * (1f - p)
                parlorSandLed.setParameter("baseColor", r, g, b)
                parlorSandLed.setParameter("emissiveColor", r, g, b, 3.2f + 3.4f * p)
            }
            inserted -> {
                val r = 0.08f
                val g = 0.95f
                val b = 0.58f
                parlorSandLed.setParameter("baseColor", r, g, b)
                parlorSandLed.setParameter("emissiveColor", r, g, b, 2.2f + 0.90f * p)
            }
            else -> {
                val r = 0.98f
                val g = 0.68f
                val b = 0.16f
                parlorSandLed.setParameter("baseColor", r, g, b)
                parlorSandLed.setParameter("emissiveColor", r, g, b, 1.25f + 0.85f * p)
            }
        }
    }

    /**
     * Applies denomination tinting (e.g. ¥1,000 cobalt-slate, ¥5,000 violet-lilac, ¥10,000 warm gold)
     * to the 3D animated banknote sliding into the physical Sand unit bill acceptor.
     */
    fun setBanknoteTint(r: Float, g: Float, b: Float) {
        val cr = r.coerceIn(0f, 1f)
        val cg = g.coerceIn(0f, 1f)
        val cb = b.coerceIn(0f, 1f)
        parlorBanknote.setParameter("baseColor", cr, cg, cb)
        parlorBanknote.setParameter(
            "emissiveColor",
            (cr * 0.86f + 0.12f).coerceAtMost(1f),
            (cg * 0.86f + 0.10f).coerceAtMost(1f),
            (cb * 0.86f + 0.06f).coerceAtMost(1f),
            0.15f
        )
    }

    /**
     * Softly animates surrounding Tokyo parlor island ambient neon trims & overhead canopy
     * downlight strips, gently lifting energy during FEVER without distracting from the hero cabinet.
     */
    fun updateParlorAmbience(timeSec: Float, feverActive: Boolean) {
        if (feverActive) {
            val pulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 6.4f)
            val r = 0.98f
            val g = 0.56f + 0.30f * pulse
            val b = 0.24f + 0.44f * (1f - pulse)
            parlorNeighborLed.setParameter("baseColor", r, g, b)
            parlorNeighborLed.setParameter("emissiveColor", r, g, b, 1.95f + 1.05f * pulse)
        } else {
            val breathe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 1.15f)
            val r = 0.62f + 0.34f * breathe
            val g = 0.72f + 0.04f * breathe
            val b = 0.94f - 0.50f * breathe
            parlorNeighborLed.setParameter("baseColor", r, g, b)
            parlorNeighborLed.setParameter("emissiveColor", r, g, b, 1.05f + 0.45f * breathe)
        }
    }

    /**
     * Drives the physical 3D overhead seat data-lamp call beacon dome:
     * rainbow spectrum surge on Zenkaiten, urgent crimson-amber siren on staff call,
     * celebratory champagne-gold pulse during FEVER, or sleek cool cyan-white idle glow.
     */
    fun setOverheadCallBeacon(
        staffCallActive: Boolean,
        feverActive: Boolean,
        zenkaitenActive: Boolean,
        timeSec: Float
    ) {
        when {
            zenkaitenActive -> {
                val ang = timeSec * 11.5f
                val r = 0.55f + 0.45f * kotlin.math.cos(ang)
                val g = 0.55f + 0.45f * kotlin.math.cos(ang + 2.094f)
                val b = 0.55f + 0.45f * kotlin.math.cos(ang + 4.188f)
                val strobe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 22.0f)
                parlorCallBeacon.setParameter("baseColor", r, g, b)
                parlorCallBeacon.setParameter("emissiveColor", r, g, b, 5.2f + 3.2f * strobe)
            }
            staffCallActive -> {
                val strobe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 18.0f)
                val r = 1.0f
                val g = 0.16f + 0.52f * strobe
                val b = 0.06f
                parlorCallBeacon.setParameter("baseColor", r, g, b)
                parlorCallBeacon.setParameter("emissiveColor", r, g, b, 3.8f + 4.4f * strobe)
            }
            feverActive -> {
                val pulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 9.5f)
                val r = 1.0f
                val g = 0.72f + 0.22f * pulse
                val b = 0.18f + 0.24f * (1f - pulse)
                parlorCallBeacon.setParameter("baseColor", r, g, b)
                parlorCallBeacon.setParameter("emissiveColor", r, g, b, 2.8f + 2.6f * pulse)
            }
            else -> {
                val breathe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 1.8f)
                parlorCallBeacon.setParameter("baseColor", 0.72f, 0.90f, 1.0f)
                parlorCallBeacon.setParameter("emissiveColor", 0.62f, 0.88f, 1.0f, 0.42f + 0.24f * breathe)
            }
        }
    }

    /**
     * Switches physical Dolubako crate polycarbonate tint between classic Japanese ruby-crimson
     * (tiers 0..3) and luxurious VIP 24K royal amber-gold (tier >= 4).
     */
    fun setDolubakoCrateStyle(tier: Int) {
        if (tier >= 4) {
            parlorDolubakoCrate.setParameter("tintColor", 0.98f, 0.74f, 0.18f)
            parlorDolubakoCrate.setParameter("opacity", 0.50f)
        } else {
            parlorDolubakoCrate.setParameter("tintColor", 0.92f, 0.24f, 0.12f)
            parlorDolubakoCrate.setParameter("opacity", 0.48f)
        }
    }

    /**
     * Sets color and HDR emissive intensity for the 3D launch trajectory arc guide beads.
     */
    fun setTrajectoryBeadColor(r: Float, g: Float, b: Float, intensity: Float) {
        val cr = r.coerceIn(0f, 1f)
        val cg = g.coerceIn(0f, 1f)
        val cb = b.coerceIn(0f, 1f)
        val ci = intensity.coerceIn(0f, 12f)
        trajectoryBead.setParameter("baseColor", cr, cg, cb)
        trajectoryBead.setParameter("emissiveColor", cr, cg, cb, ci)
    }

    fun destroy() {
        val instances = listOf(
            chromeBall, brassPin, brassInochiPin, steelRail, innerRail,
            yakumonoAcrylic, yakumonoGold, giantGimmick, gimmickCrystalGem, crystalSideJewel, hesoOpticalLens, attackerFlap, topCrown,
            windmillBlade, vGateBlade,
            pocketHeso, pocketVZone, pocketSide, pocketOut,
            cabinetBezel, kruunDish, kruunHolesTrim, stageDeck, pinHighlightRing,
            cabinetChassisObsidian, opticalBoreBlack, upperBallTrayMetal, upperTrayClearGuard, ballTrail, ballContactShadow, pinCastShadow,
            graphicaPearlWhite, graphicaMatteBlack, graphicaChromeHardware, graphicaUpperGold,
            crystalPushHousing, crystalPushCoreLed, crystalPushCap, graphicaHandleKnob,
            throughGateNeon, denchuWing, starVLamp, dualShutter,
            parlorIslandFrame, parlorWalnutCounter, parlorSandChassis, parlorSandLed,
            parlorBanknote, parlorIcCard, parlorBeverageCan, parlorAcrylicPartition,
            parlorNeighborCabinet, parlorNeighborLed,
            parlorDolubakoCrate, parlorDolubakoBalls, parlorCallBeacon, trajectoryBead,
            sparkShard,
            sideInterlockClaw, rotatingHaloGear, patoBeaconDome, patoReflectorVane,
            boardPlate, lcdScreen, frontGlass, ledStrips
        )
        instances.forEach { engine.destroyMaterialInstance(it) }
        engine.destroyMaterial(pbrMaterial)
        engine.destroyMaterial(boardTexturedMaterial)
        engine.destroyMaterial(lcdScreenMaterial)
        engine.destroyMaterial(glassMaterial)
        engine.destroyMaterial(clearAcrylicMaterial)
        engine.destroyMaterial(patoDomeMaterial)
        engine.destroyMaterial(pushPrismCoreMaterial)
        engine.destroyMaterial(ledEmissiveMaterial)
        engine.destroyMaterial(ballTrailMaterial)
        engine.destroyMaterial(ballContactShadowMaterial)
        engine.destroyMaterial(pinCastShadowMaterial)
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
                    float3 wp = getWorldPosition();
                    float3 col = materialParams.baseColor;
                    float met = materialParams.metallic;
                    float rough = materialParams.roughness;
                    float ccRough = materialParams.clearCoatRoughness;

                    // 1. Fine anisotropic brushed-metal hairline grain on cabinet gold, steel rails & sand aluminum
                    //    (cleanly excludes mirror-polished chrome balls roughness <= 0.07 so balls stay liquid mercury!)
                    if (met > 0.72 && rough > 0.075) {
                        float hFine = sin(wp.y * 580.0 + sin(wp.x * 82.0 + wp.z * 65.0) * 1.45) * 0.5 + 0.5;
                        float hCoarse = sin(wp.y * 190.0 + wp.x * 24.0 - wp.z * 38.0) * 0.5 + 0.5;
                        float brush = (hFine * 0.64 + hCoarse * 0.36) - 0.5;
                        float metalAmt = smoothstep(0.075, 0.16, rough);
                        col *= (1.0 + brush * 0.068 * metalAmt);
                        rough = clamp(rough + brush * 0.056 * metalAmt, 0.06, 0.85);
                        ccRough = clamp(ccRough + abs(brush) * 0.022 * metalAmt, 0.02, 0.45);
                    } else if (met < 0.10 && rough > 0.24 && col.r > col.b * 1.55 && col.r < 0.38) {
                        // 2. Natural dark-walnut parlor counter wood-ring grain (zero extra VRAM texture!)
                        float warp = sin(wp.x * 16.0 + wp.z * 11.0) * 0.42 + sin(wp.z * 34.0) * 0.16;
                        float ring = sin(wp.z * 68.0 + wp.x * 9.0 + warp * 4.4) * 0.5 + 0.5;
                        float fiber = sin(wp.x * 260.0 + wp.z * 28.0) * 0.5 + 0.5;
                        float grain = (ring * 0.70 + fiber * 0.30) - 0.5;
                        col *= (1.0 + grain * 0.28);
                        rough = clamp(rough - grain * 0.085, 0.18, 0.62);
                    } else if (met < 0.72 && rough > 0.16 && rough < 0.82) {
                        // 3. Tactile injection-molded satin ABS micro-pebble grain on dark chassis & rotary handle
                        float p1 = sin(wp.x * 740.0 + wp.z * 390.0) * sin(wp.y * 710.0 - wp.z * 360.0);
                        float p2 = sin((wp.x + wp.y) * 430.0 + wp.z * 210.0);
                        float pebble = (p1 * 0.62 + p2 * 0.38) * 0.5;
                        col *= (1.0 + pebble * 0.036);
                        rough = clamp(rough + pebble * 0.042, 0.12, 0.88);
                    }

                    material.baseColor.rgb = col;
                    material.metallic = met;
                    material.roughness = rough;
                    material.reflectance = materialParams.reflectance;
                    material.clearCoat = materialParams.clearCoat;
                    material.clearCoatRoughness = ccRough;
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
                    // Gyro/camera-coupled Tokyo parlor overhead fluorescent ceiling bar + warm halogen specular reflection
                    float3 refl = reflect(-viewDir, float3(0.0, 0.0, 1.0));
                    float viewShift = refl.x * 0.22 + refl.y * 0.18;
                    float diag = uv.x * 0.72 + uv.y * 0.64;
                    float d1 = abs(diag - (0.94 + viewShift));
                    float bar1 = (1.0 - smoothstep(0.0, 0.052, d1)) * 0.088;
                    float d2 = abs(diag - (0.81 + viewShift));
                    float bar2 = (1.0 - smoothstep(0.0, 0.017, d2)) * 0.056;
                    float diagWarm = uv.x * 0.56 - uv.y * 0.74;
                    float d3 = abs(diagWarm - (-0.28 + refl.x * 0.16 - refl.y * 0.18));
                    float bar3 = (1.0 - smoothstep(0.0, 0.024, d3)) * 0.036;
                    // Ultra-subtle micro-polish wipe & edge-dust grazing scatter (only visible where light grazes glass!)
                    float wipeArc = sin((rad * 185.0 + atan(centered.y, centered.x) * 6.0) + viewShift * 4.0) * 0.5 + 0.5;
                    float microDust = sin(uv.x * 410.0 + uv.y * 290.0) * sin(uv.x * 230.0 - uv.y * 370.0) * 0.5 + 0.5;
                    float microScatter = (wipeArc * 0.45 + microDust * 0.55) * (0.008 + viewFresnel * 0.18 + (bar1 + bar2) * 0.16);
                    // Grazing upper-arch specular sheen from parlor island overhead LED canopy
                    float canopySheen = smoothstep(0.26, 0.495, uv.y) * (1.0 - smoothstep(0.36, 0.50, rad)) * 0.038;
                    // Authentic soda-lime tempered glass green-cyan bevel edge refraction along 96-seg circular rim
                    float circleRim = smoothstep(0.452, 0.50, rad) * 0.145;
                    float edgeRefract = smoothstep(0.472, 0.498, rad) * 0.165;
                    float alpha = clamp(
                        materialParams.baseOpacity + viewFresnel + bar1 + bar2 + bar3 + microScatter + canopySheen + circleRim + edgeRefract,
                        0.0,
                        0.28
                    );
                    float3 edgeColor = float3(0.58, 0.96, 0.92);
                    float3 warmSpotColor = float3(1.00, 0.91, 0.78);
                    float3 glassRgb = mix(materialParams.glassTint, warmSpotColor, clamp(bar3 * 12.0, 0.0, 0.55));
                    float3 finalRgb = mix(glassRgb, edgeColor, clamp(edgeRefract * 4.5, 0.0, 0.85));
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

    private fun buildPatoDomeMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.SIMPLE)
            .name("VZonePatoBeaconDome")
            .shading(MaterialBuilder.Shading.LIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "tintColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "opacity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "emissiveColor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float a = clamp(materialParams.opacity, 0.15, 0.90);
                    material.baseColor = float4(materialParams.tintColor * a, a);
                    material.metallic = 0.08;
                    material.roughness = 0.05;
                    material.reflectance = 1.0;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.02;
                    material.emissive = float4(
                        materialParams.emissiveColor.rgb * materialParams.emissiveColor.a,
                        0.0
                    );
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZonePatoBeaconDome")
    }

    private fun buildPushPrismCoreMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .quality(MaterialBuilder.ShaderQuality.HIGH)
            .specularAntiAliasing(true)
            .multiBounceAmbientOcclusion(true)
            .specularAmbientOcclusion(MaterialBuilder.SpecularAmbientOcclusion.BENT_NORMALS)
            .name("VZonePushPrismCore")
            .shading(MaterialBuilder.Shading.LIT)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "coreColorA")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "coreColorB")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "coreIntensity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "corePhase")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "corePrismMode")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float3 wp = getWorldPosition();
                    float mode = materialParams.corePrismMode;
                    float phase = materialParams.corePhase;
                    float3 emitCol = mix(materialParams.coreColorA, materialParams.coreColorB, 0.5 + 0.5 * sin(uv.x * 12.566 + phase));
                    float sparkle = 1.0;
                    if (mode > 1.5) {
                        // Mode 2: Multi-color shimmering RGB disco-crystal prism sparkle across 3D crystal facets!
                        float3 cell = floor(wp * 145.0 + float3(uv.x * 10.0, uv.y * 10.0, 0.0));
                        float h = sin(dot(cell, float3(12.9898, 78.233, 37.719))) * 43758.5453;
                        float cellSeed = fract(h);
                        float hueAng = cellSeed * 6.28318 + uv.x * 12.5663 + phase * 1.05;
                        float3 prismRgb = float3(
                            0.55 + 0.45 * cos(hueAng),
                            0.55 + 0.45 * cos(hueAng + 2.0944),
                            0.55 + 0.45 * cos(hueAng + 4.1888)
                        );
                        float glintWave = clamp(0.5 + 0.5 * sin(cellSeed * 37.6991 + phase * 2.4 + uv.y * 18.8495), 0.0, 1.0);
                        float glint2 = glintWave * glintWave;
                        float glint = glint2 * glint2 * 1.25;
                        emitCol = mix(emitCol, prismRgb, 0.84) + float3(0.42, 0.46, 0.55) * glint;
                        sparkle = 0.68 + 0.88 * glint;
                    } else if (mode > 0.5) {
                        // Mode 1: Blinding crimson Saki-Bare prism core detonation
                        float facet = 0.72 + 0.28 * sin(uv.x * 37.699 + phase * 1.4);
                        float strobe = 0.75 + 0.25 * sin(phase * 2.6);
                        sparkle = facet * strobe * 1.15;
                    } else {
                        // Mode 0: Serene crystalline breathing glow
                        sparkle = 0.84 + 0.16 * sin(uv.x * 18.8495 + phase);
                    }
                    material.baseColor.rgb = materialParams.baseColor;
                    material.metallic = 0.50;
                    material.roughness = 0.07;
                    material.reflectance = 1.0;
                    material.clearCoat = 1.0;
                    material.clearCoatRoughness = 0.025;
                    material.emissive = float4(emitCol * sparkle * materialParams.coreIntensity, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZonePushPrismCore")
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
                    float3 col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                    if (pat > 4.5) {
                        // Mode 5: Sharp discrete multi-color prism block rainbow wave across all 20 wing prisms & 12 side diamonds!
                        float blockId = floor(uv.x * 20.0);
                        float blockLocal = fract(uv.x * 20.0);
                        float prismEdge = smoothstep(0.0, 0.14, blockLocal) * smoothstep(1.0, 0.86, blockLocal);
                        float hAng = blockId * 0.8976 - phase * 1.35 + uv.y * 1.8;
                        col = float3(
                            0.54 + 0.46 * cos(hAng),
                            0.54 + 0.46 * cos(hAng + 2.0944),
                            0.54 + 0.46 * cos(hAng + 4.1888)
                        );
                        float chaser = 0.5 + 0.5 * sin(blockId * 1.2566 - phase * 2.2);
                        float sharpChase = chaser * chaser;
                        float strobe = 0.80 + 0.20 * sin(phase * 3.4 + blockId * 0.7854);
                        energy = (0.48 + 0.96 * sharpChase) * (0.45 + 0.55 * prismEdge) * strobe;
                    } else if (pat > 3.5) {
                        // Mode 4: FEVER / Saki-Bare high-energy cascading strobe wave
                        float c1 = 0.5 + 0.5 * sin(uv.x * 31.4159 - phase * 1.35 + uv.y * 6.28318);
                        float strobe = 0.72 + 0.28 * sin(phase * 2.4 + uv.x * 12.56637);
                        wave = c1;
                        col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                        energy = (0.68 + 0.62 * c1) * strobe;
                    } else if (pat > 2.5) {
                        // Mode 3: Hot SP Racing Gold/Crimson high-contrast per-prism traveling chevron pulse
                        float blockId = floor(uv.x * 14.0);
                        float runner = 0.5 + 0.5 * sin(blockId * 0.8976 - phase * 1.85);
                        float sharp = smoothstep(0.16, 0.90, runner);
                        sharp = sharp * sharp;
                        wave = sharp;
                        col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                        energy = 0.34 + 1.08 * sharp;
                    } else if (pat > 1.5) {
                        // Mode 2: Reach / PUSH crisp alternating block theater chase across individual prism blocks & diamonds
                        float blockId = floor(uv.x * 20.0);
                        float stepPhase = floor(phase * 1.6);
                        float alt = step(0.0, sin((blockId + stepPhase) * 3.14159265));
                        wave = alt;
                        col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                        energy = 0.36 + 0.96 * alt;
                    } else if (pat > 0.5) {
                        // Mode 1: Heso / Through entry bright upward prism ripple
                        float rip = 0.5 + 0.5 * sin(uv.x * 22.0 - phase * 1.4);
                        float crest = smoothstep(0.35, 0.95, rip);
                        wave = crest;
                        col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                        energy = 0.75 + 0.55 * crest;
                    }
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
                    float alpha = clamp(shape * materialParams.shadowOpacity, 0.0, 0.92);
                    material.baseColor = float4(materialParams.shadowColor * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneBallContactShadow")
    }

    /**
     * Analytical directional cast shadow for every 13.2 mm protruding brass playfield nail aligned
     * 1:1 with the primary overhead key light (-0.24, -0.52, -0.82): combines a tight wood-bore
     * contact AO ring at (0, 0), a penumbra-widening shaft shadow out to (-3.86, -8.37) mm, and a
     * soft circular brass nail-head shadow at (-3.50, -7.60) mm.
     */
    private fun buildPinCastShadowMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZonePinCastShadow")
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .depthWrite(false)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "shadowColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "shadowOpacity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    // Reconstruct exact local offset in millimeters matching buildPinCastShadowMesh bounds
                    float2 p = float2(mix(-8.8, 3.8, uv.x), mix(-13.2, 3.8, uv.y));

                    // 1. Tight wood-bore contact AO right around the brass seating washer (0, 0)
                    float dBase = length(p);
                    float baseAo = exp(-0.32 * dBase * dBase) * 0.74;

                    // 2. Key-light projected brass nail shaft capsule from (0, 0) -> (-3.86, -8.37) mm
                    float2 tip = float2(-3.86, -8.37);
                    float t = clamp(dot(p, tip) / dot(tip, tip), 0.0, 1.0);
                    float dShaft = length(p - tip * t);
                    float rShaft = mix(0.98, 1.38, t);
                    float penShaft = mix(0.58, 1.65, t);
                    float shaftMask = (1.0 - smoothstep(rShaft * 0.42, rShaft + penShaft, dShaft)) * mix(0.84, 0.60, t);

                    // 3. Soft area-light penumbra circular brass nail-head cast shadow at (-3.50, -7.60) mm
                    float dHead = length(p - float2(-3.50, -7.60));
                    float headMask = (1.0 - smoothstep(0.85, 3.35, dHead)) * 0.58;

                    float shape = max(baseAo, max(shaftMask, headMask)) + 0.10 * min(shaftMask, headMask);
                    float edgeFade =
                        smoothstep(0.0, 0.12, uv.x) * smoothstep(0.0, 0.12, 1.0 - uv.x) *
                        smoothstep(0.0, 0.12, uv.y) * smoothstep(0.0, 0.12, 1.0 - uv.y);
                    float alpha = clamp(shape * edgeFade * materialParams.shadowOpacity, 0.0, 0.74);
                    material.baseColor = float4(materialParams.shadowColor * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZonePinCastShadow")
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
