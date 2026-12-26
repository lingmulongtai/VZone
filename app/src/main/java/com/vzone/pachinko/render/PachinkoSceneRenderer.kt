package com.vzone.pachinko.render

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
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.utils.Utils
import com.vzone.pachinko.game.DataLampSnapshot
import com.vzone.pachinko.game.DataLampTracker
import com.vzone.pachinko.game.GameCustomSettings
import com.vzone.pachinko.game.GameLoopState
import com.vzone.pachinko.game.GameStateEngine
import com.vzone.pachinko.game.NailLabState
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.nativebridge.BoardGeometry
import com.vzone.pachinko.nativebridge.SimulationTelemetry
import com.vzone.pachinko.nativebridge.VZoneNative
import kotlin.math.cos
import kotlin.math.sin

data class RenderFrameUiSnapshot(
    val telemetry: SimulationTelemetry = SimulationTelemetry(),
    val gameLoop: GameLoopState = GameLoopState(),
    val dataLamp: DataLampSnapshot = DataLampSnapshot(),
    val fps: Int = 60
)

/**
 * Real-time Google Filament PBR 3D renderer for VZone.
 * Synchronizes 1:1 SI-meter coordinates with the 480 Hz C++20 physics engine and renders:
 * - Mirror-polished chrome steel balls (up to 64 active pooled entities with 3D spin)
 * - Lathe-turned brass pins & highlighted 命釘
 * - Machined steel outer/inner rails & smoked-acrylic + gold V-Crown Yakumono
 * - Rotating 4-blade faceted windmills & oscillating crimson V-Gate
 * - Luxury obsidian cabinet frame, animated Bloom LED light bars, and tempered front glass
 */
class PachinkoSceneRenderer(
    private val surfaceView: SurfaceView,
    private val nativeSim: VZoneNative,
    private val haptics: HapticsController,
    private val onUiSnapshot: (RenderFrameUiSnapshot) -> Unit
) {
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

    private lateinit var materials: PbrMaterialLibrary
    private lateinit var envHandle: ProceduralIblBuilder.EnvironmentHandle
    private lateinit var boardTexture: Texture
    private lateinit var lcdRenderer: OnigakariLcdRenderer
    private lateinit var colorGrading: ColorGrading

    private val meshes = mutableListOf<MeshData>()
    private val staticEntities = mutableListOf<Int>()
    private val pinEntities = mutableListOf<Int>()
    private val pinGroups = mutableListOf<Int>()
    private val pinHighlightEntities = mutableListOf<Int>()
    private val pinHighlightInScene = mutableListOf<Boolean>()
    private val ballEntities = IntArray(VZoneNative.MAX_ACTIVE_BALLS)
    private val ballInScene = BooleanArray(VZoneNative.MAX_ACTIVE_BALLS)

    @Entity private var leftWindmillEntity: Int = 0
    @Entity private var rightWindmillEntity: Int = 0
    @Entity private var vGateEntity: Int = 0
    @Entity private var giantGimmickEntity: Int = 0
    @Entity private var attackerFlapEntity: Int = 0
    @Entity private var keyLightEntity: Int = 0
    @Entity private var vZoneLightEntity: Int = 0
    @Entity private var hesoLightEntity: Int = 0
    @Entity private var rightRimLightEntity: Int = 0
    @Entity private var leftRimLightEntity: Int = 0
    @Entity private var impactLightEntity: Int = 0

    private var leftWindmillPos = floatArrayOf(-0.094f, 0.222f)
    private var rightWindmillPos = floatArrayOf(0.094f, 0.222f)
    private var vGatePivot = floatArrayOf(0.0f, 0.344f)
    private var attackerPivot = floatArrayOf(0.095f, 0.080f)
    private var baseCameraDist = 1.08
    private var baseCameraTargetY = 0.268
    private var lastAttackerOpenSent = false

    private val ballBuffer = FloatArray(VZoneNative.MAX_ACTIVE_BALLS * VZoneNative.FLOATS_PER_BALL)
    private val tempMat = FloatArray(16)
    private val gameEngine = GameStateEngine()
    private val dataLamp = DataLampTracker()

    private var running = false
    private var lastFrameNanos = 0L
    private var elapsedSec = 0f
    private var uiThrottleAccum = 0f
    private var renderedFrames = 0
    private var fpsWindowStartNanos = 0L
    private var currentFps = 60
    private var impactFlashTimer = 0f
    private var impactFlashStrength = 0f
    private var impactFlashX = 0f
    private var impactFlashY = 0.27f

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            choreographer.postFrameCallback(this)
            renderFrame(frameTimeNanos)
        }
    }

    fun initialize() {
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

        // High-craft cinema post-processing: ACES filmic tone mapping + tight HDR LED Bloom
        val aces = ToneMapper.ACES()
        colorGrading = ColorGrading.Builder()
            .toneMapper(aces)
            .exposure(-0.26f)
            .contrast(1.16f)
            .saturation(1.16f)
            .build(engine)
        view.colorGrading = colorGrading
        view.antiAliasing = View.AntiAliasing.FXAA
        view.isShadowingEnabled = true
        view.bloomOptions = View.BloomOptions().apply {
            enabled = true
            strength = 0.22f
            resolution = 360
            levels = 5
            threshold = true
            highlight = 1800f
            blendMode = View.BloomOptions.BlendMode.ADD
        }

        // Build procedural HDR parlor IBL environment
        envHandle = ProceduralIblBuilder.buildParlorEnvironment(engine)
        scene.indirectLight = envHandle.indirectLight
        scene.skybox = envHandle.skybox

        // Compile runtime PBR materials, generate board artwork & live 60 FPS embedded center LCD!
        materials = PbrMaterialLibrary(engine)
        boardTexture = BoardArtworkGenerator.createBoardTexture(engine)
        materials.bindBoardTexture(boardTexture)
        lcdRenderer = OnigakariLcdRenderer(surfaceView.context, engine)
        materials.bindLcdTexture(lcdRenderer.texture)

        // Build full 3D pachinko scene synchronized 1:1 with native C++ board geometry
        val geometry = nativeSim.readBoardGeometry()
        buildLights()
        buildStaticScene(geometry)
        buildDynamicPool(geometry)

        // Attach SurfaceView lifecycle via Filament UiHelper
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
                displayHelper.attach(renderer, surfaceView.display)
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                view.viewport = Viewport(0, 0, width, height)
                updateCameraProjection(width, height)
            }
        }
        uiHelper.attachTo(surfaceView)
    }

    fun resume() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        nativeSim.startAudio()
        choreographer.postFrameCallback(frameCallback)
    }

    fun pause() {
        running = false
        choreographer.removeFrameCallback(frameCallback)
        nativeSim.stopAudio()
    }

    fun resetGame() {
        nativeSim.reset()
        nativeSim.setAttackerOpen(false)
        lastAttackerOpenSent = false
        gameEngine.reset()
        dataLamp.reset()
        syncPinsAndHighlights(NailLabState())
    }

    /** Player physically slammed the sculpted 3D PUSH button on the lower cabinet deck! */
    fun pressPushButton() {
        nativeSim.triggerPushSlamAudio()
        val trig = gameEngine.onPushButtonPressed()
        if (trig.gimmickCrashed) {
            nativeSim.triggerGimmickCrashAudio()
            nativeSim.triggerFeverFanfareAudio()
            haptics.onVZoneFever()
        } else {
            haptics.onHesoEntry()
        }
    }

    fun updateCustomSettings(custom: GameCustomSettings) {
        gameEngine.settings = custom
    }

    /** Applies 0.1 mm Nail Lab offsets to C++ physics and updates 3D brass nail entities + highlight rings live! */
    fun applyNailLabState(lab: NailLabState) {
        nativeSim.setNailLabOffsets(
            inochiDeltaMm = lab.inochiDeltaMm,
            michiDeltaMm = lab.michiDeltaMm,
            yoriDeltaMm = lab.yoriDeltaMm,
            rightWarpDeltaMm = lab.rightWarpDeltaMm
        )
        syncPinsAndHighlights(lab)
    }

    private fun syncPinsAndHighlights(lab: NailLabState) {
        if (!::engine.isInitialized || pinEntities.isEmpty()) return
        val updatedPins = nativeSim.readPins()
        val tm = engine.transformManager
        val count = minOf(updatedPins.size, pinEntities.size)
        for (i in 0 until count) {
            val pin = updatedPins[i]
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, pin.x, pin.y, 0f)
            tm.setTransform(tm.getInstance(pinEntities[i]), tempMat)

            val shouldHighlight = lab.isOpen && pinGroups[i] == lab.selectedGroup.pinGroupId
            val ringEntity = pinHighlightEntities[i]
            if (shouldHighlight) {
                if (!pinHighlightInScene[i]) {
                    scene.addEntity(ringEntity)
                    pinHighlightInScene[i] = true
                }
                tm.setTransform(tm.getInstance(ringEntity), tempMat)
            } else if (pinHighlightInScene[i]) {
                scene.remove(ringEntity)
                pinHighlightInScene[i] = false
            }
        }
    }

    fun destroy() {
        pause()
        uiHelper.detach()
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = null

        val em = EntityManager.get()
        for (entity in staticEntities) {
            scene.remove(entity)
            engine.destroyEntity(entity)
            em.destroy(entity)
        }
        staticEntities.clear()
        pinEntities.clear()
        pinGroups.clear()

        for (i in pinHighlightEntities.indices) {
            val e = pinHighlightEntities[i]
            if (pinHighlightInScene[i]) scene.remove(e)
            engine.destroyEntity(e)
            em.destroy(e)
        }
        pinHighlightEntities.clear()
        pinHighlightInScene.clear()

        for (i in ballEntities.indices) {
            val e = ballEntities[i]
            if (e != 0) {
                if (ballInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                ballEntities[i] = 0
                ballInScene[i] = false
            }
        }

        listOf(
            leftWindmillEntity, rightWindmillEntity, vGateEntity,
            giantGimmickEntity, attackerFlapEntity,
            keyLightEntity, vZoneLightEntity, hesoLightEntity,
            rightRimLightEntity, leftRimLightEntity, impactLightEntity
        ).forEach { e ->
            if (e != 0) {
                scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
            }
        }

        meshes.forEach { it.destroy(engine) }
        meshes.clear()

        if (::lcdRenderer.isInitialized) lcdRenderer.destroy()
        materials.destroy()
        engine.destroyTexture(boardTexture)
        envHandle.destroy(engine)
        engine.destroyColorGrading(colorGrading)

        engine.destroyCameraComponent(cameraEntity)
        em.destroy(cameraEntity)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }

    private fun updateCameraProjection(width: Int, height: Int) {
        val aspect = width.toDouble() / height.coerceAtLeast(1).toDouble()
        // Tight cinema framing so the 3D pachinko cabinet + top speaker crown fill the viewport dramatically
        // right between the slim top HUD strip and the physical lower console deck!
        val fovDeg = 33.0
        val halfTanV = kotlin.math.tan(Math.toRadians(fovDeg * 0.5))
        val halfCabinetWidth = 0.236
        val distForWidth = halfCabinetWidth / (aspect * halfTanV)
        val distForHeight = 0.345 / halfTanV
        val dist = maxOf(distForWidth, distForHeight)
        val targetY = 0.258
        baseCameraDist = dist
        baseCameraTargetY = targetY
        camera.setProjection(fovDeg, aspect, 0.05, 5.0, Camera.Fov.VERTICAL)
        camera.lookAt(
            0.0, targetY - 0.036, dist,
            0.0, targetY, 0.006,
            0.0, 1.0, 0.0
        )
    }

    private fun buildLights() {
        val em = EntityManager.get()

        // 1. Overhead-front key directional light casting crisp brass pin shadows onto dark acrylic board
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.96f, 0.91f)
            .intensity(78_000f)
            .direction(-0.22f, -0.46f, -0.86f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 1024
                    shadowCascades = 1
                    constantBias = 0.0006f
                    normalBias = 0.5f
                }
            )
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        // 2. Active right-side cool cyan point rim light (Filament supports 1 directional + multiple point lights!)
        rightRimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.38f, 0.84f, 1.0f)
            .intensity(95f)
            .position(0.34f, 0.36f, 0.28f)
            .falloff(1.25f)
            .build(engine, rightRimLightEntity)
        scene.addEntity(rightRimLightEntity)

        // 3. Active left-side warm champagne-gold point rim light for dramatic brass nail contrast
        leftRimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.80f, 0.42f)
            .intensity(85f)
            .position(-0.34f, 0.34f, 0.28f)
            .falloff(1.25f)
            .build(engine, leftRimLightEntity)
        scene.addEntity(leftRimLightEntity)

        // 4. Dynamic golden V-Zone accent point light inside central yakumono chamber
        vZoneLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.78f, 0.22f)
            .intensity(18f)
            .position(0.0f, 0.275f, 0.026f)
            .falloff(0.24f)
            .build(engine, vZoneLightEntity)
        scene.addEntity(vZoneLightEntity)

        // 5. Dynamic ruby Heso start-chucker point light
        hesoLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.16f, 0.34f)
            .intensity(12f)
            .position(0.0f, 0.145f, 0.024f)
            .falloff(0.18f)
            .build(engine, hesoLightEntity)
        scene.addEntity(hesoLightEntity)

        // 6. Local high-speed steel-on-brass collision spark point light (45 ms flash at exact impact XY)
        impactLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.94f, 0.78f)
            .intensity(0f)
            .position(0.0f, 0.27f, 0.015f)
            .falloff(0.085f)
            .build(engine, impactLightEntity)
        scene.addEntity(impactLightEntity)
    }

    private fun buildStaticScene(geometry: BoardGeometry) {
        // 1. Textured dark acrylic playfield backplate
        val boardMesh = registerMesh(ProceduralMeshes.buildBoardPlateMesh(engine))
        addStaticRenderable(boardMesh, materials.boardPlate, castShadows = false, receiveShadows = true)

        // 1b. Massive 60 FPS Embedded Center LCD Screen + Sculpted 3D OLED Bezel Frame!
        val centerLcdMesh = registerMesh(ProceduralMeshes.buildCenterLcdMesh(engine))
        addStaticRenderable(centerLcdMesh, materials.lcdScreen, castShadows = false, receiveShadows = false)

        val centerLcdBezelMesh = registerMesh(ProceduralMeshes.buildCenterLcdBezelMesh(engine))
        addStaticRenderable(centerLcdBezelMesh, materials.cabinetBezel, castShadows = true, receiveShadows = true)

        // 2. Luxury obsidian outer cabinet bezel + heavy 3D top speaker crown & right-side informer pillar
        val bezelMesh = registerMesh(ProceduralMeshes.buildCabinetBezelMesh(engine))
        addStaticRenderable(bezelMesh, materials.cabinetBezel, castShadows = true, receiveShadows = true)

        val topCrownMesh = registerMesh(ProceduralMeshes.buildTopCabinetCrownMesh(engine))
        addStaticRenderable(topCrownMesh, materials.topCrown, castShadows = true, receiveShadows = true)

        // 3. Glowing HDR LED diffuser bars nested around bezel & V-Zone
        val ledMesh = registerMesh(ProceduralMeshes.buildLedStripsMesh(engine))
        addStaticRenderable(ledMesh, materials.ledStrips, castShadows = false, receiveShadows = false)

        // 4. Sculpted central gold V-CROWN arch + 3-Hole Kruun Collar Rings + Lower Stage Deck
        // (Opaque Kruun dish slab omitted so the huge 60 FPS Anime LCD & spinning reels stay 100% unobstructed!)
        val crownMesh = registerMesh(ProceduralMeshes.buildYakumonoCrownMesh(engine))
        addStaticRenderable(crownMesh, materials.yakumonoGold, castShadows = true, receiveShadows = true)

        val kruunHolesMesh = registerMesh(ProceduralMeshes.buildKruunHolesTrimMesh(engine))
        addStaticRenderable(kruunHolesMesh, materials.kruunHolesTrim, castShadows = true, receiveShadows = true)

        val stageDeckMesh = registerMesh(ProceduralMeshes.buildStageDeckMesh(engine))
        addStaticRenderable(stageDeckMesh, materials.stageDeck, castShadows = true, receiveShadows = true)

        // 5. Extruded 3D rails grouped by material kind
        val outerRails = geometry.rails.filter { it.kind == 0 || it.kind == 3 }
        val innerRails = geometry.rails.filter { it.kind == 1 || it.kind == 4 }
        val yakumonoRails = geometry.rails.filter { it.kind == 2 }

        if (outerRails.isNotEmpty()) {
            val mesh = registerMesh(ProceduralMeshes.buildExtrudedRailsMesh(engine, outerRails))
            addStaticRenderable(mesh, materials.steelRail, castShadows = true, receiveShadows = true)
        }
        if (innerRails.isNotEmpty()) {
            val mesh = registerMesh(ProceduralMeshes.buildExtrudedRailsMesh(engine, innerRails))
            addStaticRenderable(mesh, materials.innerRail, castShadows = true, receiveShadows = true)
        }
        if (yakumonoRails.isNotEmpty()) {
            val mesh = registerMesh(ProceduralMeshes.buildExtrudedRailsMesh(engine, yakumonoRails))
            addStaticRenderable(mesh, materials.yakumonoAcrylic, castShadows = true, receiveShadows = true)
        }

        // 6. All lathe-turned brass pins + pooled Nail Lab highlight rings
        val pinMesh = registerMesh(ProceduralMeshes.buildBrassPinMesh(engine))
        val ringMesh = registerMesh(ProceduralMeshes.buildPinHighlightRingMesh(engine))
        val em = EntityManager.get()
        for (pin in geometry.pins) {
            val mat = if (pin.group == 3) materials.brassInochiPin else materials.brassPin
            val entity = addStaticRenderable(pinMesh, mat, castShadows = true, receiveShadows = true)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, pin.x, pin.y, 0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(entity), tempMat)
            pinEntities.add(entity)
            pinGroups.add(pin.group)

            val ringEntity = em.create()
            RenderableManager.Builder(1)
                .boundingBox(ringMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, ringMesh.vertexBuffer, ringMesh.indexBuffer, 0, ringMesh.indexCount)
                .material(0, materials.pinHighlightRing)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, ringEntity)
            pinHighlightEntities.add(ringEntity)
            pinHighlightInScene.add(false)
        }

        // 7. Ornate 3D pocket receiver cups
        val hesoCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.022f, 0.018f))
        val vZoneCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.023f, 0.020f))
        val sideCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.021f, 0.017f))
        val outCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.028f, 0.015f))

        for (pocket in geometry.pockets) {
            val (cupMesh, cupMat) = when (pocket.kind) {
                0 -> hesoCupMesh to materials.pocketHeso
                1 -> vZoneCupMesh to materials.pocketVZone
                2, 3 -> sideCupMesh to materials.pocketSide
                else -> outCupMesh to materials.pocketOut
            }
            val entity = addStaticRenderable(cupMesh, cupMat, castShadows = true, receiveShadows = true)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, pocket.x, pocket.y, 0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(entity), tempMat)
        }

        // 8. Front tempered glass pane (rendered last with transparent priority)
        val glassMesh = registerMesh(ProceduralMeshes.buildFrontGlassMesh(engine))
        val glassEntity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(glassMesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, glassMesh.vertexBuffer, glassMesh.indexBuffer, 0, glassMesh.indexCount)
            .material(0, materials.frontGlass)
            .priority(7)
            .culling(false)
            .castShadows(false)
            .receiveShadows(false)
            .build(engine, glassEntity)
        scene.addEntity(glassEntity)
        staticEntities.add(glassEntity)
    }

    private fun buildDynamicPool(geometry: BoardGeometry) {
        val em = EntityManager.get()

        // 1. Pooled chrome steel balls (up to 64 active concurrently)
        val ballMesh = registerMesh(ProceduralMeshes.buildSphereMesh(engine))
        for (i in 0 until VZoneNative.MAX_ACTIVE_BALLS) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(ballMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, ballMesh.vertexBuffer, ballMesh.indexBuffer, 0, ballMesh.indexCount)
                .material(0, materials.chromeBall)
                .culling(false)
                .castShadows(true)
                .receiveShadows(true)
                .build(engine, e)
            ballEntities[i] = e
            ballInScene[i] = false
        }

        // 2. Rotating left & right 4-blade faceted windmills
        val windmillMesh = registerMesh(ProceduralMeshes.buildWindmillMesh(engine))
        if (geometry.windmills.isNotEmpty()) {
            leftWindmillPos = floatArrayOf(geometry.windmills[0].x, geometry.windmills[0].y)
            leftWindmillEntity = createDynamicRenderable(windmillMesh, materials.windmillBlade)
        }
        if (geometry.windmills.size > 1) {
            rightWindmillPos = floatArrayOf(geometry.windmills[1].x, geometry.windmills[1].y)
            rightWindmillEntity = createDynamicRenderable(windmillMesh, materials.windmillBlade)
        }

        // 3. Oscillating crimson V-Gate blade synchronized 1:1 with C++ BoardGeometry.vGate
        vGatePivot = floatArrayOf(geometry.vGate.pivotX, geometry.vGate.pivotY)
        val vGateMesh = registerMesh(
            ProceduralMeshes.buildVGateMesh(
                engine = engine,
                armLength = geometry.vGate.armLength,
                halfThickness = geometry.vGate.halfThickness
            )
        )
        vGateEntity = createDynamicRenderable(vGateMesh, materials.vGateBlade)

        // 4. Giant 3D Drop-Down Oni-V Yakumono Gimmick (parks at top of LCD, slams down on JACKPOT!)
        val giantGimmickMesh = registerMesh(ProceduralMeshes.buildGiantDropGimmickMesh(engine))
        giantGimmickEntity = createDynamicRenderable(giantGimmickMesh, materials.giantGimmick)

        // 5. Motorized Lower-Right Attacker Flap (swings open during 1500/3000/6000 BONUS & RUSH!)
        val attackerMesh = registerMesh(ProceduralMeshes.buildAttackerFlapMesh(engine))
        attackerFlapEntity = createDynamicRenderable(attackerMesh, materials.attackerFlap)
    }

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
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, material)
            .culling(false)
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
            .build(engine, entity)
        scene.addEntity(entity)
        staticEntities.add(entity)
        return entity
    }

    private fun createDynamicRenderable(mesh: MeshData, material: MaterialInstance): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, material)
            .culling(false)
            .castShadows(true)
            .receiveShadows(true)
            .build(engine, entity)
        scene.addEntity(entity)
        return entity
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) * 1e-9f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos
        elapsedSec += dt

        // 1. Step 480 Hz C++20 physics & read transforms + telemetry
        val (activeBalls, telemetry) = nativeSim.stepAndRead(dt, ballBuffer)

        // Trigger crisp 45 ms local platinum-gold impact spark light on strong steel-pin/ball collisions
        if (telemetry.frameMaxPinImpact > 1.35f) {
            impactFlashTimer = 0.048f
            impactFlashStrength = ((telemetry.frameMaxPinImpact - 1.1f) * 22f).coerceIn(10f, 48f)
            impactFlashX = telemetry.frameMaxPinImpactX
            impactFlashY = telemetry.frameMaxPinImpactY
        } else {
            impactFlashTimer = (impactFlashTimer - dt).coerceAtLeast(0f)
        }

        // 2. Drive dopamine game loop, priority FX audio & haptics using exact per-frame counts
        if (telemetry.frameLaunches > 0) {
            haptics.onSolenoidLaunch(telemetry.handlePower)
        }
        if (telemetry.frameKruunEntries > 0) {
            haptics.onKruunEntry()
        }
        if (telemetry.frameSideEntries > 0) {
            haptics.onSidePocketEntry()
        }
        repeat(telemetry.frameHesoEntries) {
            val trig = gameEngine.onHesoEntry()
            if (trig.sakiBareTriggered) {
                nativeSim.triggerSakiBareAudio()
                haptics.onSakiBareAlert()
            } else {
                haptics.onHesoEntry()
            }
        }
        repeat(telemetry.frameVZoneEntries) {
            val trig = gameEngine.onVZoneDirectEntry()
            if (trig.gimmickCrashed) {
                nativeSim.triggerGimmickCrashAudio()
                nativeSim.triggerFeverFanfareAudio()
                haptics.onVZoneFever()
            } else if (trig.attackerRoundBonus > 0) {
                haptics.onSidePocketEntry()
            }
        }
        if (telemetry.frameAttackerEntries > 0) {
            val attTrig = gameEngine.onAttackerEntry(telemetry.frameAttackerEntries)
            if (attTrig.gimmickCrashed) {
                nativeSim.triggerGimmickCrashAudio()
                nativeSim.triggerFeverFanfareAudio()
                haptics.onVZoneFever()
            } else {
                haptics.onSidePocketEntry()
            }
        }
        val loopTriggers = gameEngine.update(dt)
        if (loopTriggers.glassShattered) {
            nativeSim.triggerGlassShatterAudio()
            haptics.onHesoEntry()
        }
        if (loopTriggers.reachTickProgress >= 0f) {
            nativeSim.triggerReachTickAudio(loopTriggers.reachTickProgress)
            haptics.onReachHeartbeat(loopTriggers.reachTickProgress)
        }
        if (loopTriggers.pushPromptStarted) {
            nativeSim.triggerSakiBareAudio()
            haptics.onSakiBareAlert()
        }
        if (loopTriggers.gimmickCrashed) {
            nativeSim.triggerGimmickCrashAudio()
        }
        if (loopTriggers.jackpotWon) {
            nativeSim.triggerFeverFanfareAudio()
            haptics.onVZoneFever()
        }
        val loopState = gameEngine.state

        // Keep C++ motorized Right Attacker synchronized with game state
        if (loopState.attackerOpen != lastAttackerOpenSent) {
            lastAttackerOpenSent = loopState.attackerOpen
            nativeSim.setAttackerOpen(loopState.attackerOpen)
        }

        // Render live animated 3D-embedded Center LCD texture!
        lcdRenderer.render(loopState, elapsedSec)

        // Apply visceral 3D camera shake during Glass Shatter, Ochiburu, and Giant Gimmick Crash!
        val shakeAmp = loopState.cameraShake * 0.0085
        val sx = if (shakeAmp > 0.0001) sin(elapsedSec * 92.0) * shakeAmp else 0.0
        val sy = if (shakeAmp > 0.0001) cos(elapsedSec * 118.0) * shakeAmp * 0.85 else 0.0
        camera.lookAt(
            sx, baseCameraTargetY - 0.042 + sy, baseCameraDist,
            sx * 0.6, baseCameraTargetY + sy * 0.6, 0.006,
            0.0, 1.0, 0.0
        )

        dataLamp.record(
            credits = telemetry.credits,
            ballsFired = telemetry.ballsFired,
            hesoHits = telemetry.hesoHits,
            vZoneHits = telemetry.vZoneHits,
            kruunEntries = telemetry.kruunCount,
            currentRushChain = loopState.feverCombo
        )

        // 3. Update GPU transforms for all active chrome steel balls
        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        for (i in 0 until VZoneNative.MAX_ACTIVE_BALLS) {
            if (i < activeBalls) {
                val base = i * VZoneNative.FLOATS_PER_BALL
                val x = ballBuffer[base + 0]
                val y = ballBuffer[base + 1]
                val z = ballBuffer[base + 2]
                val qx = ballBuffer[base + 3]
                val qy = ballBuffer[base + 4]
                val qz = ballBuffer[base + 5]
                val qw = ballBuffer[base + 6]

                if (!ballInScene[i]) {
                    scene.addEntity(ballEntities[i])
                    ballInScene[i] = true
                }
                quatAndTranslationToMat4(qx, qy, qz, qw, x, y, z, tempMat)
                tm.setTransform(tm.getInstance(ballEntities[i]), tempMat)
            } else if (ballInScene[i]) {
                scene.remove(ballEntities[i])
                ballInScene[i] = false
            }
        }

        // 4. Update rotating windmills & oscillating V-Gate transforms
        if (leftWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.leftWindmillAngle, leftWindmillPos[0], leftWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(leftWindmillEntity), tempMat)
        }
        if (rightWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.rightWindmillAngle, rightWindmillPos[0], rightWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(rightWindmillEntity), tempMat)
        }
        if (vGateEntity != 0) {
            zRotAndTranslationToMat4(telemetry.gateAngle, vGatePivot[0], vGatePivot[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(vGateEntity), tempMat)
        }
        if (giantGimmickEntity != 0) {
            // Parked dramatically above LCD (0.456m) -> SLAMS DOWN to center (0.336m) with spring overshoot!
            val p = loopState.gimmickDropProgress.coerceIn(0f, 1f)
            val slamEase = if (p < 0.85f) (p / 0.85f) * (p / 0.85f) else 1f + 0.06f * sin((p - 0.85f) * 28f)
            val gy = 0.456f - slamEase * 0.120f
            val gScale = 0.78f + p * 0.30f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, 0f, gy, 0f)
            Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
            tm.setTransform(tm.getInstance(giantGimmickEntity), tempMat)
        }
        if (attackerFlapEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, attackerPivot[0], attackerPivot[1], 0f)
            if (loopState.attackerOpen) {
                Matrix.rotateM(tempMat, 0, 52f, 1f, 0f, 0f)
            }
            tm.setTransform(tm.getInstance(attackerFlapEntity), tempMat)
        }
        tm.commitLocalTransformTransaction()

        // 5. Animate dynamic LED emissive bars, Giant Gimmick, Attacker, Top Crown & chamber point lights
        materials.updateDynamicLights(
            timeSec = elapsedSec,
            hesoGlow = telemetry.hesoGlow,
            vZoneGlow = telemetry.vZoneGlow,
            kruunGlow = telemetry.kruunGlow,
            feverActive = loopState.isFeverActive,
            sakiBareFlash = loopState.sakiBareFlash,
            gimmickDropProgress = loopState.gimmickDropProgress,
            attackerOpen = loopState.attackerOpen
        )
        val lm = engine.lightManager
        val vLightInst = lm.getInstance(vZoneLightEntity)
        if (vLightInst != 0) {
            val feverBase = if (loopState.isFeverActive) 48f + 26f * sin(elapsedSec * 15f) else 18f
            lm.setIntensity(vLightInst, feverBase + telemetry.vZoneGlow * 85f)
        }
        val hLightInst = lm.getInstance(hesoLightEntity)
        if (hLightInst != 0) {
            lm.setIntensity(hLightInst, 12f + telemetry.hesoGlow * 55f + loopState.sakiBareFlash * 75f)
        }
        val impactInst = lm.getInstance(impactLightEntity)
        if (impactInst != 0) {
            if (impactFlashTimer > 0f) {
                val frac = (impactFlashTimer / 0.048f).coerceIn(0f, 1f)
                lm.setPosition(impactInst, impactFlashX, impactFlashY, 0.014f)
                lm.setIntensity(impactInst, impactFlashStrength * frac)
            } else {
                lm.setIntensity(impactInst, 0f)
            }
        }

        // 6. Submit Filament frame and measure true successfully rendered FPS over real wall clock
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

        // 7. Throttled UI HUD snapshot (~20 Hz or immediately on important event)
        uiThrottleAccum += dt
        val hasEvent = telemetry.frameHesoEntries > 0 || telemetry.frameVZoneEntries > 0 ||
            telemetry.frameAttackerEntries > 0 || telemetry.frameLaunches > 0 ||
            loopTriggers.pushPromptStarted || loopTriggers.gimmickCrashed || loopTriggers.jackpotWon
        if (uiThrottleAccum >= 0.05f || hasEvent) {
            uiThrottleAccum = 0f
            onUiSnapshot(
                RenderFrameUiSnapshot(
                    telemetry = telemetry,
                    gameLoop = loopState,
                    dataLamp = dataLamp.snapshot,
                    fps = currentFps
                )
            )
        }
    }

    private fun quatAndTranslationToMat4(
        qx: Float,
        qy: Float,
        qz: Float,
        qw: Float,
        tx: Float,
        ty: Float,
        tz: Float,
        out: FloatArray
    ) {
        val xx = qx * qx
        val yy = qy * qy
        val zz = qz * qz
        val xy = qx * qy
        val xz = qx * qz
        val yz = qy * qz
        val wx = qw * qx
        val wy = qw * qy
        val wz = qw * qz

        // Column-major 4x4 matrix
        out[0] = 1f - 2f * (yy + zz)
        out[1] = 2f * (xy + wz)
        out[2] = 2f * (xz - wy)
        out[3] = 0f

        out[4] = 2f * (xy - wz)
        out[5] = 1f - 2f * (xx + zz)
        out[6] = 2f * (yz + wx)
        out[7] = 0f

        out[8] = 2f * (xz + wy)
        out[9] = 2f * (yz - wx)
        out[10] = 1f - 2f * (xx + yy)
        out[11] = 0f

        out[12] = tx
        out[13] = ty
        out[14] = tz
        out[15] = 1f
    }

    private fun zRotAndTranslationToMat4(angleRad: Float, tx: Float, ty: Float, tz: Float, out: FloatArray) {
        val c = cos(angleRad)
        val s = sin(angleRad)
        out[0] = c; out[1] = s; out[2] = 0f; out[3] = 0f
        out[4] = -s; out[5] = c; out[6] = 0f; out[7] = 0f
        out[8] = 0f; out[9] = 0f; out[10] = 1f; out[11] = 0f
        out[12] = tx; out[13] = ty; out[14] = tz; out[15] = 1f
    }
}
