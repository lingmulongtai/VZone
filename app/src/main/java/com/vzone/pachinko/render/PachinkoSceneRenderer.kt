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
import com.vzone.pachinko.game.MachineId
import com.vzone.pachinko.game.NailLabGroup
import com.vzone.pachinko.game.NailLabState
import com.vzone.pachinko.game.PachinkoMachineCatalog
import com.vzone.pachinko.haptics.HapticsController
import com.vzone.pachinko.nativebridge.BoardGeometry
import com.vzone.pachinko.nativebridge.SimulationTelemetry
import com.vzone.pachinko.nativebridge.VZoneNative
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

enum class CameraViewMode(val label: String) {
    PARLOR_3D("実機3D"),
    PLAYFIELD_ZOOM("盤面"),
    RIGHT_HIGHWAY("右打ち"),
    SIDE_3D("斜め3D"),
    SAND_3D("サンド");

    fun next(): CameraViewMode = entries[(ordinal + 1) % entries.size]
}

data class RenderFrameUiSnapshot(
    val telemetry: SimulationTelemetry = SimulationTelemetry(),
    val creditsLong: Long = 250L,
    val gameLoop: GameLoopState = GameLoopState(),
    val dataLamp: DataLampSnapshot = DataLampSnapshot(),
    val fps: Int = 60,
    val frameTimeP95Ms: Float = 16.7f,
    val pushScreenX: Float = 0.50f,
    val pushScreenY: Float = 0.68f,
    val pushOnScreen: Boolean = true,
    val handleScreenX: Float = 0.83f,
    val handleScreenY: Float = 0.75f,
    val handleOnScreen: Boolean = true,
    val attackerScreenX: Float = 0.72f,
    val attackerScreenY: Float = 0.50f,
    val sandBillX: Float = 0.18f,
    val sandBillY: Float = 0.42f,
    val sandBillVisible: Boolean = false,
    val sandCardX: Float = 0.18f,
    val sandCardY: Float = 0.54f,
    val sandCardVisible: Boolean = false,
    val sandLendX: Float = 0.18f,
    val sandLendY: Float = 0.64f,
    val sandLendVisible: Boolean = false,
    val sandCallX: Float = 0.18f,
    val sandCallY: Float = 0.24f,
    val sandCallVisible: Boolean = false
)

private class DispenseBall {
    var active = false
    var delay = 0f
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var age = 0f
    var bounced = false
}

private class SparkParticle {
    var active = false
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var life = 0f
    var maxLife = 0.35f
    var scale = 1f
}

private class ImpactFlashRing {
    var active = false
    var x = 0f; var y = 0f; var z = 0.0112f
    var life = 0f
    var maxLife = 0.082f
    var baseScale = 1f
}

/**
 * Full-Body 3D Google Filament PBR Renderer for VZone Multi-Machine Parlor:
 * - 3 live-switchable 208 mm deep 3D cabinets mounted in a Tokyo parlor island
 * - 96-segment CNC-smooth electroplated gold portal + 7 chain links + pearl-white/violet/24K-gold armor
 * - 48 pooled real-time 3D GPU spark shards bursting from pin hits, Through-Gate, Attacker, PUSH & Gimmick
 * - 172 BPM Oboe BGM + stereo spatial collision audio + signature dopamine FX
 * - Live 3D-to-2D screen projection for 3D PUSH Tower, 3D Rotary Handle, and 3D 58 mm Right Attacker!
 */
class PachinkoSceneRenderer(
    private val surfaceView: SurfaceView,
    private val nativeSim: VZoneNative,
    private val haptics: HapticsController,
    private val onUiSnapshot: (RenderFrameUiSnapshot) -> Unit
) {
    companion object {
        private const val MAX_SPARKS = 48
        private const val MAX_IMPACT_RINGS = 8
        private const val MAX_DISPENSE_BALLS = 18
        private const val MAX_DOLUBAKO_BOXES = 6
        private const val TRAJECTORY_BEAD_COUNT = 24
        private const val BALL_RADIUS_M = 0.0055f
        private const val CONTACT_SHADOW_Z = 0.00045f
        // Key light direction (-0.24, -0.52, -0.82) projected onto the acrylic playfield plane (z = 0)
        private const val SHADOW_PROJ_X_PER_Z = -0.24f / 0.82f
        private const val SHADOW_PROJ_Y_PER_Z = -0.52f / 0.82f
        // Upper-right gold cabinet bezel shoulder mount for the 3D Revolving Pato-Light Beacon
        // (sits cleanly below ParlorDataLampBar y<=0.480, clears r=0.2275 portal ring & top crystal!)
        private const val PATO_ANCHOR_X = 0.206f
        private const val PATO_ANCHOR_Y = 0.448f
        private const val PATO_ANCHOR_Z = 0.066f
        private const val PATO_SCALE = 0.88f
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

    private lateinit var materials: PbrMaterialLibrary
    private lateinit var envHandle: ProceduralIblBuilder.EnvironmentHandle
    private val boardTextures = arrayOfNulls<Texture>(MachineId.entries.size)
    private val boardTextureLru = ArrayDeque<Int>()
    private lateinit var lcdRenderer: OnigakariLcdRenderer
    private lateinit var colorGrading: ColorGrading

    private val meshes = mutableListOf<MeshData>()
    private val staticEntities = mutableListOf<Int>()
    private val digipachiOnlyEntities = mutableListOf<Int>()
    private var digipachiOnlyInScene = false
    @Entity private var stageHighwayClassicEntity: Int = 0
    @Entity private var stageHighwayOpenCenterEntity: Int = 0
    private var stageHighwayClassicInScene = false
    private var stageHighwayOpenCenterInScene = false
    private val hanemonoOnlyEntities = mutableListOf<Int>()
    private var hanemonoOnlyInScene = false
    private val hanemonoKruunEntities = mutableListOf<Int>()
    private var hanemonoKruunInScene = false
    private var hanemonoLoaded = false
    private val boardLayoutEntities = mutableListOf<Int>()
    private val boardLayoutMeshes = mutableListOf<MeshData>()
    private var currentBoardMode: Int = -1

    private lateinit var pinMesh: MeshData
    private lateinit var pinSocketAoMesh: MeshData
    private lateinit var pinCastShadowMesh: MeshData
    private lateinit var pinRingMesh: MeshData
    private lateinit var hesoCupMesh: MeshData
    private lateinit var sideCupMesh: MeshData
    private lateinit var outCupMesh: MeshData
    private lateinit var hesoBoreMesh: MeshData
    private lateinit var sideBoreMesh: MeshData
    private lateinit var outBoreMesh: MeshData

    private val pinEntities = mutableListOf<Int>()
    private val pinSocketAoEntities = mutableListOf<Int>()
    private val pinCastShadowEntities = mutableListOf<Int>()
    private val pinGroups = mutableListOf<Int>()
    private val pinHighlightEntities = mutableListOf<Int>()
    private val pinHighlightInScene = mutableListOf<Boolean>()
    private val ballEntities = IntArray(VZoneNative.MAX_ACTIVE_BALLS)
    private val ballInScene = BooleanArray(VZoneNative.MAX_ACTIVE_BALLS)
    // Per-ball soft radial contact shadow quads grounded on the acrylic playfield plane (z = 0.00045 m)
    private val ballShadowEntities = IntArray(VZoneNative.MAX_ACTIVE_BALLS)
    private val ballShadowInScene = BooleanArray(VZoneNative.MAX_ACTIVE_BALLS)
    private val ballShadowMaterials = arrayOfNulls<MaterialInstance>(VZoneNative.MAX_ACTIVE_BALLS)

    // 78 Pooled 3D Chrome Steel Balls packed organically cheek-to-cheek in 4 credit-scaled HCP tiers (25+24+17+12)!
    private val trayBallEntities = IntArray(78)
    private val trayBallInScene = BooleanArray(78)

    // 18 Pooled Physical 3D Chrome Steel Balls pouring out of the Sand dispenser nozzle into the Upper Tray!
    private val dispenseBallEntities = IntArray(MAX_DISPENSE_BALLS)
    private val dispenseBallInScene = BooleanArray(MAX_DISPENSE_BALLS)
    private val dispenseBalls = Array(MAX_DISPENSE_BALLS) { DispenseBall() }

    // Up to 6 Stackable Physical 3D Dolubako (玉箱: translucent polycarbonate crate + gleaming 39-ball chrome mound!)
    private val dolubakoCrateEntities = IntArray(MAX_DOLUBAKO_BOXES)
    private val dolubakoMoundEntities = IntArray(MAX_DOLUBAKO_BOXES)
    private val dolubakoInScene = BooleanArray(MAX_DOLUBAKO_BOXES)
    private val dolubakoPopAnim = FloatArray(MAX_DOLUBAKO_BOXES)
    private var lastDolubakoStyleCount = -1
    @Volatile private var totalHeldBallsForDolubako: Long = 250L

    // 24 Pooled Glowing 3D Launch Trajectory Guide Beads (synced 1:1 with C++ launch ballistics!)
    private val trajectoryBeadEntities = IntArray(TRAJECTORY_BEAD_COUNT)
    private val trajectoryBeadInScene = BooleanArray(TRAJECTORY_BEAD_COUNT)
    private val trajSampleX = FloatArray(TRAJECTORY_BEAD_COUNT)
    private val trajSampleY = FloatArray(TRAJECTORY_BEAD_COUNT)
    @Volatile private var trajectoryGuideEnabled: Boolean = false

    // 16 Pooled Real-Time 3D Comet Speed Trails behind fast-moving steel balls!
    private val ballTrailEntities = IntArray(16)
    private val ballTrailInScene = BooleanArray(16)
    private val prevBallX = FloatArray(VZoneNative.MAX_ACTIVE_BALLS)
    private val prevBallY = FloatArray(VZoneNative.MAX_ACTIVE_BALLS)
    private var prevActiveBallCount = 0

    // 48 Pooled Real-Time 3D GPU Spark Particles + 8 Annular Brass-Pin Impact Flash Rings!
    private val sparkEntities = IntArray(MAX_SPARKS)
    private val sparkInScene = BooleanArray(MAX_SPARKS)
    private val sparks = Array(MAX_SPARKS) { SparkParticle() }
    private var sparkCursor = 0
    private val sparkRng = Random(0x7777)

    private val impactRingEntities = IntArray(MAX_IMPACT_RINGS)
    private val impactRingInScene = BooleanArray(MAX_IMPACT_RINGS)
    private val impactRings = Array(MAX_IMPACT_RINGS) { ImpactFlashRing() }
    private var impactRingCursor = 0
    private var trayFeedSlideTimer = 0f

    // Dynamic 3D Hardware Entities
    @Entity private var leftWindmillEntity: Int = 0
    @Entity private var rightWindmillEntity: Int = 0
    @Entity private var thirdWindmillEntity: Int = 0
    @Entity private var rouletteWheelDiscEntity: Int = 0
    @Entity private var rouletteVSlotBeaconEntity: Int = 0
    @Entity private var vGateDiverterEntity: Int = 0
    @Entity private var turboBumperCapEntity: Int = 0
    @Entity private var turboBumperRingEntity: Int = 0
    @Entity private var denchuFlapEntity: Int = 0
    @Entity private var attackerFlapEntity: Int = 0
    @Entity private var hanemonoLeftWingEntity: Int = 0
    @Entity private var hanemonoRightWingEntity: Int = 0
    @Entity private var leftShutterEntity: Int = 0
    @Entity private var rightShutterEntity: Int = 0
    @Entity private var articulatedCrystalLeftEntity: Int = 0
    @Entity private var articulatedCrystalRightEntity: Int = 0
    @Entity private var sengokuBladeLeftEntity: Int = 0
    @Entity private var sengokuBladeRightEntity: Int = 0
    private var articulatedCrystalInScene = false
    private var sengokuBladesInScene = false
    private var smoothWingSpreadDeg = 6f
    private var smoothKatanaSlashDeg = 16f
    // 3 NEW Sculpted Articulated Cabinet Mechanical Gimmicks (Side Interlock Claws, Halo Gear, Crown Pato-Light)
    @Entity private var sideClawLeftEntity: Int = 0
    @Entity private var sideClawRightEntity: Int = 0
    @Entity private var rotatingHaloGearEntity: Int = 0
    @Entity private var topPatoReflectorEntity: Int = 0
    private var smoothClawEngage = 0f
    private var clawRecoilOffset = 0f
    private var clawRecoilVel = 0f
    private var clawSlamFired = false
    private var bonusUpgradeClawPulse = 0f
    private var haloGearAngleDeg = 0f
    private var smoothHaloSurgeZ = 0f
    private var smoothHaloScale = 1f
    private var smoothHaloEnergy = 0f
    private var patoReflectorAngleDeg = 0f
    private var patoSpinSpeedDeg = 0f
    private val machineGimmickEntities = IntArray(MachineId.entries.size)
    private var activeGimmickIndex: Int = -1
    private val machinePushCapEntities = IntArray(MachineId.entries.size)
    private var activePushCapIndex: Int = -1
    @Entity private var handleKnobEntity: Int = 0
    @Entity private var sandBillEntity: Int = 0
    @Entity private var sandIcCardEntity: Int = 0
    private var shuttersInScene = false

    // Dynamic 3D Lights (Three-Point Cycles Studio + Parlor Architectural + Playfield Accents + Crown Pato Spot)
    @Entity private var keyLightEntity: Int = 0
    @Entity private var frontRightFillLightEntity: Int = 0
    @Entity private var architecturalRimLightEntity: Int = 0
    @Entity private var pushTowerLightEntity: Int = 0
    @Entity private var rightHighwayLightEntity: Int = 0
    @Entity private var hesoLightEntity: Int = 0
    @Entity private var impactLightEntity: Int = 0
    @Entity private var patoSpotLightEntity: Int = 0
    @Entity private var stageUnderGlowLightEntity: Int = 0

    // Dynamic Bloom Options Cache (idle 0.15f -> up to 0.54f blazing lens bloom; 0.06f on blackout!)
    private lateinit var dynamicBloomOptions: View.BloomOptions
    private var smoothBloomStrength = 0.15f
    private var lastAppliedBloomStrength = 0.15f
    private var smoothBlackoutDim = 0f

    private var leftWindmillPos = floatArrayOf(-0.132f, 0.218f)
    private var rightWindmillPos = floatArrayOf(0.168f, 0.275f)
    private var thirdWindmillPos = floatArrayOf(-0.044f, 0.186f)
    private var vGatePivot = floatArrayOf(0.0f, 0.332f)
    private val denchuPivot = floatArrayOf(0.144f, 0.228f)
    private val attackerPivot = floatArrayOf(0.126f, 0.142f)
    private val pushCapBase = floatArrayOf(0.0f, -0.064f, 0.126f)
    private val handleKnobPivot = floatArrayOf(0.184f, -0.146f, 0.094f)

    // Interactive 3D Camera State
    @Volatile private var cameraMode: CameraViewMode = CameraViewMode.PARLOR_3D
    @Volatile private var userOrbitYawDeg: Float = 0f
    @Volatile private var userOrbitPitchDeg: Float = 0f
    @Volatile private var gyroYawDeg: Float = 0f
    @Volatile private var gyroPitchDeg: Float = 0f
    @Volatile private var nailLabMacroOpen: Boolean = false
    @Volatile private var nailLabMacroGroup: NailLabGroup = NailLabGroup.INOCHI
    @Volatile private var bgmThemeOverride: Int = -1
    @Volatile private var visualHandlePower: Float = 0.50f
    @Volatile private var pushCapPhysicallyPressed: Boolean = false
    @Volatile private var sandCardInserted: Boolean = true
    @Volatile private var sandStaffCallActive: Boolean = false
    @Volatile private var sandSheetOpen: Boolean = false
    @Volatile private var pendingBillFeedAccentHex: Long = 0L
    @Volatile private var pendingBallDispenseBurst: Boolean = false
    private var sandBillAnimTimer: Float = 0f
    private var sandCardInsertSmooth: Float = 1f
    private var lastAppliedNailLab: NailLabState = NailLabState()
    private var kruunCameraHoldTimer: Float = 0f
    private var slowMoTimer: Float = 0f
    private var smoothYawDeg = -2.0f
    private var smoothPitchDeg = 6.2f
    private var smoothTargetX = 0f
    private var smoothTargetY = 0.042f
    private var smoothTargetZ = 0.036f
    private var smoothDist = 1.72f

    // Kinetic Spring-Damped Multi-Axis Cabinet Recoil & Impact Camera Shake Engine
    private var camRecoilX = 0f
    private var camRecoilVelX = 0f
    private var camRecoilY = 0f
    private var camRecoilVelY = 0f
    private var camPunchZ = 0f
    private var camPunchVelZ = 0f
    private var camRollDeg = 0f
    private var camRollVelDeg = 0f
    private var camShudderEnergy = 0f
    private var recoilToggleSign = 1f
    private var prevSakiBareFlash = 0f
    private var prevChanceUpFlash = 0f
    private var gimmickPeakSlamFired = false
    private var prevPushMashGauge = 0f
    private var prevBonusDisplayBalls = 0
    private var prevSpinPhase = com.vzone.pachinko.game.SpinPhase.IDLE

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
    private var projectedAttackerX = 0.72f
    private var projectedAttackerY = 0.50f
    private var projectedSandBillX = 0.18f
    private var projectedSandBillY = 0.42f
    private var projectedSandBillVisible = false
    private var projectedSandCardX = 0.18f
    private var projectedSandCardY = 0.54f
    private var projectedSandCardVisible = false
    private var projectedSandLendX = 0.18f
    private var projectedSandLendY = 0.64f
    private var projectedSandLendVisible = false
    private var projectedSandCallX = 0.18f
    private var projectedSandCallY = 0.24f
    private var projectedSandCallVisible = false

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
    private var lastRenderedFrameNanos = 0L
    private var currentFps = 60
    private val frameDurationsMs = FloatArray(60)
    private val sortedDurationsMs = FloatArray(60)
    private var frameDurCursor = 0
    private var validFrameDurCount = 0
    private var currentFrameTimeP95Ms = 16.7f
    private var impactFlashTimer = 0f
    private var impactFlashStrength = 0f
    private var impactFlashX = 0f
    private var impactFlashY = 0.27f
    @Volatile private var isAudioMuted: Boolean = false
    private var lastBgmModeSent = -1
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

        // Quality-first Blender Cycles-grade Filament 1.82.0 View Pipeline:
        // 1. Full 16F HDR color buffer + High-precision 33^3 ACES Filmic ColorGrading (natural studio saturation)
        view.renderQuality = View.RenderQuality().apply {
            hdrColorBuffer = View.QualityLevel.ULTRA
        }
        val aces = ToneMapper.ACES()
        colorGrading = ColorGrading.Builder()
            .quality(ColorGrading.QualityLevel.HIGH)
            .toneMapper(aces)
            .luminanceScaling(true)
            .gamutMapping(true)
            .exposure(-0.18f)
            .contrast(1.11f)
            .saturation(1.03f)
            .vibrance(1.02f)
            .build(engine)
        view.colorGrading = colorGrading

        // 2. 4x MSAA (tone-mapped custom resolve) + FXAA + Temporal Dithering (zero banding or shimmer!)
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
            enabled = true
            sampleCount = 4
            customResolve = true
        }
        view.antiAliasing = View.AntiAliasing.FXAA
        view.dithering = View.Dithering.TEMPORAL

        // 3. High-Quality GTAO + Bent Normals + SSCT (Screen-Space Cone-Traced Contact Shadows)
        //    resolution = 0.5f keeps 1080x2400 -> 540x1200 safely inside GLES 3.0 max_3d_texture_size (2048)
        //    so GL_TEXTURE_2D_ARRAY stays FBO-complete (zero GL 0x501 / 0x506 errors!).
        view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = true
            aoType = View.AmbientOcclusionOptions.AmbientOcclusionType.GTAO
            quality = View.QualityLevel.HIGH
            lowPassFilter = View.QualityLevel.HIGH
            upsampling = View.QualityLevel.HIGH
            resolution = 0.5f
            bentNormals = true
            intensity = 1.48f
            power = 1.24f
            radius = 0.038f
            bias = 0.00045f
            bilateralThreshold = 0.011f
            minHorizonAngleRad = 0.035f
            gtaoSampleSliceCount = 4
            gtaoSampleStepsPerSlice = 4
            gtaoThicknessHeuristic = 0.0035f
            ssctEnabled = true
            ssctLightConeRad = 0.82f
            ssctShadowDistance = 0.075f
            ssctContactDistanceMax = 0.028f
            ssctIntensity = 1.38f
            ssctLightDirection = floatArrayOf(-0.24f, -0.52f, -0.82f)
            ssctDepthBias = 0.0018f
            ssctDepthSlopeBias = 0.0018f
            ssctSampleCount = 6
            ssctRayCount = 2
        }

        // 4. High-Resolution 2048px PCF Dynamic Shadows + Directional Screen-Space Contact Shadows
        //    (clean, non-deprecated API with zero VSM light-bleeding on 1.8 mm brass pins across Vulkan/GLES3!)
        view.isShadowingEnabled = true
        view.shadowType = View.ShadowType.PCF
        view.softShadowOptions = View.SoftShadowOptions().apply {
            penumbraScale = 1.0f
            penumbraRatioScale = 1.15f
        }

        // 5. Refined physical optical lens Bloom (idle 0.15f -> dynamically ramps up to 0.54f during climax/FEVER!)
        dynamicBloomOptions = View.BloomOptions().apply {
            enabled = true
            quality = View.QualityLevel.HIGH
            strength = 0.15f
            resolution = 480
            levels = 6
            threshold = true
            highlight = 1200f
            blendMode = View.BloomOptions.BlendMode.ADD
        }
        view.bloomOptions = dynamicBloomOptions
        smoothBloomStrength = 0.15f
        lastAppliedBloomStrength = 0.15f

        // 6. Subtle natural DSLR optical lens vignette grounding dark parlor hall framing
        view.vignetteOptions = View.VignetteOptions().apply {
            enabled = true
            midPoint = 0.78f
            roundness = 0.65f
            feather = 0.72f
            color = floatArrayOf(0.008f, 0.010f, 0.018f, 0.22f)
        }

        envHandle = ProceduralIblBuilder.buildParlorEnvironment(engine)
        scene.indirectLight = envHandle.indirectLight
        scene.skybox = envHandle.skybox

        materials = PbrMaterialLibrary(engine)
        bindMachineBoardTexture(gameEngine.settings.machineId)
        lcdRenderer = OnigakariLcdRenderer(surfaceView.context, engine)
        materials.bindLcdTexture(lcdRenderer.texture)

        val initialBoardMode = boardModeFor(gameEngine.settings.machineId)
        nativeSim.setBoardMode(initialBoardMode)
        buildLights()
        buildStaticScene()
        buildDynamicPool()
        ensureBoardMode(initialBoardMode)

        materials.applyMachineTheme(PachinkoMachineCatalog.byId(gameEngine.settings.machineId).theme)
        nativeSim.setMachineTheme(gameEngine.settings.machineId.themeIndex)
        nativeSim.setBgmTheme(bgmThemeOverride)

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
        lastRenderedFrameNanos = 0L
        fpsWindowStartNanos = 0L
        renderedFrames = 0
        frameDurCursor = 0
        validFrameDurCount = 0
        nativeSim.startAudio()
        choreographer.postFrameCallback(frameCallback)
    }

    fun pause() {
        running = false
        lastFrameNanos = 0L
        lastRenderedFrameNanos = 0L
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

    fun setGyroTilt(yawDeg: Float, pitchDeg: Float) {
        gyroYawDeg = yawDeg.coerceIn(-6f, 6f)
        gyroPitchDeg = pitchDeg.coerceIn(-4f, 4f)
    }

    private fun bindMachineBoardTexture(machineId: MachineId) {
        if (!::engine.isInitialized || !::materials.isInitialized) return
        val idx = machineId.themeIndex.coerceIn(0, boardTextures.lastIndex)
        val existing = boardTextures[idx]
        val tex = if (existing != null) {
            boardTextureLru.remove(idx)
            boardTextureLru.addLast(idx)
            existing
        } else {
            // Codex P1: Keep at most 2 resident 2048x2560 mipmapped playfield textures (~53 MiB max across all 7 machines!)
            while (boardTextureLru.size >= 2) {
                val oldest = boardTextureLru.removeFirst()
                boardTextures[oldest]?.let { engine.destroyTexture(it) }
                boardTextures[oldest] = null
            }
            BoardArtworkGenerator.createBoardTexture(engine, machineId).also {
                boardTextures[idx] = it
                boardTextureLru.addLast(idx)
            }
        }
        materials.bindBoardTexture(tex)
    }

    private fun isHanemonoBoardMode(mode: Int): Boolean =
        mode == VZoneNative.BOARD_MODE_HANEMONO ||
            mode == VZoneNative.BOARD_MODE_HANEMONO_ROULETTE ||
            mode == VZoneNative.BOARD_MODE_TRIPLE_KRUUN_TOWER

    private fun boardModeFor(machineId: MachineId): Int =
        machineId.playfieldArch.boardMode

    private fun getOrCreateMachineGimmick(idx: Int): Int {
        val existing = machineGimmickEntities[idx]
        if (existing != 0) return existing
        val mesh = registerMesh(
            when (idx) {
                0 -> GraphicaCabinetMeshes.buildTitleDropGimmickMesh(engine)
                1 -> GraphicaCabinetMeshes.buildEvaCoreGimmickMesh(engine)
                2 -> GraphicaCabinetMeshes.buildGaroSwordGimmickMesh(engine)
                3 -> GraphicaCabinetMeshes.buildOceanPearlGimmickMesh(engine)
                4 -> GraphicaCabinetMeshes.buildCyberWingGimmickMesh(engine)
                5 -> GraphicaCabinetMeshes.buildHanemonoWingGimmickMesh(engine)
                6 -> GraphicaCabinetMeshes.buildHaouFistEmblemGimmickMesh(engine)
                7 -> GraphicaCabinetMeshes.buildLupinTriggerEmblemGimmickMesh(engine)
                8 -> GraphicaCabinetMeshes.buildSengokuKatanaGimmickMesh(engine)
                9 -> GraphicaCabinetMeshes.buildStellarAngelGimmickMesh(engine)
                10 -> GraphicaCabinetMeshes.buildRaijinGodGimmickMesh(engine)
                11 -> GraphicaCabinetMeshes.buildDragonPhoenixGimmickMesh(engine)
                12 -> GraphicaCabinetMeshes.buildCrimsonValkyrieGimmickMesh(engine)
                13 -> GraphicaCabinetMeshes.buildRoyalPharaohGimmickMesh(engine)
                14 -> GraphicaCabinetMeshes.buildPrismAuroraGimmickMesh(engine)
                15 -> GraphicaCabinetMeshes.buildAbyssalTideGimmickMesh(engine)
                16 -> GraphicaCabinetMeshes.buildSolarEmperorGimmickMesh(engine)
                17 -> GraphicaCabinetMeshes.buildCyberKruunGimmickMesh(engine)
                18 -> GraphicaCabinetMeshes.buildCosmicLeviathanGimmickMesh(engine)
                19 -> GraphicaCabinetMeshes.buildMidnightCasinoGimmickMesh(engine)
                20 -> GraphicaCabinetMeshes.buildChronosOverdriveGimmickMesh(engine)
                else -> GraphicaCabinetMeshes.buildGoldTowerDestinyGimmickMesh(engine)
            }
        )
        return createUnattachedRenderable(mesh, materials.giantGimmick).also {
            machineGimmickEntities[idx] = it
        }
    }

    private fun getOrCreateMachinePushCap(idx: Int): Int {
        val existing = machinePushCapEntities[idx]
        if (existing != 0) return existing
        val mesh = registerMesh(
            when (idx) {
                0 -> GraphicaCabinetMeshes.buildCrystalPushCapMesh(engine)
                1 -> GraphicaCabinetMeshes.buildEvaPushCapMesh(engine)
                2 -> GraphicaCabinetMeshes.buildGaroPushCapMesh(engine)
                3 -> GraphicaCabinetMeshes.buildOceanPushCapMesh(engine)
                4 -> GraphicaCabinetMeshes.buildCyberPushCapMesh(engine)
                5 -> GraphicaCabinetMeshes.buildHanemonoPushCapMesh(engine)
                6 -> GraphicaCabinetMeshes.buildHaouPushCapMesh(engine)
                7 -> GraphicaCabinetMeshes.buildLupinPushCapMesh(engine)
                8 -> GraphicaCabinetMeshes.buildSengokuPushCapMesh(engine)
                9 -> GraphicaCabinetMeshes.buildStellarAngelPushCapMesh(engine)
                10 -> GraphicaCabinetMeshes.buildRaijinPushCapMesh(engine)
                11 -> GraphicaCabinetMeshes.buildDragonPhoenixPushCapMesh(engine)
                12 -> GraphicaCabinetMeshes.buildCrimsonValkyriePushCapMesh(engine)
                13 -> GraphicaCabinetMeshes.buildRoyalPharaohPushCapMesh(engine)
                14 -> GraphicaCabinetMeshes.buildPrismAuroraPushCapMesh(engine)
                15 -> GraphicaCabinetMeshes.buildAbyssalTidePushCapMesh(engine)
                16 -> GraphicaCabinetMeshes.buildSolarEmperorPushCapMesh(engine)
                17 -> GraphicaCabinetMeshes.buildCyberKruunPushCapMesh(engine)
                18 -> GraphicaCabinetMeshes.buildCosmicLeviathanPushCapMesh(engine)
                19 -> GraphicaCabinetMeshes.buildMidnightCasinoPushCapMesh(engine)
                20 -> GraphicaCabinetMeshes.buildChronosOverdrivePushCapMesh(engine)
                else -> GraphicaCabinetMeshes.buildGoldTowerDestinyPushCapMesh(engine)
            }
        )
        return createUnattachedRenderable(mesh, materials.crystalPushCap).also {
            machinePushCapEntities[idx] = it
        }
    }

    private fun attachMachineGimmick(themeIndex: Int) {
        if (!::scene.isInitialized) return
        val targetIdx = themeIndex.coerceIn(0, machineGimmickEntities.lastIndex)
        if (activeGimmickIndex == targetIdx) return
        if (activeGimmickIndex in machineGimmickEntities.indices) {
            val prev = machineGimmickEntities[activeGimmickIndex]
            if (prev != 0) scene.remove(prev)
        }
        val next = getOrCreateMachineGimmick(targetIdx)
        if (next != 0) {
            scene.addEntity(next)
            activeGimmickIndex = targetIdx
        }
    }

    private fun attachMachinePushCap(themeIndex: Int) {
        if (!::scene.isInitialized) return
        val targetIdx = themeIndex.coerceIn(0, machinePushCapEntities.lastIndex)
        if (activePushCapIndex == targetIdx) return
        if (activePushCapIndex in machinePushCapEntities.indices) {
            val prev = machinePushCapEntities[activePushCapIndex]
            if (prev != 0) scene.remove(prev)
        }
        val next = getOrCreateMachinePushCap(targetIdx)
        if (next != 0) {
            scene.addEntity(next)
            activePushCapIndex = targetIdx
        }
    }

    private fun ensureHanemonoHardwareBuilt() {
        if (hanemonoLoaded) return
        hanemonoLoaded = true

        val houseMesh = registerMesh(GraphicaCabinetMeshes.buildHanemonoYakumonoHouseMesh(engine))
        val houseEntity = createUnattachedRenderable(houseMesh, materials.graphicaUpperGold)
        hanemonoOnlyEntities.add(houseEntity)

        val dishMesh = registerMesh(ProceduralMeshes.buildKruunDishMesh(engine, centerX = 0f, centerY = 0.258f, radius = 0.044f))
        val dishEntity = createUnattachedRenderable(dishMesh, materials.kruunDish)
        hanemonoKruunEntities.add(dishEntity)

        val trimMesh = registerMesh(ProceduralMeshes.buildKruunHolesTrimMesh(engine, centerX = 0f, centerY = 0.258f, radius = 0.044f))
        val trimEntity = createUnattachedRenderable(trimMesh, materials.kruunHolesTrim)
        hanemonoKruunEntities.add(trimEntity)

        val deepPitsMesh = registerMesh(ProceduralMeshes.buildKruunDeepPitsMesh(engine, centerX = 0f, centerY = 0.258f, radius = 0.044f))
        val deepPitsEntity = createUnattachedRenderable(deepPitsMesh, materials.cabinetChassisObsidian, castShadows = false, receiveShadows = false)
        hanemonoKruunEntities.add(deepPitsEntity)

        val vBeaconMesh = registerMesh(ProceduralMeshes.buildKruunVZoneBeaconMesh(engine, centerX = 0f, centerY = 0.258f, radius = 0.044f))
        val vBeaconEntity = createUnattachedRenderable(vBeaconMesh, materials.pocketVZone)
        hanemonoKruunEntities.add(vBeaconEntity)

        // High-contrast lacquered crimson-gold mechanical brass wings so CLOSED vs OPEN (64 deg) pops instantly!
        val leftWingMesh = registerMesh(GraphicaCabinetMeshes.buildHanemonoMechanicalWingMesh(engine, isRight = false))
        hanemonoLeftWingEntity = createUnattachedRenderable(leftWingMesh, materials.vGateBlade)
        hanemonoOnlyEntities.add(hanemonoLeftWingEntity)

        val rightWingMesh = registerMesh(GraphicaCabinetMeshes.buildHanemonoMechanicalWingMesh(engine, isRight = true))
        hanemonoRightWingEntity = createUnattachedRenderable(rightWingMesh, materials.vGateBlade)
        hanemonoOnlyEntities.add(hanemonoRightWingEntity)
    }

    private fun clearBoardLayoutEntities() {
        val em = EntityManager.get()
        for (entity in boardLayoutEntities) {
            scene.remove(entity)
            engine.destroyEntity(entity)
            em.destroy(entity)
        }
        boardLayoutEntities.clear()
        pinEntities.clear()
        pinSocketAoEntities.clear()
        pinCastShadowEntities.clear()
        pinGroups.clear()

        for (i in pinHighlightEntities.indices) {
            val e = pinHighlightEntities[i]
            if (pinHighlightInScene[i]) scene.remove(e)
            engine.destroyEntity(e)
            em.destroy(e)
        }
        pinHighlightEntities.clear()
        pinHighlightInScene.clear()

        for (mesh in boardLayoutMeshes) {
            mesh.destroy(engine)
        }
        boardLayoutMeshes.clear()
        leftWindmillEntity = 0
        rightWindmillEntity = 0
        thirdWindmillEntity = 0
        rouletteWheelDiscEntity = 0
        rouletteVSlotBeaconEntity = 0
        vGateDiverterEntity = 0
        turboBumperCapEntity = 0
        turboBumperRingEntity = 0
    }

    private fun ensureBoardMode(mode: Int) {
        if (!::scene.isInitialized || !::engine.isInitialized) return
        if (currentBoardMode == mode) return
        currentBoardMode = mode
        nativeSim.setBoardMode(mode)

        val isHanemono = isHanemonoBoardMode(mode)
        val showClassicKruun = (mode == VZoneNative.BOARD_MODE_HANEMONO)
        val showClassicStage = (mode == VZoneNative.BOARD_MODE_DIGIPACHI)
        val showOpenCenterStage = !isHanemono && !showClassicStage

        if (isHanemono) {
            ensureHanemonoHardwareBuilt()
            if (digipachiOnlyInScene) {
                digipachiOnlyEntities.forEach { scene.remove(it) }
                digipachiOnlyInScene = false
            }
            if (shuttersInScene) {
                if (leftShutterEntity != 0) scene.remove(leftShutterEntity)
                if (rightShutterEntity != 0) scene.remove(rightShutterEntity)
                shuttersInScene = false
            }
            if (!hanemonoOnlyInScene) {
                hanemonoOnlyEntities.forEach { scene.addEntity(it) }
                hanemonoOnlyInScene = true
            }
            if (showClassicKruun && !hanemonoKruunInScene) {
                hanemonoKruunEntities.forEach { scene.addEntity(it) }
                hanemonoKruunInScene = true
            } else if (!showClassicKruun && hanemonoKruunInScene) {
                hanemonoKruunEntities.forEach { scene.remove(it) }
                hanemonoKruunInScene = false
            }
        } else {
            if (hanemonoKruunInScene) {
                hanemonoKruunEntities.forEach { scene.remove(it) }
                hanemonoKruunInScene = false
            }
            if (hanemonoOnlyInScene) {
                hanemonoOnlyEntities.forEach { scene.remove(it) }
                hanemonoOnlyInScene = false
            }
            if (!digipachiOnlyInScene) {
                digipachiOnlyEntities.forEach { scene.addEntity(it) }
                digipachiOnlyInScene = true
            }
        }

        if (showClassicStage && !stageHighwayClassicInScene && stageHighwayClassicEntity != 0) {
            scene.addEntity(stageHighwayClassicEntity)
            stageHighwayClassicInScene = true
        } else if (!showClassicStage && stageHighwayClassicInScene && stageHighwayClassicEntity != 0) {
            scene.remove(stageHighwayClassicEntity)
            stageHighwayClassicInScene = false
        }

        if (showOpenCenterStage && !stageHighwayOpenCenterInScene && stageHighwayOpenCenterEntity != 0) {
            scene.addEntity(stageHighwayOpenCenterEntity)
            stageHighwayOpenCenterInScene = true
        } else if (!showOpenCenterStage && stageHighwayOpenCenterInScene && stageHighwayOpenCenterEntity != 0) {
            scene.remove(stageHighwayOpenCenterEntity)
            stageHighwayOpenCenterInScene = false
        }

        val geometry = nativeSim.readBoardGeometry()
        if (geometry.windmills.isNotEmpty()) {
            leftWindmillPos = floatArrayOf(geometry.windmills[0].x, geometry.windmills[0].y)
        }
        if (geometry.windmills.size > 1) {
            rightWindmillPos = floatArrayOf(geometry.windmills[1].x, geometry.windmills[1].y)
        }
        if (geometry.windmills.size > 2) {
            thirdWindmillPos = floatArrayOf(geometry.windmills[2].x, geometry.windmills[2].y)
        }
        vGatePivot = floatArrayOf(geometry.vGate.pivotX, geometry.vGate.pivotY)

        clearBoardLayoutEntities()
        val em = EntityManager.get()

        fun addLayoutRenderable(
            mesh: MeshData,
            material: MaterialInstance,
            castShadows: Boolean = true,
            receiveShadows: Boolean = true,
            priority: Int = 4
        ): Int {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(mesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertexBuffer, mesh.indexBuffer, 0, mesh.indexCount)
                .material(0, material)
                .priority(priority)
                .culling(false)
                .castShadows(castShadows)
                .receiveShadows(receiveShadows)
                .build(engine, e)
            scene.addEntity(e)
            boardLayoutEntities.add(e)
            return e
        }

        // Extruded 3D C++ Rails for active board mode
        // Exclude Heso U-cup rails (sculpted by hesoCupMesh) and all Digipachi upper/mid playfield
        // polycarbonate guides/stage/right-highway chutes now sculpted cleanly by translucent
        // buildPlayfieldPlasticGuidesMesh + chrome trim + stageHighwayMesh (zero Z-fighting!).
        val outerRails = geometry.rails.filter { it.kind == 0 || it.kind == 3 }
        val innerRails = geometry.rails.filter { it.kind == 1 || it.kind == 4 }
        val yakumonoRails = geometry.rails.filter {
            it.kind == 2 && when {
                isHanemono -> maxOf(it.ay, it.by) < 0.16f
                mode == VZoneNative.BOARD_MODE_OCEAN_WIDE || mode == VZoneNative.BOARD_MODE_PINBALL_CHUTE -> {
                    val isHesoCup = maxOf(it.ay, it.by) < 0.148f &&
                        maxOf(kotlin.math.abs(it.ax), kotlin.math.abs(it.bx)) < 0.025f
                    val isStageShelf = minOf(it.ay, it.by) >= 0.190f &&
                        maxOf(it.ay, it.by) <= 0.224f &&
                        maxOf(kotlin.math.abs(it.ax), kotlin.math.abs(it.bx)) <= 0.089f
                    (maxOf(it.ay, it.by) < 0.148f && !isHesoCup) || isStageShelf
                }
                else -> {
                    val isHesoCup = maxOf(it.ay, it.by) < 0.148f &&
                        maxOf(kotlin.math.abs(it.ax), kotlin.math.abs(it.bx)) < 0.025f
                    maxOf(it.ay, it.by) < 0.148f && !isHesoCup
                }
            }
        }
        if (outerRails.isNotEmpty()) {
            val mesh = ProceduralMeshes.buildExtrudedRailsMesh(engine, outerRails).also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(mesh, materials.steelRail)
        }
        if (innerRails.isNotEmpty()) {
            val mesh = ProceduralMeshes.buildExtrudedRailsMesh(engine, innerRails).also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(mesh, materials.innerRail)
        }
        if (yakumonoRails.isNotEmpty()) {
            val mesh = ProceduralMeshes.buildExtrudedRailsMesh(engine, yakumonoRails).also { boardLayoutMeshes.add(it) }
            val railMat = if (isHanemono ||
                mode == VZoneNative.BOARD_MODE_OCEAN_WIDE ||
                mode == VZoneNative.BOARD_MODE_PINBALL_CHUTE
            ) {
                materials.graphicaUpperGold
            } else {
                materials.yakumonoAcrylic
            }
            addLayoutRenderable(mesh, railMat)
        }

        // Mode-specific sculpted 3D molded translucent polycarbonate playfield guides & CNC chrome trim/rivets
        // (supports all 6 distinct physical playfield architectures with leak-free mode switches!)
        val plasticGuidesMesh = ProceduralMeshes.buildPlayfieldPlasticGuidesMesh(engine, mode).also {
            boardLayoutMeshes.add(it)
        }
        addLayoutRenderable(
            mesh = plasticGuidesMesh,
            material = materials.upperTrayClearGuard,
            castShadows = false,
            receiveShadows = true,
            priority = 6
        )
        val plasticTrimMesh = ProceduralMeshes.buildPlayfieldPlasticTrimMesh(engine, mode).also {
            boardLayoutMeshes.add(it)
        }
        addLayoutRenderable(
            mesh = plasticTrimMesh,
            material = materials.graphicaChromeHardware,
            castShadows = true,
            receiveShadows = true
        )

        // Mode 4 (GOLD_MINIKRUUN): Permanent live physical 56 mm 3-Hole Mini-Kruun saucer directly below LCD!
        if (mode == VZoneNative.BOARD_MODE_GOLD_MINIKRUUN) {
            val miniDish = ProceduralMeshes.buildMiniKruunDishMesh(engine).also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(miniDish, materials.kruunDish)
            val miniTrim = ProceduralMeshes.buildMiniKruunTrimMesh(engine).also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(miniTrim, materials.kruunHolesTrim)
            val miniPits = ProceduralMeshes.buildMiniKruunDeepPitsMesh(engine).also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(miniPits, materials.cabinetChassisObsidian, castShadows = false, receiveShadows = false)
            val miniGlow = ProceduralMeshes.buildMiniKruunFrontGateGlowMesh(engine).also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(miniGlow, materials.pocketVZone, castShadows = false, receiveShadows = false)
        }

        // Mode 5 (HANEMONO_ROULETTE): Live spinning 6-pocket mechanical Roulette Wheel + Oscillating V-Gate Diverter!
        if (mode == VZoneNative.BOARD_MODE_HANEMONO_ROULETTE) {
            val discMesh = ProceduralMeshes.buildRouletteWheelDiscMesh(engine, radius = 0.042f).also {
                boardLayoutMeshes.add(it)
            }
            rouletteWheelDiscEntity = addLayoutRenderable(discMesh, materials.kruunDish)

            val vBeaconMesh = ProceduralMeshes.buildRouletteVSlotBeaconMesh(engine, radius = 0.042f).also {
                boardLayoutMeshes.add(it)
            }
            rouletteVSlotBeaconEntity = addLayoutRenderable(
                vBeaconMesh,
                materials.pocketVZone,
                castShadows = false,
                receiveShadows = false
            )

            val vBladeMesh = ProceduralMeshes.buildVGateDiverterBladeMesh(
                engine,
                armLength = geometry.vGate.armLength.coerceAtLeast(0.014f)
            ).also { boardLayoutMeshes.add(it) }
            vGateDiverterEntity = addLayoutRenderable(vBladeMesh, materials.vGateBlade)
        }

        // Mode 6 (PINBALL_CHUTE): Electromagnetic Turbo Pinball Bumper at (-0.138, 0.268), R = 0.0125 m!
        if (mode == VZoneNative.BOARD_MODE_PINBALL_CHUTE) {
            val bumperCap = ProceduralMeshes.buildTurboPinballBumperMesh(engine, centerX = 0f, centerY = 0f, radius = 0.0125f)
                .also { boardLayoutMeshes.add(it) }
            turboBumperCapEntity = addLayoutRenderable(bumperCap, materials.graphicaChromeHardware)
            val bumperRing = ProceduralMeshes.buildTurboPinballBumperRingMesh(engine, centerX = 0f, centerY = 0f, radius = 0.0125f)
                .also { boardLayoutMeshes.add(it) }
            turboBumperRingEntity = addLayoutRenderable(
                bumperRing,
                materials.pocketVZone,
                castShadows = false,
                receiveShadows = false
            )
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.138f, 0.268f, 0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(turboBumperCapEntity), tempMat)
            engine.transformManager.setTransform(engine.transformManager.getInstance(turboBumperRingEntity), tempMat)
        }

        // Mode 7 (TRIPLE_KRUUN_TOWER): Mechanical 2-Tier Double-Kruun Tower + Active Oscillating Gate Bridge!
        if (mode == VZoneNative.BOARD_MODE_TRIPLE_KRUUN_TOWER) {
            // Tier 1: Upper 3-Hole Kruun at (0.0, 0.296), R = 0.032 m
            val upDish = ProceduralMeshes.buildMiniKruunDishMesh(engine, centerX = 0f, centerY = 0.296f, radius = 0.032f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(upDish, materials.kruunDish)
            val upTrim = ProceduralMeshes.buildMiniKruunTrimMesh(engine, centerX = 0f, centerY = 0.296f, radius = 0.032f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(upTrim, materials.kruunHolesTrim)
            val upPits = ProceduralMeshes.buildMiniKruunDeepPitsMesh(engine, centerX = 0f, centerY = 0.296f, radius = 0.032f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(upPits, materials.cabinetChassisObsidian, castShadows = false, receiveShadows = false)
            val upGlow = ProceduralMeshes.buildMiniKruunFrontGateGlowMesh(engine, centerX = 0f, centerY = 0.296f, radius = 0.032f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(upGlow, materials.pocketVZone, castShadows = false, receiveShadows = false)

            // Tier 2: Lower Final V-Kruun at (0.0, 0.214), R = 0.036 m
            val loDish = ProceduralMeshes.buildMiniKruunDishMesh(engine, centerX = 0f, centerY = 0.214f, radius = 0.036f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(loDish, materials.kruunDish)
            val loTrim = ProceduralMeshes.buildMiniKruunTrimMesh(engine, centerX = 0f, centerY = 0.214f, radius = 0.036f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(loTrim, materials.kruunHolesTrim)
            val loPits = ProceduralMeshes.buildMiniKruunDeepPitsMesh(engine, centerX = 0f, centerY = 0.214f, radius = 0.036f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(loPits, materials.cabinetChassisObsidian, castShadows = false, receiveShadows = false)
            val loGlow = ProceduralMeshes.buildMiniKruunFrontGateGlowMesh(engine, centerX = 0f, centerY = 0.214f, radius = 0.036f)
                .also { boardLayoutMeshes.add(it) }
            addLayoutRenderable(loGlow, materials.pocketVZone, castShadows = false, receiveShadows = false)

            // Active Oscillating Upper Gate Bridge at (0.0, 0.344), L = 0.018 m
            val vBladeMesh = ProceduralMeshes.buildVGateDiverterBladeMesh(
                engine,
                armLength = geometry.vGate.armLength.coerceAtLeast(0.014f)
            ).also { boardLayoutMeshes.add(it) }
            vGateDiverterEntity = addLayoutRenderable(vBladeMesh, materials.vGateBlade)
        }

        // Brass Pins + Matte Contact-Shadow Socket Collars + Pooled Nail Lab Highlight Rings for active board mode
        for (pin in geometry.pins) {
            val mat = if (pin.group == 3) materials.brassInochiPin else materials.brassPin
            val entity = addLayoutRenderable(pinMesh, mat)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, pin.x, pin.y, 0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(entity), tempMat)
            pinEntities.add(entity)
            pinGroups.add(pin.group)

            val aoEntity = addLayoutRenderable(
                pinSocketAoMesh,
                materials.opticalBoreBlack,
                castShadows = false,
                receiveShadows = false
            )
            engine.transformManager.setTransform(engine.transformManager.getInstance(aoEntity), tempMat)
            pinSocketAoEntities.add(aoEntity)

            val castShadowEntity = addLayoutRenderable(
                pinCastShadowMesh,
                materials.pinCastShadow,
                castShadows = false,
                receiveShadows = false,
                priority = 5
            )
            engine.transformManager.setTransform(engine.transformManager.getInstance(castShadowEntity), tempMat)
            pinCastShadowEntities.add(castShadowEntity)

            val ringEntity = em.create()
            RenderableManager.Builder(1)
                .boundingBox(pinRingMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, pinRingMesh.vertexBuffer, pinRingMesh.indexBuffer, 0, pinRingMesh.indexCount)
                .material(0, materials.pinHighlightRing)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, ringEntity)
            pinHighlightEntities.add(ringEntity)
            pinHighlightInScene.add(false)
        }

        // 3D Pocket Receiver Cups + Matte Jet-Black Optical Sensor Bore for Heso (0), LeftSide (2), RightSide (3), Out (4)
        for (pocket in geometry.pockets) {
            val triple = when (pocket.kind) {
                0 -> Triple(hesoCupMesh, hesoBoreMesh, materials.pocketHeso)
                2, 3 -> Triple(sideCupMesh, sideBoreMesh, materials.pocketSide)
                4 -> Triple(outCupMesh, outBoreMesh, materials.pocketOut)
                else -> null
            } ?: continue
            val entity = addLayoutRenderable(triple.first, triple.third)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, pocket.x, pocket.y, 0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(entity), tempMat)

            val boreEntity = addLayoutRenderable(triple.second, materials.opticalBoreBlack)
            engine.transformManager.setTransform(engine.transformManager.getInstance(boreEntity), tempMat)
        }

        // Codex P0-1: Exact-radius 6-vane crystal acrylic Windmills synced 1:1 with C++ geometry.windmills!
        if (geometry.windmills.isNotEmpty()) {
            val wm0 = geometry.windmills[0]
            val m0 = ProceduralMeshes.buildWindmillMesh(engine, radius = wm0.radius).also { boardLayoutMeshes.add(it) }
            leftWindmillEntity = addLayoutRenderable(m0, materials.windmillBlade)
        }
        if (geometry.windmills.size > 1) {
            val wm1 = geometry.windmills[1]
            val m1 = ProceduralMeshes.buildWindmillMesh(engine, radius = wm1.radius).also { boardLayoutMeshes.add(it) }
            rightWindmillEntity = addLayoutRenderable(m1, materials.windmillBlade)
        }
        if (geometry.windmills.size > 2) {
            val wm2 = geometry.windmills[2]
            val m2 = ProceduralMeshes.buildWindmillMesh(engine, radius = wm2.radius).also { boardLayoutMeshes.add(it) }
            thirdWindmillEntity = addLayoutRenderable(m2, materials.windmillBlade)
        }

        if (lastAppliedNailLab.isOpen) {
            syncPinsAndHighlights(lastAppliedNailLab)
        }
    }

    fun setHandleVisualPower(power: Float) {
        visualHandlePower = power.coerceIn(0f, 1f)
    }

    fun setPushCapPressed(pressed: Boolean) {
        pushCapPhysicallyPressed = pressed
    }

    fun setSandUiState(cardInserted: Boolean, staffCallActive: Boolean, sandSheetOpen: Boolean) {
        this.sandCardInserted = cardInserted
        this.sandStaffCallActive = staffCallActive
        this.sandSheetOpen = sandSheetOpen
    }

    fun triggerSandBillFeed(accentHex: Long) {
        pendingBillFeedAccentHex = if (accentHex != 0L) accentHex else 0xFFFFD046L
    }

    fun triggerSandBallDispenseBurst() {
        pendingBallDispenseBurst = true
    }

    fun setTrajectoryGuideEnabled(enabled: Boolean) {
        trajectoryGuideEnabled = enabled
    }

    fun setTotalHeldBallsForDolubako(balls: Long) {
        totalHeldBallsForDolubako = balls.coerceAtLeast(0L)
    }

    fun triggerPracticeZenkaitenShowcase() {
        val trig = gameEngine.triggerPracticeZenkaitenShowcase()
        if (trig.zenkaitenTriggered) {
            if (!isAudioMuted) {
                nativeSim.triggerZenkaitenFanfareAudio()
            }
            haptics.onZenkaitenFreeze()
            camPunchVelZ += 0.72f
            camShudderEnergy = maxOf(camShudderEnergy, 0.55f)
            spawnSparkBurst(0f, 0.328f, 0.032f, count = 28, speed = 1.05f)
        }
    }

    fun setBgmThemeOverride(overrideIndex: Int) {
        bgmThemeOverride = overrideIndex.coerceIn(-1, MachineId.entries.lastIndex)
        // Codex P1: Decoupled BGM track override — preserves each cabinet's native signature SFX!
        nativeSim.setBgmTheme(bgmThemeOverride)
    }

    fun setBgmVolume(volume: Float) {
        nativeSim.setBgmVolume(volume.coerceIn(0f, 1.5f))
    }

    fun setSfxVolume(volume: Float) {
        nativeSim.setSfxVolume(volume.coerceIn(0f, 1.5f))
    }

    fun selectMachine(machineId: MachineId) {
        gameEngine.selectMachine(machineId)
        val targetMode = boardModeFor(machineId)
        ensureBoardMode(targetMode)
        nativeSim.reset()
        // Codex P1: Re-apply active Nail Lab offsets after native reset so physical & rendered pins stay 100% synced!
        nativeSim.setNailLabOffsets(
            inochiDeltaMm = lastAppliedNailLab.inochiDeltaMm,
            michiDeltaMm = lastAppliedNailLab.michiDeltaMm,
            yoriDeltaMm = lastAppliedNailLab.yoriDeltaMm,
            rightWarpDeltaMm = lastAppliedNailLab.rightWarpDeltaMm
        )
        syncPinsAndHighlights(lastAppliedNailLab)
        nativeSim.setAttackerOpen(false)
        nativeSim.setDenchuOpen(false)
        dataLamp.reset()
        if (::materials.isInitialized) {
            materials.applyMachineTheme(PachinkoMachineCatalog.byId(machineId).theme)
            bindMachineBoardTexture(machineId)
            attachMachineGimmick(machineId.themeIndex)
            attachMachinePushCap(machineId.themeIndex)
        }
        nativeSim.setMachineTheme(machineId.themeIndex)
        nativeSim.setBgmTheme(bgmThemeOverride)
        trayFeedSlideTimer = 0f
        resetKineticRecoilAndGimmicks()
        for (i in 0 until MAX_IMPACT_RINGS) {
            impactRings[i].active = false
            if (impactRingInScene[i] && ::scene.isInitialized) {
                scene.remove(impactRingEntities[i])
                impactRingInScene[i] = false
            }
        }
        spawnSparkBurst(0f, 0.27f, 0.03f, count = 24, speed = 0.85f)
    }

    fun triggerPracticeHotShowcase() {
        val trig = gameEngine.triggerPracticeHotShowcase()
        if (trig.sakiBareTriggered) {
            nativeSim.triggerSakiBareAudio()
            haptics.onSakiBareAlert()
        }
        if (trig.shutterSlammed) nativeSim.triggerShutterSlamAudio()
        if (trig.glassShattered) nativeSim.triggerGlassShatterAudio()
        spawnSparkBurst(0f, -0.064f, 0.145f, count = 20, speed = 0.95f)
    }

    fun resetGame() {
        // Codex P0-2: Reset Nail Lab offsets & macro camera cleanly so physical pins, AO collars & camera all sync to standard!
        lastAppliedNailLab = NailLabState()
        nailLabMacroOpen = false
        nailLabMacroGroup = NailLabGroup.INOCHI
        trayFeedSlideTimer = 0f
        resetKineticRecoilAndGimmicks()
        for (i in 0 until MAX_IMPACT_RINGS) {
            impactRings[i].active = false
            if (impactRingInScene[i] && ::scene.isInitialized) {
                scene.remove(impactRingEntities[i])
                impactRingInScene[i] = false
            }
        }
        nativeSim.reset()
        nativeSim.setNailLabOffsets(0f, 0f, 0f, 0f)
        nativeSim.setAttackerOpen(false)
        nativeSim.setDenchuOpen(false)
        gameEngine.reset()
        dataLamp.reset()
        syncPinsAndHighlights(lastAppliedNailLab)
    }

    fun setAudioMuted(muted: Boolean) {
        isAudioMuted = muted
    }

    /**
     * Immediate input-side normal-play right-shoot guard invoked by VZoneScreen when the player
     * aims right (power >= 0.84) while shooting during Digipachi normal play.
     */
    fun notifyRightShootInputInNormalPlay() {
        if (gameEngine.settings.machineId.isHanemono) return
        if (gameEngine.state.isRightShootPhase) return
        val warn = gameEngine.onRightShootDetectedInNormalPlay()
        if (warn.leftShootWarningTriggered) {
            if (!isAudioMuted) {
                nativeSim.triggerLeftShootWarningAudio()
            }
            haptics.onLeftShootWarning()
            uiThrottleAccum = 0.10f
        }
    }

    fun pressPushButton() {
        nativeSim.triggerPushSlamAudio()
        spawnSparkBurst(pushCapBase[0], pushCapBase[1], pushCapBase[2] + 0.022f, count = 16, speed = 0.80f)
        // Tactile physical button press thump on camera recoil engine
        camPunchVelZ += 0.34f
        camRecoilVelY -= 0.055f
        val trig = gameEngine.onPushButtonPressed()
        if (trig.pushMashProgress >= 0f) {
            nativeSim.triggerPushMashAudio(trig.pushMashProgress)
            if (trig.pushMashProgress > 0f) {
                haptics.onPushMashHit(trig.pushMashProgress)
            } else {
                haptics.onHesoEntry()
            }
        } else if (trig.blackoutTriggered) {
            nativeSim.triggerBlackoutPuchunAudio()
            haptics.onSakiBareAlert()
        } else if (trig.zenkaitenTriggered) {
            if (!isAudioMuted) {
                nativeSim.triggerZenkaitenFanfareAudio()
            }
            haptics.onZenkaitenFreeze()
            camPunchVelZ += 0.76f
            spawnSparkBurst(0f, 0.328f, 0.032f, count = 28, speed = 1.10f)
        } else if (trig.gimmickCrashed) {
            slowMoTimer = 0.45f
            nativeSim.triggerGimmickCrashAudio()
            nativeSim.triggerFeverFanfareAudio()
            haptics.onGimmickSlam()
            spawnSparkBurst(0f, 0.328f, 0.028f, count = 30, speed = 1.15f)
        } else {
            haptics.onHesoEntry()
        }
    }

    fun updateCustomSettings(custom: GameCustomSettings) {
        val machineChanged = gameEngine.settings.machineId != custom.machineId
        val specChanged = gameEngine.settings.specMode != custom.specMode
        nativeSim.setBgmMuted(!custom.bgmEnabled)
        if (machineChanged) {
            gameEngine.settings = custom
            selectMachine(custom.machineId)
        } else {
            // Strictly clear ALL practice reserves, active spins & RUSH whenever specMode switches!
            gameEngine.updateSettings(custom)
            if (specChanged) {
                nativeSim.setAttackerOpen(false)
                nativeSim.setDenchuOpen(false)
            }
            if (::materials.isInitialized) {
                materials.applyMachineTheme(custom.machine.theme)
            }
        }
    }

    fun applyNailLabState(lab: NailLabState) {
        lastAppliedNailLab = lab
        nailLabMacroOpen = lab.isOpen
        nailLabMacroGroup = lab.selectedGroup
        nativeSim.setNailLabOffsets(
            inochiDeltaMm = lab.inochiDeltaMm,
            michiDeltaMm = lab.michiDeltaMm,
            yoriDeltaMm = lab.yoriDeltaMm,
            rightWarpDeltaMm = lab.rightWarpDeltaMm
        )
        syncPinsAndHighlights(lab)
    }

    private fun spawnImpactRing(x: Float, y: Float, z: Float = 0.0112f, baseScale: Float = 1.0f, durationSec: Float = 0.082f) {
        val r = impactRings[impactRingCursor]
        impactRingCursor = (impactRingCursor + 1) % MAX_IMPACT_RINGS
        r.active = true
        r.x = x
        r.y = y
        r.z = z
        r.maxLife = durationSec
        r.life = durationSec
        r.baseScale = baseScale
    }

    private fun spawnSparkBurst(x: Float, y: Float, z: Float, count: Int, speed: Float) {
        repeat(count) {
            val s = sparks[sparkCursor]
            sparkCursor = (sparkCursor + 1) % MAX_SPARKS
            val ang = sparkRng.nextFloat() * (2f * PI.toFloat())
            val spd = speed * (0.45f + 0.85f * sparkRng.nextFloat())
            s.active = true
            s.x = x
            s.y = y
            s.z = z
            s.vx = cos(ang) * spd
            s.vy = sin(ang) * spd + 0.22f
            s.vz = 0.12f + 0.25f * sparkRng.nextFloat()
            s.maxLife = 0.22f + 0.24f * sparkRng.nextFloat()
            s.life = s.maxLife
            s.scale = 0.85f + 0.95f * sparkRng.nextFloat()
        }
    }

    private fun spawnSandDispenseBurst() {
        // Subtle metallic spark glint at the stainless dispenser spout lip
        repeat(10) { idx ->
            val s = sparks[sparkCursor]
            sparkCursor = (sparkCursor + 1) % MAX_SPARKS
            val spread = (idx / 9f) - 0.5f
            s.active = true
            s.x = -0.232f + (sparkRng.nextFloat() - 0.5f) * 0.008f
            s.y = -0.195f + (sparkRng.nextFloat() - 0.5f) * 0.006f
            s.z = 0.126f + (sparkRng.nextFloat() - 0.5f) * 0.006f
            s.vx = 0.24f + 0.30f * sparkRng.nextFloat()
            s.vy = 0.05f + 0.18f * sparkRng.nextFloat() + spread * 0.08f
            s.vz = -0.07f + 0.12f * sparkRng.nextFloat()
            s.maxLife = 0.22f + 0.18f * sparkRng.nextFloat()
            s.life = s.maxLife
            s.scale = 0.85f + 0.75f * sparkRng.nextFloat()
        }
        // Stagger 18 real 3D chrome steel balls pouring smoothly down the spout into the upper ball tray!
        for (i in 0 until MAX_DISPENSE_BALLS) {
            val db = dispenseBalls[i]
            db.active = true
            db.delay = i * 0.028f
            db.x = -0.236f + (sparkRng.nextFloat() - 0.5f) * 0.004f
            db.y = -0.193f + (sparkRng.nextFloat() - 0.5f) * 0.003f
            db.z = 0.124f + (sparkRng.nextFloat() - 0.5f) * 0.004f
            db.vx = 0.28f + 0.16f * sparkRng.nextFloat()
            db.vy = 0.01f + 0.05f * sparkRng.nextFloat()
            db.vz = -0.068f - 0.028f * sparkRng.nextFloat()
            db.age = 0f
            db.bounced = false
        }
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
            if (i < pinSocketAoEntities.size) {
                tm.setTransform(tm.getInstance(pinSocketAoEntities[i]), tempMat)
            }
            if (i < pinCastShadowEntities.size) {
                tm.setTransform(tm.getInstance(pinCastShadowEntities[i]), tempMat)
            }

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
        clearBoardLayoutEntities()

        for (entity in staticEntities) {
            scene.remove(entity)
            engine.destroyEntity(entity)
            em.destroy(entity)
        }
        staticEntities.clear()

        for (entity in digipachiOnlyEntities) {
            if (digipachiOnlyInScene) scene.remove(entity)
            engine.destroyEntity(entity)
            em.destroy(entity)
        }
        digipachiOnlyEntities.clear()
        digipachiOnlyInScene = false

        for (entity in hanemonoOnlyEntities) {
            if (hanemonoOnlyInScene) scene.remove(entity)
            engine.destroyEntity(entity)
            em.destroy(entity)
        }
        hanemonoOnlyEntities.clear()
        hanemonoOnlyInScene = false

        for (entity in hanemonoKruunEntities) {
            if (hanemonoKruunInScene) scene.remove(entity)
            engine.destroyEntity(entity)
            em.destroy(entity)
        }
        hanemonoKruunEntities.clear()
        hanemonoKruunInScene = false

        if (stageHighwayClassicEntity != 0) {
            if (stageHighwayClassicInScene) scene.remove(stageHighwayClassicEntity)
            engine.destroyEntity(stageHighwayClassicEntity)
            em.destroy(stageHighwayClassicEntity)
            stageHighwayClassicEntity = 0
            stageHighwayClassicInScene = false
        }
        if (stageHighwayOpenCenterEntity != 0) {
            if (stageHighwayOpenCenterInScene) scene.remove(stageHighwayOpenCenterEntity)
            engine.destroyEntity(stageHighwayOpenCenterEntity)
            em.destroy(stageHighwayOpenCenterEntity)
            stageHighwayOpenCenterEntity = 0
            stageHighwayOpenCenterInScene = false
        }
        hanemonoLeftWingEntity = 0
        hanemonoRightWingEntity = 0
        hanemonoLoaded = false
        denchuFlapEntity = 0
        attackerFlapEntity = 0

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

        for (i in ballShadowEntities.indices) {
            val e = ballShadowEntities[i]
            if (e != 0) {
                if (ballShadowInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                ballShadowEntities[i] = 0
                ballShadowInScene[i] = false
            }
            ballShadowMaterials[i]?.let {
                engine.destroyMaterialInstance(it)
                ballShadowMaterials[i] = null
            }
        }

        for (i in trayBallEntities.indices) {
            val e = trayBallEntities[i]
            if (e != 0) {
                if (trayBallInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                trayBallEntities[i] = 0
                trayBallInScene[i] = false
            }
        }

        for (i in dispenseBallEntities.indices) {
            val e = dispenseBallEntities[i]
            if (e != 0) {
                if (dispenseBallInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                dispenseBallEntities[i] = 0
                dispenseBallInScene[i] = false
            }
        }

        for (i in 0 until MAX_DOLUBAKO_BOXES) {
            val ce = dolubakoCrateEntities[i]
            val me = dolubakoMoundEntities[i]
            if (dolubakoInScene[i]) {
                if (ce != 0) scene.remove(ce)
                if (me != 0) scene.remove(me)
                dolubakoInScene[i] = false
            }
            if (ce != 0) {
                engine.destroyEntity(ce)
                em.destroy(ce)
                dolubakoCrateEntities[i] = 0
            }
            if (me != 0) {
                engine.destroyEntity(me)
                em.destroy(me)
                dolubakoMoundEntities[i] = 0
            }
        }

        for (i in trajectoryBeadEntities.indices) {
            val e = trajectoryBeadEntities[i]
            if (e != 0) {
                if (trajectoryBeadInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                trajectoryBeadEntities[i] = 0
                trajectoryBeadInScene[i] = false
            }
        }

        for (i in ballTrailEntities.indices) {
            val e = ballTrailEntities[i]
            if (e != 0) {
                if (ballTrailInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                ballTrailEntities[i] = 0
                ballTrailInScene[i] = false
            }
        }

        for (i in sparkEntities.indices) {
            val e = sparkEntities[i]
            if (e != 0) {
                if (sparkInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                sparkEntities[i] = 0
                sparkInScene[i] = false
            }
        }

        for (i in impactRingEntities.indices) {
            val e = impactRingEntities[i]
            if (e != 0) {
                if (impactRingInScene[i]) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                impactRingEntities[i] = 0
                impactRingInScene[i] = false
            }
        }

        if (shuttersInScene) {
            if (leftShutterEntity != 0) scene.remove(leftShutterEntity)
            if (rightShutterEntity != 0) scene.remove(rightShutterEntity)
            shuttersInScene = false
        }
        if (articulatedCrystalInScene) {
            if (articulatedCrystalLeftEntity != 0) scene.remove(articulatedCrystalLeftEntity)
            if (articulatedCrystalRightEntity != 0) scene.remove(articulatedCrystalRightEntity)
            articulatedCrystalInScene = false
        }
        if (sengokuBladesInScene) {
            if (sengokuBladeLeftEntity != 0) scene.remove(sengokuBladeLeftEntity)
            if (sengokuBladeRightEntity != 0) scene.remove(sengokuBladeRightEntity)
            sengokuBladesInScene = false
        }

        for (i in machineGimmickEntities.indices) {
            val e = machineGimmickEntities[i]
            if (e != 0) {
                if (i == activeGimmickIndex) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                machineGimmickEntities[i] = 0
            }
        }
        activeGimmickIndex = -1

        for (i in machinePushCapEntities.indices) {
            val e = machinePushCapEntities[i]
            if (e != 0) {
                if (i == activePushCapIndex) scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
                machinePushCapEntities[i] = 0
            }
        }
        activePushCapIndex = -1

        listOf(
            denchuFlapEntity, attackerFlapEntity,
            leftShutterEntity, rightShutterEntity,
            articulatedCrystalLeftEntity, articulatedCrystalRightEntity,
            sengokuBladeLeftEntity, sengokuBladeRightEntity,
            sideClawLeftEntity, sideClawRightEntity,
            rotatingHaloGearEntity, topPatoReflectorEntity,
            handleKnobEntity,
            sandBillEntity, sandIcCardEntity,
            keyLightEntity, frontRightFillLightEntity, architecturalRimLightEntity, pushTowerLightEntity,
            rightHighwayLightEntity, hesoLightEntity, impactLightEntity,
            patoSpotLightEntity, stageUnderGlowLightEntity
        ).forEach { e ->
            if (e != 0) {
                scene.remove(e)
                engine.destroyEntity(e)
                em.destroy(e)
            }
        }
        sandBillEntity = 0
        sandIcCardEntity = 0

        meshes.forEach { it.destroy(engine) }
        meshes.clear()

        if (::lcdRenderer.isInitialized) lcdRenderer.destroy()
        materials.destroy()
        for (i in boardTextures.indices) {
            boardTextures[i]?.let { engine.destroyTexture(it) }
            boardTextures[i] = null
        }
        boardTextureLru.clear()
        envHandle.destroy(engine)
        engine.destroyColorGrading(colorGrading)

        engine.destroyCameraComponent(cameraEntity)
        em.destroy(cameraEntity)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }

    private fun resetKineticRecoilAndGimmicks() {
        camRecoilX = 0f; camRecoilVelX = 0f
        camRecoilY = 0f; camRecoilVelY = 0f
        camPunchZ = 0f; camPunchVelZ = 0f
        camRollDeg = 0f; camRollVelDeg = 0f
        camShudderEnergy = 0f
        prevSakiBareFlash = 0f
        prevChanceUpFlash = 0f
        gimmickPeakSlamFired = false
        prevPushMashGauge = 0f
        prevBonusDisplayBalls = 0
        prevSpinPhase = com.vzone.pachinko.game.SpinPhase.IDLE
        smoothClawEngage = 0f
        clawRecoilOffset = 0f
        clawRecoilVel = 0f
        clawSlamFired = false
        bonusUpgradeClawPulse = 0f
        smoothHaloSurgeZ = 0f
        smoothHaloScale = 1f
        smoothHaloEnergy = 0f
        patoSpinSpeedDeg = 0f
        smoothBlackoutDim = 0f
    }

    private fun updateKineticRecoilImpulses(dt: Float, loopState: GameLoopState) {
        val phase = loopState.phase

        // 0. Entering BLACKOUT_FREEZE (プチュン): instantly silence recoil shudder for stark darkness contrast!
        if (phase == com.vzone.pachinko.game.SpinPhase.BLACKOUT_FREEZE &&
            prevSpinPhase != com.vzone.pachinko.game.SpinPhase.BLACKOUT_FREEZE
        ) {
            camShudderEnergy = 0f
            camRecoilVelX *= 0.15f
            camRecoilVelY *= 0.15f
            camPunchVelZ *= 0.15f
            camRollVelDeg *= 0.15f
        }

        // 1. Saki-Bare flash rising edge -> sharp vertical recoil + quick Z-zoom punch + crisp micro-roll!
        if (loopState.sakiBareFlash > prevSakiBareFlash + 0.16f) {
            recoilToggleSign = -recoilToggleSign
            camRecoilVelY -= 0.165f
            camRecoilVelX += 0.045f * recoilToggleSign
            camPunchVelZ += 0.92f
            camRollVelDeg += 17.5f * recoilToggleSign
            camShudderEnergy = maxOf(camShudderEnergy, 0.85f)
        }

        // 2. Gimmick drop peak -> heavy mechanical downward cabinet slam + massive Z-zoom punch + damped shudder!
        if (loopState.gimmickDropProgress >= 0.80f && !gimmickPeakSlamFired) {
            gimmickPeakSlamFired = true
            recoilToggleSign = -recoilToggleSign
            camRecoilVelY -= 0.275f
            camRecoilVelX += 0.060f * recoilToggleSign
            camPunchVelZ += 1.42f
            camRollVelDeg += 23.0f * recoilToggleSign
            camShudderEnergy = 1.0f
            spawnSparkBurst(0f, 0.335f, 0.056f, count = 28, speed = 1.18f)
        } else if (loopState.gimmickDropProgress < 0.25f) {
            gimmickPeakSlamFired = false
        }

        // 3. PUSH mash gauge increments -> crisp tactile alternating screen jolt!
        if (loopState.pushMashGauge > prevPushMashGauge + 0.02f) {
            recoilToggleSign = -recoilToggleSign
            val jolt = 0.55f + 0.65f * loopState.pushMashGauge.coerceIn(0f, 1f)
            camRecoilVelY -= 0.095f * jolt
            camRecoilVelX += 0.032f * jolt * recoilToggleSign
            camPunchVelZ += 0.48f * jolt
            camRollVelDeg += 11.5f * jolt * recoilToggleSign
            camShudderEnergy = maxOf(camShudderEnergy, 0.42f * jolt)
        }

        // 4. BONUS_UPGRADE super-upgrade steps (1500 -> 3000 -> 6000 -> 12000) -> escalating Z-zoom punch + golden shock!
        if (loopState.bonusDisplayBalls > prevBonusDisplayBalls && prevBonusDisplayBalls > 0) {
            recoilToggleSign = -recoilToggleSign
            val tierScale = when {
                loopState.bonusDisplayBalls >= 12000 -> 1.32f
                loopState.bonusDisplayBalls >= 6000 -> 1.10f
                loopState.bonusDisplayBalls >= 3000 -> 0.88f
                else -> 0.68f
            }
            camRecoilVelY -= 0.190f * tierScale
            camRecoilVelX += 0.050f * tierScale * recoilToggleSign
            camPunchVelZ += 1.12f * tierScale
            camRollVelDeg += 16.5f * tierScale * recoilToggleSign
            camShudderEnergy = maxOf(camShudderEnergy, (0.78f * tierScale).coerceAtMost(1.0f))
            bonusUpgradeClawPulse = 1.0f
            clawSlamFired = false
        }
        if (bonusUpgradeClawPulse > 0f) {
            bonusUpgradeClawPulse *= kotlin.math.exp(-dt * 4.2f)
            if (bonusUpgradeClawPulse < 0.01f) bonusUpgradeClawPulse = 0f
        }

        prevSakiBareFlash = loopState.sakiBareFlash
        prevPushMashGauge = loopState.pushMashGauge
        prevBonusDisplayBalls = loopState.bonusDisplayBalls
        prevSpinPhase = phase

        // Integrate 2nd-order critically/lightly damped springs (sub-stepped at <= 25 ms for rock-solid stability!)
        val stepDt = dt.coerceIn(0.001f, 0.025f)
        val kPos = 195f
        val cPos = 20.5f
        val kRoll = 215f
        val cRoll = 22.0f

        camRecoilVelX += (-kPos * camRecoilX - cPos * camRecoilVelX) * stepDt
        camRecoilX = (camRecoilX + camRecoilVelX * stepDt).coerceIn(-0.018f, 0.018f)

        camRecoilVelY += (-kPos * camRecoilY - cPos * camRecoilVelY) * stepDt
        camRecoilY = (camRecoilY + camRecoilVelY * stepDt).coerceIn(-0.022f, 0.018f)

        camPunchVelZ += (-kPos * camPunchZ - cPos * camPunchVelZ) * stepDt
        camPunchZ = (camPunchZ + camPunchVelZ * stepDt).coerceIn(-0.035f, 0.155f)

        camRollVelDeg += (-kRoll * camRollDeg - cRoll * camRollVelDeg) * stepDt
        camRollDeg = (camRollDeg + camRollVelDeg * stepDt).coerceIn(-2.6f, 2.6f)

        camShudderEnergy *= kotlin.math.exp(-stepDt * 9.5f)
        if (camShudderEnergy < 0.002f) camShudderEnergy = 0f

        // Snap microscopic residual noise to exact zero so normal idle camera is 100% motionless & nausea-free!
        if (kotlin.math.abs(camRecoilX) < 1e-5f && kotlin.math.abs(camRecoilVelX) < 1e-4f) {
            camRecoilX = 0f; camRecoilVelX = 0f
        }
        if (kotlin.math.abs(camRecoilY) < 1e-5f && kotlin.math.abs(camRecoilVelY) < 1e-4f) {
            camRecoilY = 0f; camRecoilVelY = 0f
        }
        if (kotlin.math.abs(camPunchZ) < 1e-5f && kotlin.math.abs(camPunchVelZ) < 1e-4f) {
            camPunchZ = 0f; camPunchVelZ = 0f
        }
        if (kotlin.math.abs(camRollDeg) < 1e-3f && kotlin.math.abs(camRollVelDeg) < 1e-2f) {
            camRollDeg = 0f; camRollVelDeg = 0f
        }
    }

    private fun applyCameraTransform(dt: Float, shakeAmp: Double, climaxPunch: Float = 0f) {
        val aspect = viewportWidth.toDouble() / viewportHeight.coerceAtLeast(1).toDouble()
        val fovDeg = 38.0
        val halfTanV = tan(Math.toRadians(fovDeg * 0.5))

        val desiredYaw: Float
        val desiredPitch: Float
        val desiredTx: Float
        val desiredTy: Float
        val desiredTz: Float
        val desiredDist: Float

        if (nailLabMacroOpen) {
            // Dramatic 28-degree oblique 3D macro inspection locked onto the active Nail Lab group!
            val macroDistScale = (0.45 / aspect.coerceAtLeast(0.40)).coerceIn(0.88, 1.15).toFloat()
            when (nailLabMacroGroup) {
                NailLabGroup.INOCHI -> {
                    desiredYaw = -22f + userOrbitYawDeg + gyroYawDeg * 0.4f
                    desiredPitch = 16f + userOrbitPitchDeg + gyroPitchDeg * 0.4f
                    desiredTx = 0.0f
                    desiredTy = 0.146f
                    desiredTz = 0.008f
                    desiredDist = 0.34f * macroDistScale
                }
                NailLabGroup.MICHI -> {
                    desiredYaw = -20f + userOrbitYawDeg + gyroYawDeg * 0.4f
                    desiredPitch = 15f + userOrbitPitchDeg + gyroPitchDeg * 0.4f
                    desiredTx = -0.078f
                    desiredTy = 0.168f
                    desiredTz = 0.008f
                    desiredDist = 0.39f * macroDistScale
                }
                NailLabGroup.YORI -> {
                    desiredYaw = -20f + userOrbitYawDeg + gyroYawDeg * 0.4f
                    desiredPitch = 15f + userOrbitPitchDeg + gyroPitchDeg * 0.4f
                    desiredTx = -0.128f
                    desiredTy = 0.242f
                    desiredTz = 0.008f
                    desiredDist = 0.38f * macroDistScale
                }
                NailLabGroup.RIGHT_WARP -> {
                    desiredYaw = 20f + userOrbitYawDeg + gyroYawDeg * 0.4f
                    desiredPitch = 15f + userOrbitPitchDeg + gyroPitchDeg * 0.4f
                    desiredTx = 0.136f
                    desiredTy = 0.312f
                    desiredTz = 0.008f
                    desiredDist = 0.42f * macroDistScale
                }
            }
        } else if (kruunCameraHoldTimer > 0f && !sandSheetOpen && isHanemonoBoardMode(currentBoardMode) && cameraMode == CameraViewMode.PARLOR_3D) {
            // Dramatic auto-zoom suspense camera framing BOTH open 64-deg crimson wings + full 3-Hole Kruun!
            val kruunScale = (0.45 / aspect.coerceAtLeast(0.40)).coerceIn(0.90, 1.15).toFloat()
            desiredYaw = -6f + userOrbitYawDeg + gyroYawDeg * 0.5f
            desiredPitch = 10f + userOrbitPitchDeg + gyroPitchDeg * 0.5f
            desiredTx = 0.0f
            desiredTy = 0.272f
            desiredTz = 0.012f
            desiredDist = 0.82f * kruunScale
        } else when (cameraMode) {
            CameraViewMode.PARLOR_3D -> {
                // Clean clearance below overhead DataLampBar (full Kabuto/crest breathing room) down to Torque Handle Deck!
                // When Sand drawer opens, gently glide left & pull back 8% so the 3D Sand unit & bill/IC card slide into view!
                val distW = 0.264 / (aspect * halfTanV)
                val distH = 0.520 / halfTanV
                if (sandSheetOpen) {
                    desiredYaw = 8.5f + userOrbitYawDeg + gyroYawDeg
                    desiredPitch = 6.0f + userOrbitPitchDeg + gyroPitchDeg
                    desiredTx = -0.088f
                    desiredTy = 0.056f
                    desiredTz = 0.036f
                    desiredDist = (maxOf(distW, distH) * 1.08 * (1.0 - climaxPunch * 0.055)).toFloat()
                } else {
                    desiredYaw = -1.8f + userOrbitYawDeg + gyroYawDeg
                    desiredPitch = 6.0f + userOrbitPitchDeg + gyroPitchDeg
                    desiredTx = 0.0f
                    desiredTy = 0.056f
                    desiredTz = 0.036f
                    desiredDist = (maxOf(distW, distH) * (1.0 - climaxPunch * 0.055)).toFloat()
                }
            }
            CameraViewMode.PLAYFIELD_ZOOM -> {
                desiredYaw = -1.5f + userOrbitYawDeg + gyroYawDeg * 0.6f
                desiredPitch = 5.0f + userOrbitPitchDeg + gyroPitchDeg * 0.6f
                desiredTx = 0.0f
                desiredTy = 0.265f
                desiredTz = 0.014f
                val distW = 0.228 / (aspect * halfTanV)
                val distH = 0.280 / halfTanV
                desiredDist = (maxOf(distW, distH) * (1.0 - climaxPunch * 0.05)).toFloat()
            }
            CameraViewMode.RIGHT_HIGHWAY -> {
                desiredYaw = -20f + userOrbitYawDeg + gyroYawDeg * 0.5f
                desiredPitch = 6.5f + userOrbitPitchDeg + gyroPitchDeg * 0.5f
                desiredTx = 0.105f
                desiredTy = 0.235f
                desiredTz = 0.015f
                val distW = 0.145 / (aspect * halfTanV)
                val distH = 0.235 / halfTanV
                desiredDist = maxOf(distW, distH).toFloat()
            }
            CameraViewMode.SIDE_3D -> {
                desiredYaw = -26f + userOrbitYawDeg + gyroYawDeg
                desiredPitch = 9.5f + userOrbitPitchDeg + gyroPitchDeg
                desiredTx = -0.030f
                desiredTy = 0.035f
                desiredTz = 0.042f
                val distW = 0.340 / (aspect * halfTanV)
                val distH = 0.480 / halfTanV
                desiredDist = maxOf(distW, distH).toFloat()
            }
            CameraViewMode.SAND_3D -> {
                desiredYaw = 18f + userOrbitYawDeg + gyroYawDeg * 0.6f
                desiredPitch = 7.5f + userOrbitPitchDeg + gyroPitchDeg * 0.6f
                desiredTx = -0.248f
                desiredTy = -0.025f
                desiredTz = 0.068f
                val distW = 0.215 / (aspect * halfTanV)
                val distH = 0.430 / halfTanV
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

        // Combine spring-damped multi-axis cabinet recoil + decaying high-frequency impact shudder + loop shake
        val macroDamp = if (nailLabMacroOpen) 0.15 else 1.0
        val effectiveDist = (smoothDist - camPunchZ * macroDamp.toFloat()).coerceAtLeast(0.24f)
        val shudderAmp = (camShudderEnergy * 0.0068) * macroDamp
        val totalShake = shakeAmp * macroDamp + shudderAmp
        val sx = (if (totalShake > 0.0001) sin(elapsedSec * 94.0) * totalShake else 0.0) + camRecoilX * macroDamp
        val sy = (if (totalShake > 0.0001) cos(elapsedSec * 122.0) * totalShake * 0.85 else 0.0) + camRecoilY * macroDamp

        val eyeX = smoothTargetX + effectiveDist * cos(pitchRad) * sin(yawRad) + sx
        val eyeY = smoothTargetY + effectiveDist * sin(pitchRad) + sy
        val eyeZ = smoothTargetZ + effectiveDist * cos(pitchRad) * cos(yawRad)

        val rollRad = Math.toRadians((camRollDeg * macroDamp).coerceIn(-2.6, 2.6))
        val upX = sin(rollRad)
        val upY = cos(rollRad)

        camera.lookAt(
            eyeX, eyeY, eyeZ,
            smoothTargetX + sx * 0.55, smoothTargetY + sy * 0.55, smoothTargetZ.toDouble(),
            upX, upY, 0.0
        )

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
        projectWorldToNorm(attackerPivot[0], attackerPivot[1] + 0.012f, 0.022f)?.let { (nx, ny, _) ->
            projectedAttackerX = nx
            projectedAttackerY = ny
        }
        // Direct-tap screen projections for the physical Left 3D Smart Sand Unit (Bill/IC/Lend/Call)!
        projectWorldToNorm(-0.312f, 0.170f, 0.088f).also { p ->
            if (p != null) {
                projectedSandBillX = p.first; projectedSandBillY = p.second; projectedSandBillVisible = p.third
            } else {
                projectedSandBillVisible = false
            }
        }
        projectWorldToNorm(-0.312f, 0.044f, 0.088f).also { p ->
            if (p != null) {
                projectedSandCardX = p.first; projectedSandCardY = p.second; projectedSandCardVisible = p.third
            } else {
                projectedSandCardVisible = false
            }
        }
        projectWorldToNorm(-0.312f, -0.044f, 0.088f).also { p ->
            if (p != null) {
                projectedSandLendX = p.first; projectedSandLendY = p.second; projectedSandLendVisible = p.third
            } else {
                projectedSandLendVisible = false
            }
        }
        projectWorldToNorm(-0.312f, 0.412f, 0.084f).also { p ->
            if (p != null) {
                projectedSandCallX = p.first; projectedSandCallY = p.second; projectedSandCallVisible = p.third
            } else {
                projectedSandCallVisible = false
            }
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

        // 1. Primary Warm-Neutral Overhead Parlor Studio Key Light with 2048px Contact-Hardening DPCF Soft Shadows
        keyLightEntity = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.975f, 0.945f)
            .intensity(102_000f)
            .direction(-0.24f, -0.52f, -0.82f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 2048
                    shadowCascades = 1
                    constantBias = 0.00035f
                    normalBias = 0.35f
                    polygonOffsetConstant = 0.5f
                    polygonOffsetSlope = 1.5f
                    shadowBulbRadius = 0.016f
                    screenSpaceContactShadows = true
                    stepCount = 8
                    maxShadowDistance = 0.055f
                }
            )
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        // 2. Cool-Silver Architectural Parlor Aisle Rim/Fill Light (sculpts right-side cabinet bevels, nails & balls)
        frontRightFillLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.86f, 0.93f, 1.0f)
            .intensity(165f)
            .position(0.52f, 0.16f, 0.54f)
            .falloff(2.0f)
            .build(engine, frontRightFillLightEntity)
        scene.addEntity(frontRightFillLightEntity)

        // 3. Warm-Champagne Upper-Left Architectural Canopy Rim Light (true 3-point Cycles edge separation!)
        architecturalRimLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.94f, 0.86f)
            .intensity(95f)
            .position(-0.46f, 0.56f, 0.24f)
            .falloff(1.65f)
            .build(engine, architecturalRimLightEntity)
        scene.addEntity(architecturalRimLightEntity)

        pushTowerLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.75f, 0.86f, 1.0f)
            .intensity(24f)
            .position(0.0f, -0.064f, 0.145f)
            .falloff(0.42f)
            .build(engine, pushTowerLightEntity)
        scene.addEntity(pushTowerLightEntity)

        rightHighwayLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.82f, 0.44f)
            .intensity(28f)
            .position(0.148f, 0.235f, 0.055f)
            .falloff(0.32f)
            .build(engine, rightHighwayLightEntity)
        scene.addEntity(rightHighwayLightEntity)

        hesoLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.22f, 0.40f)
            .intensity(16f)
            .position(0.0f, 0.132f, 0.026f)
            .falloff(0.18f)
            .build(engine, hesoLightEntity)
        scene.addEntity(hesoLightEntity)

        impactLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(1.0f, 0.95f, 0.80f)
            .intensity(0f)
            .position(0.0f, 0.27f, 0.015f)
            .falloff(0.085f)
            .build(engine, impactLightEntity)
        scene.addEntity(impactLightEntity)

        // 8. Upper-Right Shoulder Pato-Light Sweeping Dynamic Spotlight Beam (orbits across the upper cabinet at 720 deg/s!)
        patoSpotLightEntity = em.create()
        LightManager.Builder(LightManager.Type.FOCUSED_SPOT)
            .color(1.0f, 0.12f, 0.08f)
            .intensity(0f)
            .position(PATO_ANCHOR_X, PATO_ANCHOR_Y + 0.012f, PATO_ANCHOR_Z + 0.028f)
            .direction(-0.32f, -0.52f, -0.44f)
            .spotLightCone(0.28f, 0.78f)
            .falloff(1.20f)
            .build(engine, patoSpotLightEntity)
        scene.addEntity(patoSpotLightEntity)

        // 9. Under-Lit Stage Apron & Side-Pillar Parlor Backlight (cyan -> magenta -> gold/rainbow surge!)
        stageUnderGlowLightEntity = em.create()
        LightManager.Builder(LightManager.Type.POINT)
            .color(0.20f, 0.86f, 1.0f)
            .intensity(14f)
            .position(0.0f, 0.205f, 0.028f)
            .falloff(0.36f)
            .build(engine, stageUnderGlowLightEntity)
        scene.addEntity(stageUnderGlowLightEntity)
    }

    private fun buildStaticScene() {
        // 0. Tokyo Parlor Island Side Dividers & Overhead Beam flanking the cabinet!
        //    Tucked back 12 mm so the legacy left stanchion fin stays strictly behind the new 3D Sand bill/IC cavities
        //    while sealing the right stanchion reveal, rear baffle, and overhead canopy soffit seamlessly.
        val islandMesh = registerMesh(GraphicaCabinetMeshes.buildParlorIslandFrameMesh(engine))
        val islandEntity = addStaticRenderable(islandMesh, materials.parlorIslandFrame, castShadows = true, receiveShadows = true)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0f, 0f, -0.012f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(islandEntity), tempMat)

        // 0b. Full Surrounding Tokyo Parlor World & Physical Left Smart Sand Unit (台間サンド)
        val walnutCounterMesh = registerMesh(GraphicaCabinetMeshes.buildParlorWalnutCounterMesh(engine))
        addStaticRenderable(walnutCounterMesh, materials.parlorWalnutCounter, castShadows = true, receiveShadows = true)

        val beverageCanMesh = registerMesh(GraphicaCabinetMeshes.buildParlorBeverageCanMesh(engine))
        addStaticRenderable(beverageCanMesh, materials.parlorBeverageCan, castShadows = true, receiveShadows = true)

        val neighborCabinetsMesh = registerMesh(GraphicaCabinetMeshes.buildParlorNeighborCabinetsMesh(engine))
        addStaticRenderable(neighborCabinetsMesh, materials.parlorNeighborCabinet, castShadows = true, receiveShadows = true)

        val neighborLedsMesh = registerMesh(GraphicaCabinetMeshes.buildParlorNeighborLedsMesh(engine))
        addStaticRenderable(neighborLedsMesh, materials.parlorNeighborLed, castShadows = false, receiveShadows = false)

        // 0c. Deep Tokyo Parlor Hall Ceiling Louvers, Physical 3D Overhead Seat Data Lamp & Flashing Call Dome!
        val hallDepthMesh = registerMesh(GraphicaCabinetMeshes.buildParlorHallDepthMesh(engine))
        addStaticRenderable(hallDepthMesh, materials.parlorNeighborCabinet, castShadows = true, receiveShadows = true)

        val hallDepthLedMesh = registerMesh(GraphicaCabinetMeshes.buildParlorHallDepthLedMesh(engine))
        addStaticRenderable(hallDepthLedMesh, materials.parlorNeighborLed, castShadows = false, receiveShadows = false)

        val overheadCallDomeMesh = registerMesh(GraphicaCabinetMeshes.buildParlorOverheadCallDomeMesh(engine))
        addStaticRenderable(overheadCallDomeMesh, materials.parlorCallBeacon, castShadows = false, receiveShadows = false)

        val acrylicPartitionsMesh = registerMesh(GraphicaCabinetMeshes.buildParlorAcrylicPartitionsMesh(engine))
        addTransparentRenderable(acrylicPartitionsMesh, materials.parlorAcrylicPartition, priority = 6)

        val sandBodyMesh = registerMesh(GraphicaCabinetMeshes.buildParlorSandBodyMesh(engine))
        addStaticRenderable(sandBodyMesh, materials.parlorSandChassis, castShadows = true, receiveShadows = true)

        val sandChromeMesh = registerMesh(GraphicaCabinetMeshes.buildParlorSandChromeMesh(engine))
        addStaticRenderable(sandChromeMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        val sandLedMesh = registerMesh(GraphicaCabinetMeshes.buildParlorSandLedMesh(engine))
        addStaticRenderable(sandLedMesh, materials.parlorSandLed, castShadows = false, receiveShadows = false)

        val animatedBillMesh = registerMesh(GraphicaCabinetMeshes.buildParlorAnimatedBillMesh(engine))
        sandBillEntity = createDynamicRenderable(animatedBillMesh, materials.parlorBanknote)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0f, 0f, -5f)
        Matrix.scaleM(tempMat, 0, 0.0001f, 0.0001f, 0.0001f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(sandBillEntity), tempMat)

        val animatedIcCardMesh = registerMesh(GraphicaCabinetMeshes.buildParlorAnimatedIcCardMesh(engine))
        sandIcCardEntity = createDynamicRenderable(animatedIcCardMesh, materials.parlorIcCard)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, -0.312f, 0.044f, 0.064f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(sandIcCardEntity), tempMat)

        // 1. Sparkling Ornate Playfield Backplate + Digipachi Recessed Center LCD (hidden on Hanemono!)
        val boardMesh = registerMesh(ProceduralMeshes.buildBoardPlateMesh(engine))
        addStaticRenderable(boardMesh, materials.boardPlate, castShadows = false, receiveShadows = true)

        val centerLcdMesh = registerMesh(ProceduralMeshes.buildCenterLcdMesh(engine))
        val lcdEntity = createUnattachedRenderable(centerLcdMesh, materials.lcdScreen, castShadows = false, receiveShadows = false)
        digipachiOnlyEntities.add(lcdEntity)

        // 2. FULL-BODY 96-SEGMENT CNC-SMOOTH 208 mm 3D VZONE CABINET!
        val chassisMesh = registerMesh(GraphicaCabinetMeshes.buildCabinetChassisMesh(engine))
        addStaticRenderable(chassisMesh, materials.cabinetChassisObsidian, castShadows = true, receiveShadows = true)

        val hingesMesh = registerMesh(GraphicaCabinetMeshes.buildChromeHingesAndHardwareMesh(engine))
        addStaticRenderable(hingesMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        val whiteArmorMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaWhiteArmorMesh(engine))
        addStaticRenderable(whiteArmorMesh, materials.graphicaPearlWhite, castShadows = true, receiveShadows = true)

        val blackArmorMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaBlackArmorMesh(engine))
        addStaticRenderable(blackArmorMesh, materials.graphicaMatteBlack, castShadows = true, receiveShadows = true)

        // Cycle 12: CNC Mirror-Chrome Mid-Console Wing Accent Rails, 3-Button Pod Bezel & Center Diamond Collar!
        val midDeckChromeMesh = registerMesh(GraphicaCabinetMeshes.buildMidDeckChromeAccentMesh(engine))
        addStaticRenderable(midDeckChromeMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        // Codex P1-4: Permanent non-emissive matte jet-black housing & 18 divider ribs around the 20 prism LED blocks!
        val ledHousingMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaLedHousingMesh(engine))
        addStaticRenderable(ledHousingMesh, materials.cabinetChassisObsidian, castShadows = true, receiveShadows = true)

        val upperFrameMesh = registerMesh(GraphicaCabinetMeshes.buildUpperOrnateFrameMesh(engine))
        addStaticRenderable(upperFrameMesh, materials.graphicaUpperGold, castShadows = true, receiveShadows = true)

        val ledWingsMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaLedWingsMesh(engine))
        addStaticRenderable(ledWingsMesh, materials.ledStrips, castShadows = false, receiveShadows = false)

        // 12 Sculpted 3D Multi-Faceted Diamond Crystal Side-Frame Jewels (dedicated Swarovski-cut material, zero SP white-clip!)
        val sideFrameCrystalsMesh = registerMesh(GraphicaCabinetMeshes.buildSideFrameCrystalGemsMesh(engine))
        addStaticRenderable(sideFrameCrystalsMesh, materials.crystalSideJewel, castShadows = false, receiveShadows = false)

        val handleBaseMesh = registerMesh(GraphicaCabinetMeshes.buildGraphicaHandleBaseMesh(engine))
        addStaticRenderable(handleBaseMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        // 2b. REAL 3D PHYSICAL UPPER BALL TRAY (上皿) + RECESSED V-GROOVE BALL TRACK AO + SMOKED GUARD + LOWER TRAY!
        val upperTrayMesh = registerMesh(GraphicaCabinetMeshes.buildUpperBallTrayMesh(engine))
        addStaticRenderable(upperTrayMesh, materials.upperBallTrayMetal, castShadows = true, receiveShadows = true)

        val upperTrayTrackAoMesh = registerMesh(GraphicaCabinetMeshes.buildUpperTrayBallTrackAoMesh(engine))
        addStaticRenderable(upperTrayTrackAoMesh, materials.cabinetChassisObsidian, castShadows = false, receiveShadows = true)

        val upperTrayGuardMesh = registerMesh(GraphicaCabinetMeshes.buildUpperTrayClearGuardMesh(engine))
        addTransparentRenderable(upperTrayGuardMesh, materials.upperTrayClearGuard, priority = 6)

        val lowerTrayFasciaMesh = registerMesh(GraphicaCabinetMeshes.buildLowerBallTrayAndFasciaMesh(engine))
        addStaticRenderable(lowerTrayFasciaMesh, materials.cabinetChassisObsidian, castShadows = true, receiveShadows = true)

        // Cycle 11: Mirror-Chrome Lower Ball Tray Lip Rail, Twin Chamfered Speaker Bezel Frames & 4 CNC Corner Rivets!
        val lowerDeckChromeTrimMesh = registerMesh(GraphicaCabinetMeshes.buildLowerDeckChromeTrimMesh(engine))
        addStaticRenderable(lowerDeckChromeTrimMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)

        // Cycle 12: Contoured Matte-Obsidian Lower Ball Tray Well Liner, 9 Vertical Diffuser Ribs & Dispenser Hood!
        val lowerTrayWellDetailMesh = registerMesh(GraphicaCabinetMeshes.buildLowerTrayWellDetailMesh(engine))
        addStaticRenderable(lowerTrayWellDetailMesh, materials.cabinetChassisObsidian, castShadows = true, receiveShadows = true)

        // 3. HERO 3D CRYSTAL PUSH / SAKI-BARE TOWER
        val pushCoreMesh = registerMesh(GraphicaCabinetMeshes.buildCrystalPushCoreLedMesh(engine))
        addStaticRenderable(pushCoreMesh, materials.crystalPushCoreLed, castShadows = false, receiveShadows = false)

        val pushHousingMesh = registerMesh(GraphicaCabinetMeshes.buildCrystalPushHousingMesh(engine))
        addTransparentRenderable(pushHousingMesh, materials.crystalPushHousing, priority = 6)

        // 4. DIGIPACHI-ONLY 3D STAGE, RIGHT-SHOOTING HIGHWAY, THROUGH-GATE ARCH & STAR V-LAMP
        val stageHighwayClassicMesh = registerMesh(
            GraphicaCabinetMeshes.buildStageAndRightHighwayMesh(engine, includeCenterStage = true)
        )
        stageHighwayClassicEntity = createUnattachedRenderable(stageHighwayClassicMesh, materials.graphicaUpperGold)

        val stageHighwayOpenCenterMesh = registerMesh(
            GraphicaCabinetMeshes.buildStageAndRightHighwayMesh(engine, includeCenterStage = false)
        )
        stageHighwayOpenCenterEntity = createUnattachedRenderable(stageHighwayOpenCenterMesh, materials.graphicaUpperGold)

        val throughArchMesh = registerMesh(GraphicaCabinetMeshes.buildThroughGateArchMesh(engine))
        digipachiOnlyEntities.add(createUnattachedRenderable(throughArchMesh, materials.throughGateNeon, castShadows = false, receiveShadows = false))

        val starVLampMesh = registerMesh(GraphicaCabinetMeshes.buildStarVLampMesh(engine))
        val starEntity = createUnattachedRenderable(starVLampMesh, materials.starVLamp, castShadows = false, receiveShadows = false)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0.006f, 0.082f, 0f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(starEntity), tempMat)
        digipachiOnlyEntities.add(starEntity)

        // 3D Sculpted Metallic START Medallion Bezel hugging the 88x27 mm printed plaque at (0.0, 0.100)
        val startBezelMesh = registerMesh(ProceduralMeshes.buildStartMedallionBezelMesh(engine))
        val startBezelEntity = createUnattachedRenderable(startBezelMesh, materials.graphicaUpperGold)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0.0f, 0.100f, 0f)
        Matrix.scaleM(tempMat, 0, 1.10f, 1.04f, 1.0f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(startBezelEntity), tempMat)
        digipachiOnlyEntities.add(startBezelEntity)

        // Real 3D 16-Facet Brilliant-Cut Gemstone Jewels seated inside START left & right shoulders (x = ±31.58 mm!)
        val startJewelMesh = registerMesh(ProceduralMeshes.buildFacetedJewelMesh(engine))
        for (dir in floatArrayOf(-1f, 1f)) {
            val jewelEntity = createUnattachedRenderable(startJewelMesh, materials.crystalSideJewel)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, dir * 0.03158f, 0.100f, 0.0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(jewelEntity), tempMat)
            digipachiOnlyEntities.add(jewelEntity)
        }

        // CNC Recessed Anodized Heso Mounting Flange Backplate with 4 circular counterbore bosses at (±21.2, 141/121 mm)!
        val hesoFlangeMesh = registerMesh(ProceduralMeshes.buildHesoFlangePlateMesh(engine))
        val hesoFlangeEntity = createUnattachedRenderable(hesoFlangeMesh, materials.cabinetChassisObsidian)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0.0f, 0.131f, 0.0f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(hesoFlangeEntity), tempMat)
        digipachiOnlyEntities.add(hesoFlangeEntity)

        // Cycle 11/13: Recessed Curved Optical IR Sensor Lens Dome with dedicated laser-pulse material inside Heso bore!
        val hesoLensMesh = registerMesh(ProceduralMeshes.buildHesoOpticalLensMesh(engine))
        val hesoLensEntity = createUnattachedRenderable(hesoLensMesh, materials.hesoOpticalLens, castShadows = false, receiveShadows = false)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, 0.0f, 0.132f, 0.0f)
        engine.transformManager.setTransform(engine.transformManager.getInstance(hesoLensEntity), tempMat)
        digipachiOnlyEntities.add(hesoLensEntity)

        // 4 Precision CNC Mirror-Steel Micro-Screws bolted flush inside the 4 counterbore bosses at 28-deg macro!
        val microScrewMesh = registerMesh(ProceduralMeshes.buildMicroScrewMesh(engine))
        val hesoScrewCoords = arrayOf(
            -0.0212f to 0.141f,
            0.0212f to 0.141f,
            -0.0212f to 0.121f,
            0.0212f to 0.121f
        )
        for ((sx, sy) in hesoScrewCoords) {
            val screwEntity = createUnattachedRenderable(microScrewMesh, materials.graphicaChromeHardware)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, sx, sy, 0.0f)
            engine.transformManager.setTransform(engine.transformManager.getInstance(screwEntity), tempMat)
            digipachiOnlyEntities.add(screwEntity)
        }

        // 5. Shared Pin & Pocket Cup Meshes (instantiated dynamically per board mode in ensureBoardMode!)
        pinMesh = registerMesh(ProceduralMeshes.buildBrassPinMesh(engine))
        pinSocketAoMesh = registerMesh(ProceduralMeshes.buildPinSocketAoMesh(engine))
        pinCastShadowMesh = registerMesh(ProceduralMeshes.buildPinCastShadowMesh(engine))
        pinRingMesh = registerMesh(ProceduralMeshes.buildPinHighlightRingMesh(engine))
        val perimeterScrewsMesh = registerMesh(ProceduralMeshes.buildPlayfieldPerimeterScrewsMesh(engine))
        addStaticRenderable(perimeterScrewsMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)
        hesoCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.022f, 0.018f))
        sideCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.021f, 0.017f))
        outCupMesh = registerMesh(ProceduralMeshes.buildPocketCupMesh(engine, 0.028f, 0.015f))
        hesoBoreMesh = registerMesh(ProceduralMeshes.buildPocketSensorBoreMesh(engine, 0.022f, 0.018f))
        sideBoreMesh = registerMesh(ProceduralMeshes.buildPocketSensorBoreMesh(engine, 0.021f, 0.017f))
        outBoreMesh = registerMesh(ProceduralMeshes.buildPocketSensorBoreMesh(engine, 0.028f, 0.015f))

        // 6. 96-Segment Circular Tempered Front Glass Door Portal
        val glassMesh = registerMesh(GraphicaCabinetMeshes.buildCircularFrontGlassMesh(engine))
        addTransparentRenderable(glassMesh, materials.frontGlass, priority = 7)

        // 7. Upper-Right Shoulder 3D Revolving Pato-Light Siren Dome Housing (chrome collar + 24-flute ruby dome!)
        //    Anchored solidly on the visible upper-right gold cabinet shoulder right below DataLampBar
        //    so collar rear lug bolts cleanly into the gold cheek (zFront~0.042) with zero clipping!
        val patoCollarMesh = registerMesh(GraphicaCabinetMeshes.buildTopPatoCollarMesh(engine))
        val patoCollarEntity = addStaticRenderable(patoCollarMesh, materials.graphicaChromeHardware, castShadows = true, receiveShadows = true)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, PATO_ANCHOR_X, PATO_ANCHOR_Y, PATO_ANCHOR_Z)
        Matrix.scaleM(tempMat, 0, PATO_SCALE, PATO_SCALE, PATO_SCALE)
        engine.transformManager.setTransform(engine.transformManager.getInstance(patoCollarEntity), tempMat)

        val patoBeaconMesh = registerMesh(GraphicaCabinetMeshes.buildTopPatoBeaconMesh(engine))
        val patoBeaconEntity = addTransparentRenderable(patoBeaconMesh, materials.patoBeaconDome, priority = 6)
        Matrix.setIdentityM(tempMat, 0)
        Matrix.translateM(tempMat, 0, PATO_ANCHOR_X, PATO_ANCHOR_Y, PATO_ANCHOR_Z)
        Matrix.scaleM(tempMat, 0, PATO_SCALE, PATO_SCALE, PATO_SCALE)
        engine.transformManager.setTransform(engine.transformManager.getInstance(patoBeaconEntity), tempMat)
    }

    private fun buildDynamicPool() {
        val em = EntityManager.get()

        // 1. Pooled mirror-chrome steel balls (higher tessellation for razor-smooth Cycles specular reflections!)
        val ballMesh = registerMesh(ProceduralMeshes.buildSphereMesh(engine, stacks = 28, slices = 44))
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

        // 1a. Pooled Per-Ball Soft Radial Contact Shadows grounded on the acrylic board plane (z = 0.00045 m)
        val ballShadowMesh = registerMesh(ProceduralMeshes.buildBallContactShadowMesh(engine))
        for (i in 0 until VZoneNative.MAX_ACTIVE_BALLS) {
            val shadowMat = materials.createBallContactShadowInstance()
            ballShadowMaterials[i] = shadowMat
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(ballShadowMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, ballShadowMesh.vertexBuffer, ballShadowMesh.indexBuffer, 0, ballShadowMesh.indexCount)
                .material(0, shadowMat)
                .priority(5)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, e)
            ballShadowEntities[i] = e
            ballShadowInScene[i] = false
        }

        // 1b. Pooled 78 Chrome Steel Balls sitting visibly across full width of 3D Upper Ball Tray (上皿)!
        for (i in trayBallEntities.indices) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(ballMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, ballMesh.vertexBuffer, ballMesh.indexBuffer, 0, ballMesh.indexCount)
                .material(0, materials.chromeBall)
                .culling(false)
                .castShadows(true)
                .receiveShadows(true)
                .build(engine, e)
            trayBallEntities[i] = e
            trayBallInScene[i] = false
        }

        // 1b2. Pooled 18 Physical 3D Chrome Steel Dispense Balls pouring from Sand Nozzle -> Upper Tray!
        for (i in dispenseBallEntities.indices) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(ballMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, ballMesh.vertexBuffer, ballMesh.indexBuffer, 0, ballMesh.indexCount)
                .material(0, materials.chromeBall)
                .culling(false)
                .castShadows(true)
                .receiveShadows(true)
                .build(engine, e)
            dispenseBallEntities[i] = e
            dispenseBallInScene[i] = false
        }

        // 1b3. Up to 6 Stackable Physical 3D Dolubako (玉箱: translucent polycarbonate crate + 39-ball chrome mound!)
        val dolubakoCrateMesh = registerMesh(GraphicaCabinetMeshes.buildParlorDolubakoCrateMesh(engine))
        val dolubakoMoundMesh = registerMesh(GraphicaCabinetMeshes.buildParlorDolubakoBallMoundMesh(engine))
        for (i in 0 until MAX_DOLUBAKO_BOXES) {
            val ce = em.create()
            RenderableManager.Builder(1)
                .boundingBox(dolubakoCrateMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, dolubakoCrateMesh.vertexBuffer, dolubakoCrateMesh.indexBuffer, 0, dolubakoCrateMesh.indexCount)
                .material(0, materials.parlorDolubakoCrate)
                .priority(6)
                .culling(false)
                .castShadows(false)
                .receiveShadows(true)
                .build(engine, ce)
            dolubakoCrateEntities[i] = ce

            val me = em.create()
            RenderableManager.Builder(1)
                .boundingBox(dolubakoMoundMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, dolubakoMoundMesh.vertexBuffer, dolubakoMoundMesh.indexBuffer, 0, dolubakoMoundMesh.indexCount)
                .material(0, materials.parlorDolubakoBalls)
                .culling(false)
                .castShadows(true)
                .receiveShadows(true)
                .build(engine, me)
            dolubakoMoundEntities[i] = me
            dolubakoInScene[i] = false
        }

        // 1b4. 24 Pooled Glowing 3D Launch Trajectory Guide Beads (toggleable beginner stroke visualizer!)
        for (i in trajectoryBeadEntities.indices) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(ballMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, ballMesh.vertexBuffer, ballMesh.indexBuffer, 0, ballMesh.indexCount)
                .material(0, materials.trajectoryBead)
                .priority(6)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, e)
            trajectoryBeadEntities[i] = e
            trajectoryBeadInScene[i] = false
        }

        // 1c. Pooled 16 Feathered Translucent Optical Motion-Blur Trails behind fast-moving steel balls!
        val trailMesh = registerMesh(ProceduralMeshes.buildBallTrailMesh(engine))
        for (i in ballTrailEntities.indices) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(trailMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, trailMesh.vertexBuffer, trailMesh.indexBuffer, 0, trailMesh.indexCount)
                .material(0, materials.ballTrail)
                .priority(6)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, e)
            ballTrailEntities[i] = e
            ballTrailInScene[i] = false
        }

        // 2. Pooled 48 Real-Time 3D GPU Spark Shards + 8 Annular Brass-Pin Impact Flash Rings!
        val sparkMesh = registerMesh(GraphicaCabinetMeshes.buildSparkShardMesh(engine))
        for (i in 0 until MAX_SPARKS) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(sparkMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, sparkMesh.vertexBuffer, sparkMesh.indexBuffer, 0, sparkMesh.indexCount)
                .material(0, materials.sparkShard)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, e)
            sparkEntities[i] = e
            sparkInScene[i] = false
        }

        val impactRingMesh = registerMesh(ProceduralMeshes.buildImpactFlashRingMesh(engine))
        for (i in 0 until MAX_IMPACT_RINGS) {
            val e = em.create()
            RenderableManager.Builder(1)
                .boundingBox(impactRingMesh.boundingBox)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, impactRingMesh.vertexBuffer, impactRingMesh.indexBuffer, 0, impactRingMesh.indexCount)
                .material(0, materials.sparkShard)
                .culling(false)
                .castShadows(false)
                .receiveShadows(false)
                .build(engine, e)
            impactRingEntities[i] = e
            impactRingInScene[i] = false
        }

        // 3. Windmills are instantiated per board mode in ensureBoardMode() with exact C++ radii!

        // 4. Motorized Right-Highway Denchu Flap & Giant 58 mm Right Attacker Flap (Digipachi-only!)
        val denchuMesh = registerMesh(GraphicaCabinetMeshes.buildMotorizedDenchuFlapMesh(engine))
        denchuFlapEntity = createUnattachedRenderable(denchuMesh, materials.denchuWing)
        digipachiOnlyEntities.add(denchuFlapEntity)

        val attackerMesh = registerMesh(GraphicaCabinetMeshes.buildGiantAttackerFlapMesh(engine))
        attackerFlapEntity = createUnattachedRenderable(attackerMesh, materials.attackerFlap)
        digipachiOnlyEntities.add(attackerFlapEntity)

        // 5. Dual 3D Mechanical Sliding Shutters (Digipachi LCD-only)
        val leftShutterMesh = registerMesh(GraphicaCabinetMeshes.buildDualShutterMesh(engine, isRight = false))
        leftShutterEntity = createUnattachedRenderable(leftShutterMesh, materials.dualShutter)
        val rightShutterMesh = registerMesh(GraphicaCabinetMeshes.buildDualShutterMesh(engine, isRight = true))
        rightShutterEntity = createUnattachedRenderable(rightShutterMesh, materials.dualShutter)

        // 5b. Multi-Material Articulated Crystal Wings (luminous gemstone PBR) + Sengoku Mirror-Steel Katana Blades!
        val crystalLeftMesh = registerMesh(GraphicaCabinetMeshes.buildArticulatedGimmickCrystalMesh(engine, isRight = false))
        articulatedCrystalLeftEntity = createUnattachedRenderable(crystalLeftMesh, materials.gimmickCrystalGem)
        val crystalRightMesh = registerMesh(GraphicaCabinetMeshes.buildArticulatedGimmickCrystalMesh(engine, isRight = true))
        articulatedCrystalRightEntity = createUnattachedRenderable(crystalRightMesh, materials.gimmickCrystalGem)

        val katanaLeftMesh = registerMesh(GraphicaCabinetMeshes.buildSengokuArticulatedBladeMesh(engine, isRight = false))
        sengokuBladeLeftEntity = createUnattachedRenderable(katanaLeftMesh, materials.graphicaChromeHardware)
        val katanaRightMesh = registerMesh(GraphicaCabinetMeshes.buildSengokuArticulatedBladeMesh(engine, isRight = true))
        sengokuBladeRightEntity = createUnattachedRenderable(katanaRightMesh, materials.graphicaChromeHardware)

        // 5c. 3 NEW Articulated Mechanical Cabinet Gimmicks (Side Interlock Claws, Top Halo Gear, Crown Pato Reflector!)
        val clawLeftMesh = registerMesh(GraphicaCabinetMeshes.buildSideInterlockClawMesh(engine, isRight = false))
        sideClawLeftEntity = createDynamicRenderable(clawLeftMesh, materials.sideInterlockClaw)
        val clawRightMesh = registerMesh(GraphicaCabinetMeshes.buildSideInterlockClawMesh(engine, isRight = true))
        sideClawRightEntity = createDynamicRenderable(clawRightMesh, materials.sideInterlockClaw)

        val haloGearMesh = registerMesh(GraphicaCabinetMeshes.buildRotatingHaloGearMesh(engine))
        rotatingHaloGearEntity = createDynamicRenderable(haloGearMesh, materials.rotatingHaloGear)

        val patoReflectorMesh = registerMesh(GraphicaCabinetMeshes.buildTopPatoReflectorMesh(engine))
        topPatoReflectorEntity = createDynamicRenderable(patoReflectorMesh, materials.patoReflectorVane)

        // 6 & 7. Lazy On-Demand Active Machine Gimmick & PUSH Cap Emblem (cuts cold-boot mesh time ~5x!)
        val activeIdx = gameEngine.settings.machineId.themeIndex
        attachMachineGimmick(activeIdx)
        attachMachinePushCap(activeIdx)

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

    private fun createUnattachedRenderable(
        mesh: MeshData,
        material: MaterialInstance,
        castShadows: Boolean = true,
        receiveShadows: Boolean = true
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

        // 1. Step 480 Hz C++20 physics with optional 0.35x cinematic V-Zone / Gimmick bullet-time slow-mo!
        val physDt = if (slowMoTimer > 0f) {
            slowMoTimer = (slowMoTimer - dt).coerceAtLeast(0f)
            dt * 0.35f
        } else {
            dt
        }
        val (activeBalls, telemetry) = nativeSim.stepAndRead(physDt, ballBuffer)

        if (telemetry.frameMaxPinImpact > 1.32f) {
            impactFlashTimer = 0.048f
            impactFlashStrength = ((telemetry.frameMaxPinImpact - 1.10f) * 24f).coerceIn(10f, 50f)
            impactFlashX = telemetry.frameMaxPinImpactX
            impactFlashY = telemetry.frameMaxPinImpactY
            spawnSparkBurst(impactFlashX, impactFlashY, 0.014f, count = 5, speed = 0.55f)
            val ringScale = (0.72f + (telemetry.frameMaxPinImpact - 1.32f) * 0.42f).coerceIn(0.75f, 1.45f)
            spawnImpactRing(impactFlashX, impactFlashY, 0.0112f, baseScale = ringScale, durationSec = 0.082f)
        } else {
            impactFlashTimer = (impactFlashTimer - dt).coerceAtLeast(0f)
        }

        // 2. Drive multi-machine dopamine loop, 3D spark bursts, Oboe SFX & haptics
        if (telemetry.frameLaunches > 0) {
            trayFeedSlideTimer = 0.24f
            haptics.onSolenoidLaunch(telemetry.handlePower)
        } else if (trayFeedSlideTimer > 0f) {
            trayFeedSlideTimer = (trayFeedSlideTimer - dt).coerceAtLeast(0f)
        }
        if (telemetry.frameSideEntries > 0) {
            haptics.onSidePocketEntry()
        }
        if (telemetry.frameKruunEntries > 0) {
            gameEngine.onKruunEntry(telemetry.frameKruunEntries)
            spawnSparkBurst(0f, 0.258f, 0.020f, count = 12, speed = 0.72f)
            haptics.onKruunEntry()
        }
        if (telemetry.frameBumperHits > 0) {
            spawnSparkBurst(-0.138f, 0.268f, 0.018f, count = 14, speed = 0.92f)
            spawnImpactRing(-0.138f, 0.268f, 0.0138f, baseScale = 1.45f, durationSec = 0.12f)
            haptics.onSidePocketEntry()
        }
        if (telemetry.frameUpperKruunDrops > 0) {
            // Mode 7 Tier-1 Upper Kruun breakthrough -> dropping into Final V-Kruun!
            spawnSparkBurst(0f, 0.277f, 0.022f, count = 20, speed = 0.95f)
            camPunchVelZ += 0.42f
            haptics.onKruunEntry()
        }
        var leftShootWarnTriggered = false
        if (telemetry.frameThroughEntries > 0) {
            val thrTrig = gameEngine.onThroughGatePass(telemetry.frameThroughEntries)
            if (thrTrig.leftShootWarningTriggered) {
                leftShootWarnTriggered = true
            }
            nativeSim.triggerThroughZipAudio()
            spawnSparkBurst(0.148f, 0.352f, 0.018f, count = 8, speed = 0.65f)
        }
        if (telemetry.frameDenchuEntries > 0) {
            val dTrig = gameEngine.onDenchuEntry(telemetry.frameDenchuEntries)
            if (dTrig.leftShootWarningTriggered) {
                leftShootWarnTriggered = true
            }
            // Codex P0-5 + P0-2: Conserve real credits while keeping Practice Showcase credits isolated!
            if (dTrig.creditPayoutBalls > 0 && !gameEngine.state.isPracticeShowcase) {
                nativeSim.addCredits(dTrig.creditPayoutBalls)
            }
            spawnSparkBurst(denchuPivot[0], denchuPivot[1], 0.018f, count = 12, speed = 0.75f)
            if (dTrig.sakiBareTriggered) {
                nativeSim.triggerSakiBareAudio()
                haptics.onSakiBareAlert()
            } else if (dTrig.blackoutTriggered) {
                nativeSim.triggerBlackoutPuchunAudio()
                haptics.onSakiBareAlert()
            } else if (dTrig.gimmickCrashed) {
                slowMoTimer = 0.45f
                nativeSim.triggerGimmickCrashAudio()
                nativeSim.triggerFeverFanfareAudio()
                haptics.onGimmickSlam()
                spawnSparkBurst(0f, 0.328f, 0.028f, count = 28, speed = 1.1f)
            } else {
                haptics.onHesoEntry()
            }
        }
        if (!gameEngine.settings.machineId.isHanemono &&
            telemetry.frameRightHighwayDrops > 0 &&
            !gameEngine.state.isRightShootPhase
        ) {
            val warnTrig = gameEngine.onRightShootDetectedInNormalPlay()
            if (warnTrig.leftShootWarningTriggered) {
                leftShootWarnTriggered = true
            }
        }
        repeat(telemetry.frameHesoEntries) {
            val trig = gameEngine.onHesoEntry()
            spawnSparkBurst(0f, 0.132f, 0.018f, count = 10, speed = 0.72f)
            // Z=0.0138 clears the Heso cup front lip (z=0.0135) while staying well behind front glass (z=0.028)
            spawnImpactRing(0f, 0.132f, 0.0138f, baseScale = 1.65f, durationSec = 0.14f)
            if (trig.sakiBareTriggered) {
                nativeSim.triggerSakiBareAudio()
                haptics.onSakiBareAlert()
                spawnSparkBurst(pushCapBase[0], pushCapBase[1], pushCapBase[2] + 0.022f, count = 18, speed = 0.90f)
            } else {
                haptics.onHesoEntry()
            }
        }
        repeat(telemetry.frameVZoneEntries) {
            val trig = gameEngine.onVZoneDirectEntry()
            // Codex P0-2: ALWAYS apply returned creditPayoutBalls (including V re-entry during BONUS_PAYOUT)!
            if (trig.creditPayoutBalls > 0) {
                nativeSim.addCredits(trig.creditPayoutBalls)
            }
            if (trig.gimmickCrashed) {
                slowMoTimer = 0.52f
                nativeSim.triggerGimmickCrashAudio()
                nativeSim.triggerFeverFanfareAudio()
                haptics.onGimmickSlam()
                spawnSparkBurst(0f, 0.328f, 0.028f, count = 30, speed = 1.15f)
            } else if (trig.attackerRoundBonus > 0) {
                haptics.onSidePocketEntry()
            }
        }
        if (telemetry.frameAttackerEntries > 0) {
            val attTrig = gameEngine.onAttackerEntry(telemetry.frameAttackerEntries)
            if (attTrig.creditPayoutBalls > 0 && !gameEngine.state.isPracticeShowcase) {
                nativeSim.addCredits(attTrig.creditPayoutBalls)
            }
            spawnSparkBurst(attackerPivot[0], attackerPivot[1] + 0.010f, 0.020f, count = 14, speed = 0.85f)
            if (attTrig.attackerComboStep >= 0) {
                nativeSim.triggerAttackerComboAudio(attTrig.attackerComboStep)
            }
            if (attTrig.gimmickCrashed) {
                slowMoTimer = 0.45f
                nativeSim.triggerGimmickCrashAudio()
                nativeSim.triggerFeverFanfareAudio()
                haptics.onGimmickSlam()
            } else {
                haptics.onSidePocketEntry()
            }
        }

        val loopTriggers = gameEngine.update(dt)
        if (loopTriggers.creditPayoutBalls > 0 && !gameEngine.state.isPracticeShowcase) {
            nativeSim.addCredits(loopTriggers.creditPayoutBalls)
        }
        if (loopTriggers.shutterSlammed) {
            nativeSim.triggerShutterSlamAudio()
        }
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
            spawnSparkBurst(pushCapBase[0], pushCapBase[1], pushCapBase[2] + 0.022f, count = 18, speed = 0.95f)
        }
        if (loopTriggers.pushMashProgress > 0f) {
            haptics.onPushMashHit(loopTriggers.pushMashProgress)
        }
        if (loopTriggers.blackoutTriggered) {
            nativeSim.triggerBlackoutPuchunAudio()
            haptics.onSakiBareAlert()
        }
        if (loopTriggers.zenkaitenTriggered) {
            if (!isAudioMuted) {
                nativeSim.triggerZenkaitenFanfareAudio()
            }
            haptics.onZenkaitenFreeze()
            camPunchVelZ += 0.72f
            camShudderEnergy = maxOf(camShudderEnergy, 0.55f)
            spawnSparkBurst(0f, 0.328f, 0.032f, count = 28, speed = 1.10f)
        }
        if (loopTriggers.rainbowUpgradeStep) {
            nativeSim.triggerRainbowUpgradeAudio()
            haptics.onBonusUpgradeTier()
            spawnSparkBurst(0f, 0.328f, 0.028f, count = 24, speed = 1.10f)
        }
        if (loopTriggers.gimmickCrashed) {
            slowMoTimer = 0.45f
            nativeSim.triggerGimmickCrashAudio()
            haptics.onGimmickSlam()
            spawnSparkBurst(0f, 0.328f, 0.028f, count = 30, speed = 1.15f)
        }
        if (loopTriggers.jackpotWon) {
            nativeSim.triggerFeverFanfareAudio()
            if (!loopTriggers.gimmickCrashed) {
                haptics.onVZoneFever()
            }
        }
        if (loopTriggers.revivalTriggered) {
            // Dramatic Revival shatter after near-miss linger: rainbow haptics + heavy Z-zoom punch + gold spark shower!
            haptics.onRainbowImpact()
            camPunchVelZ += 0.96f
            camRecoilVelY -= 0.14f
            camShudderEnergy = 1.0f
            spawnSparkBurst(0f, 0.328f, 0.036f, count = 24, speed = 1.20f)
        }
        if (loopTriggers.stepUpTriggeredLevel > 0) {
            if (!isAudioMuted) {
                nativeSim.triggerStepUpChimeAudio(loopTriggers.stepUpTriggeredLevel)
            }
            if (loopTriggers.stepUpTriggeredLevel >= 3) {
                haptics.onReserveUpgrade(loopTriggers.stepUpTriggeredLevel >= 4)
                spawnSparkBurst(0f, 0.340f, 0.026f, count = 10 + loopTriggers.stepUpTriggeredLevel * 3, speed = 0.82f)
            }
        }
        if (loopTriggers.reserveUpgraded) {
            if (!isAudioMuted) {
                nativeSim.triggerReserveUpgradeAudio(loopTriggers.reserveUpgradeTier)
                haptics.onReserveUpgrade(loopTriggers.reserveUpgradeTier >= 0.9f)
            }
            spawnSparkBurst(0.0f, 0.178f, 0.024f, count = 12, speed = 0.85f)
        }
        if (loopTriggers.leftShootWarningTriggered) {
            leftShootWarnTriggered = true
        }
        if (leftShootWarnTriggered) {
            if (!isAudioMuted) {
                nativeSim.triggerLeftShootWarningAudio()
            }
            haptics.onLeftShootWarning()
        }
        val loopState = gameEngine.state
        if (loopState.chanceUpFlash > prevChanceUpFlash + 0.35f) {
            if (!isAudioMuted) {
                nativeSim.triggerReserveUpgradeAudio(0.67f)
                haptics.onReserveUpgrade(false)
            }
            camPunchVelZ += 0.38f
            camShudderEnergy = maxOf(camShudderEnergy, 0.42f)
            spawnSparkBurst(0f, 0.328f, 0.028f, count = 14, speed = 0.85f)
        }
        prevChanceUpFlash = loopState.chanceUpFlash

        // Keep motorized Right-Highway gates 100% synced every frame (BONUS_PAYOUT: Denchu closed, Attacker open!)
        nativeSim.setDenchuOpen(loopState.denchuOpen)
        nativeSim.setAttackerOpen(loopState.attackerOpen)
        if (loopState.bgmMode != lastBgmModeSent) {
            lastBgmModeSent = loopState.bgmMode
            nativeSim.setBgmMode(loopState.bgmMode)
        }

        // Update embedded 3D Center Anime LCD texture (skip upload on Hanemono where 3D Kruun/Roulette takes center stage!)
        if (!isHanemonoBoardMode(currentBoardMode)) {
            lcdRenderer.render(loopState, elapsedSec)
        }

        // Update Hanemono 3-Hole Kruun / 6-Pocket Roulette dramatic auto-zoom suspense timer
        if (isHanemonoBoardMode(currentBoardMode) && telemetry.kruunActiveBalls > 0) {
            kruunCameraHoldTimer = 0.65f
        } else if (kruunCameraHoldTimer > 0f) {
            kruunCameraHoldTimer = (kruunCameraHoldTimer - dt).coerceAtLeast(0f)
        }

        // Update kinetic spring-damped multi-axis cabinet recoil & camera shake!
        updateKineticRecoilImpulses(dt, loopState)
        val climaxPunch = when {
            loopState.phase == com.vzone.pachinko.game.SpinPhase.GIMMICK_CRASH -> 1.0f
            loopState.phase == com.vzone.pachinko.game.SpinPhase.ZENKAITEN_FREEZE ->
                0.35f + 0.45f * loopState.zenkaitenProgress.coerceIn(0f, 1f)
            loopState.sakiBareFlash > 0.25f -> loopState.sakiBareFlash
            loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_UPGRADE -> 0.65f
            else -> 0f
        }
        applyCameraTransform(dt, shakeAmp = loopState.cameraShake * 0.0085, climaxPunch = climaxPunch)

        dataLamp.record(
            credits = telemetry.credits,
            ballsFired = telemetry.ballsFired,
            hesoHits = telemetry.hesoHits + telemetry.denchuHits,
            vZoneHits = telemetry.vZoneHits + telemetry.attackerHits,
            kruunEntries = telemetry.throughHits,
            currentRushChain = loopState.feverCombo
        )

        // 3. Update GPU transforms for all steel balls, 48 3D spark shards, and ALL 3D moving cabinet hardware!
        // All dynamic entities are root transforms (zero parent-child TransformManager hierarchy), so direct
        // setTransform avoids Filament 1.82.0's deprecated openLocalTransformTransaction/commitLocalTransformTransaction.
        val tm = engine.transformManager

        var trailIdx = 0
        for (i in 0 until VZoneNative.MAX_ACTIVE_BALLS) {
            if (i < activeBalls) {
                val base = i * VZoneNative.FLOATS_PER_BALL
                val bx = ballBuffer[base + 0]
                val by = ballBuffer[base + 1]
                val bz = ballBuffer[base + 2]
                if (!ballInScene[i]) {
                    scene.addEntity(ballEntities[i])
                    ballInScene[i] = true
                }
                quatAndTranslationToMat4(
                    ballBuffer[base + 3], ballBuffer[base + 4], ballBuffer[base + 5], ballBuffer[base + 6],
                    bx, by, bz,
                    tempMat
                )
                tm.setTransform(tm.getInstance(ballEntities[i]), tempMat)

                // Ground every active 11 mm steel ball with a soft radial contact shadow on the acrylic board!
                // Shifts subtly along the key-light projection ray and fades/softens smoothly as ball Z lifts off board.
                val shadowEntity = ballShadowEntities[i]
                if (shadowEntity != 0) {
                    val liftZ = (bz - BALL_RADIUS_M).coerceAtLeast(0f)
                    val heightFade = kotlin.math.exp(-liftZ * 105f).coerceIn(0.18f, 1.0f)
                    val shadowScale = (1.0f + liftZ * 38f).coerceIn(1.0f, 1.48f)
                    val shiftX = (bz * SHADOW_PROJ_X_PER_Z).coerceIn(-0.0055f, 0.0055f)
                    val shiftY = (bz * SHADOW_PROJ_Y_PER_Z).coerceIn(-0.0085f, 0.0085f)
                    if (!ballShadowInScene[i]) {
                        scene.addEntity(shadowEntity)
                        ballShadowInScene[i] = true
                    }
                    ballShadowMaterials[i]?.let { sm ->
                        sm.setParameter("shadowOpacity", 0.90f * heightFade)
                        sm.setParameter("shadowSoftness", (0.92f + liftZ * 85f).coerceIn(0.92f, 1.92f))
                    }
                    Matrix.setIdentityM(tempMat, 0)
                    Matrix.translateM(
                        tempMat, 0,
                        bx + shiftX * 0.45f,
                        by + shiftY * 0.45f,
                        CONTACT_SHADOW_Z
                    )
                    Matrix.scaleM(tempMat, 0, shadowScale, shadowScale, 1f)
                    tm.setTransform(tm.getInstance(shadowEntity), tempMat)
                }

                // Feathered translucent motion-blur streak using nearest-neighbor match (< 32 mm frame jump guard!)
                // Prevents cross-ball streak glitches when an earlier ball despawns and shifts packed indices!
                if (prevActiveBallCount > 0 && trailIdx < ballTrailEntities.size) {
                    var bestDistSq = 0.032f * 0.032f
                    var bestDx = 0f
                    var bestDy = 0f
                    var matched = false
                    for (pi in 0 until prevActiveBallCount) {
                        val candDx = bx - prevBallX[pi]
                        val candDy = by - prevBallY[pi]
                        val dSq = candDx * candDx + candDy * candDy
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq
                            bestDx = candDx
                            bestDy = candDy
                            matched = true
                        }
                    }
                    if (matched) {
                        val spd = kotlin.math.sqrt(bestDistSq.toDouble()).toFloat() / dt.coerceAtLeast(0.005f)
                        if (spd in 1.45f..7.5f) {
                            val te = ballTrailEntities[trailIdx]
                            if (!ballTrailInScene[trailIdx]) {
                                scene.addEntity(te)
                                ballTrailInScene[trailIdx] = true
                            }
                            val angDeg = (atan2(bestDy.toDouble(), bestDx.toDouble()) * 180.0 / PI).toFloat()
                            val lenScale = (spd / 1.95f).coerceIn(0.55f, 1.85f)
                            Matrix.setIdentityM(tempMat, 0)
                            Matrix.translateM(tempMat, 0, bx, by, bz - 0.001f)
                            Matrix.rotateM(tempMat, 0, angDeg, 0f, 0f, 1f)
                            Matrix.scaleM(tempMat, 0, lenScale, 0.95f, 1f)
                            tm.setTransform(tm.getInstance(te), tempMat)
                            trailIdx++
                        }
                    }
                }
            } else {
                if (ballInScene[i]) {
                    scene.remove(ballEntities[i])
                    ballInScene[i] = false
                }
                if (ballShadowInScene[i]) {
                    scene.remove(ballShadowEntities[i])
                    ballShadowInScene[i] = false
                }
            }
        }
        // Snapshot current frame ball positions AFTER nearest-neighbor matching so index order never corrupts trails!
        for (i in 0 until activeBalls) {
            val base = i * VZoneNative.FLOATS_PER_BALL
            prevBallX[i] = ballBuffer[base + 0]
            prevBallY[i] = ballBuffer[base + 1]
        }
        prevActiveBallCount = activeBalls
        for (ti in trailIdx until ballTrailEntities.size) {
            if (ballTrailInScene[ti]) {
                scene.remove(ballTrailEntities[ti])
                ballTrailInScene[ti] = false
            }
        }

        // Update 78 physical 3D chrome steel balls tightly packed cheek-to-cheek across 4 credit-scaled HCP tiers!
        // Visibly grows with real credits: 250->22, 1000->49, 3000->66, 6000+->78 overflowing 3-layer mound!
        val visibleTrayBalls = when {
            telemetry.credits <= 0 -> 0
            telemetry.credits <= 250 -> ((telemetry.credits * 25 + 249) / 250).coerceIn(1, 25)
            telemetry.credits <= 1000 -> (25 + ((telemetry.credits - 250) * 24 + 749) / 750).coerceIn(25, 49)
            telemetry.credits <= 3000 -> (49 + ((telemetry.credits - 1000) * 17 + 1999) / 2000).coerceIn(49, 66)
            else -> (66 + ((telemetry.credits - 3000) * 12 + 4999) / 5000).coerceIn(66, 78)
        }
        val trayJiggle = if (telemetry.frameLaunches > 0) 0.0007f else 0f
        // Cycle 11: Smooth physical 11.5 mm conveyor ball-queue feed advance down the V-groove on every shot!
        val slideProgress = (trayFeedSlideTimer / 0.24f).coerceIn(0f, 1f)
        val slideSmooth = slideProgress * slideProgress * (3f - 2f * slideProgress)
        // Zero-penetration 4-tier HCP lattice: every pair across all 78 balls has center distance >= 11.15 mm (> 11.0 mm)!
        val pitch = 0.0115f
        val feedSlideX = -pitch * slideSmooth
        val feedRollDeg = (feedSlideX / 0.0055f) * (180f / PI.toFloat())
        val xStart = -0.1545f
        val zRow0 = 0.10860f
        val zRow1 = 0.09864f
        val zRow2 = 0.10528f
        val zRow3 = 0.10300f
        val dyRow2 = 0.00965f
        val dyRow3 = 0.01965f
        for (i in trayBallEntities.indices) {
            if (i < visibleTrayBalls) {
                if (!trayBallInScene[i]) {
                    scene.addEntity(trayBallEntities[i])
                    trayBallInScene[i] = true
                }
                val jitterX = sin(i * 19.37f) * 0.00015f
                val jitterZ = cos(i * 11.73f) * 0.00014f
                val txBase: Float
                val tz: Float
                val yLayer: Float
                when {
                    i < 25 -> {
                        val col = 24 - i
                        txBase = xStart + col * pitch + jitterX
                        tz = zRow0 + jitterZ
                        yLayer = 0f
                    }
                    i < 49 -> {
                        val col = 23 - (i - 25)
                        txBase = xStart + (col + 0.5f) * pitch + jitterX
                        tz = zRow1 + jitterZ
                        yLayer = 0f
                    }
                    i < 66 -> {
                        val col = 16 - (i - 49)
                        txBase = xStart + (col + 4.5f) * pitch + jitterX
                        tz = zRow2 + jitterZ
                        yLayer = dyRow2
                    }
                    else -> {
                        val col = 11 - (i - 66)
                        txBase = xStart + (col + 7.0f) * pitch + jitterX
                        tz = zRow3 + jitterZ
                        yLayer = dyRow3
                    }
                }
                // Rigid zero-penetration conveyor slide + phase-coherent launch jiggle across all 4 HCP tiers
                // (guarantees >= 11.26 mm inter-ball spacing on EVERY frame, including launch frames!)
                val tx = txBase + feedSlideX
                val tSlope = ((tx + 0.175f) / 0.330f).coerceIn(0f, 1f)
                val ty = -0.2194f - 0.0024f * tSlope + yLayer +
                    (if (trayJiggle > 0f) sin(elapsedSec * 55f) * trayJiggle else 0f)
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, tx, ty, tz)
                Matrix.rotateM(tempMat, 0, -feedRollDeg, 0f, 0f, 1f)
                Matrix.rotateM(tempMat, 0, (i * 47f) % 360f, 0.4f, 0.8f, 0.3f)
                tm.setTransform(tm.getInstance(trayBallEntities[i]), tempMat)
            } else if (trayBallInScene[i]) {
                scene.remove(trayBallEntities[i])
                trayBallInScene[i] = false
            }
        }

        // Integrate & render 8 pooled annular brass-pin impact flash halo rings!
        for (i in 0 until MAX_IMPACT_RINGS) {
            val r = impactRings[i]
            if (r.active) {
                r.life -= dt
                if (r.life <= 0f) {
                    r.active = false
                    if (impactRingInScene[i]) {
                        scene.remove(impactRingEntities[i])
                        impactRingInScene[i] = false
                    }
                } else {
                    val elapsedFrac = 1f - (r.life / r.maxLife).coerceIn(0f, 1f)
                    val xyScale = r.baseScale * (0.58f + 1.48f * elapsedFrac)
                    val zScale = (1f - elapsedFrac * 0.72f).coerceIn(0.25f, 1f)
                    if (!impactRingInScene[i]) {
                        scene.addEntity(impactRingEntities[i])
                        impactRingInScene[i] = true
                    }
                    Matrix.setIdentityM(tempMat, 0)
                    Matrix.translateM(tempMat, 0, r.x, r.y, r.z)
                    Matrix.scaleM(tempMat, 0, xyScale, xyScale, zScale)
                    tm.setTransform(tm.getInstance(impactRingEntities[i]), tempMat)
                }
            }
        }

        // Integrate & render 48 pooled real-time 3D GPU spark shards + 18 physical Chrome Dispense Balls!
        if (pendingBallDispenseBurst) {
            pendingBallDispenseBurst = false
            spawnSandDispenseBurst()
        }
        updateDispenseBallStream(dt, tm)
        updatePhysicalDolubakoTowers(dt, tm, maxOf(telemetry.creditsLong, totalHeldBallsForDolubako), loopState.totalJackpots)
        updateTrajectoryGuideArc(tm, loopState)
        for (i in 0 until MAX_SPARKS) {
            val s = sparks[i]
            if (s.active) {
                s.life -= dt
                if (s.life <= 0f) {
                    s.active = false
                    if (sparkInScene[i]) {
                        scene.remove(sparkEntities[i])
                        sparkInScene[i] = false
                    }
                } else {
                    s.x += s.vx * dt
                    s.y += s.vy * dt
                    s.z += s.vz * dt
                    s.vy -= 2.4f * dt
                    s.vx *= 0.94f
                    s.vz *= 0.92f
                    val frac = (s.life / s.maxLife).coerceIn(0f, 1f)
                    val sc = s.scale * (0.35f + 0.95f * frac)
                    val angDeg = (atan2(s.vy.toDouble(), s.vx.toDouble()) * 180.0 / PI).toFloat()
                    if (!sparkInScene[i]) {
                        scene.addEntity(sparkEntities[i])
                        sparkInScene[i] = true
                    }
                    Matrix.setIdentityM(tempMat, 0)
                    Matrix.translateM(tempMat, 0, s.x, s.y, s.z)
                    Matrix.rotateM(tempMat, 0, angDeg, 0f, 0f, 1f)
                    Matrix.scaleM(tempMat, 0, sc, sc, sc)
                    tm.setTransform(tm.getInstance(sparkEntities[i]), tempMat)
                }
            }
        }

        // Windmills (2 or 3 depending on active playfield architecture!)
        if (leftWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.leftWindmillAngle, leftWindmillPos[0], leftWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(leftWindmillEntity), tempMat)
        }
        if (rightWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.rightWindmillAngle, rightWindmillPos[0], rightWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(rightWindmillEntity), tempMat)
        }
        if (thirdWindmillEntity != 0) {
            zRotAndTranslationToMat4(telemetry.thirdWindmillAngle, thirdWindmillPos[0], thirdWindmillPos[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(thirdWindmillEntity), tempMat)
        }

        // Mode 5 (HANEMONO_ROULETTE): Live spinning 6-pocket mechanical Roulette Wheel + Oscillating V-Gate Blade!
        if (currentBoardMode == VZoneNative.BOARD_MODE_HANEMONO_ROULETTE) {
            if (rouletteWheelDiscEntity != 0) {
                zRotAndTranslationToMat4(telemetry.rouletteWheelAngle, 0.0f, 0.254f, 0f, tempMat)
                tm.setTransform(tm.getInstance(rouletteWheelDiscEntity), tempMat)
            }
            if (rouletteVSlotBeaconEntity != 0) {
                zRotAndTranslationToMat4(telemetry.rouletteWheelAngle, 0.0f, 0.254f, 0f, tempMat)
                tm.setTransform(tm.getInstance(rouletteVSlotBeaconEntity), tempMat)
            }
        }

        // Active Oscillating V-Gate Diverter Blade (Mode 5 Roulette + Mode 7 2-Tier Kruun Tower!)
        if (vGateDiverterEntity != 0 &&
            (currentBoardMode == VZoneNative.BOARD_MODE_HANEMONO_ROULETTE ||
                currentBoardMode == VZoneNative.BOARD_MODE_TRIPLE_KRUUN_TOWER)
        ) {
            zRotAndTranslationToMat4(telemetry.gateAngle, vGatePivot[0], vGatePivot[1], 0f, tempMat)
            tm.setTransform(tm.getInstance(vGateDiverterEntity), tempMat)
        }

        // Mode 6 (PINBALL_CHUTE): Electromagnetic Turbo Pinball Bumper tactile recoil pulse on hit!
        if (currentBoardMode == VZoneNative.BOARD_MODE_PINBALL_CHUTE &&
            (turboBumperCapEntity != 0 || turboBumperRingEntity != 0)
        ) {
            val kickPulse = 1.0f + 0.16f * telemetry.bumperGlow.coerceIn(0f, 1f)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.138f, 0.268f, 0f)
            Matrix.scaleM(tempMat, 0, kickPulse, kickPulse, 1f)
            if (turboBumperCapEntity != 0) {
                tm.setTransform(tm.getInstance(turboBumperCapEntity), tempMat)
            }
            if (turboBumperRingEntity != 0) {
                tm.setTransform(tm.getInstance(turboBumperRingEntity), tempMat)
            }
        }

        // Motorized Right-Highway Denchu Flap & Giant 58 mm Attacker Flap (Digipachi) OR Mechanical Brass Wings (Hanemono)
        if (isHanemonoBoardMode(currentBoardMode)) {
            // Exact C++ match: 35.36 deg aligns mesh spine (inward*0.5787, 0.8155) vertically closed at wingOpenAngle=0,
            // then swings outward CCW (+deg) on left and CW (-deg) on right as wings snap open to 0.95 rad!
            val wingDeg = 35.36f + telemetry.wingOpenAngle * (180f / PI.toFloat())
            if (hanemonoLeftWingEntity != 0) {
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, -0.068f, 0.372f, 0f)
                Matrix.rotateM(tempMat, 0, wingDeg, 0f, 0f, 1f)
                tm.setTransform(tm.getInstance(hanemonoLeftWingEntity), tempMat)
            }
            if (hanemonoRightWingEntity != 0) {
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, 0.068f, 0.372f, 0f)
                Matrix.rotateM(tempMat, 0, -wingDeg, 0f, 0f, 1f)
                tm.setTransform(tm.getInstance(hanemonoRightWingEntity), tempMat)
            }
        } else {
            val targetDenchu = if (loopState.denchuOpen) 46f else 0f
            smoothDenchuAngle += (targetDenchu - smoothDenchuAngle) * (dt * 18f).coerceAtMost(1f)
            if (denchuFlapEntity != 0) {
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, denchuPivot[0], denchuPivot[1], 0f)
                Matrix.rotateM(tempMat, 0, smoothDenchuAngle, 1f, 0f, 0f)
                tm.setTransform(tm.getInstance(denchuFlapEntity), tempMat)
            }

            val targetAttacker = if (loopState.attackerOpen) 58f else 0f
            smoothAttackerAngle += (targetAttacker - smoothAttackerAngle) * (dt * 18f).coerceAtMost(1f)
            if (attackerFlapEntity != 0) {
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, attackerPivot[0], attackerPivot[1], 0f)
                Matrix.rotateM(tempMat, 0, smoothAttackerAngle, 1f, 0f, 0f)
                tm.setTransform(tm.getInstance(attackerFlapEntity), tempMat)
            }
        }

        // P0-2: Dual 3D Forged Sliding Shutters strictly confined inside the Digipachi LCD opening & only during PSEUDO slam!
        val allowShutters = !isHanemonoBoardMode(currentBoardMode) &&
            (loopState.phase == com.vzone.pachinko.game.SpinPhase.PSEUDO_2 ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.PSEUDO_3)
        val scProg = if (allowShutters) loopState.shutterCloseProgress.coerceIn(0f, 1f) else 0f
        if (scProg > 0.08f) {
            if (!shuttersInScene) {
                scene.addEntity(leftShutterEntity)
                scene.addEntity(rightShutterEntity)
                shuttersInScene = true
            }
            // Scale smoothly along X inside the LCD bezel so closed doors meet cleanly & retract inside frame!
            val sx = scProg.coerceIn(0.08f, 1.0f)
            val leftX = -0.084f + 0.042f * sx
            val rightX = 0.080f - 0.042f * sx
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, leftX, 0.328f, 0f)
            Matrix.scaleM(tempMat, 0, sx, 1f, 1f)
            tm.setTransform(tm.getInstance(leftShutterEntity), tempMat)
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, rightX, 0.328f, 0f)
            Matrix.scaleM(tempMat, 0, sx, 1f, 1f)
            tm.setTransform(tm.getInstance(rightShutterEntity), tempMat)
        } else if (shuttersInScene) {
            scene.remove(leftShutterEntity)
            scene.remove(rightShutterEntity)
            shuttersInScene = false
        }

        // P0-1: Active Machine's Sculpted 3D Drop-Down Gimmick + Multi-Material Articulated Crystal Wings & Sengoku Blades:
        // Slams dramatically on GIMMICK_CRASH, spreads wings / slashes blades, then RETRACTS CLEANLY to top crown!
        val activeGimmickEntity = if (activeGimmickIndex in machineGimmickEntities.indices) {
            machineGimmickEntities[activeGimmickIndex]
        } else 0
        val p = loopState.gimmickDropProgress.coerceIn(0f, 1f)
        val slamEase = if (p < 0.85f) (p / 0.85f) * (p / 0.85f) else 1f + 0.06f * sin((p - 0.85f) * 28f)
        val hideHanemonoGimmick = isHanemonoBoardMode(currentBoardMode) && p < 0.02f
        val gy = 0.450f - slamEase * 0.124f
        val gScale = 0.86f + p * 0.24f

        if (activeGimmickEntity != 0) {
            if (hideHanemonoGimmick) {
                // Keep Art-Deco Yakumono top crown completely unobstructed during normal Hanemono play!
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, -0.002f, 0.52f, -0.05f)
                Matrix.scaleM(tempMat, 0, 0.001f, 0.001f, 0.001f)
                tm.setTransform(tm.getInstance(activeGimmickEntity), tempMat)
            } else {
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, -0.002f, gy, 0f)
                Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
                tm.setTransform(tm.getInstance(activeGimmickEntity), tempMat)
            }
        }

        // Articulated Multi-Material Gemstone Crystal Wings flanking the hero gimmick (unfold on SP / GIMMICK_CRASH!)
        val showCrystalWings = !hideHanemonoGimmick && articulatedCrystalLeftEntity != 0 && articulatedCrystalRightEntity != 0
        if (showCrystalWings) {
            if (!articulatedCrystalInScene) {
                scene.addEntity(articulatedCrystalLeftEntity)
                scene.addEntity(articulatedCrystalRightEntity)
                articulatedCrystalInScene = true
            }
            val targetSpread = when {
                p > 0.05f -> 42f * slamEase
                loopState.isHotSpin || loopState.sakiBareFlash > 0.1f -> 22f + 6f * sin(elapsedSec * 12f)
                loopState.isFeverActive -> 26f + 4f * sin(elapsedSec * 8f)
                else -> 6f + 2f * sin(elapsedSec * 2.4f)
            }
            smoothWingSpreadDeg += (targetSpread - smoothWingSpreadDeg) * (dt * 12f).coerceAtMost(1f)

            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.002f, gy, 0f)
            Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
            Matrix.rotateM(tempMat, 0, -smoothWingSpreadDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(articulatedCrystalLeftEntity), tempMat)

            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.002f, gy, 0f)
            Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
            Matrix.rotateM(tempMat, 0, smoothWingSpreadDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(articulatedCrystalRightEntity), tempMat)
        } else if (articulatedCrystalInScene) {
            scene.remove(articulatedCrystalLeftEntity)
            scene.remove(articulatedCrystalRightEntity)
            articulatedCrystalInScene = false
        }

        // Sengoku-Exclusive Mirror-Steel Twin Katana Blades (poised crossed -> scissor-slash across LCD on GIMMICK_CRASH!)
        val showSengokuBlades = activeGimmickIndex == MachineId.SENGOKU_ZAN.themeIndex &&
            sengokuBladeLeftEntity != 0 && sengokuBladeRightEntity != 0
        if (showSengokuBlades) {
            if (!sengokuBladesInScene) {
                scene.addEntity(sengokuBladeLeftEntity)
                scene.addEntity(sengokuBladeRightEntity)
                sengokuBladesInScene = true
            }
            val targetSlash = when {
                p > 0.05f -> -36f * slamEase
                loopState.isHotSpin || loopState.sakiBareFlash > 0.1f -> 24f + 5f * sin(elapsedSec * 14f)
                else -> 16f
            }
            smoothKatanaSlashDeg += (targetSlash - smoothKatanaSlashDeg) * (dt * 14f).coerceAtMost(1f)

            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.002f, gy, 0f)
            Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
            Matrix.rotateM(tempMat, 0, -smoothKatanaSlashDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(sengokuBladeLeftEntity), tempMat)

            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.002f, gy, 0f)
            Matrix.scaleM(tempMat, 0, gScale, gScale, 1f)
            Matrix.rotateM(tempMat, 0, smoothKatanaSlashDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(sengokuBladeRightEntity), tempMat)
        } else if (sengokuBladesInScene) {
            scene.remove(sengokuBladeLeftEntity)
            scene.remove(sengokuBladeRightEntity)
            sengokuBladesInScene = false
        }

        // Active Machine's Sculpted 3D Crystal PUSH Cap (physical -11 mm press & 落ちブル drop/vibration!)
        val targetPushDepth = when {
            pushCapPhysicallyPressed -> 0.011f
            loopState.ochiburuDrop > 0.1f -> 0.0055f + 0.0022f * sin(elapsedSec * 75f)
            else -> 0f
        }
        smoothPushDepth += (targetPushDepth - smoothPushDepth) * (dt * 26f).coerceAtMost(1f)
        val activePushCapEntity = if (activePushCapIndex in machinePushCapEntities.indices) {
            machinePushCapEntities[activePushCapIndex]
        } else 0
        if (activePushCapEntity != 0) {
            val vibX = if (loopState.ochiburuDrop > 0.1f) sin(elapsedSec * 98f) * 0.0014f else 0f
            val vibY = if (loopState.ochiburuDrop > 0.1f) cos(elapsedSec * 112f) * 0.0014f else 0f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(
                tempMat, 0,
                pushCapBase[0] + vibX,
                pushCapBase[1] + vibY,
                pushCapBase[2] - smoothPushDepth
            )
            tm.setTransform(tm.getInstance(activePushCapEntity), tempMat)
        }

        // Physical Left 3D Smart Sand Unit: Animated Paper Banknote Intake & Sliding IC Card!
        val billHex = pendingBillFeedAccentHex
        if (billHex != 0L) {
            pendingBillFeedAccentHex = 0L
            val br = ((billHex shr 16) and 0xFFL).toFloat() / 255f
            val bg = ((billHex shr 8) and 0xFFL).toFloat() / 255f
            val bb = (billHex and 0xFFL).toFloat() / 255f
            materials.setBanknoteTint(br, bg, bb)
            sandBillAnimTimer = 0.72f
        }
        if (sandBillAnimTimer > 0f) {
            sandBillAnimTimer = (sandBillAnimTimer - dt).coerceAtLeast(0f)
        }
        if (sandBillEntity != 0) {
            if (sandBillAnimTimer > 0f) {
                val t = (1f - sandBillAnimTimer / 0.72f).coerceIn(0f, 1f)
                val ease = t * t * (3f - 2f * t)
                val stepperPulse = 0.0022f * sin(t * 28f) * (1f - t)
                val billZ = (0.132f + (0.064f - 0.132f) * ease + stepperPulse).coerceIn(0.060f, 0.136f)
                val tailScale = if (t > 0.72f) (1f - ((t - 0.72f) / 0.28f) * 0.65f).coerceIn(0.35f, 1f) else 1f
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, -0.312f, 0.170f, billZ)
                Matrix.rotateM(tempMat, 0, -82f, 1f, 0f, 0f)
                Matrix.scaleM(tempMat, 0, 1f, tailScale, 1f)
                tm.setTransform(tm.getInstance(sandBillEntity), tempMat)
            } else {
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, 0f, 0f, -5f)
                Matrix.scaleM(tempMat, 0, 0.0001f, 0.0001f, 0.0001f)
                tm.setTransform(tm.getInstance(sandBillEntity), tempMat)
            }
        }
        val targetCardInsert = if (sandCardInserted) 1f else 0f
        sandCardInsertSmooth += (targetCardInsert - sandCardInsertSmooth) * (dt * 11f).coerceAtMost(1f)
        if (sandIcCardEntity != 0) {
            val cardZ = 0.118f + (0.064f - 0.118f) * sandCardInsertSmooth
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -0.312f, 0.044f, cardZ)
            tm.setTransform(tm.getInstance(sandIcCardEntity), tempMat)
        }

        // HERO 3D Bottom-Right VZone Rotary Handle Knob
        if (handleKnobEntity != 0) {
            val handleDeg = 125f - visualHandlePower * 255f
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, handleKnobPivot[0], handleKnobPivot[1], handleKnobPivot[2])
            Matrix.rotateM(tempMat, 0, handleDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(handleKnobEntity), tempMat)
        }

        // 3 NEW Sculpted Articulated Mechanical Cabinet Gimmicks:
        val isBlackout = loopState.phase == com.vzone.pachinko.game.SpinPhase.BLACKOUT_FREEZE

        // 3a. Articulated Side Interlock Blade-Claws (合体ギミック!!):
        //     Parked tucked cleanly along outer portal ring at idle; swings inward to (±0.165, 0.355) &
        //     SLAMS TOGETHER dead-center over the LCD during SP_REACH / PUSH_CLIMAX / GIMMICK_CRASH / BONUS_UPGRADE!
        val isZenkaiten = loopState.phase == com.vzone.pachinko.game.SpinPhase.ZENKAITEN_FREEZE
        val targetClawEngage = when {
            isBlackout -> 0.0f
            isZenkaiten -> {
                // Ceremonial golden framing during 全回転フリーズ -> locks tight right as 7-7-7 lands!
                (0.36f + 0.32f * loopState.zenkaitenProgress.coerceIn(0f, 1f)).coerceIn(0f, 0.72f)
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.GIMMICK_CRASH -> {
                // Full-width dramatic slam -> hold interlocked with rainbow/gold strobes -> crisp retraction!
                (p / 0.72f).coerceIn(0f, 1f)
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_UPGRADE -> {
                // Slam together on each 1500->3000->6000->12000 upgrade step, then frame the blazing LCD digits!
                (0.46f + 0.54f * bonusUpgradeClawPulse + 0.06f * sin(elapsedSec * 14f).coerceAtLeast(0f)).coerceIn(0f, 1f)
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.PUSH_CLIMAX -> {
                (0.56f + 0.36f * loopState.pushMashGauge + 0.05f * sin(elapsedSec * 22f)).coerceIn(0f, 1f)
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.SP_REACH_BATTLE -> {
                if (isHanemonoBoardMode(currentBoardMode)) 0.0f
                else 0.42f + 0.10f * sin(elapsedSec * 11f)
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.NEAR_MISS_REVEAL -> {
                if (isHanemonoBoardMode(currentBoardMode)) 0.0f
                else 0.22f
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.PSEUDO_3 -> {
                if (isHanemonoBoardMode(currentBoardMode)) 0.0f
                else 0.24f + 0.06f * sin(elapsedSec * 10f)
            }
            loopState.sakiBareFlash > 0.08f -> (0.48f * loopState.sakiBareFlash).coerceIn(0f, 0.55f)
            else -> 0.0f
        }
        val clawLerpRate = if (targetClawEngage > smoothClawEngage) 18f else 12f
        smoothClawEngage += (targetClawEngage - smoothClawEngage) * (dt * clawLerpRate).coerceAtMost(1f)
        if (smoothClawEngage >= 0.88f && !clawSlamFired) {
            clawSlamFired = true
            clawRecoilVel = -58f // crisp mechanical recoil bounce on center interlock impact!
            spawnSparkBurst(0.0f, 0.335f, 0.056f, count = 22, speed = 1.05f)
        } else if (smoothClawEngage < 0.35f) {
            clawSlamFired = false
        }
        val clawDt = dt.coerceAtMost(0.025f)
        clawRecoilVel += (-320f * clawRecoilOffset - 22f * clawRecoilVel) * clawDt
        clawRecoilOffset = (clawRecoilOffset + clawRecoilVel * clawDt).coerceIn(-6.5f, 6.5f)
        if (kotlin.math.abs(clawRecoilOffset) < 0.02f && kotlin.math.abs(clawRecoilVel) < 0.2f) {
            clawRecoilOffset = 0f; clawRecoilVel = 0f
        }

        val clawPivotX = 0.194f - (0.194f - 0.165f) * smoothClawEngage
        val clawPivotY = 0.362f - (0.362f - 0.355f) * smoothClawEngage
        val clawPivotZ = 0.004f * smoothClawEngage
        val clawSwingDeg = 84f * (1f - smoothClawEngage) + clawRecoilOffset

        if (sideClawLeftEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, -clawPivotX, clawPivotY, clawPivotZ)
            Matrix.rotateM(tempMat, 0, -clawSwingDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(sideClawLeftEntity), tempMat)
        }
        if (sideClawRightEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, clawPivotX, clawPivotY, clawPivotZ)
            Matrix.rotateM(tempMat, 0, clawSwingDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(sideClawRightEntity), tempMat)
        }

        // 3b. Top-Center 12-Tooth Rotating Mechanical Halo Gear + Faceted V Crest at (0.0, 0.456, 0.048):
        //     Raised cleanly above top LCD typography (capped max scale 1.05f & surgeZ 0.010f) while spinning up to 720 deg/s!
        val haloTargetRpmDeg: Float
        val haloTargetSurgeZ: Float
        val haloTargetScale: Float
        val haloTargetEnergy: Float
        when {
            isBlackout -> {
                haloTargetRpmDeg = 0f
                haloTargetSurgeZ = 0f
                haloTargetScale = 0.94f
                haloTargetEnergy = 0f
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.GIMMICK_CRASH ||
                loopState.rainbowStrobe ||
                loopState.sakiBareFlash > 0.08f -> {
                haloTargetRpmDeg = 720f
                haloTargetSurgeZ = (0.008f + 0.002f * sin(elapsedSec * 24f)).coerceAtMost(0.010f)
                haloTargetScale = (1.03f + 0.02f * sin(elapsedSec * 20f)).coerceAtMost(1.05f)
                haloTargetEnergy = 1.0f
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_UPGRADE ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_PAYOUT ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.RUSH_ST -> {
                haloTargetRpmDeg = 600f
                haloTargetSurgeZ = (0.007f + 0.002f * sin(elapsedSec * 16f)).coerceAtMost(0.010f)
                haloTargetScale = (1.02f + 0.02f * sin(elapsedSec * 14f)).coerceAtMost(1.05f)
                haloTargetEnergy = 0.85f
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.SP_REACH_BATTLE ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.PUSH_CLIMAX -> {
                haloTargetRpmDeg = 560f
                haloTargetSurgeZ = (0.006f + 0.002f * sin(elapsedSec * 15f)).coerceAtMost(0.010f)
                haloTargetScale = (1.01f + 0.02f * sin(elapsedSec * 16f)).coerceAtMost(1.05f)
                haloTargetEnergy = 0.72f
            }
            loopState.phase == com.vzone.pachinko.game.SpinPhase.PSEUDO_2 ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.PSEUDO_3 -> {
                haloTargetRpmDeg = 260f
                haloTargetSurgeZ = 0.004f
                haloTargetScale = 0.99f
                haloTargetEnergy = 0.35f
            }
            else -> {
                haloTargetRpmDeg = 24f
                haloTargetSurgeZ = 0f
                haloTargetScale = 0.94f
                haloTargetEnergy = 0f
            }
        }
        haloGearAngleDeg = (haloGearAngleDeg + haloTargetRpmDeg * dt) % 360f
        val haloLerp = (dt * 12f).coerceAtMost(1f)
        smoothHaloSurgeZ = (smoothHaloSurgeZ + (haloTargetSurgeZ - smoothHaloSurgeZ) * haloLerp).coerceIn(0f, 0.010f)
        smoothHaloScale = (smoothHaloScale + (haloTargetScale - smoothHaloScale) * haloLerp).coerceIn(0.90f, 1.05f)
        smoothHaloEnergy += (haloTargetEnergy - smoothHaloEnergy) * haloLerp
        if (rotatingHaloGearEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, 0.0f, 0.456f, 0.048f + smoothHaloSurgeZ)
            Matrix.rotateM(tempMat, 0, haloGearAngleDeg, 0f, 0f, 1f)
            Matrix.scaleM(tempMat, 0, smoothHaloScale, smoothHaloScale, 1f)
            tm.setTransform(tm.getInstance(rotatingHaloGearEntity), tempMat)
        }

        // 3c. Upper-Right Shoulder 3D Revolving Pato-Light Inner Parabolic Reflector (720 deg/s on 先バレ/CRASH/BONUS/RUSH!):
        val patoActive = !isBlackout && (
            loopState.sakiBareFlash > 0.05f ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.GIMMICK_CRASH ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_UPGRADE ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_PAYOUT ||
                loopState.phase == com.vzone.pachinko.game.SpinPhase.RUSH_ST ||
                loopState.rainbowStrobe
            )
        val patoTargetSpeed = if (patoActive) 720f else 0f
        patoSpinSpeedDeg += (patoTargetSpeed - patoSpinSpeedDeg) * (dt * (if (patoActive) 18f else 7f)).coerceAtMost(1f)
        if (isBlackout) patoSpinSpeedDeg = 0f
        patoReflectorAngleDeg = (patoReflectorAngleDeg + patoSpinSpeedDeg * dt) % 360f
        if (topPatoReflectorEntity != 0) {
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, PATO_ANCHOR_X, PATO_ANCHOR_Y, PATO_ANCHOR_Z)
            Matrix.rotateM(tempMat, 0, patoReflectorAngleDeg, 0f, 1f, 0f)
            Matrix.scaleM(tempMat, 0, PATO_SCALE, PATO_SCALE, PATO_SCALE)
            tm.setTransform(tm.getInstance(topPatoReflectorEntity), tempMat)
        }

        // 4. Dynamic Optical Lens Bloom Ramping + ALL Dynamic PBR Emissives & 3D Parlor Spot/Point Lights!
        val pulseLight = 0.5f + 0.5f * sin(elapsedSec * 15.5f)
        val targetBloom = when {
            isBlackout -> 0.06f
            loopState.phase == com.vzone.pachinko.game.SpinPhase.GIMMICK_CRASH ->
                (0.38f + 0.16f * p + 0.04f * pulseLight).coerceAtMost(0.54f)
            loopState.sakiBareFlash > 0.05f ->
                (0.24f + 0.30f * loopState.sakiBareFlash).coerceAtMost(0.54f)
            loopState.rainbowStrobe || loopState.phase == com.vzone.pachinko.game.SpinPhase.BONUS_UPGRADE ->
                (0.46f + 0.08f * pulseLight).coerceAtMost(0.54f)
            loopState.isFeverActive -> 0.36f + 0.08f * pulseLight
            loopState.isHotSpin || loopState.pushPromptActive -> 0.28f + 0.08f * pulseLight
            else -> 0.15f + 0.08f * maxOf(telemetry.hesoGlow, telemetry.throughGlow)
        }
        smoothBloomStrength += (targetBloom - smoothBloomStrength) * (dt * 11f).coerceAtMost(1f)
        if (kotlin.math.abs(smoothBloomStrength - lastAppliedBloomStrength) > 0.004f) {
            dynamicBloomOptions.strength = smoothBloomStrength
            view.bloomOptions = dynamicBloomOptions
            lastAppliedBloomStrength = smoothBloomStrength
        }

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
            rightShootGuided = loopState.rightShootGuided,
            rainbowStrobe = loopState.rainbowStrobe,
            hotSpin = loopState.isHotSpin,
            blackoutActive = isBlackout,
            clawEngage = smoothClawEngage,
            haloSpinEnergy = smoothHaloEnergy,
            patoActive = patoActive
        )
        val sandPulse = 0.5f + 0.5f * sin(
            elapsedSec * when {
                sandStaffCallActive -> 11.5f
                sandBillAnimTimer > 0f -> 14.0f
                else -> 3.2f
            }
        )
        materials.setSandLedState(
            inserted = sandCardInserted,
            feedingBill = sandBillAnimTimer > 0f,
            staffCallActive = sandStaffCallActive,
            pulse = sandPulse
        )
        materials.setOverheadCallBeacon(
            staffCallActive = sandStaffCallActive,
            feverActive = loopState.isFeverActive,
            zenkaitenActive = isZenkaiten,
            timeSec = elapsedSec
        )
        materials.updateParlorAmbience(elapsedSec, loopState.isFeverActive)

        val lm = engine.lightManager
        val targetBlackoutDim = if (isBlackout) 1.0f else 0.0f
        smoothBlackoutDim += (targetBlackoutDim - smoothBlackoutDim) * (dt * (if (isBlackout) 28f else 22f)).coerceAtMost(1f)
        val studioBright = (1.0f - 0.94f * smoothBlackoutDim).coerceIn(0.05f, 1.0f)

        val keyInst = lm.getInstance(keyLightEntity)
        if (keyInst != 0) lm.setIntensity(keyInst, 102_000f * studioBright)
        val fillInst = lm.getInstance(frontRightFillLightEntity)
        if (fillInst != 0) lm.setIntensity(fillInst, 165f * studioBright)
        val rimInst = lm.getInstance(architecturalRimLightEntity)
        if (rimInst != 0) lm.setIntensity(rimInst, 95f * studioBright)

        val hueR = 0.55f + 0.45f * sin(elapsedSec * 10.5f)
        val hueG = 0.55f + 0.45f * sin(elapsedSec * 10.5f + 2.094f)
        val hueB = 0.55f + 0.45f * sin(elapsedSec * 10.5f + 4.188f)

        val pushLightInst = lm.getInstance(pushTowerLightEntity)
        if (pushLightInst != 0) {
            when {
                isBlackout -> {
                    lm.setIntensity(pushLightInst, 0f)
                }
                loopState.sakiBareFlash > 0.05f -> {
                    lm.setColor(pushLightInst, 1.0f, 0.05f, 0.16f)
                    lm.setIntensity(pushLightInst, 90f + loopState.sakiBareFlash * 255f)
                }
                loopState.rainbowStrobe || p > 0.15f -> {
                    lm.setColor(pushLightInst, hueR, hueG, hueB)
                    lm.setIntensity(pushLightInst, 185f + 95f * pulseLight)
                }
                loopState.pushPromptActive -> {
                    val pushCycle = 0.5f + 0.5f * sin(elapsedSec * 14f)
                    lm.setColor(
                        pushLightInst,
                        1.0f,
                        0.16f + 0.64f * pushCycle * hueG,
                        0.14f + 0.72f * (1f - pushCycle) * hueB
                    )
                    lm.setIntensity(pushLightInst, 138f + 86f * pulseLight)
                }
                loopState.isHotSpin -> {
                    lm.setColor(pushLightInst, 1.0f, 0.34f, 0.14f)
                    lm.setIntensity(pushLightInst, 108f + 62f * pulseLight)
                }
                loopState.isFeverActive -> {
                    lm.setColor(
                        pushLightInst,
                        0.65f + 0.35f * hueR,
                        0.45f + 0.55f * hueG,
                        0.20f + 0.70f * hueB
                    )
                    lm.setIntensity(pushLightInst, 122f + 68f * pulseLight)
                }
                else -> {
                    val idle = gameEngine.settings.machine.theme.pushCoreIdle
                    lm.setColor(pushLightInst, idle[0], idle[1], idle[2])
                    lm.setIntensity(pushLightInst, 28f)
                }
            }
        }
        val rHwyInst = lm.getInstance(rightHighwayLightEntity)
        if (rHwyInst != 0) {
            if (isBlackout) {
                lm.setIntensity(rHwyInst, 0f)
            } else {
                val base = if (loopState.rightShootGuided) 78f + 44f * pulseLight else 32f
                lm.setIntensity(rHwyInst, base + telemetry.throughGlow * 85f + telemetry.attackerGlow * 105f)
            }
        }
        val hLightInst = lm.getInstance(hesoLightEntity)
        if (hLightInst != 0) {
            lm.setIntensity(
                hLightInst,
                if (isBlackout) 0f else (18f + telemetry.hesoGlow * 62f + loopState.sakiBareFlash * 95f)
            )
        }
        val impactInst = lm.getInstance(impactLightEntity)
        if (impactInst != 0) {
            if (impactFlashTimer > 0f && !isBlackout) {
                val frac = (impactFlashTimer / 0.048f).coerceIn(0f, 1f)
                lm.setPosition(impactInst, impactFlashX, impactFlashY, 0.015f)
                lm.setIntensity(impactInst, impactFlashStrength * frac)
            } else {
                lm.setIntensity(impactInst, 0f)
            }
        }

        // Sweeping Upper-Right Shoulder Pato-Light Dynamic Spotlight Beam across the upper cabinet & playfield!
        val patoSpotInst = lm.getInstance(patoSpotLightEntity)
        if (patoSpotInst != 0) {
            if (patoActive) {
                val patoRad = Math.toRadians(patoReflectorAngleDeg.toDouble())
                val dx = -0.32f + sin(patoRad).toFloat() * 0.68f
                val dy = -0.52f - 0.16f * cos(patoRad).toFloat()
                val dz = -0.24f - 0.22f * kotlin.math.abs(cos(patoRad).toFloat())
                val invLen = 1f / kotlin.math.sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
                lm.setDirection(patoSpotInst, dx * invLen, dy * invLen, dz * invLen)
                if (loopState.rainbowStrobe) {
                    lm.setColor(patoSpotInst, hueR, hueG, hueB)
                } else {
                    val goldMix = 0.5f + 0.5f * sin(elapsedSec * 18f)
                    lm.setColor(patoSpotInst, 1.0f, 0.10f + 0.58f * goldMix, 0.06f)
                }
                val patoIntensity = 360f + 190f * pulseLight + loopState.sakiBareFlash * 220f + p * 180f
                lm.setIntensity(patoSpotInst, patoIntensity)
            } else {
                lm.setIntensity(patoSpotInst, 0f)
            }
        }

        // Under-Lit Stage Apron & Vertical Side-Pillar Parlor Backlight (cyan -> magenta -> gold/rainbow!)
        val underGlowInst = lm.getInstance(stageUnderGlowLightEntity)
        if (underGlowInst != 0) {
            when {
                isBlackout -> lm.setIntensity(underGlowInst, 0f)
                loopState.sakiBareFlash > 0.05f -> {
                    lm.setColor(underGlowInst, 1.0f, 0.08f, 0.16f)
                    lm.setIntensity(underGlowInst, 110f + 160f * loopState.sakiBareFlash)
                }
                loopState.rainbowStrobe || p > 0.15f -> {
                    lm.setColor(underGlowInst, hueB, hueR, hueG)
                    lm.setIntensity(underGlowInst, 155f + 85f * pulseLight)
                }
                loopState.isFeverActive || loopState.isHotSpin || loopState.pushPromptActive -> {
                    val uMix = 0.5f + 0.5f * sin(elapsedSec * 5.2f)
                    lm.setColor(underGlowInst, 0.18f + 0.82f * uMix, 0.88f - 0.52f * uMix, 1.0f - 0.32f * (1f - uMix))
                    lm.setIntensity(underGlowInst, 96f + 64f * pulseLight)
                }
                else -> {
                    val idleA = gameEngine.settings.machine.theme.ledIdleA
                    lm.setColor(underGlowInst, idleA[0], idleA[1], idleA[2])
                    lm.setIntensity(underGlowInst, 14f + telemetry.hesoGlow * 48f)
                }
            }
        }

        // 5. Submit Filament frame & measure true rendered-frame FPS + P95 frame interval (Codex P1!)
        val sc = swapChain
        if (sc != null && uiHelper.isReadyToRender) {
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view)
                renderer.endFrame()
                if (lastRenderedFrameNanos != 0L) {
                    val renderedDtMs = ((frameTimeNanos - lastRenderedFrameNanos) * 1e-6f).coerceIn(1.0f, 250.0f)
                    frameDurationsMs[frameDurCursor] = renderedDtMs
                    frameDurCursor = (frameDurCursor + 1) % frameDurationsMs.size
                    if (validFrameDurCount < frameDurationsMs.size) validFrameDurCount++
                }
                lastRenderedFrameNanos = frameTimeNanos
                if (fpsWindowStartNanos == 0L) fpsWindowStartNanos = frameTimeNanos
                renderedFrames++
                val windowSec = (frameTimeNanos - fpsWindowStartNanos) * 1e-9f
                if (windowSec >= 0.5f) {
                    currentFps = (renderedFrames / windowSec).toInt().coerceIn(1, 240)
                    if (validFrameDurCount > 0) {
                        System.arraycopy(frameDurationsMs, 0, sortedDurationsMs, 0, validFrameDurCount)
                        sortedDurationsMs.sort(0, validFrameDurCount)
                        val p95Idx = (((validFrameDurCount - 1) * 95) / 100).coerceIn(0, validFrameDurCount - 1)
                        currentFrameTimeP95Ms = sortedDurationsMs[p95Idx]
                    }
                    renderedFrames = 0
                    fpsWindowStartNanos = frameTimeNanos
                }
            }
        }

        // 6. Throttled UI HUD snapshot
        uiThrottleAccum += dt
        val hasEvent = telemetry.frameHesoEntries > 0 || telemetry.frameVZoneEntries > 0 ||
            telemetry.frameKruunEntries > 0 || telemetry.frameBumperHits > 0 || telemetry.frameUpperKruunDrops > 0 ||
            telemetry.frameThroughEntries > 0 || telemetry.frameDenchuEntries > 0 ||
            telemetry.frameAttackerEntries > 0 || telemetry.frameLaunches > 0 ||
            loopTriggers.pushPromptStarted || loopTriggers.blackoutTriggered ||
            loopTriggers.gimmickCrashed || loopTriggers.rainbowUpgradeStep || loopTriggers.jackpotWon ||
            loopTriggers.revivalTriggered || loopTriggers.stepUpTriggeredLevel > 0 ||
            loopTriggers.reserveUpgraded || leftShootWarnTriggered
        if (uiThrottleAccum >= 0.05f || hasEvent) {
            uiThrottleAccum = 0f
            onUiSnapshot(
                RenderFrameUiSnapshot(
                    telemetry = telemetry,
                    creditsLong = telemetry.creditsLong,
                    gameLoop = loopState,
                    dataLamp = dataLamp.snapshot,
                    fps = currentFps,
                    frameTimeP95Ms = currentFrameTimeP95Ms,
                    pushScreenX = projectedPushX,
                    pushScreenY = projectedPushY,
                    pushOnScreen = projectedPushVisible,
                    handleScreenX = projectedHandleX,
                    handleScreenY = projectedHandleY,
                    handleOnScreen = projectedHandleVisible,
                    attackerScreenX = projectedAttackerX,
                    attackerScreenY = projectedAttackerY,
                    sandBillX = projectedSandBillX,
                    sandBillY = projectedSandBillY,
                    sandBillVisible = projectedSandBillVisible,
                    sandCardX = projectedSandCardX,
                    sandCardY = projectedSandCardY,
                    sandCardVisible = projectedSandCardVisible,
                    sandLendX = projectedSandLendX,
                    sandLendY = projectedSandLendY,
                    sandLendVisible = projectedSandLendVisible,
                    sandCallX = projectedSandCallX,
                    sandCallY = projectedSandCallY,
                    sandCallVisible = projectedSandCallVisible
                )
            )
        }
    }

    private fun updateDispenseBallStream(dt: Float, tm: com.google.android.filament.TransformManager) {
        for (i in 0 until MAX_DISPENSE_BALLS) {
            val db = dispenseBalls[i]
            if (!db.active) continue
            if (db.delay > 0f) {
                db.delay -= dt
                continue
            }
            db.age += dt
            db.vy -= 4.35f * dt
            db.x += db.vx * dt
            db.y += db.vy * dt
            db.z += db.vz * dt
            if (!db.bounced && db.y <= -0.217f) {
                db.y = -0.217f
                db.vy = kotlin.math.abs(db.vy) * 0.34f + 0.04f
                db.vx *= 0.82f
                db.vz *= 0.45f
                db.bounced = true
            }
            if (db.age >= 0.48f || db.x >= -0.02f || db.y < -0.245f) {
                db.active = false
                if (dispenseBallInScene[i]) {
                    scene.remove(dispenseBallEntities[i])
                    dispenseBallInScene[i] = false
                }
            } else {
                if (!dispenseBallInScene[i]) {
                    scene.addEntity(dispenseBallEntities[i])
                    dispenseBallInScene[i] = true
                }
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, db.x, db.y, db.z)
                Matrix.rotateM(tempMat, 0, (db.age * 720f + i * 37f) % 360f, 0.3f, 0.2f, 1f)
                tm.setTransform(tm.getInstance(dispenseBallEntities[i]), tempMat)
            }
        }
    }

    private fun updatePhysicalDolubakoTowers(
        dt: Float,
        tm: com.google.android.filament.TransformManager,
        heldBalls: Long,
        totalJackpots: Int
    ) {
        // Real Japanese parlor progression: active counter box fills up -> stacks 2-high on dark-walnut
        // counter AND builds under-counter floor aisle dolubako towers as held balls / jackpots grow!
        val boxCountByBalls = when {
            heldBalls >= 15_000L -> 6
            heldBalls >= 10_000L -> 5
            heldBalls >= 6_000L -> 4
            heldBalls >= 3_000L -> 3
            heldBalls >= 1_500L -> 2
            heldBalls >= 250L -> 1
            else -> 0
        }
        val boxCountByHits = (totalJackpots + 1).coerceIn(0, MAX_DOLUBAKO_BOXES)
        val activeBoxes = maxOf(boxCountByBalls, if (totalJackpots > 0) boxCountByHits else 0)
            .coerceIn(0, MAX_DOLUBAKO_BOXES)

        if (activeBoxes != lastDolubakoStyleCount) {
            lastDolubakoStyleCount = activeBoxes
            materials.setDolubakoCrateStyle(activeBoxes)
        }

        // Exact non-clipping parlor coordinates:
        //  0: Counter Left Active Crate (below lower chute, clear of cup holder & lower tray!)
        //  1: Counter Right Crate (beside Box 0, clear of coaster, handle & right divider!)
        //  2: Counter Left 2nd-Tier Stacked Crate (interlocked atop Box 0 at dy = 0.084 * 0.76 = 0.0638m!)
        //  3: Parlor Floor Foot-Bay Crate A (tucked cleanly on carpet under walnut counter!)
        //  4: Parlor Floor Foot-Bay Stacked Crate B (interlocked atop Crate A at dy = 0.084 * 0.94 = 0.0790m!)
        //  5: Counter Right 2nd-Tier Stacked Crate (interlocked atop Box 1!)
        val xs = floatArrayOf(-0.062f, 0.126f, -0.060f, -0.082f, -0.079f, 0.124f)
        val ys = floatArrayOf(-0.412f, -0.412f, -0.3482f, -0.780f, -0.7010f, -0.3482f)
        val zs = floatArrayOf(0.172f, 0.175f, 0.172f, 0.194f, 0.194f, 0.175f)
        val scales = floatArrayOf(0.76f, 0.76f, 0.76f, 0.94f, 0.94f, 0.76f)
        val yaws = floatArrayOf(3.5f, -5.0f, 1.2f, 4.2f, -2.0f, -2.4f)

        for (i in 0 until MAX_DOLUBAKO_BOXES) {
            val shouldShow = i < activeBoxes
            if (shouldShow) {
                if (!dolubakoInScene[i]) {
                    scene.addEntity(dolubakoCrateEntities[i])
                    scene.addEntity(dolubakoMoundEntities[i])
                    dolubakoInScene[i] = true
                    dolubakoPopAnim[i] = 0.08f
                }
                if (dolubakoPopAnim[i] < 1f) {
                    dolubakoPopAnim[i] = (dolubakoPopAnim[i] + dt * 5.2f).coerceAtMost(1f)
                }
                val u = dolubakoPopAnim[i]
                val popEase = if (u >= 1f) 1f else (1f - (1f - u) * (1f - u) * (1f - u)) * (1f + 0.05f * sin(u * PI.toFloat()))
                val s = scales[i] * popEase
                val dropY = (1f - u) * 0.024f

                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, xs[i], ys[i] + dropY, zs[i])
                Matrix.rotateM(tempMat, 0, yaws[i], 0f, 1f, 0f)
                Matrix.scaleM(tempMat, 0, s, s, s)
                tm.setTransform(tm.getInstance(dolubakoCrateEntities[i]), tempMat)

                // Scale ball mound fill smoothly on the newest active crate; full mound on lower crates!
                val fillFrac = when {
                    i < activeBoxes - 1 -> 1.0f
                    i == 0 -> ((heldBalls.coerceAtLeast(250L) - 100L) / 1400f).coerceIn(0.42f, 1.0f)
                    else -> 0.96f
                }
                Matrix.setIdentityM(tempMat, 0)
                Matrix.translateM(tempMat, 0, xs[i], ys[i] + dropY, zs[i])
                Matrix.rotateM(tempMat, 0, yaws[i], 0f, 1f, 0f)
                Matrix.scaleM(tempMat, 0, s, s * fillFrac, s)
                tm.setTransform(tm.getInstance(dolubakoMoundEntities[i]), tempMat)
            } else if (dolubakoInScene[i]) {
                scene.remove(dolubakoCrateEntities[i])
                scene.remove(dolubakoMoundEntities[i])
                dolubakoInScene[i] = false
                dolubakoPopAnim[i] = 0f
            }
        }
    }

    private fun updateTrajectoryGuideArc(
        tm: com.google.android.filament.TransformManager,
        loopState: GameLoopState
    ) {
        val showGuide = trajectoryGuideEnabled &&
            !nailLabMacroOpen &&
            cameraMode != CameraViewMode.SAND_3D &&
            loopState.phase != com.vzone.pachinko.game.SpinPhase.BLACKOUT_FREEZE

        if (!showGuide) {
            for (i in 0 until TRAJECTORY_BEAD_COUNT) {
                if (trajectoryBeadInScene[i]) {
                    scene.remove(trajectoryBeadEntities[i])
                    trajectoryBeadInScene[i] = false
                }
            }
            return
        }

        val p = visualHandlePower.coerceIn(0.08f, 1.0f)
        val isHanemono = isHanemonoBoardMode(currentBoardMode)

        // Color-code guide beads cleanly by real Japanese pachinko aim zone!
        val pulse = 0.88f + 0.12f * sin(elapsedSec * 7.5f)
        when {
            !isHanemono && p >= 0.84f && !loopState.isRightShootPhase ->
                materials.setTrajectoryBeadColor(1.0f, 0.68f, 0.12f, 5.2f * pulse) // Normal-play right-shoot caution amber!
            !isHanemono && p >= 0.84f ->
                materials.setTrajectoryBeadColor(1.0f, 0.18f, 0.62f, 5.6f * pulse) // Right-highway electric magenta!
            isHanemono && p in 0.50f..0.66f ->
                materials.setTrajectoryBeadColor(1.0f, 0.84f, 0.22f, 5.4f * pulse) // Hanemono wing-scoop 24K gold!
            !isHanemono && p in 0.46f..0.62f ->
                materials.setTrajectoryBeadColor(0.14f, 0.96f, 1.0f, 5.4f * pulse) // Bukkomi sweet-spot cyan!
            else ->
                materials.setTrajectoryBeadColor(0.68f, 0.84f, 1.0f, 3.8f * pulse) // Off-band silver-blue!
        }

        // Calibrated 1:1 to verified C++20 ballistics (Choro / Bukkomi / Hanemono / Ten / Right-Highway)
        // staying strictly inside the visible glass portal (clear of outer bezel & central 3D LCD!)
        val wayX: FloatArray
        val wayY: FloatArray
        when {
            !isHanemono && p >= 0.84f -> {
                // Full Right-Shoot Highway arc: left launch exit -> upper dome crown -> upper-right hood -> Through -> Denchu -> Attacker!
                val rSpread = ((p - 0.84f) / 0.16f).coerceIn(0f, 1f) * 0.008f
                wayX = floatArrayOf(-0.166f, -0.144f, -0.088f, 0.000f, 0.095f, 0.144f + rSpread, 0.150f, 0.146f, 0.138f, 0.126f)
                wayY = floatArrayOf(0.320f, 0.398f, 0.442f, 0.456f, 0.438f, 0.398f, 0.352f, 0.278f, 0.222f, 0.146f)
            }
            isHanemono && p in 0.46f..0.72f -> {
                // Hanemono mechanical brass wing scoop -> 3-Hole Kruun V-Zone!
                val shift = (p - 0.58f) * 0.08f
                wayX = floatArrayOf(-0.166f, -0.148f, -0.118f + shift, -0.082f + shift, -0.048f + shift * 0.5f, -0.012f, 0.000f)
                wayY = floatArrayOf(0.318f, 0.390f, 0.428f, 0.408f, 0.365f, 0.305f, 0.262f)
            }
            p < 0.42f -> {
                // Choro / weak left stroke: drops cleanly down far-left lane into left windmill
                val t = ((p - 0.08f) / 0.34f).coerceIn(0f, 1f)
                wayX = floatArrayOf(-0.168f, -0.162f, -0.154f + t * 0.016f, -0.146f + t * 0.014f, -0.136f + t * 0.010f, -0.126f)
                wayY = floatArrayOf(0.305f, 0.355f + t * 0.032f, 0.350f + t * 0.035f, 0.290f, 0.232f, 0.175f)
            }
            p <= 0.66f -> {
                // Bukkomi sweet-spot (50-62%): left exit -> Bukkomi cluster -> Michi slope -> Heso start pocket!
                val t = ((p - 0.42f) / 0.24f).coerceIn(0f, 1f)
                wayX = floatArrayOf(-0.166f, -0.148f, -0.122f + t * 0.016f, -0.116f + t * 0.010f, -0.118f, -0.088f, -0.042f, 0.000f)
                wayY = floatArrayOf(0.318f, 0.392f, 0.426f + t * 0.014f, 0.362f, 0.278f, 0.194f, 0.158f, 0.136f)
            }
            else -> {
                // Ten / upper-crown stroke (66-84%): sweeps over upper crown toward right shoulder split
                val t = ((p - 0.66f) / 0.18f).coerceIn(0f, 1f)
                wayX = floatArrayOf(-0.166f, -0.145f, -0.095f, -0.015f + t * 0.065f, 0.065f + t * 0.070f, 0.115f + t * 0.036f, 0.132f + t * 0.018f)
                wayY = floatArrayOf(0.320f, 0.398f, 0.440f, 0.454f, 0.440f, 0.392f, 0.328f)
            }
        }

        // Uniform arc-length-ish Catmull/piecewise sampling with flowing directional march phase!
        val segCount = wayX.size - 1
        val marchShift = ((elapsedSec * 1.40f) % 1.0f)
        for (i in 0 until TRAJECTORY_BEAD_COUNT) {
            val u = ((i.toFloat() + marchShift) / TRAJECTORY_BEAD_COUNT.toFloat()).coerceIn(0f, 0.9999f)
            val fIdx = u * segCount
            val s0 = fIdx.toInt().coerceIn(0, segCount - 1)
            val frac = (fIdx - s0).coerceIn(0f, 1f)
            // Smooth quadratic blend across consecutive waypoints
            val bx = wayX[s0] + (wayX[s0 + 1] - wayX[s0]) * frac
            val by = wayY[s0] + (wayY[s0 + 1] - wayY[s0]) * frac
            trajSampleX[i] = bx
            trajSampleY[i] = by

            if (!trajectoryBeadInScene[i]) {
                scene.addEntity(trajectoryBeadEntities[i])
                trajectoryBeadInScene[i] = true
            }
            val headBoost = 1.0f - 0.22f * u
            val beadScale = 0.56f * headBoost * (0.90f + 0.12f * sin(elapsedSec * 9.5f - i * 0.45f))
            Matrix.setIdentityM(tempMat, 0)
            Matrix.translateM(tempMat, 0, bx, by, 0.0132f)
            Matrix.scaleM(tempMat, 0, beadScale, beadScale, beadScale)
            tm.setTransform(tm.getInstance(trajectoryBeadEntities[i]), tempMat)
        }
    }

    private fun quatAndTranslationToMat4(
        qx: Float, qy: Float, qz: Float, qw: Float,
        tx: Float, ty: Float, tz: Float,
        out: FloatArray
    ) {
        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy; val wz = qw * qz

        out[0] = 1f - 2f * (yy + zz); out[1] = 2f * (xy + wz); out[2] = 2f * (xz - wy); out[3] = 0f
        out[4] = 2f * (xy - wz); out[5] = 1f - 2f * (xx + zz); out[6] = 2f * (yz + wx); out[7] = 0f
        out[8] = 2f * (xz + wy); out[9] = 2f * (yz - wx); out[10] = 1f - 2f * (xx + yy); out[11] = 0f
        out[12] = tx; out[13] = ty; out[14] = tz; out[15] = 1f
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
