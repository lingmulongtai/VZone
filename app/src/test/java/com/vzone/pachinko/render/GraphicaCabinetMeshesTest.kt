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
            "DragonPhoenixGimmick" to GraphicaCabinetMeshes.buildDragonPhoenixGimmickRaw(),
            "CrimsonValkyrieGimmick" to GraphicaCabinetMeshes.buildCrimsonValkyrieGimmickRaw(),
            "RoyalPharaohGimmick" to GraphicaCabinetMeshes.buildRoyalPharaohGimmickRaw(),
            "PrismAuroraGimmick" to GraphicaCabinetMeshes.buildPrismAuroraGimmickRaw(),
            "AbyssalTideGimmick" to GraphicaCabinetMeshes.buildAbyssalTideGimmickRaw(),
            "SolarEmperorGimmick" to GraphicaCabinetMeshes.buildSolarEmperorGimmickRaw(),
            "CyberKruunGimmick" to GraphicaCabinetMeshes.buildCyberKruunGimmickRaw(),
            "CosmicLeviathanGimmick" to GraphicaCabinetMeshes.buildCosmicLeviathanGimmickRaw(),
            "MidnightCasinoGimmick" to GraphicaCabinetMeshes.buildMidnightCasinoGimmickRaw(),
            "ChronosOverdriveGimmick" to GraphicaCabinetMeshes.buildChronosOverdriveGimmickRaw(),
            "GoldTowerDestinyGimmick" to GraphicaCabinetMeshes.buildGoldTowerDestinyGimmickRaw()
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
        val crimsonValkyrie = auditRawMesh("CrimsonValkyriePushCap", GraphicaCabinetMeshes.buildCrimsonValkyriePushCapRaw())
        val royalPharaoh = auditRawMesh("RoyalPharaohPushCap", GraphicaCabinetMeshes.buildRoyalPharaohPushCapRaw())
        val prismAurora = auditRawMesh("PrismAuroraPushCap", GraphicaCabinetMeshes.buildPrismAuroraPushCapRaw())
        val abyssalTide = auditRawMesh("AbyssalTidePushCap", GraphicaCabinetMeshes.buildAbyssalTidePushCapRaw())
        val solarEmperor = auditRawMesh("SolarEmperorPushCap", GraphicaCabinetMeshes.buildSolarEmperorPushCapRaw())
        val cyberKruun = auditRawMesh("CyberKruunPushCap", GraphicaCabinetMeshes.buildCyberKruunPushCapRaw())
        val cosmicLeviathan = auditRawMesh("CosmicLeviathanPushCap", GraphicaCabinetMeshes.buildCosmicLeviathanPushCapRaw())
        val midnightCasino = auditRawMesh("MidnightCasinoPushCap", GraphicaCabinetMeshes.buildMidnightCasinoPushCapRaw())
        val chronosOverdrive = auditRawMesh("ChronosOverdrivePushCap", GraphicaCabinetMeshes.buildChronosOverdrivePushCapRaw())
        val goldTowerDestiny = auditRawMesh("GoldTowerDestinyPushCap", GraphicaCabinetMeshes.buildGoldTowerDestinyPushCapRaw())

        assertWatertightSolid("GaroPushCap", garo)
        assertWatertightSolid("HanemonoPushCap", hanemono)
        assertWatertightSolid("HaouPushCap", haou)
        assertWatertightSolid("LupinPushCap", lupin)
        assertWatertightSolid("SengokuPushCap", sengoku)
        assertWatertightSolid("StellarAngelPushCap", stellarAngel)
        assertWatertightSolid("RaijinPushCap", raijin)
        assertWatertightSolid("DragonPhoenixPushCap", dragonPhoenix)
        assertWatertightSolid("CrimsonValkyriePushCap", crimsonValkyrie)
        assertWatertightSolid("RoyalPharaohPushCap", royalPharaoh)
        assertWatertightSolid("PrismAuroraPushCap", prismAurora)
        assertWatertightSolid("AbyssalTidePushCap", abyssalTide)
        assertWatertightSolid("SolarEmperorPushCap", solarEmperor)
        assertWatertightSolid("CyberKruunPushCap", cyberKruun)
        assertWatertightSolid("CosmicLeviathanPushCap", cosmicLeviathan)
        assertWatertightSolid("MidnightCasinoPushCap", midnightCasino)
        assertWatertightSolid("ChronosOverdrivePushCap", chronosOverdrive)
        assertWatertightSolid("GoldTowerDestinyPushCap", goldTowerDestiny)

        // Exact outer diameter & height match across all 22 machine PUSH caps (1e-5 m parity)
        for ((name, cap) in listOf(
            "HaouPushCap" to haou,
            "LupinPushCap" to lupin,
            "SengokuPushCap" to sengoku,
            "StellarAngelPushCap" to stellarAngel,
            "RaijinPushCap" to raijin,
            "DragonPhoenixPushCap" to dragonPhoenix,
            "CrimsonValkyriePushCap" to crimsonValkyrie,
            "RoyalPharaohPushCap" to royalPharaoh,
            "PrismAuroraPushCap" to prismAurora,
            "AbyssalTidePushCap" to abyssalTide,
            "SolarEmperorPushCap" to solarEmperor,
            "CyberKruunPushCap" to cyberKruun,
            "CosmicLeviathanPushCap" to cosmicLeviathan,
            "MidnightCasinoPushCap" to midnightCasino,
            "ChronosOverdrivePushCap" to chronosOverdrive,
            "GoldTowerDestinyPushCap" to goldTowerDestiny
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
    fun stageAndRightHighwayOpenCenterIsWatertightForMultiPlayfieldModes() {
        val raw = GraphicaCabinetMeshes.buildStageAndRightHighwayRaw(includeCenterStage = false)
        val stats = auditRawMesh("StageAndRightHighwayOpenCenter", raw)
        assertWatertightSolid("StageAndRightHighwayOpenCenter", stats)
        assertTrue("OpenCenter variant should be a substantial watertight solid", stats.triangles > 200)
    }

    @Test
    fun stageAndRightHighwayIsWatertightWithSmoothBeveledStageAndClearSpillway() {
        val raw = GraphicaCabinetMeshes.buildStageAndRightHighwayRaw()
        val stats = auditRawMesh("StageAndRightHighway", raw)
        assertWatertightSolid("StageAndRightHighway", stats)

        // Preserve exact outer playfield & LCD surround envelope
        assertEquals("Stage/Highway minX preserved", -0.09520f, stats.minX, 1e-5f)
        assertEquals("Stage/Highway maxX preserved", 0.19600f, stats.maxX, 1e-5f)
        assertEquals("Stage/Highway minY preserved", 0.09028f, stats.minY, 1e-5f)
        assertEquals("Stage/Highway maxY preserved", 0.43300f, stats.maxY, 1e-5f)
        assertEquals("Stage/Highway minZ preserved", -0.00200f, stats.minZ, 1e-5f)
        assertEquals("Stage/Highway maxZ preserved", 0.01820f, stats.maxZ, 1e-5f)

        // Verify smooth 48+ segment stage cradle & curved lower rim density + clean central ball spillway clearance
        val stageUniqueX = HashSet<Int>()
        val lowerRimUniqueX = HashSet<Int>()
        var spillwayCollisionVerts = 0
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            if (abs(px) <= 0.0745f && py in 0.193f..0.228f) {
                stageUniqueX.add(kotlin.math.round(px * 2000f).toInt())
            }
            if (abs(px) <= 0.0745f && py in 0.193f..0.207f) {
                lowerRimUniqueX.add(kotlin.math.round(px * 2000f).toInt())
            }
            if (abs(px) < 0.0112f && py in 0.184f..0.1925f && pz > 0.001f) {
                spillwayCollisionVerts++
            }
        }
        assertTrue("Expected smooth >= 48-segment stage sweep (unique X bands=${stageUniqueX.size})", stageUniqueX.size >= 48)
        assertTrue("Expected smooth >= 48-segment stage lower rim (unique X bands=${lowerRimUniqueX.size})", lowerRimUniqueX.size >= 48)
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
    fun playfieldPerimeterScrewsAreWatertightOnPortalBezelCrown() {
        val raw = ProceduralMeshes.buildPlayfieldPerimeterScrewsRaw()
        val stats = auditRawMesh("PlayfieldPerimeterScrews", raw)
        assertWatertightSolid("PlayfieldPerimeterScrews", stats)
        assertEquals("PerimeterScrews minZ", 0.0468f, stats.minZ, 1e-5f)
        assertEquals("PerimeterScrews maxZ", 0.0504f, stats.maxZ, 1e-5f)
        assertTrue("PerimeterScrews must span symmetric X around portal", stats.minX < -0.200f && stats.maxX > 0.200f)
        assertTrue("PerimeterScrews must span symmetric Y around portal y=0.270", stats.minY < 0.070f && stats.maxY > 0.470f)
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

        // 4. Verify CNC mirror-chrome dispenser hood lip trim bar clears LowerTrayWellDetail hood brow without z-fighting,
        //    stays strictly inside x in [-0.047, +0.047], clears dispenser mouth & upper visor, and sits strictly behind
        //    both the lower tray front catching lip and the existing lower chrome front lip rail!
        val wellDetail = GraphicaCabinetMeshes.buildLowerTrayWellDetailRaw()
        val lowerFascia = GraphicaCabinetMeshes.buildLowerBallTrayAndFasciaRaw()
        var browVerts = 0
        var browMinX = Float.POSITIVE_INFINITY
        var browMaxX = Float.NEGATIVE_INFINITY
        var browMinY = Float.POSITIVE_INFINITY
        var browMaxY = Float.NEGATIVE_INFINITY
        var browMinZ = Float.POSITIVE_INFINITY
        var browMaxZ = Float.NEGATIVE_INFINITY
        var minBrowProud = Float.POSITIVE_INFINITY
        var maxBrowProud = Float.NEGATIVE_INFINITY
        var minBrowRearOffset = Float.POSITIVE_INFINITY
        var maxBrowRearOffset = Float.NEGATIVE_INFINITY
        var browFrontFaceVerts = 0
        var browRearSkirtVerts = 0

        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            if (abs(px) <= 0.055f && py in -0.298f..-0.275f) {
                browVerts++
                browMinX = min(browMinX, px)
                browMaxX = max(browMaxX, px)
                browMinY = min(browMinY, py)
                browMaxY = max(browMaxY, py)
                browMinZ = min(browMinZ, pz)
                browMaxZ = max(browMaxZ, pz)

                val zSill = sampleMeshFrontZ(wellDetail, px, py, zFilterMin = 0.050f, zFilterMax = 0.056f)
                assertTrue("Dispenser sill vertex ($px, $py, $pz) must overlap LowerTrayWellDetail lower spill sill", zSill != null)
                val dz = pz - zSill!!
                // Front flat mirror face corners sit at y = -0.29555 and -0.29465 inside the flat 3c spill sill face
                if (py in -0.29560f..-0.29460f) {
                    if (dz > 0.0005f) {
                        browFrontFaceVerts++
                        minBrowProud = min(minBrowProud, dz)
                        maxBrowProud = max(maxBrowProud, dz)
                    } else if (dz < -0.0005f) {
                        browRearSkirtVerts++
                        minBrowRearOffset = min(minBrowRearOffset, dz)
                        maxBrowRearOffset = max(maxBrowRearOffset, dz)
                    }
                }
            }
        }
        assertTrue("Expected CNC dispenser sill chrome bar geometry (got $browVerts verts)", browVerts >= 60)
        assertTrue("Dispenser sill bar must stay strictly inside x in [-0.047, +0.047] (got [$browMinX, $browMaxX])", browMinX >= -0.047f && browMaxX <= 0.047f)
        assertTrue("Dispenser sill bar must be symmetric in X", abs(browMinX + browMaxX) < 1e-5f)
        assertTrue("Dispenser sill bar must stay inside 3c spill sill [-0.2970, -0.2932] and >10mm below SIDE_3D visor sightline (-0.2839) (got [$browMinY, $browMaxY])", browMinY > -0.2970f && browMaxY < -0.2932f)
        assertTrue("Expected proud front mirror face vertices on dispenser sill bar (got $browFrontFaceVerts)", browFrontFaceVerts >= 18)
        assertTrue("Expected tucked rear skirt vertices on dispenser sill bar (got $browRearSkirtVerts)", browRearSkirtVerts >= 18)
        assertTrue(
            "Dispenser sill bar front face must sit +0.8..1.25mm proud of spill sill (got [${minBrowProud * 1000f}, ${maxBrowProud * 1000f}] mm)",
            minBrowProud >= 0.00080f - 1e-5f && maxBrowProud <= 0.00125f + 1e-5f
        )
        assertTrue(
            "Dispenser sill bar rear skirt must tuck ~-1.0mm into spill sill (got [${minBrowRearOffset * 1000f}, ${maxBrowRearOffset * 1000f}] mm)",
            minBrowRearOffset >= -0.00110f && maxBrowRearOffset <= -0.00085f
        )
        assertEquals("Dispenser sill bar center peak Z (+1.15mm proud of sillMaxZ 0.0534)", 0.05455f, browMaxZ, 1e-5f)

        // Confirm dispenser brow stays strictly behind both the lower tray front lip and existing lower chrome lip rail
        var minFrontLipRailZ = Float.POSITIVE_INFINITY
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            if (abs(v[b]) <= 0.125f && v[b + 1] <= -0.305f) {
                minFrontLipRailZ = min(minFrontLipRailZ, v[b + 2])
            }
        }
        var minTrayFrontLipZ = Float.POSITIVE_INFINITY
        val fv = lowerFascia.vertices
        for (i in 0 until lowerFascia.vertexCount) {
            val b = i * 9
            if (abs(fv[b]) <= 0.125f && fv[b + 1] in -0.335f..-0.312f && fv[b + 2] >= 0.080f) {
                minTrayFrontLipZ = min(minTrayFrontLipZ, fv[b + 2])
            }
        }
        val browToChromeRailGap = minFrontLipRailZ - browMaxZ
        val browToTrayLipGap = minTrayFrontLipZ - browMaxZ
        assertTrue("Dispenser brow must stay strictly behind lower chrome lip rail (gap=$browToChromeRailGap)", browToChromeRailGap >= 0.030f)
        assertTrue("Dispenser brow must stay strictly behind lower tray front lip (gap=$browToTrayLipGap)", browToTrayLipGap >= 0.025f)

        println(
            "LOWER_CHROME_DISPENSER_BROW x=[${"%.5f".format(browMinX)},${"%.5f".format(browMaxX)}] " +
                "y=[${"%.5f".format(browMinY)},${"%.5f".format(browMaxY)}] z=[${"%.5f".format(browMinZ)},${"%.5f".format(browMaxZ)}] " +
                "proud=[${"%.2f".format(minBrowProud * 1000f)},${"%.2f".format(maxBrowProud * 1000f)}]mm " +
                "tuck=[${"%.2f".format(minBrowRearOffset * 1000f)},${"%.2f".format(maxBrowRearOffset * 1000f)}]mm " +
                "trayLipGap=${"%.2f".format(browToTrayLipGap * 1000f)}mm chromeRailGap=${"%.2f".format(browToChromeRailGap * 1000f)}mm"
        )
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

    /**
     * Exact XY-projected front-face Z sampler over any front-facing (`nz > 0.1`) triangles of [mesh]
     * whose vertex Z lies inside [zFilterMin, zFilterMax]. Used to verify real sub-mm clearance against
     * actual triangulated cabinet armor & tray surfaces (zero z-fighting, zero floating).
     */
    private fun sampleMeshFrontZ(
        mesh: RawMesh,
        x: Float,
        y: Float,
        zFilterMin: Float = Float.NEGATIVE_INFINITY,
        zFilterMax: Float = Float.POSITIVE_INFINITY
    ): Float? {
        val v = mesh.vertices
        val idx = mesh.indices
        var best = Float.NEGATIVE_INFINITY
        for (t in 0 until mesh.indexCount step 3) {
            val b0 = idx[t] * 9
            val b1 = idx[t + 1] * 9
            val b2 = idx[t + 2] * 9
            val x0 = v[b0]; val y0 = v[b0 + 1]; val z0 = v[b0 + 2]
            val x1 = v[b1]; val y1 = v[b1 + 1]; val z1 = v[b1 + 2]
            val x2 = v[b2]; val y2 = v[b2 + 1]; val z2 = v[b2 + 2]
            if (max(z0, max(z1, z2)) < zFilterMin || min(z0, min(z1, z2)) > zFilterMax) continue
            val minTx = min(x0, min(x1, x2))
            val maxTx = max(x0, max(x1, x2))
            val minTy = min(y0, min(y1, y2))
            val maxTy = max(y0, max(y1, y2))
            if (x < minTx - 1e-5f || x > maxTx + 1e-5f || y < minTy - 1e-5f || y > maxTy + 1e-5f) continue
            val e1x = x1 - x0; val e1y = y1 - y0; val e1z = z1 - z0
            val e2x = x2 - x0; val e2y = y2 - y0; val e2z = z2 - z0
            val cnz = e1x * e2y - e1y * e2x
            val cnx = e1y * e2z - e1z * e2y
            val cny = e1z * e2x - e1x * e2z
            val cLen = sqrt(cnx * cnx + cny * cny + cnz * cnz)
            if (cLen < 1e-12f || cnz / cLen <= 0.1f) continue
            val v2x = x - x0; val v2y = y - y0
            val u = (v2x * e2y - e2x * v2y) / cnz
            val w = (e1x * v2y - v2x * e1y) / cnz
            if (u >= -1e-4f && w >= -1e-4f && u + w <= 1f + 1e-4f) {
                val z = z0 + u * e1z + w * e2z
                if (z > best) best = z
            }
        }
        return if (best.isFinite()) best else null
    }

    @Test
    fun midDeckChromeAccentIsWatertightAndClearsMidConsoleWithoutZFighting() {
        val raw = GraphicaCabinetMeshes.buildMidDeckChromeAccentRaw()
        val stats = auditRawMesh("MidDeckChromeAccent", raw)
        assertWatertightSolid("MidDeckChromeAccent", stats)

        val whiteArmor = GraphicaCabinetMeshes.buildGraphicaWhiteArmorRaw()
        val whiteStats = auditRawMesh("GraphicaWhiteArmor", whiteArmor)
        assertWatertightSolid("GraphicaWhiteArmor", whiteStats)

        val blackArmor = GraphicaCabinetMeshes.buildGraphicaBlackArmorRaw()
        val blackStats = auditRawMesh("GraphicaBlackArmor_MidRef", blackArmor)
        assertWatertightSolid("GraphicaBlackArmor_MidRef", blackStats)

        val ledHousing = GraphicaCabinetMeshes.buildGraphicaLedHousingRaw()
        val ledWings = GraphicaCabinetMeshes.buildGraphicaLedWingsRaw()

        // Cabinet mid-console bounds (strictly above upper ball tray y <= -0.194, within cabinet X)
        assertTrue("MidDeckChromeAccent minX >= -0.254 (was ${stats.minX})", stats.minX >= -0.254f)
        assertTrue("MidDeckChromeAccent maxX <= +0.254 (was ${stats.maxX})", stats.maxX <= 0.254f)
        assertTrue("MidDeckChromeAccent minY >= -0.190 clearing upper ball tray (was ${stats.minY})", stats.minY >= -0.190f)
        assertTrue("MidDeckChromeAccent maxY <= +0.010 (was ${stats.maxY})", stats.maxY <= 0.010f)

        val v = raw.vertices
        var minRailProud = Float.POSITIVE_INFINITY
        var maxRailProud = Float.NEGATIVE_INFINITY
        var maxRailRearOffset = Float.NEGATIVE_INFINITY
        var minRailRearOffset = Float.POSITIVE_INFINITY
        var railCrownVerts = 0
        var podBezelVerts = 0
        var podMaxZ = Float.NEGATIVE_INFINITY
        var podMinZ = Float.POSITIVE_INFINITY
        var diaBezelVerts = 0
        var diaMaxZ = Float.NEGATIVE_INFINITY
        var diaMinZ = Float.POSITIVE_INFINITY

        // Collect all lower-wing LED prism vertices for strict zero-overlap verification
        val ledV = ledWings.vertices
        val prismPts = ArrayList<Triple<Float, Float, Float>>()
        for (i in 0 until ledWings.vertexCount) {
            val b = i * 9
            val lx = ledV[b]; val ly = ledV[b + 1]; val lz = ledV[b + 2]
            if (abs(lx) >= 0.064f && ly in -0.084f..0.032f) {
                prismPts.add(Triple(lx, ly, lz))
            }
        }
        val ledHV = ledHousing.vertices

        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]

            // 1. Strict PUSH tower (center (0, -0.064), base r = 0.066m) clearance
            val dPush = sqrt(px * px + (py - (-0.064f)) * (py - (-0.064f)))
            assertTrue("Vertex ($px,$py,$pz) clips PUSH tower (r=$dPush < 0.068)", dPush >= 0.068f)

            // 2. Strict rotary handle base + thumb-rest shroud (center (+0.184, -0.146), r = 0.0508m) clearance
            val dHandle = sqrt((px - 0.184f) * (px - 0.184f) + (py - (-0.146f)) * (py - (-0.146f)))
            assertTrue("Vertex ($px,$py,$pz) clips rotary handle (r=$dHandle < 0.053)", dHandle >= 0.053f)

            // Classify vertex into 1a (wing rails), 1b (top-right 3-button pod bezel), or 1c (bottom diamond collar)
            val isDiamond = abs(px) <= 0.030f && py in -0.180f..-0.132f
            val isPod = px in 0.094f..0.180f && py in -0.026f..0.007f
            when {
                isDiamond -> {
                    diaBezelVerts++
                    diaMaxZ = max(diaMaxZ, pz)
                    diaMinZ = min(diaMinZ, pz)
                    // Inner diamond aperture must stay 100% clear of central LED diamondGem (rx=0.0155, ry=0.0135)
                    val normDia = abs(px) / 0.0155f + abs(py - (-0.156f)) / 0.0135f
                    assertTrue("Diamond collar clips central LED diamondGem at ($px,$py): norm=$normDia", normDia >= 1.07f)
                }
                isPod -> {
                    podBezelVerts++
                    podMaxZ = max(podMaxZ, pz)
                    podMinZ = min(podMinZ, pz)
                    // All 3 tactile buttons must protrude unobstructed inside the picture-frame bezel aperture
                    val buttons = arrayOf(
                        Triple(0.112f, -0.012f, 0.0065f),
                        Triple(0.138f, -0.010f, 0.0115f),
                        Triple(0.165f, -0.008f, 0.0065f)
                    )
                    for ((bx, by, br) in buttons) {
                        val db = sqrt((px - bx) * (px - bx) + (py - by) * (py - by))
                        assertTrue("Pod bezel clips button ($bx,$by,r=$br) at ($px,$py): dist=$db", db >= br + 0.00025f)
                    }
                    // Verify zero overlap with LED prism blocks
                    for ((lx, ly, lz) in prismPts) {
                        if (abs(px - lx) < 0.003f && abs(py - ly) < 0.003f && abs(pz - lz) < 0.003f) {
                            val d3 = sqrt((px - lx) * (px - lx) + (py - ly) * (py - ly) + (pz - lz) * (pz - lz))
                            assertTrue("Pod bezel overlaps LED prism at ($px,$py,$pz) vs ($lx,$ly,$lz): d=$d3", d3 >= 0.00025f)
                        }
                    }
                }
                else -> {
                    // 1a. Swept upper & lower wing chrome accent rails: check exact clearance vs ACTUAL triangulated white armor!
                    val zArmor = sampleMeshFrontZ(whiteArmor, px, py)
                    assertTrue("Wing rail vertex ($px,$py,$pz) must lie over GraphicaWhiteArmor front face", zArmor != null)
                    val dz = pz - zArmor!!
                    if (dz > 0.0011f) {
                        railCrownVerts++
                        minRailProud = min(minRailProud, dz)
                        maxRailProud = max(maxRailProud, dz)
                    } else if (dz < -0.0005f) {
                        minRailRearOffset = min(minRailRearOffset, dz)
                        maxRailRearOffset = max(maxRailRearOffset, dz)
                    }
                    // Strictly clear of LED housing & LED prisms
                    for (j in 0 until ledHousing.vertexCount) {
                        val lb = j * 9
                        val dx = px - ledHV[lb]; val dy = py - ledHV[lb + 1]
                        if (abs(dx) < 0.004f && abs(dy) < 0.004f) {
                            val d2 = sqrt(dx * dx + dy * dy)
                            assertTrue("Wing rail clips LED housing at ($px,$py): dist=$d2", d2 >= 0.0030f)
                        }
                    }
                }
            }
        }

        // Verify all 3 luxury mid-deck chrome assemblies present & within exact tolerances
        assertTrue("Expected >= 160 proud wing rail crown verts (got $railCrownVerts)", railCrownVerts >= 160)
        assertTrue(
            "Wing rail crown must sit +0.8..1.6mm proud of white armor (got [${minRailProud * 1000f}, ${maxRailProud * 1000f}] mm)",
            minRailProud >= 0.00080f && maxRailProud <= 0.00160f
        )
        assertTrue(
            "Wing rail rear skirt must tuck ~-1.2mm behind white armor (got [${minRailRearOffset * 1000f}, ${maxRailRearOffset * 1000f}] mm)",
            minRailRearOffset >= -0.00145f && maxRailRearOffset <= -0.00105f
        )

        assertTrue("Expected 3-button pod bezel verts (got $podBezelVerts)", podBezelVerts >= 200)
        val rightTrayFaceZ = sampleMeshFrontZ(blackArmor, 0.138f, -0.024f, zFilterMin = 0.072f, zFilterMax = 0.078f)!!
        assertEquals("Pod bezel rear skirt tucks -1.2mm behind rightTrayPoly", rightTrayFaceZ - 0.0012f, podMinZ, 1e-5f)
        assertEquals("Pod bezel mirror crown sits +1.4mm proud of rightTrayPoly", rightTrayFaceZ + 0.0014f, podMaxZ, 1e-5f)

        assertTrue("Expected bottom diamond collar bezel verts (got $diaBezelVerts)", diaBezelVerts >= 120)
        val emblemFaceZ = sampleMeshFrontZ(blackArmor, 0.0f, -0.156f, zFilterMin = 0.093f, zFilterMax = 0.097f)!!
        val cradleFaceZ = sampleMeshFrontZ(blackArmor, 0.032f, -0.156f, zFilterMin = 0.089f, zFilterMax = 0.094f)!!
        assertEquals("Diamond collar rear skirt tucks -1.2mm behind V-cradle", cradleFaceZ - 0.0012f, diaMinZ, 1e-5f)
        assertEquals("Diamond collar mirror crown sits +1.5mm proud of black emblemFrame", emblemFaceZ + 0.0015f, diaMaxZ, 1e-5f)

        println(
            "MID_DECK_CLEARANCE railProud=[${"%.2f".format(minRailProud * 1000f)},${"%.2f".format(maxRailProud * 1000f)}]mm " +
                "railSkirt=[${"%.2f".format(minRailRearOffset * 1000f)},${"%.2f".format(maxRailRearOffset * 1000f)}]mm " +
                "podProud=${"%.2f".format((podMaxZ - rightTrayFaceZ) * 1000f)}mm " +
                "diaProud=${"%.2f".format((diaMaxZ - emblemFaceZ) * 1000f)}mm"
        )
    }

    @Test
    fun lowerTrayWellDetailIsWatertightInsideWellAndClearsLipAndChromeTrim() {
        val raw = GraphicaCabinetMeshes.buildLowerTrayWellDetailRaw()
        val stats = auditRawMesh("LowerTrayWellDetail", raw)
        assertWatertightSolid("LowerTrayWellDetail", stats)

        val lowerFascia = GraphicaCabinetMeshes.buildLowerBallTrayAndFasciaRaw()
        val lowerChrome = GraphicaCabinetMeshes.buildLowerDeckChromeTrimRaw()

        // 1. Strict interior well X/Y bounds:
        //    Side walls sit at |x| = 0.133m, upper visor brow at y >= -0.276m, basin floor <= -0.341m
        assertEquals("Well detail minX strictly inside side wall (-0.133)", -0.1230f, stats.minX, 1e-5f)
        assertEquals("Well detail maxX strictly inside side wall (+0.133)", 0.1230f, stats.maxX, 1e-5f)
        assertTrue("Well detail minY strictly clears basin floor (-0.341), got ${stats.minY}", stats.minY >= -0.3360f)
        assertTrue("Well detail maxY strictly clears upper visor brow (-0.276), got ${stats.maxY}", stats.maxY <= -0.2775f)
        assertTrue("Well detail minZ stays strictly in front of tray rear bulkhead (0.0350), got ${stats.minZ}", stats.minZ >= 0.0390f)

        // 2. Strict clearance strictly BEHIND both the lower tray front catching lip & lower chrome front lip rail!
        var minLipRailZ = Float.POSITIVE_INFINITY
        val cv = lowerChrome.vertices
        for (i in 0 until lowerChrome.vertexCount) {
            val b = i * 9
            if (abs(cv[b]) <= 0.125f && cv[b + 1] <= -0.305f) {
                minLipRailZ = min(minLipRailZ, cv[b + 2])
            }
        }
        var minTrayLipInnerZ = Float.POSITIVE_INFINITY
        val fv = lowerFascia.vertices
        for (i in 0 until lowerFascia.vertexCount) {
            val b = i * 9
            val fx = fv[b]; val fy = fv[b + 1]; val fz = fv[b + 2]
            if (abs(fx) <= 0.125f && fy in -0.335f..-0.312f && fz >= 0.080f) {
                minTrayLipInnerZ = min(minTrayLipInnerZ, fz)
            }
        }
        val chromeLipClearance = minLipRailZ - stats.maxZ
        val trayLipClearance = minTrayLipInnerZ - stats.maxZ
        assertTrue(
            "Well detail maxZ (${stats.maxZ}) must stay strictly behind lower chrome lip rail ($minLipRailZ), gap=$chromeLipClearance",
            chromeLipClearance >= 0.025f
        )
        assertTrue(
            "Well detail maxZ (${stats.maxZ}) must stay strictly behind lower tray front catching lip ($minTrayLipInnerZ), gap=$trayLipClearance",
            trayLipClearance >= 0.022f
        )

        // 3. Verify all 9 sculpted vertical structural/acoustic diffuser ribs sit +1.2..2.8mm proud
        //    of the ACTUAL triangulated lower tray chute backwall (zero z-fighting!)
        val expectedRibXs = floatArrayOf(-0.112f, -0.084f, -0.056f, -0.028f, 0.000f, 0.028f, 0.056f, 0.084f, 0.112f)
        val v = raw.vertices
        var minRibProud = Float.POSITIVE_INFINITY
        var maxRibProud = Float.NEGATIVE_INFINITY
        var hoodMaxZ = Float.NEGATIVE_INFINITY
        var hoodVerts = 0

        for (rx in expectedRibXs) {
            var foundRibCrown = false
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
                if (abs(px - rx) <= 0.0014f && py in -0.331f..-0.301f) {
                    val zWall = sampleMeshFrontZ(lowerFascia, px, py, zFilterMin = 0.036f, zFilterMax = 0.068f)
                    if (zWall != null) {
                        val dz = pz - zWall
                        if (dz >= 0.0018f && dz <= 0.0030f) {
                            foundRibCrown = true
                            minRibProud = min(minRibProud, dz)
                            maxRibProud = max(maxRibProud, dz)
                        }
                    }
                }
            }
            assertTrue("Expected sculpted vertical diffuser rib crown at x=$rx proud of chute backwall", foundRibCrown)
        }
        assertTrue(
            "Vertical diffuser ribs must sit +1.2..2.8mm proud of tray backwall (got [${minRibProud * 1000f}, ${maxRibProud * 1000f}] mm)",
            minRibProud >= 0.0012f && maxRibProud <= 0.0028f
        )

        // 4. Verify centered upper ball-dispenser outlet hood/slot in x in [-0.048, +0.048], y in [-0.297, -0.278]
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            if (abs(px) <= 0.0485f && py in -0.2975f..-0.2775f && pz >= 0.0520f) {
                hoodVerts++
                hoodMaxZ = max(hoodMaxZ, pz)
            }
        }
        assertTrue("Expected upper ball-dispenser outlet hood geometry (got $hoodVerts verts)", hoodVerts >= 60)
        assertEquals("Upper dispenser outlet hood brow front Z", 0.0574f, hoodMaxZ, 1e-5f)

        println(
            "LOWER_WELL_CLEARANCE ribProud=[${"%.2f".format(minRibProud * 1000f)},${"%.2f".format(maxRibProud * 1000f)}]mm " +
                "hoodMaxZ=${"%.4f".format(hoodMaxZ)} trayLipMinZ=${"%.4f".format(minTrayLipInnerZ)} " +
                "trayLipGap=${"%.2f".format(trayLipClearance * 1000f)}mm " +
                "chromeLipMinZ=${"%.4f".format(minLipRailZ)} chromeLipGap=${"%.2f".format(chromeLipClearance * 1000f)}mm"
        )
    }

    @Test
    fun crimsonValkyrieGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildCrimsonValkyrieGimmickRaw()
        val stats = auditRawMesh("CrimsonValkyrieGimmick", raw)
        assertWatertightSolid("CrimsonValkyrieGimmick", stats)

        // Exact envelope parity with DragonPhoenixGimmick / RaijinGodGimmick:
        // x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("CrimsonValkyrieGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("CrimsonValkyrieGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("CrimsonValkyrieGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("CrimsonValkyrieGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("CrimsonValkyrieGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("CrimsonValkyrieGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Twin Aegis thruster wings must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Crown spear & ventral keel must be symmetric in Y", abs(stats.minY + stats.maxY) < 1e-5f)
        assertTrue(
            "CrimsonValkyrieGimmick triangle count should be in [5000, 8500] (was ${stats.triangles})",
            stats.triangles in 5000..8500
        )
    }

    @Test
    fun crimsonValkyriePushCapIsWatertightAndMatchesAllPushCapBounds() {
        val raw = GraphicaCabinetMeshes.buildCrimsonValkyriePushCapRaw()
        val stats = auditRawMesh("CrimsonValkyriePushCap", raw)
        assertWatertightSolid("CrimsonValkyriePushCap", stats)

        val dragon = auditRawMesh("DragonPhoenixPushCap_Ref", GraphicaCabinetMeshes.buildDragonPhoenixPushCapRaw())
        assertEquals("CrimsonValkyriePushCap minX vs DragonPhoenix", dragon.minX, stats.minX, 1e-5f)
        assertEquals("CrimsonValkyriePushCap maxX vs DragonPhoenix", dragon.maxX, stats.maxX, 1e-5f)
        assertEquals("CrimsonValkyriePushCap minY vs DragonPhoenix", dragon.minY, stats.minY, 1e-5f)
        assertEquals("CrimsonValkyriePushCap maxY vs DragonPhoenix", dragon.maxY, stats.maxY, 1e-5f)
        assertEquals("CrimsonValkyriePushCap minZ vs DragonPhoenix", dragon.minZ, stats.minZ, 1e-5f)
        assertEquals("CrimsonValkyriePushCap maxZ vs DragonPhoenix", dragon.maxZ, stats.maxZ, 1e-5f)
        assertTrue(
            "CrimsonValkyriePushCap triangle count should be in [4000, 6500] (was ${stats.triangles})",
            stats.triangles in 4000..6500
        )
    }

    @Test
    fun royalPharaohGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildRoyalPharaohGimmickRaw()
        val stats = auditRawMesh("RoyalPharaohGimmick", raw)
        assertWatertightSolid("RoyalPharaohGimmick", stats)

        // Exact envelope parity with CrimsonValkyrieGimmick / DragonPhoenixGimmick:
        // x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("RoyalPharaohGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("RoyalPharaohGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("RoyalPharaohGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("RoyalPharaohGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("RoyalPharaohGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("RoyalPharaohGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Art-Deco Falcon Wings must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Royal Crown & Ankh Obelisk must span exact symmetric Y", abs(stats.minY + stats.maxY) < 1e-5f)
        assertTrue(
            "RoyalPharaohGimmick triangle count should be in [5000, 8000] (was ${stats.triangles})",
            stats.triangles in 5000..8000
        )
    }

    @Test
    fun royalPharaohPushCapIsWatertightAndMatchesAllPushCapBounds() {
        val raw = GraphicaCabinetMeshes.buildRoyalPharaohPushCapRaw()
        val stats = auditRawMesh("RoyalPharaohPushCap", raw)
        assertWatertightSolid("RoyalPharaohPushCap", stats)

        val crimson = auditRawMesh("CrimsonValkyriePushCap_Ref", GraphicaCabinetMeshes.buildCrimsonValkyriePushCapRaw())
        assertEquals("RoyalPharaohPushCap minX vs CrimsonValkyrie", crimson.minX, stats.minX, 1e-5f)
        assertEquals("RoyalPharaohPushCap maxX vs CrimsonValkyrie", crimson.maxX, stats.maxX, 1e-5f)
        assertEquals("RoyalPharaohPushCap minY vs CrimsonValkyrie", crimson.minY, stats.minY, 1e-5f)
        assertEquals("RoyalPharaohPushCap maxY vs CrimsonValkyrie", crimson.maxY, stats.maxY, 1e-5f)
        assertEquals("RoyalPharaohPushCap minZ vs CrimsonValkyrie", crimson.minZ, stats.minZ, 1e-5f)
        assertEquals("RoyalPharaohPushCap maxZ vs CrimsonValkyrie", crimson.maxZ, stats.maxZ, 1e-5f)
        assertTrue(
            "RoyalPharaohPushCap triangle count should be in [4500, 6500] (was ${stats.triangles})",
            stats.triangles in 4500..6500
        )
    }

    @Test
    fun prismAuroraGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildPrismAuroraGimmickRaw()
        val stats = auditRawMesh("PrismAuroraGimmick", raw)
        assertWatertightSolid("PrismAuroraGimmick", stats)

        // Exact envelope parity:
        // x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("PrismAuroraGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("PrismAuroraGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("PrismAuroraGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("PrismAuroraGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("PrismAuroraGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("PrismAuroraGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Twin refracting crystal wings must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Aurora crown & pendulum spires must span exact symmetric Y", abs(stats.minY + stats.maxY) < 1e-5f)
    }

    @Test
    fun abyssalTideGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildAbyssalTideGimmickRaw()
        val stats = auditRawMesh("AbyssalTideGimmick", raw)
        assertWatertightSolid("AbyssalTideGimmick", stats)

        // Exact envelope parity:
        // x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("AbyssalTideGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("AbyssalTideGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("AbyssalTideGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("AbyssalTideGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("AbyssalTideGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("AbyssalTideGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Dual swept hydro-fin blades must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Trident crest & keel anchor must span exact symmetric Y", abs(stats.minY + stats.maxY) < 1e-5f)
    }

    @Test
    fun sideInterlockClawsAreWatertightSymmetricWithinBounds() {
        val rightRaw = GraphicaCabinetMeshes.buildSideInterlockClawRaw(isRight = true)
        val leftRaw = GraphicaCabinetMeshes.buildSideInterlockClawRaw(isRight = false)
        val right = auditRawMesh("SideInterlockClaw_R", rightRaw)
        val left = auditRawMesh("SideInterlockClaw_L", leftRaw)

        assertWatertightSolid("SideInterlockClaw_R", right)
        assertWatertightSolid("SideInterlockClaw_L", left)

        // Exact Z clearance strictly in front of z = 0.028 m front glass (z in [0.0420, 0.0560])
        assertEquals("Right claw minZ", 0.0420f, right.minZ, 1e-5f)
        assertEquals("Right claw maxZ", 0.0560f, right.maxZ, 1e-5f)
        assertEquals("Right claw tip reaches exact -0.1635m for center interlock", -0.1635f, right.minX, 1e-5f)
        assertEquals("Right claw pivot outer radius", 0.0150f, right.maxX, 1e-5f)
        assertTrue("Right claw Y envelope stays compact (got [${right.minY}, ${right.maxY}])", right.minY >= -0.0480f && right.maxY <= 0.0220f)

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
    fun rotatingHaloGearIsWatertightWithTwelveTeethAndVCrest() {
        val raw = GraphicaCabinetMeshes.buildRotatingHaloGearRaw()
        val stats = auditRawMesh("RotatingHaloGear", raw)
        assertWatertightSolid("RotatingHaloGear", stats)

        // Exact outer 12-tooth gear diameter & Z profile (clears portal bezel z = 0.0488 when mounted at z = 0.048)
        assertEquals("RotatingHaloGear minX", -0.0440f, stats.minX, 1e-5f)
        assertEquals("RotatingHaloGear maxX", 0.0440f, stats.maxX, 1e-5f)
        assertEquals("RotatingHaloGear minY", -0.0440f, stats.minY, 1e-5f)
        assertEquals("RotatingHaloGear maxY", 0.0440f, stats.maxY, 1e-5f)
        assertEquals("RotatingHaloGear minZ", 0.0010f, stats.minZ, 1e-5f)
        assertEquals("RotatingHaloGear maxZ", 0.0130f, stats.maxZ, 1e-5f)

        // Verify all 12 distinct outer gear teeth occupy all 12 x 30-degree angular sectors!
        val toothSectors = HashSet<Int>()
        var vCrestPeakCount = 0
        val v = raw.vertices
        for (i in 0 until raw.vertexCount) {
            val b = i * 9
            val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
            val r = sqrt(px * px + py * py)
            if (r >= 0.0432f) {
                val deg = ((kotlin.math.atan2(py.toDouble(), px.toDouble()) * 180.0 / kotlin.math.PI) + 375.0) % 360.0
                toothSectors.add((deg / 30.0).toInt() % 12)
            }
            if (pz >= 0.0128f && r <= 0.030f) {
                vCrestPeakCount++
            }
        }
        assertEquals("Expected all 12 radial gear teeth sectors", 12, toothSectors.size)
        assertTrue("Expected sculpted rising faceted V-crest peaking near z = 0.0130m (got $vCrestPeakCount verts)", vCrestPeakCount >= 6)
    }

    @Test
    fun topPatoBeaconAssemblyIsWatertightWithClearInnerReflector() {
        val collarRaw = GraphicaCabinetMeshes.buildTopPatoCollarRaw()
        val beaconRaw = GraphicaCabinetMeshes.buildTopPatoBeaconRaw()
        val reflectorRaw = GraphicaCabinetMeshes.buildTopPatoReflectorRaw()

        val collar = auditRawMesh("TopPatoCollar", collarRaw)
        val beacon = auditRawMesh("TopPatoBeacon", beaconRaw)
        val reflector = auditRawMesh("TopPatoReflector", reflectorRaw)

        assertWatertightSolid("TopPatoCollar", collar)
        assertWatertightSolid("TopPatoBeacon", beacon)
        assertWatertightSolid("TopPatoReflector", reflector)

        // Verify fluted beacon dome bounds & 24 Fresnel flutes around Y axis
        assertEquals("TopPatoBeacon minY", -0.0055f, beacon.minY, 1e-5f)
        assertEquals("TopPatoBeacon maxY", 0.0360f, beacon.maxY, 1e-5f)
        assertTrue("TopPatoBeacon symmetric in X", abs(beacon.minX + beacon.maxX) < 1e-5f)
        assertTrue("TopPatoBeacon symmetric in Z", abs(beacon.minZ + beacon.maxZ) < 1e-5f)
        assertEquals("TopPatoBeacon outer flute crest radius", 0.0249f, beacon.maxX, 1e-4f)

        // Verify spinning inner reflector fits strictly inside the fluted dome trough (r = 0.0227 m) with >= 5 mm clearance!
        var maxReflectorR = 0f
        val rv = reflectorRaw.vertices
        for (i in 0 until reflectorRaw.vertexCount) {
            val b = i * 9
            val r = sqrt(rv[b] * rv[b] + rv[b + 2] * rv[b + 2])
            maxReflectorR = max(maxReflectorR, r)
        }
        assertTrue("Reflector max radial extent ($maxReflectorR) must clear dome inner trough (0.0227m) by >= 4.5mm", maxReflectorR <= 0.0180f)
        assertTrue("Reflector Y bounds [${reflector.minY}, ${reflector.maxY}] must stay strictly inside dome", reflector.minY > beacon.minY && reflector.maxY < beacon.maxY - 0.006f)

        // Verify chrome collar anchors behind dome into cabinet crown plinth (minZ <= -0.030) and seats below dome base
        assertTrue("Collar rear bracket extends back to anchor into plinth (minZ=${collar.minZ})", collar.minZ <= -0.030f)
        assertEquals("Collar bottom Y", -0.0220f, collar.minY, 1e-5f)
        assertEquals("Collar top Y", -0.0040f, collar.maxY, 1e-5f)
    }

    @Test
    fun playfieldPlasticGuidesAndTrimAreWatertightWithClearPlayfieldBounds() {
        val digiGuidesRaw = ProceduralMeshes.buildPlayfieldPlasticGuidesRaw(isHanemono = false)
        val haneGuidesRaw = ProceduralMeshes.buildPlayfieldPlasticGuidesRaw(isHanemono = true)
        val digiTrimRaw = ProceduralMeshes.buildPlayfieldPlasticTrimRaw(isHanemono = false)
        val haneTrimRaw = ProceduralMeshes.buildPlayfieldPlasticTrimRaw(isHanemono = true)

        val digiGuides = auditRawMesh("PlayfieldPlasticGuides_Digipachi", digiGuidesRaw)
        val haneGuides = auditRawMesh("PlayfieldPlasticGuides_Hanemono", haneGuidesRaw)
        val digiTrim = auditRawMesh("PlayfieldPlasticTrim_Digipachi", digiTrimRaw)
        val haneTrim = auditRawMesh("PlayfieldPlasticTrim_Hanemono", haneTrimRaw)

        assertWatertightSolid("PlayfieldPlasticGuides_Digipachi", digiGuides)
        assertWatertightSolid("PlayfieldPlasticGuides_Hanemono", haneGuides)
        assertWatertightSolid("PlayfieldPlasticTrim_Digipachi", digiTrim)
        assertWatertightSolid("PlayfieldPlasticTrim_Hanemono", haneTrim)

        // All molded plastic guides & chrome trim sit strictly inside glass clearance (z <= 0.0140 m) above board face
        for ((name, stats) in listOf(
            "PlayfieldPlasticGuides_Digipachi" to digiGuides,
            "PlayfieldPlasticGuides_Hanemono" to haneGuides
        )) {
            assertTrue("$name minZ >= 0.0009 (was ${stats.minZ})", stats.minZ >= 0.0009f)
            assertTrue("$name maxZ <= 0.0136 (was ${stats.maxZ})", stats.maxZ <= 0.0136f)
        }
        for ((name, stats) in listOf(
            "PlayfieldPlasticTrim_Digipachi" to digiTrim,
            "PlayfieldPlasticTrim_Hanemono" to haneTrim
        )) {
            assertTrue("$name minZ >= 0.0012 (was ${stats.minZ})", stats.minZ >= 0.0012f)
            assertTrue("$name maxZ <= 0.0140 (was ${stats.maxZ})", stats.maxZ <= 0.0140f)
        }

        // Digipachi guides & trim never protrude outside outer steel dome (r <= 0.2020 m about (0, 0.335))
        // and never intrude into the visible recessed LCD screen (excluding the C++-synced lower-left
        // Left-Warp diagonal bevel (-0.088, 0.282) -> (-0.056, 0.234) with 4 mm molding thickness).
        for ((name, raw) in listOf(
            "PlayfieldPlasticGuides_Digipachi" to digiGuidesRaw,
            "PlayfieldPlasticTrim_Digipachi" to digiTrimRaw
        )) {
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]
                if (py >= 0.335f) {
                    val rDome = sqrt(px * px + (py - 0.335f) * (py - 0.335f))
                    assertTrue("$name vertex ($px, $py) exceeds outer dome r=0.2020 (was $rDome)", rDome <= 0.2020f + 1e-4f)
                }
                val inLeftWarpCorner = px <= -0.053f && py <= 0.286f && py <= 0.286f - 1.5f * (px + 0.088f)
                val insideLcd = !inLeftWarpCorner && px > -0.0875f && px < 0.0835f && py > 0.2325f && py < 0.4235f
                assertTrue("$name vertex ($px, $py) intrudes into Digipachi LCD opening", !insideLcd)
            }
        }

        // Hanemono guides & trim keep the 3-Hole Kruun saucer (center (0, 0.258), r < 0.044 m) 100% open
        for ((name, raw) in listOf(
            "PlayfieldPlasticGuides_Hanemono" to haneGuidesRaw,
            "PlayfieldPlasticTrim_Hanemono" to haneTrimRaw
        )) {
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]
                if (py >= 0.335f) {
                    val rDome = sqrt(px * px + (py - 0.335f) * (py - 0.335f))
                    assertTrue("$name vertex ($px, $py) exceeds outer dome r=0.2020 (was $rDome)", rDome <= 0.2020f + 1e-4f)
                }
                val rKruun = sqrt(px * px + (py - 0.258f) * (py - 0.258f))
                assertTrue("$name vertex ($px, $py) intrudes into Hanemono 3-Hole Kruun (r=$rKruun)", rKruun >= 0.044f - 1e-4f)
            }
        }
    }

    @Test
    fun solarEmperorGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildSolarEmperorGimmickRaw()
        val stats = auditRawMesh("SolarEmperorGimmick", raw)
        assertWatertightSolid("SolarEmperorGimmick", stats)

        // Exact envelope parity: x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("SolarEmperorGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("SolarEmperorGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("SolarEmperorGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("SolarEmperorGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("SolarEmperorGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("SolarEmperorGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("12-ray sunburst must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Zenith/Nadir solar rays must be symmetric in Y", abs(stats.minY + stats.maxY) < 1e-5f)
    }

    @Test
    fun cyberKruunGimmickIsWatertightWithinStrictBounds() {
        val raw = GraphicaCabinetMeshes.buildCyberKruunGimmickRaw()
        val stats = auditRawMesh("CyberKruunGimmick", raw)
        assertWatertightSolid("CyberKruunGimmick", stats)

        // Exact envelope parity: x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
        assertEquals("CyberKruunGimmick minX", -0.0868f, stats.minX, 1e-5f)
        assertEquals("CyberKruunGimmick maxX", 0.0868f, stats.maxX, 1e-5f)
        assertEquals("CyberKruunGimmick minY", -0.0432f, stats.minY, 1e-5f)
        assertEquals("CyberKruunGimmick maxY", 0.0432f, stats.maxY, 1e-5f)
        assertEquals("CyberKruunGimmick minZ", 0.0142f, stats.minZ, 1e-5f)
        assertEquals("CyberKruunGimmick maxZ", 0.0260f, stats.maxZ, 1e-5f)
        assertTrue("Angular cyber-wings must be symmetric in X", abs(stats.minX + stats.maxX) < 1e-5f)
        assertTrue("Upper/lower stabilizer fins must be symmetric in Y", abs(stats.minY + stats.maxY) < 1e-5f)
    }

    @Test
    fun allParlorWorldAndSandUnitMeshesAreWatertightWithCleanSpatialBounds() {
        val parlorIsland = auditRawMesh("ParlorIslandFrame", GraphicaCabinetMeshes.buildParlorIslandFrameRaw())
        val sandBodyRaw = GraphicaCabinetMeshes.buildParlorSandBodyRaw()
        val sandBody = auditRawMesh("ParlorSandBody", sandBodyRaw)
        val sandChromeRaw = GraphicaCabinetMeshes.buildParlorSandChromeRaw()
        val sandChrome = auditRawMesh("ParlorSandChrome", sandChromeRaw)
        val sandLed = auditRawMesh("ParlorSandLed", GraphicaCabinetMeshes.buildParlorSandLedRaw())
        val bill = auditRawMesh("ParlorAnimatedBill", GraphicaCabinetMeshes.buildParlorAnimatedBillRaw())
        val icCard = auditRawMesh("ParlorAnimatedIcCard", GraphicaCabinetMeshes.buildParlorAnimatedIcCardRaw())
        val walnutCounterRaw = GraphicaCabinetMeshes.buildParlorWalnutCounterRaw()
        val walnutCounter = auditRawMesh("ParlorWalnutCounter", walnutCounterRaw)
        val beverageCanRaw = GraphicaCabinetMeshes.buildParlorBeverageCanRaw()
        val beverageCan = auditRawMesh("ParlorBeverageCan", beverageCanRaw)
        val acrylicRaw = GraphicaCabinetMeshes.buildParlorAcrylicPartitionsRaw()
        val acrylic = auditRawMesh("ParlorAcrylicPartitions", acrylicRaw)
        val neighbors = auditRawMesh("ParlorNeighborCabinets", GraphicaCabinetMeshes.buildParlorNeighborCabinetsRaw())
        val neighborLeds = auditRawMesh("ParlorNeighborLeds", GraphicaCabinetMeshes.buildParlorNeighborLedsRaw())

        for ((name, stats) in listOf(
            "ParlorIslandFrame" to parlorIsland,
            "ParlorSandBody" to sandBody,
            "ParlorSandChrome" to sandChrome,
            "ParlorSandLed" to sandLed,
            "ParlorAnimatedBill" to bill,
            "ParlorAnimatedIcCard" to icCard,
            "ParlorWalnutCounter" to walnutCounter,
            "ParlorBeverageCan" to beverageCan,
            "ParlorAcrylicPartitions" to acrylic,
            "ParlorNeighborCabinets" to neighbors,
            "ParlorNeighborLeds" to neighborLeds
        )) {
            assertWatertightSolid(name, stats)
        }

        // 1. Physical Left Smart Sand Unit (台間サンド) exact flush envelope beside main cabinet left edge
        assertEquals("ParlorSandBody minX", -0.358f, sandBody.minX, 1e-4f)
        assertEquals("ParlorSandBody maxX", -0.265f, sandBody.maxX, 1e-4f)
        assertEquals("ParlorSandBody minY", -0.408f, sandBody.minY, 1e-4f)
        assertEquals("ParlorSandBody maxY", 0.545f, sandBody.maxY, 1e-4f)
        assertEquals("ParlorSandBody minZ", -0.066f, sandBody.minZ, 1e-4f)
        assertEquals("ParlorSandBody maxZ", 0.088f, sandBody.maxZ, 1e-4f)

        // Sand chrome dispenser nozzle arches toward upper tray left edge while clearing upper tray cheek (-0.204) & armor
        assertTrue("Sand chrome nozzle clears upper tray cheek x < -0.214 (was ${sandChrome.maxX})", sandChrome.maxX <= -0.214f)
        assertTrue("Sand chrome nozzle projects forward cleanly to z >= 0.124 (was ${sandChrome.maxZ})", sandChrome.maxZ >= 0.124f)
        assertTrue("Sand LED vertical bar sits near left spine x <= -0.354 (was ${sandLed.minX})", sandLed.minX <= -0.354f)

        // 2. Animated Banknote centered at local origin (0,0,0): width 0.062m (X), height 0.072m (Y), thickness 0.0014m (Z)
        assertEquals("ParlorAnimatedBill minX", -0.0310f, bill.minX, 1e-5f)
        assertEquals("ParlorAnimatedBill maxX", 0.0310f, bill.maxX, 1e-5f)
        assertEquals("ParlorAnimatedBill minY", -0.0360f, bill.minY, 1e-5f)
        assertEquals("ParlorAnimatedBill maxY", 0.0360f, bill.maxY, 1e-5f)
        assertEquals("ParlorAnimatedBill minZ", -0.0007f, bill.minZ, 1e-5f)
        assertEquals("ParlorAnimatedBill maxZ", 0.0007f, bill.maxZ, 1e-5f)

        // 3. Animated IC Smart Card centered at local origin (0,0,0): width 0.054m (X), thickness 0.0018m (Y), depth 0.082m (Z)
        assertEquals("ParlorAnimatedIcCard minX", -0.0270f, icCard.minX, 1e-5f)
        assertEquals("ParlorAnimatedIcCard maxX", 0.0270f, icCard.maxX, 1e-5f)
        assertEquals("ParlorAnimatedIcCard minY", -0.0009f, icCard.minY, 1e-5f)
        assertEquals("ParlorAnimatedIcCard maxY", 0.0009f, icCard.maxY, 1e-5f)
        assertEquals("ParlorAnimatedIcCard minZ", -0.0410f, icCard.minZ, 1e-5f)
        assertEquals("ParlorAnimatedIcCard maxZ", 0.0410f, icCard.maxZ, 1e-5f)

        // 4. Luxury Dark Walnut Counter Desk + Real Recessed Cup-Holder Pocket Clearance
        assertEquals("ParlorWalnutCounter minX", -1.120f, walnutCounter.minX, 1e-4f)
        assertEquals("ParlorWalnutCounter maxX", 1.120f, walnutCounter.maxX, 1e-4f)
        assertEquals("ParlorWalnutCounter minY", -0.780f, walnutCounter.minY, 1e-4f)
        assertTrue("ParlorWalnutCounter maxY near -0.410 (was ${walnutCounter.maxY})", walnutCounter.maxY in -0.412f..-0.408f)
        assertEquals("ParlorWalnutCounter minZ", -0.070f, walnutCounter.minZ, 1e-4f)
        assertEquals("ParlorWalnutCounter maxZ", 0.255f, walnutCounter.maxZ, 1e-4f)

        // Verify no walnut counter vertex intrudes into the cup-holder bore interior (r < 0.0290 around (-0.312, +0.182), y > -0.432)
        val wv = walnutCounterRaw.vertices
        for (i in 0 until walnutCounterRaw.vertexCount) {
            val b = i * 9
            val dx = wv[b] - (-0.312f)
            val dy = wv[b + 1]
            val dz = wv[b + 2] - 0.182f
            val r = sqrt(dx * dx + dz * dz)
            assertTrue("Walnut counter vertex intrudes into cup-holder bore at r=$r, y=$dy", !(r < 0.0290f && dy > -0.4325f))
        }

        // 5. Japanese Canned Coffee seated cleanly inside left counter cup holder
        assertEquals("ParlorBeverageCan minY", -0.4320f, beverageCan.minY, 1e-4f)
        assertEquals("ParlorBeverageCan maxY", -0.3160f, beverageCan.maxY, 1e-4f)
        var canMaxR = 0f
        val bv = beverageCanRaw.vertices
        for (i in 0 until beverageCanRaw.vertexCount) {
            val b = i * 9
            val dx = bv[b] - (-0.312f)
            val dz = bv[b + 2] - 0.182f
            canMaxR = max(canMaxR, sqrt(dx * dx + dz * dz))
        }
        assertEquals("ParlorBeverageCan radius", 0.0265f, canMaxR, 1e-4f)

        // 6. Smoked Acrylic Inter-Seat Privacy Dividers (left [-0.372,-0.362], right [+0.318,+0.328], y [-0.412,+0.585], zMax +0.188)
        assertEquals("ParlorAcrylicPartitions minX", -0.372f, acrylic.minX, 1e-4f)
        assertEquals("ParlorAcrylicPartitions maxX", 0.328f, acrylic.maxX, 1e-4f)
        assertEquals("ParlorAcrylicPartitions minY", -0.412f, acrylic.minY, 1e-4f)
        assertEquals("ParlorAcrylicPartitions maxY", 0.585f, acrylic.maxY, 1e-4f)
        assertEquals("ParlorAcrylicPartitions maxZ", 0.188f, acrylic.maxZ, 1e-4f)
        val av = acrylicRaw.vertices
        for (i in 0 until acrylicRaw.vertexCount) {
            val px = av[i * 9]
            assertTrue("Acrylic partition must stay strictly outside cabinet+sand bay [-0.362, +0.318] (got x=$px)", px <= -0.3619f || px >= 0.3179f)
        }

        // 7. Flanking Neighbor Cabinets, Overhead Canopy & Ambient Neighbor LEDs
        assertTrue("Neighbor cabinets + hall surround spans full island width <= -1.12..+1.12", neighbors.minX <= -1.12f && neighbors.maxX >= 1.12f)
        assertTrue("Neighbor cabinets + hall grounds floor <= -0.78 and canopy >= 0.72", neighbors.minY <= -0.78f && neighbors.maxY >= 0.72f)
        assertTrue("Neighbor LEDs span flanking machines & counter cove", neighborLeds.minX <= -0.90f && neighborLeds.maxX >= 0.90f)
    }

    @Test
    fun cosmicLeviathanAndMidnightCasinoGimmicksAreWatertightWithinStrictBounds() {
        val leviRaw = GraphicaCabinetMeshes.buildCosmicLeviathanGimmickRaw()
        val levi = auditRawMesh("CosmicLeviathanGimmick", leviRaw)
        assertWatertightSolid("CosmicLeviathanGimmick", levi)

        assertEquals("CosmicLeviathanGimmick minX", -0.0868f, levi.minX, 1e-5f)
        assertEquals("CosmicLeviathanGimmick maxX", 0.0868f, levi.maxX, 1e-5f)
        assertEquals("CosmicLeviathanGimmick minY", -0.0432f, levi.minY, 1e-5f)
        assertEquals("CosmicLeviathanGimmick maxY", 0.0432f, levi.maxY, 1e-5f)
        assertEquals("CosmicLeviathanGimmick minZ", 0.0142f, levi.minZ, 1e-5f)
        assertEquals("CosmicLeviathanGimmick maxZ", 0.0260f, levi.maxZ, 1e-5f)
        assertTrue("CosmicLeviathan wings must be symmetric in X", abs(levi.minX + levi.maxX) < 1e-5f)
        assertTrue("CosmicLeviathan spires must be symmetric in Y", abs(levi.minY + levi.maxY) < 1e-5f)

        val casinoRaw = GraphicaCabinetMeshes.buildMidnightCasinoGimmickRaw()
        val casino = auditRawMesh("MidnightCasinoGimmick", casinoRaw)
        assertWatertightSolid("MidnightCasinoGimmick", casino)

        assertEquals("MidnightCasinoGimmick minX", -0.0868f, casino.minX, 1e-5f)
        assertEquals("MidnightCasinoGimmick maxX", 0.0868f, casino.maxX, 1e-5f)
        assertEquals("MidnightCasinoGimmick minY", -0.0432f, casino.minY, 1e-5f)
        assertEquals("MidnightCasinoGimmick maxY", 0.0432f, casino.maxY, 1e-5f)
        assertEquals("MidnightCasinoGimmick minZ", 0.0142f, casino.minZ, 1e-5f)
        assertEquals("MidnightCasinoGimmick maxZ", 0.0260f, casino.maxZ, 1e-5f)
        assertTrue("MidnightCasino wings must be symmetric in X", abs(casino.minX + casino.maxX) < 1e-5f)
        assertTrue("MidnightCasino crown & drop must be symmetric in Y", abs(casino.minY + casino.maxY) < 1e-5f)
    }

    @Test
    fun parlorDolubakoCrateAndBallMoundAreWatertightWithHollowInteriorAndCleanStacking() {
        val crateRaw = GraphicaCabinetMeshes.buildParlorDolubakoCrateRaw()
        val crate = auditRawMesh("ParlorDolubakoCrate", crateRaw)
        assertWatertightSolid("ParlorDolubakoCrate", crate)

        // Exact outer footprint centered at (0,0,0) with bottom flush at y = 0.0f
        assertEquals("ParlorDolubakoCrate minX", -0.1050f, crate.minX, 1e-4f)
        assertEquals("ParlorDolubakoCrate maxX", 0.1050f, crate.maxX, 1e-4f)
        assertEquals("ParlorDolubakoCrate minY", 0.0000f, crate.minY, 1e-5f)
        assertEquals("ParlorDolubakoCrate maxY", 0.0880f, crate.maxY, 1e-4f)
        assertEquals("ParlorDolubakoCrate minZ", -0.0690f, crate.minZ, 1e-4f)
        assertEquals("ParlorDolubakoCrate maxZ", 0.0690f, crate.maxZ, 1e-4f)

        // Verify genuinely hollow interior (no crate vertex inside |x| < 0.088 && |z| < 0.054 && y > 0.013)
        // AND verify recessed bottom stacking foot skirt fits cleanly inside upper rim at dy = 0.084m!
        var maxFootX = 0f
        var maxFootZ = 0f
        val cv = crateRaw.vertices
        for (i in 0 until crateRaw.vertexCount) {
            val b = i * 9
            val px = cv[b]; val py = cv[b + 1]; val pz = cv[b + 2]
            if (py > 0.013f) {
                assertTrue(
                    "Dolubako crate vertex ($px,$py,$pz) intrudes into hollow ball interior",
                    !(abs(px) < 0.0885f && abs(pz) < 0.0545f)
                )
            }
            if (py <= 0.0058f) {
                maxFootX = max(maxFootX, abs(px))
                maxFootZ = max(maxFootZ, abs(pz))
            }
        }
        assertTrue("Bottom stacking foot X ($maxFootX) must nest inside upper inner lip (0.095m)", maxFootX <= 0.090f)
        assertTrue("Bottom stacking foot Z ($maxFootZ) must nest inside upper inner lip (0.059m)", maxFootZ <= 0.056f)

        val moundRaw = GraphicaCabinetMeshes.buildParlorDolubakoBallMoundRaw()
        val mound = auditRawMesh("ParlorDolubakoBallMound", moundRaw)
        assertWatertightSolid("ParlorDolubakoBallMound", mound)

        assertEquals("ParlorDolubakoBallMound minX", -0.0880f, mound.minX, 1e-4f)
        assertEquals("ParlorDolubakoBallMound maxX", 0.0880f, mound.maxX, 1e-4f)
        assertEquals("ParlorDolubakoBallMound minY", 0.0420f, mound.minY, 1e-4f)
        assertEquals("ParlorDolubakoBallMound maxY", 0.1040f, mound.maxY, 1e-4f)
        assertEquals("ParlorDolubakoBallMound minZ", -0.0540f, mound.minZ, 1e-4f)
        assertEquals("ParlorDolubakoBallMound maxZ", 0.0540f, mound.maxZ, 1e-4f)
    }

    @Test
    fun parlorHallDepthAndOverheadDataLampMeshesAreWatertightAndStrictlyClearCabinet() {
        val hallRaw = GraphicaCabinetMeshes.buildParlorHallDepthRaw()
        val hall = auditRawMesh("ParlorHallDepth", hallRaw)
        assertWatertightSolid("ParlorHallDepth", hall)

        val hallLedRaw = GraphicaCabinetMeshes.buildParlorHallDepthLedRaw()
        val hallLed = auditRawMesh("ParlorHallDepthLed", hallLedRaw)
        assertWatertightSolid("ParlorHallDepthLed", hallLed)

        val domeRaw = GraphicaCabinetMeshes.buildParlorOverheadCallDomeRaw()
        val dome = auditRawMesh("ParlorOverheadCallDome", domeRaw)
        assertWatertightSolid("ParlorOverheadCallDome", dome)

        // 1. Strict clearance from main cabinet (every vertex obeys y > 0.588 or |x| > 1.12 or z < -0.075)
        for ((label, raw) in listOf("ParlorHallDepth" to hallRaw, "ParlorHallDepthLed" to hallLedRaw, "ParlorOverheadCallDome" to domeRaw)) {
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]; val pz = v[b + 2]
                assertTrue(
                    "$label vertex ($px,$py,$pz) clips main cabinet zone",
                    py > 0.588f || abs(px) > 1.12f || pz < -0.075f
                )
            }
        }

        // 2. Verify ceiling louvers & coffer cross-beams envelope
        assertEquals("ParlorHallDepth minX", -1.420f, hall.minX, 1e-4f)
        assertEquals("ParlorHallDepth maxX", 1.420f, hall.maxX, 1e-4f)
        assertEquals("ParlorHallDepth minY", 0.592f, hall.minY, 1e-4f)
        assertEquals("ParlorHallDepth maxY", 0.922f, hall.maxY, 1e-4f)
        assertEquals("ParlorHallDepth minZ", -0.120f, hall.minZ, 1e-4f)
        assertEquals("ParlorHallDepth maxZ", 0.580f, hall.maxZ, 1e-4f)

        // Verify center 3D overhead data lamp housing (x in [-0.172,+0.172], y in [0.592,0.706], z in [0.070,0.112])
        // and central top chrome beacon collar (y in [0.698, 0.712], centered at cz = 0.092, rOuter = 0.0260m)
        var lampMinX = Float.POSITIVE_INFINITY
        var lampMaxX = Float.NEGATIVE_INFINITY
        var lampMinY = Float.POSITIVE_INFINITY
        var lampMaxY = Float.NEGATIVE_INFINITY
        var housingMinZ = Float.POSITIVE_INFINITY
        var housingMaxZ = Float.NEGATIVE_INFINITY
        var collarMaxR = 0f
        val hv = hallRaw.vertices
        for (i in 0 until hallRaw.vertexCount) {
            val b = i * 9
            val px = hv[b]; val py = hv[b + 1]; val pz = hv[b + 2]
            if (abs(px) <= 0.20f && py < 0.75f) {
                lampMinX = min(lampMinX, px); lampMaxX = max(lampMaxX, px)
                lampMinY = min(lampMinY, py); lampMaxY = max(lampMaxY, py)
                if (py < 0.698f || abs(px) > 0.030f) {
                    housingMinZ = min(housingMinZ, pz)
                    housingMaxZ = max(housingMaxZ, pz)
                } else if (py > 0.7076f) {
                    collarMaxR = max(collarMaxR, sqrt(px * px + (pz - 0.092f) * (pz - 0.092f)))
                }
            }
        }
        assertEquals("Overhead DataLamp minX", -0.172f, lampMinX, 1e-4f)
        assertEquals("Overhead DataLamp maxX", 0.172f, lampMaxX, 1e-4f)
        assertEquals("Overhead DataLamp minY", 0.592f, lampMinY, 1e-4f)
        assertEquals("Overhead DataLamp maxY (beacon collar)", 0.712f, lampMaxY, 1e-4f)
        assertEquals("Overhead DataLamp housing minZ", 0.070f, housingMinZ, 1e-4f)
        assertEquals("Overhead DataLamp housing maxZ", 0.112f, housingMaxZ, 1e-4f)
        assertEquals("Overhead DataLamp beacon collar outer radius", 0.0260f, collarMaxR, 1e-4f)

        // 3. Verify recessed ceiling light-panel strips & data-lamp LED strips
        assertTrue("ParlorHallDepthLed ceiling strips reach y <= 0.918", hallLed.maxY in 0.916f..0.9185f)
        assertTrue("ParlorHallDepthLed ceiling strips reach z <= 0.520", hallLed.maxZ in 0.519f..0.521f)

        // 4. Verify 20-flute translucent call-beacon turret dome atop the center 3D overhead data lamp
        assertEquals("ParlorOverheadCallDome minY", 0.7060f, dome.minY, 1e-5f)
        assertEquals("ParlorOverheadCallDome maxY", 0.7440f, dome.maxY, 1e-5f)
        assertTrue("ParlorOverheadCallDome symmetric in X", abs(dome.minX + dome.maxX) < 1e-5f)
        assertEquals("ParlorOverheadCallDome outer flute crest radius", 0.0240f, dome.maxX, 1e-4f)
        assertEquals("ParlorOverheadCallDome center Z", 0.0920f, (dome.minZ + dome.maxZ) * 0.5f, 1e-5f)
    }

    @Test
    fun chronosOverdriveAndGoldTowerDestinyGimmicksAreWatertightWithinStrictBounds() {
        val chronosRaw = GraphicaCabinetMeshes.buildChronosOverdriveGimmickRaw()
        val chronos = auditRawMesh("ChronosOverdriveGimmick", chronosRaw)
        assertWatertightSolid("ChronosOverdriveGimmick", chronos)

        assertEquals("ChronosOverdriveGimmick minX", -0.0868f, chronos.minX, 1e-5f)
        assertEquals("ChronosOverdriveGimmick maxX", 0.0868f, chronos.maxX, 1e-5f)
        assertEquals("ChronosOverdriveGimmick minY", -0.0432f, chronos.minY, 1e-5f)
        assertEquals("ChronosOverdriveGimmick maxY", 0.0432f, chronos.maxY, 1e-5f)
        assertEquals("ChronosOverdriveGimmick minZ", 0.0142f, chronos.minZ, 1e-5f)
        assertEquals("ChronosOverdriveGimmick maxZ", 0.0260f, chronos.maxZ, 1e-5f)
        assertTrue("ChronosOverdrive wings must be symmetric in X", abs(chronos.minX + chronos.maxX) < 1e-5f)
        assertTrue("ChronosOverdrive meridian spires must be symmetric in Y", abs(chronos.minY + chronos.maxY) < 1e-5f)

        // Confirm all 12 peripheral hour teeth occupy all 12 x 30-degree sectors around the chrono-ring
        val toothSectors = HashSet<Int>()
        val cv = chronosRaw.vertices
        for (i in 0 until chronosRaw.vertexCount) {
            val b = i * 9
            val px = cv[b]; val py = cv[b + 1]
            val r = sqrt(px * px + py * py)
            if (r in 0.0385f..0.0410f) {
                val deg = ((kotlin.math.atan2(py.toDouble(), px.toDouble()) * 180.0 / kotlin.math.PI) + 375.0) % 360.0
                toothSectors.add((deg / 30.0).toInt() % 12)
            }
        }
        assertEquals("ChronosOverdriveGimmick expected all 12 peripheral hour teeth sectors", 12, toothSectors.size)

        val towerRaw = GraphicaCabinetMeshes.buildGoldTowerDestinyGimmickRaw()
        val tower = auditRawMesh("GoldTowerDestinyGimmick", towerRaw)
        assertWatertightSolid("GoldTowerDestinyGimmick", tower)

        assertEquals("GoldTowerDestinyGimmick minX", -0.0868f, tower.minX, 1e-5f)
        assertEquals("GoldTowerDestinyGimmick maxX", 0.0868f, tower.maxX, 1e-5f)
        assertEquals("GoldTowerDestinyGimmick minY", -0.0432f, tower.minY, 1e-5f)
        assertEquals("GoldTowerDestinyGimmick maxY", 0.0432f, tower.maxY, 1e-5f)
        assertEquals("GoldTowerDestinyGimmick minZ", 0.0142f, tower.minZ, 1e-5f)
        assertEquals("GoldTowerDestinyGimmick maxZ", 0.0260f, tower.maxZ, 1e-5f)
        assertTrue("GoldTowerDestiny sanctuary wings must be symmetric in X", abs(tower.minX + tower.maxX) < 1e-5f)
        assertTrue("GoldTowerDestiny apex & pendant must be symmetric in Y", abs(tower.minY + tower.maxY) < 1e-5f)
    }

    @Test
    fun playfieldPlasticGuidesAndTrimModes6And7AreWatertightWithClearZones() {
        val m6GuidesRaw = ProceduralMeshes.buildPlayfieldPlasticGuidesRaw(boardMode = 6)
        val m6TrimRaw = ProceduralMeshes.buildPlayfieldPlasticTrimRaw(boardMode = 6)
        val m7GuidesRaw = ProceduralMeshes.buildPlayfieldPlasticGuidesRaw(boardMode = 7)
        val m7TrimRaw = ProceduralMeshes.buildPlayfieldPlasticTrimRaw(boardMode = 7)

        val m6Guides = auditRawMesh("PlayfieldPlasticGuides_Mode6_PinballChute", m6GuidesRaw)
        val m6Trim = auditRawMesh("PlayfieldPlasticTrim_Mode6_PinballChute", m6TrimRaw)
        val m7Guides = auditRawMesh("PlayfieldPlasticGuides_Mode7_TripleKruunTower", m7GuidesRaw)
        val m7Trim = auditRawMesh("PlayfieldPlasticTrim_Mode7_TripleKruunTower", m7TrimRaw)

        assertWatertightSolid("PlayfieldPlasticGuides_Mode6_PinballChute", m6Guides)
        assertWatertightSolid("PlayfieldPlasticTrim_Mode6_PinballChute", m6Trim)
        assertWatertightSolid("PlayfieldPlasticGuides_Mode7_TripleKruunTower", m7Guides)
        assertWatertightSolid("PlayfieldPlasticTrim_Mode7_TripleKruunTower", m7Trim)

        // Strict glass clearance Z bounds
        for ((name, stats) in listOf(
            "PlayfieldPlasticGuides_Mode6" to m6Guides,
            "PlayfieldPlasticGuides_Mode7" to m7Guides
        )) {
            assertTrue("$name minZ >= 0.0009 (was ${stats.minZ})", stats.minZ >= 0.0009f)
            assertTrue("$name maxZ <= 0.0136 (was ${stats.maxZ})", stats.maxZ <= 0.0136f)
        }
        for ((name, stats) in listOf(
            "PlayfieldPlasticTrim_Mode6" to m6Trim,
            "PlayfieldPlasticTrim_Mode7" to m7Trim
        )) {
            assertTrue("$name minZ >= 0.0012 (was ${stats.minZ})", stats.minZ >= 0.0012f)
            assertTrue("$name maxZ <= 0.0140 (was ${stats.maxZ})", stats.maxZ <= 0.0140f)
        }

        // Mode 6 checks: inside outer steel dome, clear of LCD opening, AND clear of Turbo Pinball Bumper (-0.138, 0.268, R=0.0125)
        for ((name, raw) in listOf("Mode6Guides" to m6GuidesRaw, "Mode6Trim" to m6TrimRaw)) {
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]
                if (py >= 0.335f) {
                    val rDome = sqrt(px * px + (py - 0.335f) * (py - 0.335f))
                    assertTrue("$name vertex ($px, $py) exceeds outer dome r=0.2020 (was $rDome)", rDome <= 0.2020f + 1e-4f)
                }
                val inLeftWarpCorner = px <= -0.053f && py <= 0.286f && py <= 0.286f - 1.5f * (px + 0.088f)
                val insideLcd = !inLeftWarpCorner && px > -0.0875f && px < 0.0835f && py > 0.2325f && py < 0.4235f
                assertTrue("$name vertex ($px, $py) intrudes into Mode 6 LCD opening", !insideLcd)

                val dBumper = sqrt((px - (-0.138f)) * (px - (-0.138f)) + (py - 0.268f) * (py - 0.268f))
                assertTrue("$name vertex ($px, $py) overlaps Turbo Pinball Bumper (d=$dBumper)", dBumper >= 0.0160f)
            }
        }

        // Mode 7 checks: inside outer dome AND zero overlap on Upper Kruun (0, 0.296, R=0.032),
        // Lower Final V-Kruun (0, 0.214, R=0.036), and Upper Oscillating V-Gate (0, 0.344)!
        for ((name, raw) in listOf("Mode7Guides" to m7GuidesRaw, "Mode7Trim" to m7TrimRaw)) {
            val v = raw.vertices
            for (i in 0 until raw.vertexCount) {
                val b = i * 9
                val px = v[b]; val py = v[b + 1]
                if (py >= 0.335f) {
                    val rDome = sqrt(px * px + (py - 0.335f) * (py - 0.335f))
                    assertTrue("$name vertex ($px, $py) exceeds outer dome r=0.2020 (was $rDome)", rDome <= 0.2020f + 1e-4f)
                }
                val rUpperKruun = sqrt(px * px + (py - 0.296f) * (py - 0.296f))
                assertTrue("$name vertex ($px, $py) intrudes into Mode 7 Upper Kruun (r=$rUpperKruun)", rUpperKruun >= 0.0355f)

                val rLowerKruun = sqrt(px * px + (py - 0.214f) * (py - 0.214f))
                assertTrue("$name vertex ($px, $py) intrudes into Mode 7 Lower Final V-Kruun (r=$rLowerKruun)", rLowerKruun >= 0.0390f)

                val rUpperGate = sqrt(px * px + (py - 0.344f) * (py - 0.344f))
                assertTrue("$name vertex ($px, $py) intrudes into Mode 7 Upper Oscillating Gate (r=$rUpperGate)", rUpperGate >= 0.0220f)
            }
        }
    }

    @Test
    fun turboPinballBumperAndRingAreWatertightWithExactClearance() {
        val bumperRaw = ProceduralMeshes.buildTurboPinballBumperRaw()
        val ringRaw = ProceduralMeshes.buildTurboPinballBumperRingRaw()

        val bumper = auditRawMesh("TurboPinballBumper", bumperRaw)
        val ring = auditRawMesh("TurboPinballBumperRing", ringRaw)

        assertWatertightSolid("TurboPinballBumper", bumper)
        assertWatertightSolid("TurboPinballBumperRing", ring)

        // Exact default placement (-0.138, 0.268), R = 0.0125, Z in [0.0005, 0.0132]
        assertEquals("TurboPinballBumper minX", -0.138f - 0.0125f, bumper.minX, 1e-5f)
        assertEquals("TurboPinballBumper maxX", -0.138f + 0.0125f, bumper.maxX, 1e-5f)
        assertEquals("TurboPinballBumper minY", 0.268f - 0.0125f, bumper.minY, 1e-5f)
        assertEquals("TurboPinballBumper maxY", 0.268f + 0.0125f, bumper.maxY, 1e-5f)
        assertEquals("TurboPinballBumper minZ", 0.0005f, bumper.minZ, 1e-6f)
        assertEquals("TurboPinballBumper maxZ", 0.0132f, bumper.maxZ, 1e-6f)

        // Luminous stepped accent collar seated cleanly atop bumper rim in z in [0.0108, 0.0134]
        assertEquals("TurboPinballBumperRing minZ", 0.0108f, ring.minZ, 1e-6f)
        assertEquals("TurboPinballBumperRing maxZ", 0.0134f, ring.maxZ, 1e-6f)
        assertTrue("Ring stays within bumper XY envelope", ring.minX >= bumper.minX && ring.maxX <= bumper.maxX)
        assertTrue("Ring stays within bumper XY envelope", ring.minY >= bumper.minY && ring.maxY <= bumper.maxY)

        // Verify zero overlap between bumper central dome (r <= 0.64 * R) and ring inner bore (r >= 0.69 * R)
        var minRingR = Float.POSITIVE_INFINITY
        val rv = ringRaw.vertices
        for (i in 0 until ringRaw.vertexCount) {
            val b = i * 9
            val dx = rv[b] - (-0.138f)
            val dy = rv[b + 1] - 0.268f
            minRingR = min(minRingR, sqrt(dx * dx + dy * dy))
        }
        assertTrue("Ring inner bore ($minRingR) must clear bumper dome (0.0080m)", minRingR >= 0.0085f)
    }

    @Test
    fun mode7DualTierKruunTowerMeshesAreWatertightAndCleanlyScaled() {
        val upperDish = auditRawMesh("Mode7_UpperKruunDish", ProceduralMeshes.buildMiniKruunDishRaw(0f, 0.296f, 0.032f))
        val upperTrim = auditRawMesh("Mode7_UpperKruunTrim", ProceduralMeshes.buildMiniKruunTrimRaw(0f, 0.296f, 0.032f))
        val upperPits = auditRawMesh("Mode7_UpperKruunDeepPits", ProceduralMeshes.buildMiniKruunDeepPitsRaw(0f, 0.296f, 0.032f))
        val upperGlow = auditRawMesh("Mode7_UpperKruunFrontGateGlow", ProceduralMeshes.buildMiniKruunFrontGateGlowRaw(0f, 0.296f, 0.032f))

        val lowerDish = auditRawMesh("Mode7_LowerFinalVKruunDish", ProceduralMeshes.buildMiniKruunDishRaw(0f, 0.214f, 0.036f))
        val lowerTrim = auditRawMesh("Mode7_LowerFinalVKruunTrim", ProceduralMeshes.buildMiniKruunTrimRaw(0f, 0.214f, 0.036f))
        val lowerPits = auditRawMesh("Mode7_LowerFinalVKruunDeepPits", ProceduralMeshes.buildMiniKruunDeepPitsRaw(0f, 0.214f, 0.036f))
        val lowerGlow = auditRawMesh("Mode7_LowerFinalVKruunFrontGateGlow", ProceduralMeshes.buildMiniKruunFrontGateGlowRaw(0f, 0.214f, 0.036f))

        for ((name, stats) in listOf(
            "Mode7_UpperKruunDish" to upperDish,
            "Mode7_UpperKruunTrim" to upperTrim,
            "Mode7_UpperKruunDeepPits" to upperPits,
            "Mode7_UpperKruunFrontGateGlow" to upperGlow,
            "Mode7_LowerFinalVKruunDish" to lowerDish,
            "Mode7_LowerFinalVKruunTrim" to lowerTrim,
            "Mode7_LowerFinalVKruunDeepPits" to lowerPits,
            "Mode7_LowerFinalVKruunFrontGateGlow" to lowerGlow
        )) {
            assertWatertightSolid(name, stats)
        }

        // Verify clean non-overlapping vertical separation between Upper Kruun (0.296, R=0.032) & Lower Final V-Kruun (0.214, R=0.036)
        val upperOuterRim = 0.02860f * (0.032f / 0.028f)
        val lowerOuterRim = 0.02860f * (0.036f / 0.028f)
        assertEquals("Upper Kruun trim maxX", upperOuterRim, upperTrim.maxX, 1e-4f)
        assertEquals("Lower Kruun trim maxX", lowerOuterRim, lowerTrim.maxX, 1e-4f)
        assertTrue(
            "Upper Kruun bottom (${upperTrim.minY}) must sit strictly above Lower Kruun top (${lowerTrim.maxY})",
            upperTrim.minY > lowerTrim.maxY + 0.010f
        )
    }
}
