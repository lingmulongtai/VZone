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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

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
        headRadius: Float = 0.00180f,
        height: Float = 0.0132f
    ): MeshData = buildBrassPinRaw(shaftRadius, headRadius, height).upload(engine)

    internal fun buildBrassPinRaw(
        shaftRadius: Float = 0.00095f,
        headRadius: Float = 0.00180f,
        height: Float = 0.0132f
    ): RawMesh = rawProceduralMesh {
        // Lathe-turned Japanese pachinko brass nail (真鍮釘) sculpted for 28-deg Nail Lab macro clarity:
        // - Unified 3.60 mm pin head diameter (headRadius = 0.00180 m, matching C++ 3.0 mm physics proportions)
        //   with crisp chamfered lathe specular crown ring & undercut shadow collar.
        // - Grounded seating washer/collar flange (z in [0.0000, 0.0009], r = 1.62 mm -> 1.24 mm -> 0.95 mm)
        //   nestled cleanly inside the head diameter with a recessed contact-shadow chamfer groove.
        // - Default height stays 13.2 mm to match C++ kPinHeight (0.0132f) and clear kFrontGlassZ (0.0144f);
        //   passing height = 0.0210f scales the sharp turned crown ring cleanly into z ~ 0.0175..0.0210.
        val scale = height / 0.0132f
        val baseOuterR = minOf(headRadius * 0.90f, shaftRadius * (0.00162f / 0.00095f))
        val baseMidR = minOf(baseOuterR * 0.89f, shaftRadius * (0.00144f / 0.00095f))
        val baseTaperR = minOf(baseMidR * 0.86f, shaftRadius * (0.00124f / 0.00095f))
        val neckBotZ = 0.00915f * scale
        val undercutZ = 0.01032f * scale
        val rimZBot = 0.01062f * scale
        val rimZTop = 0.01128f * scale
        val crownGrooveZ = 0.01156f * scale
        val crownLipZ = 0.01182f * scale
        val bevelTopR = headRadius * 0.80f
        val bevelTopZ = 0.01212f * scale
        val domeRise = height - bevelTopZ
        val profile = buildList {
            // Grounded recessed seating washer/collar flange (z in [0.0000, 0.00090])
            add(0f to 0f)
            add(baseOuterR * 0.94f to 0f)
            add(baseOuterR to 0.00008f)
            add(baseOuterR to 0.00038f)
            add(baseMidR to 0.00056f)
            // Recessed shadow-catching chamfer groove ringing the nail entry point
            add(baseTaperR * 1.03f to 0.00050f)
            add(baseTaperR * 1.03f to 0.00068f)
            add(baseTaperR to 0.00090f)
            // Clean tapered transition collar into the 0.95 mm lathe-turned brass shaft
            add(shaftRadius * 1.18f to 0.00104f)
            add(shaftRadius to 0.00118f)
            // Turned brass shaft with subtle barrel tension & neck relief line
            add(shaftRadius * 1.02f to 0.00540f * scale)
            add(shaftRadius * 1.04f to neckBotZ)
            // Machined neck undercut ring & sharp flared shoulder collar under head
            add(shaftRadius * 0.97f to neckBotZ + 0.00022f * scale)
            add(headRadius * 0.64f to 0.00975f * scale)
            add(headRadius * 0.84f to 0.01012f * scale)
            // Sharp undercut shadow groove directly beneath the head rim girdle
            add(headRadius * 0.80f to undercutZ)
            add(headRadius * 0.98f to undercutZ + 0.00018f * scale)
            // Bright cylindrical head rim girdle
            add(headRadius to rimZBot)
            add(headRadius to rimZTop)
            // Sharp lathe-turned crown ring notch framing the domed specular brass cap
            add(headRadius * 0.95f to rimZTop + 0.00014f * scale)
            add(headRadius * 0.86f to crownGrooveZ)
            add(headRadius * 0.91f to crownLipZ)
            add(bevelTopR to bevelTopZ)
            // Smooth 8-step domed specular brass crown peaking cleanly at z = height
            val domeSteps = 8
            for (i in 1 until domeSteps) {
                val phi = (PI * 0.5 * i / domeSteps)
                val r = bevelTopR * cos(phi).toFloat()
                val z = bevelTopZ + domeRise * sin(phi).toFloat()
                add(r to z)
            }
            add(0f to height)
        }
        // Compute analytically outward segment normals (+dz, -dr) averaged smoothly per ring
        // so zero vertices invert even across crisp undercuts & recessed seating grooves.
        val rings = profile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == profile.lastIndex -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = profile[i - 1]
                    val (rn, zn) = profile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
        lathe(32, rings)
    }

    /**
     * Razor-clean closed ultra-thin annular chamfered mounting socket AO collar seated tightly around
     * every brass nail base (`innerR = 0.00090 m`, `outerR = 0.00184 m`, `z in [0.00004, 0.00024]`,
     * 24 segments) — subtle 0.22 mm shadow rim past the `r = 0.00162 m` brass seating washer for
     * realistic board-socket anchoring at 28-deg macro without oversized dark rings.
     */
    fun buildPinSocketAoMesh(engine: Engine): MeshData = buildPinSocketAoRaw().upload(engine)

    internal fun buildPinSocketAoRaw(): RawMesh = rawProceduralMesh {
        val innerR = 0.00090f
        val outerR = 0.00184f
        val zMin = 0.00004f
        val zMax = 0.00024f
        val profile = listOf(
            (innerR + 0.00005f) to zMin,       // 0: inner bottom seating corner
            (outerR - 0.00006f) to zMin,       // 1: outer bottom seating corner
            outerR to 0.00008f,                // 2: outer chamfered bottom lip
            outerR to 0.00012f,                // 3: outer perimeter skirt
            0.00176f to 0.00018f,              // 4: outer subtle contact-shadow bevel
            0.00168f to zMax,                  // 5: outer socket bezel crown
            0.00156f to zMax,                  // 6: inner socket bezel crown (tucked cleanly under washer!)
            0.00142f to 0.00018f,              // 7: recessed inner collar transition
            (innerR + 0.00007f) to 0.00015f,   // 8: inner bore top chamfer
            innerR to 0.00011f,                // 9: inner bore upper wall
            innerR to 0.00007f                 // 10: inner bore lower wall
        )
        val n = profile.size
        // Closed cyclic annular ring loop with analytical outward normals (+dz, -dr)
        val rings = List(n + 1) { idx ->
            val i = idx % n
            val (r, z) = profile[i]
            val (rp, zp) = profile[(i + n - 1) % n]
            val (rn, zn) = profile[(i + 1) % n]
            val d1r = r - rp; val d1z = z - zp
            val d2r = rn - r; val d2z = zn - z
            val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
            val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
            val nr = d1z / l1 + d2z / l2
            val nz = -d1r / l1 - d2r / l2
            val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
            Ring(r, z, nr / nl, nz / nl)
        }
        lathe(24, rings, ORIGIN)
    }

    /**
     * Analytical directional cast-shadow decal quad seated at `z = 0.00028 m` (cleanly above
     * the `z = 0` playfield & `z = 0.00024` socket collar and cleanly below the brass washer
     * upper bevel & `z = 0.00045` ball contact shadows). Spans local `x in [-8.8, +3.8] mm`,
     * `y in [-13.2, +3.8] mm` to enclose the full `(-3.86, -8.37) mm` key-light shaft + head shadow!
     */
    fun buildPinCastShadowMesh(engine: Engine): MeshData = mesh(engine) {
        val xMin = -0.0088f
        val xMax = 0.0038f
        val yMin = -0.0132f
        val yMax = 0.0038f
        val z = 0.00028f
        val n = Vec(0f, 0f, 1f)
        val a = vertex(Vec(xMin, yMin, z), n, 0f, 0f)
        val b = vertex(Vec(xMax, yMin, z), n, 1f, 0f)
        val c = vertex(Vec(xMax, yMax, z), n, 1f, 1f)
        val d = vertex(Vec(xMin, yMax, z), n, 0f, 1f)
        quad(a, b, c, d)
    }

    /**
     * 8 CNC-machined stainless-chrome glass-retaining pan-head socket cap screws bolted symmetrically
     * around the circular cabinet portal bezel crown (`center = (0.0, 0.270)`, `r = 0.2172 m`,
     * `z in [0.0468, 0.0504]`, clear of Pato-Light, top halo gear, and all ball lanes).
     */
    fun buildPlayfieldPerimeterScrewsMesh(engine: Engine): MeshData =
        buildPlayfieldPerimeterScrewsRaw().upload(engine)

    internal fun buildPlayfieldPerimeterScrewsRaw(): RawMesh = rawProceduralMesh {
        val portalCx = 0.0f
        val portalCy = 0.270f
        val boltRadius = 0.2172f
        val zMin = 0.0468f
        val zMax = 0.0504f
        val dz = zMax - zMin
        val rHead = 0.0034f
        val anglesDeg = floatArrayOf(22f, 68f, 112f, 158f, 202f, 248f, 292f, 338f)

        val profile = listOf(
            0.00f to zMin,
            (rHead * 0.94f) to zMin,
            rHead to (zMin + dz * 0.14f),
            rHead to (zMin + dz * 0.42f),
            (rHead * 0.90f) to (zMin + dz * 0.56f),
            (rHead * 0.80f) to (zMin + dz * 0.60f),
            (rHead * 0.76f) to (zMin + dz * 0.78f),
            (rHead * 0.62f) to (zMin + dz * 0.94f),
            (rHead * 0.46f) to zMax,
            (rHead * 0.36f) to zMax,
            (rHead * 0.30f) to (zMin + dz * 0.88f),
            (rHead * 0.28f) to (zMin + dz * 0.54f),
            (rHead * 0.20f) to (zMin + dz * 0.46f),
            0.00f to (zMin + dz * 0.42f)
        )
        val rings = profile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == profile.lastIndex -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = profile[i - 1]
                    val (rn, zn) = profile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
        for (deg in anglesDeg) {
            val rad = deg * PI / 180.0
            val sx = portalCx + boltRadius * cos(rad).toFloat()
            val sy = portalCy + boltRadius * sin(rad).toFloat()
            lathe(20, rings, Vec(sx, sy, 0f))
        }
    }

    /**
     * Sleek chamfered stadium-shaped 3D raised metallic bezel frame (`totalWidth = 0.080 m`,
     * `totalHeight = 0.026 m`, `rimWidth = 0.0028 m`, `z in [0.00010, 0.00210]`, 32-segment semicircular
     * ends, centered at `(0, 0)` so renderer translates it cleanly to `(0.0, 0.100)`).
     * Frames the 2048 px inlaid `START` plate with true 3D oblique metallic bevel highlights at 28-deg macro!
     */
    fun buildStartMedallionBezelMesh(engine: Engine): MeshData = buildStartMedallionBezelRaw().upload(engine)

    internal fun buildStartMedallionBezelRaw(): RawMesh = rawProceduralMesh {
        val totalWidth = 0.080f
        val totalHeight = 0.026f
        val rimWidth = 0.0028f
        val zMin = 0.00010f
        val zMax = 0.00210f
        val endSegments = 32
        val straightSegments = 6

        val outerR = totalHeight * 0.5f // 0.0130 m
        val halfStraight = totalWidth * 0.5f - outerR // 0.0270 m

        // Build strictly CCW stadium perimeter stations: (centerX, outwardNormalX, outwardNormalY)
        data class StadiumStation(val cx: Float, val nx: Float, val ny: Float, val u: Float)

        val stations = ArrayList<StadiumStation>(endSegments * 2 + straightSegments * 2)
        val arcLen = (PI * outerR).toFloat()
        val straightLen = 2f * halfStraight
        val totalPerim = 2f * (arcLen + straightLen)

        // 1. Right semicircle: -90 deg -> +90 deg (32 segments, 33 points)
        for (i in 0..endSegments) {
            val frac = i.toFloat() / endSegments
            val ang = -PI * 0.5 + PI * frac
            val dist = arcLen * frac
            stations.add(StadiumStation(halfStraight, cos(ang).toFloat(), sin(ang).toFloat(), dist / totalPerim))
        }
        // 2. Top straight rail: +halfStraight -> -halfStraight (interior points 1..straightSegments-1)
        for (k in 1 until straightSegments) {
            val frac = k.toFloat() / straightSegments
            val cx = halfStraight - straightLen * frac
            val dist = arcLen + straightLen * frac
            stations.add(StadiumStation(cx, 0f, 1f, dist / totalPerim))
        }
        // 3. Left semicircle: +90 deg -> +270 deg (32 segments, 33 points)
        for (i in 0..endSegments) {
            val frac = i.toFloat() / endSegments
            val ang = PI * 0.5 + PI * frac
            val dist = arcLen + straightLen + arcLen * frac
            stations.add(StadiumStation(-halfStraight, cos(ang).toFloat(), sin(ang).toFloat(), dist / totalPerim))
        }
        // 4. Bottom straight rail: -halfStraight -> +halfStraight (interior points 1..straightSegments-1)
        for (k in 1 until straightSegments) {
            val frac = k.toFloat() / straightSegments
            val cx = -halfStraight + straightLen * frac
            val dist = 2f * arcLen + straightLen + straightLen * frac
            stations.add(StadiumStation(cx, 0f, -1f, dist / totalPerim))
        }

        // Precision 12-point stepped watch-bezel cross-section: (d = inward offset [0..rimWidth], z in [zMin..zMax])
        // Moving CCW around station loop (+T) and forward along profile (d_m -> d_{m+1}, z_m -> z_{m+1})
        // yields strictly outward normal (+dz) * n_out + (-dr) * (+Z) where dr = -(d_{m+1} - d_m).
        val profile = listOf(
            (rimWidth - 0.00018f) to zMin,       // 0: inner bottom seating edge
            0.00018f to zMin,                    // 1: outer bottom seating edge
            0.00000f to (zMin + 0.00018f),       // 2: outer plinth lower edge (exact ±0.040 x ±0.013!)
            0.00000f to (zMin + 0.00072f),       // 3: outer vertical bezel shoulder
            0.00038f to (zMin + 0.00126f),       // 4: lower oblique specular chamfer
            0.00084f to (zMax - 0.00024f),       // 5: upper mirror crown bevel
            0.00116f to zMax,                    // 6: outer top specular crest (z = 0.00210!)
            0.00172f to zMax,                    // 7: inner top specular crest (z = 0.00210!)
            0.00210f to (zMax - 0.00026f),       // 8: inner oblique reveal bevel
            0.00256f to (zMin + 0.00084f),       // 9: steep inner window reveal
            rimWidth to (zMin + 0.00048f),       // 10: inner aperture lip
            rimWidth to (zMin + 0.00018f)        // 11: inner aperture base
        )

        val numStations = stations.size
        val numProfile = profile.size
        // Emit crisp per-band bevel facets with smooth curved normals along the 32-segment semicircular ends
        for (m in 0 until numProfile) {
            val mNext = (m + 1) % numProfile
            val (d0, z0) = profile[m]
            val (d1, z1) = profile[mNext]
            val dr = -(d1 - d0) // radial outward change
            val dz = z1 - z0
            val segLen = sqrt(dr * dr + dz * dz).coerceAtLeast(1e-9f)
            val nr = dz / segLen
            val nz = -dr / segLen
            val v0 = m.toFloat() / numProfile
            val v1 = (m + 1).toFloat() / numProfile
            val r0 = outerR - d0
            val r1 = outerR - d1

            val row0 = IntArray(numStations + 1)
            val row1 = IntArray(numStations + 1)
            for (s in 0..numStations) {
                val st = stations[s % numStations]
                val u = if (s == numStations) 1f else st.u
                val n = Vec(st.nx * nr, st.ny * nr, nz)
                row0[s] = vertex(Vec(st.cx + st.nx * r0, st.ny * r0, z0), n, u, v0)
                row1[s] = vertex(Vec(st.cx + st.nx * r1, st.ny * r1, z1), n, u, v1)
            }
            for (s in 0 until numStations) {
                quad(row0[s], row0[s + 1], row1[s + 1], row1[s])
            }
        }
    }

    /**
     * Closed 16-facet brilliant-cut gemstone (hexadecagonal flat table + staggered twin-tier
     * sloped crown bevel & star facets + crisp girdle + recessed pavilion base seated cleanly at
     * `z in [0.00010, height]`) designed to mount inside the left & right jewel circles of the
     * 3D `START` medallion.
     */
    fun buildFacetedJewelMesh(
        engine: Engine,
        radius: Float = 0.0046f,
        height: Float = 0.0022f
    ): MeshData = buildFacetedJewelRaw(radius, height).upload(engine)

    internal fun buildFacetedJewelRaw(
        radius: Float = 0.0046f,
        height: Float = 0.0022f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0f && height > 0.0002f)
        val zMin = minOf(0.00010f, height * 0.10f)
        val span = height - zMin
        val sides = 16
        val halfStep = PI / sides

        fun ring(r: Float, z: Float, angleOffset: Double = 0.0): Array<Vec> = Array(sides) { i ->
            val ang = 2.0 * PI * i / sides + angleOffset
            Vec(cos(ang).toFloat() * r, sin(ang).toFloat() * r, z)
        }

        fun facetTri(
            a: Vec, b: Vec, c: Vec,
            ua: Float, va: Float,
            ub: Float, vb: Float,
            uc: Float, vc: Float
        ) {
            val n = (b - a).cross(c - a).unit()
            triangle(vertex(a, n, ua, va), vertex(b, n, ub, vb), vertex(c, n, uc, vc))
        }

        fun facetQuad(
            a: Vec, b: Vec, c: Vec, d: Vec,
            u0: Float, v0: Float, u1: Float, v1: Float
        ) {
            val n = (c - a).cross(d - b).unit()
            quad(
                vertex(a, n, u0, v0),
                vertex(b, n, u1, v0),
                vertex(c, n, u1, v1),
                vertex(d, n, u0, v1)
            )
        }

        val zGirdleBot = zMin + span * 0.30f
        val zGirdleTop = zMin + span * 0.42f
        val zCrownMid = zMin + span * 0.74f

        val rBase = ring(radius * 0.62f, zMin)
        val rGirdleB = ring(radius, zGirdleBot)
        val rGirdleT = ring(radius, zGirdleTop)
        // Staggered half-step ring creates crisp brilliant-cut triangular bezel & star facets!
        val rCrownM = ring(radius * 0.78f, zCrownMid, angleOffset = halfStep)
        val rTable = ring(radius * 0.56f, height)

        val pBot = Vec(0f, 0f, zMin)
        val pTop = Vec(0f, 0f, height)

        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val u0 = i.toFloat() / sides
            val u1 = (i + 1).toFloat() / sides
            val uMid = (i + 0.5f) / sides

            // Recessed flat pavilion seating base (-Z)
            facetTri(rBase[j], rBase[i], pBot, u1, 0.0f, u0, 0.0f, 0.5f, 0.0f)
            // 16 sloped recessed pavilion facets
            facetQuad(rBase[i], rBase[j], rGirdleB[j], rGirdleB[i], u0, 0.05f, u1, 0.25f)
            // 16 crisp vertical girdle facets (exact ±radius on 0/90/180/270 deg axes!)
            facetQuad(rGirdleB[i], rGirdleB[j], rGirdleT[j], rGirdleT[i], u0, 0.25f, u1, 0.40f)
            // 32 staggered lower crown / upper-girdle brilliant facets
            facetTri(rGirdleT[i], rGirdleT[j], rCrownM[i], u0, 0.40f, u1, 0.40f, uMid, 0.68f)
            facetTri(rGirdleT[j], rCrownM[j], rCrownM[i], u1, 0.40f, (j + 0.5f) / sides, 0.68f, uMid, 0.68f)
            // 32 staggered upper crown / star brilliant facets meeting the flat table
            facetTri(rCrownM[i], rCrownM[j], rTable[j], uMid, 0.68f, (j + 0.5f) / sides, 0.68f, u1, 0.92f)
            facetTri(rCrownM[i], rTable[j], rTable[i], uMid, 0.68f, u1, 0.92f, u0, 0.92f)
            // Flat 16-sided brilliant-cut gemstone table (+Z)
            facetTri(rTable[i], rTable[j], pTop, u0, 0.92f, u1, 0.92f, 0.5f, 1.0f)
        }
    }

    /**
     * Closed lathe-turned CNC button-head flange screw with recessed center socket dimple
     * (`z in [0.00005, height]`, default `radius = 0.00145 m`, `height = 0.00080 m`) to mount
     * at 4 corners around the Heso pocket collar in mirror steel (`graphicaChromeHardware`).
     */
    fun buildMicroScrewMesh(
        engine: Engine,
        radius: Float = 0.00145f,
        height: Float = 0.00080f
    ): MeshData = buildMicroScrewRaw(radius, height).upload(engine)

    internal fun buildMicroScrewRaw(
        radius: Float = 0.00145f,
        height: Float = 0.00080f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0f && height > 0.00010f)
        val zMin = minOf(0.00005f, height * 0.12f)
        val dz = height - zMin

        val profile = listOf(
            // Closed machined seating underside
            0.00f to zMin,
            (radius * 0.94f) to zMin,
            // Outer machined flange collar rim (exact ±radius)
            radius to (zMin + dz * 0.08f),
            radius to (zMin + dz * 0.24f),
            (radius * 0.92f) to (zMin + dz * 0.34f),
            // Recessed flange-to-button washer shoulder step
            (radius * 0.80f) to (zMin + dz * 0.36f),
            // Smooth CNC-turned domed button head rising to crest at z = height
            (radius * 0.78f) to (zMin + dz * 0.56f),
            (radius * 0.68f) to (zMin + dz * 0.78f),
            (radius * 0.54f) to (zMin + dz * 0.94f),
            (radius * 0.42f) to height,
            (radius * 0.34f) to height,
            // Crisp recessed center socket chamfer, steep wall & concave socket dimple floor
            (radius * 0.29f) to (zMin + dz * 0.90f),
            (radius * 0.27f) to (zMin + dz * 0.58f),
            (radius * 0.21f) to (zMin + dz * 0.50f),
            0.00f to (zMin + dz * 0.46f)
        )

        // Analytical outward lathe normals (+dz, -dr) averaged smoothly per profile ring
        val rings = profile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == profile.lastIndex -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = profile[i - 1]
                    val (rn, zn) = profile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
        lathe(24, rings, ORIGIN)
    }

    /**
     * Precision-milled CNC recessed Heso optical-sensor mounting flange backplate centered at `(0, 0)`
     * (renderer translates to `(0.0, 0.131)` behind the `(0.0, 0.132)` Heso U-cup).
     * - Outer chamfered rounded-rectangle envelope: `halfW = 0.0258 m`, `halfH = 0.0155 m` (`51.6 x 31.0 mm`),
     *   `z in [0.00008, 0.00072]` (zero z-fighting against `z = 0` playfield & `z = 0.00080` Heso optical well).
     * - 4 recessed circular counterbore screw bosses at exact local `(±0.0212, ±0.0100)`
     *   (world `(±0.0212, 0.141)` & `(±0.0212, 0.121)`) with `bossRadius = 0.0024 m`, floor at `z = 0.00042`
     *   so the `r = 1.45 mm`, `z in [0.00005, 0.00080]` CNC micro-screw heads visibly seat flush inside each boss.
     */
    fun buildHesoFlangePlateMesh(engine: Engine): MeshData = buildHesoFlangePlateRaw().upload(engine)

    internal fun buildHesoFlangePlateRaw(): RawMesh = rawProceduralMesh {
        val halfW = 0.0258f
        val halfH = 0.0155f
        val zMin = 0.00008f
        val zMax = 0.00072f
        val bossCx = 0.0212f
        val bossCy = 0.0100f
        val bossRadius = 0.0024f
        val bossFloorZ = 0.00042f
        val counterboreOuterR = 0.00282f
        val counterboreLipR = 0.00244f
        val counterboreLipZ = 0.00062f
        val cornerR = 0.0046f
        val bevelXY = 0.00070f

        val cornerCx = halfW - cornerR // 0.0212f
        val cornerCy = halfH - cornerR // 0.0109f
        val topFlatX = halfW - bevelXY // 0.02510f
        val topFlatY = halfH - bevelXY // 0.01480f

        // Compute angularly uniform Q1 outer perimeter stations (16 segments, 17 points from (+halfW, 0) CCW to (0, +halfH))
        val rightSegs = 4
        val cornerSegs = 6
        val topSegs = 6
        val totalOuterQ1 = rightSegs + cornerSegs + topSegs // 16

        // Equal-angle interior X coordinates along the top flat edge (from cornerCx at 90 deg to x = 0 at ~167.2 deg)
        val topTheta0 = PI * 0.5
        val topTheta1 = atan2((topFlatY - bossCy).toDouble(), -bossCx.toDouble())
        val topXs = FloatArray(topSegs + 1) { k ->
            when (k) {
                0 -> cornerCx
                topSegs -> 0f
                else -> {
                    val th = topTheta0 + (topTheta1 - topTheta0) * (k.toDouble() / topSegs)
                    (bossCx + (topFlatY - bossCy) / tan(th)).toFloat()
                }
            }
        }

        // Equal-angle interior Y coordinates along the right outer edge (from y = 0 at ~-68.7 deg to cornerCy at ~+13.2 deg)
        val rightTheta0 = atan2(-bossCy.toDouble(), (topFlatX - bossCx).toDouble())
        val rightTheta1 = atan2((cornerCy - bossCy).toDouble(), (topFlatX - bossCx).toDouble())
        val rightYs = FloatArray(rightSegs + 1) { k ->
            when (k) {
                0 -> 0f
                rightSegs -> cornerCy
                else -> {
                    val th = rightTheta0 + (rightTheta1 - rightTheta0) * (k.toDouble() / rightSegs)
                    (bossCy + (topFlatX - bossCx) * tan(th)).toFloat()
                }
            }
        }

        // Returns the Q1 outer contour point at index i in 0..16 with perimeter inset [0..bevelXY]
        fun q1OuterPt(i: Int, inset: Float): Pair<Float, Float> = when {
            i <= rightSegs -> (halfW - inset) to rightYs[i]
            i <= rightSegs + cornerSegs -> {
                val frac = (i - rightSegs).toDouble() / cornerSegs
                val ang = PI * 0.5 * frac
                val r = cornerR - inset
                (cornerCx + cos(ang).toFloat() * r) to (cornerCy + sin(ang).toFloat() * r)
            }
            else -> topXs[i - rightSegs - cornerSegs] to (halfH - inset)
        }

        // Equal-angle internal seam stations on y = 0 (bottom seam of Q1: x from 0 -> topFlatX)
        val botSegs = 6
        val botTheta0 = atan2(-bossCy.toDouble(), -bossCx.toDouble())
        val botTheta1 = rightTheta0
        val botXs = FloatArray(botSegs + 1) { k ->
            when (k) {
                0 -> 0f
                botSegs -> topFlatX
                else -> {
                    val th = botTheta0 + (botTheta1 - botTheta0) * (k.toDouble() / botSegs)
                    (bossCx + (-bossCy) / tan(th)).toFloat()
                }
            }
        }

        // Equal-angle internal seam stations on x = 0 (left seam of Q1: y from topFlatY -> 0)
        val leftSegs = 3
        val leftTheta0 = topTheta1
        val leftTheta1 = botTheta0 + 2.0 * PI
        val leftYs = FloatArray(leftSegs + 1) { k ->
            when (k) {
                0 -> topFlatY
                leftSegs -> 0f
                else -> {
                    val th = leftTheta0 + (leftTheta1 - leftTheta0) * (k.toDouble() / leftSegs)
                    (bossCy + (-bossCx) * tan(th)).toFloat()
                }
            }
        }

        // Full closed strictly-CCW boundary loop of Quadrant 1's flat top deck (25 vertices):
        // bottom internal seam (0..5) + right outer edge (6..9) + rounded corner (10..15) + top outer edge (16..21) + left internal seam (22..24)
        val q1Loop = ArrayList<Pair<Float, Float>>(botSegs + totalOuterQ1 + leftSegs)
        for (k in 0 until botSegs) q1Loop.add(botXs[k] to 0f)
        for (i in 0 until totalOuterQ1) q1Loop.add(q1OuterPt(i, bevelXY))
        for (k in 0 until leftSegs) q1Loop.add(0f to leftYs[k])
        val nLoop = q1Loop.size

        // Angles from Q1 screw boss center (bossCx, bossCy) to each boundary vertex
        val q1Angles = DoubleArray(nLoop) { k ->
            val (px, py) = q1Loop[k]
            atan2((py - bossCy).toDouble(), (px - bossCx).toDouble())
        }

        fun emitTri(a: Vec, b: Vec, c: Vec, flip: Boolean) {
            val p1 = if (flip) c else b
            val p2 = if (flip) b else c
            val n = (p1 - a).cross(p2 - a).unit()
            fun uOf(p: Vec) = (p.x + halfW) / (2f * halfW)
            fun vOf(p: Vec) = (p.y + halfH) / (2f * halfH)
            triangle(
                vertex(a, n, uOf(a), vOf(a)),
                vertex(p1, n, uOf(p1), vOf(p1)),
                vertex(p2, n, uOf(p2), vOf(p2))
            )
        }

        fun emitQuad(a: Vec, b: Vec, c: Vec, d: Vec, flip: Boolean) {
            if (flip) {
                val n = (c - a).cross(b - d).unit()
                fun uOf(p: Vec) = (p.x + halfW) / (2f * halfW)
                fun vOf(p: Vec) = (p.y + halfH) / (2f * halfH)
                quad(
                    vertex(a, n, uOf(a), vOf(a)),
                    vertex(d, n, uOf(d), vOf(d)),
                    vertex(c, n, uOf(c), vOf(c)),
                    vertex(b, n, uOf(b), vOf(b))
                )
            } else {
                val n = (c - a).cross(d - b).unit()
                fun uOf(p: Vec) = (p.x + halfW) / (2f * halfW)
                fun vOf(p: Vec) = (p.y + halfH) / (2f * halfH)
                quad(
                    vertex(a, n, uOf(a), vOf(a)),
                    vertex(b, n, uOf(b), vOf(b)),
                    vertex(c, n, uOf(c), vOf(c)),
                    vertex(d, n, uOf(d), vOf(d))
                )
            }
        }

        // 1. Emit all 4 symmetric CNC top-deck quadrants + 4 recessed circular counterbore screw bosses
        //    Internal x = 0 and y = 0 seam vertices match bit-for-bit across adjacent quadrants!
        val quadrants = arrayOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f)
        for ((sx, sy) in quadrants) {
            val flip = (sx * sy) < 0f
            val cx = sx * bossCx
            val cy = sy * bossCy

            val ringDeck = Array(nLoop) { k ->
                val (px, py) = q1Loop[k]
                Vec(sx * px, sy * py, zMax)
            }
            val ringOuterRim = Array(nLoop) { k ->
                val ang = q1Angles[k]
                Vec(cx + sx * cos(ang).toFloat() * counterboreOuterR, cy + sy * sin(ang).toFloat() * counterboreOuterR, zMax)
            }
            val ringLip = Array(nLoop) { k ->
                val ang = q1Angles[k]
                Vec(cx + sx * cos(ang).toFloat() * counterboreLipR, cy + sy * sin(ang).toFloat() * counterboreLipR, counterboreLipZ)
            }
            val ringFloor = Array(nLoop) { k ->
                val ang = q1Angles[k]
                Vec(cx + sx * cos(ang).toFloat() * bossRadius, cy + sy * sin(ang).toFloat() * bossRadius, bossFloorZ)
            }
            val bossCenter = Vec(cx, cy, bossFloorZ)

            for (k in 0 until nLoop) {
                val kn = (k + 1) % nLoop
                // Flat machined top deck fanning into the circular counterbore outer rim
                emitQuad(ringDeck[k], ringDeck[kn], ringOuterRim[kn], ringOuterRim[k], flip)
                // Crisp beveled counterbore rim chamfer
                emitQuad(ringOuterRim[k], ringOuterRim[kn], ringLip[kn], ringLip[k], flip)
                // Steep counterbore inner seating wall plunging cleanly to z = 0.00042
                emitQuad(ringLip[k], ringLip[kn], ringFloor[kn], ringFloor[k], flip)
                // Flat circular screw-boss seating floor (r = 0.0024 m, z = 0.00042)
                emitTri(ringFloor[k], ringFloor[kn], bossCenter, flip)
            }
        }

        // 2. Unified 64-vertex strictly-CCW outer rounded-rectangle perimeter bevel & flat bottom plate
        val outerProfile = listOf(
            bevelXY to zMax,              // 0: top deck outer chamfer edge (stitches 1-to-1 with quadrant top deck!)
            0.00018f to 0.00044f,         // 1: gleaming 45-deg CNC outer chamfer shoulder
            0.00000f to 0.00032f,         // 2: outer vertical machined edge top (exact ±0.0258 x ±0.0155!)
            0.00000f to 0.00014f,         // 3: outer vertical machined edge bottom
            0.00016f to zMin              // 4: bottom seating chamfer (exact zMin = 0.00008!)
        )

        fun buildOuterRing(inset: Float, z: Float): Array<Vec> {
            val pts = ArrayList<Vec>(totalOuterQ1 * 4)
            // Q1: i = 0..15 ((+halfW, 0) CCW -> (0, +halfH))
            for (i in 0 until totalOuterQ1) {
                val (px, py) = q1OuterPt(i, inset)
                pts.add(Vec(px, py, z))
            }
            // Q2: i = 16 downTo 1 ((0, +halfH) CCW -> (-halfW, 0))
            for (i in totalOuterQ1 downTo 1) {
                val (px, py) = q1OuterPt(i, inset)
                pts.add(Vec(-px, py, z))
            }
            // Q3: i = 0..15 ((-halfW, 0) CCW -> (0, -halfH))
            for (i in 0 until totalOuterQ1) {
                val (px, py) = q1OuterPt(i, inset)
                pts.add(Vec(-px, -py, z))
            }
            // Q4: i = 16 downTo 1 ((0, -halfH) CCW -> (+halfW, 0))
            for (i in totalOuterQ1 downTo 1) {
                val (px, py) = q1OuterPt(i, inset)
                pts.add(Vec(px, -py, z))
            }
            return pts.toTypedArray()
        }

        val outerRings = outerProfile.map { (inset, z) -> buildOuterRing(inset, z) }
        val nOuter = outerRings[0].size
        for (band in 0 until outerRings.lastIndex) {
            val rA = outerRings[band]
            val rB = outerRings[band + 1]
            for (k in 0 until nOuter) {
                val kn = (k + 1) % nOuter
                // Descending from rA -> rB along CCW outer loop -> outward normal (+r, ±Z)
                emitQuad(rA[k], rB[k], rB[kn], rA[kn], flip = false)
            }
        }

        // 3. Closed flat machined underside at z = zMin (-Z outward)
        val botRing = outerRings.last()
        val pBotCenter = Vec(0f, 0f, zMin)
        for (k in 0 until nOuter) {
            val kn = (k + 1) % nOuter
            emitTri(botRing[kn], botRing[k], pBotCenter, flip = false)
        }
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

    /**
     * Soft radial contact-shadow receiver quad placed directly on the acrylic playfield plane
     * (`z = 0.00045 m`) behind every active 11 mm steel ball.
     * Local coordinates: x, y in [-radius, +radius], z = 0.0, front-facing +Z normal, UV in [0, 1].
     * Analytical radial falloff in `VZoneBallContactShadow` fades cleanly to 0 before the quad edge.
     */
    fun buildBallContactShadowMesh(
        engine: Engine,
        radius: Float = 0.0098f
    ): MeshData = buildBallContactShadowRaw(radius).upload(engine)

    internal fun buildBallContactShadowRaw(
        radius: Float = 0.0098f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0f)
        val n = Vec(0f, 0f, 1f)
        val bl = vertex(Vec(-radius, -radius, 0f), n, 0f, 0f)
        val br = vertex(Vec(radius, -radius, 0f), n, 1f, 0f)
        val tr = vertex(Vec(radius, radius, 0f), n, 1f, 1f)
        val tl = vertex(Vec(-radius, radius, 0f), n, 0f, 1f)
        quad(bl, br, tr, tl)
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

    /**
     * Sculpted 6-vane beveled translucent crystal-acrylic turbine windmill (風車)
     * with slightly cupped chamfered vanes & raised faceted octagonal center hub cap.
     * Default outer radius = 11.5 mm (`0.0115 m`), fully compatible with C++ physics.
     */
    fun buildWindmillMesh(
        engine: Engine,
        radius: Float = 0.0115f,
        hubRadius: Float = 0.0032f,
        zMin: Float = 0.0015f,
        zMax: Float = 0.0125f
    ): MeshData = buildWindmillRaw(radius, hubRadius, zMin, zMax).upload(engine)

    internal fun buildWindmillRaw(
        radius: Float = 0.0115f,
        hubRadius: Float = 0.0032f,
        zMin: Float = 0.0015f,
        zMax: Float = 0.0125f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0f && hubRadius > 0f && hubRadius < radius && zMax > zMin)
        val depth = zMax - zMin
        val zCenter = zMin + depth * 0.46f

        // 1. 6 Sculpted Cupped Chamfered Crystal-Acrylic Turbine Vanes (60 deg spacing)
        val vaneCount = 6
        val rRoot = hubRadius * 0.68f
        val rTip = radius * 0.968f
        val rSpearTip = radius * 0.996f
        val tStations = floatArrayOf(0.00f, 0.18f, 0.42f, 0.68f, 0.88f, 1.00f)

        for (vane in 0 until vaneCount) {
            val baseAng = vane * (2.0 * PI / vaneCount)
            val rad = Vec(cos(baseAng).toFloat(), sin(baseAng).toFloat(), 0f)
            val tan = Vec(-rad.y, rad.x, 0f) // Strictly right-handed: rad x tan = +Z

            fun clampXY(p: Vec): Vec {
                val rSq = p.x * p.x + p.y * p.y
                val maxR = radius - 1e-5f
                return if (rSq > maxR * maxR) {
                    val scale = maxR / sqrt(rSq)
                    Vec(p.x * scale, p.y * scale, p.z)
                } else {
                    p
                }
            }

            // Build 6 cupped 8-vertex chamfered acrylic airfoil rings along +rad
            val rings = Array(tStations.size) { s ->
                val t = tStations[s]
                val r = rRoot + (rTip - rRoot) * t
                // Gentle aerodynamic turbine sweep/cup curvature in tangential direction
                val cupArc = radius * (-0.052f * sin(t * PI.toFloat()) + 0.105f * t * t)
                // Sculpted vane half-width swells through mid-span & tapers into beveled crystal tip
                val hw = radius * (0.070f + 0.044f * sin(t * PI.toFloat()) - 0.028f * t * t)
                // Axial vane half-height stays cleanly clear of zMin & zMax
                val hz = depth * (0.355f + 0.045f * sin(t * PI.toFloat()) - 0.105f * t * t)
                // Subtle 3D blade pitch/cup camber across leading vs trailing chamfer facets
                val pitch = depth * 0.068f * sin(t * PI.toFloat())
                val bW = hw * 0.34f
                val bZ = hz * 0.34f

                fun vPt(localTan: Float, localZ: Float): Vec {
                    val cupZ = (localTan / hw.coerceAtLeast(1e-6f)) * pitch
                    val raw = rad * r + tan * (cupArc + localTan) + Vec(0f, 0f, zCenter + localZ + cupZ)
                    return clampXY(raw)
                }

                // Strictly CCW in (tan, +Z) so side quads (ring[s][j], ring[s][k], ring[s+1][k], ring[s+1][j]) face outward!
                arrayOf(
                    vPt(-hw + bW, -hz),
                    vPt(hw - bW, -hz),
                    vPt(hw, -hz + bZ),
                    vPt(hw, hz - bZ),
                    vPt(hw - bW, hz),
                    vPt(-hw + bW, hz),
                    vPt(-hw, hz - bZ),
                    vPt(-hw, -hz + bZ)
                )
            }

            // Faceted crystal side walls along each radial segment
            for (s in 0 until rings.lastIndex) {
                val rA = rings[s]
                val rB = rings[s + 1]
                for (j in 0 until 8) {
                    val k = (j + 1) % 8
                    face(rA[j], rA[k], rB[k], rB[j])
                }
            }

            // Closed root cap (-rad outward, anchored cleanly inside the octagonal hub)
            val rootCenter = rad * rRoot + Vec(0f, 0f, zCenter)
            for (j in 0 until 8) {
                val k = (j + 1) % 8
                val a = rings[0][k]
                val b = rings[0][j]
                val n = (b - a).cross(rootCenter - a).unit()
                triangle(vertex(a, n, 0f, 0f), vertex(b, n, 0f, 1f), vertex(rootCenter, n, 0.5f, 0.5f))
            }

            // Closed faceted crystal spear-tip cap (+rad outward, clamped strictly <= radius)
            val tipCenter = clampXY(rad * rSpearTip + tan * (radius * 0.108f) + Vec(0f, 0f, zCenter))
            val lastRing = rings.last()
            for (j in 0 until 8) {
                val k = (j + 1) % 8
                val a = lastRing[j]
                val b = lastRing[k]
                val n = (b - a).cross(tipCenter - a).unit()
                triangle(vertex(a, n, 1f, 0f), vertex(b, n, 1f, 1f), vertex(tipCenter, n, 1f, 0.5f))
            }
        }

        // 2. Turned Rear Axle Seating Bushing Ring anchoring the turbine to the playfield shaft
        boss(ORIGIN, hubRadius * 1.12f, zMin, zMin + depth * 0.22f, sides = 24, bevel = 0.24f)

        // 3. Raised Faceted Octagonal Center Hub Cap (jewel-cut 8-sided acrylic collar & stepped crown peaking at zMax)
        fun octHubRing(r: Float, z: Float): Array<Vec> = Array(8) { i ->
            val ang = (i * 45.0 + 22.5) * PI / 180.0
            Vec(cos(ang).toFloat() * r, sin(ang).toFloat() * r, z)
        }
        val hubRings = listOf(
            octHubRing(hubRadius * 0.94f, zMin),
            octHubRing(hubRadius * 1.02f, zMin + depth * 0.08f),
            octHubRing(hubRadius * 1.02f, zMin + depth * 0.78f),
            octHubRing(hubRadius * 0.84f, zMin + depth * 0.86f),
            octHubRing(hubRadius * 0.84f, zMax - depth * 0.085f),
            octHubRing(hubRadius * 0.52f, zMax - depth * 0.020f)
        )
        val hubBot = Vec(0f, 0f, zMin)
        val hubTop = Vec(0f, 0f, zMax)
        for (i in 0 until 8) {
            val j = (i + 1) % 8
            // Bottom octagonal seal (-Z)
            val b0 = hubRings.first()[j]
            val b1 = hubRings.first()[i]
            val nb = Vec(0f, 0f, -1f)
            triangle(vertex(b0, nb, 0f, 0f), vertex(b1, nb, 1f, 0f), vertex(hubBot, nb, 0.5f, 0.5f))

            // Faceted octagonal side & crown bevel bands
            for (band in 0 until hubRings.lastIndex) {
                face(hubRings[band][i], hubRings[band][j], hubRings[band + 1][j], hubRings[band + 1][i])
            }

            // Faceted octagonal top jewel crown (+Z peaking cleanly at zMax)
            val t0 = hubRings.last()[i]
            val t1 = hubRings.last()[j]
            val nt = (t1 - t0).cross(hubTop - t0).unit()
            triangle(vertex(t0, nt, 0f, 1f), vertex(t1, nt, 1f, 1f), vertex(hubTop, nt, 0.5f, 1f))
        }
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
    ): MeshData = buildPocketCupRaw(innerWidth, cupHeight, zDepth).upload(engine)

    internal fun buildPocketCupRaw(
        innerWidth: Float,
        cupHeight: Float,
        zDepth: Float = 0.0135f
    ): RawMesh = rawProceduralMesh {
        require(innerWidth > 0f && cupHeight > 0f && zDepth > 0f)
        val w = innerWidth * 0.5f
        val h = cupHeight * 0.5f
        val rim = minOf(w, h) * 0.16f
        val outside = w + rim
        val cornerR = minOf(w * 0.62f, h * 0.62f)
        val minSensorR = minOf(w, h) * 0.84f

        // Build smooth rounded U-channel centerline keeping exact inner (width x height) footprint
        fun roundedUPath(
            offsetX: Float,
            offsetY: Float,
            widthScale: Float,
            frontHeightScale: Float,
            sideTopScale: Float = 1f,
            bottomDip: Float = rim * 0.90f
        ): List<Cut> {
            val path = mutableListOf<Cut>()
            val sideX = outside + offsetX
            val baseY = -h - offsetY
            val cxL = -sideX + cornerR
            val cxR = sideX - cornerR
            val cyC = baseY + cornerR
            val topY = h * sideTopScale

            // Left vertical wall descending gently into curved corner
            path.add(Cut(Vec(-sideX, topY), rim * widthScale * 0.94f, frontHeightScale))
            path.add(Cut(Vec(-sideX, cyC + (topY - cyC) * 0.42f), rim * widthScale, frontHeightScale))
            // Smooth 5-segment left lower rounded shoulder
            for (i in 0..4) {
                val t = i / 4f
                val ang = PI + (PI * 0.44) * t
                val p = Vec(cxL + cos(ang).toFloat() * cornerR, cyC + sin(ang).toFloat() * cornerR)
                val ht = frontHeightScale * (1f - 0.10f * t)
                path.add(Cut(p, rim * widthScale * (1.0f + 0.10f * t), ht))
            }
            // Gently lowered sloping bottom catch scoop basin
            path.add(Cut(Vec(0f, baseY - bottomDip), rim * widthScale * 1.28f, frontHeightScale * 0.84f))
            // Smooth 5-segment right lower rounded shoulder
            for (i in 0..4) {
                val t = i / 4f
                val ang = (PI * 1.56) + (PI * 0.44) * t
                val p = Vec(cxR + cos(ang).toFloat() * cornerR, cyC + sin(ang).toFloat() * cornerR)
                val ht = frontHeightScale * (0.90f + 0.10f * t)
                path.add(Cut(p, rim * widthScale * (1.10f - 0.10f * t), ht))
            }
            // Right vertical wall rising back to shoulder mouth
            path.add(Cut(Vec(sideX, cyC + (topY - cyC) * 0.42f), rim * widthScale, frontHeightScale))
            path.add(Cut(Vec(sideX, topY), rim * widthScale * 0.94f, frontHeightScale))
            return path
        }

        // 1. Thick machined structural U-cup chassis shell (smooth rounded corners & chamfered shoulders)
        sweep(
            roundedUPath(offsetX = 0f, offsetY = 0f, widthScale = 1.02f, frontHeightScale = 1.0f),
            low = 0f,
            high = zDepth * 0.88f,
            bevel = 0.46f
        )

        // 2. Stepped lower outer seating flange / plinth hugging the board surface
        sweep(
            roundedUPath(offsetX = rim * 0.24f, offsetY = rim * 0.12f, widthScale = 0.86f, frontHeightScale = 1.0f, sideTopScale = 0.92f, bottomDip = rim * 0.96f),
            low = 0f,
            high = zDepth * 0.34f,
            bevel = 0.42f
        )

        // 3. Thicker sculpted front retaining lip framing the ball-catch mouth
        sweep(
            roundedUPath(offsetX = -rim * 0.08f, offsetY = -rim * 0.06f, widthScale = 1.18f, frontHeightScale = 1.0f, sideTopScale = 0.98f, bottomDip = rim * 0.84f),
            low = zDepth * 0.66f,
            high = zDepth,
            bevel = 0.48f
        )

        // 4. Beveled inner ball-catch funnel lip guiding falling balls smoothly into the optical sensor bore
        sweep(
            roundedUPath(offsetX = -rim * 0.82f, offsetY = -rim * 0.62f, widthScale = 0.66f, frontHeightScale = 0.96f, sideTopScale = 0.88f, bottomDip = rim * 0.48f),
            low = zDepth * 0.18f,
            high = zDepth * 0.56f,
            bevel = 0.48f
        )

        // 5. Smoothly sculpted chamfered outer ear cheeks & reinforcing shoulder ribs (exact footprint kept!)
        for (side in listOf(-1f, 1f)) {
            val cheekSteps = 6
            val cheekPath = List(cheekSteps + 1) { i ->
                val t = i / cheekSteps.toFloat()
                val xOut = outside + rim * (0.04f + 3.05f * t * (1.0f - 0.12f * t))
                val yPos = h * (0.08f + 0.98f * sin(t * PI.toFloat() * 0.52f))
                val thick = rim * (0.64f + 0.52f * sin(t * PI.toFloat()) - 0.30f * t * t)
                val ht = 0.96f - 0.24f * t * t
                Cut(Vec(side * xOut, yPos), thick.coerceAtLeast(rim * 0.30f), ht)
            }
            sweep(cheekPath, low = zDepth * 0.20f, high = zDepth * 0.95f, bevel = 0.54f)

            // Crisp stepped shoulder chamfer trim rib riding atop each cheek wing
            val ribPath = List(5) { i ->
                val t = i / 4f
                val xOut = outside + rim * (0.30f + 2.10f * t)
                val yPos = h * (0.28f + 0.64f * t)
                Cut(Vec(side * xOut, yPos), rim * (0.42f - 0.14f * t), 1.0f - 0.16f * t)
            }
            sweep(ribPath, low = zDepth * 0.64f, high = zDepth * 0.99f, bevel = 0.48f)

            // Small machined mounting bolt boss seated inside each outer cheek ear
            boss(
                Vec(side * (outside + rim * 1.48f), h * 0.66f),
                r = rim * 0.52f,
                low = zDepth * 0.16f,
                high = zDepth * 0.78f,
                sides = 12,
                bevel = 0.28f
            )
        }

        // 6. Deeply recessed concave optical ball-sensor well (36-segment machined bore)
        //    Steps cleanly from a proud chamfered collar (z = 44% depth) down a steep concave throat
        //    to a genuine recessed sensor cavity floor at z = 0.0008 m — true depth at 28-deg Nail Lab macro!
        val rSensorOuter = minSensorR
        val zRim = zDepth * 0.44f
        val zWellOuter = 0.00081f.coerceAtMost(zDepth * 0.10f)
        val zWellCenter = 0.00080f.coerceAtMost(zWellOuter)
        val sensorProfile = listOf(
            // Closed underside resting cleanly on playfield plate at z = 0.0000
            0f to 0f,
            rSensorOuter * 0.95f to 0f,
            rSensorOuter to zDepth * 0.04f,
            // Proud machined cylindrical outer optical housing wall
            rSensorOuter to zRim * 0.84f,
            // Crisp beveled optical bezel rim crown catching circular studio glints
            rSensorOuter * 0.93f to zRim,
            rSensorOuter * 0.82f to zRim,
            // Steep stepped concave optical throat plunging inward into the dark ball-sensor well
            rSensorOuter * 0.77f to zRim * 0.88f,
            rSensorOuter * 0.72f to zRim * 0.60f,
            // Recessed inner optical baffle step ring inside the deep throat
            rSensorOuter * 0.68f to zRim * 0.56f,
            rSensorOuter * 0.64f to zRim * 0.30f,
            rSensorOuter * 0.60f to zWellOuter + 0.00028f,
            // Deeply recessed sensor groove & true concave optical well floor at z = 0.0008 m
            rSensorOuter * 0.58f to zWellOuter,
            rSensorOuter * 0.44f to zWellOuter + 0.00008f,
            rSensorOuter * 0.32f to zWellCenter + 0.00014f,
            rSensorOuter * 0.22f to zWellCenter + 0.00005f,
            rSensorOuter * 0.11f to zWellCenter + 0.00001f,
            0f to zWellCenter
        )
        // Analytical outward lathe normals (+dz, -dr) averaged per profile ring -> zero inverted normals
        val sensorRings = sensorProfile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == sensorProfile.lastIndex -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = sensorProfile[i - 1]
                    val (rn, zn) = sensorProfile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
        lathe(36, sensorRings, ORIGIN)
    }

    /**
     * Recessed dark optical sensor bore disc + steep inner dark chute shadow wall seated cleanly
     * inside [buildPocketCupMesh]'s concave well (`z in [0.00090, 0.00220]`, radius matched strictly
     * inside the cup's metallic inner throat with zero z-fighting against the `z = 0.00080..0.00094` floor).
     * Bind to matte jet-black `cabinetChassisObsidian` so Heso/Side bores read as pitch-black optical drop chutes!
     */
    fun buildPocketSensorBoreMesh(
        engine: Engine,
        cupWidth: Float,
        cupHeight: Float
    ): MeshData = buildPocketSensorBoreRaw(cupWidth, cupHeight).upload(engine)

    internal fun buildPocketSensorBoreRaw(
        cupWidth: Float,
        cupHeight: Float
    ): RawMesh = rawProceduralMesh {
        require(cupWidth > 0f && cupHeight > 0f)
        val rSensorOuter = minOf(cupWidth * 0.5f, cupHeight * 0.5f) * 0.84f
        val boreProfile = listOf(
            // Closed underside cleanly inside z = [0.00090, 0.00220]
            0f to 0.00090f,
            rSensorOuter * 0.560f to 0.00090f,
            rSensorOuter * 0.578f to 0.00096f,
            // Outer tapered shroud hugging strictly inside buildPocketCupMesh's metallic throat (0.10mm clearance)
            rSensorOuter * 0.624f to 0.00175f,
            rSensorOuter * 0.638f to 0.00214f,
            // Crisp beveled dark chute lip at z = 0.00220
            rSensorOuter * 0.624f to 0.00220f,
            rSensorOuter * 0.586f to 0.00220f,
            rSensorOuter * 0.574f to 0.00213f,
            // Steep inner dark chute shadow wall plunging into the pitch-black optical pit
            rSensorOuter * 0.560f to 0.00168f,
            rSensorOuter * 0.548f to 0.00124f,
            // Concave pitch-black optical sensor disc floor (z = 0.00110..0.00116, strictly > 0.00094 cup floor!)
            rSensorOuter * 0.526f to 0.00116f,
            rSensorOuter * 0.340f to 0.00113f,
            rSensorOuter * 0.160f to 0.00111f,
            0f to 0.00110f
        )
        val boreRings = boreProfile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == boreProfile.lastIndex -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = boreProfile[i - 1]
                    val (rn, zn) = boreProfile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
        lathe(36, boreRings, ORIGIN)
    }

    /**
     * Closed 24-segment curved convex optical infrared sensor lens dome (`radius = 0.0024 m`,
     * `z in [0.00085, 0.00165]`, centered at `(0, 0)` for translation to `(0.0, 0.132)` inside the
     * Heso pocket optical bore). Base seats cleanly above the cup well floor (`z = 0.00080 m`) and
     * embeds snugly into the pitch-black bore floor (`z = 0.00110..0.00113 m`), exposing a smooth
     * spherical optical dome (`+0.52 mm` proud, recessed `0.55 mm` below the `z = 0.00220 m` dark bore lip).
     * Bind to dark refractive gemstone (`materials.crystalSideJewel`) for realistic 28-deg macro lens glints!
     */
    fun buildHesoOpticalLensMesh(engine: Engine): MeshData = buildHesoOpticalLensRaw().upload(engine)

    internal fun buildHesoOpticalLensRaw(): RawMesh = rawProceduralMesh {
        val radius = 0.00240f
        val zMin = 0.00085f
        val zMax = 0.00165f
        val domeBaseR = 0.00236f
        val domeBaseZ = 0.00117f
        val sagitta = zMax - domeBaseZ // 0.00048 m convex optical dome rise
        val sphereR = (domeBaseR * domeBaseR + sagitta * sagitta) / (2f * sagitta)
        val zSphereCenter = zMax - sphereR
        val thetaMax = atan2(domeBaseR.toDouble(), (sphereR - sagitta).toDouble())
        val domeSteps = 8

        val profile = buildList {
            // Closed machined seating underside cleanly clearing cup well floor (0.00080 m)
            add(0f to zMin)
            add(0.00230f to zMin)
            // Outer cylindrical optical lens bezel skirt emerging cleanly past the pitch-black bore floor (0.00113 m)
            add(radius to 0.00092f)
            add(radius to 0.00112f)
            // Smooth 8-step spherical convex optical IR dome peaking cleanly at (0, 0, 0.00165)
            for (k in 0 until domeSteps) {
                val theta = thetaMax * (1.0 - k.toDouble() / domeSteps)
                val r = sphereR * sin(theta).toFloat()
                val z = zSphereCenter + sphereR * cos(theta).toFloat()
                add(r to z)
            }
            add(0f to zMax)
        }

        // Analytical outward lathe normals (+dz, -dr) averaged smoothly per ring -> zero inverted normals
        val rings = profile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == profile.lastIndex -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = profile[i - 1]
                    val (rn, zn) = profile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
        lathe(24, rings, ORIGIN)
    }

    /**
     * Closed 24-segment ultra-thin annular chamfered flash halo ring (`innerR = 0.0020 m`,
     * `outerR = 0.0048 m`, `z in [0.0000, 0.00045]`, centered at `(0, 0)`), rendered in
     * `materials.sparkShard` for crisp 82 ms gold-white impact flashes at high-velocity brass pin collisions.
     */
    fun buildImpactFlashRingMesh(engine: Engine): MeshData = buildImpactFlashRingRaw().upload(engine)

    internal fun buildImpactFlashRingRaw(): RawMesh = rawProceduralMesh {
        val innerR = 0.00200f
        val outerR = 0.00480f
        val zMin = 0.00000f
        val zMax = 0.00045f

        val profile = listOf(
            (innerR + 0.00022f) to zMin,   // 0: inner bottom seating corner
            (outerR - 0.00028f) to zMin,   // 1: outer bottom seating corner
            outerR to 0.00010f,            // 2: outer knife-chamfer lower edge
            outerR to 0.00018f,            // 3: outer knife-chamfer upper edge
            0.00436f to 0.00034f,          // 4: outer luminous halo bevel slope
            0.00372f to zMax,              // 5: outer peak halo ridge crest
            0.00296f to zMax,              // 6: inner peak halo ridge crest
            0.00240f to 0.00033f,          // 7: inner luminous halo bevel slope
            innerR to 0.00018f,            // 8: inner aperture upper edge
            innerR to 0.00010f             // 9: inner aperture lower edge
        )

        val n = profile.size
        // Closed cyclic annular ring loop with analytical outward normals (+dz, -dr)
        val rings = List(n + 1) { idx ->
            val i = idx % n
            val (r, z) = profile[i]
            val (rp, zp) = profile[(i + n - 1) % n]
            val (rn, zn) = profile[(i + 1) % n]
            val d1r = r - rp; val d1z = z - zp
            val d2r = rn - r; val d2z = zn - z
            val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
            val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
            val nr = d1z / l1 + d2z / l2
            val nz = -d1r / l1 - d2r / l2
            val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
            Ring(r, z, nr / nl, nz / nl)
        }
        lathe(24, rings, ORIGIN)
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
     * Massive unobstructed edge-to-edge center OLED/IPS LCD panel recessed inside the 3D cabinet frame.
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

        // 4. Right-side sculpted vertical informer pillar (parlor-style side informer unit)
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

    /**
     * Real sculpted 3D molded translucent polycarbonate/acrylic playfield guide housings synced
     * 1:1 with `board_layout.cpp` exact coordinates (`z in [0.0010, 0.0135] m`, safely inside the
     * 14.4 mm glass clearance, with overhead tunnel visors at `z >= 0.0114 m` clearing 11 mm steel balls).
     *
     * Backward-compatible overload forwarding `false -> 0` (`CLASSIC_STAGE`) and `true -> 1` (`HANEMONO_KRUUN`).
     */
    fun buildPlayfieldPlasticGuidesMesh(engine: Engine, isHanemono: Boolean): MeshData =
        buildPlayfieldPlasticGuidesMesh(engine, if (isHanemono) 1 else 0)

    internal fun buildPlayfieldPlasticGuidesRaw(isHanemono: Boolean): RawMesh =
        buildPlayfieldPlasticGuidesRaw(if (isHanemono) 1 else 0)

    /**
     * Mode-specific 3D molded translucent polycarbonate playfield guide housings (`boardMode = 0..7`):
     * - `0` (`CLASSIC_STAGE`): Flagship Digipachi right-highway hood/chutes, left warp & curved stage.
     * - `1` (`HANEMONO_KRUUN`): Hanemono right shoulder hood & symmetric funnel opening onto the 3-Hole Kruun.
     * - `2` (`OCEAN_WIDE`): Digipachi right-highway + higher Ocean Wave Warp tunnel (`y = 0.305..0.332`)
     *   + extra-wide sweeping Ocean Stage apron (`x in [-0.080, +0.080]`, `y = 0.204..0.218`) with dual scalloped flare lips.
     * - `3` (`CYBER_SLALOM`): Digipachi right-highway + twin sculpted angular Cyber Slalom Bumper housings
     *   at `(-0.162, 0.376)->(-0.124, 0.348)` and `(-0.112, 0.312)->(-0.152, 0.284)` + sleek angular cyber stage deck.
     * - `4` (`GOLD_MINIKRUUN`): Digipachi right-highway + curved Left Warp -> Mini-Kruun golden delivery chute
     *   sweeping cleanly from `(-0.088, 0.268)` into the Mini-Kruun rim at `(-0.026, 0.216)`.
     * - `5` (`HANEMONO_ROULETTE`): Hanemono right shoulder hood + flared mechanical funnel & concentric shroud
     *   opening cleanly onto the 6-Pocket Mechanical Roulette Arena at `(0.0, 0.254)`.
     * - `6` (`PINBALL_CHUTE`): Digipachi right-highway + sculpted Upper-Left Bypass Chute feeding Left Warp
     *   + Twin-Ramp W-Stage (`W字ステージ`) translucent canopy with sculpted central V-ridge guide.
     * - `7` (`TRIPLE_KRUUN_TOWER`): Hanemono right shoulder hood + sculpted 2-Tier Kruun Tower flanking
     *   translucent cathedral chute guides framing BOTH Upper Kruun `(0.0, 0.296), R=0.032` and Lower
     *   Final V-Kruun `(0.0, 0.214), R=0.036` cleanly with zero overlap on saucers or upper V-gate `(0.0, 0.344)`.
     */
    fun buildPlayfieldPlasticGuidesMesh(engine: Engine, boardMode: Int): MeshData =
        buildPlayfieldPlasticGuidesRaw(boardMode).upload(engine)

    internal fun buildPlayfieldPlasticGuidesRaw(boardMode: Int): RawMesh = rawProceduralMesh {
        when (boardMode) {
            1 -> buildHanemonoPlasticGuides()
            2 -> buildOceanWidePlasticGuides()
            3 -> buildCyberSlalomPlasticGuides()
            4 -> buildGoldMiniKruunPlasticGuides()
            5 -> buildHanemonoRoulettePlasticGuides()
            6 -> buildPinballChutePlasticGuides()
            7 -> buildTripleKruunTowerPlasticGuides()
            else -> buildDigipachiPlasticGuides()
        }
    }

    /**
     * Crisp chamfered chrome/metallic specular highlight edge-trim lips (`z in [0.0118, 0.0139] m`)
     * and CNC turned dome mounting rivets (`z in [0.0014, 0.0139] m`) anchoring every molded
     * polycarbonate plastic guide piece so Cycles specular catchlights read unmistakably on screen.
     *
     * Backward-compatible overload forwarding `false -> 0` (`CLASSIC_STAGE`) and `true -> 1` (`HANEMONO_KRUUN`).
     */
    fun buildPlayfieldPlasticTrimMesh(engine: Engine, isHanemono: Boolean): MeshData =
        buildPlayfieldPlasticTrimMesh(engine, if (isHanemono) 1 else 0)

    internal fun buildPlayfieldPlasticTrimRaw(isHanemono: Boolean): RawMesh =
        buildPlayfieldPlasticTrimRaw(if (isHanemono) 1 else 0)

    /**
     * Mode-specific chamfered chrome specular edge-trim & CNC mounting rivets (`boardMode = 0..7`).
     */
    fun buildPlayfieldPlasticTrimMesh(engine: Engine, boardMode: Int): MeshData =
        buildPlayfieldPlasticTrimRaw(boardMode).upload(engine)

    internal fun buildPlayfieldPlasticTrimRaw(boardMode: Int): RawMesh = rawProceduralMesh {
        when (boardMode) {
            1 -> buildHanemonoPlasticTrim()
            2 -> buildOceanWidePlasticTrim()
            3 -> buildCyberSlalomPlasticTrim()
            4 -> buildGoldMiniKruunPlasticTrim()
            5 -> buildHanemonoRoulettePlasticTrim()
            6 -> buildPinballChutePlasticTrim()
            7 -> buildTripleKruunTowerPlasticTrim()
            else -> buildDigipachiPlasticTrim()
        }
    }

    /**
     * Sculpted 3D Electromagnetic Turbo Pinball Bumper for Mode 6 (`PINBALL_CHUTE`, default at
     * `(-0.138, 0.268)`, `radius = 0.0125 m`): machined stepped metallic bumper skirt + flanged
     * ball-impact striker ring + domed metallic top cap (`z in [0.0005, 0.0132] m`).
     */
    fun buildTurboPinballBumperMesh(
        engine: Engine,
        centerX: Float = -0.138f,
        centerY: Float = 0.268f,
        radius: Float = 0.0125f
    ): MeshData = buildTurboPinballBumperRaw(centerX, centerY, radius).upload(engine)

    internal fun buildTurboPinballBumperRaw(
        centerX: Float = -0.138f,
        centerY: Float = 0.268f,
        radius: Float = 0.0125f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.004f)
        val zMin = 0.00050f
        val zMax = 0.01320f
        val domeBaseR = radius * 0.64f
        val domeBaseZ = 0.01105f
        val domeRise = zMax - domeBaseZ

        val profile = buildList {
            // Closed machined seating underside at exact zMin = 0.00050 m
            add(0f to zMin)
            add((radius * 0.86f) to zMin)
            // Machined stepped metallic bumper skirt
            add((radius * 0.92f) to 0.00080f)
            add((radius * 0.92f) to 0.00210f)
            add((radius * 0.84f) to 0.00255f)
            // Lower recessed solenoid waist collar
            add((radius * 0.78f) to 0.00285f)
            add((radius * 0.78f) to 0.00425f)
            // Proud flanged striker ring reaching exact outer radius across ball-impact equator
            add((radius * 0.96f) to 0.00465f)
            add(radius to 0.00515f)
            add(radius to 0.00745f)
            add((radius * 0.95f) to 0.00795f)
            // Upper recessed undercut collar beneath top bumper cap
            add((radius * 0.81f) to 0.00835f)
            add((radius * 0.81f) to 0.00975f)
            // Stepped rim ledge seating the luminous glowing collar cleanly at z >= 0.0108 (zero Z-fighting!)
            add((radius * 0.96f) to 0.01015f)
            add((radius * 0.96f) to 0.01062f)
            add((radius * 0.65f) to 0.01062f)
            // Smooth 6-step domed metallic center cap rising cleanly to exact zMax = 0.01320 m
            add(domeBaseR to domeBaseZ)
            val domeSteps = 6
            for (i in 1 until domeSteps) {
                val phi = PI * 0.5 * i / domeSteps
                add((domeBaseR * cos(phi).toFloat()) to (domeBaseZ + domeRise * sin(phi).toFloat()))
            }
            add(0f to zMax)
        }
        lathe(48, computeSmoothLatheRings(profile, closedLoop = false), Vec(centerX, centerY))
    }

    /**
     * Luminous stepped glowing accent collar seated cleanly atop the Electromagnetic Turbo Pinball
     * Bumper rim (`z in [0.0108, 0.0134] m`, zero overlap / zero Z-fighting against [buildTurboPinballBumperMesh]).
     */
    fun buildTurboPinballBumperRingMesh(
        engine: Engine,
        centerX: Float = -0.138f,
        centerY: Float = 0.268f,
        radius: Float = 0.0125f
    ): MeshData = buildTurboPinballBumperRingRaw(centerX, centerY, radius).upload(engine)

    internal fun buildTurboPinballBumperRingRaw(
        centerX: Float = -0.138f,
        centerY: Float = 0.268f,
        radius: Float = 0.0125f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.004f)
        val zMin = 0.01080f
        val zMax = 0.01340f
        val profile = listOf(
            (radius * 0.72f) to zMin,       // inner bottom seating corner (strictly above 0.01062 shelf!)
            (radius * 0.95f) to zMin,       // outer bottom seating corner
            (radius * 0.98f) to 0.01112f,   // outer lower luminous bevel
            (radius * 0.98f) to 0.01195f,   // outer luminous skirt
            (radius * 0.93f) to 0.01245f,   // stepped luminous outer terrace
            (radius * 0.91f) to 0.01285f,   // upper glow crown chamfer
            (radius * 0.86f) to zMax,       // outer top luminous crest (exact 0.01340!)
            (radius * 0.78f) to zMax,       // inner top luminous crest (exact 0.01340!)
            (radius * 0.72f) to 0.01285f,   // inner reveal bevel
            (radius * 0.69f) to 0.01215f,   // inner bore upper wall (strictly clears 0.64*r dome!)
            (radius * 0.69f) to 0.01112f    // inner bore lower wall
        )
        lathe(48, computeSmoothLatheRings(profile, closedLoop = true), Vec(centerX, centerY))
    }

    /**
     * Sculpted 3D compact golden Mini-Kruun parabolic saucer dish for Mode 4 (`GOLD_MINIKRUUN`),
     * default centered at `(0.0, 0.194)`, `radius = 0.028f`.
     * Keeps a shallow parabolic ball bed (`z = 0.0006..0.00135 m`) through all 3 hole collars before
     * sweeping steeply up to the chamfered `z = 0.0048 m` outer rim wall and central deflector cone.
     */
    fun buildMiniKruunDishMesh(
        engine: Engine,
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): MeshData = buildMiniKruunDishRaw(centerX, centerY, radius).upload(engine)

    internal fun buildMiniKruunDishRaw(
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.01f)
        val scale = radius / 0.028f
        val center = Vec(centerX, centerY)
        val rInnerBed = 0.0086f * scale
        val rTrackOuter = 0.0246f * scale
        val rRimInnerTop = 0.0266f * scale
        val rRimOuter = 0.0284f * scale
        val zBed = 0.00060f
        val zTrackRise = 0.00072f
        val zRimTop = 0.00480f

        val profile = buildList {
            // Closed machined underside & chamfered outer cylindrical rim wall
            add(0f to 0f)
            add((rRimOuter - 0.00050f * scale) to 0f)
            add(rRimOuter to 0.00048f)
            add(rRimOuter to 0.00425f)
            add((rRimOuter - 0.00045f * scale) to zRimTop)
            add((rRimInnerTop + 0.00040f * scale) to zRimTop)
            add(rRimInnerTop to 0.00455f)
            // Steep outer parabolic ball-capture wall cleanly outside all 3 hole collars (r > 0.0246)
            add(0.0260f * scale to 0.00315f)
            add(0.0254f * scale to 0.00205f)
            add(rTrackOuter to (zBed + zTrackRise))
            // Shallow 10-step parabolic inner saucer bed leaving all 3 collars completely proud
            val steps = 10
            val span = rTrackOuter - rInnerBed
            for (i in 1..steps) {
                val t = 1f - i.toFloat() / steps
                val r = rInnerBed + span * t
                val z = zBed + zTrackRise * t * t
                add(r to z)
            }
            // Inner saucer floor approaching compact central deflector cone
            add(0.0056f * scale to zBed)
            add(0.0042f * scale to 0.00068f)
            add(0.0038f * scale to 0.00105f)
            add(0.0026f * scale to 0.00240f)
            add(0.0015f * scale to 0.00350f)
            add(0.0008f * scale to 0.00385f)
            add(0f to 0.00395f)
        }
        lathe(64, computeSmoothLatheRings(profile, closedLoop = false), center)
    }

    /**
     * Sculpted 3-hole metallic collar trim + chamfered outer rim bezel crown for Mode 4 (`GOLD_MINIKRUUN`).
     * Front center Super-Heso gate hole is locked cleanly at `(centerX, centerY - 0.016f * scale)`
     * (`(0.0, 0.178)` at default) directly above 命釘/Heso; twin upper drain holes sit at 10 & 2 o'clock.
     */
    fun buildMiniKruunTrimMesh(
        engine: Engine,
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): MeshData = buildMiniKruunTrimRaw(centerX, centerY, radius).upload(engine)

    internal fun buildMiniKruunTrimRaw(
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.01f)
        val scale = radius / 0.028f
        val center = Vec(centerX, centerY)
        val frontGateCenter = Vec(centerX, centerY - 0.0160f * scale)

        fun miniHoleCollar(
            holeCenter: Vec,
            innerR: Float,
            outerR: Float,
            zBottom: Float,
            zTop: Float,
            segments: Int
        ) {
            val dr = outerR - innerR
            val zStepMid = zBottom + (zTop - zBottom) * 0.56f
            val zStepTop = zBottom + (zTop - zBottom) * 0.72f
            val profile = listOf(
                (innerR + 0.00018f * scale) to zBottom,
                (outerR - 0.00024f * scale) to zBottom,
                outerR to (zBottom + 0.00024f),
                outerR to zStepMid,
                (outerR - dr * 0.16f) to zStepTop,
                (outerR - dr * 0.16f) to (zTop - 0.00032f),
                (outerR - dr * 0.34f) to zTop,
                (innerR + dr * 0.26f) to zTop,
                (innerR + 0.00026f * scale) to (zTop - 0.00024f),
                innerR to (zTop - 0.00056f),
                innerR to (zBottom + 0.00018f)
            )
            lathe(segments, computeSmoothLatheRings(profile, closedLoop = true), holeCenter)
        }

        // 1. Front center Super-Heso gate collar at exact (0.0, 0.178)
        miniHoleCollar(frontGateCenter, 0.0059f * scale, 0.0083f * scale, 0.00040f, 0.00340f, 44)

        // Sculpted golden crescent eyebrow rib framing the front center drop lip
        val crownSteps = 12
        val crownRadius = 0.0072f * scale
        val crownPath = List(crownSteps + 1) { i ->
            val t = i.toFloat() / crownSteps
            val angle = (205.0 + 130.0 * t) * PI / 180.0
            val arch = sin(PI * t).toFloat()
            Cut(
                center = frontGateCenter + Vec(cos(angle).toFloat(), sin(angle).toFloat()) * crownRadius,
                width = (0.00038f + 0.00054f * arch) * scale,
                height = 0.58f + 0.42f * arch
            )
        }
        sweep(crownPath, low = 0.00255f, high = 0.00342f, bevel = 0.58f)

        // 2. Twin symmetric upper-left & upper-right drain hole collars synced 1:1 with C++ (±0.015, 0.200)
        for (sign in listOf(-1f, 1f)) {
            val drainCenter = Vec(centerX + sign * 0.0150f * scale, centerY + 0.0060f * scale)
            miniHoleCollar(drainCenter, 0.0052f * scale, 0.0074f * scale, 0.00040f, 0.00315f, 36)
        }

        // 3. Chamfered gleaming outer rim bezel crown crowning the Mini-Kruun saucer lip (clears zRimTop = 0.00480)
        val bezelProfile = listOf(
            0.02685f * scale to 0.00462f,
            0.02845f * scale to 0.00462f,
            0.02860f * scale to 0.00482f,
            0.02860f * scale to 0.00516f,
            0.02825f * scale to 0.00542f,
            0.02710f * scale to 0.00542f,
            0.02670f * scale to 0.00512f,
            0.02670f * scale to 0.00480f
        )
        lathe(64, computeSmoothLatheRings(bezelProfile, closedLoop = true), center)
    }

    /**
     * Recessed jet-black drop-pit floor discs nested cleanly inside the 3 Mini-Kruun holes
     * (`z in [0.00165, 0.00195]`, strictly above the `<= 0.00132` saucer bed for zero Z-fighting).
     */
    fun buildMiniKruunDeepPitsMesh(
        engine: Engine,
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): MeshData = buildMiniKruunDeepPitsRaw(centerX, centerY, radius).upload(engine)

    internal fun buildMiniKruunDeepPitsRaw(
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.01f)
        val scale = radius / 0.028f
        fun pitDisc(cx: Float, cy: Float, r: Float, segs: Int) {
            val zBot = 0.00165f
            val zTop = 0.00195f
            val cut = 0.00010f
            val profile = listOf(
                0f to zBot,
                (r - cut) to zBot,
                r to (zBot + cut),
                r to (zTop - cut),
                (r - cut) to zTop,
                0f to zTop
            )
            lathe(segs, computeSmoothLatheRings(profile, closedLoop = false), Vec(cx, cy))
        }
        pitDisc(centerX, centerY - 0.0160f * scale, 0.0058f * scale, 36)
        pitDisc(centerX - 0.0150f * scale, centerY + 0.0060f * scale, 0.0051f * scale, 32)
        pitDisc(centerX + 0.0150f * scale, centerY + 0.0060f * scale, 0.0051f * scale, 32)
    }

    /**
     * Glowing sculpted golden-ruby front-gate beacon collar & downward directional arrow locked onto
     * the Mini-Kruun front center hole `(0.0, 0.178)` that drops balls dead-center onto 命釘/Heso!
     * Seated strictly at `z in [0.00352, 0.00462]` above the `0.00342` trim collar (zero Z-fighting).
     */
    fun buildMiniKruunFrontGateGlowMesh(
        engine: Engine,
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): MeshData = buildMiniKruunFrontGateGlowRaw(centerX, centerY, radius).upload(engine)

    internal fun buildMiniKruunFrontGateGlowRaw(
        centerX: Float = 0f,
        centerY: Float = 0.194f,
        radius: Float = 0.028f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.01f)
        val scale = radius / 0.028f
        val frontCenter = Vec(centerX, centerY - 0.0160f * scale)
        val rIn = 0.0060f * scale
        val rOut = 0.0085f * scale
        val zMin = 0.00352f
        val zMax = 0.00456f
        val cut = 0.00028f

        // 1. Chamfered glowing annular beacon collar framing the front center Super-Heso gate hole
        val ringProfile = listOf(
            (rIn + cut) to zMin,
            (rOut - cut) to zMin,
            rOut to (zMin + cut),
            rOut to (zMax - cut),
            (rOut - cut) to zMax,
            (rIn + cut) to zMax,
            rIn to (zMax - cut),
            rIn to (zMin + cut)
        )
        lathe(48, computeSmoothLatheRings(ringProfile, closedLoop = true), frontCenter)

        // 2. Illuminated downward V-chevron pointer tucked cleanly along the 6 o'clock lip pointing at 命釘/Heso
        sweep(
            listOf(
                Cut(frontCenter + Vec(-0.0042f * scale, -0.0089f * scale), 0.00055f * scale, 0.80f),
                Cut(frontCenter + Vec(0f, -0.0108f * scale), 0.00088f * scale, 1.00f),
                Cut(frontCenter + Vec(0.0042f * scale, -0.0089f * scale), 0.00055f * scale, 0.80f)
            ),
            low = 0.00368f,
            high = 0.00462f,
            bevel = 0.44f
        )
    }

    /**
     * Sculpted 3D Live-Spinning 6-Pocket Mechanical Roulette Turntable Disc for Mode 5 (`HANEMONO_ROULETTE`),
     * centered at local origin `(0, 0, 0)` so `PachinkoSceneRenderer` rotates it at `rouletteWheelAngle`
     * around +Z at world `(0.0, 0.254)`.
     *
     * Features:
     * - Watertight precision-machined circular turntable base (`z in [0.0008, 0.0052] m`).
     * - Raised outer retaining rim wall (`r = 0.039..0.042 m`, `z` up to `0.0095 m`).
     * - Central conical machined turbine hub (`r = 0.009 m`, peaking at `z = 0.0104 m`).
     * - 6 raised radial divider vanes spaced every `60°` (`30°, 90°, 150°, 210°, 270°, 330°`) separating
     *   6 recessed ball pocket cradles centered at `r = 0.024 m` (`0°, 60°, 120°, 180°, 240°, 300°`).
     */
    fun buildRouletteWheelDiscMesh(
        engine: Engine,
        radius: Float = 0.042f
    ): MeshData = buildRouletteWheelDiscRaw(radius).upload(engine)

    internal fun buildRouletteWheelDiscRaw(
        radius: Float = 0.042f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.015f)
        val scale = radius / 0.042f

        // 1. Unified watertight turntable disc + raised outer rim wall + central conical turbine hub
        val discProfile = listOf(
            // Closed machined underside at exact zMin = 0.0008 m
            0f to 0.00080f,
            0.0413f * scale to 0.00080f,
            // Outer machined cylindrical rim wall (r = 0.042 m, z up to 0.0095 m)
            0.0420f * scale to 0.00145f,
            0.0420f * scale to 0.00890f,
            0.0414f * scale to 0.00950f,
            0.0396f * scale to 0.00950f,
            0.0390f * scale to 0.00895f,
            // Steep inner retaining wall descending smoothly onto the z = 0.0052 m pocket deck
            0.0388f * scale to 0.00565f,
            0.0380f * scale to 0.00520f,
            0.0338f * scale to 0.00505f,
            // Gently dished orbital ball-pocket track centered at exact r = 0.024 m
            0.0240f * scale to 0.00465f,
            0.0142f * scale to 0.00505f,
            0.0098f * scale to 0.00520f,
            // Central conical turbine hub (r = 0.009 m base -> gleaming chamfered conical peak)
            0.0090f * scale to 0.00585f,
            0.0076f * scale to 0.00720f,
            0.0068f * scale to 0.00758f,
            0.0038f * scale to 0.00950f,
            0.0018f * scale to 0.01020f,
            0f to 0.01040f
        )
        lathe(72, computeSmoothLatheRings(discProfile, closedLoop = false), ORIGIN)

        // 2. 6 Raised Radial Divider Vanes at 30°, 90°, 150°, 210°, 270°, 330° (separating the 6 pockets!)
        //    Plus 6 machined rim anchor bolts capping each vane junction on the outer rim crown.
        for (i in 0 until 6) {
            val ang = (30.0 + i * 60.0) * PI / 180.0
            val dir = Vec(cos(ang).toFloat(), sin(ang).toFloat())
            sweep(
                listOf(
                    Cut(dir * (0.0091f * scale), 0.00185f * scale, 0.86f),
                    Cut(dir * (0.0160f * scale), 0.00170f * scale, 0.96f),
                    Cut(dir * (0.0245f * scale), 0.00155f * scale, 1.00f),
                    Cut(dir * (0.0330f * scale), 0.00168f * scale, 0.98f),
                    Cut(dir * (0.0389f * scale), 0.00185f * scale, 0.94f)
                ),
                low = 0.00360f,
                high = 0.00930f,
                bevel = 0.44f
            )
            // Outer rim crown index stud at each divider vane angle (leaves angle = 0° open for V-Slot crown!)
            boss(
                center = dir * (0.0405f * scale),
                r = 0.00110f * scale,
                low = 0.00850f,
                high = 0.00995f,
                sides = 12,
                bevel = 0.30f
            )
        }

        // 3. 6 Precision Machined Recessed Ball-Pocket Cradle Rings at r = 0.024 m (0°, 60°, 120°, 180°, 240°, 300°)
        val pocketInnerR = 0.0058f * scale
        val pocketOuterR = 0.0079f * scale
        val pocketProfile = listOf(
            (pocketInnerR + 0.00018f * scale) to 0.00380f,
            (pocketOuterR - 0.00022f * scale) to 0.00380f,
            pocketOuterR to 0.00405f,
            pocketOuterR to 0.00545f,
            (pocketOuterR - 0.00042f * scale) to 0.00590f,
            (pocketInnerR + 0.00042f * scale) to 0.00590f,
            pocketInnerR to 0.00545f,
            pocketInnerR to 0.00405f
        )
        val pocketRings = computeSmoothLatheRings(pocketProfile, closedLoop = true)
        for (i in 0 until 6) {
            val ang = (i * 60.0) * PI / 180.0
            val pCenter = Vec(cos(ang).toFloat() * (0.0240f * scale), sin(ang).toFloat() * (0.0240f * scale))
            lathe(32, pocketRings, pCenter)
        }
    }

    /**
     * Glowing sculpted golden V-Zone pocket collar, directional V-chevron wedge, and outer rim beacon arc
     * strictly highlighting **Pocket 0 (`angle = 0°`, `(r = 0.024, 0)`)** on the spinning 6-pocket roulette
     * wheel so the player can effortlessly track the golden V-slot orbiting in real time!
     * Seated strictly clear of [buildRouletteWheelDiscMesh] (`z >= 0.00605` on collar, `z >= 0.00965` on rim crown).
     */
    fun buildRouletteVSlotBeaconMesh(
        engine: Engine,
        radius: Float = 0.042f
    ): MeshData = buildRouletteVSlotBeaconRaw(radius).upload(engine)

    internal fun buildRouletteVSlotBeaconRaw(
        radius: Float = 0.042f
    ): RawMesh = rawProceduralMesh {
        require(radius > 0.015f)
        val scale = radius / 0.042f
        val pocket0Center = Vec(0.0240f * scale, 0f)

        // 1. Glowing chamfered golden V-Zone pocket collar seated cleanly above Pocket 0's 0.00590 cradle
        val rIn = 0.0056f * scale
        val rOut = 0.0085f * scale
        val zBot = 0.00605f
        val zTop = 0.00745f
        val cut = 0.00030f
        val collarProfile = listOf(
            (rIn + cut) to zBot,
            (rOut - cut) to zBot,
            rOut to (zBot + cut),
            rOut to (zTop - cut),
            (rOut - cut) to zTop,
            (rIn + cut) to zTop,
            rIn to (zTop - cut),
            rIn to (zBot + cut)
        )
        lathe(48, computeSmoothLatheRings(collarProfile, closedLoop = true), pocket0Center)

        // 2. Sculpted illuminated V-Chevron wedge pointing radially outward from hub straight into Pocket 0
        sweep(
            listOf(
                Cut(Vec(0.0110f * scale, -0.0036f * scale), 0.00062f * scale, 0.84f),
                Cut(Vec(0.0150f * scale, 0f), 0.00095f * scale, 1.00f),
                Cut(Vec(0.0110f * scale, 0.0036f * scale), 0.00062f * scale, 0.84f)
            ),
            low = 0.00545f,
            high = 0.00765f,
            bevel = 0.44f
        )

        // 3. Glowing inner sector wall beacon arc hugging Pocket 0's outer pocket boundary (angle in [-21°, +21°])
        val arcSteps = 10
        val innerArc = List(arcSteps + 1) { i ->
            val deg = -21.0 + 42.0 * i / arcSteps
            val rad = deg * PI / 180.0
            Vec(cos(rad).toFloat() * (0.0344f * scale), sin(rad).toFloat() * (0.0344f * scale))
        }
        val outerArc = List(arcSteps + 1) { i ->
            val deg = -21.0 + 42.0 * i / arcSteps
            val rad = deg * PI / 180.0
            Vec(cos(rad).toFloat() * (0.0381f * scale), sin(rad).toFloat() * (0.0381f * scale))
        }
        beveledWallBand(
            sideA = innerArc,
            sideB = outerArc,
            zMin = 0.00545f,
            zMax = 0.00855f,
            bevelXY = 0.00055f * scale,
            bevelZ = 0.00055f
        )

        // 4. High-visibility golden crown marker jewel riding atop Pocket 0's outer rim (angle in [-14°, +14°])
        val crownSteps = 8
        val crownInner = List(crownSteps + 1) { i ->
            val deg = -14.0 + 28.0 * i / crownSteps
            val rad = deg * PI / 180.0
            Vec(cos(rad).toFloat() * (0.0394f * scale), sin(rad).toFloat() * (0.0394f * scale))
        }
        val crownOuter = List(crownSteps + 1) { i ->
            val deg = -14.0 + 28.0 * i / crownSteps
            val rad = deg * PI / 180.0
            Vec(cos(rad).toFloat() * (0.0416f * scale), sin(rad).toFloat() * (0.0416f * scale))
        }
        beveledWallBand(
            sideA = crownInner,
            sideB = crownOuter,
            zMin = 0.00965f,
            zMax = 0.01085f,
            bevelXY = 0.00040f * scale,
            bevelZ = 0.00035f
        )
    }

    /**
     * Sculpted beveled mechanical V-Gate diverter blade pivoting around local `(0, 0, 0)` and extending
     * downward to `(0, -armLength, 0)` within strict `z in [0.0010, 0.0115] m` so `PachinkoSceneRenderer`
     * can oscillate it cleanly at world `(0.0, 0.332)` by `telemetry.gateAngle`.
     */
    fun buildVGateDiverterBladeMesh(
        engine: Engine,
        armLength: Float = 0.020f
    ): MeshData = buildVGateDiverterBladeRaw(armLength).upload(engine)

    internal fun buildVGateDiverterBladeRaw(
        armLength: Float = 0.020f
    ): RawMesh = rawProceduralMesh {
        require(armLength > 0.005f)
        val zMin = 0.0010f
        val zMax = 0.0115f

        // 1. Precision lathe-turned mechanical axle pivot hub & stepped retaining collar at (0, 0)
        val hubProfile = listOf(
            0f to zMin,
            0.0038f to zMin,
            0.0042f to 0.00145f,
            0.0042f to 0.00310f,
            0.0036f to 0.00355f,
            0.0036f to 0.00965f,
            0.0039f to 0.01005f,
            0.0039f to 0.01070f,
            0.0031f to 0.01130f,
            0.0021f to zMax,
            0f to zMax
        )
        lathe(32, computeSmoothLatheRings(hubProfile, closedLoop = false), ORIGIN)

        // 2. Sculpted beveled mechanical diverter blade extending downward cleanly to exact y = -armLength
        sweep(
            listOf(
                Cut(Vec(0f, -armLength * 0.08f), 0.00255f, 0.94f),
                Cut(Vec(0f, -armLength * 0.28f), 0.00305f, 1.00f),
                Cut(Vec(0f, -armLength * 0.70f), 0.00240f, 0.96f),
                Cut(Vec(0f, -armLength * 0.92f), 0.00160f, 0.86f),
                Cut(Vec(0f, -armLength), 0.00090f, 0.68f)
            ),
            low = 0.00125f,
            high = 0.01095f,
            bevel = 0.56f
        )

        // 3. Raised machined specular spine rib running down the front face of the oscillating blade
        sweep(
            listOf(
                Cut(Vec(0f, -armLength * 0.16f), 0.00095f, 1.00f),
                Cut(Vec(0f, -armLength * 0.56f), 0.00080f, 1.00f),
                Cut(Vec(0f, -armLength * 0.88f), 0.00050f, 0.82f)
            ),
            low = 0.00940f,
            high = 0.01140f,
            bevel = 0.44f
        )
    }
}

private fun computeSmoothLatheRings(
    profile: List<Pair<Float, Float>>,
    closedLoop: Boolean
): List<Ring> {
    val n = profile.size
    return if (closedLoop) {
        List(n + 1) { idx ->
            val i = idx % n
            val (r, z) = profile[i]
            val (rp, zp) = profile[(i + n - 1) % n]
            val (rn, zn) = profile[(i + 1) % n]
            val d1r = r - rp; val d1z = z - zp
            val d2r = rn - r; val d2z = zn - z
            val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
            val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
            val nr = d1z / l1 + d2z / l2
            val nz = -d1r / l1 - d2r / l2
            val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
            Ring(r, z, nr / nl, nz / nl)
        }
    } else {
        profile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> Ring(r, z, 0f, -1f)
                i == n - 1 -> Ring(r, z, 0f, 1f)
                else -> {
                    val (rp, zp) = profile[i - 1]
                    val (rn, zn) = profile[i + 1]
                    val d1r = r - rp; val d1z = z - zp
                    val d2r = rn - r; val d2z = zn - z
                    val l1 = sqrt(d1r * d1r + d1z * d1z).coerceAtLeast(1e-9f)
                    val l2 = sqrt(d2r * d2r + d2z * d2z).coerceAtLeast(1e-9f)
                    val nr = d1z / l1 + d2z / l2
                    val nz = -d1r / l1 - d2r / l2
                    val nl = sqrt(nr * nr + nz * nz).coerceAtLeast(1e-9f)
                    Ring(r, z, nr / nl, nz / nl)
                }
            }
        }
    }
}

private fun sampleCubicBezier(p0: Vec, p1: Vec, p2: Vec, p3: Vec, segments: Int): List<Vec> =
    List(segments + 1) { i ->
        val t = i.toFloat() / segments
        val u = 1f - t
        val w0 = u * u * u
        val w1 = 3f * u * u * t
        val w2 = 3f * u * t * t
        val w3 = t * t * t
        Vec(
            w0 * p0.x + w1 * p1.x + w2 * p2.x + w3 * p3.x,
            w0 * p0.y + w1 * p1.y + w2 * p2.y + w3 * p3.y
        )
    }

private fun cyberBumperPolygonCCW(a: Vec, b: Vec, halfWidth: Float, tipExt: Float): List<Vec> {
    val span = b - a
    val len = span.length().coerceAtLeast(1e-4f)
    val dir = span * (1f / len)
    val nLeft = dir.left()
    val shoulder = len * 0.16f
    return listOf(
        a - dir * tipExt,
        a + dir * shoulder - nLeft * halfWidth,
        b - dir * shoulder - nLeft * halfWidth,
        b + dir * tipExt,
        b - dir * shoulder + nLeft * halfWidth,
        a + dir * shoulder + nLeft * halfWidth
    )
}

private fun digipachiRightIntakeInnerPoints(): List<Vec> {
    // Exact 1:1 smooth 15-station interpolation along C++ kDigipachiRightIntakeHood[0..4]
    // seated strictly inside rOut = 0.2020 m so outer wall never protrudes past the outer steel dome.
    val anchors = listOf(
        Vec(0.1185f, 0.4910f),
        Vec(0.1445f, 0.4705f),
        Vec(0.1665f, 0.4435f),
        Vec(0.1830f, 0.4110f),
        Vec(0.1880f, 0.3820f)
    )
    return sampleSmoothPolyline(anchors, subdivisionsPerSeg = 3)
}

private fun digipachiRightIntakeOuterPoints(innerPts: List<Vec>): List<Vec> {
    // Hug cleanly inside the outer steel dome radius (rOut = 0.2020 m about (0, 0.335))
    val outerR = 0.2014f
    return innerPts.map { p ->
        val dx = p.x - DOME.x
        val dy = p.y - DOME.y
        val r = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-5f)
        Vec(DOME.x + dx / r * outerR, DOME.y + dy / r * outerR)
    }
}

private fun hanemonoRightShoulderInnerPoints(): List<Vec> {
    // Exact 1:1 smooth interpolation along C++ kHanemonoRightShoulderHood[0..4]
    // tucked cleanly inside outer steel dome (rOut = 0.2020 m) so outer wall never protrudes!
    val anchors = listOf(
        Vec(0.1435f, 0.4715f),
        Vec(0.1660f, 0.4420f),
        Vec(0.1830f, 0.4085f),
        Vec(0.1930f, 0.3715f),
        Vec(0.1972f, 0.3370f)
    )
    return sampleSmoothPolyline(anchors, subdivisionsPerSeg = 3)
}

private fun hanemonoRightShoulderOuterPoints(innerPts: List<Vec>): List<Vec> {
    val outerR = 0.2014f
    return innerPts.map { p ->
        val dx = p.x - DOME.x
        val dy = p.y - DOME.y
        val r = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-5f)
        Vec(DOME.x + dx / r * outerR, DOME.y + dy / r * outerR)
    }
}

private fun sampleSmoothPolyline(anchors: List<Vec>, subdivisionsPerSeg: Int): List<Vec> {
    val out = ArrayList<Vec>((anchors.size - 1) * subdivisionsPerSeg + 1)
    for (seg in 0 until anchors.lastIndex) {
        val p0 = anchors[maxOf(0, seg - 1)]
        val p1 = anchors[seg]
        val p2 = anchors[seg + 1]
        val p3 = anchors[minOf(anchors.lastIndex, seg + 2)]
        val steps = if (seg == anchors.lastIndex - 1) subdivisionsPerSeg else subdivisionsPerSeg - 1
        for (k in 0..steps) {
            val t = k.toFloat() / subdivisionsPerSeg
            val t2 = t * t
            val t3 = t2 * t
            // Centripetal-like Catmull-Rom blend with slight tension so inner curve hugs exact C++ polyline
            val x = 0.5f * (
                (2f * p1.x) +
                    (-p0.x + p2.x) * t +
                    (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                    (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
                )
            val y = 0.5f * (
                (2f * p1.y) +
                    (-p0.y + p2.y) * t +
                    (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                    (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
                )
            out.add(Vec(x, y))
        }
    }
    return out
}

private fun MeshBuilder.buildDigipachiRightHighwayAndCrownGuides() {
    // -------------------------------------------------------------------------
    // 1. UPPER-RIGHT CURVED POLYCARBONATE INTAKE HOOD & RIGHT-HIGHWAY SHROUD
    //    Synced 1:1 with C++ kDigipachiRightIntakeHood & right-highway cheeks!
    // -------------------------------------------------------------------------
    val intakeInner = digipachiRightIntakeInnerPoints()
    val intakeOuter = digipachiRightIntakeOuterPoints(intakeInner)

    // 1a. Thick sculpted upper-right polycarbonate intake hood body (z = 0.0010..0.0135)
    beveledWallBand(
        sideA = intakeInner,
        sideB = intakeOuter,
        zMin = 0.0010f,
        zMax = 0.0135f,
        bevelXY = 0.0011f,
        bevelZ = 0.0018f
    )
    // Stepped front crystal light-pipe catchlight ridge sweeping along the intake hood face
    val intakeMidPath = intakeInner.indices.map { i ->
        val p = intakeInner[i] * 0.54f + intakeOuter[i] * 0.46f
        val taper = 0.72f + 0.28f * sin(PI.toFloat() * i / intakeInner.lastIndex)
        Cut(p, width = 0.0016f * taper, height = 1.0f)
    }
    sweep(intakeMidPath, low = 0.0112f, high = 0.0135f, bevel = 0.42f)

    // 1b. Through-Gate outer molded polycarbonate cheek wedge matching C++ (0.188, 0.382)->(0.173, 0.357)->(0.197, 0.335)
    beveledPrism(
        polyCCW = listOf(
            Vec(0.1736f, 0.3570f),
            Vec(0.1966f, 0.3354f),
            Vec(0.1988f, 0.3620f),
            Vec(0.1880f, 0.3812f)
        ),
        zMin = 0.0011f,
        zMax = 0.0134f,
        bevelXY = 0.0013f,
        bevelZ = 0.0017f
    )

    // 1c. Through-Gate inner molded polycarbonate cheek wedge matching C++ (0.088, 0.396)->(0.119, 0.358)->(0.088, 0.334)
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0884f, 0.3344f),
            Vec(0.1186f, 0.3580f),
            Vec(0.0884f, 0.3956f)
        ),
        zMin = 0.0011f,
        zMax = 0.0134f,
        bevelXY = 0.0013f,
        bevelZ = 0.0017f
    )

    // 1d. Through-Gate translucent polycarbonate overhead arch collar (z = 0.0115..0.0135, clears 11 mm steel balls!)
    val tgArchSteps = 12
    val tgBot = List(tgArchSteps + 1) { i ->
        val t = -1f + 2f * i / tgArchSteps
        val x = 0.1460f + 0.0325f * t
        val y = 0.3522f + 0.0046f * (1f - t * t)
        Vec(x, y)
    }
    val tgTop = List(tgArchSteps + 1) { i ->
        val t = -1f + 2f * i / tgArchSteps
        val x = 0.1460f + 0.0325f * t
        val y = 0.3622f + 0.0060f * (1f - t * t)
        Vec(x, y)
    }
    beveledWallBand(
        sideA = tgBot,
        sideB = tgTop,
        zMin = 0.0115f,
        zMax = 0.0135f,
        bevelXY = 0.0009f,
        bevelZ = 0.0006f
    )

    // 1e. Continuous molded polycarbonate inner right-highway divider wall (x = 0.088, y in [0.195, 0.422])
    sweep(
        listOf(
            Cut(Vec(0.0868f, 0.4215f), 0.0024f, 0.94f),
            Cut(Vec(0.0868f, 0.3580f), 0.0026f, 1.00f),
            Cut(Vec(0.0868f, 0.2750f), 0.0026f, 1.00f),
            Cut(Vec(0.0868f, 0.1955f), 0.0024f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )

    // 1f. Continuous outer right-highway translucent polycarbonate side liner hugging outer right rail
    sweep(
        listOf(
            Cut(Vec(0.1976f, 0.3335f), 0.0022f, 0.94f),
            Cut(Vec(0.1966f, 0.2850f), 0.0024f, 1.00f),
            Cut(Vec(0.1928f, 0.2200f), 0.0024f, 1.00f),
            Cut(Vec(0.1826f, 0.1465f), 0.0022f, 0.92f)
        ),
        low = 0.0010f,
        high = 0.0133f,
        bevel = 0.42f
    )

    // 1g. Denchu molded polycarbonate inner & outer funnel wings matching C++ exact triangles
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0884f, 0.2184f),
            Vec(0.1226f, 0.2360f),
            Vec(0.0884f, 0.2636f)
        ),
        zMin = 0.0011f,
        zMax = 0.0134f,
        bevelXY = 0.0013f,
        bevelZ = 0.0017f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.1634f, 0.2360f),
            Vec(0.1928f, 0.2204f),
            Vec(0.1948f, 0.2636f)
        ),
        zMin = 0.0011f,
        zMax = 0.0134f,
        bevelXY = 0.0013f,
        bevelZ = 0.0017f
    )
    // Overhead translucent Denchu visor eyebrow (z = 0.0116..0.0134, clears 11 mm steel balls!)
    val denSteps = 10
    val denBot = List(denSteps + 1) { i ->
        val t = -1f + 2f * i / denSteps
        Vec(0.1430f + 0.0255f * t, 0.2410f + 0.0032f * (1f - t * t))
    }
    val denTop = List(denSteps + 1) { i ->
        val t = -1f + 2f * i / denSteps
        Vec(0.1430f + 0.0255f * t, 0.2488f + 0.0040f * (1f - t * t))
    }
    beveledWallBand(denBot, denTop, zMin = 0.0116f, zMax = 0.0134f, bevelXY = 0.0008f, bevelZ = 0.00055f)

    // 1h. Giant Attacker inner polycarbonate chute lip & outer molded wedge matching C++ exact coords
    sweep(
        listOf(
            Cut(Vec(0.0882f, 0.1948f), 0.0025f, 0.96f),
            Cut(Vec(0.0948f, 0.1742f), 0.0027f, 1.00f),
            Cut(Vec(0.1008f, 0.1544f), 0.0022f, 0.90f)
        ),
        low = 0.0011f,
        high = 0.0134f,
        bevel = 0.42f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.1536f, 0.1620f),
            Vec(0.1818f, 0.1456f),
            Vec(0.1906f, 0.1996f)
        ),
        zMin = 0.0011f,
        zMax = 0.0134f,
        bevelXY = 0.0013f,
        bevelZ = 0.0017f
    )
    // Overhead translucent Attacker splash-guard brow (z = 0.0116..0.0134)
    val atkSteps = 10
    val atkBot = List(atkSteps + 1) { i ->
        val t = -1f + 2f * i / atkSteps
        Vec(0.1270f + 0.0280f * t, 0.1578f + 0.0032f * (1f - t * t))
    }
    val atkTop = List(atkSteps + 1) { i ->
        val t = -1f + 2f * i / atkSteps
        Vec(0.1270f + 0.0280f * t, 0.1652f + 0.0038f * (1f - t * t))
    }
    beveledWallBand(atkBot, atkTop, zMin = 0.0116f, zMax = 0.0134f, bevelXY = 0.0008f, bevelZ = 0.00055f)

    // 2a. Pitched Center-Case Crown Polycarbonate Splitter Roof matching C++ (-0.088,0.422)->(0,0.438)->(0.088,0.422)
    //     Inner soffit stays cleanly at y >= 0.4242 above LCD top edge (y = 0.424)!
    val roofSteps = 12
    val roofOuter = List(roofSteps + 1) { i ->
        val t = -1f + 2f * i / roofSteps
        val x = 0.0876f * t
        val y = 0.4382f - 0.0112f * abs(t)
        Vec(x, y)
    }
    val roofInner = List(roofSteps + 1) { i ->
        val t = -1f + 2f * i / roofSteps
        val x = 0.0846f * t
        val y = 0.4334f - 0.0092f * abs(t)
        Vec(x, y)
    }
    beveledWallBand(
        sideA = roofInner,
        sideB = roofOuter,
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0010f,
        bevelZ = 0.0016f
    )
}

private fun MeshBuilder.buildDigipachiOuterLeftLinerGuides() {
    // 2e. Outer-Left Return-Flap Molded Polycarbonate Exit Brow & Lower Inner-Rail Liner
    //     Sits flush on outer side of inner rail (x <= -0.185) -> zero Bukkomi/left-lane interference!
    sweep(
        listOf(
            Cut(Vec(-0.1856f, 0.3320f), 0.0020f, 0.92f),
            Cut(Vec(-0.1856f, 0.2200f), 0.0022f, 1.00f),
            Cut(Vec(-0.1856f, 0.1040f), 0.0020f, 0.92f)
        ),
        low = 0.0010f,
        high = 0.0132f,
        bevel = 0.42f
    )
    // Compact curved polycarbonate brow collar framing the 132 deg launch-exit flap at (-0.1237, 0.4723)
    val flapSteps = 6
    val flapPath = List(flapSteps + 1) { i ->
        val ang = (146.0 - 14.0 * i / flapSteps) * PI / 180.0
        val r = 0.1828f
        Cut(Vec(DOME.x + cos(ang).toFloat() * r, DOME.y + sin(ang).toFloat() * r), 0.0020f, 0.94f)
    }
    sweep(flapPath, low = 0.0012f, high = 0.0132f, bevel = 0.42f)
}

private fun MeshBuilder.buildDigipachiPlasticGuides() {
    buildDigipachiRightHighwayAndCrownGuides()

    // 2b. Left Bukkomi Center-Case Shoulder Molded Polycarbonate Cowl matching C++ (-0.088, 0.422)->(-0.088, 0.282)
    //     Spans x in [-0.0918, -0.0882] -> zero LCD overlap (x >= -0.088) AND zero Bukkomi pin crowding!
    sweep(
        listOf(
            Cut(Vec(-0.0900f, 0.4235f), 0.0018f, 0.94f),
            Cut(Vec(-0.0900f, 0.3760f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.3280f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.2832f), 0.0018f, 0.96f)
        ),
        low = 0.0010f,
        high = 0.0135f,
        bevel = 0.42f
    )

    // 2c. Left Warp Molded Polycarbonate Tunnel Housing (ceiling, floor & overhead crystal canopy!)
    //     Exact C++ ceiling: (-0.088, 0.282)->(-0.056, 0.234); floor: (-0.088, 0.256)->(-0.072, 0.214)
    sweep(
        listOf(
            Cut(Vec(-0.0884f, 0.2806f), 0.0018f, 0.94f),
            Cut(Vec(-0.0724f, 0.2566f), 0.0019f, 1.00f),
            Cut(Vec(-0.0564f, 0.2328f), 0.0018f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    sweep(
        listOf(
            Cut(Vec(-0.0880f, 0.2560f), 0.0022f, 0.94f),
            Cut(Vec(-0.0800f, 0.2350f), 0.0024f, 1.00f),
            Cut(Vec(-0.0720f, 0.2142f), 0.0022f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    // Crystal-clear Left Warp overhead tunnel hood (z = 0.0115..0.0135, 11 mm warp balls pass cleanly behind!)
    val warpSteps = 8
    val warpLo = List(warpSteps + 1) { i ->
        val u = i.toFloat() / warpSteps
        Vec(-0.0886f + 0.0168f * u, 0.2560f - 0.0416f * u)
    }
    val warpHi = List(warpSteps + 1) { i ->
        val u = i.toFloat() / warpSteps
        Vec(-0.0886f + 0.0322f * u, 0.2810f - 0.0478f * u)
    }
    beveledWallBand(warpLo, warpHi, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.0009f, bevelZ = 0.0006f)

    // 2d. Crystal-Clear Curved Center Stage Apron Visor, Side Cheeks & Catchlight Flutes (Board #29 Craft!)
    //     Synced 1:1 with C++ curved stage y = 0.200 at x = ±0.011 rising to y = 0.214 at x = ±0.072!
    val stageSteps = 24
    fun stageDeckY(x: Float): Float {
        val u = (abs(x) / 0.072f).coerceIn(0f, 1.25f)
        return 0.1996f + 0.0146f * u * u
    }
    val apronBot = List(stageSteps + 1) { i ->
        val t = -1f + 2f * i / stageSteps
        val x = 0.0815f * t
        Vec(x, stageDeckY(x) - 0.0012f)
    }
    val apronTop = List(stageSteps + 1) { i ->
        val t = -1f + 2f * i / stageSteps
        val x = 0.0815f * t
        Vec(x, minOf(stageDeckY(x) + 0.0142f, 0.2314f))
    }
    // Thick crystal-clear front retaining apron visor (z = 0.0114..0.0135, cleanly in front of rolling balls!)
    beveledWallBand(apronBot, apronTop, zMin = 0.0114f, zMax = 0.0135f, bevelXY = 0.0010f, bevelZ = 0.00065f)

    // Twin raised horizontal beveled crystal catchlight ridges sweeping along the curved stage smile
    for (yOff in floatArrayOf(0.0012f, 0.0118f)) {
        val ridgePath = List(stageSteps + 1) { i ->
            val t = -1f + 2f * i / stageSteps
            val x = 0.0790f * t
            val endTaper = 0.72f + 0.28f * sin(PI.toFloat() * i / stageSteps)
            Cut(Vec(x, minOf(stageDeckY(x) + yOff, 0.2300f)), width = 0.00120f * endTaper, height = 1.0f)
        }
        sweep(ridgePath, low = 0.0122f, high = 0.0135f, bevel = 0.42f)
    }

    // 7 sculpted vertical crystal prism diffuser ribs across the stage apron catching under-lit neon glints
    for (rx in floatArrayOf(-0.062f, -0.044f, -0.026f, 0.000f, 0.026f, 0.044f, 0.062f)) {
        val y0 = stageDeckY(rx) + 0.0022f
        val y1 = minOf(stageDeckY(rx) + 0.0110f, 0.2292f)
        sweep(
            listOf(
                Cut(Vec(rx, y0), 0.0011f, 0.85f),
                Cut(Vec(rx, (y0 + y1) * 0.5f), 0.0013f, 1.00f),
                Cut(Vec(rx, y1), 0.0011f, 0.85f)
            ),
            low = 0.0124f,
            high = 0.0135f,
            bevel = 0.42f
        )
    }

    // Twin central stage drop-slot centering guide cheeks matching C++ (±0.011, 0.200)->(±0.011, 0.188)
    for (sign in listOf(-1f, 1f)) {
        sweep(
            listOf(
                Cut(Vec(sign * 0.0116f, 0.2005f), 0.0020f, 1.00f),
                Cut(Vec(sign * 0.0116f, 0.1940f), 0.0019f, 0.96f),
                Cut(Vec(sign * 0.0116f, 0.1882f), 0.0015f, 0.84f)
            ),
            low = 0.0012f,
            high = 0.0134f,
            bevel = 0.42f
        )
    }

    // Twin molded polycarbonate stage apron side cheek blocks anchoring left warp & right divider wall
    beveledPrism(
        polyCCW = listOf(
            Vec(-0.0884f, 0.2130f),
            Vec(-0.0724f, 0.2130f),
            Vec(-0.0758f, 0.2306f),
            Vec(-0.0884f, 0.2314f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0012f,
        bevelZ = 0.0016f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0722f, 0.2138f),
            Vec(0.0862f, 0.2194f),
            Vec(0.0862f, 0.2314f),
            Vec(0.0706f, 0.2314f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0012f,
        bevelZ = 0.0016f
    )

    buildDigipachiOuterLeftLinerGuides()
}

private fun MeshBuilder.buildDigipachiRightHighwayAndCrownTrim() {
    // -------------------------------------------------------------------------
    // CRISP CHROME EDGE TRIM LIPS & CNC MOUNTING RIVETS (z in [0.0014, 0.0139])
    // -------------------------------------------------------------------------
    val intakeInner = digipachiRightIntakeInnerPoints()
    val intakeOuter = digipachiRightIntakeOuterPoints(intakeInner)

    // 1. Upper-Right Curved Intake Hood inner & outer chrome catchlight lips
    sweep(
        intakeInner.mapIndexed { i, p ->
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / intakeInner.lastIndex)
            Cut(p * 0.85f + intakeOuter[i] * 0.15f, 0.00095f * taper, 1.0f)
        },
        low = 0.0120f,
        high = 0.01385f,
        bevel = 0.40f
    )
    sweep(
        intakeOuter.mapIndexed { i, p ->
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / intakeOuter.lastIndex)
            Cut(p * 0.74f + intakeInner[i] * 0.26f, 0.00090f * taper, 1.0f)
        },
        low = 0.0120f,
        high = 0.01385f,
        bevel = 0.40f
    )

    // 2. Through-Gate arch crest trim & inner/outer cheek leading edge trim
    val tgTrim = List(11) { i ->
        val t = -1f + 2f * i / 10f
        Cut(Vec(0.1460f + 0.0310f * t, 0.3624f + 0.0058f * (1f - t * t)), 0.00105f, 1.0f)
    }
    sweep(tgTrim, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    sweep(
        listOf(Cut(Vec(0.0894f, 0.3940f), 0.00095f), Cut(Vec(0.1172f, 0.3580f), 0.00105f), Cut(Vec(0.0894f, 0.3360f), 0.00095f)),
        low = 0.0120f, high = 0.01380f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(0.1874f, 0.3796f), 0.00095f), Cut(Vec(0.1748f, 0.3570f), 0.00105f), Cut(Vec(0.1956f, 0.3370f), 0.00095f)),
        low = 0.0120f, high = 0.01380f, bevel = 0.40f
    )

    // 3. Denchu & Attacker chrome leading-edge trim strips
    sweep(
        listOf(Cut(Vec(0.0894f, 0.2620f), 0.00095f), Cut(Vec(0.1214f, 0.2360f), 0.00105f), Cut(Vec(0.0894f, 0.2200f), 0.00095f)),
        low = 0.0120f, high = 0.01380f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(0.1938f, 0.2620f), 0.00095f), Cut(Vec(0.1646f, 0.2360f), 0.00105f), Cut(Vec(0.1920f, 0.2220f), 0.00095f)),
        low = 0.0120f, high = 0.01380f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(0.0884f, 0.1938f), 0.00095f), Cut(Vec(0.1004f, 0.1552f), 0.00095f)),
        low = 0.0120f, high = 0.01380f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(0.1896f, 0.1982f), 0.00095f), Cut(Vec(0.1548f, 0.1620f), 0.00105f), Cut(Vec(0.1810f, 0.1468f), 0.00095f)),
        low = 0.0120f, high = 0.01380f, bevel = 0.40f
    )

    // 4. Center Crown Roof splitter chrome ridge
    sweep(
        listOf(Cut(Vec(-0.0868f, 0.4270f), 0.0010f), Cut(Vec(0.0f, 0.4378f), 0.00115f), Cut(Vec(0.0868f, 0.4270f), 0.0010f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // Shared Right-Highway & Crown CNC Chrome Mounting Rivets (10)
    val sharedRivets = listOf(
        // Upper-right curved intake hood (3, centered strictly inside r <= 0.1995 m!)
        Vec(0.132f, 0.482f), Vec(0.164f, 0.448f), Vec(0.184f, 0.408f),
        // Through-Gate inner & outer cheeks (2)
        Vec(0.097f, 0.362f), Vec(0.188f, 0.358f),
        // Denchu inner & outer wings (2)
        Vec(0.098f, 0.239f), Vec(0.184f, 0.239f),
        // Attacker chute inner & outer anchor rivets (2)
        Vec(0.093f, 0.180f), Vec(0.178f, 0.166f),
        // Center crown apex (1)
        Vec(0.000f, 0.4355f)
    )
    for (rv in sharedRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

private fun MeshBuilder.buildDigipachiPlasticTrim() {
    buildDigipachiRightHighwayAndCrownTrim()

    // Left Bukkomi / Left Warp chrome rails
    sweep(
        listOf(Cut(Vec(-0.0900f, 0.4220f), 0.00095f), Cut(Vec(-0.0900f, 0.2845f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(-0.0876f, 0.2816f), 0.00095f), Cut(Vec(-0.0566f, 0.2350f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )
    // Smiling chrome upper & lower catchlight accent rails framing the crystal Curved Stage Apron
    val stageSteps = 20
    fun stageDeckY(x: Float): Float {
        val u = (abs(x) / 0.072f).coerceIn(0f, 1.25f)
        return 0.1996f + 0.0146f * u * u
    }
    for (yOff in floatArrayOf(-0.0006f, 0.0132f)) {
        val trimArc = List(stageSteps + 1) { i ->
            val t = -1f + 2f * i / stageSteps
            val x = 0.0802f * t
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / stageSteps)
            Cut(Vec(x, minOf(stageDeckY(x) + yOff, 0.2305f)), 0.00090f * taper, 1.0f)
        }
        sweep(trimArc, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    }

    // Left Bukkomi, Left Warp & Stage outer cheek CNC rivets (6)
    val leftRivets = listOf(
        Vec(-0.0902f, 0.398f), Vec(-0.0902f, 0.312f),
        Vec(-0.082f, 0.264f), Vec(-0.068f, 0.242f), Vec(-0.081f, 0.222f), Vec(0.079f, 0.224f)
    )
    for (rv in leftRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

private fun oceanWideStageDeckY(x: Float): Float {
    val u = (abs(x) / 0.080f).coerceIn(0f, 1.0f)
    return 0.2040f + 0.0138f * u * u
}

/**
 * Mode 2 (`OCEAN_WIDE`): Digipachi right-highway hood/chutes + higher curved Ocean Wave Warp tunnel
 * (`y = 0.305..0.332`) + extra-wide sweeping Ocean Stage apron (`x in [-0.080, +0.080]`, `y = 0.204..0.218`)
 * with dual scalloped wave flare lips!
 */
private fun MeshBuilder.buildOceanWidePlasticGuides() {
    buildDigipachiRightHighwayAndCrownGuides()

    // 1. Upper Left Bukkomi Shoulder Cowl stopping cleanly above the higher Ocean Wave Warp mouth (y = 0.332)
    sweep(
        listOf(
            Cut(Vec(-0.0900f, 0.4235f), 0.0018f, 0.94f),
            Cut(Vec(-0.0900f, 0.3780f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.3340f), 0.0018f, 0.96f)
        ),
        low = 0.0010f,
        high = 0.0135f,
        bevel = 0.42f
    )
    // Lower left bezel spine below Ocean Wave Warp mouth down to Ocean Stage cheek (x <= -0.0882 -> zero LCD overlap)
    sweep(
        listOf(
            Cut(Vec(-0.0900f, 0.3032f), 0.0018f, 0.96f),
            Cut(Vec(-0.0900f, 0.2660f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.2310f), 0.0018f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )

    // 2. Higher Curved Ocean Wave Warp Tunnel (y = 0.305..0.332) synced 1:1 with C++ createOceanWideLayout(),
    //    clearing both Yori pin (-0.114, 0.326) and lower 34mm Ocean Windmill (-0.104, 0.206)!
    val waveUpperWall = sampleCubicBezier(
        Vec(-0.1028f, 0.3265f),
        Vec(-0.0985f, 0.3318f),
        Vec(-0.0935f, 0.3320f),
        Vec(-0.0890f, 0.3302f),
        segments = 8
    )
    val waveLowerWall = sampleCubicBezier(
        Vec(-0.1020f, 0.3060f),
        Vec(-0.0972f, 0.3086f),
        Vec(-0.0928f, 0.3074f),
        Vec(-0.0888f, 0.3052f),
        segments = 8
    )
    sweep(
        waveUpperWall.mapIndexed { i, p ->
            val taper = 0.88f + 0.12f * sin(PI.toFloat() * i / waveUpperWall.lastIndex)
            Cut(p, 0.0019f * taper, 1.0f)
        },
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    sweep(
        waveLowerWall.mapIndexed { i, p ->
            val taper = 0.88f + 0.12f * sin(PI.toFloat() * i / waveLowerWall.lastIndex)
            Cut(p, 0.0019f * taper, 1.0f)
        },
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    // Overhead crystal Ocean Wave Warp canopy spanning y = 0.305..0.332 (z = 0.0115..0.0135, clears 11 mm balls!)
    beveledWallBand(
        sideA = waveLowerWall,
        sideB = waveUpperWall,
        zMin = 0.0115f,
        zMax = 0.0135f,
        bevelXY = 0.00085f,
        bevelZ = 0.00060f
    )
    // Downward curved wave delivery chute synced with C++ (-0.088,0.305)->(-0.084,0.285)->(-0.080,0.218)
    // staying tucked strictly inside x in [-0.094, -0.0884] above y = 0.231 (clears LCD & lower Ocean Mill!)
    val dropInner = listOf(
        Vec(-0.0888f, 0.3035f),
        Vec(-0.0886f, 0.2780f),
        Vec(-0.0885f, 0.2540f),
        Vec(-0.0884f, 0.2310f),
        Vec(-0.0804f, 0.2184f)
    )
    val dropOuter = listOf(
        Vec(-0.0946f, 0.3025f),
        Vec(-0.0942f, 0.2775f),
        Vec(-0.0938f, 0.2535f),
        Vec(-0.0934f, 0.2305f),
        Vec(-0.0868f, 0.2170f)
    )
    sweep(
        dropOuter.map { Cut(it, 0.0018f, 0.96f) },
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    beveledWallBand(
        sideA = dropOuter,
        sideB = dropInner,
        zMin = 0.0115f,
        zMax = 0.0135f,
        bevelXY = 0.00075f,
        bevelZ = 0.00060f
    )

    // 3. Extra-Wide Sweeping Ocean Stage Apron (x in [-0.080, +0.080], y = 0.204..0.218) + Dual Scalloped Wave Flare Lips!
    val stageSteps = 28
    val apronBot = List(stageSteps + 1) { i ->
        val t = -1f + 2f * i / stageSteps
        val x = 0.0800f * t
        Vec(x, oceanWideStageDeckY(x) - 0.0008f)
    }
    val apronTop = List(stageSteps + 1) { i ->
        val t = -1f + 2f * i / stageSteps
        val x = 0.0800f * t
        Vec(x, minOf(oceanWideStageDeckY(x) + 0.0126f, 0.2306f))
    }
    beveledWallBand(
        sideA = apronBot,
        sideB = apronTop,
        zMin = 0.0114f,
        zMax = 0.0135f,
        bevelXY = 0.0010f,
        bevelZ = 0.00065f
    )

    // Dual Scalloped Wave Flare Lips on both left and right flanks (inner swell crest + outer flaring wave wing!)
    for (sign in listOf(-1f, 1f)) {
        val innerWaveSteps = 10
        val innerWavePath = List(innerWaveSteps + 1) { i ->
            val u = i.toFloat() / innerWaveSteps
            val ax = 0.0145f + 0.0415f * u
            val swell = 0.0024f * sin(PI.toFloat() * u)
            Cut(
                Vec(sign * ax, oceanWideStageDeckY(ax) + 0.0018f + swell),
                width = 0.00125f * (0.76f + 0.24f * sin(PI.toFloat() * u)),
                height = 1.0f
            )
        }
        sweep(innerWavePath, low = 0.0121f, high = 0.0135f, bevel = 0.42f)

        val outerFlareSteps = 10
        val flareBot = List(outerFlareSteps + 1) { i ->
            val u = i.toFloat() / outerFlareSteps
            val ax = 0.0440f + 0.0360f * u
            val baseY = oceanWideStageDeckY(ax)
            val scallop = 0.0016f * sin(PI.toFloat() * u) + 0.0018f * u * u
            Vec(sign * ax, baseY + 0.0040f + scallop * 0.35f)
        }
        val flareTop = List(outerFlareSteps + 1) { i ->
            val u = i.toFloat() / outerFlareSteps
            val ax = 0.0440f + 0.0360f * u
            val baseY = oceanWideStageDeckY(ax)
            val scallop = 0.0022f * sin(PI.toFloat() * u) + 0.0022f * u * u
            Vec(sign * ax, minOf(baseY + 0.0114f + scallop, 0.2310f))
        }
        beveledWallBand(
            sideA = flareBot,
            sideB = flareTop,
            zMin = 0.0118f,
            zMax = 0.0135f,
            bevelXY = 0.00085f,
            bevelZ = 0.00055f
        )
    }

    // 9 Sculpted Crystal Wave Diffuser Flutes spanning the extra-wide Ocean Stage apron
    for (rx in floatArrayOf(-0.072f, -0.054f, -0.036f, -0.018f, 0.000f, 0.018f, 0.036f, 0.054f, 0.072f)) {
        val y0 = oceanWideStageDeckY(rx) + 0.0018f
        val y1 = minOf(oceanWideStageDeckY(rx) + 0.0102f, 0.2292f)
        sweep(
            listOf(
                Cut(Vec(rx, y0), 0.00105f, 0.86f),
                Cut(Vec(rx, (y0 + y1) * 0.5f), 0.00125f, 1.00f),
                Cut(Vec(rx, y1), 0.00105f, 0.86f)
            ),
            low = 0.0124f,
            high = 0.0135f,
            bevel = 0.42f
        )
    }

    // Twin central Ocean Stage drop-slot guide cheeks directing balls onto 命釘/Heso
    for (sign in listOf(-1f, 1f)) {
        sweep(
            listOf(
                Cut(Vec(sign * 0.0116f, 0.2044f), 0.0020f, 1.00f),
                Cut(Vec(sign * 0.0116f, 0.1972f), 0.0019f, 0.96f),
                Cut(Vec(sign * 0.0116f, 0.1904f), 0.0015f, 0.84f)
            ),
            low = 0.0012f,
            high = 0.0134f,
            bevel = 0.42f
        )
    }

    // Twin molded Ocean Stage outer flank cheek bolsters anchoring left wave drop-tube & right divider wall
    beveledPrism(
        polyCCW = listOf(
            Vec(-0.0884f, 0.2156f),
            Vec(-0.0772f, 0.2170f),
            Vec(-0.0784f, 0.2308f),
            Vec(-0.0884f, 0.2312f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0772f, 0.2170f),
            Vec(0.0862f, 0.2202f),
            Vec(0.0862f, 0.2312f),
            Vec(0.0764f, 0.2308f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )

    buildDigipachiOuterLeftLinerGuides()
}

private fun MeshBuilder.buildOceanWidePlasticTrim() {
    buildDigipachiRightHighwayAndCrownTrim()

    // Left Bukkomi upper & lower cowl chrome accents flanking the Ocean Wave Warp mouth
    sweep(
        listOf(Cut(Vec(-0.0900f, 0.4220f), 0.00095f), Cut(Vec(-0.0900f, 0.3355f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(-0.0900f, 0.3020f), 0.00095f), Cut(Vec(-0.0900f, 0.2320f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // Higher Curved Ocean Wave Warp tunnel upper & lower chrome wave crest rails
    val waveUpperTrim = sampleCubicBezier(
        Vec(-0.1024f, 0.3266f),
        Vec(-0.0982f, 0.3316f),
        Vec(-0.0934f, 0.3318f),
        Vec(-0.0892f, 0.3302f),
        segments = 8
    )
    sweep(
        waveUpperTrim.mapIndexed { i, p ->
            Cut(p, 0.00095f * (0.80f + 0.20f * sin(PI.toFloat() * i / waveUpperTrim.lastIndex)), 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )
    val waveLowerTrim = sampleCubicBezier(
        Vec(-0.1016f, 0.3062f),
        Vec(-0.0970f, 0.3086f),
        Vec(-0.0926f, 0.3074f),
        Vec(-0.0890f, 0.3052f),
        segments = 8
    )
    sweep(
        waveLowerTrim.mapIndexed { i, p ->
            Cut(p, 0.00090f * (0.80f + 0.20f * sin(PI.toFloat() * i / waveLowerTrim.lastIndex)), 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )

    // Extra-Wide Sweeping Ocean Stage upper & lower chrome smile rails + dual scalloped flare eyebrow accents
    val stageSteps = 24
    for (yOff in floatArrayOf(-0.0004f, 0.0122f)) {
        val trimArc = List(stageSteps + 1) { i ->
            val t = -1f + 2f * i / stageSteps
            val x = 0.0796f * t
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / stageSteps)
            Cut(Vec(x, minOf(oceanWideStageDeckY(x) + yOff, 0.2305f)), 0.00090f * taper, 1.0f)
        }
        sweep(trimArc, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    }
    for (sign in listOf(-1f, 1f)) {
        val flareCrest = List(9) { i ->
            val u = i / 8f
            val ax = 0.0445f + 0.0350f * u
            val baseY = oceanWideStageDeckY(ax)
            val scallop = 0.0022f * sin(PI.toFloat() * u) + 0.0020f * u * u
            Cut(Vec(sign * ax, minOf(baseY + 0.0112f + scallop, 0.2308f)), 0.00088f, 1.0f)
        }
        sweep(flareCrest, low = 0.0123f, high = 0.01385f, bevel = 0.40f)
    }

    // CNC chrome mounting rivets for Ocean Wave Warp & Wide Stage flanks
    val oceanRivets = listOf(
        Vec(-0.0902f, 0.398f), Vec(-0.0902f, 0.348f),
        Vec(-0.096f, 0.331f), Vec(-0.0915f, 0.270f),
        Vec(-0.083f, 0.224f), Vec(0.082f, 0.225f)
    )
    for (rv in oceanRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

private fun cyberStageDeckY(x: Float): Float {
    val ax = abs(x)
    return when {
        ax <= 0.015f -> 0.1998f
        ax <= 0.048f -> 0.1998f + (ax - 0.015f) / (0.048f - 0.015f) * 0.0076f
        else -> 0.2074f + ((ax - 0.048f) / (0.078f - 0.048f)).coerceIn(0f, 1.15f) * 0.0082f
    }
}

/**
 * Mode 3 (`CYBER_SLALOM`): Digipachi right-highway hood/chutes + twin sculpted angular Cyber Slalom
 * Bumper Deflector Housings at `(-0.162, 0.376)->(-0.124, 0.348)` and `(-0.112, 0.312)->(-0.152, 0.284)`
 * + sleek angular stealth cyber stage deck!
 */
private fun MeshBuilder.buildCyberSlalomPlasticGuides() {
    buildDigipachiRightHighwayAndCrownGuides()

    // 1. Sealed Cyber Left Center-Case Armor Spine synced 1:1 with C++ (-0.088, 0.422)->(-0.088, 0.234)
    sweep(
        listOf(
            Cut(Vec(-0.0900f, 0.4235f), 0.0018f, 0.94f),
            Cut(Vec(-0.0900f, 0.3600f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.2950f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.2325f), 0.0018f, 0.96f)
        ),
        low = 0.0010f,
        high = 0.0135f,
        bevel = 0.42f
    )

    // 2. Twin Sculpted Angular Cyber Slalom Bumper Deflector Housings matching exact C++ coordinates:
    //    Upper bumper: (-0.162, 0.376) -> (-0.124, 0.348)
    //    Lower bumper: (-0.112, 0.312) -> (-0.152, 0.284)
    val bumpers = listOf(
        Vec(-0.162f, 0.376f) to Vec(-0.124f, 0.348f),
        Vec(-0.112f, 0.312f) to Vec(-0.152f, 0.284f)
    )
    for ((a, b) in bumpers) {
        // Faceted hexagonal angular deflector chassis (strictly CCW convex, z = 0.0010..0.0134)
        beveledPrism(
            polyCCW = cyberBumperPolygonCCW(a, b, halfWidth = 0.0044f, tipExt = 0.0016f),
            zMin = 0.0010f,
            zMax = 0.0134f,
            bevelXY = 0.0012f,
            bevelZ = 0.0018f
        )
        // Raised angular cyber prism spine ridge running along bumper centerline
        val mid = (a + b) * 0.5f
        val q1 = a * 0.78f + b * 0.22f
        val q3 = a * 0.22f + b * 0.78f
        sweep(
            listOf(
                Cut(a, 0.0010f, 0.72f),
                Cut(q1, 0.0018f, 1.00f),
                Cut(mid, 0.0020f, 1.00f),
                Cut(q3, 0.0018f, 1.00f),
                Cut(b, 0.0010f, 0.72f)
            ),
            low = 0.0114f,
            high = 0.0135f,
            bevel = 0.44f
        )
    }

    // 3. Sleek Angular Cyber Stage Deck (piecewise-faceted stealth apron, diagonal circuit louver fins!)
    val cyberXs = floatArrayOf(-0.078f, -0.063f, -0.048f, -0.0315f, -0.015f, 0.0f, 0.015f, 0.0315f, 0.048f, 0.063f, 0.078f)
    val apronBot = cyberXs.map { x -> Vec(x, cyberStageDeckY(x) - 0.0010f) }
    val apronTop = cyberXs.map { x -> Vec(x, minOf(cyberStageDeckY(x) + 0.0136f, 0.2308f)) }
    beveledWallBand(
        sideA = apronBot,
        sideB = apronTop,
        zMin = 0.0114f,
        zMax = 0.0135f,
        bevelXY = 0.0010f,
        bevelZ = 0.00065f
    )

    // Twin sharp faceted horizontal cyber bevel ridges across the angular stage deck
    for (yOff in floatArrayOf(0.0014f, 0.0114f)) {
        sweep(
            cyberXs.mapIndexed { i, x ->
                val endTaper = if (i == 0 || i == cyberXs.lastIndex) 0.74f else 1.0f
                Cut(Vec(x, minOf(cyberStageDeckY(x) + yOff, 0.2298f)), 0.00115f * endTaper, 1.0f)
            },
            low = 0.0122f,
            high = 0.0135f,
            bevel = 0.42f
        )
    }

    // 6 Angled Diagonal Stealth Louver Diffuser Fins (\ \ \ / / /) across the Cyber Stage
    for (sign in listOf(-1f, 1f)) {
        for (ax in floatArrayOf(0.024f, 0.042f, 0.060f)) {
            val x0 = sign * ax
            val x1 = sign * (ax + 0.0075f)
            val y0 = cyberStageDeckY(ax) + 0.0022f
            val y1 = minOf(cyberStageDeckY(ax + 0.0075f) + 0.0108f, 0.2292f)
            sweep(
                listOf(
                    Cut(Vec(x0, y0), 0.00105f, 0.85f),
                    Cut(Vec((x0 + x1) * 0.5f, (y0 + y1) * 0.5f), 0.00125f, 1.00f),
                    Cut(Vec(x1, y1), 0.00105f, 0.85f)
                ),
                low = 0.0124f,
                high = 0.0135f,
                bevel = 0.42f
            )
        }
        // Twin central angular drop-slot centering cheeks
        sweep(
            listOf(
                Cut(Vec(sign * 0.0116f, 0.2005f), 0.0020f, 1.00f),
                Cut(Vec(sign * 0.0116f, 0.1940f), 0.0019f, 0.96f),
                Cut(Vec(sign * 0.0116f, 0.1882f), 0.0015f, 0.84f)
            ),
            low = 0.0012f,
            high = 0.0134f,
            bevel = 0.42f
        )
    }

    // Angular Stealth Cyber Stage Side Wing Cheeks
    beveledPrism(
        polyCCW = listOf(
            Vec(-0.0884f, 0.2134f),
            Vec(-0.0726f, 0.2144f),
            Vec(-0.0772f, 0.2308f),
            Vec(-0.0884f, 0.2312f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0726f, 0.2144f),
            Vec(0.0862f, 0.2196f),
            Vec(0.0862f, 0.2312f),
            Vec(0.0752f, 0.2308f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )

    buildDigipachiOuterLeftLinerGuides()
}

private fun MeshBuilder.buildCyberSlalomPlasticTrim() {
    buildDigipachiRightHighwayAndCrownTrim()

    // Sealed Left Cyber Center-Case chrome spine trim
    sweep(
        listOf(Cut(Vec(-0.0900f, 0.4220f), 0.00095f), Cut(Vec(-0.0900f, 0.2340f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // Twin Cyber Slalom Bumper chrome strike-edge blades & 4 CNC mounting rivets
    val bumpers = listOf(
        Vec(-0.162f, 0.376f) to Vec(-0.124f, 0.348f),
        Vec(-0.112f, 0.312f) to Vec(-0.152f, 0.284f)
    )
    for ((a, b) in bumpers) {
        val dir = (b - a).unit()
        val nLeft = dir.left()
        val upperN = if (nLeft.y >= 0f) nLeft else nLeft * -1f
        val strikeA = a + dir * 0.0035f + upperN * 0.0028f
        val strikeMid = (a + b) * 0.5f + upperN * 0.0032f
        val strikeB = b - dir * 0.0035f + upperN * 0.0028f
        sweep(
            listOf(
                Cut(strikeA, 0.00085f, 0.90f),
                Cut(strikeMid, 0.00105f, 1.00f),
                Cut(strikeB, 0.00085f, 0.90f)
            ),
            low = 0.0120f,
            high = 0.01385f,
            bevel = 0.40f
        )
        // Twin CNC chrome anchor bolts seated on each bumper spine
        boss(a * 0.74f + b * 0.26f, r = 0.00175f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
        boss(a * 0.26f + b * 0.74f, r = 0.00175f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }

    // Crisp piecewise-angular chrome chevron rails framing the Cyber Stage Deck
    val cyberXs = floatArrayOf(-0.0775f, -0.0480f, -0.0150f, 0.0150f, 0.0480f, 0.0775f)
    for (yOff in floatArrayOf(-0.0005f, 0.0126f)) {
        sweep(
            cyberXs.map { x -> Cut(Vec(x, minOf(cyberStageDeckY(x) + yOff, 0.2305f)), 0.00092f, 1.0f) },
            low = 0.0122f,
            high = 0.01385f,
            bevel = 0.40f
        )
    }

    // Left Cyber spine & Angular Stage cheek CNC rivets (5)
    val cyberRivets = listOf(
        Vec(-0.0902f, 0.398f), Vec(-0.0902f, 0.312f), Vec(-0.0902f, 0.246f),
        Vec(-0.081f, 0.222f), Vec(0.080f, 0.224f)
    )
    for (rv in cyberRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

private fun goldMiniKruunDeliveryRails(): Pair<List<Vec>, List<Vec>> {
    // Smooth curved Left Warp -> Mini-Kruun delivery channel sweeping cleanly from (-0.088, 0.268)
    // to (-0.026, 0.216) tangent to the Mini-Kruun outer rim (center (0.0, 0.194), radius 0.028 m),
    // clearing both LCD opening and Mini-Kruun saucer!
    val centerPts = sampleCubicBezier(
        Vec(-0.0880f, 0.2680f),
        Vec(-0.0800f, 0.2360f),
        Vec(-0.0560f, 0.2180f),
        Vec(-0.0260f, 0.2160f),
        segments = 14
    )
    val count = centerPts.size
    val upper = ArrayList<Vec>(count)
    val lower = ArrayList<Vec>(count)
    for (i in 0 until count) {
        val prev = centerPts[maxOf(0, i - 1)]
        val next = centerPts[minOf(count - 1, i + 1)]
        val nLeft = (next - prev).left().unit() // Points up-right away from saucer center
        val u = i.toFloat() / (count - 1)
        val halfUp = 0.0062f - 0.0008f * u
        val halfLo = 0.0066f - 0.0008f * u
        val rawUp = centerPts[i] + nLeft * halfUp
        val safeUp = if (rawUp.x > -0.058f) rawUp.copy(y = minOf(rawUp.y, 0.2308f)) else rawUp
        val rawLo = centerPts[i] - nLeft * halfLo
        upper.add(safeUp)
        lower.add(rawLo)
    }
    return lower to upper
}

/**
 * Mode 4 (`GOLD_MINIKRUUN`): Digipachi right-highway hood/chutes + sculpted Left Warp -> Mini-Kruun
 * Golden Delivery Chute curving cleanly from `(-0.088, 0.268)` into the Mini-Kruun rim at `(-0.026, 0.216)`,
 * keeping the entire Mini-Kruun saucer zone `(0.0, 0.194), R = 0.028 m` 100% unobstructed!
 */
private fun MeshBuilder.buildGoldMiniKruunPlasticGuides() {
    buildDigipachiRightHighwayAndCrownGuides()

    // 1. Left Bukkomi Center-Case Shoulder Cowl down to Left Warp -> Mini-Kruun delivery intake
    sweep(
        listOf(
            Cut(Vec(-0.0900f, 0.4235f), 0.0018f, 0.94f),
            Cut(Vec(-0.0900f, 0.3760f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.3280f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.2780f), 0.0018f, 0.96f)
        ),
        low = 0.0010f,
        high = 0.0135f,
        bevel = 0.42f
    )

    // 2. Sculpted Left Warp -> Mini-Kruun Golden Delivery Chute: (-0.088, 0.268) -> (-0.026, 0.216)
    val (chuteLo, chuteHi) = goldMiniKruunDeliveryRails()
    // Upper guide rail wall
    sweep(
        chuteHi.mapIndexed { i, p ->
            val taper = 0.86f + 0.14f * sin(PI.toFloat() * i / chuteHi.lastIndex)
            Cut(p, 0.0019f * taper, 1.0f)
        },
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    // Lower curved delivery chute floor rail wall (tangential feed into Mini-Kruun upper-left rim!)
    sweep(
        chuteLo.mapIndexed { i, p ->
            val taper = 0.86f + 0.14f * sin(PI.toFloat() * i / chuteLo.lastIndex)
            Cut(p, 0.0021f * taper, 1.0f)
        },
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    // Translucent overhead curved delivery canopy (z = 0.0115..0.0135, 11 mm steel balls glide visibly underneath!)
    beveledWallBand(
        sideA = chuteLo,
        sideB = chuteHi,
        zMin = 0.0115f,
        zMax = 0.0135f,
        bevelXY = 0.00085f,
        bevelZ = 0.00060f
    )

    // 3. Symmetrical Right Mini-Kruun Flanking Wing Cowl (strictly outside r > 0.032 m from (0.0, 0.194) & y < 0.232)
    val rightArcSteps = 10
    val rightLo = List(rightArcSteps + 1) { i ->
        val u = i.toFloat() / rightArcSteps
        val x = 0.0332f + 0.0520f * u
        val y = 0.2072f + 0.0112f * u * u
        Vec(x, y)
    }
    val rightHi = List(rightArcSteps + 1) { i ->
        val u = i.toFloat() / rightArcSteps
        val x = 0.0332f + 0.0520f * u
        val y = minOf(0.2196f + 0.0112f * u, 0.2308f)
        Vec(x, y)
    }
    beveledWallBand(
        sideA = rightLo,
        sideB = rightHi,
        zMin = 0.0114f,
        zMax = 0.0135f,
        bevelXY = 0.00090f,
        bevelZ = 0.00060f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0720f, 0.2138f),
            Vec(0.0862f, 0.2194f),
            Vec(0.0862f, 0.2310f),
            Vec(0.0708f, 0.2310f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )

    buildDigipachiOuterLeftLinerGuides()
}

private fun MeshBuilder.buildGoldMiniKruunPlasticTrim() {
    buildDigipachiRightHighwayAndCrownTrim()

    // Left Bukkomi shoulder trim
    sweep(
        listOf(Cut(Vec(-0.0900f, 0.4220f), 0.00095f), Cut(Vec(-0.0900f, 0.2795f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // Curved Left Warp -> Mini-Kruun Golden Delivery Chute dual chrome accent rails
    val (chuteLo, chuteHi) = goldMiniKruunDeliveryRails()
    sweep(
        chuteHi.mapIndexed { i, p ->
            Cut(p, 0.00095f * (0.80f + 0.20f * sin(PI.toFloat() * i / chuteHi.lastIndex)), 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )
    sweep(
        chuteLo.mapIndexed { i, p ->
            Cut(p, 0.00095f * (0.80f + 0.20f * sin(PI.toFloat() * i / chuteLo.lastIndex)), 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )

    // Right flanking cowl chrome rail
    val rightSteps = 8
    sweep(
        List(rightSteps + 1) { i ->
            val u = i.toFloat() / rightSteps
            val x = 0.0340f + 0.0505f * u
            val y = minOf(0.2194f + 0.0110f * u, 0.2304f)
            Cut(Vec(x, y), 0.00090f, 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )

    // Left Bukkomi, Delivery Chute & Right Cheek CNC chrome rivets (6, all strictly clear of Mini-Kruun!)
    val miniRivets = listOf(
        Vec(-0.0902f, 0.398f), Vec(-0.0902f, 0.312f),
        Vec(-0.083f, 0.264f), Vec(-0.064f, 0.229f), Vec(-0.038f, 0.218f), Vec(0.079f, 0.224f)
    )
    for (rv in miniRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

private fun MeshBuilder.buildHanemonoSharedCrownAndOuterLinersGuides(
    funnelEndAbsX: Float,
    funnelEndY: Float,
    chuckerAbsX: Float,
    chuckerVisorY: Float
) {
    // 1a. Pitched Top Yakumono Crown Polycarbonate Hood matching C++ (-0.060,0.412)->(0,0.430)->(0.060,0.412)
    val crownSteps = 12
    val crownOuter = List(crownSteps + 1) { i ->
        val t = -1f + 2f * i / crownSteps
        Vec(0.0596f * t, 0.4298f - 0.0178f * abs(t))
    }
    val crownInner = List(crownSteps + 1) { i ->
        val t = -1f + 2f * i / crownSteps
        Vec(0.0558f * t, 0.4244f - 0.0156f * abs(t))
    }
    beveledWallBand(crownInner, crownOuter, zMin = 0.0012f, zMax = 0.0135f, bevelXY = 0.0010f, bevelZ = 0.0016f)

    // 1b. Symmetric Wing-Entry Funnel Polycarbonate Cowls, Shoulder Bolsters & Chamber Walls
    for (sign in listOf(-1f, 1f)) {
        val midX = (0.0650f + funnelEndAbsX) * 0.5f
        val midY = (0.3650f + funnelEndY) * 0.5f
        sweep(
            listOf(
                Cut(Vec(sign * 0.0650f, 0.3650f), 0.0026f, 0.96f),
                Cut(Vec(sign * midX, midY), 0.0028f, 1.00f),
                Cut(Vec(sign * funnelEndAbsX, funnelEndY), 0.0024f, 0.92f)
            ),
            low = 0.0010f,
            high = 0.0134f,
            bevel = 0.42f
        )

        // Overhead crystal polycarbonate Wing-Entry Funnel Visor Canopy (z = 0.0115..0.0135)
        val fSteps = 8
        val fBot = List(fSteps + 1) { i ->
            val u = i.toFloat() / fSteps
            Vec(sign * (0.0642f - (0.0642f - funnelEndAbsX) * u), 0.3636f - (0.3636f - (funnelEndY - 0.0004f)) * u)
        }
        val fTop = List(fSteps + 1) { i ->
            val u = i.toFloat() / fSteps
            Vec(sign * (0.0642f - (0.0642f - (funnelEndAbsX + 0.0008f)) * u), 0.3712f - (0.3712f - (funnelEndY + 0.0106f)) * u)
        }
        beveledWallBand(fBot, fTop, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.0008f, bevelZ = 0.00055f)

        // Symmetric Vertical Chamber Polycarbonate Side Wall matching C++ (±0.068, 0.372)->(±0.068, 0.198)
        sweep(
            listOf(
                Cut(Vec(sign * 0.0680f, 0.3705f), 0.0026f, 0.96f),
                Cut(Vec(sign * 0.0680f, 0.2850f), 0.0028f, 1.00f),
                Cut(Vec(sign * 0.0680f, 0.1988f), 0.0026f, 0.96f)
            ),
            low = 0.0010f,
            high = 0.0134f,
            bevel = 0.42f
        )

        // Symmetric Wing-Pivot Outer Shoulder Bolster Cheek tucked strictly BELOW pivot y = 0.372
        // so mechanical wings (pivots (±0.068, 0.372), sweeping y >= 0.372) swing 100% freely!
        val cheekPts = listOf(
            Vec(sign * 0.0692f, 0.3380f),
            Vec(sign * 0.0786f, 0.3490f),
            Vec(sign * 0.0794f, 0.3665f),
            Vec(sign * 0.0692f, 0.3690f)
        )
        beveledPrism(
            polyCCW = if (sign > 0f) cheekPts else cheekPts.reversed(),
            zMin = 0.0012f,
            zMax = 0.0134f,
            bevelXY = 0.0012f,
            bevelZ = 0.0016f
        )

        // Symmetric 2-Chucker Side-Pocket Overhead Crystal Eyebrow Visors
        val chSteps = 6
        val chBot = List(chSteps + 1) { i ->
            val t = -1f + 2f * i / chSteps
            Vec(sign * chuckerAbsX + 0.0145f * t, chuckerVisorY + 0.0018f * (1f - t * t))
        }
        val chTop = List(chSteps + 1) { i ->
            val t = -1f + 2f * i / chSteps
            Vec(sign * chuckerAbsX + 0.0145f * t, (chuckerVisorY + 0.0060f) + 0.0022f * (1f - t * t))
        }
        beveledWallBand(chBot, chTop, zMin = 0.0115f, zMax = 0.0134f, bevelXY = 0.0007f, bevelZ = 0.00055f)
    }

    // 2. UPPER-RIGHT CURVED DOME SHOULDER GUIDE & SYMMETRIC OUTER SIDE LINERS
    //    Synced 1:1 with C++ kHanemonoRightShoulderHood (leaves left launch lane 100% open!)
    val shoulderInner = hanemonoRightShoulderInnerPoints()
    val shoulderOuter = hanemonoRightShoulderOuterPoints(shoulderInner)
    beveledWallBand(
        sideA = shoulderInner,
        sideB = shoulderOuter,
        zMin = 0.0010f,
        zMax = 0.0135f,
        bevelXY = 0.0010f,
        bevelZ = 0.0017f
    )

    // Symmetric lower outer side-rail molded polycarbonate liners framing both 2-chucker lanes
    sweep(
        listOf(
            Cut(Vec(0.1972f, 0.2850f), 0.0022f, 0.94f),
            Cut(Vec(0.1932f, 0.2200f), 0.0023f, 1.00f),
            Cut(Vec(0.1824f, 0.1020f), 0.0022f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0132f,
        bevel = 0.42f
    )
    sweep(
        listOf(
            Cut(Vec(-0.1855f, 0.2850f), 0.0022f, 0.94f),
            Cut(Vec(-0.1855f, 0.1950f), 0.0023f, 1.00f),
            Cut(Vec(-0.1855f, 0.1020f), 0.0022f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0132f,
        bevel = 0.42f
    )
}

private fun MeshBuilder.buildHanemonoPlasticGuides() {
    buildHanemonoSharedCrownAndOuterLinersGuides(
        funnelEndAbsX = 0.0252f,
        funnelEndY = 0.3164f,
        chuckerAbsX = 0.1260f,
        chuckerVisorY = 0.1436f
    )

    // 1c. Lower Angled Crystal Polycarbonate Chamber Apron matching C++ (-0.068, 0.198)->(0, 0.206)->(+0.068, 0.198)
    val lowSteps = 12
    val lowBot = List(lowSteps + 1) { i ->
        val t = -1f + 2f * i / lowSteps
        Vec(0.0672f * t, 0.2016f - 0.0076f * abs(t))
    }
    val lowTop = List(lowSteps + 1) { i ->
        val t = -1f + 2f * i / lowSteps
        Vec(0.0672f * t, 0.2078f - 0.0076f * abs(t))
    }
    beveledWallBand(lowBot, lowTop, zMin = 0.0012f, zMax = 0.0134f, bevelXY = 0.0010f, bevelZ = 0.0015f)
}

/**
 * Mode 5 (`HANEMONO_ROULETTE`): Hanemono right shoulder hood + wide central mechanical funnel
 * (`(±0.065, 0.365)->(±0.034, 0.304)`, synced 1:1 with C++ `createHanemonoRouletteLayout`) + twin
 * concentric arena shroud arcs opening cleanly onto the 6-Pocket Mechanical Roulette Arena at
 * `(0.0, 0.254)` (`radius = 0.042 m`) while leaving the oscillating V-Gate blade at `(0.0, 0.332)` 100% free!
 */
private fun MeshBuilder.buildHanemonoRoulettePlasticGuides() {
    buildHanemonoSharedCrownAndOuterLinersGuides(
        funnelEndAbsX = 0.0340f,
        funnelEndY = 0.3040f,
        chuckerAbsX = 0.1320f,
        chuckerVisorY = 0.1376f
    )

    val arenaCenter = Vec(0f, 0.254f)

    // Twin concentric translucent Roulette Arena cradle shroud arcs framing the lower flanks of the
    // spinning 6-pocket wheel at r in [0.0468, 0.0522] m (clean >= 4.8 mm clearance past R = 0.042 m!)
    val arcSegs = 12
    val arcRanges = listOf(192.0 to 242.0, 298.0 to 348.0)
    for ((degStart, degEnd) in arcRanges) {
        val innerPts = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            arenaCenter + Vec(cos(rad).toFloat() * 0.0468f, sin(rad).toFloat() * 0.0468f)
        }
        val outerPts = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            arenaCenter + Vec(cos(rad).toFloat() * 0.0522f, sin(rad).toFloat() * 0.0522f)
        }
        beveledWallBand(
            sideA = innerPts,
            sideB = outerPts,
            zMin = 0.0012f,
            zMax = 0.0134f,
            bevelXY = 0.00095f,
            bevelZ = 0.0015f
        )
    }

    // Lower scalloped chamber apron synced with C++ (-0.068, 0.194)->(0, 0.202)->(+0.068, 0.194)
    val lowSteps = 12
    val lowBot = List(lowSteps + 1) { i ->
        val t = -1f + 2f * i / lowSteps
        Vec(0.0672f * t, 0.1984f - 0.0046f * abs(t))
    }
    val lowTop = List(lowSteps + 1) { i ->
        val t = -1f + 2f * i / lowSteps
        Vec(0.0672f * t, 0.2044f - 0.0046f * abs(t))
    }
    beveledWallBand(lowBot, lowTop, zMin = 0.0012f, zMax = 0.0134f, bevelXY = 0.0010f, bevelZ = 0.0015f)
}

private fun MeshBuilder.buildHanemonoUpperFrameTrim(
    funnelEndAbsX: Float,
    funnelEndY: Float,
    chuckerAbsX: Float,
    chuckerCrestY: Float
) {
    // 1. Pitched Yakumono crown roof chrome specular crest
    sweep(
        listOf(Cut(Vec(-0.0588f, 0.4122f), 0.0010f), Cut(Vec(0.0f, 0.4294f), 0.00115f), Cut(Vec(0.0588f, 0.4122f), 0.0010f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // 2. Symmetric Wing-Entry Funnel lip trim, chamber side trim, and 2-chucker visor crests
    for (sign in listOf(-1f, 1f)) {
        sweep(
            listOf(Cut(Vec(sign * 0.0644f, 0.3650f), 0.0010f), Cut(Vec(sign * funnelEndAbsX, funnelEndY), 0.00095f)),
            low = 0.0120f, high = 0.01385f, bevel = 0.40f
        )
        sweep(
            listOf(Cut(Vec(sign * 0.0680f, 0.3680f), 0.0010f), Cut(Vec(sign * 0.0680f, 0.2005f), 0.0010f)),
            low = 0.0120f, high = 0.01385f, bevel = 0.40f
        )
        sweep(
            listOf(
                Cut(Vec(sign * (chuckerAbsX - 0.0135f), chuckerCrestY - 0.0022f), 0.00090f),
                Cut(Vec(sign * chuckerAbsX, chuckerCrestY), 0.00100f),
                Cut(Vec(sign * (chuckerAbsX + 0.0135f), chuckerCrestY - 0.0022f), 0.00090f)
            ),
            low = 0.0122f, high = 0.01385f, bevel = 0.40f
        )
    }

    // 4. Upper-Right Curved Dome Shoulder Guide chrome edge catchlight rail
    val shoulderInner = hanemonoRightShoulderInnerPoints()
    val shoulderOuter = hanemonoRightShoulderOuterPoints(shoulderInner)
    sweep(
        shoulderInner.mapIndexed { i, p ->
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / shoulderInner.lastIndex)
            Cut(p * 0.75f + shoulderOuter[i] * 0.25f, 0.0010f * taper, 1.0f)
        },
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // 5. 14 Turned CNC Chrome Mounting Rivets anchoring symmetric Hanemono plastic guides
    val funnelMidX = (0.0644f + funnelEndAbsX) * 0.5f
    val funnelMidY = (0.3650f + funnelEndY) * 0.5f
    val rivets = listOf(
        Vec(0.000f, 0.427f),
        Vec(-0.074f, 0.356f), Vec(0.074f, 0.356f),
        Vec(-funnelMidX, funnelMidY), Vec(funnelMidX, funnelMidY),
        Vec(-0.068f, 0.285f), Vec(0.068f, 0.285f),
        Vec(-0.068f, 0.205f), Vec(0.068f, 0.205f),
        Vec(0.154f, 0.458f), Vec(0.180f, 0.414f), Vec(0.194f, 0.364f),
        Vec(-0.1855f, 0.195f), Vec(0.1932f, 0.220f)
    )
    for (rv in rivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

private fun MeshBuilder.buildHanemonoPlasticTrim() {
    buildHanemonoUpperFrameTrim(
        funnelEndAbsX = 0.0256f,
        funnelEndY = 0.3170f,
        chuckerAbsX = 0.1260f,
        chuckerCrestY = 0.1516f
    )

    // 3. Lower Yakumono chamber apron chrome highlight rail
    sweep(
        listOf(Cut(Vec(-0.0660f, 0.1986f), 0.0010f), Cut(Vec(0.0f, 0.2062f), 0.0011f), Cut(Vec(0.0660f, 0.1986f), 0.0010f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )
}

private fun MeshBuilder.buildHanemonoRoulettePlasticTrim() {
    buildHanemonoUpperFrameTrim(
        funnelEndAbsX = 0.0344f,
        funnelEndY = 0.3044f,
        chuckerAbsX = 0.1320f,
        chuckerCrestY = 0.1456f
    )

    val arenaCenter = Vec(0f, 0.254f)

    // Twin concentric chrome Roulette Arena shroud arc highlights (r = 0.0494 m around (0.0, 0.254))
    val arcSegs = 12
    for ((degStart, degEnd) in listOf(194.0 to 240.0, 300.0 to 346.0)) {
        val trimArc = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / arcSegs)
            Cut(arenaCenter + Vec(cos(rad).toFloat() * 0.0494f, sin(rad).toFloat() * 0.0494f), 0.00095f * taper, 1.0f)
        }
        sweep(trimArc, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    }

    // Lower scalloped Roulette chamber apron chrome highlight rail
    sweep(
        listOf(Cut(Vec(-0.0660f, 0.1972f), 0.0010f), Cut(Vec(0.0f, 0.2030f), 0.0011f), Cut(Vec(0.0660f, 0.1972f), 0.0010f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // Twin CNC chrome anchor rivets on the lower Roulette Arena cradle shroud arcs
    for (deg in listOf(217.0, 323.0)) {
        val rad = deg * PI / 180.0
        boss(
            arenaCenter + Vec(cos(rad).toFloat() * 0.0495f, sin(rad).toFloat() * 0.0495f),
            r = 0.00175f,
            low = 0.0014f,
            high = 0.01390f,
            sides = 16,
            bevel = 0.32f
        )
    }
}

private fun pinballBypassChuteRails(): Pair<List<Vec>, List<Vec>> {
    // 1:1 with C++ createPinballChuteLayout() secondary Upper-Left Bypass Chute:
    // outer guide (-0.116, 0.344) -> (-0.107, 0.296) funneling upper-left stream cleanly into
    // Left Warp mouth (-0.088, 0.284..0.258), strictly clear of Bukkomi pins (-0.138, 0.370 / -0.142, 0.338 / -0.138, 0.312),
    // Turbo Kick-Bumper (-0.138, 0.268, R=0.0125), and LCD opening (x >= -0.088)!
    val outerWall = sampleCubicBezier(
        Vec(-0.1165f, 0.3440f),
        Vec(-0.1135f, 0.3280f),
        Vec(-0.1102f, 0.3120f),
        Vec(-0.1068f, 0.2955f),
        segments = 10
    )
    val innerWall = sampleCubicBezier(
        Vec(-0.0908f, 0.3480f),
        Vec(-0.0906f, 0.3290f),
        Vec(-0.0904f, 0.3100f),
        Vec(-0.0902f, 0.2900f),
        segments = 10
    )
    return outerWall to innerWall
}

private fun wStageDeckY(x: Float): Float {
    // 1:1 with C++ createPinballChuteLayout() Twin-Ramp W-Stage (W字ステージ):
    // (-0.078, 0.218) -> (-0.044, 0.2045) -> (-0.024, 0.2050) -> (-0.011, 0.200) -> center drop slot
    val ax = abs(x).coerceIn(0f, 0.080f)
    return when {
        ax <= 0.011f -> 0.2000f
        ax <= 0.024f -> 0.2000f + ((ax - 0.011f) / 0.013f) * 0.0050f
        ax <= 0.044f -> 0.2050f - ((ax - 0.024f) / 0.020f) * 0.0005f
        else -> 0.2045f + ((ax - 0.044f) / 0.034f).coerceIn(0f, 1.06f) * 0.0135f
    }
}

/**
 * Mode 6 (`PINBALL_CHUTE`): Digipachi right-highway + sculpted Upper-Left Bypass Chute
 * (`(-0.116, 0.344)->(-0.107, 0.296)`) + Left Warp intake scoop lip (`(-0.100, 0.262)->(-0.088, 0.258)`)
 * + Twin-Ramp W-Stage (`W字ステージ`) translucent canopy with sculpted central V-ridge guide!
 * Strictly clears all pins, the Electromagnetic Turbo Pinball Bumper at `(-0.138, 0.268), R = 0.0125`, and LCD opening.
 */
private fun MeshBuilder.buildPinballChutePlasticGuides() {
    buildDigipachiRightHighwayAndCrownGuides()

    // 1. Upper-Left Center-Case Shoulder Cowl (x = -0.0900, clears LCD x >= -0.088)
    sweep(
        listOf(
            Cut(Vec(-0.0900f, 0.4235f), 0.0018f, 0.94f),
            Cut(Vec(-0.0900f, 0.3760f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.3280f), 0.0018f, 1.00f),
            Cut(Vec(-0.0900f, 0.2845f), 0.0018f, 0.96f)
        ),
        low = 0.0010f,
        high = 0.0135f,
        bevel = 0.42f
    )

    // 2. Sculpted Upper-Left Bypass Chute feeding Left Warp (1:1 with C++ (-0.116, 0.344)->(-0.107, 0.296))
    val (bypassOuter, bypassInner) = pinballBypassChuteRails()
    sweep(
        bypassOuter.mapIndexed { i, p ->
            val taper = 0.88f + 0.12f * sin(PI.toFloat() * i / bypassOuter.lastIndex)
            Cut(p, 0.0018f * taper, 1.0f)
        },
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    // Overhead translucent polycarbonate bypass habitrail canopy (z = 0.0115..0.0135, 11 mm steel balls pass cleanly!)
    beveledWallBand(
        sideA = bypassOuter,
        sideB = bypassInner,
        zMin = 0.0115f,
        zMax = 0.0135f,
        bevelXY = 0.00080f,
        bevelZ = 0.00060f
    )

    // 3. Left Warp Tunnel Housing + Intake Scoop Lip ((-0.100, 0.262)->(-0.088, 0.258)->(-0.078, 0.218))
    sweep(
        listOf(
            Cut(Vec(-0.0884f, 0.2830f), 0.0018f, 0.94f),
            Cut(Vec(-0.0724f, 0.2580f), 0.0019f, 1.00f),
            Cut(Vec(-0.0564f, 0.2345f), 0.0018f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    sweep(
        listOf(
            Cut(Vec(-0.1002f, 0.2620f), 0.0018f, 0.90f),
            Cut(Vec(-0.0880f, 0.2580f), 0.0022f, 0.98f),
            Cut(Vec(-0.0830f, 0.2380f), 0.0023f, 1.00f),
            Cut(Vec(-0.0780f, 0.2180f), 0.0021f, 0.94f)
        ),
        low = 0.0010f,
        high = 0.0134f,
        bevel = 0.42f
    )
    val warpSteps = 8
    val warpLo = List(warpSteps + 1) { i ->
        val u = i.toFloat() / warpSteps
        Vec(-0.0886f + 0.0108f * u, 0.2580f - 0.0396f * u)
    }
    val warpHi = List(warpSteps + 1) { i ->
        val u = i.toFloat() / warpSteps
        Vec(-0.0886f + 0.0322f * u, 0.2830f - 0.0480f * u)
    }
    beveledWallBand(warpLo, warpHi, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.0009f, bevelZ = 0.0006f)

    // 4. Twin-Ramp W-Stage (W字ステージ) Translucent Canopy + Sculpted Central V-Ridge Guide!
    val wSteps = 32
    val wBot = List(wSteps + 1) { i ->
        val t = -1f + 2f * i / wSteps
        val x = 0.0785f * t
        Vec(x, wStageDeckY(x) - 0.0012f)
    }
    val wTop = List(wSteps + 1) { i ->
        val t = -1f + 2f * i / wSteps
        val x = 0.0785f * t
        Vec(x, minOf(wStageDeckY(x) + 0.0124f, 0.2308f))
    }
    beveledWallBand(
        sideA = wBot,
        sideB = wTop,
        zMin = 0.0114f,
        zMax = 0.0135f,
        bevelXY = 0.00095f,
        bevelZ = 0.00065f
    )

    // Raised sculpted W-profile lower & upper crystal catchlight guide ridges
    for (yOff in floatArrayOf(0.0014f, 0.0108f)) {
        val ridgePath = List(wSteps + 1) { i ->
            val t = -1f + 2f * i / wSteps
            val x = 0.0772f * t
            val endTaper = 0.74f + 0.26f * sin(PI.toFloat() * i / wSteps)
            Cut(Vec(x, minOf(wStageDeckY(x) + yOff, 0.2298f)), 0.00120f * endTaper, 1.0f)
        }
        sweep(ridgePath, low = 0.0122f, high = 0.0135f, bevel = 0.42f)
    }

    // Hero Sculpted Central Upper V-Deflector Wedge synced with C++ (-0.014, 0.236)->(0, 0.230)->(0.014, 0.236)
    // kept strictly at y <= 0.2314 to clear LCD opening cleanly!
    beveledPrism(
        polyCCW = listOf(
            Vec(-0.0145f, 0.2310f),
            Vec(0.0000f, 0.2225f),
            Vec(0.0145f, 0.2310f)
        ),
        zMin = 0.0012f,
        zMax = 0.0135f,
        bevelXY = 0.0011f,
        bevelZ = 0.0014f
    )

    // Twin sculpted crystal valley diffuser ribs flanking left & right W-Stage basins
    for (rx in floatArrayOf(-0.062f, -0.048f, -0.036f, -0.024f, 0.024f, 0.036f, 0.048f, 0.062f)) {
        val y0 = wStageDeckY(rx) + 0.0018f
        val y1 = minOf(wStageDeckY(rx) + 0.0098f, 0.2288f)
        sweep(
            listOf(
                Cut(Vec(rx, y0), 0.00105f, 0.86f),
                Cut(Vec(rx, (y0 + y1) * 0.5f), 0.00125f, 1.00f),
                Cut(Vec(rx, y1), 0.00105f, 0.86f)
            ),
            low = 0.0124f,
            high = 0.0135f,
            bevel = 0.42f
        )
    }

    // Twin central drop-slot centering guide cheeks directing W-Stage balls onto 命釘/Heso
    for (sign in listOf(-1f, 1f)) {
        sweep(
            listOf(
                Cut(Vec(sign * 0.0116f, 0.2005f), 0.0020f, 1.00f),
                Cut(Vec(sign * 0.0116f, 0.1940f), 0.0019f, 0.96f),
                Cut(Vec(sign * 0.0116f, 0.1882f), 0.0015f, 0.84f)
            ),
            low = 0.0012f,
            high = 0.0134f,
            bevel = 0.42f
        )
    }

    // Twin molded W-Stage outer flank cheek bolsters anchoring left warp & right divider wall
    beveledPrism(
        polyCCW = listOf(
            Vec(-0.0884f, 0.2155f),
            Vec(-0.0740f, 0.2168f),
            Vec(-0.0762f, 0.2308f),
            Vec(-0.0884f, 0.2312f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )
    beveledPrism(
        polyCCW = listOf(
            Vec(0.0740f, 0.2168f),
            Vec(0.0862f, 0.2202f),
            Vec(0.0862f, 0.2312f),
            Vec(0.0724f, 0.2310f)
        ),
        zMin = 0.0012f,
        zMax = 0.0134f,
        bevelXY = 0.0011f,
        bevelZ = 0.0016f
    )

    buildDigipachiOuterLeftLinerGuides()
}

private fun MeshBuilder.buildPinballChutePlasticTrim() {
    buildDigipachiRightHighwayAndCrownTrim()

    // Upper-Left shoulder cowl, Left Warp & Scoop Lip chrome trim rails
    sweep(
        listOf(Cut(Vec(-0.0900f, 0.4220f), 0.00095f), Cut(Vec(-0.0900f, 0.2855f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(-0.0876f, 0.2830f), 0.00095f), Cut(Vec(-0.0566f, 0.2355f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )
    sweep(
        listOf(Cut(Vec(-0.0998f, 0.2620f), 0.00090f), Cut(Vec(-0.0880f, 0.2580f), 0.00095f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // Upper-Left Bypass Chute curved chrome edge catchlight rail
    val (bypassOuter, bypassInner) = pinballBypassChuteRails()
    sweep(
        bypassOuter.mapIndexed { i, p ->
            Cut(p, 0.00095f * (0.80f + 0.20f * sin(PI.toFloat() * i / bypassOuter.lastIndex)), 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )
    sweep(
        bypassInner.mapIndexed { i, p ->
            Cut(p, 0.00088f * (0.80f + 0.20f * sin(PI.toFloat() * i / bypassInner.lastIndex)), 1.0f)
        },
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )

    // W-Stage Twin-Ramp upper & lower W-profile chrome specular accent rails
    val wSteps = 28
    for (yOff in floatArrayOf(-0.0004f, 0.0118f)) {
        val trimArc = List(wSteps + 1) { i ->
            val t = -1f + 2f * i / wSteps
            val x = 0.0780f * t
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / wSteps)
            Cut(Vec(x, minOf(wStageDeckY(x) + yOff, 0.2305f)), 0.00090f * taper, 1.0f)
        }
        sweep(trimArc, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    }

    // Prominent Central Upper V-Deflector Chrome Chevron Accent Rib
    sweep(
        listOf(
            Cut(Vec(-0.0142f, 0.2306f), 0.00090f, 0.88f),
            Cut(Vec(0.0000f, 0.2230f), 0.00110f, 1.00f),
            Cut(Vec(0.0142f, 0.2306f), 0.00090f, 0.88f)
        ),
        low = 0.0123f, high = 0.01388f, bevel = 0.40f
    )

    // CNC chrome mounting rivets along Bypass Chute, Left Warp & W-Stage flanks (8)
    val pinballRivets = listOf(
        Vec(-0.114f, 0.336f), Vec(-0.108f, 0.302f), Vec(-0.095f, 0.260f),
        Vec(-0.0902f, 0.398f), Vec(-0.082f, 0.266f), Vec(-0.068f, 0.244f),
        Vec(-0.081f, 0.224f), Vec(0.080f, 0.224f)
    )
    for (rv in pinballRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
    }
}

/**
 * Mode 7 (`TRIPLE_KRUUN_TOWER`): Hanemono right shoulder hood + sculpted 2-Tier Kruun Tower
 * flanking translucent cathedral chute guides framing BOTH Upper Kruun `(0.0, 0.296), R = 0.032`
 * and Lower Final V-Kruun `(0.0, 0.214), R = 0.036` cleanly with zero overlap on either saucer
 * or the upper oscillating V-gate at `(0.0, 0.344)`, while keeping the outer drain lanes
 * (`x = ±0.046..0.064`, `y = 0.172..0.268`) open beneath overhead translucent cathedral visors!
 */
private fun MeshBuilder.buildTripleKruunTowerPlasticGuides() {
    // 1. Pitched Top Yakumono Crown Polycarbonate Hood
    val crownSteps = 12
    val crownOuter = List(crownSteps + 1) { i ->
        val t = -1f + 2f * i / crownSteps
        Vec(0.0596f * t, 0.4298f - 0.0178f * abs(t))
    }
    val crownInner = List(crownSteps + 1) { i ->
        val t = -1f + 2f * i / crownSteps
        Vec(0.0558f * t, 0.4244f - 0.0156f * abs(t))
    }
    beveledWallBand(crownInner, crownOuter, zMin = 0.0012f, zMax = 0.0135f, bevelXY = 0.0010f, bevelZ = 0.0016f)

    val upperCenter = Vec(0f, 0.296f)
    val lowerCenter = Vec(0f, 0.214f)

    // 2. Symmetric Wing-Entry Funnels (1:1 with C++ (±0.065, 0.365)->(±0.029, 0.324) clearing V-gate (0,0.344)
    //    AND Upper Kruun R = 0.032 at (0, 0.296)!), Deep Vertical Tower Walls & 2-Chucker Visors
    for (sign in listOf(-1f, 1f)) {
        val funnelEndX = 0.0295f
        val funnelEndY = 0.3245f
        sweep(
            listOf(
                Cut(Vec(sign * 0.0650f, 0.3650f), 0.0025f, 0.96f),
                Cut(Vec(sign * 0.0472f, 0.3448f), 0.0027f, 1.00f),
                Cut(Vec(sign * funnelEndX, funnelEndY), 0.0023f, 0.92f)
            ),
            low = 0.0010f,
            high = 0.0134f,
            bevel = 0.42f
        )
        // Overhead crystal Wing-Entry Funnel Visor Canopy
        val fSteps = 8
        val fBot = List(fSteps + 1) { i ->
            val u = i.toFloat() / fSteps
            Vec(sign * (0.0642f - (0.0642f - funnelEndX) * u), 0.3636f - (0.3636f - (funnelEndY - 0.0004f)) * u)
        }
        val fTop = List(fSteps + 1) { i ->
            val u = i.toFloat() / fSteps
            Vec(sign * (0.0642f - (0.0642f - (funnelEndX + 0.0008f)) * u), 0.3712f - (0.3712f - (funnelEndY + 0.0100f)) * u)
        }
        beveledWallBand(fBot, fTop, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.0008f, bevelZ = 0.00055f)

        // Deep Vertical Cathedral Tower Outer Side Wall spanning BOTH Kruun tiers down to exact C++ y = 0.172
        sweep(
            listOf(
                Cut(Vec(sign * 0.0680f, 0.3705f), 0.0026f, 0.96f),
                Cut(Vec(sign * 0.0680f, 0.2960f), 0.0028f, 1.00f),
                Cut(Vec(sign * 0.0680f, 0.2140f), 0.0028f, 1.00f),
                Cut(Vec(sign * 0.0680f, 0.1720f), 0.0026f, 0.96f)
            ),
            low = 0.0010f,
            high = 0.0134f,
            bevel = 0.42f
        )

        // Wing-Pivot Outer Shoulder Bolster Cheek tucked strictly below pivot y = 0.372
        val cheekPts = listOf(
            Vec(sign * 0.0692f, 0.3380f),
            Vec(sign * 0.0786f, 0.3490f),
            Vec(sign * 0.0794f, 0.3665f),
            Vec(sign * 0.0692f, 0.3690f)
        )
        beveledPrism(
            polyCCW = if (sign > 0f) cheekPts else cheekPts.reversed(),
            zMin = 0.0012f,
            zMax = 0.0134f,
            bevelXY = 0.0012f,
            bevelZ = 0.0016f
        )

        // Inter-Tier Overhead Translucent Cathedral Canopy Bridge (z = 0.0115..0.0135!) framing the
        // waist between Upper & Lower Kruun while 11 mm steel balls exiting (±0.046, 0.268) glide underneath!
        val waistPts = listOf(
            Vec(sign * 0.0470f, 0.2545f),
            Vec(sign * 0.0650f, 0.2490f),
            Vec(sign * 0.0650f, 0.2655f),
            Vec(sign * 0.0470f, 0.2615f)
        )
        beveledPrism(
            polyCCW = if (sign > 0f) waistPts else waistPts.reversed(),
            zMin = 0.0115f,
            zMax = 0.0135f,
            bevelXY = 0.0011f,
            bevelZ = 0.00055f
        )

        // Symmetric 2-Chucker Side-Pocket Overhead Crystal Eyebrow Visors at (±0.132, 0.1376)
        val chSteps = 6
        val chBot = List(chSteps + 1) { i ->
            val t = -1f + 2f * i / chSteps
            Vec(sign * 0.1320f + 0.0145f * t, 0.1376f + 0.0018f * (1f - t * t))
        }
        val chTop = List(chSteps + 1) { i ->
            val t = -1f + 2f * i / chSteps
            Vec(sign * 0.1320f + 0.0145f * t, 0.1436f + 0.0022f * (1f - t * t))
        }
        beveledWallBand(chBot, chTop, zMin = 0.0115f, zMax = 0.0134f, bevelXY = 0.0007f, bevelZ = 0.00055f)
    }

    // 3. Sculpted 2-Tier Translucent Cathedral Chute Arcs framing Upper Kruun (R=0.032) & Lower Final V-Kruun (R=0.036)!
    val arcSegs = 12
    // 3a. Upper Tier Cathedral Flank Arcs (r in [0.0378, 0.0436] around (0, 0.296) -> >= 5.1 mm clear of Upper Kruun!)
    for ((degStart, degEnd) in listOf(156.0 to 216.0, -36.0 to 24.0)) {
        val innerPts = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            upperCenter + Vec(cos(rad).toFloat() * 0.0378f, sin(rad).toFloat() * 0.0378f)
        }
        val outerPts = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            upperCenter + Vec(cos(rad).toFloat() * 0.0436f, sin(rad).toFloat() * 0.0436f)
        }
        beveledWallBand(innerPts, outerPts, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.00090f, bevelZ = 0.00060f)
    }
    // 3b. Lower Tier Final V-Kruun Cathedral Cradle Arcs (r in [0.0418, 0.0472] around (0, 0.214) -> >= 5.0 mm clear!)
    for ((degStart, degEnd) in listOf(158.0 to 224.0, -44.0 to 22.0)) {
        val innerPts = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            lowerCenter + Vec(cos(rad).toFloat() * 0.0418f, sin(rad).toFloat() * 0.0418f)
        }
        val outerPts = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            lowerCenter + Vec(cos(rad).toFloat() * 0.0472f, sin(rad).toFloat() * 0.0472f)
        }
        beveledWallBand(innerPts, outerPts, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.00090f, bevelZ = 0.00060f)
    }

    // 4. Lower Overhead Translucent Cathedral Brow Visor (z = 0.0115..0.0135 -> upper drain balls drop cleanly behind!)
    //    Clears Lower Final V-Kruun bottom rim by >= 3.7 mm (r >= 0.0405 m at x = 0)!
    val lowSteps = 12
    val lowBot = List(lowSteps + 1) { i ->
        val t = -1f + 2f * i / lowSteps
        Vec(0.0672f * t, 0.1680f - 0.0020f * abs(t))
    }
    val lowTop = List(lowSteps + 1) { i ->
        val t = -1f + 2f * i / lowSteps
        Vec(0.0672f * t, 0.1735f - 0.0020f * abs(t))
    }
    beveledWallBand(lowBot, lowTop, zMin = 0.0115f, zMax = 0.0135f, bevelXY = 0.00090f, bevelZ = 0.00060f)

    // 5. Hanemono Right Shoulder Hood & Symmetric Outer Side Liners
    val shoulderInner = hanemonoRightShoulderInnerPoints()
    val shoulderOuter = hanemonoRightShoulderOuterPoints(shoulderInner)
    beveledWallBand(shoulderInner, shoulderOuter, zMin = 0.0010f, zMax = 0.0135f, bevelXY = 0.0010f, bevelZ = 0.0017f)
    sweep(
        listOf(
            Cut(Vec(0.1972f, 0.2850f), 0.0022f, 0.94f),
            Cut(Vec(0.1932f, 0.2200f), 0.0023f, 1.00f),
            Cut(Vec(0.1824f, 0.1020f), 0.0022f, 0.94f)
        ),
        low = 0.0010f, high = 0.0132f, bevel = 0.42f
    )
    sweep(
        listOf(
            Cut(Vec(-0.1855f, 0.2850f), 0.0022f, 0.94f),
            Cut(Vec(-0.1855f, 0.1950f), 0.0023f, 1.00f),
            Cut(Vec(-0.1855f, 0.1020f), 0.0022f, 0.94f)
        ),
        low = 0.0010f, high = 0.0132f, bevel = 0.42f
    )
}

private fun MeshBuilder.buildTripleKruunTowerPlasticTrim() {
    // 1. Pitched Yakumono crown crest
    sweep(
        listOf(Cut(Vec(-0.0588f, 0.4122f), 0.0010f), Cut(Vec(0.0f, 0.4294f), 0.00115f), Cut(Vec(0.0588f, 0.4122f), 0.0010f)),
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // 2. Symmetric Wing-Entry Funnel lip trim, deep cathedral tower wall rails, and 2-chucker visor crests
    for (sign in listOf(-1f, 1f)) {
        sweep(
            listOf(Cut(Vec(sign * 0.0644f, 0.3650f), 0.0010f), Cut(Vec(sign * 0.0298f, 0.3248f), 0.00095f)),
            low = 0.0120f, high = 0.01385f, bevel = 0.40f
        )
        sweep(
            listOf(Cut(Vec(sign * 0.0680f, 0.3680f), 0.0010f), Cut(Vec(sign * 0.0680f, 0.1730f), 0.0010f)),
            low = 0.0120f, high = 0.01385f, bevel = 0.40f
        )
        sweep(
            listOf(
                Cut(Vec(sign * 0.1185f, 0.1434f), 0.00090f),
                Cut(Vec(sign * 0.1320f, 0.1456f), 0.00100f),
                Cut(Vec(sign * 0.1455f, 0.1434f), 0.00090f)
            ),
            low = 0.0122f, high = 0.01385f, bevel = 0.40f
        )
    }

    // 3. Upper & Lower Cathedral Chute Arc chrome specular catchlight rails
    val upperCenter = Vec(0f, 0.296f)
    val lowerCenter = Vec(0f, 0.214f)
    val arcSegs = 12
    for ((degStart, degEnd) in listOf(158.0 to 214.0, -34.0 to 22.0)) {
        val trimArc = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / arcSegs)
            Cut(upperCenter + Vec(cos(rad).toFloat() * 0.0407f, sin(rad).toFloat() * 0.0407f), 0.00095f * taper, 1.0f)
        }
        sweep(trimArc, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    }
    for ((degStart, degEnd) in listOf(160.0 to 222.0, -42.0 to 20.0)) {
        val trimArc = List(arcSegs + 1) { i ->
            val rad = (degStart + (degEnd - degStart) * i / arcSegs) * PI / 180.0
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / arcSegs)
            Cut(lowerCenter + Vec(cos(rad).toFloat() * 0.0445f, sin(rad).toFloat() * 0.0445f), 0.00095f * taper, 1.0f)
        }
        sweep(trimArc, low = 0.0122f, high = 0.01385f, bevel = 0.40f)
    }

    // 4. Lower Cathedral Brow Visor chrome highlight rail
    sweep(
        listOf(Cut(Vec(-0.0660f, 0.1695f), 0.0010f), Cut(Vec(0.0f, 0.1715f), 0.0011f), Cut(Vec(0.0660f, 0.1695f), 0.0010f)),
        low = 0.0122f, high = 0.01385f, bevel = 0.40f
    )

    // 5. Hanemono Right Shoulder Guide chrome catchlight rail
    val shoulderInner = hanemonoRightShoulderInnerPoints()
    val shoulderOuter = hanemonoRightShoulderOuterPoints(shoulderInner)
    sweep(
        shoulderInner.mapIndexed { i, p ->
            val taper = 0.78f + 0.22f * sin(PI.toFloat() * i / shoulderInner.lastIndex)
            Cut(p * 0.75f + shoulderOuter[i] * 0.25f, 0.0010f * taper, 1.0f)
        },
        low = 0.0120f, high = 0.01385f, bevel = 0.40f
    )

    // 6. CNC Chrome Mounting Rivets anchoring the 2-Tier Kruun Tower & outer liners (16, strictly clear of drain lanes!)
    val towerRivets = listOf(
        Vec(0.000f, 0.427f),
        Vec(-0.074f, 0.356f), Vec(0.074f, 0.356f),
        Vec(-0.0472f, 0.3448f), Vec(0.0472f, 0.3448f),
        Vec(-0.068f, 0.296f), Vec(0.068f, 0.296f),
        Vec(-0.068f, 0.214f), Vec(0.068f, 0.214f),
        Vec(-0.068f, 0.175f), Vec(0.068f, 0.175f),
        Vec(0.154f, 0.458f), Vec(0.180f, 0.414f), Vec(0.194f, 0.364f),
        Vec(-0.1855f, 0.195f), Vec(0.1932f, 0.220f)
    )
    for (rv in towerRivets) {
        boss(rv, r = 0.00185f, low = 0.0014f, high = 0.01390f, sides = 16, bevel = 0.32f)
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
     * Watertight beveled solid prism from a strictly CCW convex 2D polygon (`zMin..zMax`),
     * with chamfered front/back perimeter bevels catching crisp specular edge highlights.
     */
    fun beveledPrism(
        polyCCW: List<Vec>,
        zMin: Float,
        zMax: Float,
        bevelXY: Float,
        bevelZ: Float
    ) {
        val n = polyCCW.size
        require(n >= 3 && zMax > zMin)
        var cx = 0f
        var cy = 0f
        for (p in polyCCW) {
            cx += p.x
            cy += p.y
        }
        cx /= n
        cy /= n
        val centroid = Vec(cx, cy)

        // Exact inward edge-offset miter intersection clamped safely inside the convex hull
        var minDistToEdge = Float.POSITIVE_INFINITY
        for (i in 0 until n) {
            val a = polyCCW[i]
            val b = polyCCW[(i + 1) % n]
            val e = b - a
            val len = e.length().coerceAtLeast(1e-6f)
            val inN = Vec(-e.y / len, e.x / len)
            val d = (centroid.x - a.x) * inN.x + (centroid.y - a.y) * inN.y
            minDistToEdge = minOf(minDistToEdge, d)
        }
        val bXY = minOf(bevelXY, minDistToEdge * 0.45f).coerceAtLeast(1e-4f)
        val bZ = minOf(bevelZ, (zMax - zMin) * 0.34f).coerceAtLeast(1e-4f)

        val inner = Array(n) { i ->
            val prev = polyCCW[(i + n - 1) % n]
            val curr = polyCCW[i]
            val next = polyCCW[(i + 1) % n]
            val e0 = (curr - prev).unit()
            val e1 = (next - curr).unit()
            val n0 = Vec(-e0.y, e0.x)
            val n1 = Vec(-e1.y, e1.x)
            val denom = e0.x * e1.y - e0.y * e1.x
            val raw = if (abs(denom) > 1e-4f) {
                val p0 = curr + n0 * bXY
                val p1 = curr + n1 * bXY
                val dx = p1.x - p0.x
                val dy = p1.y - p0.y
                val t = (dx * e1.y - dy * e1.x) / denom
                Vec(p0.x + e0.x * t, p0.y + e0.y * t)
            } else {
                curr + ((n0 + n1).unit()) * bXY
            }
            // Clamp miter excursion toward centroid so acute polygon tips never invert
            val fromC = raw - centroid
            val currFromC = curr - centroid
            val maxFrac = 0.92f
            val dotCheck = fromC.x * currFromC.x + fromC.y * currFromC.y
            if (dotCheck <= 0f || fromC.length() > currFromC.length() * maxFrac) {
                centroid + currFromC * 0.68f
            } else {
                raw
            }
        }

        val r0 = Array(n) { i -> inner[i].copy(z = zMin) }
        val r1 = Array(n) { i -> polyCCW[i].copy(z = zMin + bZ) }
        val r2 = Array(n) { i -> polyCCW[i].copy(z = zMax - bZ) }
        val r3 = Array(n) { i -> inner[i].copy(z = zMax) }
        val rings = arrayOf(r0, r1, r2, r3)

        for (band in 0 until rings.lastIndex) {
            val lo = rings[band]
            val hi = rings[band + 1]
            for (i in 0 until n) {
                val j = (i + 1) % n
                face(lo[i], lo[j], hi[j], hi[i])
            }
        }

        val botCenter = centroid.copy(z = zMin)
        val topCenter = centroid.copy(z = zMax)
        val nBot = Vec(0f, 0f, -1f)
        val nTop = Vec(0f, 0f, 1f)
        val botCenterIdx = vertex(botCenter, nBot, 0.5f, 0.5f)
        val topCenterIdx = vertex(topCenter, nTop, 0.5f, 0.5f)
        for (i in 0 until n) {
            val j = (i + 1) % n
            triangle(
                botCenterIdx,
                vertex(r0[j], nBot, j.toFloat() / n, 0f),
                vertex(r0[i], nBot, i.toFloat() / n, 0f)
            )
            triangle(
                topCenterIdx,
                vertex(r3[i], nTop, i.toFloat() / n, 1f),
                vertex(r3[j], nTop, j.toFloat() / n, 1f)
            )
        }
    }

    /**
     * Watertight variable-thickness sculpted curved wall/canopy ribbon between two paired 2D curves
     * `sideA[0..M]` and `sideB[0..M]` across `zMin..zMax`, automatically orienting left/right handedness.
     */
    fun beveledWallBand(
        sideA: List<Vec>,
        sideB: List<Vec>,
        zMin: Float,
        zMax: Float,
        bevelXY: Float,
        bevelZ: Float
    ) {
        val count = sideA.size
        require(count >= 2 && count == sideB.size && zMax > zMin)
        // Determine whether sideA is on the +left side of the forward tangent; swap if needed
        val mid0 = (sideA[0] + sideB[0]) * 0.5f
        val mid1 = (sideA[1] + sideB[1]) * 0.5f
        val fwd0 = mid1 - mid0
        val span0 = sideA[0] - sideB[0]
        val crossZ = fwd0.x * span0.y - fwd0.y * span0.x
        val leftPts = if (crossZ >= 0f) sideA else sideB
        val rightPts = if (crossZ >= 0f) sideB else sideA

        val lengths = FloatArray(count)
        val sections = Array(count) { i ->
            val pL = leftPts[i]
            val pR = rightPts[i]
            if (i > 0) {
                val mPrev = (leftPts[i - 1] + rightPts[i - 1]) * 0.5f
                val mCurr = (pL + pR) * 0.5f
                lengths[i] = lengths[i - 1] + (mCurr - mPrev).length()
            }
            val span = pL - pR
            val thick = span.length().coerceAtLeast(1e-4f)
            val dir = span * (1f / thick)
            val bXY = minOf(bevelXY, thick * 0.34f).coerceAtLeast(1e-4f)
            val bZ = minOf(bevelZ, (zMax - zMin) * 0.34f).coerceAtLeast(1e-4f)
            // Exact CCW 8-point chamfered section in (left, +Z) viewed from forward end
            arrayOf(
                (pR + dir * bXY).copy(z = zMin),
                (pL - dir * bXY).copy(z = zMin),
                pL.copy(z = zMin + bZ),
                pL.copy(z = zMax - bZ),
                (pL - dir * bXY).copy(z = zMax),
                (pR + dir * bXY).copy(z = zMax),
                pR.copy(z = zMax - bZ),
                pR.copy(z = zMin + bZ)
            )
        }
        val totalLen = lengths.last().coerceAtLeast(1e-6f)
        val across = floatArrayOf(0.18f, 0.82f, 1f, 1f, 0.82f, 0.18f, 0f, 0f)

        for (j in 0..7) {
            val k = (j + 1) % 8
            for (i in 0 until count) {
                val a = sections[i][j]
                val b = sections[i][k]
                val prev = sections[maxOf(0, i - 1)]
                val next = sections[minOf(count - 1, i + 1)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k]))
                val u = lengths[i] / totalLen
                val start = vertex(a, n, u, across[j])
                vertex(b, n, u, across[k])
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }
        for (i in listOf(0, count - 1)) {
            val ring = sections[i]
            val m0 = (leftPts[0] + rightPts[0]) * 0.5f
            val m1 = (leftPts[1] + rightPts[1]) * 0.5f
            val mLast = (leftPts[count - 1] + rightPts[count - 1]) * 0.5f
            val mPrev = (leftPts[count - 2] + rightPts[count - 2]) * 0.5f
            val n = if (i == 0) (m0 - m1) else (mLast - mPrev)
            val start = vertexCount
            for (j in ring.indices) vertex(ring[j], n, i.toFloat() / (count - 1), j / 7f)
            for (j in 1..6) {
                if (i == 0) triangle(start, start + j + 1, start + j)
                else triangle(start, start + j, start + j + 1)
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
