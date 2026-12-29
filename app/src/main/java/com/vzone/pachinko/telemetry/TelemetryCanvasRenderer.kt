package com.vzone.pachinko.telemetry

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.vzone.pachinko.nativebridge.BoardGeometry
import com.vzone.pachinko.nativebridge.SimulationTelemetry
import com.vzone.pachinko.nativebridge.VZoneNative
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full-Screen 60/120fps Hardware-Accelerated Skia 3D CAD Wireframe & Telemetry Dive Renderer
 * for VZone's 3rd venue pillar: `V-METRIC // PROTOCOL-0` (100% original VZone IP).
 *
 * Designed strictly for zero per-frame allocations inside [onDraw]:
 * all [Paint], [Path], [RectF], [FloatArray] projection scratch buffers, and ball trajectory
 * ring buffers are pre-allocated and reused across frames.
 */
class TelemetryCanvasView(context: Context) : View(context) {

    companion object {
        private const val TRAIL_CAPACITY = 20
        private const val MAX_TRACKED_BALLS = VZoneNative.MAX_ACTIVE_BALLS
        private const val MAX_SPARKS = 28

        // Signature architectural monochrome + razor-sharp telemetry accent palette
        private const val COLOR_BG = 0xFF020305.toInt()
        private const val COLOR_WIRE_DIM = 0xFF3E4D5E.toInt()
        private const val COLOR_WIRE_MAIN = 0xFFD9E8F6.toInt()
        private const val COLOR_CYAN = 0xFF32E6FF.toInt()
        private const val COLOR_EMERALD = 0xFF1DF5A2.toInt()
        private const val COLOR_CRIMSON = 0xFFFF2448.toInt()
        private const val COLOR_AMBER = 0xFFFFB830.toInt()
        private const val COLOR_COBALT = 0xFF1A4CFF.toInt()
        private const val COLOR_WHITE = 0xFFF5FAFF.toInt()

        private val TRAIL_PALETTE = intArrayOf(
            COLOR_CYAN,
            COLOR_EMERALD,
            COLOR_AMBER,
            COLOR_WHITE
        )

        private val OVERFLOW_LINES = arrayOf(
            "OVERFLOW 4 // CLEARANCE 0.000",
            "零点収束 // ZERO LOCKED // 480HZ",
            "VECTOR MATRIX SYNC // LATENCY 0.002",
            "PROTOCOL-0 // SIGNAL PURE // 0x7F4A",
            "CONDUIT OPEN // PRESSURE 99.4%",
            "量子乱数 確定 // HASH VERIFIED",
            "BUFFER FLUSH // FRAME LOCKED"
        )
    }

    private class TrackedBall {
        var active = false
        var matchedThisFrame = false
        var lastX = 0f
        var lastY = 0f
        var speedMps = 0f
        var colorIdx = 0
        var head = 0
        var count = 0
        val trailX = FloatArray(TRAIL_CAPACITY)
        val trailY = FloatArray(TRAIL_CAPACITY)
    }

    // Reusable 3D projection & drawing state (zero per-frame allocations!)
    private val camera = TelemetryCamera3D()
    private val pA = FloatArray(4)
    private val pB = FloatArray(4)
    private val pC = FloatArray(4)
    private val pD = FloatArray(4)
    private val reusablePath = Path()
    private val reusableRect = RectF()
    private val trackedBalls = Array(MAX_TRACKED_BALLS) { TrackedBall() }
    private var nextTrailColor = 0

    private var boardGeometry: BoardGeometry? = null
    private var pinFlashLevels = FloatArray(0)

    // Short-lived CAD pin-hit crosshair pings: [x, y, life(0..1), speed]
    private val sparkX = FloatArray(MAX_SPARKS)
    private val sparkY = FloatArray(MAX_SPARKS)
    private val sparkLife = FloatArray(MAX_SPARKS)
    private val sparkSpeed = FloatArray(MAX_SPARKS)
    private var sparkCursor = 0

    // Live per-frame snapshot state pushed from Choreographer loop
    private var snapshot = TelemetrySnapshot()
    private var simTelemetry = SimulationTelemetry()
    private var scatterSectors = FloatArray(6) { 0.30f }
    private var deltaHistory = FloatArray(48) { 0f }
    private var activeBallCount = 0
    private val latestBallCoords = FloatArray(VZoneNative.MAX_ACTIVE_BALLS * VZoneNative.FLOATS_PER_BALL)
    private var handlePower = 0.50f
    private var isShooting = false
    private var elapsedSec = 0f
    private var recoilAmp = 0f
    private var chromaticPulse = 0f
    private var userYawOffset = 0f
    private var userPitchOffset = 0f
    private var fastestBallX = 0f
    private var fastestBallY = 0.27f
    private var fastestBallSpeed = 0f
    private var hasFastestBall = false

    // Reusable Paint instances
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
        strokeJoin = Paint.Join.MITER
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        style = Paint.Style.FILL
    }
    private val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        style = Paint.Style.FILL
    }

    init {
        setBackgroundColor(COLOR_BG)
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setBoardGeometry(geometry: BoardGeometry) {
        boardGeometry = geometry
        pinFlashLevels = FloatArray(geometry.pins.size)
    }

    fun addUserOrbit(deltaYawRad: Float, deltaPitchRad: Float) {
        userYawOffset = (userYawOffset + deltaYawRad).coerceIn(-0.48f, 0.48f)
        userPitchOffset = (userPitchOffset + deltaPitchRad).coerceIn(-0.28f, 0.28f)
    }

    fun triggerRecoil(amount: Float, chromatic: Float = amount) {
        recoilAmp = max(recoilAmp, amount.coerceIn(0f, 1.5f))
        chromaticPulse = max(chromaticPulse, chromatic.coerceIn(0f, 1.5f))
    }

    fun clearTrails() {
        for (tb in trackedBalls) {
            tb.active = false
            tb.count = 0
            tb.head = 0
        }
        sparkLife.fill(0f)
        pinFlashLevels.fill(0f)
        hasFastestBall = false
    }

    fun updateFrameState(
        dt: Float,
        snap: TelemetrySnapshot,
        telemetry: SimulationTelemetry,
        scatter: FloatArray,
        deltaHist: FloatArray,
        ballCount: Int,
        ballBuffer: FloatArray,
        power: Float,
        shooting: Boolean
    ) {
        val safeDt = dt.coerceIn(0.001f, 0.05f)
        elapsedSec += safeDt
        snapshot = snap
        simTelemetry = telemetry
        System.arraycopy(scatter, 0, scatterSectors, 0, min(scatter.size, scatterSectors.size))
        System.arraycopy(deltaHist, 0, deltaHistory, 0, min(deltaHist.size, deltaHistory.size))
        activeBallCount = ballCount.coerceIn(0, MAX_TRACKED_BALLS)
        if (activeBallCount > 0) {
            System.arraycopy(
                ballBuffer,
                0,
                latestBallCoords,
                0,
                activeBallCount * VZoneNative.FLOATS_PER_BALL
            )
        }
        handlePower = power
        isShooting = shooting

        // Exponentially damp camera recoil, chromatic shake, and gentle orbit spring-back
        recoilAmp *= (1f - safeDt * 7.5f).coerceAtLeast(0f)
        chromaticPulse *= (1f - safeDt * 6.0f).coerceAtLeast(0f)
        userYawOffset *= (1f - safeDt * 1.4f).coerceAtLeast(0f)
        userPitchOffset *= (1f - safeDt * 1.4f).coerceAtLeast(0f)

        // Decay pin flashes & impact sparks
        for (i in pinFlashLevels.indices) {
            if (pinFlashLevels[i] > 0f) {
                pinFlashLevels[i] = (pinFlashLevels[i] - safeDt * 3.4f).coerceAtLeast(0f)
            }
        }
        for (i in 0 until MAX_SPARKS) {
            if (sparkLife[i] > 0f) {
                sparkLife[i] = (sparkLife[i] - safeDt * 2.6f).coerceAtLeast(0f)
            }
        }

        // Light up nearest CAD pin on real physical pin collision
        if (telemetry.frameMaxPinImpact >= 0.35f) {
            val ix = telemetry.frameMaxPinImpactX
            val iy = telemetry.frameMaxPinImpactY
            sparkX[sparkCursor] = ix
            sparkY[sparkCursor] = iy
            sparkLife[sparkCursor] = 1f
            sparkSpeed[sparkCursor] = telemetry.frameMaxPinImpact
            sparkCursor = (sparkCursor + 1) % MAX_SPARKS

            val geom = boardGeometry
            if (geom != null && pinFlashLevels.size == geom.pins.size) {
                var bestIdx = -1
                var bestD2 = 0.00055f
                for (i in geom.pins.indices) {
                    val dx = geom.pins[i].x - ix
                    val dy = geom.pins[i].y - iy
                    val d2 = dx * dx + dy * dy
                    if (d2 < bestD2) {
                        bestD2 = d2
                        bestIdx = i
                    }
                }
                if (bestIdx >= 0) {
                    pinFlashLevels[bestIdx] = 1f
                }
            }
        }

        updateTrackedBallTrails(safeDt)
        invalidate()
    }

    private fun updateTrackedBallTrails(dt: Float) {
        for (tb in trackedBalls) tb.matchedThisFrame = false
        hasFastestBall = false
        fastestBallSpeed = 0f

        for (i in 0 until activeBallCount) {
            val base = i * VZoneNative.FLOATS_PER_BALL
            val bx = latestBallCoords[base]
            val by = latestBallCoords[base + 1]

            // Match nearest active tracked slot within 75 mm so trajectories never teleport on ball recycle
            var bestIdx = -1
            var bestDist2 = 0.075f * 0.075f
            for (j in trackedBalls.indices) {
                val tb = trackedBalls[j]
                if (!tb.active || tb.matchedThisFrame) continue
                val dx = bx - tb.lastX
                val dy = by - tb.lastY
                val d2 = dx * dx + dy * dy
                if (d2 < bestDist2) {
                    bestDist2 = d2
                    bestIdx = j
                }
            }

            if (bestIdx >= 0) {
                val tb = trackedBalls[bestIdx]
                tb.matchedThisFrame = true
                val dist = sqrt(bestDist2)
                tb.speedMps = (dist / dt).coerceAtMost(6.5f)
                tb.lastX = bx
                tb.lastY = by
                tb.trailX[tb.head] = bx
                tb.trailY[tb.head] = by
                tb.head = (tb.head + 1) % TRAIL_CAPACITY
                if (tb.count < TRAIL_CAPACITY) tb.count++

                if (tb.speedMps > fastestBallSpeed && by > 0.04f) {
                    fastestBallSpeed = tb.speedMps
                    fastestBallX = bx
                    fastestBallY = by
                    hasFastestBall = true
                }
            } else {
                // Allocate fresh slot
                for (j in trackedBalls.indices) {
                    val tb = trackedBalls[j]
                    if (!tb.active) {
                        tb.active = true
                        tb.matchedThisFrame = true
                        tb.lastX = bx
                        tb.lastY = by
                        tb.speedMps = 0.4f
                        tb.colorIdx = nextTrailColor++ % TRAIL_PALETTE.size
                        tb.head = 1
                        tb.count = 1
                        tb.trailX[0] = bx
                        tb.trailY[0] = by
                        break
                    }
                }
            }
        }

        // Release unmatched balls
        for (tb in trackedBalls) {
            if (tb.active && !tb.matchedThisFrame) {
                tb.active = false
                tb.count = 0
                tb.head = 0
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return
        val dp = resources.displayMetrics.density

        // 0. Pure obsidian void backdrop
        canvas.drawColor(COLOR_BG)

        // Act 3 Sub-phase D: 220ms dead-silent `プツン` blackout singularity
        if (snapshot.silenceBlackout) {
            drawSilenceBlackout(canvas, w, h, dp)
            return
        }

        // Subtle dark architectural registration grid & scanlines
        drawBackdropCadGrid(canvas, w, h, dp)

        // Camera recoil jitter offset
        val shakeX = if (recoilAmp > 0.01f) sin(elapsedSec * 92f) * recoilAmp * 9f * dp else 0f
        val shakeY = if (recoilAmp > 0.01f) cos(elapsedSec * 77f) * recoilAmp * 7f * dp else 0f
        if (shakeX != 0f || shakeY != 0f) {
            canvas.save()
            canvas.translate(shakeX, shakeY)
        }

        // 1. Primary Full-Screen 3D Choreography Layer
        when (snapshot.act) {
            TelemetryAct.CABINET_IDLE, TelemetryAct.SPIN_ACTIVE -> {
                drawCabinetBlueprintAct(canvas, w, h, dp, 1f)
            }
            TelemetryAct.REACH_NODE_DIVE -> {
                val cabAlpha = (1f - snapshot.diveBlend * 1.35f).coerceIn(0f, 1f)
                if (cabAlpha > 0.02f) {
                    drawCabinetBlueprintAct(canvas, w, h, dp, cabAlpha)
                }
                drawReachNodeDiveAct(canvas, w, h, dp)
            }
            TelemetryAct.DOUBLING_STATIC_JACKPOT -> {
                drawDoublingStaticJackpotAct(canvas, w, h, dp)
            }
            TelemetryAct.CONDUIT_PAYOUT_FLIGHT -> {
                drawConduitPayoutFlightAct(canvas, w, h, dp)
            }
            TelemetryAct.HORIZON_RUSH -> {
                drawHorizonRushAct(canvas, w, h, dp)
            }
            TelemetryAct.BRIDGE_SYNC_REACH -> {
                drawBridgeSyncReachAct(canvas, w, h, dp)
            }
        }

        if (shakeX != 0f || shakeY != 0f) {
            canvas.restore()
        }

        // 2. Always-Crisp Instrumentation Overlays (Top-Left Log+Depth, Top-Right Radar+Sparkline)
        drawTelemetryHudOverlays(canvas, w, h, dp)

        // 3. Bottom-Right Live Physical Right-Shoot Schematic during Conduit / Horizon RUSH / Bridge Sync
        if (snapshot.isRightShootPhase) {
            drawMiniRightShootSchematic(canvas, w, h, dp)
        }

        // 4. Chromatic Flash Border Pulse on impacts / slams
        if (chromaticPulse > 0.04f) {
            linePaint.strokeWidth = (2.5f * dp * chromaticPulse).coerceAtLeast(1f)
            linePaint.color = withAlpha(COLOR_CYAN, (chromaticPulse * 150f).toInt())
            canvas.drawRect(3f * dp, 3f * dp, w - 3f * dp, h - 3f * dp, linePaint)
            linePaint.color = withAlpha(COLOR_CRIMSON, (chromaticPulse * 130f).toInt())
            canvas.drawRect(6f * dp, 6f * dp, w - 6f * dp, h - 6f * dp, linePaint)
        }
    }

    // =========================================================================
    // ACT 0 & ACT 1: 3/4 CAD WIREFRAME CABINET + REAL 480HZ PHYSICS TRAILS
    // =========================================================================
    private fun drawCabinetBlueprintAct(canvas: Canvas, w: Float, h: Float, dp: Float, alphaScale: Float) {
        val fovDeg = 44f
        val halfTan = kotlin.math.tan(fovDeg * PI / 360.0).toFloat()
        val focalPx = (h * 0.5f) / halfTan
        // Fit 0.62m wide cabinet cleanly inside 86% of viewport width AND 52% of viewport height
        val depthForW = (focalPx * 0.62f) / (w * 0.86f)
        val depthForH = (focalPx * 0.84f) / (h * 0.56f)
        val baseDepth = max(depthForW, depthForH)

        // Dive zoom punches forward straight toward the glass portal (0, 0.270, 0)
        val dive = snapshot.diveBlend
        val yaw = (0.30f + sin(elapsedSec * 0.34f) * 0.045f + userYawOffset) * (1f - dive)
        val pitch = (0.04f + cos(elapsedSec * 0.28f) * 0.018f + userPitchOffset) * (1f - dive)
        val dist = baseDepth * (1f - dive * 0.82f)

        val targetX = 0f
        val targetY = 0.255f + (1f - dive) * 0.032f // nudges cabinet slightly below top telemetry HUD
        val targetZ = 0f
        val eyeX = targetX + sin(yaw) * dist
        val eyeY = targetY + sin(pitch) * dist * 0.55f
        val eyeZ = targetZ + cos(yaw) * dist

        camera.configure(
            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ,
            targetX = targetX, targetY = targetY, targetZ = targetZ,
            fovVerticalDeg = fovDeg,
            viewportWidth = w, viewportHeight = h
        )

        // 1. 3D CAD Wireframe Cabinet Monolith (chassis, triple glass portal, twin rotary dials)
        val cabEdges = TelemetryWireframeGeometry.cabinetEdges
        for (i in cabEdges.indices) {
            val e = cabEdges[i]
            val (col, widthDp, baseAlpha) = when (e.group) {
                TelemetryWireframeGeometry.GROUP_PORTAL -> Triple(COLOR_CYAN, 1.35f, 190)
                TelemetryWireframeGeometry.GROUP_DIAL -> Triple(COLOR_EMERALD, 1.15f, 185)
                TelemetryWireframeGeometry.GROUP_ACCENT -> Triple(COLOR_WHITE, 1.1f, 165)
                else -> Triple(COLOR_WIRE_MAIN, 1.0f, 128)
            }
            drawProjectedEdge(
                canvas, e.a.x, e.a.y, e.a.z, e.b.x, e.b.y, e.b.z,
                withAlpha(col, (baseAlpha * alphaScale).toInt()),
                widthDp * dp
            )
        }

        // Animated indicator needle on the right 3D wireframe rotary handle dial
        val dialAngle = (-1.9f + handlePower * 3.8f)
        val dialX = 0.168f; val dialY = -0.088f; val dialZ = 0.098f
        drawProjectedEdge(
            canvas, dialX, dialY, dialZ,
            dialX + cos(dialAngle) * 0.036f,
            dialY + sin(dialAngle) * 0.036f,
            dialZ,
            withAlpha(if (isShooting) COLOR_EMERALD else COLOR_AMBER, (240 * alphaScale).toInt()),
            2.2f * dp
        )

        // 2. Real 1:1 C++20 Board Geometry projected onto z = 0 plane
        val geom = boardGeometry
        if (geom != null) {
            // Rails (outer/inner walls + right-highway plastic guides)
            for (r in geom.rails) {
                val isRightLane = r.ax > 0.085f && r.bx > 0.085f
                val col = when {
                    r.kind == 2 && isRightLane -> COLOR_AMBER
                    r.kind == 2 -> COLOR_EMERALD
                    else -> COLOR_WIRE_MAIN
                }
                val a = if (r.kind == 2) 170 else 118
                drawProjectedEdge(
                    canvas, r.ax, r.ay, 0f, r.bx, r.by, 0f,
                    withAlpha(col, (a * alphaScale).toInt()),
                    (if (r.kind == 2) 1.35f else 1.0f) * dp
                )
            }

            // Pockets (Heso = crimson target reticle; Out = dim; Right Attacker/Denchu = amber)
            for (p in geom.pockets) {
                if (!camera.project(p.x, p.y, 0.002f, pA)) continue
                val radPx = (p.radius * pA[3]).coerceAtLeast(3f * dp)
                when (p.kind) {
                    0 -> { // Heso INTAKE
                        val pulse = 0.65f + 0.35f * sin(elapsedSec * 5.2f)
                        linePaint.strokeWidth = 1.6f * dp
                        linePaint.color = withAlpha(COLOR_CRIMSON, ((185 + 70 * pulse) * alphaScale).toInt())
                        canvas.drawCircle(pA[0], pA[1], radPx * 1.15f, linePaint)
                        linePaint.strokeWidth = 0.9f * dp
                        linePaint.color = withAlpha(COLOR_WHITE, (170 * alphaScale).toInt())
                        canvas.drawLine(pA[0] - radPx * 1.8f, pA[1], pA[0] + radPx * 1.8f, pA[1], linePaint)
                        canvas.drawLine(pA[0], pA[1] - radPx * 1.8f, pA[0], pA[1] + radPx * 1.8f, linePaint)
                        // Small CAD tag beside Heso
                        monoPaint.textSize = 8.5f * dp
                        monoPaint.color = withAlpha(COLOR_CRIMSON, (220 * alphaScale).toInt())
                        monoPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText("捕捉口 INTAKE", pA[0], pA[1] + radPx * 2.5f + 6f * dp, monoPaint)
                    }
                    3, 4, 5 -> { // Through / Denchu / Attacker
                        linePaint.strokeWidth = 1.1f * dp
                        linePaint.color = withAlpha(COLOR_AMBER, (145 * alphaScale).toInt())
                        canvas.drawCircle(pA[0], pA[1], radPx, linePaint)
                    }
                    else -> {
                        linePaint.strokeWidth = 0.9f * dp
                        linePaint.color = withAlpha(COLOR_WIRE_DIM, (130 * alphaScale).toInt())
                        canvas.drawCircle(pA[0], pA[1], radPx, linePaint)
                    }
                }
            }

            // Windmills (3-blade wireframe rotors synced to live physics angles)
            for (idx in geom.windmills.indices) {
                val wm = geom.windmills[idx]
                val ang = if (idx == 0) simTelemetry.leftWindmillAngle else simTelemetry.rightWindmillAngle
                for (b in 0 until 3) {
                    val a = ang + b * (2.0 * PI / 3.0).toFloat()
                    drawProjectedEdge(
                        canvas, wm.x, wm.y, 0.004f,
                        wm.x + cos(a) * wm.radius, wm.y + sin(a) * wm.radius, 0.004f,
                        withAlpha(COLOR_EMERALD, (185 * alphaScale).toInt()),
                        1.25f * dp
                    )
                }
            }

            // Brass pins as razor-sharp CAD reticle dots flaring white/amber on real collision!
            for (i in geom.pins.indices) {
                val pin = geom.pins[i]
                if (!camera.project(pin.x, pin.y, 0.005f, pA)) continue
                val flash = if (i < pinFlashLevels.size) pinFlashLevels[i] else 0f
                val r = ((1.35f + flash * 2.2f) * dp).coerceAtLeast(1.3f)
                dotPaint.color = if (flash > 0.15f) {
                    withAlpha(COLOR_WHITE, ((185 + 70 * flash) * alphaScale).toInt())
                } else {
                    withAlpha(COLOR_WIRE_MAIN, (145 * alphaScale).toInt())
                }
                canvas.drawCircle(pA[0], pA[1], r, dotPaint)
                if (flash > 0.25f) {
                    linePaint.strokeWidth = 1.0f * dp
                    linePaint.color = withAlpha(COLOR_CYAN, (flash * 210f * alphaScale).toInt())
                    canvas.drawCircle(pA[0], pA[1], r * 2.6f, linePaint)
                }
            }
        }

        // 3. Giant 3D-Tilted 5x7 Square LED Dot-Matrix Reels centered behind the glass (z = -0.024)
        val reelDigits = snapshot.reelDigits
        val reachHot = (snapshot.reelsLockedMask == 5 || snapshot.fractureIntensity > 0.25f)
        val reelColor = when {
            reachHot -> COLOR_CRIMSON
            snapshot.act == TelemetryAct.SPIN_ACTIVE -> COLOR_CYAN
            else -> COLOR_WHITE
        }
        val reelYs = 0.285f
        val reelXs = floatArrayOf(-0.088f, 0.0f, 0.088f)
        for (r in 0..2) {
            val digitChar = ('0' + reelDigits[r].coerceIn(0, 9))
            val locked = (snapshot.reelsLockedMask and (1 shl r)) != 0
            val col = if (locked && reachHot && r != 1) COLOR_CRIMSON else reelColor
            draw3DDotMatrixChar(
                canvas, digitChar,
                centerX = reelXs[r], centerY = reelYs, centerZ = -0.022f,
                cellW = 0.0135f, cellH = 0.0155f,
                color = withAlpha(col, ((if (locked) 230 else 155) * alphaScale).toInt()),
                glowAlpha = if (locked) (65 * alphaScale).toInt() else 0,
                dp = dp
            )
        }

        // Reserve indicator squares right beneath center reels
        for (i in 0 until TelemetryDiveEngine.MAX_RESERVES) {
            val rx = -0.045f + i * 0.030f
            if (camera.project(rx, 0.195f, -0.010f, pA)) {
                val lit = i < snapshot.reserveCount
                val sz = 3.8f * dp
                if (lit) {
                    fillPaint.color = withAlpha(if (reachHot) COLOR_CRIMSON else COLOR_EMERALD, (235 * alphaScale).toInt())
                    canvas.drawRect(pA[0] - sz, pA[1] - sz, pA[0] + sz, pA[1] + sz, fillPaint)
                } else {
                    linePaint.strokeWidth = 1f * dp
                    linePaint.color = withAlpha(COLOR_WIRE_DIM, (150 * alphaScale).toInt())
                    canvas.drawRect(pA[0] - sz, pA[1] - sz, pA[0] + sz, pA[1] + sz, linePaint)
                }
            }
        }

        // 4. Glass Fracture Cracks (`亀裂 FRACTURE`) radiating across portal when hot/reach!
        if (snapshot.fractureIntensity > 0.05f) {
            drawGlassFractureCracks(canvas, snapshot.fractureIntensity * alphaScale, dp)
        }

        // 5. Real 480 Hz Steel Balls + Multi-Color Glowing Trajectory Ribbons + Live CM Leader Callout
        drawLivePhysicsBallsAndTrails(canvas, dp, alphaScale)

        // 6. Impact crosshair pings
        for (i in 0 until MAX_SPARKS) {
            val life = sparkLife[i]
            if (life <= 0.02f) continue
            if (!camera.project(sparkX[i], sparkY[i], 0.008f, pA)) continue
            val rad = (4f + (1f - life) * 14f) * dp
            linePaint.strokeWidth = 1.1f * dp
            linePaint.color = withAlpha(COLOR_AMBER, (life * 185f * alphaScale).toInt())
            canvas.drawCircle(pA[0], pA[1], rad, linePaint)
        }
    }

    private fun drawGlassFractureCracks(canvas: Canvas, intensity: Float, dp: Float) {
        val cx = 0f; val cy = 0.270f; val cz = 0.026f
        val rays = 7
        for (i in 0 until rays) {
            val baseAng = i * (2.0 * PI / rays).toFloat() + 0.31f
            var px = cx; var py = cy
            val segs = 4
            for (s in 1..segs) {
                val r = (0.045f * s) * (0.65f + 0.35f * intensity)
                val jitter = sin(i * 7.3f + s * 3.1f) * 0.22f
                val nx = cx + cos(baseAng + jitter) * r
                val ny = cy + sin(baseAng + jitter) * r
                drawProjectedEdge(
                    canvas, px, py, cz, nx, ny, cz,
                    withAlpha(COLOR_WHITE, (intensity * 230f).toInt()),
                    (1.5f - s * 0.2f).coerceAtLeast(0.7f) * dp
                )
                px = nx; py = ny
            }
        }
        if (camera.project(0.08f, 0.39f, cz, pA)) {
            boldPaint.textSize = 10f * dp
            boldPaint.color = withAlpha(COLOR_CRIMSON, (intensity * 245f).toInt())
            boldPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("亀裂 FRACTURE", pA[0], pA[1], boldPaint)
        }
    }

    private fun drawLivePhysicsBallsAndTrails(canvas: Canvas, dp: Float, alphaScale: Float) {
        for (tb in trackedBalls) {
            if (!tb.active || tb.count < 1) continue
            val trailColor = TRAIL_PALETTE[tb.colorIdx]
            // Glowing segmented trajectory ribbon
            if (tb.count >= 2) {
                val oldest = (tb.head - tb.count + TRAIL_CAPACITY) % TRAIL_CAPACITY
                for (k in 0 until tb.count - 1) {
                    val idx0 = (oldest + k) % TRAIL_CAPACITY
                    val idx1 = (oldest + k + 1) % TRAIL_CAPACITY
                    val frac = (k + 1).toFloat() / tb.count.toFloat()
                    val alpha = (frac * frac * 225f * alphaScale).toInt().coerceIn(0, 255)
                    drawProjectedEdge(
                        canvas,
                        tb.trailX[idx0], tb.trailY[idx0], 0.008f,
                        tb.trailX[idx1], tb.trailY[idx1], 0.008f,
                        withAlpha(trailColor, alpha),
                        (0.9f + frac * 1.9f) * dp
                    )
                }
            }

            // Crisp luminous steel ball core + halo ring
            if (camera.project(tb.lastX, tb.lastY, 0.008f, pA)) {
                val rPx = (0.0055f * pA[3]).coerceIn(3.5f * dp, 11f * dp)
                dotPaint.color = withAlpha(trailColor, (75 * alphaScale).toInt())
                canvas.drawCircle(pA[0], pA[1], rPx * 1.85f, dotPaint)
                dotPaint.color = withAlpha(COLOR_WHITE, (248 * alphaScale).toInt())
                canvas.drawCircle(pA[0], pA[1], rPx, dotPaint)
                linePaint.strokeWidth = 1.0f * dp
                linePaint.color = withAlpha(trailColor, (220 * alphaScale).toInt())
                canvas.drawCircle(pA[0], pA[1], rPx * 1.25f, linePaint)
            }
        }

        // Live CAD distance/velocity callout leader attached to the fastest active steel ball!
        if (hasFastestBall && camera.project(fastestBallX, fastestBallY, 0.010f, pA)) {
            val bx = pA[0]; val by = pA[1]
            val dir = if (fastestBallX >= 0f) 1f else -1f
            val lx = bx + dir * 28f * dp
            val ly = by - 22f * dp
            linePaint.strokeWidth = 1.0f * dp
            linePaint.color = withAlpha(COLOR_CYAN, (215 * alphaScale).toInt())
            canvas.drawLine(bx, by, lx, ly, linePaint)
            canvas.drawLine(lx, ly, lx + dir * 48f * dp, ly, linePaint)

            val distCm = hypot(fastestBallX, fastestBallY - 0.14f) * 100f
            monoPaint.textSize = 9.2f * dp
            monoPaint.color = withAlpha(COLOR_WHITE, (235 * alphaScale).toInt())
            monoPaint.textAlign = if (dir > 0f) Paint.Align.LEFT else Paint.Align.RIGHT
            canvas.drawText(
                String.format("%.1f CM", distCm),
                lx + dir * 4f * dp,
                ly - 4f * dp,
                monoPaint
            )
            monoPaint.textSize = 7.6f * dp
            monoPaint.color = withAlpha(COLOR_CYAN, (195 * alphaScale).toInt())
            canvas.drawText(
                String.format("%.2f M/S", fastestBallSpeed),
                lx + dir * 4f * dp,
                ly + 9f * dp,
                monoPaint
            )
        }
    }

    // =========================================================================
    // ACT 2: REACH NODE DIVE -> 3D POLYHEDRON CAGE -> RED CALIPER -> `押 PUSH`
    // =========================================================================
    private fun drawReachNodeDiveAct(canvas: Canvas, w: Float, h: Float, dp: Float) {
        val u = snapshot.actProgress.coerceIn(0f, 1f)
        val dive = snapshot.diveBlend
        val flyZ = 0.25f - u * 1.95f
        val orbitAngle = elapsedSec * 0.42f + u * 1.4f
        val eyeX = sin(orbitAngle) * (0.28f * (1f - u * 0.4f)) + userYawOffset * 0.5f
        val eyeY = 0.270f + cos(orbitAngle * 0.8f) * 0.14f + userPitchOffset * 0.35f
        val eyeZ = flyZ + 0.65f
        val targetZ = flyZ - 0.85f

        camera.configure(
            eyeX = eyeX, eyeY = eyeY, eyeZ = eyeZ,
            targetX = 0f, targetY = 0.270f, targetZ = targetZ,
            fovVerticalDeg = 54f,
            viewportWidth = w, viewportHeight = h,
            rollRad = sin(elapsedSec * 0.9f) * 0.07f * dive
        )

        // 1. 3D Spatial Node Network & Glowing Trajectory Arcs
        val nodes = TelemetryWireframeGeometry.spatialNodes
        val links = TelemetryWireframeGeometry.spatialNetLinks
        for (i in links.indices) {
            val (ia, ib) = links[i]
            val a = nodes[ia].pos
            val b = nodes[ib].pos
            val accent = if (i % 5 == 0) COLOR_AMBER else if (i % 3 == 0) COLOR_EMERALD else COLOR_CYAN
            drawProjectedEdge(
                canvas, a.x, a.y, a.z, b.x, b.y, b.z,
                withAlpha(accent, (125 * dive).toInt()),
                1.1f * dp
            )
        }
        // Spatial node reticles + tags
        for (n in nodes) {
            if (!camera.project(n.pos.x, n.pos.y, n.pos.z, pA)) continue
            val depthAlpha = (1f - (pA[2] / 3.2f)).coerceIn(0.18f, 1f) * dive
            val col = when (n.accentKind) {
                3 -> COLOR_CRIMSON
                2 -> COLOR_EMERALD
                1 -> COLOR_AMBER
                else -> COLOR_CYAN
            }
            val rPx = (0.011f * pA[3]).coerceIn(2.5f * dp, 12f * dp)
            linePaint.strokeWidth = 1.2f * dp
            linePaint.color = withAlpha(col, (220 * depthAlpha).toInt())
            canvas.drawCircle(pA[0], pA[1], rPx, linePaint)
            dotPaint.color = withAlpha(COLOR_WHITE, (230 * depthAlpha).toInt())
            canvas.drawCircle(pA[0], pA[1], rPx * 0.35f, dotPaint)
            if (pA[2] < 1.85f && (n.id % 3 == 0 || n.accentKind == 3)) {
                monoPaint.textSize = (8.0f * dp).coerceAtLeast(10f)
                monoPaint.color = withAlpha(col, (210 * depthAlpha).toInt())
                monoPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(n.label, pA[0] + rPx + 4f * dp, pA[1] + 3f * dp, monoPaint)
            }
        }

        // 2. Sub-phase B (u >= 0.34): Rotating 3D Icosahedron + Counter-Rotating Octahedron Cage + Crimson Calipers!
        if (u >= 0.34f) {
            val polyAlpha = ((u - 0.34f) / 0.18f).coerceIn(0f, 1f)
            val radius = min(w, h) * 0.27f
            val rotY = elapsedSec * 1.15f
            val rotX = elapsedSec * 0.72f
            drawScreenPolyhedron(
                canvas, TelemetryWireframeGeometry.icosahedronEdges,
                cx = w * 0.5f, cy = h * 0.52f, radiusPx = radius,
                rotX = rotX, rotY = rotY,
                color = withAlpha(COLOR_CYAN, (215 * polyAlpha).toInt()),
                strokePx = 1.55f * dp, chromaticPx = (1.6f + chromaticPulse * 3f) * dp
            )
            drawScreenPolyhedron(
                canvas, TelemetryWireframeGeometry.octahedronEdges,
                cx = w * 0.5f, cy = h * 0.52f, radiusPx = radius * 0.58f,
                rotX = -rotX * 1.4f, rotY = -rotY * 1.3f,
                color = withAlpha(COLOR_CRIMSON, (225 * polyAlpha).toInt()),
                strokePx = 1.45f * dp, chromaticPx = 1.2f * dp
            )

            // Red CAD laser cross-section caliper sweep (`CUT 05/09 · 4309.3`)
            val cutY = h * (0.40f + 0.24f * sin(elapsedSec * 3.1f))
            linePaint.strokeWidth = 1.4f * dp
            linePaint.color = withAlpha(COLOR_CRIMSON, (220 * polyAlpha).toInt())
            canvas.drawLine(w * 0.08f, cutY, w * 0.92f, cutY, linePaint)
            linePaint.strokeWidth = 0.8f * dp
            linePaint.color = withAlpha(COLOR_CRIMSON, (130 * polyAlpha).toInt())
            canvas.drawLine(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.76f, linePaint)

            val cutStep = (1 + (u * 9f).toInt()).coerceIn(1, 9)
            monoPaint.textSize = 10.5f * dp
            monoPaint.color = withAlpha(COLOR_CRIMSON, (240 * polyAlpha).toInt())
            monoPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(
                String.format("CUT %02d/09 · %.1f", cutStep, 4120f + u * 380f),
                w * 0.91f,
                cutY - 5f * dp,
                monoPaint
            )
        }

        // 3. Giant Flanking Left/Right Dot-Matrix Reach Reels (`7` ... `7`)
        val leftChar = ('0' + snapshot.reelDigits[0].coerceIn(0, 9))
        val rightChar = ('0' + snapshot.reelDigits[2].coerceIn(0, 9))
        val cellPx = w * 0.032f
        drawScreenDotMatrixChar(canvas, leftChar, w * 0.17f, h * 0.52f, cellPx, withAlpha(COLOR_WHITE, 235), COLOR_CYAN, dp)
        drawScreenDotMatrixChar(canvas, rightChar, w * 0.83f, h * 0.52f, cellPx, withAlpha(COLOR_WHITE, 235), COLOR_CYAN, dp)

        // 4. Center Top Remaining Node Countdown (`残 NODE 17.00 -> 0.20`)
        boldPaint.textSize = 11f * dp
        boldPaint.color = COLOR_CYAN
        boldPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("経路網 // NODE CONVERGENCE", w * 0.5f, h * 0.305f, boldPaint)

        boldPaint.textSize = 28f * dp
        boldPaint.color = if (snapshot.remainingNodesFloat < 1.5f) COLOR_CRIMSON else COLOR_WHITE
        canvas.drawText(
            String.format("残 NODE %.2f", snapshot.remainingNodesFloat),
            w * 0.5f,
            h * 0.348f,
            boldPaint
        )

        // 5. Sub-phase C (u >= 0.62): Millimeter Distance Ruler & Stark Crimson `[ 押 PUSH ]` Climax!
        if (u >= 0.62f) {
            val rulerAlpha = ((u - 0.62f) / 0.14f).coerceIn(0f, 1f)
            val rulerY = h * 0.72f
            val xL = w * 0.12f
            val xR = w * 0.88f
            linePaint.strokeWidth = 1.2f * dp
            linePaint.color = withAlpha(COLOR_WHITE, (205 * rulerAlpha).toInt())
            canvas.drawLine(xL, rulerY, xR, rulerY, linePaint)

            for (t in 0..20) {
                val frac = t / 20f
                val tx = xL + (xR - xL) * frac
                val major = (t % 4 == 0)
                val tickH = (if (major) 12f else 6f) * dp
                canvas.drawLine(tx, rulerY - tickH * 0.5f, tx, rulerY + tickH * 0.5f, linePaint)
                if (major) {
                    monoPaint.textSize = 8.5f * dp
                    monoPaint.color = withAlpha(COLOR_WHITE, (185 * rulerAlpha).toInt())
                    monoPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText(String.format("%.2f", 0.20f - frac * 0.20f), tx, rulerY + 16f * dp, monoPaint)
                }
            }

            // Sliding crimson vernier needle
            val needleFrac = (1f - snapshot.caliperMm / 0.20f).coerceIn(0f, 1f)
            val nx = xL + (xR - xL) * needleFrac
            linePaint.strokeWidth = 2.4f * dp
            linePaint.color = COLOR_CRIMSON
            canvas.drawLine(nx, rulerY - 18f * dp, nx, rulerY + 18f * dp, linePaint)
            monoPaint.textSize = 10f * dp
            monoPaint.color = COLOR_CRIMSON
            monoPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(String.format("%.2f MM", snapshot.caliperMm), nx, rulerY - 24f * dp, monoPaint)
        }

        if (snapshot.pushPromptActive) {
            drawPushPromptBox(canvas, w * 0.5f, h * 0.80f, dp)
        }
    }

    // =========================================================================
    // ACT 3: RADIAL WEB -> `倍加 DOUBLING (1..16)` -> `砂嵐 STATIC` OVERFLOW
    // =========================================================================
    private fun drawDoublingStaticJackpotAct(canvas: Canvas, w: Float, h: Float, dp: Float) {
        val u = snapshot.actProgress.coerceIn(0f, 1f)
        val cx = w * 0.5f
        val cy = h * 0.50f
        val winDigit = ('0' + snapshot.reelDigits[1].coerceIn(0, 9))

        when {
            // Sub-phase A (0.00..0.16): Radial emerald/white constellation burst
            u < 0.16f -> {
                val p = (u / 0.16f).coerceIn(0f, 1f)
                val spokes = 24
                for (i in 0 until spokes) {
                    val ang = i * (2.0 * PI / spokes).toFloat() + elapsedSec * 0.6f
                    val r0 = 36f * dp
                    val r1 = (w * 0.65f) * p
                    linePaint.strokeWidth = (if (i % 3 == 0) 1.7f else 0.9f) * dp
                    linePaint.color = withAlpha(if (i % 2 == 0) COLOR_EMERALD else COLOR_WHITE, (220 * p).toInt())
                    canvas.drawLine(cx + cos(ang) * r0, cy + sin(ang) * r0, cx + cos(ang) * r1, cy + sin(ang) * r1, linePaint)
                }
                // Giant triple locked dot-matrix numerals
                val cell = w * 0.036f
                drawScreenDotMatrixChar(canvas, winDigit, cx - w * 0.25f, cy, cell, COLOR_WHITE, COLOR_EMERALD, dp)
                drawScreenDotMatrixChar(canvas, winDigit, cx, cy, cell * 1.15f, COLOR_EMERALD, COLOR_WHITE, dp)
                drawScreenDotMatrixChar(canvas, winDigit, cx + w * 0.25f, cy, cell, COLOR_WHITE, COLOR_EMERALD, dp)
            }

            // Sub-phase B (0.16..0.46): `倍加 DOUBLING` (1 -> 2 -> 4 -> 8 -> 16)
            u < 0.46f -> {
                val p = ((u - 0.16f) / 0.30f).coerceIn(0f, 1f)
                val shells = snapshot.doublingCount.coerceIn(1, 16)
                val maxLayers = min(shells, 12)
                for (layer in maxLayers downTo 1) {
                    val frac = layer.toFloat() / maxLayers.toFloat()
                    val scale = 0.55f + frac * 1.85f
                    val cell = w * 0.042f * scale
                    val jitterX = sin(elapsedSec * 28f + layer) * 6f * dp * frac
                    val jitterY = cos(elapsedSec * 24f + layer) * 4f * dp * frac
                    val col = when (layer % 3) {
                        0 -> COLOR_CYAN
                        1 -> COLOR_EMERALD
                        else -> COLOR_CRIMSON
                    }
                    val alpha = ((1f - frac * 0.68f) * 235f).toInt().coerceIn(45, 240)
                    drawScreenDotMatrixChar(
                        canvas, winDigit,
                        cx + jitterX, cy + jitterY, cell,
                        withAlpha(col, alpha), 0, dp
                    )
                }
                drawScreenDotMatrixChar(canvas, winDigit, cx, cy, w * 0.046f, COLOR_WHITE, COLOR_EMERALD, dp)

                // Doubling telemetry banner & timeline rail
                boldPaint.textSize = 15f * dp
                boldPaint.color = COLOR_EMERALD
                boldPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("倍加 DOUBLING ×${snapshot.doublingCount}", cx, h * 0.322f, boldPaint)

                val barL = w * 0.12f; val barR = w * 0.88f; val barY = h * 0.78f
                linePaint.strokeWidth = 2f * dp
                linePaint.color = withAlpha(COLOR_WIRE_DIM, 180)
                canvas.drawLine(barL, barY, barR, barY, linePaint)
                linePaint.color = COLOR_EMERALD
                canvas.drawLine(barL, barY, barL + (barR - barL) * p, barY, linePaint)
                monoPaint.textSize = 9.5f * dp
                monoPaint.color = COLOR_WHITE
                monoPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("1  →  2  →  4  →  8  →  16", cx, barY + 18f * dp, monoPaint)
            }

            // Sub-phase C (0.46..0.86): Monochrome/cobalt/crimson `砂嵐 STATIC // OVERFLOW 4` Databend!
            u < 0.86f -> {
                val frameSeed = (elapsedSec * 36f).toInt()
                // 1. Vertical high-contrast barcode test stripes (monochrome / cobalt / crimson)
                val stripes = 36
                val stripeW = w / stripes
                for (i in 0 until stripes) {
                    val hash = ((i * 73856093) xor (frameSeed * 19349663)) and 0xFF
                    if (hash < 92) {
                        fillPaint.color = when {
                            hash < 24 -> withAlpha(COLOR_COBALT, 185)
                            hash < 44 -> withAlpha(COLOR_CRIMSON, 175)
                            else -> withAlpha(COLOR_WHITE, 120 + (hash and 63))
                        }
                        canvas.drawRect(i * stripeW, 0f, (i + 1) * stripeW, h, fillPaint)
                    }
                }

                // 2. Dense horizontal static-snow glitch blocks (batched crisp rectangles)
                val rows = 44
                val rowH = h / rows
                for (r in 0 until rows) {
                    val h1 = ((r * 83492791) xor (frameSeed * 297121507))
                    val x0 = ((h1 ushr 4) and 0xFF) / 255f * w
                    val bw = (0.12f + (((h1 ushr 12) and 0x7F) / 127f) * 0.45f) * w
                    fillPaint.color = when (abs(h1) % 5) {
                        0 -> withAlpha(COLOR_WHITE, 210)
                        1 -> withAlpha(COLOR_CRIMSON, 200)
                        2 -> withAlpha(COLOR_COBALT, 190)
                        else -> withAlpha(0xFF000000.toInt(), 210)
                    }
                    canvas.drawRect(x0, r * rowH, min(w, x0 + bw), (r + 1) * rowH - dp, fillPaint)
                }

                // 3. Giant angled scrolling terminal overflow logs!
                canvas.save()
                canvas.rotate(-14f, cx, cy)
                boldPaint.textSize = 20f * dp
                boldPaint.textAlign = Paint.Align.LEFT
                val scrollShift = (elapsedSec * 240f * dp) % (w * 1.1f)
                for (li in OVERFLOW_LINES.indices) {
                    val ly = h * 0.24f + li * 48f * dp
                    val lx = -w * 0.2f + ((li * 97f * dp + scrollShift) % (w * 0.7f)) - w * 0.15f
                    boldPaint.color = if (li % 2 == 0) withAlpha(COLOR_WHITE, 230) else withAlpha(COLOR_CYAN, 215)
                    canvas.drawText(OVERFLOW_LINES[li], lx, ly, boldPaint)
                }
                canvas.restore()

                // 4. Chromatic-sheared giant winning dot-matrix numeral punching through the static!
                val shear = (8f + 10f * sin(elapsedSec * 61f)) * dp
                val cell = w * 0.056f
                drawScreenDotMatrixChar(canvas, winDigit, cx - shear, cy, cell, withAlpha(COLOR_CYAN, 225), 0, dp)
                drawScreenDotMatrixChar(canvas, winDigit, cx + shear, cy, cell, withAlpha(COLOR_CRIMSON, 225), 0, dp)
                drawScreenDotMatrixChar(canvas, winDigit, cx, cy, cell, COLOR_WHITE, 0, dp)

                // Stark centered black/white plate
                reusableRect.set(cx - 120f * dp, h * 0.75f - 18f * dp, cx + 120f * dp, h * 0.75f + 18f * dp)
                fillPaint.color = 0xEE000000.toInt()
                canvas.drawRect(reusableRect, fillPaint)
                linePaint.strokeWidth = 1.5f * dp
                linePaint.color = COLOR_CRIMSON
                canvas.drawRect(reusableRect, linePaint)
                boldPaint.textSize = 14f * dp
                boldPaint.color = COLOR_WHITE
                boldPaint.textAlign = Paint.Align.CENTER
                canvas.drawText("砂嵐 STATIC // OVERFLOW 4", cx, h * 0.75f + 5f * dp, boldPaint)
            }

            // Sub-phase E (0.935..1.00): Pure white-emerald convergence flash opening Conduit!
            else -> {
                val p = ((u - 0.935f) / 0.065f).coerceIn(0f, 1f)
                canvas.drawColor(withAlpha(COLOR_WHITE, ((1f - p * 0.35f) * 255f).toInt()))
                dotPaint.color = COLOR_EMERALD
                canvas.drawCircle(cx, cy, w * (0.12f + p * 0.7f), dotPaint)
            }
        }
    }

    private fun drawSilenceBlackout(canvas: Canvas, w: Float, h: Float, dp: Float) {
        canvas.drawColor(0xFF000000.toInt())
        val pulse = 0.5f + 0.5f * sin(elapsedSec * 24f)
        dotPaint.color = withAlpha(COLOR_WHITE, (180 + 75 * pulse).toInt())
        canvas.drawCircle(w * 0.5f, h * 0.5f, 2.2f * dp, dotPaint)
        linePaint.strokeWidth = 0.8f * dp
        linePaint.color = withAlpha(COLOR_WHITE, 95)
        canvas.drawLine(w * 0.5f - 28f * dp, h * 0.5f, w * 0.5f + 28f * dp, h * 0.5f, linePaint)
    }

    // =========================================================================
    // ACT 4: FIRST-PERSON CONDUIT FLIGHT -> `門 GATE 99%` -> `R U S H` SLAM
    // =========================================================================
    private fun drawConduitPayoutFlightAct(canvas: Canvas, w: Float, h: Float, dp: Float) {
        val cx = w * 0.5f
        val cy = h * 0.50f
        val stageIdx = snapshot.conduitStageIndex.coerceIn(0, 3)
        val stageColor = when (stageIdx) {
            0 -> COLOR_WHITE
            1 -> COLOR_CYAN
            2 -> COLOR_EMERALD
            else -> COLOR_AMBER
        }
        val stageTitle = when (stageIdx) {
            0 -> "00 地表 // SURFACE"
            1 -> "06 導管層 // CONDUIT"
            2 -> "A6 電光筒 // LED TUBE"
            else -> "A7 軌条 // RAILWAY"
        }

        // 1. High-speed receding concentric 3D portal rings + infinite perspective canyon rails!
        val ringCount = 18
        val speed = 2.6f
        val maxR = max(w, h) * 0.72f
        for (i in 0 until ringCount) {
            val zNorm = ((i.toFloat() / ringCount) + (elapsedSec * speed) % (1f / ringCount)) % 1f
            // Perspective projection 1/z curve so rings accelerate dramatically toward edges
            val invZ = 1f / (0.14f + (1f - zNorm) * 2.4f)
            val r = (invZ * maxR * 0.22f).coerceIn(6f * dp, maxR)
            val alpha = (zNorm * zNorm * 230f).toInt().coerceIn(22, 235)
            linePaint.strokeWidth = (0.8f + zNorm * 1.8f) * dp
            linePaint.color = withAlpha(stageColor, alpha)
            canvas.drawCircle(cx, cy, r, linePaint)

            // Railway sleepers / canyon struts in lower half for A7 RAILWAY depth feel
            if (stageIdx >= 2 && i % 2 == 0) {
                val yRail = cy + r * 0.62f
                val halfSpan = r * 0.72f
                linePaint.color = withAlpha(COLOR_CYAN, (alpha * 0.75f).toInt())
                canvas.drawLine(cx - halfSpan, yRail, cx + halfSpan, yRail, linePaint)
            }
        }

        // 16 radial tunnel guide vectors + streaking perspective spheres
        for (k in 0 until 16) {
            val ang = k * (2.0 * PI / 16.0).toFloat() + elapsedSec * 0.22f
            val c = cos(ang); val s = sin(ang)
            linePaint.strokeWidth = 0.85f * dp
            linePaint.color = withAlpha(stageColor, 85)
            canvas.drawLine(cx + c * 22f * dp, cy + s * 22f * dp, cx + c * maxR, cy + s * maxR, linePaint)

            // Streaking steel ball / energy sphere rushing out of the conduit
            val pFrac = ((elapsedSec * 1.45f + k * 0.19f) % 1f)
            val sr = (20f * dp) + pFrac * pFrac * maxR * 0.85f
            val bx = cx + c * sr
            val by = cy + s * sr
            dotPaint.color = withAlpha(COLOR_WHITE, (pFrac * 240f).toInt())
            canvas.drawCircle(bx, by, (1.5f + pFrac * 4.5f) * dp, dotPaint)
        }

        // 2. Final Climax: `門 GATE 99%` -> `-6 MM` -> `R` Particle Burst -> Full-Screen `R U S H` Slam!
        val gatePhase = snapshot.gateSlamPhase
        if (gatePhase > 0.001f) {
            when {
                gatePhase < 0.38f -> {
                    boldPaint.textSize = 30f * dp
                    boldPaint.color = COLOR_CRIMSON
                    boldPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText("門 GATE 99%", cx, cy - 38f * dp, boldPaint)
                    monoPaint.textSize = 15f * dp
                    monoPaint.color = COLOR_WHITE
                    canvas.drawText("-6 MM // CLEARANCE LOCK", cx, cy + 4f * dp, monoPaint)
                    drawPushPromptBox(canvas, cx, cy + 88f * dp, dp)
                }
                gatePhase < 0.62f -> {
                    val p = ((gatePhase - 0.38f) / 0.24f).coerceIn(0f, 1f)
                    drawScreenDotMatrixChar(
                        canvas, 'R', cx, cy,
                        w * (0.055f + p * 0.04f),
                        withAlpha(COLOR_WHITE, ((1f - p * 0.55f) * 255f).toInt()),
                        COLOR_EMERALD, dp
                    )
                    // Radial particle explosion ring
                    for (k in 0 until 48) {
                        val a = k * (2.0 * PI / 48.0).toFloat()
                        val pr = (30f + p * w * 0.45f)
                        dotPaint.color = if (k % 2 == 0) COLOR_EMERALD else COLOR_CYAN
                        canvas.drawCircle(cx + cos(a) * pr, cy + sin(a) * pr, (3.2f * (1f - p * 0.5f)) * dp, dotPaint)
                    }
                }
                else -> {
                    // Full-screen chromatic-aberration `R U S H` glitch slam!
                    val shear = (7f + 7f * sin(elapsedSec * 68f)) * dp
                    val cell = w * 0.036f
                    val chars = charArrayOf('R', 'U', 'S', 'H')
                    val spacing = w * 0.21f
                    val startX = cx - spacing * 1.5f
                    for (ci in chars.indices) {
                        val x = startX + ci * spacing
                        drawScreenDotMatrixChar(canvas, chars[ci], x - shear, cy, cell, withAlpha(COLOR_CYAN, 230), 0, dp)
                        drawScreenDotMatrixChar(canvas, chars[ci], x + shear, cy, cell, withAlpha(COLOR_CRIMSON, 230), 0, dp)
                        drawScreenDotMatrixChar(canvas, chars[ci], x, cy, cell, COLOR_WHITE, 0, dp)
                    }
                    boldPaint.textSize = 15f * dp
                    boldPaint.color = COLOR_EMERALD
                    boldPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText("05 事象地平 // EVENT HORIZON 突入!!", cx, cy + 92f * dp, boldPaint)
                }
            }
            return
        }

        // 3. Giant Central Glowing Dot-Matrix Payout Odometer (`放出許可 1500 PCS`)
        boldPaint.textSize = 12f * dp
        boldPaint.color = stageColor
        boldPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(stageTitle, cx, h * 0.318f, boldPaint)

        val earnedStr = snapshot.payoutEarned.toString()
        val cellPx = (w * 0.034f).coerceAtMost(w * 0.14f / max(1, earnedStr.length))
        val charStep = cellPx * 6.2f
        val startX = cx - (earnedStr.length - 1) * charStep * 0.5f
        for (i in earnedStr.indices) {
            drawScreenDotMatrixChar(
                canvas, earnedStr[i],
                startX + i * charStep, cy,
                cellPx, COLOR_WHITE, stageColor, dp
            )
        }

        // Payout progress bar + round counter
        val barL = w * 0.16f; val barR = w * 0.84f; val barY = cy + 84f * dp
        val frac = (snapshot.payoutEarned.toFloat() / max(1, snapshot.payoutTarget)).coerceIn(0f, 1f)
        linePaint.strokeWidth = 3f * dp
        linePaint.color = withAlpha(COLOR_WIRE_DIM, 180)
        canvas.drawLine(barL, barY, barR, barY, linePaint)
        linePaint.color = COLOR_EMERALD
        canvas.drawLine(barL, barY, barL + (barR - barL) * frac, barY, linePaint)

        boldPaint.textSize = 12f * dp
        boldPaint.color = COLOR_WHITE
        boldPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            "放出許可 ${snapshot.payoutEarned} / ${snapshot.payoutTarget} PCS   ROUND ${snapshot.payoutRound}/${snapshot.payoutMaxRounds}",
            cx,
            barY + 22f * dp,
            boldPaint
        )
        monoPaint.textSize = 10f * dp
        monoPaint.color = COLOR_AMBER
        monoPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("▶▶ 右打ち RIGHT CONDUIT 継続 ▶▶", cx, barY + 42f * dp, monoPaint)
    }

    // =========================================================================
    // ACT 5: `05 事象地平 HORIZON` — 720-PARTICLE ROTATING 3D EVENT HORIZON TORUS
    // =========================================================================
    private fun drawHorizonRushAct(canvas: Canvas, w: Float, h: Float, dp: Float) {
        camera.configure(
            eyeX = sin(elapsedSec * 0.25f) * 0.22f + userYawOffset * 0.6f,
            eyeY = 0.24f + cos(elapsedSec * 0.19f) * 0.10f + userPitchOffset * 0.4f,
            eyeZ = 1.68f,
            targetX = 0f, targetY = 0f, targetZ = 0f,
            fovVerticalDeg = 48f,
            viewportWidth = w, viewportHeight = h
        )

        // 1. Rotating 720-Particle 3D Event Horizon Torus (R = 0.54m, r = 0.21m, tilted 26°)
        val particles = TelemetryWireframeGeometry.horizonParticles
        val majorR = 0.54f
        val minorR = 0.21f
        val tiltX = 0.46f + sin(elapsedSec * 0.22f) * 0.08f
        val cosTilt = cos(tiltX); val sinTilt = sin(tiltX)
        val rotZ = elapsedSec * 0.18f
        val cosRot = cos(rotZ); val sinRot = sin(rotZ)

        for (i in particles.indices) {
            val pt = particles[i]
            val u = pt.u0 + elapsedSec * pt.speedU
            val v = pt.v0 + elapsedSec * pt.speedV
            val tube = minorR + pt.radialJitter
            val ringR = majorR + tube * cos(v)
            val lx = ringR * cos(u)
            val ly = ringR * sin(u)
            val lz = tube * sin(v)

            // Rotate in XY then tilt X for majestic event-horizon vortex silhouette
            val rx = lx * cosRot - ly * sinRot
            val ry0 = lx * sinRot + ly * cosRot
            val ry = ry0 * cosTilt - lz * sinTilt
            val rz = ry0 * sinTilt + lz * cosTilt

            if (!camera.project(rx, ry, rz, pA)) continue
            val depthFade = (1f - (pA[2] - 0.85f) / 1.95f).coerceIn(0.18f, 1f)
            val col = when (pt.tier) {
                3 -> COLOR_CRIMSON
                2 -> COLOR_EMERALD
                1 -> COLOR_CYAN
                else -> COLOR_WHITE
            }
            dotPaint.color = withAlpha(col, (235 * depthFade).toInt())
            val rad = (pt.size * (0.48f + 0.85f * depthFade) * dp * 0.58f).coerceAtLeast(1.1f)
            canvas.drawCircle(pA[0], pA[1], rad, dotPaint)
        }

        // Subtle dark central singularity halo
        if (camera.project(0f, 0f, 0f, pA)) {
            linePaint.strokeWidth = 1.2f * dp
            linePaint.color = withAlpha(COLOR_CYAN, 125)
            canvas.drawCircle(pA[0], pA[1], 0.25f * pA[3], linePaint)
        }

        // 2. Three Giant Floating 3D Dot-Matrix Reels through the Event Horizon!
        val xs = floatArrayOf(-0.185f, 0f, 0.185f)
        for (r in 0..2) {
            val ch = ('0' + snapshot.reelDigits[r].coerceIn(0, 9))
            draw3DDotMatrixChar(
                canvas, ch,
                centerX = xs[r], centerY = 0.01f, centerZ = 0.14f,
                cellW = 0.0195f, cellH = 0.0235f,
                color = withAlpha(if (r == 1) COLOR_EMERALD else COLOR_WHITE, 238),
                glowAlpha = 70, dp = dp
            )
        }

        // 3. Horizon RUSH Telemetry Callouts (Left: Layer & Chain; Right: ST Spins Remaining)
        boldPaint.textSize = 14f * dp
        boldPaint.color = COLOR_EMERALD
        boldPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("05 事象地平 // HORIZON", w * 0.055f, h * 0.325f, boldPaint)
        monoPaint.textSize = 10.5f * dp
        monoPaint.color = COLOR_WHITE
        monoPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("継続率 85%  ·  連鎖 CHAIN ×${max(1, snapshot.rushChain)}", w * 0.055f, h * 0.352f, monoPaint)

        // Giant crisp ST remaining countdown on right
        boldPaint.textSize = 44f * dp
        boldPaint.color = if (snapshot.rushSpinsLeft <= 10) COLOR_CRIMSON else COLOR_CYAN
        boldPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(String.format("%02d", snapshot.rushSpinsLeft), w * 0.945f, h * 0.365f, boldPaint)
        monoPaint.textSize = 9.5f * dp
        monoPaint.color = COLOR_WHITE
        monoPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("ST 残回転 / ${snapshot.rushMaxSpins}", w * 0.945f, h * 0.388f, monoPaint)
    }

    // =========================================================================
    // ACT 6: `架橋 BRIDGE // 同期 SYNC (01/15 -> 15/15)` NEON WIREFRAME HIGHWAY
    // =========================================================================
    private fun drawBridgeSyncReachAct(canvas: Canvas, w: Float, h: Float, dp: Float) {
        val cx = w * 0.5f
        val horizonY = h * 0.42f
        val step = snapshot.bridgeSyncStep.coerceIn(0, 15)
        val frac = step / 15f
        val hot = step >= 12
        val primaryCol = if (hot) COLOR_CRIMSON else COLOR_EMERALD

        // 1. High-speed perspective neon wireframe cyber-highway with 15 receding bridge arches!
        val laneSpread = w * 0.85f
        // Perspective longitudinal highway rails
        val railOffsets = floatArrayOf(-0.92f, -0.45f, -0.14f, 0.14f, 0.45f, 0.92f)
        for (ro in railOffsets) {
            linePaint.strokeWidth = (if (abs(ro) < 0.5f) 1.5f else 1.0f) * dp
            linePaint.color = withAlpha(if (abs(ro) < 0.2f) COLOR_WHITE else primaryCol, 195)
            canvas.drawLine(cx + ro * 18f * dp, horizonY, cx + ro * laneSpread, h * 0.88f, linePaint)
        }

        // Receding illuminated bridge portal arches & highway sleepers
        val archCount = 15
        val scroll = (elapsedSec * 4.8f) % 1f
        for (i in 0 until archCount) {
            val z = ((i + scroll) / archCount).coerceIn(0.02f, 1f)
            val p = z * z
            val yFloor = horizonY + p * (h * 0.46f)
            val halfSpan = 20f * dp + p * (w * 0.68f)
            val archH = 18f * dp + p * (h * 0.28f)
            val alpha = (p * 235f).toInt().coerceIn(24, 240)

            linePaint.strokeWidth = (0.9f + p * 2.0f) * dp
            linePaint.color = withAlpha(if (i % 3 == 0) COLOR_CYAN else primaryCol, alpha)
            // Floor sleeper tie
            canvas.drawLine(cx - halfSpan, yFloor, cx + halfSpan, yFloor, linePaint)
            // Overhead wireframe portal arch framing the sprint
            canvas.drawLine(cx - halfSpan, yFloor, cx - halfSpan * 0.88f, yFloor - archH, linePaint)
            canvas.drawLine(cx + halfSpan, yFloor, cx + halfSpan * 0.88f, yFloor - archH, linePaint)
            canvas.drawLine(cx - halfSpan * 0.88f, yFloor - archH, cx + halfSpan * 0.88f, yFloor - archH, linePaint)
        }

        // 2. Giant Flanking Left/Right Dot-Matrix Reels (`4` ... `4` or `7` ... `7`)
        val chL = ('0' + snapshot.reelDigits[0].coerceIn(0, 9))
        val chR = ('0' + snapshot.reelDigits[2].coerceIn(0, 9))
        val cell = w * 0.036f
        drawScreenDotMatrixChar(canvas, chL, w * 0.20f, h * 0.47f, cell, COLOR_WHITE, primaryCol, dp)
        drawScreenDotMatrixChar(canvas, chR, w * 0.80f, h * 0.47f, cell, COLOR_WHITE, primaryCol, dp)

        // 3. Blazing Top Header & 15-Segment Beat-Locked Sync Bar (`架橋 BRIDGE // 同期 SYNC`)
        boldPaint.textSize = 15f * dp
        boldPaint.color = primaryCol
        boldPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("架橋 BRIDGE // 同期 SYNC", cx, h * 0.312f, boldPaint)

        boldPaint.textSize = 36f * dp
        boldPaint.color = COLOR_WHITE
        canvas.drawText(String.format("%02d / 15", step), cx, h * 0.365f, boldPaint)

        // 15 segmented neon sync blocks (positioned cleanly ABOVE bottom-right mini schematic!)
        val segCount = 15
        val totalW = w * 0.78f
        val gap = 4f * dp
        val segW = (totalW - gap * (segCount - 1)) / segCount
        val segH = 16f * dp
        val startX = cx - totalW * 0.5f
        val segY = h * 0.655f
        for (s in 0 until segCount) {
            val sx = startX + s * (segW + gap)
            val lit = s < step
            if (lit) {
                fillPaint.color = if (s >= 12) COLOR_CRIMSON else if (s >= 8) COLOR_CYAN else COLOR_EMERALD
                canvas.drawRect(sx, segY, sx + segW, segY + segH, fillPaint)
            } else {
                linePaint.strokeWidth = 1f * dp
                linePaint.color = withAlpha(COLOR_WIRE_DIM, 175)
                canvas.drawRect(sx, segY, sx + segW, segY + segH, linePaint)
            }
        }
        monoPaint.textSize = 9.5f * dp
        monoPaint.color = COLOR_WHITE
        monoPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            String.format("SYNCHRONIZATION  %.0f%%", frac * 100f),
            cx,
            segY + segH + 16f * dp,
            monoPaint
        )
    }

    // =========================================================================
    // PERSISTENT TELEMETRY INSTRUMENT OVERLAYS (LOG, DEPTH STACK, SCATTER RADAR)
    // =========================================================================
    private fun drawTelemetryHudOverlays(canvas: Canvas, w: Float, h: Float, dp: Float) {
        val topY = h * 0.116f
        val hudAlpha = if (snapshot.diveBlend > 0.6f) 0.80f else 0.96f

        // --- TOP-LEFT: Counters + Live Scrolling RNG Log + 6-Layer Isometric Depth Stack ---
        val leftX = w * 0.032f
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 9.2f * dp
        monoPaint.color = withAlpha(COLOR_WHITE, (235 * hudAlpha).toInt())
        canvas.drawText(
            "残玉 ${snapshot.credits}  回転 ${snapshot.totalSpins}  到達 ${snapshot.totalHits}",
            leftX, topY, monoPaint
        )
        monoPaint.textSize = 8.4f * dp
        val deltaSign = if (snapshot.balanceDelta >= 0) "+" else ""
        monoPaint.color = withAlpha(if (snapshot.balanceDelta >= 0) COLOR_EMERALD else COLOR_CRIMSON, (225 * hudAlpha).toInt())
        canvas.drawText(
            "収支 $deltaSign${snapshot.balanceDelta}  深度 ${String.format("%.0f", snapshot.depthMeters)}M",
            leftX, topY + 12.5f * dp, monoPaint
        )

        // Compact 4-line scrolling terminal log
        val logs = snapshot.logs.takeLast(4)
        var logY = topY + 26f * dp
        monoPaint.textSize = 7.6f * dp
        for (entry in logs) {
            val col = when (entry.accent) {
                1 -> COLOR_EMERALD
                2 -> COLOR_CRIMSON
                3 -> COLOR_CYAN
                else -> COLOR_WIRE_MAIN
            }
            monoPaint.color = withAlpha(col, (205 * hudAlpha).toInt())
            canvas.drawText("${entry.timestampText} ${entry.message}", leftX, logY, monoPaint)
            logY += 10.5f * dp
        }

        // Isometric 6-layer depth diagram (`0. 地表 .. 5. 事象地平`)
        val stackX = leftX + 22f * dp
        val stackY0 = logY + 8f * dp
        for (layer in 0 until 6) {
            val active = (layer == snapshot.depthLayerIndex)
            val ly = stackY0 + layer * 9.5f * dp
            reusablePath.reset()
            reusablePath.moveTo(stackX, ly - 3.6f * dp)
            reusablePath.lineTo(stackX + 18f * dp, ly)
            reusablePath.lineTo(stackX, ly + 3.6f * dp)
            reusablePath.lineTo(stackX - 18f * dp, ly)
            reusablePath.close()

            if (active) {
                fillPaint.color = withAlpha(COLOR_CYAN, (95 * hudAlpha).toInt())
                canvas.drawPath(reusablePath, fillPaint)
            }
            linePaint.strokeWidth = (if (active) 1.3f else 0.75f) * dp
            linePaint.color = withAlpha(if (active) COLOR_CYAN else COLOR_WIRE_DIM, (215 * hudAlpha).toInt())
            canvas.drawPath(reusablePath, linePaint)

            monoPaint.textSize = 7.4f * dp
            monoPaint.color = withAlpha(if (active) COLOR_WHITE else COLOR_WIRE_MAIN, ((if (active) 240 else 150) * hudAlpha).toInt())
            canvas.drawText(TelemetryDiveEngine.DEPTH_LAYER_NAMES[layer], stackX + 24f * dp, ly + 2.6f * dp, monoPaint)
        }

        // --- TOP-RIGHT: 6-Axis Hexagonal Impact Scatter Radar + Balance Sparkline + RNG ---
        val radarR = min(w * 0.090f, 36f * dp)
        val radarCx = w - w * 0.032f - radarR - 10f * dp
        val radarCy = topY + radarR + 7f * dp

        // Concentric hexagonal radar rings
        for (ring in 1..3) {
            val rr = radarR * (ring / 3f)
            reusablePath.reset()
            for (k in 0 until 6) {
                val a = (-PI / 2.0 + k * PI / 3.0).toFloat()
                val vx = radarCx + cos(a) * rr
                val vy = radarCy + sin(a) * rr
                if (k == 0) reusablePath.moveTo(vx, vy) else reusablePath.lineTo(vx, vy)
            }
            reusablePath.close()
            linePaint.strokeWidth = 0.75f * dp
            linePaint.color = withAlpha(COLOR_WIRE_DIM, (155 * hudAlpha).toInt())
            canvas.drawPath(reusablePath, linePaint)
        }

        // Filled live 6-sector scatter polygon
        val labels = arrayOf("A", "B", "D", "F", "E", "C")
        val sectorOrder = intArrayOf(0, 1, 3, 5, 4, 2)
        reusablePath.reset()
        for (k in 0 until 6) {
            val a = (-PI / 2.0 + k * PI / 3.0).toFloat()
            val v = scatterSectors[sectorOrder[k]].coerceIn(0.15f, 1f)
            val vx = radarCx + cos(a) * radarR * v
            val vy = radarCy + sin(a) * radarR * v
            if (k == 0) reusablePath.moveTo(vx, vy) else reusablePath.lineTo(vx, vy)
            // Axis label
            monoPaint.textSize = 7.0f * dp
            monoPaint.color = withAlpha(COLOR_WIRE_MAIN, (180 * hudAlpha).toInt())
            monoPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(labels[k], radarCx + cos(a) * (radarR + 7.5f * dp), radarCy + sin(a) * (radarR + 7.5f * dp) + 2.5f * dp, monoPaint)
        }
        reusablePath.close()
        fillPaint.color = withAlpha(COLOR_CYAN, (72 * hudAlpha).toInt())
        canvas.drawPath(reusablePath, fillPaint)
        linePaint.strokeWidth = 1.25f * dp
        linePaint.color = withAlpha(COLOR_CYAN, (235 * hudAlpha).toInt())
        canvas.drawPath(reusablePath, linePaint)

        // Compact Delta Sparkline & Live RNG readout right beneath the hex radar
        val sparkW = radarR * 2.15f
        val sparkH = 22f * dp
        val sparkL = w - w * 0.032f - sparkW
        val sparkT = radarCy + radarR + 14f * dp
        reusableRect.set(sparkL, sparkT, sparkL + sparkW, sparkT + sparkH)
        fillPaint.color = withAlpha(0xFF060A12.toInt(), (175 * hudAlpha).toInt())
        canvas.drawRect(reusableRect, fillPaint)
        linePaint.strokeWidth = 0.8f * dp
        linePaint.color = withAlpha(COLOR_WIRE_DIM, (155 * hudAlpha).toInt())
        canvas.drawRect(reusableRect, linePaint)
        // ±0 baseline
        val midY = sparkT + sparkH * 0.5f
        canvas.drawLine(sparkL, midY, sparkL + sparkW, midY, linePaint)

        var maxAbs = 25f
        for (v in deltaHistory) maxAbs = max(maxAbs, abs(v))
        reusablePath.reset()
        for (i in deltaHistory.indices) {
            val sx = sparkL + (i.toFloat() / (deltaHistory.size - 1)) * sparkW
            val sy = midY - (deltaHistory[i] / maxAbs) * (sparkH * 0.42f)
            if (i == 0) reusablePath.moveTo(sx, sy) else reusablePath.lineTo(sx, sy)
        }
        linePaint.strokeWidth = 1.2f * dp
        linePaint.color = withAlpha(if (snapshot.balanceDelta >= 0) COLOR_EMERALD else COLOR_CRIMSON, (230 * hudAlpha).toInt())
        canvas.drawPath(reusablePath, linePaint)

        monoPaint.textSize = 7.8f * dp
        monoPaint.textAlign = Paint.Align.RIGHT
        monoPaint.color = withAlpha(COLOR_CYAN, (215 * hudAlpha).toInt())
        canvas.drawText(
            "RNG ${snapshot.lastRngCode} · ${String.format("%.1f", snapshot.spinsPer1K)}/K",
            w - w * 0.032f,
            sparkT + sparkH + 11f * dp,
            monoPaint
        )
        monoPaint.color = withAlpha(COLOR_WIRE_MAIN, (185 * hudAlpha).toInt())
        canvas.drawText(
            "OUT ${snapshot.ballsOut}  IN ${snapshot.ballsIn}",
            w - w * 0.032f,
            sparkT + sparkH + 21.5f * dp,
            monoPaint
        )
    }

    // =========================================================================
    // BOTTOM-RIGHT MINIATURE LIVE RIGHT-SHOOT SCHEMATIC (ACTS 4, 5, 6)
    // =========================================================================
    private fun drawMiniRightShootSchematic(canvas: Canvas, w: Float, h: Float, dp: Float) {
        val boxW = min(w * 0.26f, 108f * dp)
        val boxH = min(h * 0.125f, 102f * dp)
        val left = w - boxW - 10f * dp
        val top = h * 0.858f - boxH - 10f * dp
        reusableRect.set(left, top, left + boxW, top + boxH)

        fillPaint.color = 0xCC040812.toInt()
        canvas.drawRect(reusableRect, fillPaint)
        linePaint.strokeWidth = 1.1f * dp
        linePaint.color = withAlpha(COLOR_AMBER, 200)
        canvas.drawRect(reusableRect, linePaint)

        monoPaint.textSize = 7.4f * dp
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = COLOR_AMBER
        canvas.drawText("右流路 SCHEMATIC", left + 5f * dp, top + 10f * dp, monoPaint)

        // Map board right half: x in [0.05, 0.22], y in [0.02, 0.48] -> mini box
        fun mapX(bx: Float): Float = left + 6f * dp + ((bx - 0.05f) / 0.175f).coerceIn(0f, 1f) * (boxW - 12f * dp)
        fun mapY(by: Float): Float = top + boxH - 8f * dp - ((by - 0.02f) / 0.46f).coerceIn(0f, 1f) * (boxH - 22f * dp)

        val geom = boardGeometry
        if (geom != null) {
            linePaint.strokeWidth = 0.9f * dp
            linePaint.color = withAlpha(COLOR_CYAN, 145)
            for (r in geom.rails) {
                if (r.ax >= 0.04f || r.bx >= 0.04f) {
                    canvas.drawLine(mapX(r.ax), mapY(r.ay), mapX(r.bx), mapY(r.by), linePaint)
                }
            }
            for (p in geom.pockets) {
                if (p.x >= 0.04f) {
                    val px = mapX(p.x); val py = mapY(p.y)
                    val lit = (p.kind == 4 && snapshot.act == TelemetryAct.HORIZON_RUSH) ||
                        (p.kind == 5 && snapshot.act == TelemetryAct.CONDUIT_PAYOUT_FLIGHT)
                    linePaint.color = if (lit) COLOR_EMERALD else COLOR_AMBER
                    canvas.drawCircle(px, py, 4.5f * dp, linePaint)
                }
            }
        }

        // Live C++20 physics steel balls dropping through the right chute!
        for (i in 0 until activeBallCount) {
            val base = i * VZoneNative.FLOATS_PER_BALL
            val bx = latestBallCoords[base]
            val by = latestBallCoords[base + 1]
            if (bx >= 0.04f && by >= 0.02f) {
                dotPaint.color = COLOR_WHITE
                canvas.drawCircle(mapX(bx), mapY(by), 2.5f * dp, dotPaint)
            }
        }
    }

    // =========================================================================
    // SHARED GEOMETRIC & DOT-MATRIX DRAWING HELPERS (ZERO ALLOCATIONS)
    // =========================================================================
    private fun drawBackdropCadGrid(canvas: Canvas, w: Float, h: Float, dp: Float) {
        linePaint.strokeWidth = 0.6f * dp
        linePaint.color = 0x1432E6FF
        val step = 44f * dp
        var x = step
        while (x < w) {
            canvas.drawLine(x, 0f, x, h, linePaint)
            x += step
        }
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y, w, y, linePaint)
            y += step
        }
    }

    private fun drawProjectedEdge(
        canvas: Canvas,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        color: Int,
        strokeWidthPx: Float
    ) {
        if (!camera.project(ax, ay, az, pA)) return
        if (!camera.project(bx, by, bz, pB)) return
        linePaint.color = color
        linePaint.strokeWidth = strokeWidthPx
        canvas.drawLine(pA[0], pA[1], pB[0], pB[1], linePaint)
    }

    private fun drawScreenPolyhedron(
        canvas: Canvas,
        edges: List<WireEdge>,
        cx: Float, cy: Float, radiusPx: Float,
        rotX: Float, rotY: Float,
        color: Int, strokePx: Float, chromaticPx: Float
    ) {
        val cxR = cos(rotX); val sxR = sin(rotX)
        val cyR = cos(rotY); val syR = sin(rotY)

        fun projVert(v: Vec3f, out: FloatArray) {
            val x1 = v.x * cyR + v.z * syR
            val z1 = -v.x * syR + v.z * cyR
            val y2 = v.y * cxR - z1 * sxR
            val z2 = v.y * sxR + z1 * cxR
            val persp = 2.6f / (2.6f - z2)
            out[0] = cx + x1 * radiusPx * persp
            out[1] = cy - y2 * radiusPx * persp
        }

        linePaint.strokeWidth = strokePx
        for (i in edges.indices) {
            val e = edges[i]
            projVert(e.a, pC)
            projVert(e.b, pD)
            if (chromaticPx > 0.5f) {
                linePaint.color = withAlpha(COLOR_CRIMSON, (Color.alpha(color) * 0.45f).toInt())
                canvas.drawLine(pC[0] + chromaticPx, pC[1], pD[0] + chromaticPx, pD[1], linePaint)
            }
            linePaint.color = color
            canvas.drawLine(pC[0], pC[1], pD[0], pD[1], linePaint)
        }
    }

    private fun draw3DDotMatrixChar(
        canvas: Canvas,
        ch: Char,
        centerX: Float, centerY: Float, centerZ: Float,
        cellW: Float, cellH: Float,
        color: Int, glowAlpha: Int, dp: Float
    ) {
        val glyph = TelemetryWireframeGeometry.dotMatrixGlyphs[ch] ?: return
        for (row in 0 until 7) {
            val line = glyph[row]
            val wy = centerY + (3 - row) * cellH
            for (col in 0 until 5) {
                if (line[col] != '#') continue
                val wx = centerX + (col - 2) * cellW
                if (!camera.project(wx, wy, centerZ, pA)) continue
                val halfPx = (cellW * 0.40f * pA[3]).coerceIn(1.5f * dp, 12f * dp)
                if (glowAlpha > 0) {
                    fillPaint.color = withAlpha(color, glowAlpha)
                    canvas.drawRect(
                        pA[0] - halfPx * 1.45f, pA[1] - halfPx * 1.45f,
                        pA[0] + halfPx * 1.45f, pA[1] + halfPx * 1.45f,
                        fillPaint
                    )
                }
                fillPaint.color = color
                canvas.drawRect(pA[0] - halfPx, pA[1] - halfPx, pA[0] + halfPx, pA[1] + halfPx, fillPaint)
            }
        }
    }

    private fun drawScreenDotMatrixChar(
        canvas: Canvas,
        ch: Char,
        cx: Float, cy: Float,
        cellPx: Float,
        color: Int, glowColor: Int, dp: Float
    ) {
        val glyph = TelemetryWireframeGeometry.dotMatrixGlyphs[ch] ?: return
        val half = (cellPx * 0.40f).coerceAtLeast(1.5f * dp)
        for (row in 0 until 7) {
            val line = glyph[row]
            val py = cy + (row - 3) * cellPx
            for (col in 0 until 5) {
                if (line[col] != '#') continue
                val px = cx + (col - 2) * cellPx
                if (glowColor != 0) {
                    fillPaint.color = withAlpha(glowColor, 68)
                    canvas.drawRect(px - half * 1.55f, py - half * 1.55f, px + half * 1.55f, py + half * 1.55f, fillPaint)
                }
                fillPaint.color = color
                canvas.drawRect(px - half, py - half, px + half, py + half, fillPaint)
            }
        }
    }

    private fun drawPushPromptBox(canvas: Canvas, cx: Float, cy: Float, dp: Float) {
        val pulse = 0.5f + 0.5f * sin(elapsedSec * 14f)
        val bw = 152f * dp
        val bh = 44f * dp
        reusableRect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f)
        fillPaint.color = withAlpha(COLOR_CRIMSON, (55 + 85 * pulse).toInt())
        canvas.drawRect(reusableRect, fillPaint)
        linePaint.strokeWidth = (1.8f + pulse * 1.2f) * dp
        linePaint.color = COLOR_CRIMSON
        canvas.drawRect(reusableRect, linePaint)

        // Outer expanding shockwave frame
        val expand = (elapsedSec * 2.2f) % 1f
        val pad = expand * 20f * dp
        linePaint.strokeWidth = 1.0f * dp
        linePaint.color = withAlpha(COLOR_CRIMSON, ((1f - expand) * 190f).toInt())
        canvas.drawRect(
            reusableRect.left - pad, reusableRect.top - pad,
            reusableRect.right + pad, reusableRect.bottom + pad,
            linePaint
        )

        boldPaint.textSize = 18f * dp
        boldPaint.color = COLOR_WHITE
        boldPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("押  PUSH", cx, cy + 6.5f * dp, boldPaint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    }
}
