package com.vzone.pachinko.medal

import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.Entity
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.utils.Utils
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.render.MeshData
import com.vzone.pachinko.render.ProceduralIblBuilder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class MedalCameraMode(val label: String) {
    ARCADE_FRONT("筐体正面"),
    EDGE_MACRO("エッジ超接写"),
    TOWER_ANGLE("タワー斜め");

    fun next(): MedalCameraMode = entries[(ordinal + 1) % entries.size]
}

data class MedalFrameUiSnapshot(
    val telemetry: MedalTelemetrySnapshot = MedalTelemetrySnapshot(),
    val fps: Int = 60,
    val lastPayoutBurst: Int = 0
)

/**
 * Photorealistic Google Filament 1.82.0 3D PBR renderer for VZone's Japanese game-center medal pusher.
 *
 * Highlights:
 * - Full 16F HDR + ACES filmic tone mapping tuned for authentic warm-neutral arcade photography
 * - 4x MSAA custom resolve + FXAA + temporal dithering
 * - High-quality GTAO + bent normals + SSCT (`resolution = 0.5f` for GLES 3.0 texture-array safety)
 * - 2048px PCF dynamic overhead shadows + neutral arcade fluorescent key / cool fill / warm gold rim
 * - Zero-allocation pre-pooled 360-body rigid render pool for silver medals, gold 10-medals, and
 *   double-layered cellophane-wrapped candy rolls
 * - 3 curated camera presets (`筐体正面` / `エッジ超接写` / `タワー斜め`) + smooth free 3D orbit
 */
class MedalPusherRenderer(
    private val surfaceView: SurfaceView,
    private val haptics: HapticsController,
    private val onUiSnapshot: (MedalFrameUiSnapshot) -> Unit,
    private val nativeSim: MedalPusherNative = MedalPusherNative()
) {
    companion object {
        private const val SILVER_VARIANT_COUNT = 4
        private const val SILVER_VARIANT_POOL_SIZE = 200
        private const val GOLD_POOL_SIZE = 64
        private const val CANDY_BLUE_POOL_SIZE = 12
        private const val CANDY_RED_POOL_SIZE = 12

        // Exact Gold10 scale relative to Silver1 base mesh (r: 12.45/12.2, halfThick: 0.95/0.95 flush!)
        private const val GOLD_SCALE_XZ = 1.0205f
        private const val GOLD_SCALE_Y = 1.000f

        // Exact CandyRollRed50 scale relative to CandyRollBlue25 base mesh (halfLen: 24/23, r: 13.6/13.2)
        private const val RED_ROLL_SCALE_X = 1.043f
        private const val RED_ROLL_SCALE_YZ = 1.030f

        // Crisp zero-haze photographic idle bloom (keeps brushed stainless & silver coins razor-sharp!)
        private const val IDLE_BLOOM_STRENGTH = 0.035f
        private const val JACKPOT_BLOOM_STRENGTH = 0.18f
        private const val CAMERA_FOV_DEG = 44.0
    }

    private val choreographer = Choreographer.getInstance()
    private val displayHelper = DisplayHelper(surfaceView.context)
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)

    private lateinit var engine: Engine
    private lateinit var renderer: Renderer
    private lateinit var scene: Scene
    private lateinit var view: View
    private lateinit var camera: Camera
    @Entity private var cameraEntity: Int = 0
    private var swapChain: SwapChain? = null

    private lateinit var materials: MedalPusherMaterials
    private lateinit var envHandle: ProceduralIblBuilder.EnvironmentHandle
    private lateinit var colorGrading: ColorGrading
    private lateinit var dynamicBloomOptions: View.BloomOptions

    private val meshes = mutableListOf<MeshData>()
    private val staticEntities = mutableListOf<Int>()

    @Entity private var pusherTableEntity: Int = 0
    @Entity private var leftButtonCapEntity: Int = 0
    @Entity private var rightButtonCapEntity: Int = 0
    @Entity private var keyLightEntity: Int = 0
    @Entity private var frontFillLightEntity: Int = 0
    @Entity private var warmRimLightEntity: Int = 0
    @Entity private var cabinetAccentLightEntity: Int = 0

    // Pre-allocated zero-GC rigid body entity pools (4 distinct mint-design & patina silver pools!)
    private val silverVariantEntities = Array(SILVER_VARIANT_COUNT) { IntArray(SILVER_VARIANT_POOL_SIZE) }
    private val silverVariantInScene = Array(SILVER_VARIANT_COUNT) { BooleanArray(SILVER_VARIANT_POOL_SIZE) }
    private val silverVariantUsed = IntArray(SILVER_VARIANT_COUNT)
    private val goldMedalEntities = IntArray(GOLD_POOL_SIZE)
    private val goldInScene = BooleanArray(GOLD_POOL_SIZE)
    private val candyBlueCoreEntities = IntArray(CANDY_BLUE_POOL_SIZE)
    private val candyBlueWrapEntities = IntArray(CANDY_BLUE_POOL_SIZE)
    private val candyBlueInScene = BooleanArray(CANDY_BLUE_POOL_SIZE)
    private val candyRedCoreEntities = IntArray(CANDY_RED_POOL_SIZE)
    private val candyRedWrapEntities = IntArray(CANDY_RED_POOL_SIZE)
    private val candyRedInScene = BooleanArray(CANDY_RED_POOL_SIZE)

    private val bodyBuffer = FloatArray(MedalPusherNative.MAX_MEDALS * MedalPusherNative.FLOATS_PER_BODY)
    private val tempMat = FloatArray(16)

    // Camera & interactive 3D orbit state
    @Volatile private var cameraMode: MedalCameraMode = MedalCameraMode.ARCADE_FRONT
    @Volatile private var userOrbitYawDeg: Float = 0f
    @Volatile private var userOrbitPitchDeg: Float = 0f
    private var smoothYawDeg: Float = 0f
    private var smoothPitchDeg: Float = 19.0f
    private var smoothTargetX: Float = 0f
    private var smoothTargetY: Float = 0.045f
    private var smoothTargetZ: Float = -0.020f
    private var smoothDist: Float = 0.72f
    private var cameraSnapped: Boolean = false

    private var viewportWidth = 1080
    private var viewportHeight = 2400

    // Loop, dynamic lighting & haptics state
    private var initialized = false
    private var destroyed = false
    private var running = false
    private var lastFrameNanos = 0L
    private var elapsedSec = 0f
    private var uiThrottleAccum = 0f
    private var renderedFrames = 0
    private var fpsWindowStartNanos = 0L
    private var currentFps = 60

    private var smoothBloomStrength = IDLE_BLOOM_STRENGTH
    private var lastAppliedBloomStrength = IDLE_BLOOM_STRENGTH
    private var checkerFlashTimer = 0f
    private var insertButtonPulseTimer = 0f
    private var leftButtonPressDepth = 0f
    private var rightButtonPressDepth = 0f
    private lateinit var macroDofOptions: View.DepthOfFieldOptions
    private var lastDofEnabled = false
    private var payoutHapticCooldown = 0f
    private var lastSlotPhase = MedalTelemetrySnapshot.SLOT_PHASE_IDLE
    private var recentPayoutBurst = 0
    private var payoutBurstDecayTimer = 0f

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running || destroyed) return
            choreographer.postFrameCallback(this)
            renderFrame(frameTimeNanos)
        }
    }

    fun initialize() {
        if (initialized || destroyed) return
        Filament.init()
        Utils.init()

        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()

        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        view.camera = camera
        view.scene = scene

        // 1. Full 16F HDR color buffer + neutral warm-arcade ACES Filmic color grading
        view.renderQuality = View.RenderQuality().apply {
            hdrColorBuffer = View.QualityLevel.ULTRA
        }
        val aces = ToneMapper.ACES()
        colorGrading = ColorGrading.Builder()
            .quality(ColorGrading.QualityLevel.HIGH)
            .toneMapper(aces)
            .luminanceScaling(true)
            .gamutMapping(true)
            .exposure(0.06f)
            .contrast(1.05f)
            .saturation(1.02f)
            .build(engine)
        view.colorGrading = colorGrading

        // 2. 4x MSAA (tone-mapped custom resolve) + FXAA + temporal dithering
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
            enabled = true
            sampleCount = 4
            customResolve = true
        }
        view.antiAliasing = View.AntiAliasing.FXAA
        view.dithering = View.Dithering.TEMPORAL

        // 3. High-Quality GTAO + Bent Normals + SSCT (resolution = 0.5f STRICTLY for GLES 3.0 safety!)
        view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = true
            aoType = View.AmbientOcclusionOptions.AmbientOcclusionType.GTAO
            quality = View.QualityLevel.HIGH
            lowPassFilter = View.QualityLevel.HIGH
            upsampling = View.QualityLevel.HIGH
            resolution = 0.5f
            bentNormals = true
            intensity = 1.90f
            power = 1.38f
            radius = 0.024f
            bias = 0.00035f
            bilateralThreshold = 0.009f
            minHorizonAngleRad = 0.03f
            gtaoSampleSliceCount = 4
            gtaoSampleStepsPerSlice = 4
            gtaoThicknessHeuristic = 0.0025f
            ssctEnabled = true
            ssctLightConeRad = 0.80f
            ssctShadowDistance = 0.050f
            ssctContactDistanceMax = 0.020f
            ssctIntensity = 1.75f
            ssctLightDirection = floatArrayOf(-0.22f, -0.82f, -0.52f)
            ssctDepthBias = 0.0012f
            ssctDepthSlopeBias = 0.0012f
            ssctSampleCount = 6
            ssctRayCount = 2
        }

        // 4. 2048px PCF Dynamic Shadows
        view.isShadowingEnabled = true
        view.shadowType = View.ShadowType.PCF
        view.softShadowOptions = View.SoftShadowOptions().apply {
            penumbraScale = 1.0f
            penumbraRatioScale = 1.15f
        }

        // 5. Subtle natural bloom (0.10 idle -> 0.26 on JACKPOT, keeping stainless reflections crisp)
        dynamicBloomOptions = View.BloomOptions().apply {
            enabled = true
            quality = View.QualityLevel.HIGH
            strength = IDLE_BLOOM_STRENGTH
            resolution = 480
            levels = 6
            threshold = true
            highlight = 1400f
            blendMode = View.BloomOptions.BlendMode.ADD
        }
        view.bloomOptions = dynamicBloomOptions

        // 5b. Physical DSLR Camera Exposure (f/4.0, 1/2000s, ISO 100 -> exact EV100 = 14.97 parity with default!)
        //     + Subtle Macro Depth-of-Field (active on EDGE_MACRO focusing cleanly on the front 14-layer tower!)
        //     + Delicate Photographic Lens Vignette
        camera.setExposure(4.0f, 1.0f / 2000.0f, 100.0f)
        macroDofOptions = View.DepthOfFieldOptions().apply {
            enabled = false
            cocScale = 0.72f
            cocAspectRatio = 1.0f
            maxApertureDiameter = 0.012f
            nativeResolution = false
            filter = View.DepthOfFieldOptions.Filter.MEDIAN
            foregroundRingCount = 3
            backgroundRingCount = 4
            fastGatherRingCount = 3
            maxForegroundCOC = 14
            maxBackgroundCOC = 18
        }
        view.depthOfFieldOptions = macroDofOptions
        view.vignetteOptions = View.VignetteOptions().apply {
            enabled = true
            midPoint = 0.74f
            roundness = 0.65f
            feather = 0.70f
            color = floatArrayOf(0.010f, 0.012f, 0.016f, 0.22f)
        }

        // 6. Bright overhead game-center fluorescent softbox IBL (horizontal silver medals & brushed stainless gleam!)
        envHandle = ProceduralIblBuilder.buildArcadeBrightEnvironment(engine)
        scene.indirectLight = envHandle.indirectLight
        scene.skybox = envHandle.skybox

        materials = MedalPusherMaterials(engine)

        buildLights()
        buildStaticScene()
        buildDynamicPools()

        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                if (destroyed) return
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
                displayHelper.attach(renderer, surfaceView.display)
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()
                swapChain?.let {
                    if (!destroyed) {
                        engine.destroySwapChain(it)
                        engine.flushAndWait()
                    }
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                if (destroyed) return
                viewportWidth = width.coerceAtLeast(1)
                viewportHeight = height.coerceAtLeast(1)
                view.viewport = Viewport(0, 0, viewportWidth, viewportHeight)
                val aspect = viewportWidth.toDouble() / viewportHeight.toDouble()
                camera.setProjection(CAMERA_FOV_DEG, aspect, 0.02, 4.0, Camera.Fov.VERTICAL)
                applyCameraTransform(dt = 1.0f, snap = !cameraSnapped)
                cameraSnapped = true
            }
        }
        uiHelper.attachTo(surfaceView)
        initialized = true
    }

    fun resume() {
        if (!initialized || destroyed || running) return
        running = true
        lastFrameNanos = 0L
        fpsWindowStartNanos = 0L
        renderedFrames = 0
        nativeSim.startAudio()
        choreographer.postFrameCallback(frameCallback)
    }

    fun pause() {
        if (!running) return
        running = false
        lastFrameNanos = 0L
        choreographer.removeFrameCallback(frameCallback)
        nativeSim.stopAudio()
    }

    fun setCameraMode(mode: MedalCameraMode) {
        cameraMode = mode
        userOrbitYawDeg = 0f
        userOrbitPitchDeg = 0f
    }

    fun addOrbitDelta(deltaYawDeg: Float, deltaPitchDeg: Float) {
        userOrbitYawDeg = (userOrbitYawDeg + deltaYawDeg).coerceIn(-48f, 48f)
        userOrbitPitchDeg = (userOrbitPitchDeg + deltaPitchDeg).coerceIn(-16f, 28f)
    }

    fun resetOrbit() {
        userOrbitYawDeg = 0f
        userOrbitPitchDeg = 0f
    }

    fun setMuted(muted: Boolean) {
        nativeSim.setMuted(muted)
    }

    fun dropMedal(aimNorm: Float): Boolean {
        if (destroyed) return false
        val dropped = nativeSim.dropMedal(aimNorm)
        if (dropped) {
            insertButtonPulseTimer = 1.0f
            if (aimNorm <= 0.05f) leftButtonPressDepth = 1.0f
            if (aimNorm >= -0.05f) rightButtonPressDepth = 1.0f
            haptics.onSolenoidLaunch(0.45f)
        }
        return dropped
    }

    fun spawnTowerBonus() {
        if (destroyed) return
        nativeSim.spawnTowerBonus()
        checkerFlashTimer = maxOf(checkerFlashTimer, 0.75f)
        haptics.onHesoEntry()
    }

    fun triggerJackpotShower(count: Int = 55) {
        if (destroyed) return
        nativeSim.triggerJackpotShower(count)
        checkerFlashTimer = 1.0f
        haptics.onVZoneFever()
    }

    fun addCredits(delta: Long) {
        if (destroyed) return
        nativeSim.addCredits(delta)
        insertButtonPulseTimer = maxOf(insertButtonPulseTimer, 0.6f)
        haptics.onSidePocketEntry()
    }

    fun resetField() {
        if (destroyed) return
        nativeSim.reset()
        recentPayoutBurst = 0
        payoutBurstDecayTimer = 0f
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        pause()

        if (initialized) {
            uiHelper.detach()
            displayHelper.detach()
            swapChain?.let {
                engine.destroySwapChain(it)
                engine.flushAndWait()
                swapChain = null
            }

            val em = EntityManager.get()

            for (e in staticEntities) {
                if (e != 0) {
                    scene.remove(e)
                    engine.destroyEntity(e)
                    em.destroy(e)
                }
            }
            staticEntities.clear()

            for (v in 0 until SILVER_VARIANT_COUNT) {
                destroyPool(silverVariantEntities[v], silverVariantInScene[v], em)
            }
            destroyPool(goldMedalEntities, goldInScene, em)
            destroyPool(candyBlueCoreEntities, candyBlueInScene, em, clearFlags = false)
            destroyPool(candyBlueWrapEntities, candyBlueInScene, em, clearFlags = true)
            destroyPool(candyRedCoreEntities, candyRedInScene, em, clearFlags = false)
            destroyPool(candyRedWrapEntities, candyRedInScene, em, clearFlags = true)

            listOf(
                pusherTableEntity,
                leftButtonCapEntity,
                rightButtonCapEntity,
                keyLightEntity,
                frontFillLightEntity,
                warmRimLightEntity,
                cabinetAccentLightEntity
            ).forEach { e ->
                if (e != 0) {
                    scene.remove(e)
                    engine.destroyEntity(e)
                    em.destroy(e)
                }
            }
            pusherTableEntity = 0
            leftButtonCapEntity = 0
            rightButtonCapEntity = 0
            keyLightEntity = 0
            frontFillLightEntity = 0
            warmRimLightEntity = 0
            cabinetAccentLightEntity = 0

            meshes.forEach { it.destroy(engine) }
            meshes.clear()

            materials.destroy()
            envHandle.destroy(engine)
            engine.destroyColorGrading(colorGrading)

            if (cameraEntity != 0) {
                engine.destroyCameraComponent(cameraEntity)
                em.destroy(cameraEntity)
                cameraEntity = 0
            }
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyRenderer(renderer)
            engine.destroy()
            initialized = false
        }

        nativeSim.close()
    }

    // =========================================================================
    // Scene & Lighting Construction
    // =========================================================================

    private fun buildLights() {
        val em = EntityManager.get()

        // 1. Neutral-warm overhead arcade fluorescent key light with soft 2048px PCF shadows
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.988f, 0.962f)
            .intensity(72_000f)
            .direction(-0.22f, -0.82f, -0.52f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 2048
                    shadowCascades = 1
                    constantBias = 0.00022f
                    normalBias = 0.28f
                    polygonOffsetConstant = 0.45f
                    polygonOffsetSlope = 1.4f
                    shadowBulbRadius = 0.024f
                    screenSpaceContactShadows = true
                    stepCount = 8
                    maxShadowDistance = 0.065f
                }
            )
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        // 2. Soft cool-white front-top arcade ceiling fill light (sculpts engravings without washing shadows!)
        frontFillLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.94f, 0.97f, 1.0f)
            .intensity(56f)
            .position(0.22f, 0.36f, 0.46f)
            .falloff(2.10f)
            .build(engine, frontFillLightEntity)
        scene.addEntity(frontFillLightEntity)

        // 3. Subtle warm-neutral left-overhead arcade ceiling rim (carves 14-layer tower rings & gold glint!)
        warmRimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.94f, 0.84f)
            .intensity(42f)
            .position(-0.30f, 0.30f, 0.08f)
            .falloff(1.85f)
            .build(engine, warmRimLightEntity)
        scene.addEntity(warmRimLightEntity)

        // 4. Dynamic arcade backboard / checker / jackpot celebration fill point light
        cabinetAccentLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.24f, 0.78f, 1.0f)
            .intensity(10f)
            .position(0.0f, 0.20f, -0.06f)
            .falloff(0.85f)
            .build(engine, cabinetAccentLightEntity)
        scene.addEntity(cabinetAccentLightEntity)
    }

    private fun buildStaticScene() {
        addStaticRenderable(
            registerMesh(MedalMeshes.buildLowerStainlessDeckMesh(engine)),
            materials.brushedStainlessDeck,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildFrontApronPlateMesh(engine)),
            materials.brushedStainlessApron,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildFrontApronScrewsMesh(engine)),
            materials.chromeHardware,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildGoldEdgeTrimRailsMesh(engine)),
            materials.goldTrimRail,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildCabinetStripedSideWallsMesh(engine)),
            materials.cabinetWhiteWall,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildCabinetPlainShellMesh(engine)),
            materials.cabinetPlainWhite,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildWoodSideCheeksMesh(engine)),
            materials.woodSideCheek,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildStainlessHoppersMesh(engine)),
            materials.chromeHardware,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildBackboardPlateMesh(engine)),
            materials.backboardPanel,
            castShadows = false,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildBackboardBrassPegsMesh(engine)),
            materials.goldTrimRail,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildLedConsoleStripMesh(engine)),
            materials.ledConsolePanel,
            castShadows = false,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildPayoutTroughMesh(engine)),
            materials.darkPayoutTrough,
            castShadows = true,
            receiveShadows = true
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildCheckerLedOnlyMesh(engine)),
            materials.checkerGlowLed,
            castShadows = false,
            receiveShadows = false
        )
        addStaticRenderable(
            registerMesh(MedalMeshes.buildChuteMetalClampsMesh(engine)),
            materials.chromeHardware,
            castShadows = true,
            receiveShadows = true
        )
        addTransparentRenderable(
            registerMesh(MedalMeshes.buildAcrylicCoinChutesMesh(engine)),
            materials.acrylicChute,
            priority = 6
        )
    }

    private fun buildDynamicPools() {
        val em = EntityManager.get()

        // Dynamic reciprocating upper brushed-stainless pusher table
        val pusherMesh = registerMesh(MedalMeshes.buildStainlessPusherTableMesh(engine))
        pusherTableEntity = em.create()
        RenderableManager.Builder(1)
            .boundingBox(pusherMesh.boundingBox)
            .geometry(
                0,
                RenderableManager.PrimitiveType.TRIANGLES,
                pusherMesh.vertexBuffer,
                pusherMesh.indexBuffer,
                0,
                pusherMesh.indexCount
            )
            .material(0, materials.brushedStainlessDeck)
            .culling(false)
            .castShadows(true)
            .receiveShadows(true)
            .build(engine, pusherTableEntity)
        scene.addEntity(pusherTableEntity)

        // Tactile left & right 3D `投入` pushbutton caps (physically depress -3.5 mm on coin insert!)
        leftButtonCapEntity = createPooledRenderable(
            em = em,
            mesh = registerMesh(MedalMeshes.buildInsertButtonCapMesh(engine, isRight = false)),
            material = materials.checkerGlowLed,
            castShadows = false,
            receiveShadows = false
        )
        scene.addEntity(leftButtonCapEntity)
        rightButtonCapEntity = createPooledRenderable(
            em = em,
            mesh = registerMesh(MedalMeshes.buildInsertButtonCapMesh(engine, isRight = true)),
            material = materials.checkerGlowLed,
            castShadows = false,
            receiveShadows = false
        )
        scene.addEntity(rightButtonCapEntity)

        val medalMesh = registerMesh(MedalMeshes.buildEmbossedMedalMesh(engine))
        val candyCoreMesh = registerMesh(MedalMeshes.buildCandyRollCoreMesh(engine))
        val candyWrapMesh = registerMesh(MedalMeshes.buildCandyRollWrapperMesh(engine))

        for (v in 0 until SILVER_VARIANT_COUNT) {
            val mat = materials.silverVariants[v]
            for (i in 0 until SILVER_VARIANT_POOL_SIZE) {
                silverVariantEntities[v][i] = createPooledRenderable(
                    em = em,
                    mesh = medalMesh,
                    material = mat,
                    castShadows = true,
                    receiveShadows = true
                )
            }
        }
        for (i in 0 until GOLD_POOL_SIZE) {
            goldMedalEntities[i] = createPooledRenderable(
                em = em,
                mesh = medalMesh,
                material = materials.gold10Medal,
                castShadows = true,
                receiveShadows = true
            )
        }
        for (i in 0 until CANDY_BLUE_POOL_SIZE) {
            candyBlueCoreEntities[i] = createPooledRenderable(
                em = em,
                mesh = candyCoreMesh,
                material = materials.candyRollCoreSilver,
                castShadows = true,
                receiveShadows = true
            )
            candyBlueWrapEntities[i] = createPooledRenderable(
                em = em,
                mesh = candyWrapMesh,
                material = materials.candyWrapperBlue,
                castShadows = false,
                receiveShadows = true,
                priority = 6
            )
        }
        for (i in 0 until CANDY_RED_POOL_SIZE) {
            candyRedCoreEntities[i] = createPooledRenderable(
                em = em,
                mesh = candyCoreMesh,
                material = materials.candyRollCoreGold,
                castShadows = true,
                receiveShadows = true
            )
            candyRedWrapEntities[i] = createPooledRenderable(
                em = em,
                mesh = candyWrapMesh,
                material = materials.candyWrapperRed,
                castShadows = false,
                receiveShadows = true,
                priority = 6
            )
        }
    }

    // =========================================================================
    // Per-Frame Simulation, Pool Transform Sync, Lighting & Render
    // =========================================================================

    private fun renderFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) * 1e-9f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos
        elapsedSec += dt

        // 1. Step C++20 3D medal rigid-body physics & drain telemetry
        val (activeBodies, telemetry) = nativeSim.stepAndRead(dt, bodyBuffer)
        val tm = engine.transformManager

        // 2. Update reciprocating upper brushed-stainless pusher table
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0f, 0f, telemetry.pusherZ)
        tm.setTransform(tm.getInstance(pusherTableEntity), tempMat)

        // 2b. Animate physical 3D left/right `投入` pushbutton spring depression (-3.5 mm)
        leftButtonPressDepth = (leftButtonPressDepth - dt * 7.5f).coerceAtLeast(0f)
        rightButtonPressDepth = (rightButtonPressDepth - dt * 7.5f).coerceAtLeast(0f)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0f, -0.0035f * leftButtonPressDepth, 0f)
        tm.setTransform(tm.getInstance(leftButtonCapEntity), tempMat)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0f, -0.0035f * rightButtonPressDepth, 0f)
        tm.setTransform(tm.getInstance(rightButtonCapEntity), tempMat)

        // 2c. Update live physical 3D 7-segment LED console strip (only uploads GPU texture on value change)
        materials.updateLedConsoleDigits(
            credits = telemetry.credits,
            payout = telemetry.totalPaidOut,
            d0 = telemetry.slotDigit0,
            d1 = telemetry.slotDigit1,
            d2 = telemetry.slotDigit2,
            jackpot = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_JACKPOT
        )

        // 3. Sync 360-body rigid render pool across 4 persistent mint-design/patina silver variants (zero GC!)
        silverVariantUsed.fill(0)
        var goldUsed = 0
        var blueUsed = 0
        var redUsed = 0

        fun placeSilverVariant(vPreferred: Int, qx: Float, qy: Float, qz: Float, qw: Float, tx: Float, ty: Float, tz: Float) {
            var v = vPreferred and 3
            if (silverVariantUsed[v] >= SILVER_VARIANT_POOL_SIZE) {
                for (alt in 0 until SILVER_VARIANT_COUNT) {
                    if (silverVariantUsed[alt] < SILVER_VARIANT_POOL_SIZE) {
                        v = alt
                        break
                    }
                }
            }
            val slot = silverVariantUsed[v]
            if (slot < SILVER_VARIANT_POOL_SIZE) {
                val entity = silverVariantEntities[v][slot]
                if (!silverVariantInScene[v][slot]) {
                    scene.addEntity(entity)
                    silverVariantInScene[v][slot] = true
                }
                quatAndTranslationToMat4(qx, qy, qz, qw, tx, ty, tz, tempMat)
                tm.setTransform(tm.getInstance(entity), tempMat)
                silverVariantUsed[v] = slot + 1
            }
        }

        for (i in 0 until activeBodies) {
            val base = i * MedalPusherNative.FLOATS_PER_BODY
            val tx = bodyBuffer[base]
            val ty = bodyBuffer[base + 1]
            val tz = bodyBuffer[base + 2]
            val qx = bodyBuffer[base + 3]
            val qy = bodyBuffer[base + 4]
            val qz = bodyBuffer[base + 5]
            val qw = bodyBuffer[base + 6]
            val packedKind = bodyBuffer[base + 7]
            val kind = MedalPusherNative.decodeKind(packedKind)
            val variant = MedalPusherNative.decodeVariant(packedKind)

            when (kind) {
                MedalPusherNative.KIND_GOLD_10 -> {
                    if (goldUsed < GOLD_POOL_SIZE) {
                        val entity = goldMedalEntities[goldUsed]
                        if (!goldInScene[goldUsed]) {
                            scene.addEntity(entity)
                            goldInScene[goldUsed] = true
                        }
                        quatScaleAndTranslationToMat4(
                            qx, qy, qz, qw,
                            GOLD_SCALE_XZ, GOLD_SCALE_Y, GOLD_SCALE_XZ,
                            tx, ty, tz,
                            tempMat
                        )
                        tm.setTransform(tm.getInstance(entity), tempMat)
                        goldUsed++
                    } else {
                        placeSilverVariant(variant, qx, qy, qz, qw, tx, ty, tz)
                    }
                }
                MedalPusherNative.KIND_CANDY_BLUE_25 -> {
                    if (blueUsed < CANDY_BLUE_POOL_SIZE) {
                        val coreE = candyBlueCoreEntities[blueUsed]
                        val wrapE = candyBlueWrapEntities[blueUsed]
                        if (!candyBlueInScene[blueUsed]) {
                            scene.addEntity(coreE)
                            scene.addEntity(wrapE)
                            candyBlueInScene[blueUsed] = true
                        }
                        quatAndTranslationToMat4(qx, qy, qz, qw, tx, ty, tz, tempMat)
                        tm.setTransform(tm.getInstance(coreE), tempMat)
                        tm.setTransform(tm.getInstance(wrapE), tempMat)
                        blueUsed++
                    }
                }
                MedalPusherNative.KIND_CANDY_RED_50 -> {
                    if (redUsed < CANDY_RED_POOL_SIZE) {
                        val coreE = candyRedCoreEntities[redUsed]
                        val wrapE = candyRedWrapEntities[redUsed]
                        if (!candyRedInScene[redUsed]) {
                            scene.addEntity(coreE)
                            scene.addEntity(wrapE)
                            candyRedInScene[redUsed] = true
                        }
                        quatScaleAndTranslationToMat4(
                            qx, qy, qz, qw,
                            RED_ROLL_SCALE_X, RED_ROLL_SCALE_YZ, RED_ROLL_SCALE_YZ,
                            tx, ty, tz,
                            tempMat
                        )
                        tm.setTransform(tm.getInstance(coreE), tempMat)
                        tm.setTransform(tm.getInstance(wrapE), tempMat)
                        redUsed++
                    }
                }
                else -> {
                    placeSilverVariant(variant, qx, qy, qz, qw, tx, ty, tz)
                }
            }
        }

        // Detach unused pool slots cleanly
        for (v in 0 until SILVER_VARIANT_COUNT) {
            for (i in silverVariantUsed[v] until SILVER_VARIANT_POOL_SIZE) {
                if (silverVariantInScene[v][i]) {
                    scene.remove(silverVariantEntities[v][i])
                    silverVariantInScene[v][i] = false
                }
            }
        }
        for (i in goldUsed until GOLD_POOL_SIZE) {
            if (goldInScene[i]) {
                scene.remove(goldMedalEntities[i])
                goldInScene[i] = false
            }
        }
        for (i in blueUsed until CANDY_BLUE_POOL_SIZE) {
            if (candyBlueInScene[i]) {
                scene.remove(candyBlueCoreEntities[i])
                scene.remove(candyBlueWrapEntities[i])
                candyBlueInScene[i] = false
            }
        }
        for (i in redUsed until CANDY_RED_POOL_SIZE) {
            if (candyRedInScene[i]) {
                scene.remove(candyRedCoreEntities[i])
                scene.remove(candyRedWrapEntities[i])
                candyRedInScene[i] = false
            }
        }

        // 4. Haptics, cabinet illumination & subtle bloom response
        payoutHapticCooldown = (payoutHapticCooldown - dt).coerceAtLeast(0f)
        checkerFlashTimer = (checkerFlashTimer - dt * 2.2f).coerceAtLeast(0f)
        insertButtonPulseTimer = (insertButtonPulseTimer - dt * 3.4f).coerceAtLeast(0f)

        if (telemetry.frameCheckerHits > 0) {
            checkerFlashTimer = 1.0f
            haptics.onHesoEntry()
        }
        if (telemetry.framePayoutMedals > 0) {
            recentPayoutBurst += telemetry.framePayoutMedals
            payoutBurstDecayTimer = 1.35f
            if (payoutHapticCooldown <= 0f) {
                if (telemetry.framePayoutMedals >= 10) {
                    haptics.onHesoEntry()
                } else {
                    haptics.onSidePocketEntry()
                }
                payoutHapticCooldown = 0.065f
            }
        } else if (payoutBurstDecayTimer > 0f) {
            payoutBurstDecayTimer = (payoutBurstDecayTimer - dt).coerceAtLeast(0f)
            if (payoutBurstDecayTimer <= 0f) {
                recentPayoutBurst = 0
            }
        }

        val isJackpot = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_JACKPOT
        val isWin = telemetry.slotPhase == MedalTelemetrySnapshot.SLOT_PHASE_WIN
        if (isJackpot && lastSlotPhase != MedalTelemetrySnapshot.SLOT_PHASE_JACKPOT) {
            haptics.onVZoneFever()
        }
        lastSlotPhase = telemetry.slotPhase

        val jackpotIntensity = when {
            isJackpot -> 1.0f
            isWin -> 0.52f
            else -> telemetry.slotGlow * 0.25f
        }
        materials.updateDynamicLights(
            timeSeconds = elapsedSec,
            checkerFlash = checkerFlashTimer,
            jackpotIntensity = jackpotIntensity,
            insertButtonPulse = insertButtonPulseTimer
        )

        val accentInst = engine.lightManager.getInstance(cabinetAccentLightEntity)
        if (accentInst != 0) {
            val jpPulse = 0.5f + 0.5f * sin(elapsedSec * 12f)
            if (isJackpot || isWin) {
                engine.lightManager.setColor(accentInst, 1.0f, 0.78f + 0.14f * jpPulse, 0.28f)
                engine.lightManager.setIntensity(accentInst, 42f + 46f * jackpotIntensity * (0.65f + 0.35f * jpPulse))
            } else {
                engine.lightManager.setColor(accentInst, 0.24f + 0.52f * checkerFlashTimer, 0.78f, 1.0f)
                engine.lightManager.setIntensity(accentInst, 10f + 36f * checkerFlashTimer)
            }
        }

        val targetBloom = IDLE_BLOOM_STRENGTH + (JACKPOT_BLOOM_STRENGTH - IDLE_BLOOM_STRENGTH) * jackpotIntensity
        smoothBloomStrength += (targetBloom - smoothBloomStrength) * (1f - exp(-dt * 7.5f))
        if (abs(smoothBloomStrength - lastAppliedBloomStrength) > 0.004f) {
            dynamicBloomOptions.strength = smoothBloomStrength
            view.bloomOptions = dynamicBloomOptions
            lastAppliedBloomStrength = smoothBloomStrength
        }

        // 5. Update smooth camera framing
        applyCameraTransform(dt = dt, snap = false)

        // 6. Render Filament frame
        val sc = swapChain
        if (sc != null && uiHelper.isReadyToRender) {
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view)
                renderer.endFrame()
                if (fpsWindowStartNanos == 0L) fpsWindowStartNanos = frameTimeNanos
                renderedFrames++
                val windowSec = (frameTimeNanos - fpsWindowStartNanos) * 1e-9f
                if (windowSec >= 0.5f) {
                    currentFps = (renderedFrames / windowSec).toInt().coerceIn(1, 240)
                    renderedFrames = 0
                    fpsWindowStartNanos = frameTimeNanos
                }
            }
        }

        // 7. Throttled HUD snapshot push (~20 Hz or immediate on score/slot events)
        uiThrottleAccum += dt
        val urgent = telemetry.framePayoutMedals > 0 || telemetry.frameCheckerHits > 0 ||
            telemetry.slotPhase != MedalTelemetrySnapshot.SLOT_PHASE_IDLE
        if (uiThrottleAccum >= 0.05f || urgent) {
            uiThrottleAccum = 0f
            onUiSnapshot(
                MedalFrameUiSnapshot(
                    telemetry = telemetry,
                    fps = currentFps,
                    lastPayoutBurst = recentPayoutBurst
                )
            )
        }
    }

    private fun applyCameraTransform(dt: Float, snap: Boolean) {
        val aspect = viewportWidth.toDouble() / viewportHeight.coerceAtLeast(1).toDouble()
        val halfTanV = tan(Math.toRadians(CAMERA_FOV_DEG * 0.5))
        val isPortrait = aspect < 0.78

        val desiredYaw: Float
        val desiredPitch: Float
        val desiredTx: Float
        val desiredTy: Float
        val desiredTz: Float
        val desiredDist: Float

        when (cameraMode) {
            MedalCameraMode.ARCADE_FRONT -> {
                // Edge-to-edge authentic game-center front framing: walnut cheeks, striped white walls,
                // machined chute hinges, 100% unobstructed V-ZONE MEDAL / JACKPOT backboard, dense
                // shingled coin beds, 14-layer tower, apron + chrome screws, AND lower tray coins!
                desiredYaw = userOrbitYawDeg
                desiredPitch = (if (isPortrait) 27.5f else 21.0f) + userOrbitPitchDeg
                desiredTx = 0.0f
                desiredTy = if (isPortrait) 0.005f else 0.044f
                desiredTz = 0.012f
                val distW = 0.214 / (aspect * halfTanV)
                val distH = 0.218 / halfTanV
                desiredDist = maxOf(0.515, distW, distH).toFloat()
            }
            MedalCameraMode.EDGE_MACRO -> {
                desiredYaw = -26.0f + userOrbitYawDeg
                desiredPitch = 23.5f + userOrbitPitchDeg
                desiredTx = 0.002f
                desiredTy = if (isPortrait) 0.006f else 0.018f
                desiredTz = 0.126f
                desiredDist = maxOf(0.20, 0.070 / (aspect * halfTanV)).coerceAtMost(0.30).toFloat()
            }
            MedalCameraMode.TOWER_ANGLE -> {
                desiredYaw = 26.0f + userOrbitYawDeg
                desiredPitch = 27.5f + userOrbitPitchDeg
                desiredTx = 0.0f
                desiredTy = if (isPortrait) 0.018f else 0.042f
                desiredTz = 0.048f
                desiredDist = maxOf(0.39, 0.180 / (aspect * halfTanV)).coerceAtMost(0.92).toFloat()
            }
        }

        if (snap) {
            smoothYawDeg = desiredYaw
            smoothPitchDeg = desiredPitch
            smoothTargetX = desiredTx
            smoothTargetY = desiredTy
            smoothTargetZ = desiredTz
            smoothDist = desiredDist
        } else {
            val alpha = (1f - exp(-dt * 9.0f)).coerceIn(0.08f, 1.0f)
            smoothYawDeg += (desiredYaw - smoothYawDeg) * alpha
            smoothPitchDeg += (desiredPitch - smoothPitchDeg) * alpha
            smoothTargetX += (desiredTx - smoothTargetX) * alpha
            smoothTargetY += (desiredTy - smoothTargetY) * alpha
            smoothTargetZ += (desiredTz - smoothTargetZ) * alpha
            smoothDist += (desiredDist - smoothDist) * alpha
        }

        val yawRad = smoothYawDeg * PI / 180.0
        val pitchRad = smoothPitchDeg * PI / 180.0
        val eyeX = smoothTargetX + smoothDist * cos(pitchRad) * sin(yawRad)
        val eyeY = smoothTargetY + smoothDist * sin(pitchRad)
        val eyeZ = smoothTargetZ + smoothDist * cos(pitchRad) * cos(yawRad)

        camera.lookAt(
            eyeX, eyeY, eyeZ,
            smoothTargetX.toDouble(), smoothTargetY.toDouble(), smoothTargetZ.toDouble(),
            0.0, 1.0, 0.0
        )

        // Authentic DSLR Macro Depth-of-Field locked onto the front 14-layer tower during EDGE_MACRO!
        val wantDof = (cameraMode == MedalCameraMode.EDGE_MACRO)
        camera.setFocusDistance(smoothDist.coerceIn(0.16f, 0.90f))
        if (wantDof != lastDofEnabled) {
            macroDofOptions.enabled = wantDof
            view.depthOfFieldOptions = macroDofOptions
            lastDofEnabled = wantDof
        }
    }

    // =========================================================================
    // Entity & Math Helpers
    // =========================================================================

    private fun registerMesh(mesh: MeshData): MeshData {
        meshes.add(mesh)
        return mesh
    }

    private fun addStaticRenderable(
        mesh: MeshData,
        material: MaterialInstance,
        castShadows: Boolean,
        receiveShadows: Boolean
    ): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(
                0,
                RenderableManager.PrimitiveType.TRIANGLES,
                mesh.vertexBuffer,
                mesh.indexBuffer,
                0,
                mesh.indexCount
            )
            .material(0, material)
            .culling(false)
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
            .build(engine, entity)
        scene.addEntity(entity)
        staticEntities.add(entity)
        return entity
    }

    private fun addTransparentRenderable(
        mesh: MeshData,
        material: MaterialInstance,
        priority: Int
    ): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(
                0,
                RenderableManager.PrimitiveType.TRIANGLES,
                mesh.vertexBuffer,
                mesh.indexBuffer,
                0,
                mesh.indexCount
            )
            .material(0, material)
            .priority(priority)
            .culling(false)
            .castShadows(false)
            .receiveShadows(true)
            .build(engine, entity)
        scene.addEntity(entity)
        staticEntities.add(entity)
        return entity
    }

    private fun createPooledRenderable(
        em: EntityManager,
        mesh: MeshData,
        material: MaterialInstance,
        castShadows: Boolean,
        receiveShadows: Boolean,
        priority: Int? = null
    ): Int {
        val entity = em.create()
        val builder = RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(
                0,
                RenderableManager.PrimitiveType.TRIANGLES,
                mesh.vertexBuffer,
                mesh.indexBuffer,
                0,
                mesh.indexCount
            )
            .material(0, material)
            .culling(false)
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
        if (priority != null) {
            builder.priority(priority)
        }
        builder.build(engine, entity)
        return entity
    }

    private fun destroyPool(
        entities: IntArray,
        inScene: BooleanArray,
        em: EntityManager,
        clearFlags: Boolean = true
    ) {
        for (i in entities.indices) {
            val e = entities[i]
            if (e != 0) {
                if (inScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                entities[i] = 0
                if (clearFlags) inScene[i] = false
            }
        }
    }

    private fun quatAndTranslationToMat4(
        qxIn: Float, qyIn: Float, qzIn: Float, qwIn: Float,
        tx: Float, ty: Float, tz: Float,
        out: FloatArray
    ) {
        val normSq = qxIn * qxIn + qyIn * qyIn + qzIn * qzIn + qwIn * qwIn
        val inv = if (normSq > 1e-8f) 1f / sqrt(normSq) else 1f
        val qx = if (normSq > 1e-8f) qxIn * inv else 0f
        val qy = if (normSq > 1e-8f) qyIn * inv else 0f
        val qz = if (normSq > 1e-8f) qzIn * inv else 0f
        val qw = if (normSq > 1e-8f) qwIn * inv else 1f

        val xx = qx * qx
        val yy = qy * qy
        val zz = qz * qz
        val xy = qx * qy
        val xz = qx * qz
        val yz = qy * qz
        val wx = qw * qx
        val wy = qw * qy
        val wz = qw * qz

        out[0] = 1f - 2f * (yy + zz); out[1] = 2f * (xy + wz); out[2] = 2f * (xz - wy); out[3] = 0f
        out[4] = 2f * (xy - wz); out[5] = 1f - 2f * (xx + zz); out[6] = 2f * (yz + wx); out[7] = 0f
        out[8] = 2f * (xz + wy); out[9] = 2f * (yz - wx); out[10] = 1f - 2f * (xx + yy); out[11] = 0f
        out[12] = tx; out[13] = ty; out[14] = tz; out[15] = 1f
    }

    private fun quatScaleAndTranslationToMat4(
        qxIn: Float, qyIn: Float, qzIn: Float, qwIn: Float,
        sx: Float, sy: Float, sz: Float,
        tx: Float, ty: Float, tz: Float,
        out: FloatArray
    ) {
        val normSq = qxIn * qxIn + qyIn * qyIn + qzIn * qzIn + qwIn * qwIn
        val inv = if (normSq > 1e-8f) 1f / sqrt(normSq) else 1f
        val qx = if (normSq > 1e-8f) qxIn * inv else 0f
        val qy = if (normSq > 1e-8f) qyIn * inv else 0f
        val qz = if (normSq > 1e-8f) qzIn * inv else 0f
        val qw = if (normSq > 1e-8f) qwIn * inv else 1f

        val xx = qx * qx
        val yy = qy * qy
        val zz = qz * qz
        val xy = qx * qy
        val xz = qx * qz
        val yz = qy * qz
        val wx = qw * qx
        val wy = qw * qy
        val wz = qw * qz

        out[0] = (1f - 2f * (yy + zz)) * sx
        out[1] = (2f * (xy + wz)) * sx
        out[2] = (2f * (xz - wy)) * sx
        out[3] = 0f

        out[4] = (2f * (xy - wz)) * sy
        out[5] = (1f - 2f * (xx + zz)) * sy
        out[6] = (2f * (yz + wx)) * sy
        out[7] = 0f

        out[8] = (2f * (xz + wy)) * sz
        out[9] = (2f * (yz - wx)) * sz
        out[10] = (1f - 2f * (xx + yy)) * sz
        out[11] = 0f

        out[12] = tx
        out[13] = ty
        out[14] = tz
        out[15] = 1f
    }
}
