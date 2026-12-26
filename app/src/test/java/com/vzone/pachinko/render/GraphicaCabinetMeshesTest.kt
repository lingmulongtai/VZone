package com.vzone.pachinko.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class GraphicaCabinetMeshesTest {

    private data class AuditStats(
        val vertices: Int,
        val triangles: Int,
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float,
        val minZ: Float,
        val maxZ: Float,
        val signedVolume: Double,
        val boundaryEdges: Int,
        val nonManifoldEdges: Int,
        val degenerateTriangles: Int,
        val invertedNormalTriangles: Int
    )

    private fun quantKey(x: Float, y: Float, z: Float): Triple<Int, Int, Int> {
        val scale = 1_000_000.0
        return Triple(
            kotlin.math.round(x * scale).toInt(),
            kotlin.math.round(y * scale).toInt(),
            kotlin.math.round(z * scale).toInt()
        )
    }

    private fun auditRawMesh(name: String, mesh: RawMesh): AuditStats {
        assertTrue("$name: empty vertex buffer", mesh.vertexCount > 0)
        assertTrue("$name: empty index buffer", mesh.indexCount > 0)
        assertEquals("$name: index count must be multiple of 3", 0, mesh.indexCount % 3)

        val v = mesh.vertices
        val idx = mesh.indices

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        for (i in 0 until mesh.vertexCount) {
            val base = i * 9
            val px = v[base]
            val py = v[base + 1]
            val pz = v[base + 2]
            val qx = v[base + 3]
            val qy = v[base + 4]
            val qz = v[base + 5]
            val qw = v[base + 6]
            val tu = v[base + 7]
            val tv = v[base + 8]

            assertTrue("$name: non-finite position at vertex $i", px.isFinite() && py.isFinite() && pz.isFinite())
            assertTrue("$name: non-finite tangent quat at vertex $i", qx.isFinite() && qy.isFinite() && qz.isFinite() && qw.isFinite())
            assertTrue("$name: non-finite uv at vertex $i", tu.isFinite() && tv.isFinite())

            val qLen = sqrt(qx * qx + qy * qy + qz * qz + qw * qw)
            assertTrue("$name: non-unit tangent quat ($qLen) at vertex $i", abs(qLen - 1f) < 1e-3f)

            minX = min(minX, px)
            maxX = max(maxX, px)
            minY = min(minY, py)
            maxY = max(maxY, py)
            minZ = min(minZ, pz)
            maxZ = max(maxZ, pz)
        }

        // Verify stored bounding box agrees with actual vertices
        assertTrue("$name: minX mismatch", abs(mesh.minX - minX) < 1e-6f)
        assertTrue("$name: maxX mismatch", abs(mesh.maxX - maxX) < 1e-6f)
        assertTrue("$name: minY mismatch", abs(mesh.minY - minY) < 1e-6f)
        assertTrue("$name: maxY mismatch", abs(mesh.maxY - maxY) < 1e-6f)
        assertTrue("$name: minZ mismatch", abs(mesh.minZ - minZ) < 1e-6f)
        assertTrue("$name: maxZ mismatch", abs(mesh.maxZ - maxZ) < 1e-6f)

        // Directed edge counts keyed by quantized 3D position so split-normal seams weld cleanly
        val directedEdges = HashMap<Pair<Triple<Int, Int, Int>, Triple<Int, Int, Int>>, Int>(mesh.indexCount)
        var signedVolume = 0.0
        var degenerate = 0
        var invertedNormals = 0

        for (t in 0 until mesh.indexCount step 3) {
            val i0 = idx[t]
            val i1 = idx[t + 1]
            val i2 = idx[t + 2]
            assertTrue("$name: index out of range", i0 in 0 until mesh.vertexCount && i1 in 0 until mesh.vertexCount && i2 in 0 until mesh.vertexCount)

            val b0 = i0 * 9
            val b1 = i1 * 9
            val b2 = i2 * 9

            val x0 = v[b0].toDouble(); val y0 = v[b0 + 1].toDouble(); val z0 = v[b0 + 2].toDouble()
            val x1 = v[b1].toDouble(); val y1 = v[b1 + 1].toDouble(); val z1 = v[b1 + 2].toDouble()
            val x2 = v[b2].toDouble(); val y2 = v[b2 + 1].toDouble(); val z2 = v[b2 + 2].toDouble()

            val ex1 = x1 - x0; val ey1 = y1 - y0; val ez1 = z1 - z0
            val ex2 = x2 - x0; val ey2 = y2 - y0; val ez2 = z2 - z0
            val cx = ey1 * ez2 - ez1 * ey2
            val cy = ez1 * ex2 - ex1 * ez2
            val cz = ex1 * ey2 - ey1 * ex2
            val area2 = sqrt(cx * cx + cy * cy + cz * cz)
            if (area2 < 1e-11) {
                degenerate++
            } else {
                // Check average rotated +Z tangent normal agrees with geometric CCW face normal
                val fnx = cx / area2; val fny = cy / area2; val fnz = cz / area2
                var dotSum = 0.0
                for (b in intArrayOf(b0, b1, b2)) {
                    val qx = v[b + 3].toDouble()
                    val qy = v[b + 4].toDouble()
                    val qz = v[b + 5].toDouble()
                    val qw = v[b + 6].toDouble()
                    val nx = 2.0 * (qx * qz + qw * qy)
                    val ny = 2.0 * (qy * qz - qw * qx)
                    val nz = 1.0 - 2.0 * (qx * qx + qy * qy)
                    dotSum += nx * fnx + ny * fny + nz * fnz
                }
                if (dotSum < -0.5) invertedNormals++
            }

            // Tetrahedron signed volume contribution
            val cross12x = y1 * z2 - z1 * y2
            val cross12y = z1 * x2 - x1 * z2
            val cross12z = x1 * y2 - y1 * x2
            signedVolume += (x0 * cross12x + y0 * cross12y + z0 * cross12z) / 6.0

            val k0 = quantKey(v[b0], v[b0 + 1], v[b0 + 2])
            val k1 = quantKey(v[b1], v[b1 + 1], v[b1 + 2])
            val k2 = quantKey(v[b2], v[b2 + 1], v[b2 + 2])
            for ((a, b) in arrayOf(k0 to k1, k1 to k2, k2 to k0)) {
                if (a != b) {
                    val edge = a to b
                    directedEdges[edge] = (directedEdges[edge] ?: 0) + 1
                }
            }
        }

        var boundaryEdges = 0
        var nonManifoldEdges = 0
        for ((edge, fwdCount) in directedEdges) {
            val revCount = directedEdges[edge.second to edge.first] ?: 0
            if (fwdCount != 1 || revCount != 1) {
                if (revCount == 0 && fwdCount == 1) {
                    boundaryEdges++
                } else {
                    nonManifoldEdges++
                }
            }
        }

        val stats = AuditStats(
            vertices = mesh.vertexCount,
            triangles = mesh.indexCount / 3,
            minX = minX, maxX = maxX,
            minY = minY, maxY = maxY,
            minZ = minZ, maxZ = maxZ,
            signedVolume = signedVolume,
            boundaryEdges = boundaryEdges,
            nonManifoldEdges = nonManifoldEdges,
            degenerateTriangles = degenerate,
            invertedNormalTriangles = invertedNormals
        )

        println(
            "MESH_AUDIT $name verts=${stats.vertices} tris=${stats.triangles} " +
                "x=[${"%.5f".format(minX)},${"%.5f".format(maxX)}] " +
                "y=[${"%.5f".format(minY)},${"%.5f".format(maxY)}] " +
                "z=[${"%.5f".format(minZ)},${"%.5f".format(maxZ)}] " +
                "vol=${"%.3e".format(signedVolume)} bnd=$boundaryEdges nm=$nonManifoldEdges " +
                "deg=$degenerate invN=$invertedNormals"
        )
        return stats
    }

    private fun assertWatertightSolid(name: String, stats: AuditStats) {
        assertEquals("$name: degenerate triangles found", 0, stats.degenerateTriangles)
        assertEquals("$name: open boundary edges found", 0, stats.boundaryEdges)
        assertEquals("$name: non-manifold/mismatched-winding edges found", 0, stats.nonManifoldEdges)
        assertEquals("$name: inverted vertex normals found", 0, stats.invertedNormalTriangles)
        assertTrue("$name: signed volume must be strictly positive (got ${stats.signedVolume})", stats.signedVolume > 0.0)
    }

    @Test
    fun haouFistEmblemGimmickIsWatertightWithinStrictBounds() {
        val mesh = GraphicaCabinetMeshes.buildHaouFistEmblemGimmickRaw()
        val stats = auditRawMesh("HaouFistEmblemGimmick", mesh)
        assertWatertightSolid("HaouFistEmblemGimmick", stats)

        assertTrue("xMin >= -0.088 (was ${stats.minX})", stats.minX >= -0.088f)
        assertTrue("xMax <= +0.088 (was ${stats.maxX})", stats.maxX <= 0.088f)
        assertTrue("yMin >= -0.050 (was ${stats.minY})", stats.minY >= -0.050f)
        assertTrue("yMax <= +0.050 (was ${stats.maxY})", stats.maxY <= 0.050f)
        assertTrue("zMin >= +0.014 (was ${stats.minZ})", stats.minZ >= 0.014f)
        assertTrue("zMax <= +0.026 (was ${stats.maxZ})", stats.maxZ <= 0.026f)

        // Ensure dramatic full-width wing silhouette & deep front relief
        assertTrue("Wings should span at least ±0.084m", stats.minX <= -0.084f && stats.maxX >= 0.084f)
        assertTrue("Height should span at least ±0.047m", stats.minY <= -0.047f && stats.maxY >= 0.047f)
        assertTrue("Seven-star relief should peak near +0.0259m", stats.maxZ >= 0.0255f)

        // Count 7 distinct diamond star apex vertices peaking at z >= 0.02585f inside center hex
        val starPeaks = HashSet<Pair<Int, Int>>()
        val v = mesh.vertices
        for (i in 0 until mesh.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            if (pz >= 0.02585f && abs(px) <= 0.030f && abs(py) <= 0.020f) {
                starPeaks.add(kotlin.math.round(px * 10000f).toInt() to kotlin.math.round(py * 10000f).toInt())
            }
        }
        assertEquals("Expected exactly 7 Big Dipper diamond star peaks", 7, starPeaks.size)
    }

    @Test
    fun allMachineGimmicksPassWatertightAndBoundsAudit() {
        val gimmicks = listOf(
            "TitleDropGimmick" to GraphicaCabinetMeshes.buildTitleDropGimmickRaw(),
            "EvaCoreGimmick" to GraphicaCabinetMeshes.buildEvaCoreGimmickRaw(),
            "GaroSwordGimmick" to GraphicaCabinetMeshes.buildGaroSwordGimmickRaw(),
            "OceanPearlGimmick" to GraphicaCabinetMeshes.buildOceanPearlGimmickRaw(),
            "CyberWingGimmick" to GraphicaCabinetMeshes.buildCyberWingGimmickRaw(),
            "HanemonoWingGimmick" to GraphicaCabinetMeshes.buildHanemonoWingGimmickRaw(),
            "HaouFistEmblemGimmick" to GraphicaCabinetMeshes.buildHaouFistEmblemGimmickRaw(),
            "LupinTriggerEmblemGimmick" to GraphicaCabinetMeshes.buildLupinTriggerEmblemGimmickRaw(),
            "SengokuKatanaGimmick" to GraphicaCabinetMeshes.buildSengokuKatanaGimmickRaw(),
            "StellarAngelGimmick" to GraphicaCabinetMeshes.buildStellarAngelGimmickRaw(),
            "RaijinGodGimmick" to GraphicaCabinetMeshes.buildRaijinGodGimmickRaw(),
            "DragonPhoenixGimmick" to GraphicaCabinetMeshes.buildDragonPhoenixGimmickRaw()
        )
        for ((name, raw) in gimmicks) {
            val stats = auditRawMesh(name, raw)
            assertWatertightSolid(name, stats)
            assertTrue("$name xMin", stats.minX >= -0.088f)
            assertTrue("$name xMax", stats.maxX <= 0.088f)
            assertTrue("$name yMin", stats.minY >= -0.050f)
            assertTrue("$name yMax", stats.maxY <= 0.050f)
            assertTrue("$name zMin", stats.minZ >= 0.014f - 1e-6f)
            assertTrue("$name zMax", stats.maxZ <= 0.026f + 1e-6f)
        }
    }

    @Test
    fun lupinTriggerEmblemGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildLupinTriggerEmblemGimmickRaw()
        val stats = auditRawMesh("LupinTriggerEmblemGimmick", raw)
        assertWatertightSolid("LupinTriggerEmblemGimmick", stats)

        // Strict heist gimmick envelope (identical rail mounting to Haou/Garo, Y strictly inside ±0.044m)
        assertTrue("xMin >= -0.088 (was ${stats.minX})", stats.minX >= -0.088f)
        assertTrue("xMax <= +0.088 (was ${stats.maxX})", stats.maxX <= 0.088f)
        assertTrue("yMin >= -0.044 (was ${stats.minY})", stats.minY >= -0.044f)
        assertTrue("yMax <= +0.044 (was ${stats.maxY})", stats.maxY <= 0.044f)
        assertTrue("zMin >= +0.014 (was ${stats.minZ})", stats.minZ >= 0.014f - 1e-6f)
        assertTrue("zMax <= +0.026 (was ${stats.maxZ})", stats.maxZ <= 0.026f + 1e-6f)

        // Ensure dramatic swept heist wingspan, vault crest height & proud emerald-cut diamond peak
        assertTrue("Trigger wings should span at least ±0.084m", stats.minX <= -0.084f && stats.maxX >= 0.084f)
        assertTrue("Vault crest should span at least ±0.041m", stats.minY <= -0.041f && stats.maxY >= 0.041f)
        assertTrue("Central emerald diamond peak should reach >= +0.0258m", stats.maxZ >= 0.0258f)
    }

    @Test
    fun sengokuKatanaGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildSengokuKatanaGimmickRaw()
        val stats = auditRawMesh("SengokuKatanaGimmick", raw)
        assertWatertightSolid("SengokuKatanaGimmick", stats)

        // Exact envelope parity with Lupin/Haou drop-down gimmicks (X in [-0.088, +0.088], Y in [-0.044, +0.044], Z in [0.014, 0.026])
        assertTrue("xMin >= -0.088 (was ${stats.minX})", stats.minX >= -0.088f)
        assertTrue("xMax <= +0.088 (was ${stats.maxX})", stats.maxX <= 0.088f)
        assertTrue("yMin >= -0.044 (was ${stats.minY})", stats.minY >= -0.044f)
        assertTrue("yMax <= +0.044 (was ${stats.maxY})", stats.maxY <= 0.044f)
        assertTrue("zMin >= +0.014 (was ${stats.minZ})", stats.minZ >= 0.014f - 1e-6f)
        assertTrue("zMax <= +0.026 (was ${stats.maxZ})", stats.maxZ <= 0.026f + 1e-6f)

        // Dramatic crossed katana wingspan, kabuto crest height & Kamon sun-crest medallion relief
        assertTrue("Crossed katana tips should span at least ±0.084m", stats.minX <= -0.084f && stats.maxX >= 0.084f)
        assertTrue("Kabuto crest & shikoro should span at least ±0.041m", stats.minY <= -0.041f && stats.maxY >= 0.041f)
        assertTrue("Central Kamon sun-crest peak should reach >= +0.0258m", stats.maxZ >= 0.0258f)
    }

    @Test
    fun stellarAngelGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildStellarAngelGimmickRaw()
        val stats = auditRawMesh("StellarAngelGimmick", raw)
        assertWatertightSolid("StellarAngelGimmick", stats)

        // Exact envelope parity with SengokuKatana / LupinTriggerEmblem drop-down gimmicks
        assertTrue("xMin >= -0.088 (was ${stats.minX})", stats.minX >= -0.088f)
        assertTrue("xMax <= +0.088 (was ${stats.maxX})", stats.maxX <= 0.088f)
        assertTrue("yMin >= -0.044 (was ${stats.minY})", stats.minY >= -0.044f)
        assertTrue("yMax <= +0.044 (was ${stats.maxY})", stats.maxY <= 0.044f)
        assertTrue("zMin >= +0.014 (was ${stats.minZ})", stats.minZ >= 0.014f - 1e-6f)
        assertTrue("zMax <= +0.026 (was ${stats.maxZ})", stats.maxZ <= 0.026f + 1e-6f)

        // Majestic six-winged seraph wingspan, 12-ray Gothic halo crown height & 8-point Star Sapphire boss peak
        assertTrue("Six-winged seraph tips should span at least ±0.084m", stats.minX <= -0.084f && stats.maxX >= 0.084f)
        assertTrue("Gothic rose-window halo crown & pendant should span at least ±0.041m", stats.minY <= -0.041f && stats.maxY >= 0.041f)
        assertTrue("Central 8-point Star Sapphire crystal boss peak should reach >= +0.0258m", stats.maxZ >= 0.0258f)
        assertTrue("Left/right seraph wings must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-4f)
    }

    @Test
    fun raijinGodGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildRaijinGodGimmickRaw()
        val stats = auditRawMesh("RaijinGodGimmick", raw)
        assertWatertightSolid("RaijinGodGimmick", stats)

        // Exact envelope parity with StellarAngelGimmick / SengokuKatanaGimmick:
        // x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("RaijinGodGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("RaijinGodGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("RaijinGodGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("RaijinGodGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("RaijinGodGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("RaijinGodGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Raijin lightning crests must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Raijin drum halo must be symmetric in Y", abs(stats.minY + stats.maxY) < 1e-5f)
    }

    @Test
    fun dragonPhoenixGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildDragonPhoenixGimmickRaw()
        val stats = auditRawMesh("DragonPhoenixGimmick", raw)
        assertWatertightSolid("DragonPhoenixGimmick", stats)

        // Exact envelope parity with RaijinGodGimmick / StellarAngelGimmick:
        // x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("DragonPhoenixGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("DragonPhoenixGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("DragonPhoenixGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("DragonPhoenixGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("DragonPhoenixGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("DragonPhoenixGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Left Dragon Horn & Right Phoenix Plume match exact ±0.0868m span", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Crown Jewel Pinnacle & Millennium Pendant match exact ±0.0432m span", abs(stats.minY + stats.maxY) < 1e-5f)
    }

    @Test
    fun haouPushCapMatchesGaroAndHanemonoExactBounds() {
        val garo = auditRawMesh("GaroPushCap", GraphicaCabinetMeshes.buildGaroPushCapRaw())
        val hanemono = auditRawMesh("HanemonoPushCap", GraphicaCabinetMeshes.buildHanemonoPushCapRaw())
        val haou = auditRawMesh("HaouPushCap", GraphicaCabinetMeshes.buildHaouPushCapRaw())
        val lupin = auditRawMesh("LupinPushCap", GraphicaCabinetMeshes.buildLupinPushCapRaw())
        val sengoku = auditRawMesh("SengokuPushCap", GraphicaCabinetMeshes.buildSengokuPushCapRaw())
        val stellarAngel = auditRawMesh("StellarAngelPushCap", GraphicaCabinetMeshes.buildStellarAngelPushCapRaw())
        val raijin = auditRawMesh("RaijinPushCap", GraphicaCabinetMeshes.buildRaijinPushCapRaw())
        val dragonPhoenix = auditRawMesh("DragonPhoenixPushCap", GraphicaCabinetMeshes.buildDragonPhoenixPushCapRaw())

        assertWatertightSolid("GaroPushCap", garo)
        assertWatertightSolid("HanemonoPushCap", hanemono)
        assertWatertightSolid("HaouPushCap", haou)
        assertWatertightSolid("LupinPushCap", lupin)
        assertWatertightSolid("SengokuPushCap", sengoku)
        assertWatertightSolid("StellarAngelPushCap", stellarAngel)
        assertWatertightSolid("RaijinPushCap", raijin)
        assertWatertightSolid("DragonPhoenixPushCap", dragonPhoenix)

        // Exact outer diameter & height match across all 12 machine PUSH caps (1e-5 m parity)
        for ((name, cap) in listOf(
            "HaouPushCap" to haou,
            "LupinPushCap" to lupin,
            "SengokuPushCap" to sengoku,
            "StellarAngelPushCap" to stellarAngel,
            "RaijinPushCap" to raijin,
            "DragonPhoenixPushCap" to dragonPhoenix
        )) {
            assertEquals("$name minX vs Garo", garo.minX, cap.minX, 1e-5f)
            assertEquals("$name maxX vs Garo", garo.maxX, cap.maxX, 1e-5f)
            assertEquals("$name minY vs Garo", garo.minY, cap.minY, 1e-5f)
            assertEquals("$name maxY vs Garo", garo.maxY, cap.maxY, 1e-5f)
            assertEquals("$name minZ vs Garo", garo.minZ, cap.minZ, 1e-5f)
            assertEquals("$name maxZ vs Garo", garo.maxZ, cap.maxZ, 1e-5f)

            assertEquals("$name minX vs Hanemono", hanemono.minX, cap.minX, 1e-5f)
            assertEquals("$name maxX vs Hanemono", hanemono.maxX, cap.maxX, 1e-5f)
            assertEquals("$name minY vs Hanemono", hanemono.minY, cap.minY, 1e-5f)
            assertEquals("$name maxY vs Hanemono", hanemono.maxY, cap.maxY, 1e-5f)
            assertEquals("$name minZ vs Hanemono", hanemono.minZ, cap.minZ, 1e-5f)
            assertEquals("$name maxZ vs Hanemono", hanemono.maxZ, cap.maxZ, 1e-5f)
        }

        // Also audit the remaining PUSH caps so all 8 caps are verified
        val otherCaps = listOf(
            "CrystalPushCap" to GraphicaCabinetMeshes.buildCrystalPushCapRaw(),
            "EvaPushCap" to GraphicaCabinetMeshes.buildEvaPushCapRaw(),
            "OceanPushCap" to GraphicaCabinetMeshes.buildOceanPushCapRaw(),
            "CyberPushCap" to GraphicaCabinetMeshes.buildCyberPushCapRaw()
        )
        for ((name, raw) in otherCaps) {
            val stats = auditRawMesh(name, raw)
            assertWatertightSolid(name, stats)
        }
    }

    @Test
    fun ledWingBarsAndSeparatorChannelsAreWatertightWithinCabinetEnvelope() {
        val ledWings = GraphicaCabinetMeshes.buildGraphicaLedWingsRaw()
        val ledStats = auditRawMesh("GraphicaLedWings", ledWings)
        assertWatertightSolid("GraphicaLedWings", ledStats)

        // Exact lower-wing & upper-diamond cabinet envelope preserved cleanly
        assertTrue("LED wings xMin >= -0.258 (was ${ledStats.minX})", ledStats.minX >= -0.258f)
        assertTrue("LED wings xMax <= +0.258 (was ${ledStats.maxX})", ledStats.maxX <= 0.258f)
        assertTrue("LED wings yMin >= -0.175 (was ${ledStats.minY})", ledStats.minY >= -0.175f)
        assertTrue("LED wings yMax <= +0.485 (was ${ledStats.maxY})", ledStats.maxY <= 0.485f)
        assertTrue("LED wings zMin >= +0.024 (was ${ledStats.minZ})", ledStats.minZ >= 0.024f)
        assertTrue("LED wings zMax <= +0.112 (was ${ledStats.maxZ})", ledStats.maxZ <= 0.112f)

        // Confirm 20 discrete diagonal crystal prism blocks (10 per wing) sit cleanly separated
        // by verifying 20 distinct peak apex vertices in the lower diagonal wing zone (|x| in [0.07, 0.25], y in [-0.075, +0.025])
        val wingPeaks = HashSet<Pair<Int, Int>>()
        val v = ledWings.vertices
        for (i in 0 until ledWings.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val tv = v[b + 8]
            if (abs(px) in 0.072f..0.248f && py in -0.072f..0.022f && abs(tv - 0.50f) < 1e-4f) {
                wingPeaks.add(kotlin.math.round(px * 1000f).toInt() to kotlin.math.round(py * 1000f).toInt())
            }
        }
        assertEquals("Expected 20 distinct crystal prism LED apexes (10 per wing)", 20, wingPeaks.size)

        // Also verify standalone non-emissive obsidian LED housing + divider ribs AND black armor are both watertight!
        val ledHousingStats = auditRawMesh("GraphicaLedHousing", GraphicaCabinetMeshes.buildGraphicaLedHousingRaw())
        assertWatertightSolid("GraphicaLedHousing", ledHousingStats)
        assertTrue("LED housing xMin >= -0.258 (was ${ledHousingStats.minX})", ledHousingStats.minX >= -0.258f)
        assertTrue("LED housing xMax <= +0.258 (was ${ledHousingStats.maxX})", ledHousingStats.maxX <= 0.258f)
        assertTrue("LED housing yMin >= -0.086 (was ${ledHousingStats.minY})", ledHousingStats.minY >= -0.086f)
        assertTrue("LED housing yMax <= +0.032 (was ${ledHousingStats.maxY})", ledHousingStats.maxY <= 0.032f)
        assertTrue("LED housing zMin >= +0.040 (was ${ledHousingStats.minZ})", ledHousingStats.minZ >= 0.040f)
        assertTrue("LED housing zMax <= +0.105 (was ${ledHousingStats.maxZ})", ledHousingStats.maxZ <= 0.105f)

        val blackArmorStats = auditRawMesh("GraphicaBlackArmor", GraphicaCabinetMeshes.buildGraphicaBlackArmorRaw())
        assertWatertightSolid("GraphicaBlackArmor", blackArmorStats)
        // Confirm section 4e LED wing housings were cleanly extracted out of GraphicaBlackArmor
        assertTrue("BlackArmor maxZ should not exceed V-cradle emblem (<= 0.096, was ${blackArmorStats.maxZ})", blackArmorStats.maxZ <= 0.096f)
        assertTrue("BlackArmor maxY should not exceed mini control tray (<= 0.010, was ${blackArmorStats.maxY})", blackArmorStats.maxY <= 0.010f)
    }

    @Test
    fun windmillCrystalTurbineIsWatertightWithinPhysicsRadius() {
        val defaultMill = ProceduralMeshes.buildWindmillRaw()
        val statsDefault = auditRawMesh("Windmill_11.5mm", defaultMill)
        assertWatertightSolid("Windmill_11.5mm", statsDefault)

        // Check strict 11.5 mm C++ physics compatibility & axial Z bounds
        var maxR = 0f
        val tipSectors = HashSet<Int>()
        val v = defaultMill.vertices
        for (i in 0 until defaultMill.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]
            val r = sqrt(px * px + py * py)
            maxR = max(maxR, r)
            if (r >= 0.0110f) {
                val deg = ((kotlin.math.atan2(py.toDouble(), px.toDouble()) * 180.0 / kotlin.math.PI) + 360.0) % 360.0
                tipSectors.add((deg / 60.0).toInt() % 6)
            }
        }
        assertTrue("Windmill maxR <= 0.0115m (was $maxR)", maxR <= 0.0115f + 1e-5f)
        assertTrue("Windmill maxR >= 0.0111m (was $maxR)", maxR >= 0.0111f)
        assertEquals("Windmill zMin", 0.0015f, statsDefault.minZ, 1e-5f)
        assertEquals("Windmill zMax", 0.0125f, statsDefault.maxZ, 1e-5f)
        assertEquals("Expected 6 distinct turbine vanes spanning all 6x60-deg sectors", 6, tipSectors.size)

        // Verify proportional scaling for larger 14.5 mm left/hanemono windmill radius
        val largeMill = ProceduralMeshes.buildWindmillRaw(radius = 0.0145f)
        val statsLarge = auditRawMesh("Windmill_14.5mm", largeMill)
        assertWatertightSolid("Windmill_14.5mm", statsLarge)
        assertTrue("Large windmill xMax <= 0.0145m", statsLarge.maxX <= 0.0145f + 1e-5f)
        assertTrue("Large windmill yMax <= 0.0145m", statsLarge.maxY <= 0.0145f + 1e-5f)
    }

    @Test
    fun brassPinHasSeatingCollarAndSharpCrownRing() {
        val pinDefault = ProceduralMeshes.buildBrassPinRaw()
        val statsDefault = auditRawMesh("BrassPin_13.2mm", pinDefault)
        assertWatertightSolid("BrassPin_13.2mm", statsDefault)

        assertEquals(0.0f, statsDefault.minZ, 1e-6f)
        assertEquals(0.0132f, statsDefault.maxZ, 1e-5f)
        assertEquals(-0.00180f, statsDefault.minX, 1e-5f)
        assertEquals(0.00180f, statsDefault.maxX, 1e-5f)
        val diameterMm = (statsDefault.maxX - statsDefault.minX) * 1000f
        assertTrue("Brass pin head diameter must be <= 3.8mm (was $diameterMm mm)", diameterMm <= 3.8f)

        // Verify grounded base seating washer flange radius (~0.00162f) in z in [0.0000, 0.0009]
        var maxBaseR = 0f
        var sawMidTaper = false
        val v = pinDefault.vertices
        for (i in 0 until pinDefault.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            val r = sqrt(px * px + py * py)
            if (pz in 0.0f..0.00090f) {
                maxBaseR = max(maxBaseR, r)
            }
            if (abs(pz - 0.00090f) < 1e-4f && abs(r - 0.00124f) < 1e-4f) {
                sawMidTaper = true
            }
        }
        assertEquals("Base flange outer radius must be 0.00162m", 0.00162f, maxBaseR, 1e-5f)
        assertTrue("Base flange must taper to r=0.00124m at z=0.0009m", sawMidTaper)

        // Verify proportional scaling for taller macro height = 0.0210f
        val statsTall = auditRawMesh("BrassPin_21.0mm", ProceduralMeshes.buildBrassPinRaw(height = 0.0210f))
        assertWatertightSolid("BrassPin_21.0mm", statsTall)
        assertEquals(0.0f, statsTall.minZ, 1e-6f)
        assertEquals(0.0210f, statsTall.maxZ, 1e-5f)
    }

    @Test
    fun pocketSensorBoreDiscsAreWatertightInsidePocketCups() {
        val boreSpecs = listOf(
            Triple("PocketSensorBore_Heso", 0.022f, 0.018f),
            Triple("PocketSensorBore_Side", 0.021f, 0.017f),
            Triple("PocketSensorBore_Out", 0.028f, 0.015f)
        )
        for ((name, width, height) in boreSpecs) {
            val raw = ProceduralMeshes.buildPocketSensorBoreRaw(width, height)
            val stats = auditRawMesh(name, raw)
            assertWatertightSolid(name, stats)

            // Strict z in [0.00090, 0.00220] seated cleanly inside buildPocketCupMesh without z-fighting
            assertEquals("$name minZ", 0.00090f, stats.minZ, 1e-6f)
            assertEquals("$name maxZ", 0.00220f, stats.maxZ, 1e-6f)

            val rSensorOuter = min(width * 0.5f, height * 0.5f) * 0.84f
            val expectedOuterR = rSensorOuter * 0.638f
            assertEquals("$name maxX matches inner bore", expectedOuterR, stats.maxX, 1e-5f)
            assertEquals("$name minX matches inner bore", -expectedOuterR, stats.minX, 1e-5f)
            assertEquals("$name maxY matches inner bore", expectedOuterR, stats.maxY, 1e-5f)
            assertEquals("$name minY matches inner bore", -expectedOuterR, stats.minY, 1e-5f)

            // Confirm exposed top optical pit floor stays strictly >= 0.00108m (clear of 0.00080..0.00094 cup floor!)
            var minExposedPitZ = Float.POSITIVE_INFINITY
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val r = sqrt(v[b] * v[b] + v[b + 1] * v[b + 1])
                val pz = v[b + 2]
                if (r <= rSensorOuter * 0.50f && pz > 0.00095f) {
                    minExposedPitZ = min(minExposedPitZ, pz)
                }
            }
            assertTrue("$name: exposed pit floor must clear cup floor (>= 0.00108m, got $minExposedPitZ)", minExposedPitZ >= 0.00108f)
        }
    }

    @Test
    fun pocketCupsAreWatertightMachinedWithExactFootprintAndOpticalSensor() {
        val cupSpecs = listOf(
            Triple("PocketCup_Heso", 0.022f, 0.018f),
            Triple("PocketCup_Side", 0.021f, 0.017f),
            Triple("PocketCup_Out", 0.028f, 0.015f)
        )
        for ((name, width, height) in cupSpecs) {
            val raw = ProceduralMeshes.buildPocketCupRaw(width, height)
            val stats = auditRawMesh(name, raw)
            assertWatertightSolid(name, stats)

            val w = width * 0.5f
            val h = height * 0.5f
            val rim = min(w, h) * 0.16f
            val outside = w + rim
            // Keep strictly inside original outer footprint envelope so C++ collisions & neighboring pins stay aligned
            assertTrue("$name xMin within envelope", stats.minX >= -(outside + rim * 3.65f))
            assertTrue("$name xMax within envelope", stats.maxX <= (outside + rim * 3.65f))
            assertTrue("$name yMin within envelope", stats.minY >= -(h + rim * 2.45f))
            assertTrue("$name yMax within envelope", stats.maxY <= (h * 1.15f + rim * 0.45f))
            assertTrue("$name zMin >= 0", stats.minZ >= -1e-6f)
            assertTrue("$name zMax <= 0.0135", stats.maxZ <= 0.0135f + 1e-6f)
            assertTrue("$name front lip reaches >= 98% depth", stats.maxZ >= 0.0132f)

            // Confirm deeply recessed 36-segment concave optical ball-sensor well steps inward to z = 0.0008 m
            val rSensorOuter = min(w, h) * 0.84f
            val rSensorGroove = rSensorOuter * 0.58f
            var grooveRingVerts = 0
            var minInnerWellZ = Float.POSITIVE_INFINITY
            var maxInnerWellZ = Float.NEGATIVE_INFINITY
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val r = sqrt(v[b] * v[b] + v[b + 1] * v[b + 1])
                val pz = v[b + 2]
                if (abs(r - rSensorGroove) < 1e-4f && abs(pz - 0.0135f * 0.06f) < 1e-4f) {
                    grooveRingVerts++
                }
                if (r <= rSensorOuter * 0.50f && pz > 0.0001f) {
                    minInnerWellZ = min(minInnerWellZ, pz)
                    maxInnerWellZ = max(maxInnerWellZ, pz)
                }
            }
            assertTrue("$name: expected >= 32-segment optical sensor groove ring (got $grooveRingVerts verts)", grooveRingVerts >= 32)
            assertTrue("$name: central optical well must recess to <= 0.00085m (got $minInnerWellZ)", minInnerWellZ <= 0.00085f)
            assertTrue("$name: central optical well must stay concave <= 0.0012m (got $maxInnerWellZ)", maxInnerWellZ <= 0.0012f)
        }
    }

    @Test
    fun stageAndRightHighwayIsWatertightWithSmoothBeveledStageAndClearSpillway() {
        val raw = GraphicaCabinetMeshes.buildStageAndRightHighwayRaw()
        val stats = auditRawMesh("StageAndRightHighway", raw)
        assertWatertightSolid("StageAndRightHighway", stats)

        // Preserve exact outer playfield & LCD surround envelope
        assertTrue("Stage/Highway xMin >= -0.098 (was ${stats.minX})", stats.minX >= -0.098f)
        assertTrue("Stage/Highway xMax <= +0.198 (was ${stats.maxX})", stats.maxX <= 0.198f)
        assertTrue("Stage/Highway yMin >= +0.086 (was ${stats.minY})", stats.minY >= 0.086f)
        assertTrue("Stage/Highway yMax <= +0.436 (was ${stats.maxY})", stats.maxY <= 0.436f)
        assertTrue("Stage/Highway zMin >= -0.0025 (was ${stats.minZ})", stats.minZ >= -0.0025f)
        assertTrue("Stage/Highway zMax <= +0.0190 (was ${stats.maxZ})", stats.maxZ <= 0.0190f)

        // Verify smooth 28+ segment stage cradle density & clean central ball spillway clearance (x in [-0.011, +0.011], y in [0.188, 0.1935])
        val stageUniqueX = HashSet<Int>()
        var spillwayCollisionVerts = 0
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            if (abs(px) <= 0.0745f && py in 0.193f..0.228f) {
                stageUniqueX.add(kotlin.math.round(px * 2000f).toInt())
            }
            if (abs(px) < 0.0112f && py in 0.184f..0.1925f && pz > 0.001f) {
                spillwayCollisionVerts++
            }
        }
        assertTrue("Expected smooth >= 28-segment stage sweep (unique X bands=${stageUniqueX.size})", stageUniqueX.size >= 28)
        assertEquals("Central ball spillway throat (|x| < 0.0112, y in [0.184, 0.1925]) must stay clear", 0, spillwayCollisionVerts)
    }

    @Test
    fun pinSocketAoCollarIsWatertightWithExactMacroClearance() {
        val raw = ProceduralMeshes.buildPinSocketAoRaw()
        val stats = auditRawMesh("PinSocketAo", raw)
        assertWatertightSolid("PinSocketAo", stats)

        // Exact refined annular dimensions & z-fighting-free elevation above playfield (z = 0)
        assertEquals("PinSocketAo minX", -0.00184f, stats.minX, 1e-6f)
        assertEquals("PinSocketAo maxX", 0.00184f, stats.maxX, 1e-6f)
        assertEquals("PinSocketAo minY", -0.00184f, stats.minY, 1e-6f)
        assertEquals("PinSocketAo maxY", 0.00184f, stats.maxY, 1e-6f)
        assertEquals("PinSocketAo minZ", 0.00004f, stats.minZ, 1e-6f)
        assertEquals("PinSocketAo maxZ", 0.00024f, stats.maxZ, 1e-6f)

        var minR = Float.POSITIVE_INFINITY
        var maxR = 0f
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val r = sqrt(v[b] * v[b] + v[b + 1] * v[b + 1])
            minR = min(minR, r)
            maxR = max(maxR, r)
        }
        assertEquals("PinSocketAo innerR", 0.00090f, minR, 1e-5f)
        assertEquals("PinSocketAo outerR", 0.00184f, maxR, 1e-5f)
    }

    @Test
    fun startMedallionBezelIsWatertightStadiumWithExactDimensions() {
        val raw = ProceduralMeshes.buildStartMedallionBezelRaw()
        val stats = auditRawMesh("StartMedallionBezel", raw)
        assertWatertightSolid("StartMedallionBezel", stats)

        // Exact centered stadium frame bounds: 0.080m x 0.026m x [0.00010, 0.00210]
        assertEquals("StartMedallionBezel minX", -0.040f, stats.minX, 1e-5f)
        assertEquals("StartMedallionBezel maxX", 0.040f, stats.maxX, 1e-5f)
        assertEquals("StartMedallionBezel minY", -0.013f, stats.minY, 1e-5f)
        assertEquals("StartMedallionBezel maxY", 0.013f, stats.maxY, 1e-5f)
        assertEquals("StartMedallionBezel minZ", 0.00010f, stats.minZ, 1e-6f)
        assertEquals("StartMedallionBezel maxZ", 0.00210f, stats.maxZ, 1e-6f)

        // Confirm open inlaid START plate aperture with exact concentric rimWidth = 0.0028m
        val halfStraight = 0.0270f
        var minStadiumR = Float.POSITIVE_INFINITY
        var maxStadiumR = 0f
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]
            val clampedX = px.coerceIn(-halfStraight, halfStraight)
            val dx = px - clampedX
            val r = sqrt(dx * dx + py * py)
            minStadiumR = min(minStadiumR, r)
            maxStadiumR = max(maxStadiumR, r)
        }
        assertEquals("StartMedallionBezel outer semicircular radius", 0.0130f, maxStadiumR, 1e-5f)
        assertEquals("StartMedallionBezel inner aperture radius (outerR - rimWidth)", 0.0102f, minStadiumR, 1e-5f)
    }

    @Test
    fun articulatedGimmickCrystalWingsAreWatertightSymmetricWithinBounds() {
        val rightRaw = GraphicaCabinetMeshes.buildArticulatedGimmickCrystalRaw(isRight = true)
        val leftRaw = GraphicaCabinetMeshes.buildArticulatedGimmickCrystalRaw(isRight = false)
        val right = auditRawMesh("ArticulatedGimmickCrystal_R", rightRaw)
        val left = auditRawMesh("ArticulatedGimmickCrystal_L", leftRaw)

        assertWatertightSolid("ArticulatedGimmickCrystal_R", right)
        assertWatertightSolid("ArticulatedGimmickCrystal_L", left)

        // Strict envelope: x in [0.008, 0.084], y in [-0.022, +0.028], z in [0.0175, 0.0268]
        assertEquals("Right crystal minX", 0.0080f, right.minX, 1e-5f)
        assertEquals("Right crystal maxX", 0.0840f, right.maxX, 1e-5f)
        assertTrue("Right crystal minY >= -0.022 (was ${right.minY})", right.minY >= -0.0220f - 1e-6f)
        assertTrue("Right crystal maxY <= +0.028 (was ${right.maxY})", right.maxY <= 0.0280f + 1e-6f)
        assertTrue("Right crystal spans dramatic Y range", right.minY <= -0.0190f && right.maxY >= 0.0250f)
        assertEquals("Right crystal minZ", 0.0175f, right.minZ, 1e-5f)
        assertEquals("Right crystal maxZ", 0.0268f, right.maxZ, 1e-5f)

        // Exact left/right mirror symmetry across X = 0
        assertEquals("Mirror minX == -maxX", -right.maxX, left.minX, 1e-5f)
        assertEquals("Mirror maxX == -minX", -right.minX, left.maxX, 1e-5f)
        assertEquals("Mirror minY", right.minY, left.minY, 1e-5f)
        assertEquals("Mirror maxY", right.maxY, left.maxY, 1e-5f)
        assertEquals("Mirror minZ", right.minZ, left.minZ, 1e-5f)
        assertEquals("Mirror maxZ", right.maxZ, left.maxZ, 1e-5f)
        assertEquals("Mirror triangle count", right.triangles, left.triangles)
        assertEquals("Mirror signed volume", right.signedVolume, left.signedVolume, right.signedVolume * 1e-4)
    }

    @Test
    fun sengokuArticulatedKatanaBladesAreWatertightSymmetricWithinBounds() {
        val rightRaw = GraphicaCabinetMeshes.buildSengokuArticulatedBladeRaw(isRight = true)
        val leftRaw = GraphicaCabinetMeshes.buildSengokuArticulatedBladeRaw(isRight = false)
        val right = auditRawMesh("SengokuArticulatedBlade_R", rightRaw)
        val left = auditRawMesh("SengokuArticulatedBlade_L", leftRaw)

        assertWatertightSolid("SengokuArticulatedBlade_R", right)
        assertWatertightSolid("SengokuArticulatedBlade_L", left)

        // Strict envelope: x in [0.006, 0.092], y in [-0.010, +0.018], z in [0.0205, 0.0265]
        assertEquals("Right katana minX", 0.0060f, right.minX, 1e-5f)
        assertEquals("Right katana maxX", 0.0920f, right.maxX, 1e-5f)
        assertTrue("Right katana minY >= -0.010 (was ${right.minY})", right.minY >= -0.0100f - 1e-6f)
        assertTrue("Right katana maxY <= +0.018 (was ${right.maxY})", right.maxY <= 0.0180f + 1e-6f)
        assertTrue("Right katana has habaki depth & curved kissaki lift", right.minY <= -0.0090f && right.maxY >= 0.0170f)
        assertEquals("Right katana minZ", 0.0205f, right.minZ, 1e-5f)
        assertEquals("Right katana maxZ", 0.0265f, right.maxZ, 1e-5f)

        // Exact left/right mirror symmetry across X = 0
        assertEquals("Mirror minX == -maxX", -right.maxX, left.minX, 1e-5f)
        assertEquals("Mirror maxX == -minX", -right.minX, left.maxX, 1e-5f)
        assertEquals("Mirror minY", right.minY, left.minY, 1e-5f)
        assertEquals("Mirror maxY", right.maxY, left.maxY, 1e-5f)
        assertEquals("Mirror minZ", right.minZ, left.minZ, 1e-5f)
        assertEquals("Mirror maxZ", right.maxZ, left.maxZ, 1e-5f)
        assertEquals("Mirror triangle count", right.triangles, left.triangles)
        assertEquals("Mirror signed volume", right.signedVolume, left.signedVolume, right.signedVolume * 1e-4)
    }

    @Test
    fun sideFrameCrystalGemsAreWatertightWithAllEightExactPositions() {
        val raw = GraphicaCabinetMeshes.buildSideFrameCrystalGemsRaw()
        val stats = auditRawMesh("SideFrameCrystalGems", raw)
        assertWatertightSolid("SideFrameCrystalGems", stats)

        // Exact outer envelope: 12 crystals at x = ±0.236 ± 0.0108, y = [0.116 - 0.0162, 0.416 + 0.0162], z in [0.0440, 0.0568]
        assertEquals("SideFrameCrystalGems minX", -0.2468f, stats.minX, 1e-5f)
        assertEquals("SideFrameCrystalGems maxX", 0.2468f, stats.maxX, 1e-5f)
        assertEquals("SideFrameCrystalGems minY", 0.0998f, stats.minY, 1e-5f)
        assertEquals("SideFrameCrystalGems maxY", 0.4322f, stats.maxY, 1e-5f)
        assertEquals("SideFrameCrystalGems minZ", 0.0440f, stats.minZ, 1e-5f)
        assertEquals("SideFrameCrystalGems maxZ", 0.0568f, stats.maxZ, 1e-5f)

        // Confirm all 12 distinct crystal tables sit at exact (±0.236, 0.116..0.416, 0.0568)
        val expectedCenters = listOf(-0.236f, 0.236f).flatMap { x ->
            listOf(0.116f, 0.176f, 0.236f, 0.296f, 0.356f, 0.416f).map { y -> x to y }
        }
        val v = raw.vertices
        for ((ex, ey) in expectedCenters) {
            var foundCenter = false
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                if (abs(v[b] - ex) < 1e-5f && abs(v[b + 1] - ey) < 1e-5f && abs(v[b + 2] - 0.0568f) < 1e-5f) {
                    foundCenter = true
                    break
                }
            }
            assertTrue("Expected crisp diamond table center at ($ex, $ey, 0.0568)", foundCenter)
        }
    }

    @Test
    fun facetedJewelIsWatertightBrilliantCutWithinExactBounds() {
        val raw = ProceduralMeshes.buildFacetedJewelRaw()
        val stats = auditRawMesh("FacetedJewel_4.6mm", raw)
        assertWatertightSolid("FacetedJewel_4.6mm", stats)

        assertEquals("FacetedJewel minX", -0.0046f, stats.minX, 1e-6f)
        assertEquals("FacetedJewel maxX", 0.0046f, stats.maxX, 1e-6f)
        assertEquals("FacetedJewel minY", -0.0046f, stats.minY, 1e-6f)
        assertEquals("FacetedJewel maxY", 0.0046f, stats.maxY, 1e-6f)
        assertEquals("FacetedJewel minZ", 0.00010f, stats.minZ, 1e-6f)
        assertEquals("FacetedJewel maxZ", 0.0022f, stats.maxZ, 1e-6f)

        // Verify custom scaled brilliant jewel stays watertight
        val custom = auditRawMesh("FacetedJewel_6.0mm", ProceduralMeshes.buildFacetedJewelRaw(radius = 0.0060f, height = 0.0030f))
        assertWatertightSolid("FacetedJewel_6.0mm", custom)
        assertEquals("Custom jewel maxX", 0.0060f, custom.maxX, 1e-6f)
        assertEquals("Custom jewel maxZ", 0.0030f, custom.maxZ, 1e-6f)
    }

    @Test
    fun microScrewIsWatertightButtonHeadWithCenterSocketDimple() {
        val raw = ProceduralMeshes.buildMicroScrewRaw()
        val stats = auditRawMesh("MicroScrew_1.45mm", raw)
        assertWatertightSolid("MicroScrew_1.45mm", stats)

        assertEquals("MicroScrew minX", -0.00145f, stats.minX, 1e-6f)
        assertEquals("MicroScrew maxX", 0.00145f, stats.maxX, 1e-6f)
        assertEquals("MicroScrew minY", -0.00145f, stats.minY, 1e-6f)
        assertEquals("MicroScrew maxY", 0.00145f, stats.maxY, 1e-6f)
        assertEquals("MicroScrew minZ", 0.00005f, stats.minZ, 1e-6f)
        assertEquals("MicroScrew maxZ", 0.00080f, stats.maxZ, 1e-6f)

        // Verify recessed center socket dimple sits cleanly below the button-head crest (z = 0.00080)
        var centerDimpleZ = Float.POSITIVE_INFINITY
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val r = sqrt(v[b] * v[b] + v[b + 1] * v[b + 1])
            val pz = v[b + 2]
            if (r < 1e-6f && pz > 0.00010f) {
                centerDimpleZ = min(centerDimpleZ, pz)
            }
        }
        assertTrue("Center socket dimple must recess significantly below button-head crest (got $centerDimpleZ)", centerDimpleZ in 0.00025f..0.00055f)

        // Verify custom scaled CNC micro-screw stays watertight
        val custom = auditRawMesh("MicroScrew_2.0mm", ProceduralMeshes.buildMicroScrewRaw(radius = 0.0020f, height = 0.0011f))
        assertWatertightSolid("MicroScrew_2.0mm", custom)
        assertEquals("Custom screw maxX", 0.0020f, custom.maxX, 1e-6f)
        assertEquals("Custom screw maxZ", 0.0011f, custom.maxZ, 1e-6f)
    }

    @Test
    fun hesoFlangePlateIsWatertightWithFourRecessedCounterboreBosses() {
        val raw = ProceduralMeshes.buildHesoFlangePlateRaw()
        val stats = auditRawMesh("HesoFlangePlate", raw)
        assertWatertightSolid("HesoFlangePlate", stats)

        // Exact CNC rounded-rectangle plate bounds centered at (0, 0) -> renderer translates to (0.0, 0.131)
        assertEquals("HesoFlangePlate minX", -0.0258f, stats.minX, 1e-6f)
        assertEquals("HesoFlangePlate maxX", 0.0258f, stats.maxX, 1e-6f)
        assertEquals("HesoFlangePlate minY", -0.0155f, stats.minY, 1e-6f)
        assertEquals("HesoFlangePlate maxY", 0.0155f, stats.maxY, 1e-6f)
        assertEquals("HesoFlangePlate minZ", 0.00008f, stats.minZ, 1e-6f)
        assertEquals("HesoFlangePlate maxZ", 0.00072f, stats.maxZ, 1e-6f)

        // Verify all 4 recessed circular screw bosses at local (±0.0212, ±0.0100) with bossRadius = 0.0024 m, floor z = 0.00042 m
        // so the r = 1.45 mm, z in [0.00005, 0.00080] CNC micro-screw heads visibly seat flush into each boss!
        val bossCenters = arrayOf(
            -0.0212f to 0.0100f,
            0.0212f to 0.0100f,
            -0.0212f to -0.0100f,
            0.0212f to -0.0100f
        )
        val v = raw.vertices
        for ((bx, by) in bossCenters) {
            var foundCenter = false
            var floorRingVerts = 0
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
                val dx = px - bx
                val dy = py - by
                val r = sqrt(dx * dx + dy * dy)
                if (r < 1e-6f && abs(pz - 0.00042f) < 1e-6f) {
                    foundCenter = true
                }
                if (abs(r - 0.0024f) < 2e-5f && abs(pz - 0.00042f) < 1e-6f) {
                    floorRingVerts++
                }
                // Nothing inside the circular screw boss well (r < 0.00238m) may rise above z = 0.00042m!
                if (r < 0.00238f && pz > 0.00010f) {
                    assertTrue(
                        "Screw boss ($bx, $by) must stay recessed at z <= 0.00042m (found z=$pz at r=$r)",
                        pz <= 0.00042f + 1e-6f
                    )
                }
            }
            assertTrue("Expected circular screw boss center at ($bx, $by, 0.00042)", foundCenter)
            assertTrue("Expected >= 20-segment circular screw boss ring at r=0.0024m (got $floorRingVerts)", floorRingVerts >= 20)
        }
    }

    @Test
    fun upperTrayBallTrackAoIsWatertightAndClearsTrayFloorAndAllBalls() {
        val raw = GraphicaCabinetMeshes.buildUpperTrayBallTrackAoRaw()
        val stats = auditRawMesh("UpperTrayBallTrackAo", raw)
        assertWatertightSolid("UpperTrayBallTrackAo", stats)

        // Exact full-width ball-channel span, clearing left cheek (-0.178), right feeder (+0.152),
        // rear chute wall (0.0840), clear acrylic guard (0.1174), and front metallic lip (0.1190)!
        assertEquals("UpperTrayBallTrackAo minX", -0.1700f, stats.minX, 1e-6f)
        assertEquals("UpperTrayBallTrackAo maxX", 0.1480f, stats.maxX, 1e-6f)
        assertEquals("UpperTrayBallTrackAo minZ", 0.0906f, stats.minZ, 1e-6f)
        assertEquals("UpperTrayBallTrackAo maxZ", 0.1164f, stats.maxZ, 1e-6f)
        assertTrue("Track clears clear guard bottom & inner Z (maxZ < 0.1174, maxY < -0.2230)", stats.maxZ < 0.1174f && stats.maxY < -0.2230f)

        // 1. Verify EVERY vertex clears the curved upper ball tray deck floor (zero z-fighting!)
        val v = raw.vertices
        var row0TroughY = Float.POSITIVE_INFINITY
        var row1TroughY = Float.POSITIVE_INFINITY
        var centerDividerY = Float.NEGATIVE_INFINITY
        var frontLipY = Float.NEGATIVE_INFINITY
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            val tSlope = ((px + 0.175f) / 0.330f).coerceIn(0f, 1f)
            val yFloorBase = -0.2266f - 0.0024f * tSlope
            // Upper tray deck in [0.0906..0.1164] sits <= yFloorBase - 0.00014 (even accounting for chord linear interp!)
            assertTrue(
                "Track vertex ($px, $py, $pz) must sit strictly above upper tray deck (floor <= ${yFloorBase - 0.00014f})",
                py >= yFloorBase + 0.00010f
            )
            // Sample twin-rail V-groove profile near center x = 0
            if (abs(px) < 0.001f) {
                if (abs(pz - 0.10860f) < 1e-4f && py > yFloorBase + 0.00020f) row0TroughY = min(row0TroughY, py)
                if (abs(pz - 0.09864f) < 1e-4f && py > yFloorBase + 0.00020f) row1TroughY = min(row1TroughY, py)
                if (pz in 0.1030f..0.1042f) centerDividerY = max(centerDividerY, py)
                if (pz in 0.1138f..0.1154f) frontLipY = max(frontLipY, py)
            }
        }
        assertTrue("Row 0 V-groove trough must recess >= 1.8mm below center divider & front lip", centerDividerY - row0TroughY >= 0.0018f && frontLipY - row0TroughY >= 0.0018f)
        assertTrue("Row 1 V-groove trough must recess >= 1.8mm below center divider", centerDividerY - row1TroughY >= 0.0018f)

        // 2. Verify EVERY vertex stays strictly outside ALL 78 chrome steel balls (r = 5.5 mm) even at max launch jiggle!
        val ballRadius = 0.0055f
        val pitch = 0.0115f
        val xStart = -0.1545f
        val zRow0 = 0.10860f
        val zRow1 = 0.09864f
        val maxJiggleDown = 0.0007f
        val maxJitterZ = 0.00015f
        for (rowIdx in 0..1) {
            val zRow = if (rowIdx == 0) zRow0 else zRow1
            val count = if (rowIdx == 0) 25 else 24
            for (col in 0 until count) {
                val bx = xStart + (col + if (rowIdx == 0) 0f else 0.5f) * pitch
                val tSlope = ((bx + 0.175f) / 0.330f).coerceIn(0f, 1f)
                val byMin = -0.2194f - 0.0024f * tSlope - maxJiggleDown
                // Check every vertex of our track against this ball's worst-case sphere surface (including ±jitterZ)
                for (i in 0 until raw.vertexCount) {
                    val b = i * 9
                    val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
                    if (abs(px - bx) > ballRadius + 0.002f) continue
                    val dzEff = max(0f, abs(pz - zRow) - maxJitterZ)
                    val dy = byMin - py
                    val dist2D = sqrt(dzEff * dzEff + dy * dy)
                    assertTrue(
                        "Track vertex ($px, $py, $pz) clips tray ball row=$rowIdx col=$col at ($bx, $byMin, $zRow): dist=$dist2D < $ballRadius",
                        dist2D >= ballRadius + 0.0003f
                    )
                }
            }
        }
    }

    @Test
    fun lowerDeckChromeTrimIsWatertightAndClearsLowerFasciaWithoutZFighting() {
        val raw = GraphicaCabinetMeshes.buildLowerDeckChromeTrimRaw()
        val stats = auditRawMesh("LowerDeckChromeTrim", raw)
        assertWatertightSolid("LowerDeckChromeTrim", stats)

        // Exact symmetric lower-deck chrome trim envelope cleanly inside cabinet bounds [-0.258, +0.258] x [-0.395, -0.240] x [-0.045, +0.105]
        assertEquals("LowerDeckChromeTrim minX", -0.2544f, stats.minX, 1e-5f)
        assertEquals("LowerDeckChromeTrim maxX", 0.2544f, stats.maxX, 1e-5f)
        assertEquals("LowerDeckChromeTrim minY", -0.3854f, stats.minY, 1e-5f)
        assertEquals("LowerDeckChromeTrim maxY", -0.2586f, stats.maxY, 1e-5f)
        assertEquals("LowerDeckChromeTrim minZ", 0.0495f, stats.minZ, 1e-5f)
        assertEquals("LowerDeckChromeTrim maxZ", 0.1040f, stats.maxZ, 1e-5f)
        assertTrue("LowerDeckChromeTrim must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)

        val v = raw.vertices

        // 1. Verify beveled front lip highlight rail hugs the curved lower ball tray scoop & clears dark lip/bead (zMax <= 0.1020)
        var centerLipMaxZ = Float.NEGATIVE_INFINITY
        var centerLipMaxY = Float.NEGATIVE_INFINITY
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            if (abs(px) < 0.001f && py in -0.330f..-0.315f) {
                centerLipMaxZ = max(centerLipMaxZ, pz)
                centerLipMaxY = max(centerLipMaxY, py)
            }
            // Verify front lip rail vertices (|x| <= 0.145) clear dark side wall (0.0915) on front face & stay out of speaker zones
            if (abs(px) in 0.1455f..0.1575f) {
                assertTrue("Unexpected geometry bridging gap between lower tray lip and speaker frame at x=$px", false)
            }
        }
        assertEquals("Center lip chrome rail front Z clears tray lip (0.1020)", 0.1040f, centerLipMaxZ, 1e-5f)
        assertEquals("Center lip chrome rail top Y clears dark bead (-0.3214)", -0.3200f, centerLipMaxY, 1e-5f)

        // 2. Verify left & right chamfered rectangular speaker bezel picture-frames frame (±0.198, -0.324) cleanly
        //    with proud mirror crown z = 0.0686 (> dark speaker bezel 0.0650) and 100% unobstructed twin louver bays!
        for (sign in listOf(-1f, 1f)) {
            val cx = sign * 0.198f
            val cy = -0.324f
            var frameMaxZ = Float.NEGATIVE_INFINITY
            var frameMinZ = Float.POSITIVE_INFINITY
            var frameVerts = 0
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
                val dx = abs(px - cx)
                val dy = abs(py - cy)
                if (dx <= 0.041f && dy <= 0.038f) {
                    frameVerts++
                    frameMaxZ = max(frameMaxZ, pz)
                    frameMinZ = min(frameMinZ, pz)
                    // Inner louver opening (±0.0324 x ±0.0294) must stay 100% clear!
                    assertTrue(
                        "Speaker bezel chrome frame at cx=$cx must leave louver bay clear (found vertex dx=$dx, dy=$dy)",
                        dx >= 0.0330f || dy >= 0.0298f
                    )
                }
            }
            assertTrue("Expected chamfered speaker picture-frame at cx=$cx (got $frameVerts verts)", frameVerts >= 200)
            assertEquals("Speaker bezel chrome front crown clears dark bezel 0.0650", 0.0686f, frameMaxZ, 1e-5f)
            assertEquals("Speaker bezel chrome rear skirt seats into cheek (< 0.0520)", 0.0495f, frameMinZ, 1e-5f)
        }

        // 3. Verify all 4 subtle mirror-chrome corner rivets at (±0.251, -0.262) & (±0.251, -0.382)
        val rivetExpected = listOf(
            Triple(-0.251f, -0.262f, 0.0566f),
            Triple(0.251f, -0.262f, 0.0566f),
            Triple(-0.251f, -0.382f, 0.0620f),
            Triple(0.251f, -0.382f, 0.0620f)
        )
        for ((rx, ry, expectedPeakZ) in rivetExpected) {
            var foundApex = false
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                if (abs(v[b] - rx) < 1e-5f && abs(v[b + 1] - ry) < 1e-5f && abs(v[b + 2] - expectedPeakZ) < 1e-5f) {
                    foundApex = true
                    break
                }
            }
            assertTrue("Expected domed chrome corner rivet apex at ($rx, $ry, $expectedPeakZ)", foundApex)
        }
    }

    @Test
    fun hesoOpticalLensIsWatertightConvexDomeSeatedInSensorBore() {
        val raw = ProceduralMeshes.buildHesoOpticalLensRaw()
        val stats = auditRawMesh("HesoOpticalLens", raw)
        assertWatertightSolid("HesoOpticalLens", stats)

        // Exact optical lens bounds: radius = 0.0024 m, z in [0.00085, 0.00165], centered at (0, 0)
        assertEquals("HesoOpticalLens minX", -0.00240f, stats.minX, 1e-6f)
        assertEquals("HesoOpticalLens maxX", 0.00240f, stats.maxX, 1e-6f)
        assertEquals("HesoOpticalLens minY", -0.00240f, stats.minY, 1e-6f)
        assertEquals("HesoOpticalLens maxY", 0.00240f, stats.maxY, 1e-6f)
        assertEquals("HesoOpticalLens minZ", 0.00085f, stats.minZ, 1e-6f)
        assertEquals("HesoOpticalLens maxZ", 0.00165f, stats.maxZ, 1e-6f)

        // Verify 24-segment circular perimeter strictly inside Heso optical bore inner radius (~0.0040 m)
        // and convex dome apex protruding cleanly above dark bore floor (0.00110 m) & below bore lip (0.00220 m)
        var maxR = 0f
        var foundApex = false
        var midRingZ = 0f
        var midRingCount = 0
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            val r = sqrt(px * px + py * py)
            maxR = max(maxR, r)
            if (r < 1e-6f && abs(pz - 0.00165f) < 1e-6f) {
                foundApex = true
            }
            if (r in 0.00115f..0.00125f && pz > 0.0010f) {
                midRingZ += pz
                midRingCount++
            }
        }
        assertEquals("HesoOpticalLens outer radius", 0.00240f, maxR, 1e-5f)
        assertTrue("HesoOpticalLens must fit comfortably inside Heso bore inner radius (0.00398 m)", maxR < 0.0039f)
        assertTrue("Expected convex optical dome apex at (0, 0, 0.00165)", foundApex)
        assertTrue("Expected 24-segment intermediate dome ring (got $midRingCount verts)", midRingCount >= 24)
        val avgMidZ = midRingZ / midRingCount
        assertTrue("Optical dome curvature must be strictly convex between shoulder (0.00117) and apex (0.00165), got $avgMidZ", avgMidZ in 0.00145f..0.00160f)
    }

    @Test
    fun impactFlashRingIsWatertightAnnularHaloWithExactBounds() {
        val raw = ProceduralMeshes.buildImpactFlashRingRaw()
        val stats = auditRawMesh("ImpactFlashRing", raw)
        assertWatertightSolid("ImpactFlashRing", stats)

        // Exact ultra-thin annular flash halo ring bounds: innerR = 0.0020 m, outerR = 0.0048 m, z in [0.0000, 0.00045]
        assertEquals("ImpactFlashRing minX", -0.00480f, stats.minX, 1e-6f)
        assertEquals("ImpactFlashRing maxX", 0.00480f, stats.maxX, 1e-6f)
        assertEquals("ImpactFlashRing minY", -0.00480f, stats.minY, 1e-6f)
        assertEquals("ImpactFlashRing maxY", 0.00480f, stats.maxY, 1e-6f)
        assertEquals("ImpactFlashRing minZ", 0.00000f, stats.minZ, 1e-6f)
        assertEquals("ImpactFlashRing maxZ", 0.00045f, stats.maxZ, 1e-6f)

        var minR = Float.POSITIVE_INFINITY
        var maxR = 0f
        var crestVerts = 0
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val r = sqrt(v[b] * v[b] + v[b + 1] * v[b + 1])
            minR = min(minR, r)
            maxR = max(maxR, r)
            if (abs(v[b + 2] - 0.00045f) < 1e-6f) crestVerts++
        }
        assertEquals("ImpactFlashRing innerR", 0.00200f, minR, 1e-5f)
        assertEquals("ImpactFlashRing outerR", 0.00480f, maxR, 1e-5f)
        assertTrue("Expected 24-segment twin-ring flash crest at z=0.00045 (got $crestVerts verts)", crestVerts >= 48)
    }
}
