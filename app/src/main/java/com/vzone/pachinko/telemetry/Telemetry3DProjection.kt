package com.vzone.pachinko.telemetry

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Lightweight, allocation-free 3D wireframe camera & procedural geometric primitives for
 * VZone's original `V-METRIC // PROTOCOL-0` cyber-telemetry full-screen dive pachinko venue.
 *
 * Right-handed world space (matching C++20 PhysicsWorld 1:1 on the playfield plane z = 0):
 * - Playfield center: (0.0, 0.270, 0.0), circular portal r = 0.214 m
 * - +X right, +Y up, +Z toward viewer
 */
data class Vec3f(val x: Float, val y: Float, val z: Float)

data class WireEdge(val a: Vec3f, val b: Vec3f, val group: Int = 0)

data class SpatialNode(
    val id: Int,
    val label: String,
    val code: Int,
    val pos: Vec3f,
    val accentKind: Int // 0 = cyan, 1 = amber, 2 = emerald, 3 = crimson
)

data class TorusParticle(
    val u0: Float,
    val v0: Float,
    val speedU: Float,
    val speedV: Float,
    val radialJitter: Float,
    val size: Float,
    val tier: Int // 0 = core white, 1 = cyan filament, 2 = emerald ring, 3 = crimson flare
)

class TelemetryCamera3D {
    private var eyeX = 0f; private var eyeY = 0.24f; private var eyeZ = 1.05f
    private var rightX = 1f; private var rightY = 0f; private var rightZ = 0f
    private var upX = 0f; private var upY = 1f; private var upZ = 0f
    private var fwdX = 0f; private var fwdY = 0f; private var fwdZ = -1f
    private var focalPx = 900f
    private var halfW = 540f
    private var halfH = 1200f

    fun configure(
        eyeX: Float, eyeY: Float, eyeZ: Float,
        targetX: Float, targetY: Float, targetZ: Float,
        fovVerticalDeg: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        rollRad: Float = 0f
    ) {
        this.eyeX = eyeX; this.eyeY = eyeY; this.eyeZ = eyeZ
        this.halfW = viewportWidth * 0.5f
        this.halfH = viewportHeight * 0.5f

        var fx = targetX - eyeX
        var fy = targetY - eyeY
        var fz = targetZ - eyeZ
        val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6f)
        fx /= fLen; fy /= fLen; fz /= fLen
        fwdX = fx; fwdY = fy; fwdZ = fz

        // World up rolled slightly if rollRad != 0
        val wUpX = sin(rollRad)
        val wUpY = cos(rollRad)
        val wUpZ = 0f

        // right = normalize(fwd x worldUp)
        var rx = fy * wUpZ - fz * wUpY
        var ry = fz * wUpX - fx * wUpZ
        var rz = fx * wUpY - fy * wUpX
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-6f)
        rx /= rLen; ry /= rLen; rz /= rLen
        rightX = rx; rightY = ry; rightZ = rz

        // trueUp = right x fwd
        upX = ry * fz - rz * fy
        upY = rz * fx - rx * fz
        upZ = rx * fy - ry * fx

        val halfTan = tan(fovVerticalDeg.toDouble() * PI / 360.0).toFloat().coerceAtLeast(0.05f)
        // Use min(halfH, halfW * 1.6f) so both portrait & landscape frame crisply
        focalPx = halfH / halfTan
    }

    /**
     * Projects world point `(wx, wy, wz)` into screen pixels `out[0] = sx, out[1] = sy, out[2] = depthZ, out[3] = pxPerMeter`.
     * Returns `true` when in front of near clip (`depthZ > 0.035f`). Zero heap allocations!
     */
    fun project(wx: Float, wy: Float, wz: Float, out: FloatArray): Boolean {
        val dx = wx - eyeX
        val dy = wy - eyeY
        val dz = wz - eyeZ
        val depth = dx * fwdX + dy * fwdY + dz * fwdZ
        if (depth <= 0.035f) {
            out[2] = depth
            return false
        }
        val camX = dx * rightX + dy * rightY + dz * rightZ
        val camY = dx * upX + dy * upY + dz * upZ
        val pxPerM = focalPx / depth
        out[0] = halfW + camX * pxPerM
        out[1] = halfH - camY * pxPerM
        out[2] = depth
        out[3] = pxPerM
        return true
    }
}

object TelemetryWireframeGeometry {

    // Group tags for multi-tone CAD blueprint rendering
    const val GROUP_CHASSIS = 0
    const val GROUP_PORTAL = 1
    const val GROUP_DIAL = 2
    const val GROUP_ACCENT = 3

    /**
     * Original VZone CAD blueprint pachinko cabinet monolith:
     * deep beveled shell, double-concentric 48-seg glass portal, lower instrument bay & twin rotary dials.
     */
    val cabinetEdges: List<WireEdge> by lazy { buildCabinetWireframe() }

    /** Regular 12-vertex / 30-edge 3D icosahedron for Reach Node Dive orbital polyhedron cage. */
    val icosahedronEdges: List<WireEdge> by lazy { buildIcosahedronEdges() }

    /** Inner counter-rotating 6-vertex / 12-edge 3D octahedron core. */
    val octahedronEdges: List<WireEdge> by lazy { buildOctahedronEdges() }

    /** Deterministic 26-node 3D spatial network threading behind the glass (`z in [-2.4, +0.02]`). */
    val spatialNodes: List<SpatialNode> by lazy { buildSpatialNodes() }

    /** Connected network edges linking adjacent spatial nodes. */
    val spatialNetLinks: List<Pair<Int, Int>> by lazy { buildSpatialNetLinks(spatialNodes) }

    /** 720 parametric 3D particles forming the rotating Event Horizon Torus (`事象地平 HORIZON`). */
    val horizonParticles: List<TorusParticle> by lazy { buildHorizonTorusParticles() }

    /**
     * Crisp 5x7 square LED dot-matrix glyphs for giant 3D perspective reels & payout counters.
     * Each string is 5 chars wide ('#' = lit LED pixel, '.' = off), 7 rows tall.
     */
    val dotMatrixGlyphs: Map<Char, Array<String>> = mapOf(
        '0' to arrayOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
        '1' to arrayOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        '2' to arrayOf(".###.", "#...#", "....#", "..##.", ".#...", "#....", "#####"),
        '3' to arrayOf(".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###."),
        '4' to arrayOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        '5' to arrayOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        '6' to arrayOf(".###.", "#....", "####.", "#...#", "#...#", "#...#", ".###."),
        '7' to arrayOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
        '8' to arrayOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        '9' to arrayOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
        'R' to arrayOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
        'U' to arrayOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'S' to arrayOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
        'H' to arrayOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'V' to arrayOf("#...#", "#...#", "#...#", "#...#", ".#.#.", ".#.#.", "..#.."),
        '+' to arrayOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
        '-' to arrayOf(".....", ".....", ".....", "#####", ".....", ".....", ".....")
    )

    private fun buildCabinetWireframe(): List<WireEdge> {
        val out = ArrayList<WireEdge>(360)

        fun addBox(x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, group: Int) {
            val f0 = Vec3f(x0, y0, z1); val f1 = Vec3f(x1, y0, z1)
            val f2 = Vec3f(x1, y1, z1); val f3 = Vec3f(x0, y1, z1)
            val b0 = Vec3f(x0, y0, z0); val b1 = Vec3f(x1, y0, z0)
            val b2 = Vec3f(x1, y1, z0); val b3 = Vec3f(x0, y1, z0)
            out.add(WireEdge(f0, f1, group)); out.add(WireEdge(f1, f2, group))
            out.add(WireEdge(f2, f3, group)); out.add(WireEdge(f3, f0, group))
            out.add(WireEdge(b0, b1, group)); out.add(WireEdge(b1, b2, group))
            out.add(WireEdge(b2, b3, group)); out.add(WireEdge(b3, b0, group))
            out.add(WireEdge(b0, f0, group)); out.add(WireEdge(b1, f1, group))
            out.add(WireEdge(b2, f2, group)); out.add(WireEdge(b3, f3, group))
        }

        fun addRing(cx: Float, cy: Float, z: Float, r: Float, segs: Int, group: Int) {
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * ((i + 1) % segs) / segs).toFloat()
                out.add(
                    WireEdge(
                        Vec3f(cx + r * cos(a0), cy + r * sin(a0), z),
                        Vec3f(cx + r * cos(a1), cy + r * sin(a1), z),
                        group
                    )
                )
            }
        }

        // 1. Main deep CAD cabinet chassis monolith (angled 3/4 silhouette)
        addBox(-0.256f, 0.256f, -0.145f, 0.545f, -0.072f, 0.022f, GROUP_CHASSIS)
        // Recessed lower instrument console deck protruding slightly forward
        addBox(-0.252f, 0.252f, -0.145f, 0.020f, 0.022f, 0.068f, GROUP_CHASSIS)
        // Subtle architectural horizontal dividing rib & vertical measurement ribs
        out.add(WireEdge(Vec3f(-0.256f, 0.020f, 0.022f), Vec3f(0.256f, 0.020f, 0.022f), GROUP_CHASSIS))
        out.add(WireEdge(Vec3f(-0.252f, -0.028f, 0.068f), Vec3f(0.252f, -0.028f, 0.068f), GROUP_CHASSIS))

        // 2. Triple-stepped circular CAD glass portal framing the live 480 Hz playfield
        val cx = 0f; val cy = 0.270f
        addRing(cx, cy, 0.000f, 0.208f, 48, GROUP_PORTAL)
        addRing(cx, cy, 0.022f, 0.214f, 48, GROUP_PORTAL)
        addRing(cx, cy, 0.036f, 0.226f, 48, GROUP_PORTAL)
        // 12 radial CAD strut ribs connecting inner & outer portal bezel rings
        for (i in 0 until 12) {
            val a = (2.0 * PI * i / 12.0).toFloat()
            val c = cos(a); val s = sin(a)
            out.add(
                WireEdge(
                    Vec3f(cx + 0.208f * c, cy + 0.208f * s, 0.000f),
                    Vec3f(cx + 0.226f * c, cy + 0.226f * s, 0.036f),
                    GROUP_PORTAL
                )
            )
        }

        // 3. Recessed central 7-seg / PUSH instrument bay + twin 3D wireframe rotary dials below console!
        addBox(-0.185f, -0.065f, -0.118f, -0.056f, 0.068f, 0.078f, GROUP_ACCENT)
        // Center fine-tuning dial & right main handle rotary dial
        val dialSpecs = arrayOf(
            Triple(0.030f, -0.088f, 0.034f),
            Triple(0.168f, -0.088f, 0.044f)
        )
        for ((dx, dy, dr) in dialSpecs) {
            addRing(dx, dy, 0.068f, dr, 24, GROUP_DIAL)
            addRing(dx, dy, 0.098f, dr * 0.86f, 24, GROUP_DIAL)
            for (k in 0 until 8) {
                val a = (2.0 * PI * k / 8.0).toFloat()
                out.add(
                    WireEdge(
                        Vec3f(dx + dr * cos(a), dy + dr * sin(a), 0.068f),
                        Vec3f(dx + dr * 0.86f * cos(a), dy + dr * 0.86f * sin(a), 0.098f),
                        GROUP_DIAL
                    )
                )
            }
        }

        return out
    }

    private fun buildIcosahedronEdges(): List<WireEdge> {
        val phi = ((1.0 + sqrt(5.0)) * 0.5).toFloat()
        val raw = arrayOf(
            Vec3f(-1f, phi, 0f), Vec3f(1f, phi, 0f), Vec3f(-1f, -phi, 0f), Vec3f(1f, -phi, 0f),
            Vec3f(0f, -1f, phi), Vec3f(0f, 1f, phi), Vec3f(0f, -1f, -phi), Vec3f(0f, 1f, -phi),
            Vec3f(phi, 0f, -1f), Vec3f(phi, 0f, 1f), Vec3f(-phi, 0f, -1f), Vec3f(-phi, 0f, 1f)
        ).map { v ->
            val l = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
            Vec3f(v.x / l, v.y / l, v.z / l)
        }
        val edges = ArrayList<WireEdge>(30)
        // Two vertices of a unit icosahedron share an edge iff their squared distance is ~1.1056 (< 1.35)
        for (i in raw.indices) {
            for (j in i + 1 until raw.size) {
                val dx = raw[i].x - raw[j].x
                val dy = raw[i].y - raw[j].y
                val dz = raw[i].z - raw[j].z
                val d2 = dx * dx + dy * dy + dz * dz
                if (d2 < 1.35f) {
                    edges.add(WireEdge(raw[i], raw[j], 0))
                }
            }
        }
        return edges
    }

    private fun buildOctahedronEdges(): List<WireEdge> {
        val v = arrayOf(
            Vec3f(1f, 0f, 0f), Vec3f(-1f, 0f, 0f),
            Vec3f(0f, 1f, 0f), Vec3f(0f, -1f, 0f),
            Vec3f(0f, 0f, 1f), Vec3f(0f, 0f, -1f)
        )
        val pairs = arrayOf(
            0 to 2, 0 to 3, 0 to 4, 0 to 5,
            1 to 2, 1 to 3, 1 to 4, 1 to 5,
            2 to 4, 4 to 3, 3 to 5, 5 to 2
        )
        return pairs.map { (a, b) -> WireEdge(v[a], v[b], 1) }
    }

    private fun buildSpatialNodes(): List<SpatialNode> {
        val nodes = ArrayList<SpatialNode>(26)
        var s = 0x5EED4041L
        fun rnd(): Float {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 40).toInt() and 0xFFFFFF) / 16777215f
        }
        val tags = arrayOf("NODE", "LINK", "GATE", "HUB", "SYNC", "CORE")
        for (i in 0 until 26) {
            val t = i / 25f
            val angle = i * 1.18f + 0.4f
            val radius = (0.14f + 0.42f * (1f - t * 0.45f)) * (0.65f + 0.55f * rnd())
            val wx = cos(angle) * radius
            val wy = 0.270f + sin(angle) * radius * 0.85f
            val wz = -0.08f - t * 2.35f
            val code = 120 + ((rnd() * 820f).toInt())
            val tag = if (i == 25) "捕捉口 INTAKE" else "${tags[i % tags.size]} ${i + 1} · $code"
            val accent = when {
                i == 25 -> 3
                i % 5 == 0 -> 1
                i % 3 == 0 -> 2
                else -> 0
            }
            nodes.add(SpatialNode(i + 1, tag, code, Vec3f(wx, wy, wz), accent))
        }
        return nodes
    }

    private fun buildSpatialNetLinks(nodes: List<SpatialNode>): List<Pair<Int, Int>> {
        val links = ArrayList<Pair<Int, Int>>(64)
        for (i in 0 until nodes.lastIndex) {
            links.add(i to (i + 1))
            if (i + 2 < nodes.size) links.add(i to (i + 2))
            if (i + 4 < nodes.size && (i % 2 == 0)) links.add(i to (i + 4))
        }
        return links
    }

    private fun buildHorizonTorusParticles(): List<TorusParticle> {
        val count = 720
        val out = ArrayList<TorusParticle>(count)
        var s = 0x70905A11L
        fun rnd(): Float {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 40).toInt() and 0xFFFFFF) / 16777215f
        }
        val twoPi = (2.0 * PI).toFloat()
        for (i in 0 until count) {
            val u0 = (i.toFloat() / count) * twoPi * 13f + rnd() * 0.28f
            val v0 = (i.toFloat() / count) * twoPi * 31f + rnd() * 0.35f
            val speedU = 0.16f + rnd() * 0.22f
            val speedV = 0.45f + rnd() * 0.55f
            val jitter = (rnd() - 0.5f) * 0.11f
            val size = 1.4f + rnd() * 2.4f
            val tier = when {
                i % 19 == 0 -> 3 // crimson glitch spark
                i % 5 == 0 -> 2  // emerald telemetry dot
                i % 3 == 0 -> 1  // cyan filament dot
                else -> 0        // crisp white starlight dot
            }
            out.add(TorusParticle(u0, v0, speedU, speedV, jitter, size, tier))
        }
        return out
    }
}
