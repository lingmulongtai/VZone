package com.vzone.pachinko.medal

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.VertexBuffer
import com.google.android.filament.VertexBuffer.AttributeType
import com.google.android.filament.VertexBuffer.VertexAttribute
import com.vzone.pachinko.render.MeshData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * CPU-side watertight triangle mesh payload for VZone's 3D arcade medal pusher.
 *
 * Interleaved vertex layout (stride = 9 floats = 36 bytes):
 * `[px, py, pz, qx, qy, qz, qw, u, v]`
 * matching Filament `POSITION (FLOAT3)`, `TANGENTS (FLOAT4)`, and `UV0 (FLOAT2)`.
 */
class MedalRawMesh(
    val vertices: FloatArray,
    val vertexCount: Int,
    val indices: IntArray,
    val indexCount: Int,
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float
) {
    fun upload(engine: Engine): MeshData {
        require(indexCount > 0) { "Cannot upload empty medal mesh" }
        val vertexBytes = ByteBuffer.allocateDirect(vertexCount * VERTEX_STRIDE)
            .order(ByteOrder.nativeOrder())
        vertexBytes.asFloatBuffer().put(vertices, 0, vertexCount * FLOATS_PER_VERTEX)

        val indexBytes = ByteBuffer.allocateDirect(indexCount * Int.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        indexBytes.asIntBuffer().put(indices, 0, indexCount)

        val vb = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(vertexCount)
            .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3, 0, VERTEX_STRIDE)
            .attribute(VertexAttribute.TANGENTS, 0, AttributeType.FLOAT4, 12, VERTEX_STRIDE)
            .attribute(VertexAttribute.UV0, 0, AttributeType.FLOAT2, 28, VERTEX_STRIDE)
            .build(engine)
        vb.setBufferAt(engine, 0, vertexBytes)

        val ib = IndexBuffer.Builder()
            .indexCount(indexCount)
            .bufferType(IndexBuffer.Builder.IndexType.UINT)
            .build(engine)
        ib.setBuffer(engine, indexBytes)

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val bounds = Box(
            cx, cy, cz,
            maxOf(cx - minX, maxX - cx, 1e-4f),
            maxOf(cy - minY, maxY - cy, 1e-4f),
            maxOf(cz - minZ, maxZ - cz, 1e-4f)
        )
        return MeshData(vb, ib, indexCount, bounds)
    }

    companion object {
        internal const val FLOATS_PER_VERTEX = 9
        internal const val VERTEX_STRIDE = FLOATS_PER_VERTEX * Float.SIZE_BYTES
    }
}

/**
 * Photorealistic 3D procedural meshes for VZone's original Japanese game-center medal pusher.
 *
 * World coordinate contract (right-handed Y-up, +Z toward player, SI meters, 1:1 with C++20 MedalWorld):
 * - Lower stationary stainless playfield top surface: `y = 0.0f`, `x in [-0.205, +0.205]`, `z in [-0.140, +0.168]`
 * - Front stainless apron wall: `z = +0.168f`, dropping to `y = -0.110f` with 4 Phillips screws at `y = -0.018f`
 * - Reciprocating upper stainless pusher table: local origin `(0, 0, 0)` with front pushing face at `z = 0.0f`,
 *   `y in [0.0005, 0.036]`, `x in [-0.206, +0.206]`, `z in [-0.255, 0.0]`
 * - Embossed medal: centered at `(0, 0, 0)`, local `+Y` face normal, `r = 0.0122f`, `y in [-0.00095, +0.00095]`
 * - Candy roll core & pleated cellophane wrapper: centered at `(0, 0, 0)`, roll axis along local `+X`
 * - Dual angled clear acrylic coin chutes: `(±0.205, 0.172, -0.030) -> (±0.105, 0.088, -0.110)`
 * - Backboard plate: `z = -0.236f`, `x in [-0.215, +0.215]`, `y in [0.036, 0.250]` with exact front `UV0` `[0..1]`
 *
 * Every mesh builder produces a strictly watertight closed manifold solid (`boundaryEdges == 0`,
 * `nonManifoldEdges == 0`, `degenerateTriangles == 0`, `invertedNormalTriangles == 0`, positive volume).
 */
object MedalMeshes {

    const val MEDAL_RADIUS = 0.0122f
    const val MEDAL_HALF_THICK = 0.00095f
    const val CANDY_CORE_HALF_LEN = 0.0225f
    const val CANDY_CORE_RADIUS = 0.0124f
    const val CANDY_WRAP_HALF_LEN = 0.0365f
    const val CANDY_WRAP_BODY_RADIUS = 0.0133f

    // -------------------------------------------------------------------------
    // 1. Embossed Silver / Gold Arcade Medal (local +Y coin face normal)
    // -------------------------------------------------------------------------

    fun buildEmbossedMedalMesh(engine: Engine): MeshData =
        buildEmbossedMedalRaw().upload(engine)

    internal fun buildEmbossedMedalRaw(): MedalRawMesh = buildRawMesh {
        val segments = 40
        val r = MEDAL_RADIUS
        val ht = MEDAL_HALF_THICK

        // Smooth machined coin profile (no jagged vertex sawtooth!) with crisp rounded protective rim
        // and shallow recessed minted field so stacked 14-layer coin columns catch silky curved catchlights
        // and clean hairline contact seams between every coin.
        data class MedalRing(val rad: Float, val y: Float, val flatFace: Int)

        val profile = listOf(
            MedalRing(0.0000f, -ht * 0.86f, -1),          // 0: bottom recessed field center
            MedalRing(r * 0.86f, -ht * 0.86f, -1),        // 1: bottom inner rim transition
            MedalRing(r * 0.905f, -ht, -1),               // 2: bottom protective rim inner crest
            MedalRing(r * 0.962f, -ht, -1),               // 3: bottom protective rim outer crest
            MedalRing(r * 0.992f, -ht * 0.80f, 0),        // 4: bottom rounded bevel shoulder
            MedalRing(r, -ht * 0.48f, 0),                 // 5: bottom milled edge band
            MedalRing(r, ht * 0.48f, 0),                  // 6: top milled edge band
            MedalRing(r * 0.992f, ht * 0.80f, 0),         // 7: top rounded bevel shoulder
            MedalRing(r * 0.962f, ht, 1),                 // 8: top protective rim outer crest
            MedalRing(r * 0.905f, ht, 1),                 // 9: top protective rim inner crest
            MedalRing(r * 0.86f, ht * 0.86f, 1),          // 10: top inner rim transition
            MedalRing(0.0000f, ht * 0.86f, 1)             // 11: top recessed field center
        )

        // Precompute exact 3D ring coordinates (CCW around +Y: x = r cos a, z = -r sin a)
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }

        val ringPts = Array(profile.size) { row ->
            val pr = profile[row]
            if (pr.rad == 0f) {
                arrayOf(V3(0f, pr.y, 0f))
            } else {
                Array(segments) { i ->
                    V3(pr.rad * cosA[i], pr.y, -pr.rad * sinA[i])
                }
            }
        }

        // Symmetric full-range V [0.004, 0.996] (100% invariant under Filament flipUV = true!):
        // - Gold-10 (1024x512): uvScale = (1.0, 1.0), uvOffset = (0.0, 0.0)
        // - Silver Variant A (1024x1024 Row 0: Star & V):    uvScale = (1.0, 0.5), uvOffset = (0.0, 0.0)
        // - Silver Variant B (1024x1024 Row 1: Crown & VZ):  uvScale = (1.0, 0.5), uvOffset = (0.0, 0.5)
        fun topU(p: V3) = 0.25f + (p.x / (2f * r)) * 0.496f
        fun topV(p: V3) = 0.50f - (p.z / (2f * r)) * 0.992f
        fun botU(p: V3) = 0.75f + (p.x / (2f * r)) * 0.496f
        fun botV(p: V3) = 0.50f + (p.z / (2f * r)) * 0.992f

        for (row in 0 until profile.lastIndex) {
            val lo = profile[row]
            val hi = profile[row + 1]
            val pLo = ringPts[row]
            val pHi = ringPts[row + 1]

            if (lo.rad == 0f) {
                val c = pLo[0]
                val n = V3(0f, -1f, 0f)
                val t = V3(1f, 0f, 0f)
                val cIdx = vertex(c, n, t, botU(c), botV(c))
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pHi[j]
                    val b = pHi[i]
                    triangle(
                        cIdx,
                        vertex(a, n, t, botU(a), botV(a)),
                        vertex(b, n, t, botU(b), botV(b))
                    )
                }
            } else if (hi.rad == 0f) {
                val c = pHi[0]
                val n = V3(0f, 1f, 0f)
                val t = V3(1f, 0f, 0f)
                val cIdx = vertex(c, n, t, topU(c), topV(c))
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]
                    val b = pLo[j]
                    triangle(
                        vertex(a, n, t, topU(a), topV(a)),
                        vertex(b, n, t, topU(b), topV(b)),
                        cIdx
                    )
                }
            } else {
                val isBottomFace = lo.flatFace < 0 && hi.flatFace < 0
                val isTopFace = lo.flatFace > 0 && hi.flatFace > 0

                // Analytical smooth axial normal slope for curved cylindrical rim & bevel shoulders
                val dr = hi.rad - lo.rad
                val dy = hi.y - lo.y
                val segLen = sqrt(dr * dr + dy * dy).coerceAtLeast(1e-7f)
                val nRad = dy / segLen
                val nY = -dr / segLen

                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]
                    val b = pLo[j]
                    val c = pHi[j]
                    val d = pHi[i]

                    if (isTopFace) {
                        val gn = (b - a).cross(d - a).unit()
                        val t = V3(1f, 0f, 0f)
                        quad(
                            vertex(a, gn, t, topU(a), topV(a)),
                            vertex(b, gn, t, topU(b), topV(b)),
                            vertex(c, gn, t, topU(c), topV(c)),
                            vertex(d, gn, t, topU(d), topV(d))
                        )
                    } else if (isBottomFace) {
                        val gn = (b - a).cross(d - a).unit()
                        val t = V3(1f, 0f, 0f)
                        quad(
                            vertex(a, gn, t, botU(a), botV(a)),
                            vertex(b, gn, t, botU(b), botV(b)),
                            vertex(c, gn, t, botU(c), botV(c)),
                            vertex(d, gn, t, botU(d), botV(d))
                        )
                    } else {
                        // Smooth radial normals on cylindrical edge & bevel shoulders -> silky liquid-metal
                        // cylindrical reflections on 14-layer coin stacks (zero flat polygonal edge stripes!)
                        val na = V3(nRad * cosA[i], nY, -nRad * sinA[i]).unit()
                        val nb = V3(nRad * cosA[j], nY, -nRad * sinA[j]).unit()
                        val ta = V3(-sinA[i], 0f, -cosA[i]).unit()
                        val tb = V3(-sinA[j], 0f, -cosA[j]).unit()
                        // Sample outer milled margin of the Obverse half (r = 0.986) for crisp metallic reeding
                        val rimU0 = 0.25f + 0.245f * cosA[i]
                        val rimV0 = 0.50f - 0.490f * sinA[i]
                        val rimU1 = 0.25f + 0.245f * cosA[j]
                        val rimV1 = 0.50f - 0.490f * sinA[j]
                        quad(
                            vertex(a, na, ta, rimU0, rimV0),
                            vertex(b, nb, tb, rimU1, rimV1),
                            vertex(c, nb, tb, rimU1, rimV1),
                            vertex(d, na, ta, rimU0, rimV0)
                        )
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. Candy Roll Stacked Metallic Coin Core (25 coins along local +X)
    // -------------------------------------------------------------------------

    fun buildCandyRollCoreMesh(engine: Engine): MeshData =
        buildCandyRollCoreRaw().upload(engine)

    internal fun buildCandyRollCoreRaw(): MedalRawMesh = buildRawMesh {
        val segments = 32
        val coinCount = 25
        val xMin = -CANDY_CORE_HALF_LEN
        val xMax = CANDY_CORE_HALF_LEN
        val rPeak = CANDY_CORE_RADIUS
        val rGroove = rPeak - 0.00062f
        val coinPitch = (xMax - xMin) / coinCount

        // Profile along +X: (x, radius) with recessed end-coin faces + 25 crisp coin ridges
        val profile = ArrayList<Pair<Float, Float>>(coinCount * 4 + 10)
        // Left end-coin recessed face + protective rim lip
        profile.add(xMin to 0.0f)
        profile.add(xMin to rPeak * 0.86f)
        profile.add(xMin to rPeak * 0.94f)
        profile.add((xMin + coinPitch * 0.14f) to rPeak)

        for (c in 0 until coinCount) {
            val cStart = xMin + c * coinPitch
            val cEnd = cStart + coinPitch
            if (c > 0) {
                profile.add((cStart + coinPitch * 0.14f) to rPeak)
            }
            profile.add((cEnd - coinPitch * 0.14f) to rPeak)
            if (c < coinCount - 1) {
                profile.add(cEnd to rGroove)
            }
        }

        // Right end-coin protective rim lip + recessed face
        profile.add(xMax to rPeak * 0.94f)
        profile.add(xMax to rPeak * 0.86f)
        profile.add(xMax to 0.0f)

        latheXProfile(segments = segments, profile = profile, smoothNormals = false)
    }

    // -------------------------------------------------------------------------
    // 3. Candy Roll Translucent Pleated Cellophane Wrapper (along local +X)
    // -------------------------------------------------------------------------

    fun buildCandyRollWrapperMesh(engine: Engine): MeshData =
        buildCandyRollWrapperRaw().upload(engine)

    internal fun buildCandyRollWrapperRaw(): MedalRawMesh = buildRawMesh {
        val segments = 64 // 8 smooth angular steps per flute across 8 ruffled pleats
        val flutes = 8
        val rBody = CANDY_WRAP_BODY_RADIUS // 0.0133f
        val rPinch = 0.0036f
        val xBody = 0.0235f
        val xPinch = 0.0255f
        val xTip = CANDY_WRAP_HALF_LEN // 0.0365f
        val rTipPeak = 0.0115f
        val wallThick = 0.00042f

        data class WrapStation(
            val x: Float,
            val baseR: Float,
            val pleatAmp: Float,
            val twistRad: Float,
            val isPole: Boolean = false,
            val hardCrease: Boolean = false
        )

        val stations = ArrayList<WrapStation>(52)

        fun addTail(sign: Float, reverse: Boolean) {
            val flareSteps = 10
            val list = ArrayList<WrapStation>(flareSteps + 14)

            if (!reverse) {
                list.add(WrapStation(sign * 0.0241f, 0.0124f, 0.00020f, 0.08f * sign))
                list.add(WrapStation(sign * 0.0248f, 0.0082f, 0.00035f, 0.22f * sign))
                list.add(WrapStation(sign * xPinch, rPinch, 0.00028f, 0.42f * sign))

                for (k in 1..flareSteps) {
                    val t = k.toFloat() / flareSteps
                    val ease = t * (1.28f - 0.28f * t)
                    val x = sign * (xPinch + (xTip - xPinch) * t)
                    val pleat = 0.00028f + 0.00152f * t * t
                    val baseR = (rPinch + (rTipPeak - rPinch - 0.00180f) * ease).coerceAtLeast(rPinch)
                    val twist = sign * (0.42f + 0.30f * t)
                    list.add(WrapStation(x, baseR, pleat, twist, hardCrease = (k == flareSteps)))
                }

                val tipBaseOuter = rTipPeak - 0.00180f
                val tipTwist = sign * 0.72f
                list.add(WrapStation(sign * (xTip - 0.00018f), tipBaseOuter - wallThick, 0.00145f, tipTwist, hardCrease = true))

                val innerSteps = 5
                for (k in innerSteps - 1 downTo 1) {
                    val t = k.toFloat() / innerSteps
                    val ease = t * (1.28f - 0.28f * t)
                    val x = sign * (xPinch + 0.0005f + (xTip - 0.00035f - (xPinch + 0.0005f)) * t)
                    val pleat = 0.00022f + 0.00118f * t * t
                    val outerBaseAtT = rPinch + (rTipPeak - rPinch - 0.00180f) * ease
                    val baseR = (outerBaseAtT - wallThick * (1.05f + 0.45f * (1f - t))).coerceAtLeast(0.0022f)
                    val twist = sign * (0.42f + 0.30f * t)
                    list.add(WrapStation(x, baseR, pleat, twist))
                }
                list.add(WrapStation(sign * (xPinch + 0.0003f), 0.0018f, 0.00010f, 0.42f * sign))
                list.add(WrapStation(sign * (xPinch + 0.0001f), 0.0f, 0.0f, 0.42f * sign, isPole = true))
                stations.addAll(list)
            } else {
                list.add(WrapStation(sign * (xPinch + 0.0001f), 0.0f, 0.0f, 0.42f * sign, isPole = true))
                list.add(WrapStation(sign * (xPinch + 0.0003f), 0.0018f, 0.00010f, 0.42f * sign))
                val innerSteps = 5
                for (k in 1 until innerSteps) {
                    val t = k.toFloat() / innerSteps
                    val ease = t * (1.28f - 0.28f * t)
                    val x = sign * (xPinch + 0.0005f + (xTip - 0.00035f - (xPinch + 0.0005f)) * t)
                    val pleat = 0.00022f + 0.00118f * t * t
                    val outerBaseAtT = rPinch + (rTipPeak - rPinch - 0.00180f) * ease
                    val baseR = (outerBaseAtT - wallThick * (1.05f + 0.45f * (1f - t))).coerceAtLeast(0.0022f)
                    val twist = sign * (0.42f + 0.30f * t)
                    list.add(WrapStation(x, baseR, pleat, twist))
                }
                val tipBaseOuter = rTipPeak - 0.00180f
                val tipTwist = sign * 0.72f
                list.add(WrapStation(sign * (xTip - 0.00018f), tipBaseOuter - wallThick, 0.00145f, tipTwist, hardCrease = true))

                for (k in flareSteps downTo 1) {
                    val t = k.toFloat() / flareSteps
                    val ease = t * (1.28f - 0.28f * t)
                    val x = sign * (xPinch + (xTip - xPinch) * t)
                    val pleat = 0.00028f + 0.00152f * t * t
                    val baseR = (rPinch + (rTipPeak - rPinch - 0.00180f) * ease).coerceAtLeast(rPinch)
                    val twist = sign * (0.42f + 0.30f * t)
                    list.add(WrapStation(x, baseR, pleat, twist, hardCrease = (k == flareSteps)))
                }
                list.add(WrapStation(sign * xPinch, rPinch, 0.00028f, 0.42f * sign))
                list.add(WrapStation(sign * 0.0248f, 0.0082f, 0.00035f, 0.22f * sign))
                list.add(WrapStation(sign * 0.0241f, 0.0124f, 0.00020f, 0.08f * sign))
                stations.addAll(list)
            }
        }

        addTail(sign = -1f, reverse = true)

        val bodySteps = 8
        for (k in 0..bodySteps) {
            val t = k.toFloat() / bodySteps
            val x = -xBody + (2f * xBody) * t
            stations.add(WrapStation(x, rBody, 0f, 0f))
        }

        addTail(sign = 1f, reverse = false)

        val rings = Array(stations.size) { row ->
            val st = stations[row]
            if (st.isPole) {
                arrayOf(V3(st.x, 0f, 0f))
            } else {
                Array(segments) { i ->
                    val theta = 2.0 * PI * i / segments
                    val rad = st.baseR + st.pleatAmp * cos(flutes * (theta - st.twistRad)).toFloat()
                    V3(st.x, rad * cos(theta).toFloat(), rad * sin(theta).toFloat())
                }
            }
        }

        // Compute smooth area-weighted per-ring vertex normals across non-crease bands so the glossy
        // cylindrical sleeve & ruffled cellophane pleats show continuous silky studio reflections!
        val smoothRingN = Array(stations.size) { row ->
            Array(if (stations[row].isPole) 1 else segments) { V3(0f, 0f, 0f) }
        }
        for (row in 0 until stations.lastIndex) {
            val stLo = stations[row]
            val stHi = stations[row + 1]
            if (stLo.isPole || stHi.isPole) continue
            val isCreaseBand = stLo.hardCrease && stHi.hardCrease
            if (isCreaseBand) continue
            val pLo = rings[row]
            val pHi = rings[row + 1]
            for (i in 0 until segments) {
                val j = (i + 1) % segments
                val a = pLo[i]; val b = pLo[j]; val c = pHi[j]; val d = pHi[i]
                val n1 = (b - a).cross(c - a)
                val n2 = (c - a).cross(d - a)
                smoothRingN[row][i] = smoothRingN[row][i] + n1 + n2
                smoothRingN[row][j] = smoothRingN[row][j] + n1
                smoothRingN[row + 1][j] = smoothRingN[row + 1][j] + n1 + n2
                smoothRingN[row + 1][i] = smoothRingN[row + 1][i] + n2
            }
        }
        for (row in stations.indices) {
            for (i in smoothRingN[row].indices) {
                if (smoothRingN[row][i].length() > 1e-9f) {
                    smoothRingN[row][i] = smoothRingN[row][i].unit()
                }
            }
        }

        for (row in 0 until stations.lastIndex) {
            val stLo = stations[row]
            val stHi = stations[row + 1]
            val pLo = rings[row]
            val pHi = rings[row + 1]
            val v0 = row.toFloat() / stations.lastIndex
            val v1 = (row + 1).toFloat() / stations.lastIndex
            val useCrease = stLo.hardCrease && stHi.hardCrease

            if (stLo.isPole) {
                val pole = pLo[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pHi[j]
                    val b = pHi[i]
                    val gn = (a - pole).cross(b - pole).unit()
                    val t = (a - b).unit()
                    triangle(
                        vertex(pole, gn, t, 0.5f, v0),
                        vertex(a, gn, t, (i + 1).toFloat() / segments, v1),
                        vertex(b, gn, t, i.toFloat() / segments, v1)
                    )
                }
            } else if (stHi.isPole) {
                val pole = pHi[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]
                    val b = pLo[j]
                    val gn = (b - a).cross(pole - a).unit()
                    val t = (b - a).unit()
                    triangle(
                        vertex(a, gn, t, i.toFloat() / segments, v0),
                        vertex(b, gn, t, (i + 1).toFloat() / segments, v0),
                        vertex(pole, gn, t, 0.5f, v1)
                    )
                }
            } else {
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]; val c = pHi[j]; val d = pHi[i]
                    val u0 = i.toFloat() / segments
                    val u1 = (i + 1).toFloat() / segments
                    val fn1 = (b - a).cross(c - a).unit()
                    val fn2 = (c - a).cross(d - a).unit()
                    val t1 = (b - a).unit()
                    val t2 = (c - d).unit()
                    fun pickN(sn: V3, fn: V3): V3 = if (!useCrease && sn.dot(fn) > 0.35f) sn else fn
                    val na1 = pickN(smoothRingN[row][i], fn1)
                    val nb1 = pickN(smoothRingN[row][j], fn1)
                    val nc1 = pickN(smoothRingN[row + 1][j], fn1)
                    triangle(
                        vertex(a, na1, t1, u0, v0),
                        vertex(b, nb1, t1, u1, v0),
                        vertex(c, nc1, t1, u1, v1)
                    )
                    val na2 = pickN(smoothRingN[row][i], fn2)
                    val nc2 = pickN(smoothRingN[row + 1][j], fn2)
                    val nd2 = pickN(smoothRingN[row + 1][i], fn2)
                    triangle(
                        vertex(a, na2, t2, u0, v0),
                        vertex(c, nc2, t2, u1, v1),
                        vertex(d, nd2, t2, u0, v1)
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4. Reciprocating Upper Stainless Pusher Table (local origin z = 0 front face!)
    // -------------------------------------------------------------------------

    fun buildStainlessPusherTableMesh(engine: Engine): MeshData =
        buildStainlessPusherTableRaw().upload(engine)

    internal fun buildStainlessPusherTableRaw(): MedalRawMesh = buildRawMesh {
        // Exact MedalWorld contract:
        // x in [-0.206, +0.206], y in [0.0005, 0.036], z in [-0.255, 0.0]
        // Single chamfered stainless steel slab with crisp front pushing nose bevel catching overhead light!
        brushedStainlessSlab(
            xMin = -0.206f,
            xMax = 0.206f,
            yMin = 0.0005f,
            yMax = 0.036f,
            zMin = -0.255f,
            zMax = 0.0f,
            bevelX = 0.0014f,
            bevelY = 0.0018f,
            bevelZ = 0.0018f
        )
    }

    // -------------------------------------------------------------------------
    // 5. Lower Stationary Brushed Stainless Playfield Deck (top y = 0.0f)
    // -------------------------------------------------------------------------

    fun buildLowerStainlessDeckMesh(engine: Engine): MeshData =
        buildLowerStainlessDeckRaw().upload(engine)

    internal fun buildLowerStainlessDeckRaw(): MedalRawMesh = buildRawMesh {
        // Exact MedalWorld contract:
        // Top surface y = 0.0f, x in [-0.205, +0.205], z in [-0.140, +0.168]
        brushedStainlessSlab(
            xMin = -0.205f,
            xMax = 0.205f,
            yMin = -0.016f,
            yMax = 0.0f,
            zMin = -0.140f,
            zMax = 0.168f,
            bevelX = 0.0010f,
            bevelY = 0.0012f,
            bevelZ = 0.0012f
        )
    }

    // -------------------------------------------------------------------------
    // 6. Front Brushed Stainless Apron Wall & 4 Machined Phillips Screws
    // -------------------------------------------------------------------------

    fun buildFrontStainlessApronAndScrewsMesh(engine: Engine): MeshData =
        buildFrontStainlessApronAndScrewsRaw().upload(engine)

    fun buildFrontApronPlateMesh(engine: Engine): MeshData =
        buildFrontApronPlateRaw().upload(engine)

    fun buildFrontApronScrewsMesh(engine: Engine): MeshData =
        buildFrontApronScrewsRaw().upload(engine)

    internal fun buildFrontApronPlateRaw(): MedalRawMesh = buildRawMesh {
        val xMin = -0.208f
        val xMax = 0.208f
        val bX = 0.0012f
        val bY = 0.0012f

        brushedStainlessSlab(
            xMin = xMin,
            xMax = xMax,
            yMin = -0.048f,
            yMax = -0.0015f,
            zMin = 0.156f,
            zMax = 0.168f,
            bevelX = bX,
            bevelY = bY,
            bevelZ = 0.0010f
        )

        val apronProfileYZ = listOf(
            V2(-0.110f, 0.148f),
            V2(-0.110f, 0.159f),
            V2(-0.047f, 0.167f),
            V2(-0.047f, 0.156f)
        )
        extrudeProfileAlongX(
            profileYZ = apronProfileYZ,
            xMin = xMin + 0.001f,
            xMax = xMax - 0.001f,
            bevelX = 0.0010f,
            bevelYZ = 0.0008f
        )
    }

    internal fun buildFrontApronScrewsRaw(): MedalRawMesh = buildRawMesh {
        val screwXs = floatArrayOf(-0.165f, -0.055f, 0.055f, 0.165f)
        val screwY = -0.018f
        for (sx in screwXs) {
            phillipsScrewZ(
                cx = sx,
                cy = screwY,
                zBase = 0.1672f,
                zCrown = 0.1704f,
                outerR = 0.0044f
            )
        }
    }

    internal fun buildFrontStainlessApronAndScrewsRaw(): MedalRawMesh = buildRawMesh {
        val xMin = -0.208f
        val xMax = 0.208f
        val bX = 0.0012f
        val bY = 0.0012f

        brushedStainlessSlab(
            xMin = xMin,
            xMax = xMax,
            yMin = -0.048f,
            yMax = -0.0015f,
            zMin = 0.156f,
            zMax = 0.168f,
            bevelX = bX,
            bevelY = bY,
            bevelZ = 0.0010f
        )

        val apronProfileYZ = listOf(
            V2(-0.110f, 0.148f),
            V2(-0.110f, 0.159f),
            V2(-0.047f, 0.167f),
            V2(-0.047f, 0.156f)
        )
        extrudeProfileAlongX(
            profileYZ = apronProfileYZ,
            xMin = xMin + 0.001f,
            xMax = xMax - 0.001f,
            bevelX = 0.0010f,
            bevelYZ = 0.0008f
        )

        val screwXs = floatArrayOf(-0.165f, -0.055f, 0.055f, 0.165f)
        val screwY = -0.018f
        for (sx in screwXs) {
            phillipsScrewZ(
                cx = sx,
                cy = screwY,
                zBase = 0.1672f,
                zCrown = 0.1704f,
                outerR = 0.0044f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 7. Golden-Amber Front Lip Strip & Side Guard Trim Rails
    // -------------------------------------------------------------------------

    fun buildGoldEdgeTrimRailsMesh(engine: Engine): MeshData =
        buildGoldEdgeTrimRailsRaw().upload(engine)

    internal fun buildGoldEdgeTrimRailsRaw(): MedalRawMesh = buildRawMesh {
        // 7a. Front top-lip golden-amber trim strip running flush along the drop edge (zMax = 0.1692m)
        beveledBox(
            xMin = -0.208f, xMax = 0.208f,
            yMin = -0.0072f, yMax = -0.0006f,
            zMin = 0.1666f, zMax = 0.1692f,
            bevel = 0.0008f
        )

        // 7b. Left & right flush anodized gold side-lip trim rails hugging the open side-gutter drop edge
        //     (strictly <= y = -0.0006 so coins draining into |x| > 0.205 side gutters never visually clip,
        //      stopping cleanly at zMax = 0.1662 behind the front lip strip to avoid coincident edges!)
        for (sign in listOf(-1f, 1f)) {
            val ax0 = 0.2045f
            val ax1 = 0.2080f
            beveledBox(
                xMin = if (sign < 0f) -ax1 else ax0,
                xMax = if (sign < 0f) -ax0 else ax1,
                yMin = -0.0072f, yMax = -0.0006f,
                zMin = -0.140f, zMax = 0.1662f,
                bevel = 0.0009f
            )
            // Upper rear-side gold accent rails seated flush against the |x| = 0.215 cabinet walls
            val wx0 = 0.2090f
            val wx1 = 0.2150f
            beveledBox(
                xMin = if (sign < 0f) -wx1 else wx0,
                xMax = if (sign < 0f) -wx0 else wx1,
                yMin = 0.0365f, yMax = 0.0445f,
                zMin = -0.2275f, zMax = -0.065f,
                bevel = 0.0010f
            )
        }

        // 7c. Lower backboard sill gold trim bar (sits cleanly above the pusher table at y = 0.0365..0.0430)
        beveledBox(
            xMin = -0.215f, xMax = 0.215f,
            yMin = 0.0365f, yMax = 0.0430f,
            zMin = -0.236f, zMax = -0.228f,
            bevel = 0.0010f
        )

        // 7d. Upper marquee header gold accent bar framing the top of the backboard
        beveledBox(
            xMin = -0.215f, xMax = 0.215f,
            yMin = 0.246f, yMax = 0.253f,
            zMin = -0.236f, zMax = -0.224f,
            bevel = 0.0012f
        )
    }

    // -------------------------------------------------------------------------
    // 8. Dual Angled Clear Acrylic Coin Entry Chutes (seamless single-piece U-channel)
    // -------------------------------------------------------------------------

    fun buildAcrylicCoinChutesMesh(engine: Engine): MeshData =
        buildAcrylicCoinChutesRaw().upload(engine)

    internal fun buildAcrylicCoinChutesRaw(): MedalRawMesh = buildRawMesh {
        // Left chute: (-0.205, 0.172, -0.030) -> (-0.105, 0.088, -0.110)
        // Right chute: (+0.205, 0.172, -0.030) -> (+0.105, 0.088, -0.110)
        for (sign in listOf(-1f, 1f)) {
            val pStart = V3(sign * 0.205f, 0.172f, -0.030f)
            val pEnd = V3(sign * 0.105f, 0.088f, -0.110f)
            buildSingleAcrylicChute(pStart, pEnd)
        }
    }

    private fun MedalMeshBuilder.buildSingleAcrylicChute(pStart: V3, pEnd: V3) {
        val fwd = (pEnd - pStart).unit()
        // Side axis perpendicular to fwd and world +Y; up points upward (+Y) perpendicular to chute floor
        val side = fwd.cross(V3(0f, 1f, 0f)).unit()
        val up = side.cross(fwd).unit()

        // Single continuous non-overlapping 12-vertex closed U-channel cross-section in (side, up)
        // Zero internal seams so optical transparent acrylic renders crystal-clean!
        val hwOut = 0.0120f
        val hwIn = 0.0076f
        val floorBot = -0.0042f
        val floorTop = 0.0000f
        val railTop = 0.0168f
        val c = 0.0009f // chamfered polished acrylic edge

        // Strictly CCW cross-section in (side, up) when viewed along +fwd (right-handed: side x up = +fwd!)
        // Wait: check cross product!
        // side = fwd x +Y => side x fwd = +Y_proj = up => side x up = -fwd!
        // Let right = up x fwd (so right x up = fwd -> standard right-handed (right, up, fwd)!).
        val right = up.cross(fwd).unit()

        val uPoly = listOf(
            V2(-hwOut + c, floorBot),          // 0: outer bottom-left chamfer
            V2(hwOut - c, floorBot),           // 1: outer bottom-right chamfer
            V2(hwOut, floorBot + c),           // 2: outer right lower edge
            V2(hwOut, railTop - c),            // 3: outer right upper edge
            V2(hwOut - c, railTop),            // 4: right rail outer top
            V2(hwIn + c, railTop),             // 5: right rail inner top
            V2(hwIn, railTop - c),             // 6: right rail inner wall top
            V2(hwIn, floorTop),                // 7: channel floor right corner
            V2(-hwIn, floorTop),               // 8: channel floor left corner
            V2(-hwIn, railTop - c),            // 9: left rail inner wall top
            V2(-hwIn - c, railTop),            // 10: left rail inner top
            V2(-hwOut + c, railTop),           // 11: left rail outer top
            V2(-hwOut, railTop - c),           // 12: outer left upper edge
            V2(-hwOut, floorBot + c)           // 13: outer left lower edge
        )

        // Extrude cleanly from pStart to pEnd in 6 longitudinal segments (slight gentle entry flare at start)
        val steps = 6
        val nPoly = uPoly.size
        val rings = Array(steps + 1) { s ->
            val t = s.toFloat() / steps
            val center = pStart + (pEnd - pStart) * t
            // Subtle flared entry opening over first 18% of chute length so medals feed smoothly
            val flare = if (t < 0.18f) 1f + 0.14f * ((0.18f - t) / 0.18f) else 1f
            Array(nPoly) { k ->
                val pt = uPoly[k]
                center + right * (pt.x * flare) + up * pt.y
            }
        }

        // Side faces along extrusion: for CCW poly in (right, up) with +fwd extrusion,
        // going a = ring[s][k], b = ring[s][kn], c = ring[s+1][kn], d = ring[s+1][k]:
        // (b - a) is along +polyTangent, (d - a) is along +fwd -> (b - a) x (d - a) points OUTWARD!
        // Let's verify on bottom edge (k=0 -> k=1): (b-a) = +right, (d-a) = +fwd.
        // (+right) x (+fwd) = -up! OUTWARD!!
        for (s in 0 until steps) {
            val rA = rings[s]
            val rB = rings[s + 1]
            val v0 = s.toFloat() / steps
            val v1 = (s + 1).toFloat() / steps
            for (k in 0 until nPoly) {
                val kn = (k + 1) % nPoly
                val u0 = k.toFloat() / nPoly
                val u1 = (k + 1).toFloat() / nPoly
                val gn = (rA[kn] - rA[k]).cross(rB[k] - rA[k]).unit()
                val tg = (rB[k] - rA[k]).unit()
                quad(
                    vertex(rA[k], gn, tg, u0, v0),
                    vertex(rA[kn], gn, tg, u1, v0),
                    vertex(rB[kn], gn, tg, u1, v1),
                    vertex(rB[k], gn, tg, u0, v1)
                )
            }
        }

        // Exact convex-partition triangulation of the 14-vertex concave U-channel polygon for both end caps!
        // Partitioned into 3 clean non-overlapping quads/fans:
        // Floor bar: (0, 1, 2, 7, 8, 13) -> indices [0,1,2], [0,2,7], [0,7,8], [0,8,13]
        // Right wall: (2, 3, 4, 5, 6, 7) -> indices [2,3,4], [2,4,5], [2,5,6], [2,6,7]
        // Left wall: (8, 9, 10, 11, 12, 13) -> indices [8,9,10], [8,10,11], [8,11,12], [8,12,13]
        val capTris = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(0, 2, 7), intArrayOf(0, 7, 8), intArrayOf(0, 8, 13),
            intArrayOf(2, 3, 4), intArrayOf(2, 4, 5), intArrayOf(2, 5, 6), intArrayOf(2, 6, 7),
            intArrayOf(8, 9, 10), intArrayOf(8, 10, 11), intArrayOf(8, 11, 12), intArrayOf(8, 12, 13)
        )

        // Start cap (-fwd normal -> reverse CCW winding)
        val nStart = fwd * -1f
        val rStart = rings.first()
        for (tri in capTris) {
            val p0 = rStart[tri[0]]
            val p1 = rStart[tri[2]]
            val p2 = rStart[tri[1]]
            triangle(
                vertex(p0, nStart, right, 0f, 0f),
                vertex(p1, nStart, right, 1f, 0f),
                vertex(p2, nStart, right, 0.5f, 1f)
            )
        }
        // End cap (+fwd normal -> forward CCW winding)
        val nEnd = fwd
        val rEnd = rings.last()
        for (tri in capTris) {
            val p0 = rEnd[tri[0]]
            val p1 = rEnd[tri[1]]
            val p2 = rEnd[tri[2]]
            triangle(
                vertex(p0, nEnd, right, 0f, 0f),
                vertex(p1, nEnd, right, 1f, 0f),
                vertex(p2, nEnd, right, 0.5f, 1f)
            )
        }
    }

    // -------------------------------------------------------------------------
    // 9. Machined Steel Chute Clamp Hinges, Wall Brackets & Bolt Heads
    // -------------------------------------------------------------------------

    fun buildChuteMetalClampsMesh(engine: Engine): MeshData =
        buildChuteMetalClampsRaw().upload(engine)

    internal fun buildChuteMetalClampsRaw(): MedalRawMesh = buildRawMesh {
        for (sign in listOf(-1f, 1f)) {
            val pStart = V3(sign * 0.205f, 0.172f, -0.030f)
            val pEnd = V3(sign * 0.105f, 0.088f, -0.110f)
            val fwd = (pEnd - pStart).unit()
            val side = fwd.cross(V3(0f, 1f, 0f)).unit()
            val up = side.cross(fwd).unit()
            val right = up.cross(fwd).unit()

            // 9a. Wall-mounted stainless flange plate anchored flush against the white side wall (x = ±0.215)
            val wxMin = if (sign < 0f) -0.2155f else 0.2078f
            val wxMax = if (sign < 0f) -0.2078f else 0.2155f
            beveledBox(
                xMin = wxMin, xMax = wxMax,
                yMin = 0.152f, yMax = 0.194f,
                zMin = -0.052f, zMax = -0.008f,
                bevel = 0.0012f
            )

            // 4 machined mounting hex/button bolt bosses on the wall flange plate
            val boltXBase = if (sign < 0f) -0.2078f else 0.2078f
            val boltXTip = if (sign < 0f) -0.2048f else 0.2048f
            for (by in floatArrayOf(0.160f, 0.186f)) {
                for (bz in floatArrayOf(-0.044f, -0.016f)) {
                    cylinderAlongX(
                        xMin = min(boltXBase, boltXTip),
                        xMax = max(boltXBase, boltXTip),
                        cy = by,
                        cz = bz,
                        r = 0.0028f,
                        segments = 12
                    )
                }
            }

            // 9b. Machined CNC swivel hinge knuckle & vertical pivot barrel gripping the chute entry root
            cylinderAlongY(
                cx = sign * 0.2035f,
                cz = -0.028f,
                yMin = 0.156f,
                yMax = 0.188f,
                r = 0.0054f,
                segments = 20
            )
            // Twin clevis hinge ears bridging wall flange to swivel barrel
            for (ey in floatArrayOf(0.161f, 0.183f)) {
                beveledBox(
                    xMin = if (sign < 0f) -0.212f else 0.200f,
                    xMax = if (sign < 0f) -0.200f else 0.212f,
                    yMin = ey - 0.0032f, yMax = ey + 0.0032f,
                    zMin = -0.036f, zMax = -0.020f,
                    bevel = 0.0008f
                )
            }

            // Iconic arcade chute-angle adjustment lever shaft + spherical grip knob below swivel knuckle!
            val leverRoot = V3(sign * 0.204f, 0.156f, -0.026f)
            val leverTip = V3(sign * 0.214f, 0.128f, +0.012f)
            val leverDir = (leverTip - leverRoot).unit()
            val leverSide = leverDir.cross(V3(0f, 1f, 0f)).unit()
            val leverUp = leverSide.cross(leverDir).unit()
            val leverRight = leverUp.cross(leverDir).unit()
            val leverLen = (leverTip - leverRoot).length()
            orientedBeveledBox(
                center = (leverRoot + leverTip) * 0.5f,
                axisX = leverRight,
                axisY = leverUp,
                axisZ = leverDir,
                halfX = 0.0020f,
                halfY = 0.0020f,
                halfZ = leverLen * 0.5f,
                bevel = 0.0007f
            )
            // Sculpted rounded lever tip knob
            val knobR = 0.0052f
            latheYProfile(
                cx = leverTip.x,
                cz = leverTip.z,
                segments = 16,
                profile = listOf(
                    0.0000f to (leverTip.y - knobR),
                    knobR * 0.72f to (leverTip.y - knobR * 0.68f),
                    knobR to leverTip.y,
                    knobR * 0.72f to (leverTip.y + knobR * 0.68f),
                    0.0000f to (leverTip.y + knobR)
                )
            )

            // 9c. Twin machined steel U-clamp straps hugging the acrylic chute at t = 0.15 and t = 0.45
            for (tClamp in floatArrayOf(0.15f, 0.45f)) {
                val cPos = pStart + (pEnd - pStart) * tClamp
                val halfLen = 0.0068f
                // Underside steel saddle plate
                orientedBeveledBox(
                    center = cPos + up * -0.0058f,
                    axisX = right,
                    axisY = up,
                    axisZ = fwd,
                    halfX = 0.0148f,
                    halfY = 0.0018f,
                    halfZ = halfLen,
                    bevel = 0.00045f
                )
                // Left & right machined clamp cheeks + proud clamping bolt heads
                for (sSide in listOf(-1f, 1f)) {
                    orientedBeveledBox(
                        center = cPos + right * (sSide * 0.0138f) + up * 0.0046f,
                        axisX = right,
                        axisY = up,
                        axisZ = fwd,
                        halfX = 0.0018f,
                        halfY = 0.0092f,
                        halfZ = halfLen,
                        bevel = 0.00045f
                    )
                    // Machined cylindrical clamp bolt boss projecting outward from each cheek
                    orientedBeveledBox(
                        center = cPos + right * (sSide * 0.0168f) + up * 0.0072f,
                        axisX = right,
                        axisY = up,
                        axisZ = fwd,
                        halfX = 0.0018f,
                        halfY = 0.0028f,
                        halfZ = 0.0028f,
                        bevel = 0.0007f
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 10. White-Ivory Arcade Cabinet Side Walls, Canopy Header & Control Deck
    // -------------------------------------------------------------------------

    fun buildCabinetWallsAndDeckMesh(engine: Engine): MeshData =
        buildCabinetWallsAndDeckRaw().upload(engine)

    fun buildCabinetStripedSideWallsMesh(engine: Engine): MeshData =
        buildCabinetStripedSideWallsRaw().upload(engine)

    fun buildCabinetPlainShellMesh(engine: Engine): MeshData =
        buildCabinetPlainShellRaw().upload(engine)

    private fun MedalMeshBuilder.emitStripedSideWalls() {
        val wallProfileYZ = listOf(
            V2(-0.155f, -0.250f),
            V2(-0.155f, 0.250f),
            V2(-0.100f, 0.250f),
            V2(-0.088f, 0.180f),
            V2(0.030f, 0.140f),
            V2(0.245f, 0.030f),
            V2(0.265f, 0.015f),
            V2(0.265f, -0.250f)
        )
        for (sign in listOf(-1f, 1f)) {
            val x0 = if (sign < 0f) -0.224f else 0.215f
            val x1 = if (sign < 0f) -0.215f else 0.224f
            extrudeProfileAlongX(
                profileYZ = wallProfileYZ,
                xMin = x0,
                xMax = x1,
                bevelX = 0.0014f,
                bevelYZ = 0.0014f,
                flipCapV = false
            )
        }
    }

    private fun MedalMeshBuilder.emitPlainWhiteShell() {
        // Rear cabinet structural enclosure spine behind the backboard (z in [-0.256, -0.244])
        beveledBox(
            xMin = -0.224f, xMax = 0.224f,
            yMin = -0.155f, yMax = 0.265f,
            zMin = -0.256f, zMax = -0.244f,
            bevel = 0.0018f
        )

        // Slim rear header cap flush over the backboard (zMax = -0.222 leaves "V-ZONE MEDAL" 100% unobstructed!)
        beveledBox(
            xMin = -0.224f, xMax = 0.224f,
            yMin = 0.252f, yMax = 0.266f,
            zMin = -0.246f, zMax = -0.222f,
            bevel = 0.0018f
        )

        // Lower cabinet structural floor plate beneath the lower deck and payout bay
        beveledBox(
            xMin = -0.224f, xMax = 0.224f,
            yMin = -0.155f, yMax = -0.140f,
            zMin = -0.246f, zMax = 0.252f,
            bevel = 0.0016f
        )

        // Front control deck left & right white-ivory consoles flanking the central payout trough
        for (sign in listOf(-1f, 1f)) {
            val x0 = if (sign < 0f) -0.215f else 0.132f
            val x1 = if (sign < 0f) -0.132f else 0.215f
            beveledBox(
                xMin = x0, xMax = x1,
                yMin = -0.140f, yMax = -0.098f,
                zMin = 0.168f, zMax = 0.252f,
                bevel = 0.0022f
            )

            cylinderAlongY(
                cx = sign * 0.172f,
                cz = 0.215f,
                yMin = -0.100f,
                yMax = -0.093f,
                r = 0.0215f,
                segments = 24
            )
        }

        // Front lower lip apron spanning beneath the payout trough mouth
        beveledBox(
            xMin = -0.215f, xMax = 0.215f,
            yMin = -0.155f, yMax = -0.134f,
            zMin = 0.242f, zMax = 0.254f,
            bevel = 0.0016f
        )

        // Twin white-ivory angled 7-segment LED display bezel pods flanking the front console lip
        for (sign in listOf(-1f, 1f)) {
            val cx = sign * 0.172f
            beveledBox(
                xMin = cx - 0.032f, xMax = cx + 0.032f,
                yMin = -0.100f, yMax = -0.088f,
                zMin = 0.172f, zMax = 0.190f,
                bevel = 0.0015f
            )
        }
    }

    internal fun buildCabinetStripedSideWallsRaw(): MedalRawMesh = buildRawMesh {
        emitStripedSideWalls()
    }

    internal fun buildCabinetPlainShellRaw(): MedalRawMesh = buildRawMesh {
        emitPlainWhiteShell()
    }

    internal fun buildCabinetWallsAndDeckRaw(): MedalRawMesh = buildRawMesh {
        emitStripedSideWalls()
        emitPlainWhiteShell()
    }

    // -------------------------------------------------------------------------
    // 11. Warm Walnut-Wood Outer Side Cheek Moldings (x ~ ±0.228..±0.238)
    // -------------------------------------------------------------------------

    fun buildWoodSideCheeksMesh(engine: Engine): MeshData =
        buildWoodSideCheeksRaw().upload(engine)

    internal fun buildWoodSideCheeksRaw(): MedalRawMesh = buildRawMesh {
        // Warm walnut-wood outer cheek moldings flanking the white arcade cabinet walls (|x| in [0.224, 0.238],
        // outer silhouette matching MedalWorld kOuterWallHalfWidth = 0.238!)
        val cheekProfileYZ = listOf(
            V2(-0.158f, -0.258f),
            V2(-0.158f, 0.256f),
            V2(-0.098f, 0.256f),
            V2(-0.082f, 0.184f),
            V2(0.036f, 0.146f),
            V2(0.248f, 0.036f),
            V2(0.272f, 0.018f),
            V2(0.272f, -0.258f)
        )
        for (sign in listOf(-1f, 1f)) {
            val x0 = if (sign < 0f) -0.238f else 0.224f
            val x1 = if (sign < 0f) -0.224f else 0.238f
            extrudeProfileAlongX(
                profileYZ = cheekProfileYZ,
                xMin = x0,
                xMax = x1,
                bevelX = 0.0032f,
                bevelYZ = 0.0032f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 12. Twin Gleaming Stainless Medal Hoppers & START Checker Gate Frame
    // -------------------------------------------------------------------------

    fun buildStainlessHoppersMesh(engine: Engine): MeshData =
        buildStainlessHoppersRaw().upload(engine)

    internal fun buildStainlessHoppersRaw(): MedalRawMesh = buildRawMesh {
        // 12a. Twin stainless steel medal hoppers centered at (±0.105, 0.215, -0.165) projecting from backboard
        for (sign in listOf(-1f, 1f)) {
            val cx = sign * 0.105f

            // Rectangular brushed stainless backboard mounting collar flange (z in [-0.236, -0.224])
            beveledBox(
                xMin = cx - 0.029f, xMax = cx + 0.029f,
                yMin = 0.188f, yMax = 0.244f,
                zMin = -0.236f, zMax = -0.224f,
                bevel = 0.0018f
            )

            // 4 corner chrome mounting bolt studs on each hopper flange
            for (bx in floatArrayOf(cx - 0.022f, cx + 0.022f)) {
                for (by in floatArrayOf(0.195f, 0.237f)) {
                    cylinderAlongZ(
                        cx = bx,
                        cy = by,
                        zMin = -0.225f,
                        zMax = -0.221f,
                        r = 0.0026f,
                        segments = 12
                    )
                }
            }

            // Sloped cylindrical stainless medal payout hopper nozzle centered around (cx, 0.215, -0.165)
            val pBack = V3(cx, 0.224f, -0.226f)
            val pFront = V3(cx, 0.204f, -0.136f)
            buildHopperBarrel(pBack, pFront, rOuter = 0.0215f, rFlange = 0.0245f, rInner = 0.0155f)
        }

        // 12b. Sleek low-profile chrome START/CHANCE coin-entry slot guide bracket flush against backboard
        //      (compact profile leaves backboard "START" & "JACKPOT" artwork 100% crisp and unobstructed!)
        for (sign in listOf(-1f, 1f)) {
            val x0 = if (sign < 0f) -0.031f else 0.025f
            val x1 = if (sign < 0f) -0.025f else 0.031f
            beveledBox(
                xMin = x0, xMax = x1,
                yMin = 0.088f, yMax = 0.110f,
                zMin = -0.236f, zMax = -0.214f,
                bevel = 0.0010f
            )
        }
        // Thin machined chrome lower coin-catcher sill beneath checker throat
        beveledBox(
            xMin = -0.031f, xMax = 0.031f,
            yMin = 0.084f, yMax = 0.089f,
            zMin = -0.236f, zMax = -0.212f,
            bevel = 0.0009f
        )
    }

    private fun MedalMeshBuilder.buildHopperBarrel(
        pBack: V3,
        pFront: V3,
        rOuter: Float,
        rFlange: Float,
        rInner: Float
    ) {
        val fwd = (pFront - pBack).unit()
        val len = (pFront - pBack).length()
        val ref = if (abs(fwd.y) < 0.92f) V3(0f, 1f, 0f) else V3(1f, 0f, 0f)
        val right = ref.cross(fwd).unit()
        val up = fwd.cross(right).unit()
        val segments = 28

        // Closed watertight barrel profile with recessed dark payout throat at the front snout!
        // (s along fwd in [0..len], radius)
        val profile = listOf(
            0.000f to 0.000f,
            0.000f to rOuter * 0.96f,
            0.002f to rOuter,
            (len - 0.014f) to rOuter,
            (len - 0.011f) to rFlange,
            (len - 0.002f) to rFlange,
            len to (rFlange - 0.002f),
            len to (rInner + 0.002f),
            (len - 0.002f) to rInner,
            (len - 0.022f) to rInner,
            (len - 0.024f) to 0.000f
        )

        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }

        val rings = Array(profile.size) { row ->
            val (s, rad) = profile[row]
            val c = pBack + fwd * s
            if (rad == 0f) {
                arrayOf(c)
            } else {
                Array(segments) { i ->
                    c + right * (rad * cosA[i]) + up * (rad * sinA[i])
                }
            }
        }

        // Check winding: right x up = fwd -> ring(i -> i+1) runs CCW when viewed from +fwd!
        for (row in 0 until profile.lastIndex) {
            val r0 = profile[row].second
            val r1 = profile[row + 1].second
            val pLo = rings[row]
            val pHi = rings[row + 1]
            val v0 = row.toFloat() / profile.lastIndex
            val v1 = (row + 1).toFloat() / profile.lastIndex

            if (r0 == 0f) {
                val pole = pLo[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pHi[j]; val b = pHi[i]
                    val gn = (a - pole).cross(b - pole).unit()
                    val tg = (a - b).unit()
                    triangle(
                        vertex(pole, gn, tg, 0.5f, v0),
                        vertex(a, gn, tg, (i + 1).toFloat() / segments, v1),
                        vertex(b, gn, tg, i.toFloat() / segments, v1)
                    )
                }
            } else if (r1 == 0f) {
                val pole = pHi[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]
                    val gn = (b - a).cross(pole - a).unit()
                    val tg = (b - a).unit()
                    triangle(
                        vertex(a, gn, tg, i.toFloat() / segments, v0),
                        vertex(b, gn, tg, (i + 1).toFloat() / segments, v0),
                        vertex(pole, gn, tg, 0.5f, v1)
                    )
                }
            } else {
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]; val c = pHi[j]; val d = pHi[i]
                    val gn = (b - a).cross(d - a).unit()
                    val tg = (b - a).unit()
                    val u0 = i.toFloat() / segments
                    val u1 = (i + 1).toFloat() / segments
                    quad(
                        vertex(a, gn, tg, u0, v0),
                        vertex(b, gn, tg, u1, v0),
                        vertex(c, gn, tg, u1, v1),
                        vertex(d, gn, tg, u0, v1)
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 13. Backboard Artwork Plate (z = -0.236f, exact front-face UV0 [0..1]!)
    // -------------------------------------------------------------------------

    fun buildBackboardPlateMesh(engine: Engine): MeshData =
        buildBackboardPlateRaw().upload(engine)

    internal fun buildBackboardPlateRaw(): MedalRawMesh = buildRawMesh {
        // Exact coordinate contract:
        // Front artwork face sits at z = -0.236f, x in [-0.215, +0.215], y in [0.036, 0.250]
        // Thin watertight beveled plate (z in [-0.244, -0.236]) with exact front UV0 in [0..1]!
        val xMin = -0.215f
        val xMax = 0.215f
        val yMin = 0.036f
        val yMax = 0.250f
        val zBack = -0.244f
        val zFront = -0.236f
        val bevel = 0.0014f

        val xSpan = xMax - xMin
        val ySpan = yMax - yMin
        fun uAt(x: Float) = ((x - xMin) / xSpan).coerceIn(0f, 1f)
        fun vAt(y: Float) = ((y - yMin) / ySpan).coerceIn(0f, 1f)

        // Exact front planar artwork face at z = zFront (inset by tiny 0.0014m bevel around rim)
        // Wait: preserve exact full [-0.215..+0.215] x [0.036..0.250] bounds on the front bezel shoulder
        // while mapping UV0 [0..1] smoothly across the entire front face + front chamfer!
        val rBack = arrayOf(
            V3(xMin + bevel, yMin + bevel, zBack),
            V3(xMax - bevel, yMin + bevel, zBack),
            V3(xMax - bevel, yMax - bevel, zBack),
            V3(xMin + bevel, yMax - bevel, zBack)
        )
        val rMidBack = arrayOf(
            V3(xMin, yMin, zBack + bevel),
            V3(xMax, yMin, zBack + bevel),
            V3(xMax, yMax, zBack + bevel),
            V3(xMin, yMax, zBack + bevel)
        )
        val rMidFront = arrayOf(
            V3(xMin, yMin, zFront - bevel),
            V3(xMax, yMin, zFront - bevel),
            V3(xMax, yMax, zFront - bevel),
            V3(xMin, yMax, zFront - bevel)
        )
        val rFront = arrayOf(
            V3(xMin + bevel, yMin + bevel, zFront),
            V3(xMax - bevel, yMin + bevel, zFront),
            V3(xMax - bevel, yMax - bevel, zFront),
            V3(xMin + bevel, yMax - bevel, zFront)
        )

        // Back cap (-Z outward)
        val nBack = V3(0f, 0f, -1f)
        val tBack = V3(-1f, 0f, 0f)
        quad(
            vertex(rBack[0], nBack, tBack, 1f, 0f),
            vertex(rBack[3], nBack, tBack, 1f, 1f),
            vertex(rBack[2], nBack, tBack, 0f, 1f),
            vertex(rBack[1], nBack, tBack, 0f, 0f)
        )

        // Perimeter bands (back chamfer -> side wall -> front chamfer)
        val rings = arrayOf(rBack, rMidBack, rMidFront, rFront)
        for (band in 0 until rings.lastIndex) {
            val lo = rings[band]
            val hi = rings[band + 1]
            for (k in 0 until 4) {
                val kn = (k + 1) % 4
                val a = lo[k]; val b = lo[kn]; val c = hi[kn]; val d = hi[k]
                val gn = (b - a).cross(d - a).unit()
                val tg = V3(1f, 0f, 0f)
                quad(
                    vertex(a, gn, tg, uAt(a.x), vAt(a.y)),
                    vertex(b, gn, tg, uAt(b.x), vAt(b.y)),
                    vertex(c, gn, tg, uAt(c.x), vAt(c.y)),
                    vertex(d, gn, tg, uAt(d.x), vAt(d.y))
                )
            }
        }

        // Front artwork display face (+Z outward, exact tangent T = +X, B = +Y, UV0 in [0..1])
        val nFront = V3(0f, 0f, 1f)
        val tFront = V3(1f, 0f, 0f)
        quad(
            vertex(rFront[0], nFront, tFront, uAt(rFront[0].x), vAt(rFront[0].y)),
            vertex(rFront[1], nFront, tFront, uAt(rFront[1].x), vAt(rFront[1].y)),
            vertex(rFront[2], nFront, tFront, uAt(rFront[2].x), vAt(rFront[2].y)),
            vertex(rFront[3], nFront, tFront, uAt(rFront[3].x), vAt(rFront[3].y))
        )
    }

    // -------------------------------------------------------------------------
    // 14. Auxiliary: Dark Lower Payout Trough & 7-Segment Display Bezels
    // -------------------------------------------------------------------------

    fun buildPayoutTroughMesh(engine: Engine): MeshData =
        buildPayoutTroughRaw().upload(engine)

    internal fun buildPayoutTroughRaw(): MedalRawMesh = buildRawMesh {
        // Raised brushed-aluminum payout catch trough aligned 1:1 with kPayoutTrayFloorY = -0.112f
        // so paid-out silver medals bounce, settle, and gleam clearly right inside the visible tray!
        // Basin floor (bottom at -0.140, coin-catch top surface at exact y = -0.112f)
        beveledBox(
            xMin = -0.132f, xMax = 0.132f,
            yMin = -0.140f, yMax = -0.112f,
            zMin = 0.168f, zMax = 0.245f,
            bevel = 0.0014f
        )
        // Rear angled catch backstop wall
        beveledBox(
            xMin = -0.132f, xMax = 0.132f,
            yMin = -0.135f, yMax = -0.095f,
            zMin = 0.168f, zMax = 0.176f,
            bevel = 0.0014f
        )
        // Front curved coin-scoop retainer lip (keeps settled resting medals neatly inside tray)
        beveledBox(
            xMin = -0.132f, xMax = 0.132f,
            yMin = -0.135f, yMax = -0.095f,
            zMin = 0.236f, zMax = 0.245f,
            bevel = 0.0018f
        )
        // Left & right trough interior side cheeks
        for (sign in listOf(-1f, 1f)) {
            val x0 = if (sign < 0f) -0.132f else 0.123f
            val x1 = if (sign < 0f) -0.123f else 0.132f
            beveledBox(
                xMin = x0, xMax = x1,
                yMin = -0.135f, yMax = -0.095f,
                zMin = 0.172f, zMax = 0.245f,
                bevel = 0.0014f
            )
            // Dark recessed 7-segment display window bezels sitting on the front console deck
            val cx = sign * 0.172f
            beveledBox(
                xMin = cx - 0.026f, xMax = cx + 0.026f,
                yMin = -0.090f, yMax = -0.085f,
                zMin = 0.174f, zMax = 0.188f,
                bevel = 0.0008f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 15. Auxiliary: Compact Illuminated CHANCE Bar & Left/Right `投入` Button Caps
    // -------------------------------------------------------------------------

    fun buildCheckerAndButtonLedsMesh(engine: Engine): MeshData =
        buildCheckerAndButtonLedsRaw().upload(engine)

    fun buildCheckerLedOnlyMesh(engine: Engine): MeshData =
        buildCheckerLedOnlyRaw().upload(engine)

    fun buildInsertButtonCapMesh(engine: Engine, isRight: Boolean): MeshData =
        buildInsertButtonCapRaw(isRight).upload(engine)

    /**
     * 12 lathe-turned machined brass backboard guide pegs synced 1:1 with C++20 `MedalWorld::pegs_`
     * so coins dropping from the acrylic chutes visibly clink and bounce off real 3D brass pins!
     */
    fun buildBackboardBrassPegsMesh(engine: Engine): MeshData =
        buildBackboardBrassPegsRaw().upload(engine)

    internal fun buildBackboardBrassPegsRaw(): MedalRawMesh = buildRawMesh {
        val pegs = arrayOf(
            -0.095f to 0.194f, -0.048f to 0.190f, +0.048f to 0.190f, +0.095f to 0.194f,
            -0.072f to 0.160f, -0.034f to 0.156f, +0.034f to 0.156f, +0.072f to 0.160f,
            -0.096f to 0.124f, -0.056f to 0.122f, +0.056f to 0.122f, +0.096f to 0.124f
        )
        val zBack = -0.236f
        val zTip = -0.214f
        val segments = 16
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }
        for ((px, py) in pegs) {
            val profile = listOf(
                zBack to 0.0f,
                zBack to 0.0044f,
                (zBack + 0.0018f) to 0.0046f,
                (zBack + 0.0024f) to 0.0030f,
                (zTip - 0.0032f) to 0.0032f,
                (zTip - 0.0014f) to 0.0036f,
                (zTip - 0.0004f) to 0.0026f,
                zTip to 0.0f
            )
            val rings = Array(profile.size) { row ->
                val (z, rad) = profile[row]
                if (rad == 0f) arrayOf(V3(px, py, z))
                else Array(segments) { i -> V3(px + rad * cosA[i], py + rad * sinA[i], z) }
            }
            emitLatheRings(rings, segments, profile.map { it.second == 0f })
        }
    }

    /**
     * Physical recessed gloss-black acrylic 7-segment LED display panel mounted flush along the
     * front console lip directly above the lower payout tray (`x in [-0.128, +0.128]`), angled
     * cleanly upward toward the player with exact front-face UV0 `[0..1]` for live red LED digits!
     */
    fun buildLedConsoleStripMesh(engine: Engine): MeshData =
        buildLedConsoleStripRaw().upload(engine)

    internal fun buildLedConsoleStripRaw(): MedalRawMesh = buildRawMesh {
        val xMin = -0.128f
        val xMax = 0.128f
        val yBot = -0.0955f
        val yTop = -0.0795f
        val zBot = 0.1755f
        val zTop = 0.1682f
        val thick = 0.0038f

        // Compute outward display-face normal facing up-forward (+Y, +Z)
        val upVec = V3(0f, yTop - yBot, zTop - zBot).unit()
        val rightVec = V3(1f, 0f, 0f)
        val faceN = rightVec.cross(upVec).unit() // +Y/+Z outward normal!

        val f0 = V3(xMin, yBot, zBot)
        val f1 = V3(xMax, yBot, zBot)
        val f2 = V3(xMax, yTop, zTop)
        val f3 = V3(xMin, yTop, zTop)
        val b0 = f0 - faceN * thick
        val b1 = f1 - faceN * thick
        val b2 = f2 - faceN * thick
        val b3 = f3 - faceN * thick

        // Front live 7-segment LED glass face (Filament flipUV=true maps vertex v=1->0 Bitmap top, v=0->1 Bitmap bottom!)
        quad(
            vertex(f0, faceN, rightVec, 0f, 0f),
            vertex(f1, faceN, rightVec, 1f, 0f),
            vertex(f2, faceN, rightVec, 1f, 1f),
            vertex(f3, faceN, rightVec, 0f, 1f)
        )
        // Back face (-faceN)
        val backN = faceN * -1f
        quad(
            vertex(b0, backN, rightVec, 0f, 1f),
            vertex(b3, backN, rightVec, 0f, 0f),
            vertex(b2, backN, rightVec, 1f, 0f),
            vertex(b1, backN, rightVec, 1f, 1f)
        )
        // 4 watertight perimeter bevel cheeks
        val fRing = arrayOf(f0, f1, f2, f3)
        val bRing = arrayOf(b0, b1, b2, b3)
        for (k in 0 until 4) {
            val kn = (k + 1) % 4
            val a = bRing[k]; val b = bRing[kn]; val c = fRing[kn]; val d = fRing[k]
            val gn = (b - a).cross(d - a).unit()
            val tg = (b - a).unit()
            quad(
                vertex(a, gn, tg, 0f, 0f),
                vertex(b, gn, tg, 1f, 0f),
                vertex(c, gn, tg, 1f, 1f),
                vertex(d, gn, tg, 0f, 1f)
            )
        }
    }

    internal fun buildCheckerLedOnlyRaw(): MedalRawMesh = buildRawMesh {
        beveledBox(
            xMin = -0.026f, xMax = 0.026f,
            yMin = 0.109f, yMax = 0.114f,
            zMin = -0.235f, zMax = -0.214f,
            bevel = 0.0009f
        )
        for (sign in listOf(-1f, 1f)) {
            beveledBox(
                xMin = if (sign < 0f) -0.030f else 0.025f,
                xMax = if (sign < 0f) -0.025f else 0.030f,
                yMin = 0.092f, yMax = 0.106f,
                zMin = -0.218f, zMax = -0.213f,
                bevel = 0.0007f
            )
        }
    }

    internal fun buildInsertButtonCapRaw(isRight: Boolean): MedalRawMesh = buildRawMesh {
        val sign = if (isRight) 1f else -1f
        val cx = sign * 0.172f
        val cz = 0.215f
        val segments = 24
        val r = 0.0172f
        val profile = listOf(
            0.0000f to -0.0940f,
            r * 0.96f to -0.0940f,
            r to -0.0928f,
            r to -0.0884f,
            r * 0.88f to -0.0862f,
            r * 0.56f to -0.0848f,
            0.0000f to -0.0842f
        )
        latheYProfile(cx = cx, cz = cz, segments = segments, profile = profile)
    }

    internal fun buildCheckerAndButtonLedsRaw(): MedalRawMesh = buildRawMesh {
        // 15a. Sleek low-profile illuminated CHANCE indicator strip right beneath the START label
        beveledBox(
            xMin = -0.026f, xMax = 0.026f,
            yMin = 0.109f, yMax = 0.114f,
            zMin = -0.235f, zMax = -0.214f,
            bevel = 0.0009f
        )
        // Subtle twin side sensor LEDs on the compact chrome checker cheeks
        for (sign in listOf(-1f, 1f)) {
            beveledBox(
                xMin = if (sign < 0f) -0.030f else 0.025f,
                xMax = if (sign < 0f) -0.025f else 0.030f,
                yMin = 0.092f, yMax = 0.106f,
                zMin = -0.218f, zMax = -0.213f,
                bevel = 0.0007f
            )
        }

        // 15b. Illuminated blue/silver domed left & right `投入` arcade pushbutton caps
        for (sign in listOf(-1f, 1f)) {
            val cx = sign * 0.172f
            val cz = 0.215f
            val segments = 24
            val r = 0.0172f
            val profile = listOf(
                0.0000f to -0.0940f,
                r * 0.96f to -0.0940f,
                r to -0.0928f,
                r to -0.0884f,
                r * 0.88f to -0.0862f,
                r * 0.56f to -0.0848f,
                0.0000f to -0.0842f
            )
            latheYProfile(cx = cx, cz = cz, segments = segments, profile = profile)
        }
    }
}

// =============================================================================
// Internal Geometry Kernel (strictly watertight, exact TBN quaternions)
// =============================================================================

private data class V2(val x: Float, val y: Float)

private data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3(x * s, y * s, z * s)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun length() = sqrt(x * x + y * y + z * z)
    fun unit(): V3 {
        val l = length()
        return if (l > 1e-9f) this * (1f / l) else V3(0f, 1f, 0f)
    }
}

private data class TbnQuat(val x: Float, val y: Float, val z: Float, val w: Float)

/**
 * Converts a tangent vector `t` and outward surface normal `n` into a Filament right-handed
 * unit tangent-frame quaternion `(qx, qy, qz, qw)` with `qw >= 0` so:
 * `rot(q, +X) = T`, `rot(q, +Y) = B = N × T`, `rot(q, +Z) = N`.
 */
private fun tbnToTangentQuat(tIn: V3, nIn: V3): TbnQuat {
    val n = nIn.unit()
    var tx = tIn.x - n.x * tIn.dot(n)
    var ty = tIn.y - n.y * tIn.dot(n)
    var tz = tIn.z - n.z * tIn.dot(n)
    var tLen = sqrt(tx * tx + ty * ty + tz * tz)
    if (tLen < 1e-5f) {
        val fb = if (abs(n.x) < 0.9f) V3(1f, 0f, 0f) else V3(0f, 1f, 0f)
        val dotFb = fb.dot(n)
        tx = fb.x - n.x * dotFb
        ty = fb.y - n.y * dotFb
        tz = fb.z - n.z * dotFb
        tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-8f)
    }
    val t = V3(tx / tLen, ty / tLen, tz / tLen)
    val b = n.cross(t).unit()

    // Rotation matrix columns = [t, b, n]
    val m00 = t.x; val m01 = b.x; val m02 = n.x
    val m10 = t.y; val m11 = b.y; val m12 = n.y
    val m20 = t.z; val m21 = b.z; val m22 = n.z

    val trace = m00 + m11 + m22
    val qx: Float
    val qy: Float
    val qz: Float
    val qw: Float
    if (trace > 0f) {
        val s = sqrt(trace + 1f) * 2f
        qw = 0.25f * s
        qx = (m21 - m12) / s
        qy = (m02 - m20) / s
        qz = (m10 - m01) / s
    } else if (m00 > m11 && m00 > m22) {
        val s = sqrt((1f + m00 - m11 - m22).coerceAtLeast(1e-8f)) * 2f
        qw = (m21 - m12) / s
        qx = 0.25f * s
        qy = (m01 + m10) / s
        qz = (m02 + m20) / s
    } else if (m11 > m22) {
        val s = sqrt((1f + m11 - m00 - m22).coerceAtLeast(1e-8f)) * 2f
        qw = (m02 - m20) / s
        qx = (m01 + m10) / s
        qy = 0.25f * s
        qz = (m12 + m21) / s
    } else {
        val s = sqrt((1f + m22 - m00 - m11).coerceAtLeast(1e-8f)) * 2f
        qw = (m10 - m01) / s
        qx = (m02 + m20) / s
        qy = (m12 + m21) / s
        qz = 0.25f * s
    }
    val qLen = sqrt(qx * qx + qy * qy + qz * qz + qw * qw).coerceAtLeast(1e-8f)
    val sign = if (qw < 0f) -1f else 1f
    return TbnQuat(sign * qx / qLen, sign * qy / qLen, sign * qz / qLen, sign * qw / qLen)
}

private inline fun buildRawMesh(block: MedalMeshBuilder.() -> Unit): MedalRawMesh =
    MedalMeshBuilder().apply(block).toRawMesh()

private class MedalMeshBuilder {
    private var vertices = FloatArray(MedalRawMesh.FLOATS_PER_VERTEX * 256)
    private var indices = IntArray(768)
    private var vertexCount = 0
    private var indexCount = 0
    private var minX = Float.POSITIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var minZ = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY
    private var maxZ = Float.NEGATIVE_INFINITY

    fun vertex(p: V3, n: V3, t: V3, u: Float, v: Float): Int {
        minX = min(minX, p.x)
        minY = min(minY, p.y)
        minZ = min(minZ, p.z)
        maxX = max(maxX, p.x)
        maxY = max(maxY, p.y)
        maxZ = max(maxZ, p.z)
        val q = tbnToTangentQuat(t, n)
        var i = vertexCount * MedalRawMesh.FLOATS_PER_VERTEX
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
        if (indexCount + 3 > indices.size) indices = indices.copyOf(indices.size * 2)
        indices[indexCount++] = a
        indices[indexCount++] = b
        indices[indexCount++] = c
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        triangle(a, b, c)
        triangle(a, c, d)
    }

    /**
     * Watertight beveled rectangular slab whose UVs and tangents are aligned horizontally along `+X`
     * so fine linear brushed stainless steel hairlines run cleanly left-to-right across every deck and face.
     */
    fun brushedStainlessSlab(
        xMin: Float, xMax: Float,
        yMin: Float, yMax: Float,
        zMin: Float, zMax: Float,
        bevelX: Float,
        bevelY: Float,
        bevelZ: Float
    ) {
        val bx = min(bevelX, (xMax - xMin) * 0.25f).coerceAtLeast(1e-4f)
        val by = min(bevelY, (yMax - yMin) * 0.25f).coerceAtLeast(1e-4f)
        val bz = min(bevelZ, (zMax - zMin) * 0.25f).coerceAtLeast(1e-4f)
        val xSpan = (xMax - xMin).coerceAtLeast(1e-5f)
        val ySpan = (yMax - yMin).coerceAtLeast(1e-5f)
        val zSpan = (zMax - zMin).coerceAtLeast(1e-5f)

        // 4 concentric rings in (x, z) stacked along Y from yMin -> yMax (strictly CCW viewed from +Y!)
        // In (X, Z) looking down from +Y: +X is right, -Z is up.
        // So CCW order is: (xMin, zMax) -> (xMax, zMax) -> (xMax, zMin) -> (xMin, zMin)!
        fun ringXZ(x0: Float, x1: Float, z0: Float, z1: Float, y: Float): Array<V3> = arrayOf(
            V3(x0, y, z1), // 0: front-left
            V3(x1, y, z1), // 1: front-right
            V3(x1, y, z0), // 2: back-right
            V3(x0, y, z0)  // 3: back-left
        )

        val r0 = ringXZ(xMin + bx, xMax - bx, zMin + bz, zMax - bz, yMin)
        val r1 = ringXZ(xMin, xMax, zMin, zMax, yMin + by)
        val r2 = ringXZ(xMin, xMax, zMin, zMax, yMax - by)
        val r3 = ringXZ(xMin + bx, xMax - bx, zMin + bz, zMax - bz, yMax)

        // Bottom cap (-Y normal, T = +X)
        val nBot = V3(0f, -1f, 0f)
        val tX = V3(1f, 0f, 0f)
        quad(
            vertex(r0[0], nBot, tX, (r0[0].x - xMin) / xSpan, (r0[0].z - zMin) / zSpan),
            vertex(r0[3], nBot, tX, (r0[3].x - xMin) / xSpan, (r0[3].z - zMin) / zSpan),
            vertex(r0[2], nBot, tX, (r0[2].x - xMin) / xSpan, (r0[2].z - zMin) / zSpan),
            vertex(r0[1], nBot, tX, (r0[1].x - xMin) / xSpan, (r0[1].z - zMin) / zSpan)
        )

        // Side & chamfer bands: r0 -> r1 -> r2 -> r3
        // Check winding on front edge (k=0 -> k=1): a=(xMin, y0, zMax), b=(xMax, y0, zMax), d=(xMin, y1, zMax)
        // (b-a) = +X, (d-a) = +Y => (+X) x (+Y) = +Z (OUTWARD!)
        val rings = arrayOf(r0, r1, r2, r3)
        for (band in 0 until rings.lastIndex) {
            val lo = rings[band]
            val hi = rings[band + 1]
            for (k in 0 until 4) {
                val kn = (k + 1) % 4
                val a = lo[k]; val b = lo[kn]; val c = hi[kn]; val d = hi[k]
                val gn = (b - a).cross(d - a).unit()
                val tg = (b - a).unit()
                val isXEdge = (k == 0 || k == 2)
                fun uCoord(p: V3) = if (isXEdge) (p.x - xMin) / xSpan else (p.z - zMin) / zSpan
                fun vCoord(p: V3) = (p.y - yMin) / ySpan
                quad(
                    vertex(a, gn, tg, uCoord(a), vCoord(a)),
                    vertex(b, gn, tg, uCoord(b), vCoord(b)),
                    vertex(c, gn, tg, uCoord(c), vCoord(c)),
                    vertex(d, gn, tg, uCoord(d), vCoord(d))
                )
            }
        }

        // Top deck cap (+Y normal, T = +X, B = -Z) -> horizontal brushed stainless grain runs left-to-right!
        val nTop = V3(0f, 1f, 0f)
        quad(
            vertex(r3[0], nTop, tX, (r3[0].x - xMin) / xSpan, 1f - (r3[0].z - zMin) / zSpan),
            vertex(r3[1], nTop, tX, (r3[1].x - xMin) / xSpan, 1f - (r3[1].z - zMin) / zSpan),
            vertex(r3[2], nTop, tX, (r3[2].x - xMin) / xSpan, 1f - (r3[2].z - zMin) / zSpan),
            vertex(r3[3], nTop, tX, (r3[3].x - xMin) / xSpan, 1f - (r3[3].z - zMin) / zSpan)
        )
    }

    /** Watertight beveled axis-aligned box. */
    fun beveledBox(
        xMin: Float, xMax: Float,
        yMin: Float, yMax: Float,
        zMin: Float, zMax: Float,
        bevel: Float
    ) {
        brushedStainlessSlab(xMin, xMax, yMin, yMax, zMin, zMax, bevel, bevel, bevel)
    }

    /** Watertight beveled box oriented in an arbitrary right-handed frame `(axisX, axisY, axisZ)`. */
    fun orientedBeveledBox(
        center: V3,
        axisX: V3,
        axisY: V3,
        axisZ: V3,
        halfX: Float,
        halfY: Float,
        halfZ: Float,
        bevel: Float
    ) {
        val bx = min(bevel, halfX * 0.35f).coerceAtLeast(1e-4f)
        val by = min(bevel, halfY * 0.35f).coerceAtLeast(1e-4f)
        val bz = min(bevel, halfZ * 0.35f).coerceAtLeast(1e-4f)

        fun pt(lx: Float, ly: Float, lz: Float) =
            center + axisX * lx + axisY * ly + axisZ * lz

        fun ringXZ(hx: Float, hz: Float, ly: Float) = arrayOf(
            pt(-hx, ly, hz),
            pt(hx, ly, hz),
            pt(hx, ly, -hz),
            pt(-hx, ly, -hz)
        )

        val r0 = ringXZ(halfX - bx, halfZ - bz, -halfY)
        val r1 = ringXZ(halfX, halfZ, -halfY + by)
        val r2 = ringXZ(halfX, halfZ, halfY - by)
        val r3 = ringXZ(halfX - bx, halfZ - bz, halfY)

        val nBot = axisY * -1f
        quad(
            vertex(r0[0], nBot, axisX, 0f, 0f),
            vertex(r0[3], nBot, axisX, 0f, 1f),
            vertex(r0[2], nBot, axisX, 1f, 1f),
            vertex(r0[1], nBot, axisX, 1f, 0f)
        )

        val rings = arrayOf(r0, r1, r2, r3)
        for (band in 0 until rings.lastIndex) {
            val lo = rings[band]
            val hi = rings[band + 1]
            for (k in 0 until 4) {
                val kn = (k + 1) % 4
                val a = lo[k]; val b = lo[kn]; val c = hi[kn]; val d = hi[k]
                val gn = (b - a).cross(d - a).unit()
                val tg = (b - a).unit()
                quad(
                    vertex(a, gn, tg, 0f, 0f),
                    vertex(b, gn, tg, 1f, 0f),
                    vertex(c, gn, tg, 1f, 1f),
                    vertex(d, gn, tg, 0f, 1f)
                )
            }
        }

        val nTop = axisY
        quad(
            vertex(r3[0], nTop, axisX, 0f, 0f),
            vertex(r3[1], nTop, axisX, 1f, 0f),
            vertex(r3[2], nTop, axisX, 1f, 1f),
            vertex(r3[3], nTop, axisX, 0f, 1f)
        )
    }

    /**
     * Watertight beveled extrusion along X (`xMin..xMax`) of a 2D polygon in `(y, z)` coordinates
     * (`V2(y, z)` ordered CCW when viewed from `+X`, i.e., signed area in `(Y, Z)` > 0).
     * Supports arbitrary simple (including non-convex L/cabinet-cheek) polygons cleanly via ear-clipping!
     */
    fun extrudeProfileAlongX(
        profileYZ: List<V2>,
        xMin: Float,
        xMax: Float,
        bevelX: Float,
        bevelYZ: Float,
        flipCapV: Boolean = false
    ) {
        val n = profileYZ.size
        require(n >= 3 && xMax > xMin)
        // Ensure strictly CCW orientation in (Y, Z) viewed from +X (Y × Z = +X)
        var signedArea2 = 0.0
        for (i in 0 until n) {
            val a = profileYZ[i]
            val b = profileYZ[(i + 1) % n]
            signedArea2 += a.x.toDouble() * b.y.toDouble() - b.x.toDouble() * a.y.toDouble()
        }
        val poly = if (signedArea2 >= 0.0) profileYZ else profileYZ.reversed()

        val bx = min(bevelX, (xMax - xMin) * 0.30f).coerceAtLeast(1e-4f)
        val bYZ = bevelYZ.coerceAtLeast(1e-4f)

        // Compute inward-inset ring for crisp chamfered outer cabinet edges (safe on concave corners too!)
        val inner = Array(n) { i ->
            val prev = poly[(i + n - 1) % n]
            val curr = poly[i]
            val next = poly[(i + 1) % n]
            val e0x = curr.x - prev.x; val e0y = curr.y - prev.y
            val l0 = sqrt(e0x * e0x + e0y * e0y).coerceAtLeast(1e-6f)
            val d0x = e0x / l0; val d0y = e0y / l0
            val e1x = next.x - curr.x; val e1y = next.y - curr.y
            val l1 = sqrt(e1x * e1x + e1y * e1y).coerceAtLeast(1e-6f)
            val d1x = e1x / l1; val d1y = e1y / l1
            // Inward left normals for CCW polygon
            val n0x = -d0y; val n0y = d0x
            val n1x = -d1y; val n1y = d1x
            val mx = n0x + n1x; val my = n0y + n1y
            val mLen = sqrt(mx * mx + my * my)
            val off = if (mLen > 1e-4f) {
                val ux = mx / mLen; val uy = my / mLen
                val cosHalf = (ux * n0x + uy * n0y).coerceIn(0.45f, 1.0f)
                val step = min(bYZ / cosHalf, min(l0, l1) * 0.25f)
                V2(curr.x + ux * step, curr.y + uy * step)
            } else {
                V2(curr.x + n0x * bYZ, curr.y + n0y * bYZ)
            }
            off
        }

        val r0 = Array(n) { i -> V3(xMin, inner[i].x, inner[i].y) }
        val r1 = Array(n) { i -> V3(xMin + bx, poly[i].x, poly[i].y) }
        val r2 = Array(n) { i -> V3(xMax - bx, poly[i].x, poly[i].y) }
        val r3 = Array(n) { i -> V3(xMax, inner[i].x, inner[i].y) }

        var yMinB = Float.POSITIVE_INFINITY; var yMaxB = Float.NEGATIVE_INFINITY
        var zMinB = Float.POSITIVE_INFINITY; var zMaxB = Float.NEGATIVE_INFINITY
        for (p in poly) {
            yMinB = min(yMinB, p.x); yMaxB = max(yMaxB, p.x)
            zMinB = min(zMinB, p.y); zMaxB = max(zMaxB, p.y)
        }
        val ySpan = (yMaxB - yMinB).coerceAtLeast(1e-5f)
        val zSpan = (zMaxB - zMinB).coerceAtLeast(1e-5f)
        val xSpan = (xMax - xMin).coerceAtLeast(1e-5f)

        // Side & chamfer bands: r0 -> r1 -> r2 -> r3 along +X
        // Check: a = lo[i], b = lo[j], d = hi[i].
        // (b - a) = +polyTangent in (Y,Z), (d - a) = +X.
        // Wait: (+polyTangent) x (+X) points OUTWARD! Let's check:
        // On bottom edge going +Y: (+Y) x (+X) = -Z (OUTWARD for CCW in Y,Z!).
        val rings = arrayOf(r0, r1, r2, r3)
        for (band in 0 until rings.lastIndex) {
            val lo = rings[band]
            val hi = rings[band + 1]
            for (i in 0 until n) {
                val j = (i + 1) % n
                val a = lo[i]; val b = lo[j]; val c = hi[j]; val d = hi[i]
                val gn = (b - a).cross(d - a).unit()
                val tg = V3(1f, 0f, 0f)
                quad(
                    vertex(a, gn, tg, (a.x - xMin) / xSpan, (a.y - yMinB) / ySpan),
                    vertex(b, gn, tg, (b.x - xMin) / xSpan, (b.y - yMinB) / ySpan),
                    vertex(c, gn, tg, (c.x - xMin) / xSpan, (c.y - yMinB) / ySpan),
                    vertex(d, gn, tg, (d.x - xMin) / xSpan, (d.y - yMinB) / ySpan)
                )
            }
        }

        // Ear-clipping triangulation of the inner cap polygon for guaranteed zero self-overlap on concave profiles
        val capTris = triangulateCcwPolygon(inner.toList())

        fun capV(y: Float): Float {
            val raw = (y - yMinB) / ySpan
            return if (flipCapV) 1f - raw else raw
        }

        // Left cap at x = xMin (-X outward -> reverse winding)
        val nLeft = V3(-1f, 0f, 0f)
        val tLeft = V3(0f, 0f, 1f)
        for (tri in capTris) {
            val p0 = r0[tri[0]]; val p1 = r0[tri[2]]; val p2 = r0[tri[1]]
            triangle(
                vertex(p0, nLeft, tLeft, (p0.z - zMinB) / zSpan, capV(p0.y)),
                vertex(p1, nLeft, tLeft, (p1.z - zMinB) / zSpan, capV(p1.y)),
                vertex(p2, nLeft, tLeft, (p2.z - zMinB) / zSpan, capV(p2.y))
            )
        }
        // Right cap at x = xMax (+X outward -> forward CCW winding)
        val nRight = V3(1f, 0f, 0f)
        val tRight = V3(0f, 0f, -1f)
        for (tri in capTris) {
            val p0 = r3[tri[0]]; val p1 = r3[tri[1]]; val p2 = r3[tri[2]]
            triangle(
                vertex(p0, nRight, tRight, (p0.z - zMinB) / zSpan, capV(p0.y)),
                vertex(p1, nRight, tRight, (p1.z - zMinB) / zSpan, capV(p1.y)),
                vertex(p2, nRight, tRight, (p2.z - zMinB) / zSpan, capV(p2.y))
            )
        }
    }

    /** Standard ear-clipping triangulator for simple strictly-CCW 2D polygons. */
    private fun triangulateCcwPolygon(pts: List<V2>): List<IntArray> {
        val remaining = MutableList(pts.size) { it }
        val tris = ArrayList<IntArray>(pts.size - 2)

        fun cross2(a: V2, b: V2, c: V2): Float =
            (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

        fun pointInTri(p: V2, a: V2, b: V2, c: V2): Boolean {
            val c1 = cross2(a, b, p)
            val c2 = cross2(b, c, p)
            val c3 = cross2(c, a, p)
            return c1 >= -1e-7f && c2 >= -1e-7f && c3 >= -1e-7f
        }

        var guard = pts.size * pts.size
        while (remaining.size > 3 && guard-- > 0) {
            var clipped = false
            val m = remaining.size
            for (i in 0 until m) {
                val iPrev = remaining[(i + m - 1) % m]
                val iCurr = remaining[i]
                val iNext = remaining[(i + 1) % m]
                val a = pts[iPrev]; val b = pts[iCurr]; val c = pts[iNext]
                if (cross2(a, b, c) <= 1e-9f) continue
                var containsOther = false
                for (j in 0 until m) {
                    val idx = remaining[j]
                    if (idx == iPrev || idx == iCurr || idx == iNext) continue
                    if (pointInTri(pts[idx], a, b, c)) {
                        containsOther = true
                        break
                    }
                }
                if (!containsOther) {
                    tris.add(intArrayOf(iPrev, iCurr, iNext))
                    remaining.removeAt(i)
                    clipped = true
                    break
                }
            }
            if (!clipped) break
        }
        if (remaining.size == 3) {
            tris.add(intArrayOf(remaining[0], remaining[1], remaining[2]))
        }
        return tris
    }

    /**
     * Watertight lathe around the local +X axis (`y = r cos θ`, `z = r sin θ`, CCW from +X).
     * `profile` is ordered from `xMin` to `xMax` with `(x, radius)` pairs starting & ending at `r = 0`.
     */
    fun latheXProfile(
        segments: Int,
        profile: List<Pair<Float, Float>>,
        smoothNormals: Boolean = false
    ) {
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }

        val rings = Array(profile.size) { row ->
            val (x, rad) = profile[row]
            if (rad == 0f) {
                arrayOf(V3(x, 0f, 0f))
            } else {
                Array(segments) { i ->
                    V3(x, rad * cosA[i], rad * sinA[i])
                }
            }
        }

        // Optional analytical outward lathe normals (-dr, +dx) when smoothNormals == true
        val ringNormals = if (smoothNormals) {
            Array(profile.size) { row ->
                when (row) {
                    0 -> Pair(-1f, 0f)
                    profile.lastIndex -> Pair(1f, 0f)
                    else -> {
                        val (xp, rp) = profile[row - 1]
                        val (xc, rc) = profile[row]
                        val (xn, rn) = profile[row + 1]
                        val d1x = xc - xp; val d1r = rc - rp
                        val d2x = xn - xc; val d2r = rn - rc
                        val l1 = sqrt(d1x * d1x + d1r * d1r).coerceAtLeast(1e-9f)
                        val l2 = sqrt(d2x * d2x + d2r * d2r).coerceAtLeast(1e-9f)
                        val nx = -d1r / l1 - d2r / l2
                        val nr = d1x / l1 + d2x / l2
                        val nl = sqrt(nx * nx + nr * nr).coerceAtLeast(1e-9f)
                        Pair(nx / nl, nr / nl)
                    }
                }
            }
        } else null

        for (row in 0 until profile.lastIndex) {
            val r0 = profile[row].second
            val r1 = profile[row + 1].second
            val pLo = rings[row]
            val pHi = rings[row + 1]
            val v0 = row.toFloat() / profile.lastIndex
            val v1 = (row + 1).toFloat() / profile.lastIndex

            if (r0 == 0f) {
                val pole = pLo[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pHi[j]; val b = pHi[i]
                    val gn = (a - pole).cross(b - pole).unit()
                    val tg = (a - b).unit()
                    triangle(
                        vertex(pole, gn, tg, 0.5f, v0),
                        vertex(a, gn, tg, (i + 1).toFloat() / segments, v1),
                        vertex(b, gn, tg, i.toFloat() / segments, v1)
                    )
                }
            } else if (r1 == 0f) {
                val pole = pHi[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]
                    val gn = (b - a).cross(pole - a).unit()
                    val tg = (b - a).unit()
                    triangle(
                        vertex(a, gn, tg, i.toFloat() / segments, v0),
                        vertex(b, gn, tg, (i + 1).toFloat() / segments, v0),
                        vertex(pole, gn, tg, 0.5f, v1)
                    )
                }
            } else {
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]; val c = pHi[j]; val d = pHi[i]
                    val u0 = i.toFloat() / segments
                    val u1 = (i + 1).toFloat() / segments
                    val tg = (b - a).unit()
                    if (ringNormals != null) {
                        val (nx0, nr0) = ringNormals[row]
                        val (nx1, nr1) = ringNormals[row + 1]
                        val na = V3(nx0, nr0 * cosA[i], nr0 * sinA[i]).unit()
                        val nb = V3(nx0, nr0 * cosA[j], nr0 * sinA[j]).unit()
                        val nc = V3(nx1, nr1 * cosA[j], nr1 * sinA[j]).unit()
                        val nd = V3(nx1, nr1 * cosA[i], nr1 * sinA[i]).unit()
                        quad(
                            vertex(a, na, tg, u0, v0),
                            vertex(b, nb, tg, u1, v0),
                            vertex(c, nc, tg, u1, v1),
                            vertex(d, nd, tg, u0, v1)
                        )
                    } else {
                        val gn = (b - a).cross(d - a).unit()
                        quad(
                            vertex(a, gn, tg, u0, v0),
                            vertex(b, gn, tg, u1, v0),
                            vertex(c, gn, tg, u1, v1),
                            vertex(d, gn, tg, u0, v1)
                        )
                    }
                }
            }
        }
    }

    /** Watertight lathe around an axis parallel to +Y at `(cx, cz)`, `(radius, y)` bottom-to-top. */
    fun latheYProfile(
        cx: Float,
        cz: Float,
        segments: Int,
        profile: List<Pair<Float, Float>>
    ) {
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }

        val rings = Array(profile.size) { row ->
            val (rad, y) = profile[row]
            if (rad == 0f) {
                arrayOf(V3(cx, y, cz))
            } else {
                Array(segments) { i ->
                    V3(cx + rad * cosA[i], y, cz - rad * sinA[i])
                }
            }
        }

        for (row in 0 until profile.lastIndex) {
            val r0 = profile[row].first
            val r1 = profile[row + 1].first
            val pLo = rings[row]
            val pHi = rings[row + 1]
            val v0 = row.toFloat() / profile.lastIndex
            val v1 = (row + 1).toFloat() / profile.lastIndex

            if (r0 == 0f) {
                val pole = pLo[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pHi[j]; val b = pHi[i]
                    val gn = (a - pole).cross(b - pole).unit()
                    val tg = (a - b).unit()
                    triangle(
                        vertex(pole, gn, tg, 0.5f, v0),
                        vertex(a, gn, tg, (i + 1).toFloat() / segments, v1),
                        vertex(b, gn, tg, i.toFloat() / segments, v1)
                    )
                }
            } else if (r1 == 0f) {
                val pole = pHi[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]
                    val gn = (b - a).cross(pole - a).unit()
                    val tg = (b - a).unit()
                    triangle(
                        vertex(a, gn, tg, i.toFloat() / segments, v0),
                        vertex(b, gn, tg, (i + 1).toFloat() / segments, v0),
                        vertex(pole, gn, tg, 0.5f, v1)
                    )
                }
            } else {
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]; val c = pHi[j]; val d = pHi[i]
                    val gn = (b - a).cross(d - a).unit()
                    val tg = (b - a).unit()
                    val u0 = i.toFloat() / segments
                    val u1 = (i + 1).toFloat() / segments
                    quad(
                        vertex(a, gn, tg, u0, v0),
                        vertex(b, gn, tg, u1, v0),
                        vertex(c, gn, tg, u1, v1),
                        vertex(d, gn, tg, u0, v1)
                    )
                }
            }
        }
    }

    /** Watertight beveled cylinder along +X. */
    fun cylinderAlongX(
        xMin: Float,
        xMax: Float,
        cy: Float,
        cz: Float,
        r: Float,
        segments: Int
    ) {
        val b = min(r * 0.22f, (xMax - xMin) * 0.25f).coerceAtLeast(1e-4f)
        val profile = listOf(
            xMin to 0f,
            xMin to (r - b),
            (xMin + b) to r,
            (xMax - b) to r,
            xMax to (r - b),
            xMax to 0f
        )
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }
        val rings = Array(profile.size) { row ->
            val (x, rad) = profile[row]
            if (rad == 0f) arrayOf(V3(x, cy, cz))
            else Array(segments) { i -> V3(x, cy + rad * cosA[i], cz + rad * sinA[i]) }
        }
        emitLatheRings(rings, segments, profile.map { it.second == 0f })
    }

    /** Watertight beveled cylinder along +Y. */
    fun cylinderAlongY(
        cx: Float,
        cz: Float,
        yMin: Float,
        yMax: Float,
        r: Float,
        segments: Int
    ) {
        val b = min(r * 0.22f, (yMax - yMin) * 0.25f).coerceAtLeast(1e-4f)
        latheYProfile(
            cx = cx,
            cz = cz,
            segments = segments,
            profile = listOf(
                0f to yMin,
                (r - b) to yMin,
                r to (yMin + b),
                r to (yMax - b),
                (r - b) to yMax,
                0f to yMax
            )
        )
    }

    /** Watertight beveled cylinder along +Z. */
    fun cylinderAlongZ(
        cx: Float,
        cy: Float,
        zMin: Float,
        zMax: Float,
        r: Float,
        segments: Int
    ) {
        val b = min(r * 0.22f, (zMax - zMin) * 0.25f).coerceAtLeast(1e-4f)
        val profile = listOf(
            zMin to 0f,
            zMin to (r - b),
            (zMin + b) to r,
            (zMax - b) to r,
            zMax to (r - b),
            zMax to 0f
        )
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }
        val rings = Array(profile.size) { row ->
            val (z, rad) = profile[row]
            if (rad == 0f) arrayOf(V3(cx, cy, z))
            else Array(segments) { i -> V3(cx + rad * cosA[i], cy + rad * sinA[i], z) }
        }
        emitLatheRings(rings, segments, profile.map { it.second == 0f })
    }

    /**
     * Machined stainless Phillips-head pan screw facing +Z (`zBase..zCrown`), composed of:
     * 1. Turned circular countersunk screw collar flange (watertight lathe)
     * 2. Four sculpted quadrant dome lands framing a crisp deeply recessed cruciform (`+`) drive slot!
     */
    fun phillipsScrewZ(
        cx: Float,
        cy: Float,
        zBase: Float,
        zCrown: Float,
        outerR: Float
    ) {
        val zDeck = zBase + (zCrown - zBase) * 0.48f
        // 1. Turned circular screw flange & recessed cross-slot floor
        val segments = 24
        val profile = listOf(
            zBase to 0f,
            zBase to outerR * 0.94f,
            (zBase + 0.0004f) to outerR,
            (zDeck - 0.0002f) to outerR,
            zDeck to outerR * 0.92f,
            zDeck to 0f
        )
        val cosA = FloatArray(segments) { i -> cos(2.0 * PI * i / segments).toFloat() }
        val sinA = FloatArray(segments) { i -> sin(2.0 * PI * i / segments).toFloat() }
        val rings = Array(profile.size) { row ->
            val (z, rad) = profile[row]
            if (rad == 0f) arrayOf(V3(cx, cy, z))
            else Array(segments) { i -> V3(cx + rad * cosA[i], cy + rad * sinA[i], z) }
        }
        emitLatheRings(rings, segments, profile.map { it.second == 0f })

        // 2. Four raised beveled quadrant dome lands leaving a genuine 3D `+` Phillips cross slot!
        val slotHalf = outerR * 0.19f
        val landOuter = outerR * 0.78f
        val zLandBack = zDeck - 0.0002f
        val quadArcSteps = 4
        for (qIdx in 0 until 4) {
            val baseAng = qIdx * (PI * 0.5)
            // Build strictly CCW quadrant wedge outside the cruciform slot (+X/+Y quadrant rotated by qIdx*90 deg)
            val angStart = kotlin.math.asin((slotHalf / landOuter).coerceIn(0.1f, 0.85f).toDouble())
            val angEnd = PI * 0.5 - angStart
            val poly = ArrayList<V2>(quadArcSteps + 3)
            val cCos = cos(baseAng).toFloat()
            val cSin = sin(baseAng).toFloat()
            fun rot(lx: Float, ly: Float) = V2(cx + lx * cCos - ly * cSin, cy + lx * cSin + ly * cCos)
            poly.add(rot(slotHalf, slotHalf))
            for (k in 0..quadArcSteps) {
                val ang = angStart + (angEnd - angStart) * (k.toDouble() / quadArcSteps)
                poly.add(rot(cos(ang).toFloat() * landOuter, sin(ang).toFloat() * landOuter))
            }
            extrudeConvexPolyAlongZ(
                polyXY = poly,
                zMin = zLandBack,
                zMax = zCrown,
                bevelXY = outerR * 0.07f,
                bevelZ = (zCrown - zLandBack) * 0.34f
            )
        }
    }

    /** Watertight beveled extrusion along +Z of a strictly CCW convex 2D polygon in `(x, y)`. */
    private fun extrudeConvexPolyAlongZ(
        polyXY: List<V2>,
        zMin: Float,
        zMax: Float,
        bevelXY: Float,
        bevelZ: Float
    ) {
        val n = polyXY.size
        require(n >= 3 && zMax > zMin)
        var cx = 0f; var cy = 0f
        for (p in polyXY) { cx += p.x; cy += p.y }
        cx /= n; cy /= n

        val inner = Array(n) { i ->
            val p = polyXY[i]
            val dx = cx - p.x; val dy = cy - p.y
            val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6f)
            val inset = min(bevelXY, dist * 0.38f)
            V2(p.x + dx / dist * inset, p.y + dy / dist * inset)
        }

        val bz = min(bevelZ, (zMax - zMin) * 0.36f).coerceAtLeast(1e-4f)
        val r0 = Array(n) { i -> V3(inner[i].x, inner[i].y, zMin) }
        val r1 = Array(n) { i -> V3(polyXY[i].x, polyXY[i].y, zMin + bz) }
        val r2 = Array(n) { i -> V3(polyXY[i].x, polyXY[i].y, zMax - bz) }
        val r3 = Array(n) { i -> V3(inner[i].x, inner[i].y, zMax) }

        val rings = arrayOf(r0, r1, r2, r3)
        for (band in 0 until rings.lastIndex) {
            val lo = rings[band]; val hi = rings[band + 1]
            for (i in 0 until n) {
                val j = (i + 1) % n
                val a = lo[i]; val b = lo[j]; val c = hi[j]; val d = hi[i]
                val gn = (b - a).cross(d - a).unit()
                val tg = (b - a).unit()
                quad(
                    vertex(a, gn, tg, i.toFloat() / n, band / 3f),
                    vertex(b, gn, tg, (i + 1).toFloat() / n, band / 3f),
                    vertex(c, gn, tg, (i + 1).toFloat() / n, (band + 1) / 3f),
                    vertex(d, gn, tg, i.toFloat() / n, (band + 1) / 3f)
                )
            }
        }

        val nBot = V3(0f, 0f, -1f); val nTop = V3(0f, 0f, 1f)
        val tX = V3(1f, 0f, 0f)
        val cBot = vertex(V3(cx, cy, zMin), nBot, tX, 0.5f, 0.5f)
        val cTop = vertex(V3(cx, cy, zMax), nTop, tX, 0.5f, 0.5f)
        for (i in 0 until n) {
            val j = (i + 1) % n
            triangle(cBot, vertex(r0[j], nBot, tX, 0f, 0f), vertex(r0[i], nBot, tX, 1f, 0f))
            triangle(cTop, vertex(r3[i], nTop, tX, 0f, 1f), vertex(r3[j], nTop, tX, 1f, 1f))
        }
    }

    fun emitLatheRings(rings: Array<Array<V3>>, segments: Int, isPole: List<Boolean>) {
        for (row in 0 until rings.lastIndex) {
            val pLo = rings[row]
            val pHi = rings[row + 1]
            val v0 = row.toFloat() / rings.lastIndex
            val v1 = (row + 1).toFloat() / rings.lastIndex
            if (isPole[row]) {
                val pole = pLo[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pHi[j]; val b = pHi[i]
                    val gn = (a - pole).cross(b - pole).unit()
                    val tg = (a - b).unit()
                    triangle(
                        vertex(pole, gn, tg, 0.5f, v0),
                        vertex(a, gn, tg, (i + 1).toFloat() / segments, v1),
                        vertex(b, gn, tg, i.toFloat() / segments, v1)
                    )
                }
            } else if (isPole[row + 1]) {
                val pole = pHi[0]
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]
                    val gn = (b - a).cross(pole - a).unit()
                    val tg = (b - a).unit()
                    triangle(
                        vertex(a, gn, tg, i.toFloat() / segments, v0),
                        vertex(b, gn, tg, (i + 1).toFloat() / segments, v0),
                        vertex(pole, gn, tg, 0.5f, v1)
                    )
                }
            } else {
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val a = pLo[i]; val b = pLo[j]; val c = pHi[j]; val d = pHi[i]
                    val gn = (b - a).cross(d - a).unit()
                    val tg = (b - a).unit()
                    val u0 = i.toFloat() / segments
                    val u1 = (i + 1).toFloat() / segments
                    quad(
                        vertex(a, gn, tg, u0, v0),
                        vertex(b, gn, tg, u1, v0),
                        vertex(c, gn, tg, u1, v1),
                        vertex(d, gn, tg, u0, v1)
                    )
                }
            }
        }
    }

    fun toRawMesh(): MedalRawMesh {
        require(indexCount > 0) { "Cannot export empty medal mesh" }
        return MedalRawMesh(
            vertices = vertices.copyOf(vertexCount * MedalRawMesh.FLOATS_PER_VERTEX),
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
}
