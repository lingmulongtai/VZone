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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

enum class CameraViewMode(val label: String) {
    PARLOR_3D("実機3D"),
    PLAYFIELD_ZOOM("盤面"),
    RIGHT_HIGHWAY("右打ち"),
    SIDE_3D("斜め3D");

    fun next(): CameraViewMode = entries[(ordinal + 1) % entries.size]
}

data class RenderFrameUiSnapshot(
    val telemetry: SimulationTelemetry = SimulationTelemetry(),
    val gameLoop: GameLoopState = GameLoopState(),
    val dataLamp: DataLampSnapshot = DataLampSnapshot(),
    val fps: Int = 60,
    val pushScreenX: Float = 0.50f,
    val pushScreenY: Float = 0.68f,
    val pushOnScreen: Boolean = true,
    val handleScreenX: Float = 0.83f,
    val handleScreenY: Float = 0.75f,
    val handleOnScreen: Boolean = true
)

/**
 * Full-Body 3D Google Filament PBR Renderer for VZone ("e Re:Zero Onigakari 2 / GRAPHICA" inspired cabinet).
 * Renders the complete 520 x 810 x 208 mm 3D cabinet directly in Filament:
 * - Sculpted pearl-white & matte-black lower armor, twin diagonal LED wings, chrome left hinges
 * - Gigantic protruding 148 mm 3D Crystal PUSH / Saki-bare Tower (physically depresses & 落ちブル vibrates!)
 * - Protruding 3D Bottom-Right GRAPHICA Rotary Handle (physically twists in 3D with player input!)
 * - Recessed 60 FPS Center Anime LCD + Dual 3D Sliding Shutters (ゼロからシャッター) + Giant Drop-Down Crest
 * - Dedicated 3D Right-Shooting Highway: Neon Through-Gate -> Motorized Denchu -> Giant 58 mm Attacker -> Star V-Lamp
 * - Interactive 3D perspective camera (PARLOR_3D / PLAYFIELD_ZOOM / RIGHT_HIGHWAY / SIDE_3D + touch orbit!)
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

    // Dynamic 3D Hardware Entities
    @Entity private var leftWindmillEntity: Int = 0
    @Entity private var rightWindmillEntity: Int = 0
    @Entity private var denchuFlapEntity: Int = 0
    @Entity private var attackerFlapEntity: Int = 0
    @Entity private var leftShutterEntity: Int = 0
    @Entity private var rightShutterEntity: Int = 0
    @Entity private var giantGimmickEntity: Int = 0
    @Entity private var crystalPushCapEntity: Int = 0
    @Entity private var handleKnobEntity: Int = 0
    private var shuttersInScene = false

    // Dynamic 3D Lights
    @Entity private var keyLightEntity: Int = 0
    @Entity private var frontRightFillLightEntity: Int = 0
    @Entity private var pushTowerLightEntity: Int = 0
    @Entity private var rightHighwayLightEntity: Int = 0
    @Entity private var hesoLightEntity: Int = 0
    @Entity private var impactLightEntity: Int = 0

    private var leftWindmillPos = floatArrayOf(-0.132f, 0.218f)
    private var rightWindmillPos = floatArrayOf(0.168f, 0.275f)
    private val denchuPivot = floatArrayOf(0.144f, 0.228f)
    private val attackerPivot = floatArrayOf(0.126f, 0.142f)
    private val pushCapBase = floatArrayOf(0.0f, -0.064f, 0.126f)
    private val handleKnobPivot = floatArrayOf(0.184f, -0.146f, 0.094f)

    // Interactive 3D Camera State (smoothly damped!)
    @Volatile private var cameraMode: CameraViewMode = CameraViewMode.PARLOR_3D
    @Volatile private var userOrbitYawDeg: Float = 0f
    @Volatile private var userOrbitPitchDeg: Float = 0f
    @Volatile private var visualHandlePower: Float = 0.50f
    @Volatile private var pushCapPhysicallyPressed: Boolean = false
    private var smoothYawDeg = -13f
    private var smoothPitchDeg = 10f
    private var smoothTargetX = 0f
    private var smoothTargetY = 0.132f
    private var smoothTargetZ = 0.035f
    private var smoothDist = 1.18f
    private var viewportWidth = 1080
    private var viewportHeight = 2400
    private val projMatrixD = DoubleArray(16)
    private val viewMatrixD = DoubleArray(16)
    private val viewMatrixF = FloatArray(16)
    private val projMatrixF = FloatArray(16)
    private val vpMatrixF = FloatArray(16)
    private val projVecIn = FloatArray(4)
    private val projVecOut = FloatArray(4)
    private var projectedPushX = 0.50f
    private var projectedPushY = 0.68f
    private var projectedPushVisible = true
    private var projectedHandleX = 0.83f
    private var projectedHandleY = 0.75f
    private var projectedHandleVisible = true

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
    private var lastAttackerOpenSent = false
    private var lastDenchuOpenSent = false
    private var smoothDenchuAngle = 0f
    private var smoothAttackerAngle = 0f
    private var smoothPushDepth = 0f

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

        // Cinema-grade ACES filmic tone mapping + tight HDR Bloom for LED wings & Crystal PUSH Tower
        val aces = ToneMapper.ACES()
        colorGrading = ColorGrading.Builder()
            .toneMapper(aces)
            .exposure(-0.18f)
            .contrast(1.12f)
            .saturation(1.15f)
            .build(engine)
        view.colorGrading = colorGrading
        view.antiAliasing = View.AntiAliasing.FXAA
        view.isShadowingEnabled = true
        view.bloomOptions = View.BloomOptions().apply {
            enabled = true
            strength = 0.24f
            resolution = 360
            levels = 5
            threshold = true
            highlight = 1800f
            blendMode = View.BloomOptions.BlendMode.ADD
        }

        // Studio/Parlor HDR IBL environment
        envHandle = ProceduralIblBuilder.buildParlorEnvironment(engine)
        scene.indirectLight = envHandle.indirectLight
        scene.skybox = envHandle.skybox

        // Compile PBR materials, generate ornate Re:Zero-style playfield artwork & live Center LCD
        materials = PbrMaterialLibrary(engine)
        boardTexture = BoardArtworkGenerator.createBoardTexture(engine)
        materials.bindBoardTexture(boardTexture)
        lcdRenderer = OnigakariLcdRenderer(surfaceView.context, engine)
        materials.bindLcdTexture(lcdRenderer.texture)

        val geometry = nativeSim.readBoardGeometry()
        buildLights()
        buildStaticScene(geometry)
        buildDynamicPool(geometry)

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
                viewportWidth = width.coerceAtLeast(1)
                viewportHeight = height.coerceAtLeast(1)
                view.viewport = Viewport(0, 0, viewportWidth, viewportHeight)
                val aspect = viewportWidth.toDouble() / viewportHeight.toDouble()
                camera.setProjection(38.0, aspect, 0.05, 6.0, Camera.Fov.VERTICAL)
                applyCameraTransform(dt = 1.0f, shakeAmp = 0.0)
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

    fun setCameraMode(mode: CameraViewMode) {
        cameraMode = mode
        userOrbitYawDeg = 0f
        userOrbitPitchDeg = 0f
    }

    fun addUserOrbitDelta(deltaYawDeg: Float, deltaPitchDeg: Float) {
        userOrbitYawDeg = (userOrbitYawDeg + deltaYawDeg).coerceIn(-36f, 36f)
        userOrbitPitchDeg = (userOrbitPitchDeg + deltaPitchDeg).coerceIn(-18f, 18f)
    }

    fun setHandleVisualPower(power: Float) {
        visualHandlePower = power.coerceIn(0f, 1f)
    }

    fun setPushCapPressed(pressed: Boolean) {
        pushCapPhysicallyPressed = pressed
    }

    fun resetGame() {
        nativeSim.reset()
        nativeSim.setAttackerOpen(false)
        nativeSim.setDenchuOpen(false)
        lastAttackerOpenSent = false
        lastDenchuOpenSent = false
        gameEngine.reset()
        dataLamp.reset()
        syncPinsAndHighlights(NailLabState())
    }

    /** Player physically pressed the 3D Crystal PUSH Tower on the lower GRAPHICA cabinet! */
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

        if (shuttersInScene) {
            if (leftShutterEntity != 0) scene.remove(leftShutterEntity)
            if (rightShutterEntity != 0) scene.remove(rightShutterEntity)
            shuttersInScene = false
        }

        listOf(
            leftWindmillEntity, rightWindmillEntity, denchuFlapEntity, attackerFlapEntity,
            leftShutterEntity, rightShutterEntity, giantGimmickEntity,
            crystalPushCapEntity, handleKnobEntity,
            keyLightEntity, frontRightFillLightEntity, pushTowerLightEntity,
            rightHighwayLightEntity, hesoLightEntity, impactLightEntity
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

    private fun applyCameraTransform(dt: Float, shakeAmp: Double) {
        val aspect = viewportWidth.toDouble() / viewportHeight.coerceAtLeast(1).toDouble()
        val fovDeg = 38.0
        val halfTanV = tan(Math.toRadians(fovDeg * 0.5))

        // Dynamic target & distance per 3D camera preset so the full 208 mm cabinet fits cleanly on any screen!
        val desiredYaw: Float
        val desiredPitch: Float
        val desiredTx: Float
        val desiredTy: Float
        val desiredTz: Float
        val desiredDist: Float

        when (cameraMode) {
            CameraViewMode.PARLOR_3D -> {
                // Tight full-bleed seated parlor 3D perspective showing the entire 810 x 520 x 208 mm GRAPHICA cabinet!
                desiredYaw = -11f + userOrbitYawDeg
                desiredPitch = 8.5f + userOrbitPitchDeg
                desiredTx = 0.0f
                desiredTy = 0.130f
                desiredTz = 0.035f
                val distW = 0.264 / (aspect * halfTanV)
                val distH = 0.432 / halfTanV
                desiredDist = maxOf(distW, distH).toFloat()
            }
            CameraViewMode.PLAYFIELD_ZOOM -> {
                // Close playfield inspection (nails, center LCD, curved 3D stage & right highway)
                desiredYaw = -5f + userOrbitYawDeg
                desiredPitch = 6f + userOrbitPitchDeg
                desiredTx = 0.0f
                desiredTy = 0.265f
                desiredTz = 0.014f
                val distW = 0.228 / (aspect * halfTanV)
                val distH = 0.280 / halfTanV
                desiredDist = maxOf(distW, distH).toFloat()
            }
            CameraViewMode.RIGHT_HIGHWAY -> {
                // Angled 3D camera looking right into the dedicated Right-Shooting Highway (Through -> Denchu -> Giant 58 mm Attacker!)
                desiredYaw = -24f + userOrbitYawDeg
                desiredPitch = 7f + userOrbitPitchDeg
                desiredTx = 0.105f
                desiredTy = 0.235f
                desiredTz = 0.015f
                val distW = 0.145 / (aspect * halfTanV)
                val distH = 0.235 / halfTanV
                desiredDist = maxOf(distW, distH).toFloat()
            }
            CameraViewMode.SIDE_3D -> {
                // Dramatic 3/4 industrial 3D showcase highlighting the 208 mm depth, hinges, crystal PUSH tower & rotary handle!
                desiredYaw = -28f + userOrbitYawDeg
                desiredPitch = 11f + userOrbitPitchDeg
                desiredTx = 0.0f
                desiredTy = 0.118f
                desiredTz = 0.042f
                val distW = 0.286 / (aspect * halfTanV)
                val distH = 0.448 / halfTanV
                desiredDist = maxOf(distW, distH).toFloat()
            }
        }

        val alpha = (1f - kotlin.math.exp(-dt * 9.5f)).coerceIn(0.08f, 1.0f)
        smoothYawDeg += (desiredYaw - smoothYawDeg) * alpha
        smoothPitchDeg += (desiredPitch - smoothPitchDeg) * alpha
        smoothTargetX += (desiredTx - smoothTargetX) * alpha
        smoothTargetY += (desiredTy - smoothTargetY) * alpha
        smoothTargetZ += (desiredTz - smoothTargetZ) * alpha
        smoothDist += (desiredDist - smoothDist) * alpha

        val yawRad = smoothYawDeg * PI / 180.0
        val pitchRad = smoothPitchDeg * PI / 180.0

        val sx = if (shakeAmp > 0.0001) sin(elapsedSec * 92.0) * shakeAmp else 0.0
        val sy = if (shakeAmp > 0.0001) cos(elapsedSec * 118.0) * shakeAmp * 0.85 else 0.0

        val eyeX = smoothTargetX + smoothDist * cos(pitchRad) * sin(yawRad) + sx
        val eyeY = smoothTargetY + smoothDist * sin(pitchRad) + sy
        val eyeZ = smoothTargetZ + smoothDist * cos(pitchRad) * cos(yawRad)

        camera.lookAt(
            eyeX, eyeY, eyeZ,
            smoothTargetX + sx * 0.5, smoothTargetY + sy * 0.5, smoothTargetZ.toDouble(),
            0.0, 1.0, 0.0
        )

        // Project 3D Crystal PUSH Tower & 3D Rotary Handle into normalized [0..1] screen coords
        // so Compose touch zones lock pixel-perfectly onto the real 3D hardware at ANY camera angle!
        camera.getProjectionMatrix(projMatrixD)
        camera.getViewMatrix(viewMatrixD)
        for (i in 0..15) {
            projMatrixF[i] = projMatrixD[i].toFloat()
            viewMatrixF[i] = viewMatrixD[i].toFloat()
        }
        Matrix.multiplyMM(vpMatrixF, 0, projMatrixF, 0, viewMatrixF, 0)

        projectWorldToNorm(pushCapBase[0], pushCapBase[1], pushCapBase[2] + 0.012f)?.let { (nx, ny, vis) ->
            projectedPushX = nx
            projectedPushY = ny
            projectedPushVisible = vis
        }
        projectWorldToNorm(handleKnobPivot[0], handleKnobPivot[1], handleKnobPivot[2] + 0.018f)?.let { (nx, ny, vis) ->
            projectedHandleX = nx
            projectedHandleY = ny
            projectedHandleVisible = vis
        }
    }

    private fun projectWorldToNorm(wx: Float, wy: Float, wz: Float): Triple<Float, Float, Boolean>? {
        projVecIn[0] = wx
        projVecIn[1] = wy
        projVecIn[2] = wz
        projVecIn[3] = 1f
        Matrix.multiplyMV(projVecOut, 0, vpMatrixF, 0, projVecIn, 0)
        val w = projVecOut[3]
        if (w <= 0.001f) return null
        val ndcX = projVecOut[0] / w
        val ndcY = projVecOut[1] / w
        val sx = (ndcX * 0.5f + 0.5f)
        val sy = (0.5f - ndcY * 0.5f)
        val visible = sx in 0.05f..0.95f && sy in 0.12f..0.88f
        return Triple(sx.coerceIn(0.08f, 0.92f), sy.coerceIn(0.15f, 0.86f), visible)
    }

    private fun buildLights() {
        val em = EntityManager.get()

        // 1. Primary overhead-front-left studio key light casting real 3D shadows across cabinet & brass nails
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.97f, 0.94f)
            .intensity(92_000f)
            .direction(-0.28f, -0.44f, -0.85f)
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

        // 2. Warm-white front-right parlor fill light illuminating pearl-white GRAPHICA armor facets & 3D handle
        frontRightFillLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.92f, 0.96f, 1.0f)
            .intensity(165f)
            .position(0.45f, 0.08f, 0.58f)
            .falloff(1.8f)
            .build(engine, frontRightFillLightEntity)
        scene.addEntity(frontRightFillLightEntity)

        // 3. HERO Crystal PUSH Tower Internal Light (bathes the pearl-white lower armor in BLINDING CRIMSON on 先バレ!)
        pushTowerLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.75f, 0.86f, 1.0f)
            .intensity(24f)
            .position(0.0f, -0.064f, 0.145f)
            .falloff(0.42f)
            .build(engine, pushTowerLightEntity)
        scene.addEntity(pushTowerLightEntity)

        // 4. Dedicated Right-Shooting Highway Runway Light (illuminates Through -> Denchu -> Giant 58 mm Attacker!)
        rightHighwayLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.78f, 0.36f)
            .intensity(28f)
            .position(0.148f, 0.235f, 0.055f)
            .falloff(0.32f)
            .build(engine, rightHighwayLightEntity)
        scene.addEntity(rightHighwayLightEntity)

        // 5. Heso start-chucker crimson accent light
        hesoLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.18f, 0.38f)
            .intensity(16f)
            .position(0.0f, 0.132f, 0.026f)
            .falloff(0.18f)
            .build(engine, hesoLightEntity)
        scene.addEntity(hesoLightEntity)

        // 6. Local steel-on-brass collision spark point light (45 ms flash at exact impact XY)
        impactLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.95f, 0.80f)
            .intensity(0f)
            .position(0.0f, 0.27f, 0.015f)
            .falloff(0.085f)
            .build(engine, impactLightEntity)
        scene.addEntity(impactLightEntity)
    }

    private fun buildStaticScene(geometry: BoardGeometry) {
        // 1. Bright Ornate Re:Zero-Style Playfield Backplate + Massive Unobstructed Recessed Center LCD!
        val boardMesh = registerMesh(ProceduralMeshes.buildBoardPlateMesh(engine))
        addStaticRenderable(boardMesh, materials.boardPlate, castShadows = false, receiveShadows = true)

        val centerLcdMesh = registerMesh(ProceduralMeshes.buildCenterLcdMesh(engine))
        addStaticRenderable(centerLcdMesh, materials.lcdScreen, castShadows = false, receiveShadows = false)

        // 2. FULL-BODY 208 mm DEEP 3D GRAPHICA CABINET!
        val chassisMesh = registerMesh(GraphicaCabinetMeshes.buildCabinetChassisMesh(engine))
        addStaticRenderable(chassisMesh, materials.graphicaMatteBlack, castShadows = true, receiveShadows = true)

        val hingesMesh = registerMesh(GraphicaCabinetMeshes.buildChromeHingesAndHardwareMesh(engine))
        addStaticRenderable(hingesMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        val whiteArmorMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaWhiteArmorMesh(engine))
        addStaticRenderable(whiteArmorMesh, materials.graphicaPearlWhite, castShadows = true, receiveShadows = true)

        val blackArmorMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaBlackArmorMesh(engine))
        addStaticRenderable(blackArmorMesh, materials.graphicaMatteBlack, castShadows = true, receiveShadows = true)

        val upperFrameMesh = registerMesh(GraphicaCabinetMeshes.buildUpperOrnateFrameMesh(engine))
        addStaticRenderable(upperFrameMesh, materials.graphicaUpperGold, castShadows = true, receiveShadows = true)

        val ledWingsMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaLedWingsMesh(engine))
        addStaticRenderable(ledWingsMesh, materials.ledStrips, castShadows = false, receiveShadows = false)

        val handleBaseMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaHandleBaseMesh(engine))
        addStaticRenderable(handleBaseMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        // 3. HERO 3D CRYSTAL PUSH / SAKI-BARE TOWER (Internal Glowing Core + Clear Translucent Acrylic Housing!)
        val pushCoreMesh = registerMesh(GraphicaCabinetMeshes.buildCrystalPushCoreLedMesh(engine))
        addStaticRenderable(pushCoreMesh, materials.crystalPushCoreLed, castShadows = false, receiveShadows = false)

        val pushHousingMesh = registerMesh(GraphicaCabinetMeshes.buildCrystalPushHousingMesh(engine))
        addTransparentRenderable(pushHousingMesh, materials.crystalPushHousing, priority = 6)

        // 4. 3D PLAYFIELD STAGE, RECESSED LCD BEZEL, RIGHT-SHOOTING HIGHWAY, THROUGH-GATE ARCH & STAR V-LAMP!
        val stageHighwayMesh = registerMesh(GraphicaCabinetMeshes.buildStageAndRightHighwayMesh(engine))
        addStaticRenderable(stageHighwayMesh, materials.graphicaUpperGold, castShadows = true, receiveShadows = true)

        val throughArchMesh = registerMesh(GraphicaCabinetMeshes.buildThroughGateArchMesh(engine))
        addStaticRenderable(throughArchMesh, materials.throughGateNeon, castShadows = false, receiveShadows = false)

        val starVLampMesh = registerMesh(GraphicaCabinetMeshes.buildStarVLampMesh(engine))
        val starEntity = addStaticRenderable(starVLampMesh, materials.starVLamp, castShadows = false, receiveShadows = false)
        // Position Star V-Lamp cleanly inside the lower-right glass portal between Denchu & Attacker (+0.162, +0.180)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0.006f, 0.082f, 0f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(starEntity), tempMat)

        // 5. Extruded 3D C++ Rails (Outer chrome launch rail, inner gunmetal rail, smoked acrylic dividers)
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

        // 6. All 60 Lathe-Turned Brass Pins + Pooled Nail Lab Highlight Rings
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

        // 7. 3D Pocket Receiver Cups for Heso (0), LeftSide (2), Out (4)
        // (ThroughGate=6, RightDenchu=7, RightAttacker=5 use dedicated custom sculpted 3D hardware!)
        val hesoCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.022f, 0.018f))
        val sideCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.021f, 0.017f))
        val outCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.028f, 0.015f))

        for (pocket in geometry.pockets) {
            val pair = when (pocket.kind) {
                0 -> hesoCupMesh to materials.pocketHeso
                2, 3 -> sideCupMesh to materials.pocketSide
                4 -> outCupMesh to materials.pocketOut
                else -> null
            } ?: continue
            val entity = addStaticRenderable(pair.first, pair.second, castShadows = true, receiveShadows = true)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, pocket.x, pocket.y, 0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(entity), tempMat)
        }

        // 8. Circular Tempered Front Glass Door Portal (rendered last with transparent priority 7)
        val glassMesh = registerMesh(GraphicaCabinetMeshes.buildCircularFrontGlassMesh(engine))
        addTransparentRenderable(glassMesh, materials.frontGlass, priority = 7)
    }

    private fun buildDynamicPool(geometry: BoardGeometry) {
        val em = EntityManager.get()

        // 1. Pooled mirror-chrome steel balls (up to 64 active concurrently)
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

        // 2. Rotating Left Windmill & Right Guide Spinner
        val windmillMesh = registerMesh(ProceduralMeshes.buildWindmillMesh(engine))
        if (geometry.windmills.isNotEmpty()) {
            leftWindmillPos = floatArrayOf(geometry.windmills[0].x, geometry.windmills[0].y)
            leftWindmillEntity = createDynamicRenderable(windmillMesh, materials.windmillBlade)
        }
        if (geometry.windmills.size > 1) {
            rightWindmillPos = floatArrayOf(geometry.windmills[1].x, geometry.windmills[1].y)
            rightWindmillEntity = createDynamicRenderable(windmillMesh, materials.windmillBlade)
        }

        // 3. Motorized Right-Highway Denchu Flap & Giant 58 mm Right Attacker Flap!
        val denchuMesh = registerMesh(GraphicaCabinetMeshes.buildMotorizedDenchuFlapMesh(engine))
        denchuFlapEntity = createDynamicRenderable(denchuMesh, materials.denchuWing)

        val attackerMesh = registerMesh(GraphicaCabinetMeshes.buildGiantAttackerFlapMesh(engine))
        attackerFlapEntity = createDynamicRenderable(attackerMesh, materials.attackerFlap)

        // 4. Dual 3D Mechanical Sliding Shutters (ゼロからシャッター — added to scene dynamically while slamming!)
        val leftShutterMesh = registerMesh(GraphicaCabinetMeshes.buildDualShutterMesh(engine, isRight = false))
        leftShutterEntity = createUnattachedRenderable(leftShutterMesh, materials.dualShutter)
        val rightShutterMesh = registerMesh(GraphicaCabinetMeshes.buildDualShutterMesh(engine, isRight = true))
        rightShutterEntity = createUnattachedRenderable(rightShutterMesh, materials.dualShutter)

        // 5. Giant 3D Drop-Down Oni-V Title Crest Gimmick
        val titleGimmickMesh = registerMesh(GraphicaCabinetMeshes.buildTitleDropGimmickMesh(engine))
        giantGimmickEntity = createDynamicRenderable(titleGimmickMesh, materials.giantGimmick)

        // 6. Protruding 3D Crystal PUSH Cap (depresses -11 mm on tap & vibrates on 落ちブル!)
        val pushCapMesh = registerMesh(GraphicaCabinetMeshes.buildCrystalPushCapMesh(engine))
        crystalPushCapEntity = createDynamicRenderable(pushCapMesh, materials.crystalPushCap)

        // 7. Protruding 3D Bottom-Right GRAPHICA Rotary Handle Knob (physically rotates with handlePower!)
        val handleKnobMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaHandleKnobMesh(engine))
        handleKnobEntity = createDynamicRenderable(handleKnobMesh, materials.graphicaHandleKnob)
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

    private fun addTransparentRenderable(mesh: MeshData, material: MaterialInstance, priority: Int): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, material)
            .priority(priority)
            .culling(false)
            .castShadows(false)
            .receiveShadows(false)
            .build(engine, entity)
        scene.addEntity(entity)
        staticEntities.add(entity)
        return entity
    }

    private fun createDynamicRenderable(mesh: MeshData, material: MaterialInstance): Int {
        val entity = createUnattachedRenderable(mesh, material)
        scene.addEntity(entity)
        return entity
    }

    private fun createUnattachedRenderable(mesh: MeshData, material: MaterialInstance): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .boundingBox(mesh.boundingBox)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
            .material(0, material)
            .culling(false)
            .castShadows(true)
            .receiveShadows(true)
            .build(engine, entity)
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

        // 1. Step 480 Hz C++20 physics & read ball transforms + 34-float telemetry
        val (activeBalls, telemetry) = nativeSim.stepAndRead(dt, ballBuffer)

        if (telemetry.frameMaxPinImpact > 1.35f) {
            impactFlashTimer = 0.048f
            impactFlashStrength = ((telemetry.frameMaxPinImpact - 1.1f) * 22f).coerceIn(10f, 48f)
            impactFlashX = telemetry.frameMaxPinImpactX
            impactFlashY = telemetry.frameMaxPinImpactY
        } else {
            impactFlashTimer = (impactFlashTimer - dt).coerceAtLeast(0f)
        }

        // 2. Drive authentic Onigakari game loop from Left Route + Right Highway events
        if (telemetry.frameLaunches > 0) {
            haptics.onSolenoidLaunch(telemetry.handlePower)
        }
        if (telemetry.frameSideEntries > 0) {
            haptics.onSidePocketEntry()
        }
        if (telemetry.frameThroughEntries > 0) {
            gameEngine.onThroughGatePass(telemetry.frameThroughEntries)
        }
        if (telemetry.frameDenchuEntries > 0) {
            val dTrig = gameEngine.onDenchuEntry(telemetry.frameDenchuEntries)
            if (dTrig.sakiBareTriggered) {
                nativeSim.triggerSakiBareAudio()
                haptics.onSakiBareAlert()
            } else if (dTrig.gimmickCrashed) {
                nativeSim.triggerGimmickCrashAudio()
                nativeSim.triggerFeverFanfareAudio()
                haptics.onVZoneFever()
            } else {
                haptics.onHesoEntry()
            }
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

        // Synchronize motorized Right-Highway Denchu & Giant 58 mm Attacker gates with C++20 physics
        if (loopState.denchuOpen != lastDenchuOpenSent) {
            lastDenchuOpenSent = loopState.denchuOpen
            nativeSim.setDenchuOpen(loopState.denchuOpen)
        }
        if (loopState.attackerOpen != lastAttackerOpenSent) {
            lastAttackerOpenSent = loopState.attackerOpen
            nativeSim.setAttackerOpen(loopState.attackerOpen)
        }

        // Update embedded 3D Center Anime LCD texture
        lcdRenderer.render(loopState, elapsedSec)

        // Update 3D perspective camera (smooth preset transitions + orbit + visceral impact shake!)
        applyCameraTransform(dt, shakeAmp = loopState.cameraShake * 0.0085)

        dataLamp.record(
            credits = telemetry.credits,
            ballsFired = telemetry.ballsFired,
            hesoHits = telemetry.hesoHits + telemetry.denchuHits,
            vZoneHits = telemetry.vZoneHits + telemetry.attackerHits,
            kruunEntries = telemetry.throughHits,
            currentRushChain = loopState.feverCombo
        )

        // 3. Update GPU transforms for all active steel balls + ALL 3D MOVING CABINET HARDWARE!
        val tm = engine.transformManager
        tm.openLocalTransformTransaction()

        for (i in 0 until VZoneNative.MAX_ACTIVE_BALLS) {
            if (i < activeBalls) {
                val base = i * VZoneNative.FLOATS_PER_BALL
                if (!ballInScene[i]) {
                    scene.addEntity(ballEntities[i])
                    ballInScene[i] = true
                }
                quatAndTranslationToMat4(
                    ballBuffer[base + 3], ballBuffer[base + 4], ballBuffer[base + 5], ballBuffer[base + 6],
                    ballBuffer[base + 0], ballBuffer[base + 1], ballBuffer[base + 2],
                    tempMat
                )
                tm.setTransform(tm.getInstance(ballEntities[i]), tempMat)
            } else if (ballInScene[i]) {
                scene.remove(ballEntities[i])
                ballInScene[i] = false
            }
        }

        // Windmills
        if (leftWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.leftWindmillAngle, leftWindmillPos[0], leftWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(leftWindmillEntity), tempMat)
        }
        if (rightWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.rightWindmillAngle, rightWindmillPos[0], rightWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(rightWindmillEntity), tempMat)
        }

        // Motorized Right-Highway Denchu Flap (smooth 46-degree swing!)
        val targetDenchu = if (loopState.denchuOpen) 46f else 0f
        smoothDenchuAngle += (targetDenchu - smoothDenchuAngle) * (dt * 18f).coerceAtMost(1f)
        if (denchuFlapEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, denchuPivot[0], denchuPivot[1], 0f)
            Matrix.rotateM(tempMat, 0, smoothDenchuAngle, 1f, 0f, 0f)
            tm.setTransform(tm.getInstance(denchuFlapEntity), tempMat)
        }

        // Giant 58 mm Motorized Right-Highway Attacker Flap (smooth 58-degree scoop!)
        val targetAttacker = if (loopState.attackerOpen) 58f else 0f
        smoothAttackerAngle += (targetAttacker - smoothAttackerAngle) * (dt * 18f).coerceAtMost(1f)
        if (attackerFlapEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, attackerPivot[0], attackerPivot[1], 0f)
            Matrix.rotateM(tempMat, 0, smoothAttackerAngle, 1f, 0f, 0f)
            tm.setTransform(tm.getInstance(attackerFlapEntity), tempMat)
        }

        // Dual 3D Sliding Shutters (ゼロからシャッター)
        val scProg = loopState.shutterCloseProgress.coerceIn(0f, 1f)
        if (scProg > 0.02f) {
            if (!shuttersInScene) {
                scene.addEntity(leftShutterEntity)
                scene.addEntity(rightShutterEntity)
                shuttersInScene = true
            }
            val slideOut = (1f - scProg) * 0.082f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.043f - slideOut, 0.328f, 0f)
            tm.setTransform(tm.getInstance(leftShutterEntity), tempMat)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, 0.039f + slideOut, 0.328f, 0f)
            tm.setTransform(tm.getInstance(rightShutterEntity), tempMat)
        } else if (shuttersInScene) {
            scene.remove(leftShutterEntity)
            scene.remove(rightShutterEntity)
            shuttersInScene = false
        }

        // Giant 3D Drop-Down Oni-V Title Crest Gimmick
        if (giantGimmickEntity != 0) {
            val p = loopState.gimmickDropProgress.coerceIn(0f, 1f)
            val slamEase = if (p < 0.85f) (p / 0.85f) * (p / 0.85f) else 1f + 0.06f * sin((p - 0.85f) * 28f)
            val gy = 0.448f - slamEase * 0.120f
            val gScale = 0.84f + p * 0.24f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.002f, gy, 0f)
            Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
            tm.setTransform(tm.getInstance(giantGimmickEntity), tempMat)
        }

        // HERO 3D Crystal PUSH Cap: physical -11 mm press travel + 落ちブル 3D drop & tremor!
        val targetPushDepth = when {
            pushCapPhysicallyPressed -> 0.011f
            loopState.ochiburuDrop > 0.1f -> 0.0055f + 0.0022f * sin(elapsedSec * 75f)
            else -> 0f
        }
        smoothPushDepth += (targetPushDepth - smoothPushDepth) * (dt * 26f).coerceAtMost(1f)
        if (crystalPushCapEntity != 0) {
            val vibX = if (loopState.ochiburuDrop > 0.1f) sin(elapsedSec * 98f) * 0.0014f else 0f
            val vibY = if (loopState.ochiburuDrop > 0.1f) cos(elapsedSec * 112f) * 0.0014f else 0f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(
                tempMat, 0,
                pushCapBase[0] + vibX,
                pushCapBase[1] + vibY,
                pushCapBase[2] - smoothPushDepth
            )
            tm.setTransform(tm.getInstance(crystalPushCapEntity), tempMat)
        }

        // HERO 3D Bottom-Right GRAPHICA Rotary Handle Knob: rotates smoothly in 3D with handlePower!
        if (handleKnobEntity != 0) {
            val handleDeg = 125f - visualHandlePower * 255f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, handleKnobPivot[0], handleKnobPivot[1], handleKnobPivot[2])
            Matrix.rotateM(tempMat, 0, handleDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(handleKnobEntity), tempMat)
        }

        tm.commitLocalTransformTransaction()

        // 4. Animate ALL dynamic PBR emissives & 3D point lights!
        materials.updateDynamicLights(
            timeSec = elapsedSec,
            hesoGlow = telemetry.hesoGlow,
            vZoneGlow = telemetry.vZoneGlow,
            kruunGlow = telemetry.kruunGlow,
            feverActive = loopState.isFeverActive,
            sakiBareFlash = loopState.sakiBareFlash,
            gimmickDropProgress = loopState.gimmickDropProgress,
            attackerOpen = loopState.attackerOpen,
            throughGlow = telemetry.throughGlow,
            denchuOpen = loopState.denchuOpen,
            denchuGlow = telemetry.denchuGlow,
            pushPromptActive = loopState.pushPromptActive,
            vLampLit = loopState.vLampLit,
            rightShootGuided = loopState.rightShootGuided
        )

        val lm = engine.lightManager
        val pushLightInst = lm.getInstance(pushTowerLightEntity)
        if (pushLightInst != 0) {
            when {
                loopState.sakiBareFlash > 0.05f -> {
                    lm.setColor(pushLightInst, 1.0f, 0.05f, 0.16f)
                    lm.setIntensity(pushLightInst, 65f + loopState.sakiBareFlash * 190f)
                }
                loopState.pushPromptActive -> {
                    lm.setColor(pushLightInst, 1.0f, 0.24f, 0.16f)
                    lm.setIntensity(pushLightInst, 95f + 55f * sin(elapsedSec * 16f))
                }
                loopState.isFeverActive -> {
                    lm.setColor(pushLightInst, 1.0f, 0.72f, 0.18f)
                    lm.setIntensity(pushLightInst, 72f + 32f * sin(elapsedSec * 12f))
                }
                else -> {
                    lm.setColor(pushLightInst, 0.72f, 0.84f, 1.0f)
                    lm.setIntensity(pushLightInst, 26f)
                }
            }
        }
        val rHwyInst = lm.getInstance(rightHighwayLightEntity)
        if (rHwyInst != 0) {
            val pulse = 0.5f + 0.5f * sin(elapsedSec * 12f)
            val base = if (loopState.rightShootGuided) 62f + 34f * pulse else 28f
            lm.setIntensity(rHwyInst, base + telemetry.throughGlow * 70f + telemetry.attackerGlow * 85f)
        }
        val hLightInst = lm.getInstance(hesoLightEntity)
        if (hLightInst != 0) {
            lm.setIntensity(hLightInst, 16f + telemetry.hesoGlow * 55f + loopState.sakiBareFlash * 75f)
        }
        val impactInst = lm.getInstance(impactLightEntity)
        if (impactInst != 0) {
            if (impactFlashTimer > 0f) {
                val frac = (impactFlashTimer / 0.048f).coerceIn(0f, 1f)
                lm.setPosition(impactInst, impactFlashX, impactFlashY, 0.015f)
                lm.setIntensity(impactInst, impactFlashStrength * frac)
            } else {
                lm.setIntensity(impactInst, 0f)
            }
        }

        // 5. Submit Filament frame & measure true wall-clock FPS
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

        // 6. Throttled UI HUD snapshot
        uiThrottleAccum += dt
        val hasEvent = telemetry.frameHesoEntries > 0 || telemetry.frameVZoneEntries > 0 ||
            telemetry.frameThroughEntries > 0 || telemetry.frameDenchuEntries > 0 ||
            telemetry.frameAttackerEntries > 0 || telemetry.frameLaunches > 0 ||
            loopTriggers.pushPromptStarted || loopTriggers.gimmickCrashed || loopTriggers.jackpotWon
        if (uiThrottleAccum >= 0.05f || hasEvent) {
            uiThrottleAccum = 0f
            onUiSnapshot(
                RenderFrameUiSnapshot(
                    telemetry = telemetry,
                    gameLoop = loopState,
                    dataLamp = dataLamp.snapshot,
                    fps = currentFps,
                    pushScreenX = projectedPushX,
                    pushScreenY = projectedPushY,
                    pushOnScreen = projectedPushVisible,
                    handleScreenX = projectedHandleX,
                    handleScreenY = projectedHandleY,
                    handleOnScreen = projectedHandleVisible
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
        out[0] = c;  out[1] = s;  out[2] = 0f; out[3] = 0f
        out[4] = -s; out[5] = c;  out[6] = 0f; out[7] = 0f
        out[8] = 0f; out[9] = 0f; out[10] = 1f; out[11] = 0f
        out[12] = tx; out[13] = ty; out[14] = tz; out[15] = 1f
    }
}
