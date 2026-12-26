package com.vzone.pachinko.render

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.VertexBuffer
import com.google.android.filament.VertexBuffer.AttributeType
import com.google.android.filament.VertexBuffer.VertexAttribute
import com.vzone.pachinko.nativebridge.RailSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class MeshData(
    val vertexBuffer: VertexBuffer,
    val indexBuffer: IndexBuffer,
    val indexCount: Int,
    val boundingBox: Box
) {
    fun destroy(engine: Engine) {
        engine.destroyVertexBuffer(vertexBuffer)
        engine.destroyIndexBuffer(indexBuffer)
    }
}

/** Board geometry in metres. Moving parts are modelled about their physics pivots. */
object ProceduralMeshes {
    fun buildSphereMesh(
        engine: Engine,
        radius: Float = 0.0055f,
        stacks: Int = 24,
        slices: Int = 36
    ): MeshData = mesh(engine) {
        require(radius > 0f && stacks >= 2 && slices >= 3)
        lathe(slices, buildList {
            add(Ring(0f, -radius, 0f, -1f))
            for (i in 1 until stacks) {
                val latitude = PI * (i.toDouble() / stacks - 0.5)
                val r = cos(latitude).toFloat()
                val z = sin(latitude).toFloat()
                add(Ring(radius * r, radius * z, r, z))
            }
            add(Ring(0f, radius, 0f, 1f))
        })
    }

    fun buildBrassPinMesh(
        engine: Engine,
        shaftRadius: Float = 0.00095f,
        headRadius: Float = 0.00235f,
        height: Float = 0.0132f
    ): MeshData = buildBrassPinRaw(shaftRadius, headRadius, height).upload(engine)

    internal fun buildBrassPinRaw(
        shaftRadius: Float = 0.00095f,
        headRadius: Float = 0.00235f,
        height: Float = 0.0132f
    ): RawMesh = rawProceduralMesh {
        // Lathe-turned Japanese pachinko brass nail (真鍮釘) with crisp chamfered shoulder collar
        // and bright faceted/domed specular crown (headRadius ~ 2.35 mm for crisp full-cabinet glint!).
        val collar = shaftRadius * 1.62f
        val scale = height / 0.0132f
        val rimZBot = 0.0108f * scale
        val rimZTop = 0.0114f * scale
        val bevelTopR = headRadius * 0.84f
        val bevelTopZ = 0.01205f * scale
        val domeRise = height - bevelTopZ
        lathe(24, buildList {
            // Board-seating base collar flange
            add(Ring(0f, 0f, 0f, -1f))
            add(Ring(collar * 0.90f, 0f, 0.4f, -1f))
            add(Ring(collar, 0.00018f * scale))
            add(Ring(collar, 0.00078f * scale))
            add(Ring(collar * 0.84f, 0.00102f * scale, 0.45f, 1f))
            // Turned brass shaft tapering gently into upper shoulder neck
            add(Ring(shaftRadius, 0.00110f * scale, 1f, 0.20f))
            add(Ring(shaftRadius * 1.04f, 0.00945f * scale, 1f, -0.06f))
            // Machined 2-step chamfered shoulder collar flaring crisply up to brass head rim
            add(Ring(headRadius * 0.72f, 0.01015f * scale, 0.62f, -0.78f))
            add(Ring(headRadius * 0.92f, 0.01055f * scale, 0.74f, -0.67f))
            // Bright cylindrical head rim girdle
            add(Ring(headRadius, rimZBot, 1f, 0f))
            add(Ring(headRadius, rimZTop, 1f, 0f))
            // Sharp 45-degree specular bevel crown shoulder (catches studio key-light like a gold ring!)
            add(Ring(headRadius * 0.96f, rimZTop + 0.00018f * scale, 0.78f, 0.62f))
            add(Ring(bevelTopR, bevelTopZ, 0.56f, 0.83f))
            // Smooth domed specular brass crown peaking cleanly at z = height
            val domeSteps = 6
            for (i in 1 until domeSteps) {
                val phi = (PI * 0.5 * i / domeSteps)
                val r = bevelTopR * cos(phi).toFloat()
                val z = bevelTopZ + domeRise * sin(phi).toFloat()
                val nr = cos(phi).toFloat() / bevelTopR
                val nz = sin(phi).toFloat() / domeRise
                add(Ring(r, z, nr, nz))
            }
            add(Ring(0f, height, 0f, 1f))
        })
    }

    /**
     * Sleek horizontal 38 mm tapered diamond-comet ribbon for real-time speed trails behind fast-moving steel balls.
     * Local coordinates: x in [-0.038, 0.0], y in [-0.0052, +0.0052], z = 0.0, front-facing +Z normal.
     * U runs 0 (tail) -> 1 (leading head), V runs 0 (bottom edge) -> 0.5 (bright spine) -> 1 (top edge).
     */
    fun buildBallTrailMesh(engine: Engine): MeshData = buildBallTrailRaw().upload(engine)

    internal fun buildBallTrailRaw(): RawMesh = rawProceduralMesh {
        val xTail = -0.0380f
        val xHead = 0.0000f
        val xs = floatArrayOf(-0.0315f, -0.0245f, -0.0175f, -0.0110f, -0.0055f, -0.0024f)
        val halfWidths = floatArrayOf(0.00085f, 0.00185f, 0.00305f, 0.00425f, 0.00520f, 0.00410f)
        val n = Vec(0f, 0f, 1f)

        val tailIdx = vertex(Vec(xTail, 0f, 0f), n, 0f, 0.5f)
        val headIdx = vertex(Vec(xHead, 0f, 0f), n, 1f, 0.5f)

        val botIdx = IntArray(xs.size)
        val midIdx = IntArray(xs.size)
        val topIdx = IntArray(xs.size)
        for (i in xs.indices) {
            val u = (xs[i] - xTail) / (xHead - xTail)
            val hw = halfWidths[i]
            botIdx[i] = vertex(Vec(xs[i], -hw, 0f), n, u, 0f)
            midIdx[i] = vertex(Vec(xs[i], 0f, 0f), n, u, 0.5f)
            topIdx[i] = vertex(Vec(xs[i], hw, 0f), n, u, 1f)
        }

        // Tapered needle tail fan (strictly +Z CCW)
        triangle(tailIdx, botIdx[0], midIdx[0])
        triangle(tailIdx, midIdx[0], topIdx[0])

        // Tapered 38 mm diamond-comet ribbon body segments (lower & upper halves flanking luminous spine)
        for (i in 0 until xs.lastIndex) {
            quad(botIdx[i], botIdx[i + 1], midIdx[i + 1], midIdx[i])
            quad(midIdx[i], midIdx[i + 1], topIdx[i + 1], topIdx[i])
        }

        // Crisp diamond leading-edge fan converging cleanly to ball center (0, 0, 0)
        val last = xs.lastIndex
        triangle(botIdx[last], headIdx, midIdx[last])
        triangle(midIdx[last], headIdx, topIdx[last])
    }

    fun buildExtrudedRailsMesh(
        engine: Engine,
        rails: List<RailSpec>,
        zMin: Float = 0.0f,
        zMax: Float = 0.0138f
    ): MeshData = mesh(engine) {
        // Arc endpoints are shared. Give each joint just one turned end cap.
        val joints = mutableMapOf<Vec, Float>()
        for (rail in rails) {
            val a = Vec(rail.ax, rail.ay)
            val b = Vec(rail.bx, rail.by)
            val r = rail.halfThickness
            joints[a] = maxOf(joints[a] ?: 0f, r)
            joints[b] = maxOf(joints[b] ?: 0f, r)
            if ((b - a).length() > 0f) {
                sweep(listOf(Cut(a, r), Cut(b, r)), zMin, zMax, bevel = 0.29f)
            }
        }
        for ((center, r) in joints) {
            boss(center, r, zMin, zMax, 8, 0.29f)
        }
    }

    fun buildWindmillMesh(
        engine: Engine,
        radius: Float = 0.0145f,
        hubRadius: Float = 0.0032f,
        zMin: Float = 0.0015f,
        zMax: Float = 0.0125f
    ): MeshData = mesh(engine) {
        val depth = zMax - zMin
        val w = radius * 0.097f
        repeat(4) { blade ->
            val angle = blade * PI / 2
            val axis = Vec(cos(angle).toFloat(), sin(angle).toFloat())
            fun bladeCut(distance: Float, sweep: Float, width: Float, height: Float) =
                Cut(axis * distance + axis.left() * (w * sweep), w * width, height)

            sweep(
                listOf(
                    bladeCut(hubRadius * 0.62f, 0f, 0.78f, 0.88f),
                    bladeCut(radius * 0.55f, -0.24f, 1.04f, 1f),
                    bladeCut(radius * 0.89f, 0.18f, 0.94f, 0.94f),
                    bladeCut(radius * 0.987f, 0.46f, 0.48f, 0.76f)
                ),
                zMin + depth * 0.05f, zMax - depth * 0.09f, bevel = 0.67f
            )
        }
        boss(ORIGIN, hubRadius, zMin, zMin + depth * 0.93f, 16)
        // Alternating crest and valley radii create real flutes around the screw.
        val cap = hubRadius * 0.64f
        val shoulder = zMax - depth * 0.085f
        lathe(40, listOf(
            Ring(0f, shoulder, 0f, -1f),
            Ring(cap * 0.80f, shoulder, 0.3f, -1f),
            Ring(cap, shoulder + depth * 0.02f),
            Ring(cap, zMax - depth * 0.025f),
            Ring(cap * 0.78f, zMax, 0.3f, 1f),
            Ring(0f, zMax, 0f, 1f)
        ), knurl = 0.13f)
    }

    fun buildVGateMesh(
        engine: Engine,
        armLength: Float = 0.022f,
        halfThickness: Float = 0.0020f,
        zMin: Float = 0.002f,
        zMax: Float = 0.0128f
    ): MeshData = mesh(engine) {
        val depth = zMax - zMin
        fun wing(t: Float, width: Float, height: Float) =
            Cut(Vec(0f, -armLength * t), halfThickness * width, height)

        sweep(
            listOf(wing(0f, 0.81f, 0.84f), wing(0.26f, 1f, 1f),
                wing(0.91f, 0.84f, 0.93f), wing(1f, 0.51f, 0.75f)),
            zMin, zMax - depth * 0.1f, bevel = 0.81f
        )
        boss(ORIGIN, halfThickness * 1.32f, zMin, zMax - depth * 0.15f, 24)
        boss(ORIGIN, halfThickness * 1.6f, zMax - depth * 0.19f, zMax - depth * 0.055f, 24)
        boss(ORIGIN, halfThickness * 0.85f, zMax - depth * 0.08f, zMax, 12)
    }

    fun buildPocketCupMesh(
        engine: Engine,
        innerWidth: Float,
        cupHeight: Float,
        zDepth: Float = 0.0135f
    ): MeshData = mesh(engine) {
        val w = innerWidth * 0.5f
        val h = cupHeight * 0.5f
        val rim = minOf(w, h) * 0.16f
        val outside = w + rim
        fun receiver(x: Float, y: Float, thickness: Float = 1f, height: Float = 1f) =
            Cut(Vec(x, y), rim * thickness, height)

        // A lowered, sloping scoop between the two taller cheeks.
        sweep(
            listOf(
                receiver(-outside, h), receiver(-outside, -h + 2.4f * rim),
                receiver(-outside + 2.4f * rim, -h, 1.2f, 0.93f),
                receiver(0f, -h - rim, 1.42f, 0.79f),
                receiver(outside - 2.4f * rim, -h, 1.2f, 0.93f),
                receiver(outside, -h + 2.4f * rim), receiver(outside, h)
            ), 0f, zDepth, bevel = 0.44f
        )
        for (side in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    receiver(side * outside, 0.12f * h, 0.65f),
                    receiver(side * (outside + rim * 1.6f), h * 0.79f, 1.18f),
                    receiver(side * (outside + rim * 3.3f), h * 1.14f, 0.32f, 0.72f)
                ), zDepth * 0.23f, zDepth * 0.96f, bevel = 0.67f
            )
        }
        arc(ORIGIN, minOf(w, h) * 0.87f, rim * 0.56f, 0f, zDepth * 0.23f, 0f, 360f, 40)
    }

    fun buildBoardPlateMesh(
        engine: Engine,
        width: Float = 0.428f,
        height: Float = 0.548f,
        z: Float = 0.0f
    ): MeshData = mesh(engine) { chamferedPlate(width, height, z, cut = 0.024f) }

    fun buildFrontGlassMesh(
        engine: Engine,
        width: Float = 0.432f,
        height: Float = 0.546f,
        z: Float = 0.0144f
    ): MeshData = mesh(engine) { chamferedPlate(width, height, z, cut = 0.024f) }

    fun buildCabinetBezelMesh(engine: Engine): MeshData = mesh(engine) {
        // Follow the section from the outer back edge, over the polished steps
        // and down the inner reveal. The last band closes the back of the frame.
        fun contour(x: Float, bottom: Float, top: Float, cut: Float, z: Float) = listOf(
            Vec(-x + cut, bottom, z), Vec(x - cut, bottom, z),
            Vec(x, bottom + cut, z), Vec(x, top - cut, z),
            Vec(x - cut, top, z), Vec(-x + cut, top, z),
            Vec(-x, top - cut, z), Vec(-x, bottom + cut, z)
        )
        val rings = listOf(
            contour(0.232f, -0.006f, 0.558f, 0.024f, -0.012f),
            contour(0.236f, -0.010f, 0.562f, 0.026f, -0.007f),
            contour(0.236f, -0.010f, 0.562f, 0.026f, 0.014f),
            contour(0.229f, -0.004f, 0.557f, 0.023f, 0.024f),
            contour(0.226f, -0.002f, 0.555f, 0.022f, 0.026f),
            contour(0.221f, 0.001f, 0.552f, 0.019f, 0.026f),
            contour(0.219f, 0.003f, 0.550f, 0.018f, 0.022f),
            contour(0.215f, 0.006f, 0.548f, 0.015f, 0.022f),
            contour(0.208f, 0.012f, 0.542f, 0.011f, 0.006f),
            contour(0.208f, 0.012f, 0.542f, 0.011f, -0.012f)
        )
        for (i in rings.indices) {
            val a = rings[i]
            val b = rings[(i + 1) % rings.size]
            for (j in a.indices) {
                val k = (j + 1) % a.size
                face(a[j], a[k], b[k], b[j])
            }
        }
        arc(DOME, 0.218f, 0.006f, 0.015f, 0.025f, 195f, -15f, 112)
    }

    fun buildLedStripsMesh(engine: Engine): MeshData = mesh(engine) {
        val back = 0.008f
        val front = 0.0135f
        arc(DOME, 0.208f, 0.0018f, back, front, 195f, -15f, 112)
        for (s in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    Cut(Vec(s * 0.204f, 0.046f), 0.00055f),
                    Cut(Vec(s * 0.205f, 0.078f), 0.0014f),
                    Cut(Vec(s * 0.205f, 0.246f), 0.0014f),
                    Cut(Vec(s * 0.202f, 0.277f), 0.0008f)
                ), back, front
            )
            // Break both chevrons at the warp lane, keeping the throat clear.
            sweep(
                listOf(
                    Cut(Vec(s * 0.033f, 0.380f), 0.00044f),
                    Cut(Vec(s * 0.050f, 0.375f), 0.00145f),
                    Cut(Vec(s * 0.073f, 0.354f), 0.0005f)
                ), back, front
            )
            sweep(
                listOf(
                    Cut(Vec(s * 0.071f, 0.290f), 0.00052f),
                    Cut(Vec(s * 0.069f, 0.247f), 0.0014f),
                    Cut(Vec(s * 0.063f, 0.240f), 0.00048f)
                ), back, front
            )
        }
        sweep(
            listOf(
                Cut(Vec(-0.183f, 0.035f), 0.0005f),
                Cut(Vec(-0.157f, 0.026f), 0.0012f),
                Cut(Vec(-0.052f, 0.026f), 0.00065f)
            ), back, front
        )
    }

    fun buildYakumonoCrownMesh(engine: Engine): MeshData = mesh(engine) {
        // The visor sits on the viewer side of the glass. Even a ball pressed
        // against the front surface cannot intersect the relief.
        val back = 0.0146f
        for (s in listOf(-1f, 1f)) {
            fun feather(x: Float, y: Float, width: Float, height: Float = 1f) =
                Cut(Vec(s * x, y), width, height)

            sweep(
                listOf(
                    feather(0.020f, 0.382f, 0.0007f, 0.48f),
                    feather(0.032f, 0.375f, 0.0045f),
                    feather(0.053f, 0.365f, 0.0059f),
                    feather(0.067f, 0.350f, 0.0008f, 0.45f)
                ), back, 0.0194f, bevel = 0.78f
            )
            sweep(
                listOf(
                    feather(0.028f, 0.386f, 0.0006f),
                    feather(0.051f, 0.380f, 0.0031f),
                    feather(0.075f, 0.362f, 0.00065f, 0.40f)
                ), back, 0.018f, bevel = 0.72f
            )
            sweep(
                listOf(
                    feather(0.060f, 0.294f, 0.0008f, 0.35f),
                    feather(0.057f, 0.259f, 0.0032f),
                    feather(0.048f, 0.248f, 0.0044f),
                    feather(0.026f, 0.239f, 0.0009f, 0.50f)
                ), back, 0.0184f, bevel = 0.75f
            )
        }
        sweep(
            listOf(
                Cut(Vec(-0.063f, 0.352f), 0.0009f),
                Cut(Vec(-0.071f, 0.314f), 0.0038f),
                Cut(Vec(-0.065f, 0.269f), 0.0008f)
            ), back, 0.018f
        )
        sweep(
            listOf(
                Cut(Vec(-0.022f, 0.259f), 0.00065f, 0.55f),
                Cut(Vec(-0.012f, 0.252f), 0.0035f),
                Cut(Vec(0f, 0.239f), 0.0039f),
                Cut(Vec(0.012f, 0.252f), 0.0035f),
                Cut(Vec(0.022f, 0.259f), 0.00065f, 0.55f)
            ), back, 0.0198f, bevel = 0.83f
        )
    }

    fun buildKruunDishMesh(engine: Engine): MeshData = mesh(engine) {
        lathe(128, buildList {
            // Return over the cylindrical wall and the polished inner edge of the rim.
            add(Ring(0f, 0f, 0f, -1f))
            add(Ring(0.0443f, 0f, 0f, -1f))
            add(Ring(0.0445f, 0f, 1f, -1f))
            add(Ring(0.0445f, 0.0002f))
            add(Ring(0.0445f, 0.0050f))
            add(Ring(0.0445f, 0.0052f, 1f, 1f))
            add(Ring(0.0441f, 0.0052f, 0f, 1f))
            add(Ring(0.0439f, 0.0050f, -0.85f, 0.53f))
            add(Ring(0.0436f, 0.0035f, -0.96f, 0.28f))
            add(Ring(0.0432f, 0.0025f, -0.88f, 0.48f))
            add(Ring(0.0427f, 0.0019f, -0.65f, 0.76f))

            // A shallow parabola leaves the ball track below 1.2 mm through r = 36 mm.
            // Keep the steep return outside the V-hole bore (r = 34 + 7.8 mm).
            for (i in 13 downTo 0) {
                val t = i / 10f
                add(Ring(0.016f + 0.020f * t, 0.0006f + 0.00055f * t * t, -0.055f * t, 1f))
            }
            add(Ring(0.0055f, 0.0006f, 0.2f, 1f))
            add(Ring(0.0050f, 0.0009f, 0.65f, 0.76f))
            add(Ring(0.0028f, 0.0031f, 0.70f, 0.71f))
            add(Ring(0.0019f, 0.0037f, 0.45f, 0.89f))
            add(Ring(0.0010f, 0.00395f, 0.15f, 0.99f))
            add(Ring(0f, 0.0040f, 0f, 1f))
        }, Vec(0f, 0.304f))
    }

    /**
     * Parameterized 3D parabolic Kruun saucer mesh (default Hanemono center: `(0f, 0.258f)`, `radius = 0.044f`).
     * Outer rim radius = `radius + 0.0005f`, parabolic inner bowl sloping down to `z = 0.0006 m`,
     * with a central beveled deflector cone peaking at `z = 0.0042 m`.
     */
    fun buildKruunDishMesh(
        engine: Engine,
        centerX: Float,
        centerY: Float,
        radius: Float = 0.044f
    ): MeshData = buildKruunDishRaw(centerX, centerY, radius).upload(engine)

    internal fun buildKruunDishRaw(
        centerX: Float = 0f,
        centerY: Float = 0.304f,
        radius: Float = 0.044f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.01f)
        val scale = radius / 0.044f
        val center = Vec(centerX, centerY)
        val rInnerBed = 0.0150f * scale
        val rBowlTop = 0.0410f * scale
        val span = rBowlTop - rInnerBed
        val zBed = 0.0006f
        val dzBowl = 0.0040f
        val parabolaSteps = 14

        lathe(72, buildList {
            // Closed underside + beveled outer cylindrical wall + specular top rim lip.
            add(Ring(0f, 0f, 0f, -1f))
            add(Ring(0.0439f * scale, 0f, 0f, -1f))
            add(Ring(0.0445f * scale, 0.00055f, 1f, 0f))
            add(Ring(0.0445f * scale, 0.00445f, 1f, 0f))
            add(Ring(0.0440f * scale, 0.00505f, 0.65f, 0.76f))
            add(Ring(0.0436f * scale, 0.00520f, 0f, 1f))
            add(Ring(0.0419f * scale, 0.00520f, 0f, 1f))
            add(Ring(0.0415f * scale, 0.00505f, -0.60f, 0.80f))
            add(Ring(rBowlTop, zBed + dzBowl, -(2f * dzBowl / span), 1f))

            // Smooth parabolic inner saucer bed sloping down to z = 0.0006 m at r = 0.015 * scale m.
            for (i in 1..parabolaSteps) {
                val t = 1f - i.toFloat() / parabolaSteps
                val r = rInnerBed + span * t
                val z = zBed + dzBowl * t * t
                val slope = 2f * dzBowl * t / span
                add(Ring(r, z, -slope, 1f))
            }

            // Inner saucer floor approaching center deflector boss.
            add(Ring(0.0105f * scale, zBed, 0f, 1f))
            add(Ring(0.0062f * scale, zBed, 0f, 1f))

            // Sleek beveled center deflector cone/boss (radius 5.5 mm * scale, z = 0.0006..0.0042 m).
            add(Ring(0.0055f * scale, 0.00068f, 0.35f, 0.94f))
            add(Ring(0.0053f * scale, 0.00110f, 0.88f, 0.47f))
            add(Ring(0.0038f * scale, 0.00245f, 0.67f, 0.74f))
            add(Ring(0.0023f * scale, 0.00375f, 0.65f, 0.76f))
            add(Ring(0.0017f * scale, 0.00408f, 0.48f, 0.88f))
            add(Ring(0.0010f * scale, 0.00420f, 0.15f, 0.99f))
            add(Ring(0f, 0.00420f, 0f, 1f))
        }, center)
    }

    fun buildKruunHolesTrimMesh(engine: Engine): MeshData = mesh(engine) {
        kruunTrim(
            vZoneCenter = Vec(0f, 0.270f), drainMidpoint = Vec(0f, 0.285f),
            drainOffset = 0.025f, vOuter = 0.0114f, base = 0.0008f, crown = 0.0042f, scale = 1f
        )
    }

    /**
     * Parameterized 3-hole Kruun collar trim mesh matching [buildKruunDishMesh] and C++ `board_layout.cpp`.
     * For Hanemono (`center = (0f, 0.258f)`, `radius = 0.044f`):
     * - Front-center V-ZONE hole: `(0.000f, 0.234f)` (`dy = -0.024f`, innerR = 7.8 mm, outerR = 11.2 mm)
     * - Upper-left drain hole: `(-0.021f, 0.270f)` (`(-0.021f, +0.012f)`, innerR = 6.8 mm, outerR = 9.8 mm)
     * - Upper-right drain hole: `(+0.021f, 0.270f)` (`(+0.021f, +0.012f)`, innerR = 6.8 mm, outerR = 9.8 mm)
     */
    fun buildKruunHolesTrimMesh(
        engine: Engine,
        centerX: Float,
        centerY: Float,
        radius: Float = 0.044f
    ): MeshData = buildKruunHolesTrimRaw(centerX, centerY, radius).upload(engine)

    /**
     * Recessed jet-black drop-pit floor discs nested cleanly inside the 3 Kruun holes
     * so every hole reads unmistakably as a deep physical 3D opening instead of a flat ring.
     */
    fun buildKruunDeepPitsMesh(
        engine: Engine,
        centerX: Float = 0f,
        centerY: Float = 0.258f,
        radius: Float = 0.044f
    ): MeshData = mesh(engine) {
        val scale = radius / 0.044f
        fun pitDisc(cx: Float, cy: Float, r: Float, z: Float, segs: Int) {
            lathe(segs, listOf(
                Ring(0f, z - 0.0002f, 0f, -1f),
                Ring(r, z - 0.0002f, 0f, -1f),
                Ring(r, z, 0f, 1f),
                Ring(0f, z, 0f, 1f)
            ), Vec(cx, cy))
        }
        // V-Hole & twin upper drain pits seated snugly inside collar inner radii
        pitDisc(centerX, centerY - 0.024f * scale, 0.0079f * scale, 0.0024f, 36)
        pitDisc(centerX - 0.021f * scale, centerY + 0.012f * scale, 0.0069f * scale, 0.0024f, 32)
        pitDisc(centerX + 0.021f * scale, centerY + 0.012f * scale, 0.0069f * scale, 0.0024f, 32)
    }

    /**
     * Dedicated glowing ruby-gold beacon crown ring locked onto the front-center V-Hole of the 3-Hole Kruun.
     */
    fun buildKruunVZoneBeaconMesh(
        engine: Engine,
        centerX: Float = 0f,
        centerY: Float = 0.258f,
        radius: Float = 0.044f
    ): MeshData = mesh(engine) {
        val scale = radius / 0.044f
        val vCenter = Vec(centerX, centerY - 0.024f * scale)
        val rIn = 0.0080f * scale
        val rOut = 0.0118f * scale
        val zMin = 0.0032f
        val zMax = 0.0046f
        val cut = 0.0004f
        lathe(48, listOf(
            Ring(rIn + cut, zMin, 0f, -1f),
            Ring(rOut - cut, zMin, 0f, -1f),
            Ring(rOut, zMin + cut, 1f, 0f),
            Ring(rOut, zMax - cut, 1f, 0f),
            Ring(rOut - cut, zMax, 0f, 1f),
            Ring(rIn + cut, zMax, 0f, 1f),
            Ring(rIn, zMax - cut, -1f, 0f),
            Ring(rIn, zMin + cut, -1f, 0f),
            Ring(rIn + cut, zMin, 0f, -1f)
        ), vCenter)
    }

    internal fun buildKruunHolesTrimRaw(
        centerX: Float = 0f,
        centerY: Float = 0.304f,
        radius: Float = 0.044f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.01f)
        val scale = radius / 0.044f
        kruunTrim(
            vZoneCenter = Vec(centerX, centerY - 0.024f * scale),
            drainMidpoint = Vec(centerX, centerY + 0.012f * scale),
            drainOffset = 0.021f * scale, vOuter = 0.0112f * scale,
            base = 0.0004f, crown = 0.0040f, scale = scale
        )
    }

    private fun MeshBuilder.kruunTrim(
        vZoneCenter: Vec, drainMidpoint: Vec, drainOffset: Float, vOuter: Float,
        base: Float, crown: Float, scale: Float
    ) {
        fun holeCollar(
            center: Vec,
            innerR: Float,
            outerR: Float,
            zBottom: Float,
            zTop: Float,
            segments: Int
        ) {
            val zMidStep = zBottom + (zTop - zBottom) * 0.56f
            val zStepTop = zBottom + (zTop - zBottom) * 0.72f
            val zUpperWall = zTop - 0.00045f
            val zInnerLip = zTop - 0.00075f
            val zPitTop = zInnerLip - 0.00025f
            val stepIn = (outerR - innerR) * 0.14f
            val outerCrest = outerR - (outerR - innerR) * 0.36f
            val innerCrest = innerR + (outerR - innerR) * 0.27f

            // Closed watertight annular lathe: stepped outer crown + chamfered top rim +
            // deep recessed vertical drop-pit inner cylinder wall.
            lathe(segments, listOf(
                Ring(innerR + 0.00022f, zBottom, 0f, -1f),
                Ring(outerR - 0.00032f, zBottom, 0f, -1f),
                Ring(outerR, zBottom + 0.00032f, 1f, 0f),
                Ring(outerR, zMidStep, 1f, 0f),
                Ring(outerR - stepIn, zStepTop, 0.707f, 0.707f),
                Ring(outerR - stepIn, zUpperWall, 1f, 0f),
                Ring(outerCrest + 0.00032f, zTop - 0.00008f, 0.60f, 0.80f),
                Ring(outerCrest, zTop, 0f, 1f),
                Ring(innerCrest, zTop, 0f, 1f),
                Ring(innerR + 0.00038f, zTop - 0.00030f, -0.55f, 0.84f),
                Ring(innerR, zInnerLip, -0.82f, 0.57f),
                Ring(innerR, zPitTop, -1f, 0f),
                Ring(innerR, zBottom + 0.00022f, -1f, 0f),
                Ring(innerR + 0.00022f, zBottom, 0f, -1f)
            ), center)
        }

        holeCollar(vZoneCenter, 0.0078f * scale, vOuter, base, 0.00365f, 48)
        val crownSteps = 14
        val crownRadius = 0.0094f * scale
        val crownPath = List(crownSteps + 1) { i ->
            val t = i.toFloat() / crownSteps
            val angle = (205.0 + 130.0 * t) * PI / 180.0
            val arch = sin(PI * t).toFloat()
            Cut(
                center = vZoneCenter + Vec(cos(angle).toFloat(), sin(angle).toFloat()) * crownRadius,
                width = (0.00045f + 0.00080f * arch) * scale,
                height = 0.55f + 0.45f * arch
            )
        }
        sweep(crownPath, low = 0.0028f, high = crown, bevel = 0.62f)
        for (side in listOf(-1f, 1f)) {
            val center = drainMidpoint + Vec(side * drainOffset, 0f)
            holeCollar(center, 0.0068f * scale, 0.0098f * scale, base, 0.00340f, 44)
        }
    }

    fun buildStageDeckMesh(engine: Engine): MeshData = mesh(engine) {
        // Continuous shallow trough, with a 12 mm opening between the lip tips.
        fun rise(t: Float) = 0.007f * t * t
        loftX(List(25) { i ->
            val t = (i - 12) / 12f
            val y = 0.214f + rise(t)
            XSection(0.048f * t, y, y + 0.011f, 0.0005f, 0.0021f + 0.0008f * t * t, 0.00055f)
        })
        for (side in listOf(-1f, 1f)) {
            // The lip and upper guide converge and taper at the central spillway.
            val lip = mutableListOf<Cut>()
            val guide = mutableListOf<Cut>()
            for (i in 0..12) {
                val t = i / 12f
                val x = 0.006f + 0.041f * t
                val y = 0.214f + rise(x / 0.048f)
                lip.add(Cut(Vec(side * x, y + 0.0016f), 0.00065f + 0.00060f * t, 0.58f + 0.42f * t))
                guide.add(Cut(Vec(side * x, y + 0.005f + 0.004f * t), 0.00055f + 0.00045f * t, 0.5f + 0.5f * t))
            }
            sweep(lip, low = 0.0016f, high = 0.0048f, bevel = 0.55f)
            sweep(guide, low = 0.0018f, high = 0.0044f, bevel = 0.68f)
        }
    }

    fun buildPinHighlightRingMesh(
        engine: Engine,
        radius: Float = 0.0046f
    ): MeshData = mesh(engine) {
        require(radius.isFinite() && radius > 0f)
        // Round the annulus about z = 2 mm, with slightly more depth on the board side.
        val halfWidth = radius * 0.14f
        val mid = radius - halfWidth
        lathe(48, List(13) { i ->
            val angle = (i % 12 - 3) * PI / 6
            val radial = cos(angle).toFloat()
            val axial = sin(angle).toFloat()
            val depth = if (axial < 0f) 0.0008f else 0.0006f
            Ring(mid + halfWidth * radial, 0.002f + depth * axial, radial * depth, axial * halfWidth)
        })
    }

    /**
     * Massive unobstructed edge-to-edge center OLED/IPS LCD panel recessed inside the 3D GRAPHICA cabinet frame.
     * Matches Filament SAMPLER_2D orientation (bottom -> v=0, top -> v=1) so Canvas Bitmaps render upright.
     */
    fun buildCenterLcdMesh(engine: Engine): MeshData = mesh(engine) {
        val xMin = -0.088f
        val xMax = 0.084f
        val yMin = 0.232f
        val yMax = 0.424f
        val z = 0.0007f
        face(
            Vec(xMin, yMin, z),
            Vec(xMax, yMin, z),
            Vec(xMax, yMax, z),
            Vec(xMin, yMax, z)
        )
    }

    /**
     * Sculpted chamfered 3D metallic OLED bezel framing the center LCD panel cleanly into the cabinet.
     */
    fun buildCenterLcdBezelMesh(engine: Engine): MeshData = mesh(engine) {
        val xOut = 0.114f
        val yBot = 0.234f
        val yTop = 0.438f
        val cut = 0.012f
        val perimeter = listOf(
            Cut(Vec(-xOut + cut, yBot), 0.0042f, 1.0f),
            Cut(Vec(xOut - cut, yBot), 0.0042f, 1.0f),
            Cut(Vec(xOut, yBot + cut), 0.0042f, 1.0f),
            Cut(Vec(xOut, yTop - cut), 0.0042f, 1.0f),
            Cut(Vec(xOut - cut, yTop), 0.0042f, 1.0f),
            Cut(Vec(-xOut + cut, yTop), 0.0042f, 1.0f),
            Cut(Vec(-xOut, yTop - cut), 0.0042f, 1.0f),
            Cut(Vec(-xOut, yBot + cut), 0.0042f, 1.0f),
            Cut(Vec(-xOut + cut, yBot), 0.0042f, 1.0f)
        )
        sweep(perimeter, low = 0.0002f, high = 0.0042f, bevel = 0.40f, closed = true)
    }

    /**
     * Sculpted 3D Giant Drop-Down Oni-V Yakumono Gimmick centered at local origin (0, 0, 0).
     * Parks at top of center LCD and physically slams down across center during GIMMICK_CRASH!
     * Sits at z in [0.0117, 0.0141] (cleanly in front of 11 mm chrome balls and behind front glass).
     */
    fun buildGiantDropGimmickMesh(engine: Engine): MeshData = mesh(engine) {
        val zBack = 0.0117f
        val zFront = 0.0141f

        // 1. Massive central sculpted V-Crest emblem
        sweep(
            listOf(
                Cut(Vec(-0.068f, 0.032f), 0.0095f, 0.85f),
                Cut(Vec(-0.034f, -0.008f), 0.0115f, 1.0f),
                Cut(Vec(0.0f, -0.044f), 0.0135f, 1.0f),
                Cut(Vec(0.034f, -0.008f), 0.0115f, 1.0f),
                Cut(Vec(0.068f, 0.032f), 0.0095f, 0.85f)
            ),
            low = zBack,
            high = zFront,
            bevel = 0.42f
        )

        // 2. Twin swept Oni Horns curving aggressively upward & outward
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    Cut(Vec(sign * 0.020f, 0.006f), 0.0090f, 1.0f),
                    Cut(Vec(sign * 0.042f, 0.028f), 0.0076f, 0.96f),
                    Cut(Vec(sign * 0.062f, 0.052f), 0.0052f, 0.86f),
                    Cut(Vec(sign * 0.074f, 0.068f), 0.0024f, 0.65f)
                ),
                low = zBack + 0.0002f,
                high = zFront,
                bevel = 0.45f
            )

            // 3. Sharp lightning-blade side wings spanning out across the LCD
            sweep(
                listOf(
                    Cut(Vec(sign * 0.032f, 0.004f), 0.0072f, 0.92f),
                    Cut(Vec(sign * 0.076f, 0.012f), 0.0060f, 0.85f),
                    Cut(Vec(sign * 0.104f, -0.004f), 0.0032f, 0.68f)
                ),
                low = zBack,
                high = zFront - 0.0002f,
                bevel = 0.44f
            )

            // Secondary lower fang fins
            sweep(
                listOf(
                    Cut(Vec(sign * 0.018f, -0.022f), 0.0058f, 0.85f),
                    Cut(Vec(sign * 0.056f, -0.028f), 0.0042f, 0.75f),
                    Cut(Vec(sign * 0.082f, -0.018f), 0.0022f, 0.55f)
                ),
                low = zBack,
                high = zFront - 0.0003f,
                bevel = 0.42f
            )
        }

        // 4. Faceted central Oni jewel core boss
        boss(Vec(0f, -0.008f), 0.018f, zBack, zFront + 0.0001f, sides = 8, bevel = 0.28f)
        boss(Vec(0f, -0.008f), 0.0095f, zFront - 0.0008f, zFront + 0.0003f, sides = 12, bevel = 0.30f)
    }

    /**
     * Motorized lower-right Attacker gate flap hinged at bottom local y = 0.
     * Pivots outward around X-axis during BONUS_PAYOUT / RUSH_ST!
     */
    fun buildAttackerFlapMesh(engine: Engine): MeshData = mesh(engine) {
        loftX(
            listOf(
                XSection(-0.021f, 0.000f, 0.014f, 0.0015f, 0.0095f, 0.0014f),
                XSection(-0.016f, -0.001f, 0.017f, 0.0012f, 0.0112f, 0.0018f),
                XSection(0.016f, -0.001f, 0.017f, 0.0012f, 0.0112f, 0.0018f),
                XSection(0.021f, 0.000f, 0.014f, 0.0015f, 0.0095f, 0.0014f)
            )
        )
        // Center metallic emblem rib on flap face
        boss(Vec(0f, 0.0085f), 0.0052f, 0.0095f, 0.0124f, sides = 6, bevel = 0.25f)
    }

    /**
     * Heavy 3D parlor top speaker crown hood + right-side vertical informer pillar (右サイド告知ユニット).
     * Gives the simulator real Japanese pachinko cabinet silhouette & mechanical bulk!
     */
    fun buildTopCabinetCrownMesh(engine: Engine): MeshData = mesh(engine) {
        // 1. Sculpted twin top speaker hood across y in [0.514, 0.562]
        loftX(
            listOf(
                XSection(-0.236f, 0.514f, 0.546f, 0.014f, 0.028f, 0.004f),
                XSection(-0.195f, 0.516f, 0.558f, 0.014f, 0.036f, 0.005f),
                XSection(-0.088f, 0.520f, 0.556f, 0.014f, 0.034f, 0.005f),
                XSection(0.000f, 0.518f, 0.548f, 0.014f, 0.030f, 0.004f),
                XSection(0.088f, 0.520f, 0.556f, 0.014f, 0.034f, 0.005f),
                XSection(0.195f, 0.516f, 0.558f, 0.014f, 0.036f, 0.005f),
                XSection(0.236f, 0.514f, 0.546f, 0.014f, 0.028f, 0.004f)
            )
        )

        // 2. Twin metallic acoustic speaker rings mounted on top hood
        boss(Vec(-0.145f, 0.537f), 0.016f, 0.030f, 0.038f, sides = 20, bevel = 0.22f)
        boss(Vec(0.145f, 0.537f), 0.016f, 0.030f, 0.038f, sides = 20, bevel = 0.22f)

        // 3. Central crown jewel housing at top apex
        boss(Vec(0.0f, 0.534f), 0.019f, 0.026f, 0.036f, sides = 8, bevel = 0.26f)

        // 4. Right-side sculpted vertical informer pillar (inspired by Re:Zero right informer unit)
        loftX(
            listOf(
                XSection(0.214f, 0.240f, 0.478f, 0.014f, 0.026f, 0.003f),
                XSection(0.228f, 0.232f, 0.486f, 0.014f, 0.031f, 0.004f),
                XSection(0.242f, 0.246f, 0.472f, 0.014f, 0.024f, 0.003f)
            )
        )
        // Left-side matching lower cabinet cheek fin for symmetrical framing
        loftX(
            listOf(
                XSection(-0.242f, 0.246f, 0.472f, 0.014f, 0.024f, 0.003f),
                XSection(-0.228f, 0.232f, 0.486f, 0.014f, 0.031f, 0.004f),
                XSection(-0.214f, 0.240f, 0.478f, 0.014f, 0.026f, 0.003f)
            )
        )
    }
}

private val ORIGIN = Vec(0f, 0f)
private val DOME = Vec(0f, 0.335f)
private val FRONT = Vec(0f, 0f, 1f)
private const val STRIDE = 9 * Float.SIZE_BYTES

private data class Vec(val x: Float, val y: Float, val z: Float = 0f) {
    operator fun plus(v: Vec) = Vec(x + v.x, y + v.y, z + v.z)
    operator fun minus(v: Vec) = Vec(x - v.x, y - v.y, z - v.z)
    operator fun times(s: Float) = Vec(x * s, y * s, z * s)
    fun left() = Vec(-y, x)
    fun cross(v: Vec) = Vec(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x)
    fun length() = sqrt(x * x + y * y + z * z)
    fun unit() = this * (1f / length())
}

private data class Ring(val r: Float, val z: Float, val nr: Float = 1f, val nz: Float = 0f)
private data class Cut(val center: Vec, val width: Float, val height: Float = 1f)
private data class XSection(
    val x: Float,
    val yMin: Float,
    val yMax: Float,
    val zMin: Float,
    val zMax: Float,
    val bevel: Float
)
private data class Quat(val x: Float, val y: Float, val z: Float, val w: Float)

// Shortest rotation from +Z to N. Rotating +X and +Y by the same quaternion
// supplies T and B with T × B = N. Use the complementary half-angle formula
// in the southern hemisphere to avoid cancellation at the antipode.
private fun normalToTangentQuat(nx: Float, ny: Float, nz: Float): Quat {
    val radial = sqrt(nx * nx + ny * ny)
    if (radial == 0f) {
        return if (nz < 0f) Quat(1f, 0f, 0f, 0f) else Quat(0f, 0f, 0f, 1f)
    }
    val length = sqrt(radial * radial + nz * nz)
    val w: Float
    val scale: Float
    if (nz >= 0f) {
        w = sqrt((length + nz) / (2f * length))
        scale = 0.5f / (w * length)
    } else {
        val sine = sqrt((length - nz) / (2f * length))
        w = radial / (2f * length * sine)
        scale = sine / radial
    }
    return Quat(-ny * scale, nx * scale, 0f, w)
}

private inline fun mesh(engine: Engine, block: MeshBuilder.() -> Unit): MeshData =
    MeshBuilder().apply(block).upload(engine)

private inline fun rawProceduralMesh(block: MeshBuilder.() -> Unit): RawMesh =
    MeshBuilder().apply(block).toRawMesh()

private class MeshBuilder {
    private var vertices = FloatArray(9 * 256)
    private var indices = IntArray(768)
    private var vertexCount = 0
    private var indexCount = 0
    private var minX = Float.POSITIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var minZ = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY
    private var maxZ = Float.NEGATIVE_INFINITY

    fun vertex(p: Vec, n: Vec, u: Float, v: Float): Int {
        minX = minOf(minX, p.x)
        minY = minOf(minY, p.y)
        minZ = minOf(minZ, p.z)
        maxX = maxOf(maxX, p.x)
        maxY = maxOf(maxY, p.y)
        maxZ = maxOf(maxZ, p.z)
        val q = normalToTangentQuat(n.x, n.y, n.z)
        var i = vertexCount * 9
        if (i == vertices.size) vertices = vertices.copyOf(i * 2)
        vertices[i++] = p.x
        vertices[i++] = p.y
        vertices[i++] = p.z
        vertices[i++] = q.x
        vertices[i++] = q.y
        vertices[i++] = q.z
        vertices[i++] = q.w
        vertices[i++] = u
        vertices[i] = v
        return vertexCount++
    }

    fun triangle(a: Int, b: Int, c: Int) {
        if (indexCount == indices.size) indices = indices.copyOf(indexCount * 2)
        indices[indexCount++] = a
        indices[indexCount++] = b
        indices[indexCount++] = c
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        triangle(a, b, c)
        triangle(a, c, d)
    }

    fun face(a: Vec, b: Vec, c: Vec, d: Vec) {
        val n = (c - a).cross(d - b)
        quad(vertex(a, n, 0f, 0f), vertex(b, n, 1f, 0f), vertex(c, n, 1f, 1f), vertex(d, n, 0f, 1f))
    }

    fun plate(width: Float, height: Float, z: Float) {
        val x = width * 0.5f
        val bottom = 0.270f - height * 0.5f
        val top = 0.270f + height * 0.5f
        face(Vec(-x, bottom, z), Vec(x, bottom, z), Vec(x, top, z), Vec(-x, top, z))
    }

    /** Chamfered octagonal plate matching cabinet bezel contour while preserving exact [0..1] UVs. */
    fun chamferedPlate(width: Float, height: Float, z: Float, cut: Float) {
        val x = width * 0.5f
        val cy = 0.270f
        val bottom = cy - height * 0.5f
        val top = cy + height * 0.5f
        val n = Vec(0f, 0f, 1f)
        val centerIdx = vertex(Vec(0f, cy, z), n, 0.5f, 0.5f)
        val pts = listOf(
            Vec(-x + cut, bottom, z),
            Vec(x - cut, bottom, z),
            Vec(x, bottom + cut, z),
            Vec(x, top - cut, z),
            Vec(x - cut, top, z),
            Vec(-x + cut, top, z),
            Vec(-x, top - cut, z),
            Vec(-x, bottom + cut, z)
        )
        val ringIdx = pts.map { p ->
            val u = (p.x + x) / width
            val v = (p.y - bottom) / height
            vertex(p, n, u, v)
        }
        for (i in ringIdx.indices) {
            triangle(centerIdx, ringIdx[i], ringIdx[(i + 1) % ringIdx.size])
        }
    }

    /** Profile goes from back to front. Pole fans avoid zero-area quads. */
    fun lathe(segments: Int, rings: List<Ring>, center: Vec = ORIGIN, knurl: Float = 0f) {
        val radial = Array(segments + 1) { i ->
            val angle = 2.0 * PI * (i % segments) / segments
            Vec(cos(angle).toFloat(), sin(angle).toFloat())
        }
        var previous = 0
        for ((row, ring) in rings.withIndex()) {
            val start = vertexCount
            val v = row.toFloat() / rings.lastIndex
            val axis = center.copy(z = ring.z)
            if (ring.r == 0f) {
                vertex(axis, FRONT * ring.nz, 0.5f, v)
            } else {
                for ((i, dir) in radial.withIndex()) {
                    val r = if (i % 2 == 0) ring.r else ring.r * (1f - knurl)
                    val n = dir * ring.nr + FRONT * ring.nz
                    vertex(axis + dir * r, n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        rings[row - 1].r == 0f -> triangle(previous, b + 1, b)
                        ring.r == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    fun boss(center: Vec, r: Float, low: Float, high: Float, sides: Int, bevel: Float = 0.19f) {
        val cut = minOf(r * bevel, (high - low) * 0.31f)
        lathe(sides, listOf(
            Ring(0f, low, 0f, -1f),
            Ring(r - cut, low, 0f, -1f),
            Ring(r, low + cut), Ring(r, high - cut),
            Ring(r - cut, high, 0f, 1f),
            Ring(0f, high, 0f, 1f)
        ), center)
    }

    fun arc(
        center: Vec, radius: Float, width: Float, low: Float, high: Float,
        from: Float, to: Float, segments: Int
    ) {
        val closed = to - from == 360f
        val path = List(segments + 1) { i ->
            val step = if (closed && i == segments) 0 else i
            val angle = (from + (to - from) * step / segments) * PI / 180
            Cut(center + Vec(cos(angle).toFloat(), sin(angle).toFloat()) * radius, width)
        }
        sweep(path, low, high, closed = closed)
    }

    /**
     * Loft an octagonal section along the path. Adjacent sections share
     * normals along each flute, while the bevel edges remain crisp.
     */
    fun sweep(
        path: List<Cut>, low: Float, high: Float, bevel: Float = 0.46f,
        closed: Boolean = false
    ) {
        fun before(i: Int) = if (i > 0) i - 1 else if (closed) path.lastIndex - 1 else 0
        fun after(i: Int) = if (i < path.lastIndex) i + 1 else if (closed) 1 else i
        val length = FloatArray(path.size)
        val sections = path.mapIndexed { i, cut ->
            val center = cut.center
            if (i > 0) length[i] = length[i - 1] + (center - path[i - 1].center).length()
            val left = (path[after(i)].center - path[before(i)].center).left().unit()
            val w = cut.width
            val top = low + (high - low) * cut.height
            val b = minOf(w * bevel, (top - low) * 0.38f)
            fun point(offset: Float, z: Float) = (center + left * offset).copy(z = z)
            // CCW in the (left, +Z) plane, seen from the forward end.
            arrayOf(
                point(-w + b, low), point(w - b, low),
                point(w, low + b), point(w, top - b),
                point(w - b, top), point(-w + b, top),
                point(-w, top - b), point(-w, low + b)
            )
        }
        // UV.y crosses the lens continuously so the LED shader peaks at its centre.
        val across = floatArrayOf(0.18f, 0.82f, 1f, 1f, 0.82f, 0.18f, 0f, 0f)
        for (j in 0..7) {
            val k = (j + 1) % 8
            for ((i, section) in sections.withIndex()) {
                val a = section[j]
                val b = section[k]
                val next = sections[after(i)]
                val prev = sections[before(i)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k]))
                val u = length[i] / length.last()
                val start = vertex(a, n, u, across[j])
                vertex(b, n, u, across[k])
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }
        if (!closed) {
            for (i in listOf(0, path.lastIndex)) {
                val n = if (i == 0) path[0].center - path[1].center
                else path[i].center - path[i - 1].center
                val start = vertexCount
                val ring = sections[i]
                for (j in ring.indices) vertex(ring[j], n, i.toFloat() / path.lastIndex, j / 7f)
                for (j in 1..6) {
                    if (i == 0) triangle(start, start + j + 1, start + j)
                    else triangle(start, start + j, start + j + 1)
                }
            }
        }
    }

    /**
     * Loft a watertight chamfered octagonal section across strictly ascending X stations.
     * Each cross-section is ordered CCW when viewed from +X.
     */
    fun loftX(sections: List<XSection>) {
        require(sections.size >= 2)
        val rings = sections.map { s ->
            val b = minOf(s.bevel, (s.yMax - s.yMin) * 0.35f, (s.zMax - s.zMin) * 0.35f)
            arrayOf(
                Vec(s.x, s.yMin + b, s.zMin), Vec(s.x, s.yMax - b, s.zMin),
                Vec(s.x, s.yMax, s.zMin + b), Vec(s.x, s.yMax, s.zMax - b),
                Vec(s.x, s.yMax - b, s.zMax), Vec(s.x, s.yMin + b, s.zMax),
                Vec(s.x, s.yMin, s.zMax - b), Vec(s.x, s.yMin, s.zMin + b)
            )
        }
        val xSpan = (sections.last().x - sections.first().x).coerceAtLeast(1e-6f)
        for (j in 0..7) {
            val k = (j + 1) % 8
            val v0 = j / 8f
            val v1 = (j + 1) / 8f
            for ((i, ring) in rings.withIndex()) {
                val a = ring[j]
                val b = ring[k]
                val prev = rings[maxOf(0, i - 1)]
                val next = rings[minOf(rings.lastIndex, i + 1)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k]))
                val u = (sections[i].x - sections.first().x) / xSpan
                val start = vertex(a, n, u, v0)
                vertex(b, n, u, v1)
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }
        for (i in listOf(0, rings.lastIndex)) {
            val s = sections[i]
            val n = if (i == 0) Vec(-1f, 0f, 0f) else Vec(1f, 0f, 0f)
            val ySpan = (s.yMax - s.yMin).coerceAtLeast(1e-6f)
            val zSpan = (s.zMax - s.zMin).coerceAtLeast(1e-6f)
            val start = vertexCount
            for (p in rings[i]) {
                vertex(p, n, (p.y - s.yMin) / ySpan, (p.z - s.zMin) / zSpan)
            }
            for (j in 1..6) {
                if (i == 0) triangle(start, start + j + 1, start + j)
                else triangle(start, start + j, start + j + 1)
            }
        }
    }

    fun toRawMesh(): RawMesh {
        require(indexCount > 0) { "Cannot export empty geometry" }
        return RawMesh(
            vertices = vertices.copyOf(vertexCount * 9),
            vertexCount = vertexCount,
            indices = indices.copyOf(indexCount),
            indexCount = indexCount,
            minX = minX,
            minY = minY,
            minZ = minZ,
            maxX = maxX,
            maxY = maxY,
            maxZ = maxZ
        )
    }

    fun upload(engine: Engine): MeshData {
        require(indexCount > 0) { "Cannot upload empty geometry" }
        val vertexBytes = ByteBuffer.allocateDirect(vertexCount * STRIDE).order(ByteOrder.nativeOrder())
        vertexBytes.asFloatBuffer().put(vertices, 0, vertexCount * 9)
        val indexBytes = ByteBuffer.allocateDirect(indexCount * Int.SIZE_BYTES).order(ByteOrder.nativeOrder())
        indexBytes.asIntBuffer().put(indices, 0, indexCount)

        val vb = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(vertexCount)
            .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3, 0, STRIDE)
            .attribute(VertexAttribute.TANGENTS, 0, AttributeType.FLOAT4, 12, STRIDE)
            .attribute(VertexAttribute.UV0, 0, AttributeType.FLOAT2, 28, STRIDE)
            .build(engine)
        vb.setBufferAt(engine, 0, vertexBytes)
        val ib = IndexBuffer.Builder()
            .indexCount(indexCount)
            .bufferType(IndexBuffer.Builder.IndexType.UINT)
            .build(engine)
        ib.setBuffer(engine, indexBytes)

        val x = (minX + maxX) * 0.5f
        val y = (minY + maxY) * 0.5f
        val z = (minZ + maxZ) * 0.5f
        val bounds = Box(
            x, y, z,
            maxOf(x - minX, maxX - x, 1e-4f),
            maxOf(y - minY, maxY - y, 1e-4f),
            maxOf(z - minZ, maxZ - z, 1e-4f)
        )
        return MeshData(vb, ib, indexCount, bounds)
    }
}
