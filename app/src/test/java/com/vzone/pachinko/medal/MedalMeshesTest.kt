package com.vzone.pachinko.medal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

class MedalMeshesTest {

    private data class AuditStats(
        val vertices: Int,
        val triangles: Int,
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float,
        val minZ: Float,
        val maxZ: Float,
        val minU: Float,
        val maxU: Float,
        val minV: Float,
        val maxV: Float,
        val signedVolume: Double,
        val boundaryEdges: Int,
        val nonManifoldEdges: Int,
        val degenerateTriangles: Int,
        val invertedNormalTriangles: Int
    )

    private fun quantKey(x: Float, y: Float, z: Float): Triple<Int, Int, Int> {
        val scale = 1_000_000.0
        return Triple(
            round(x * scale).toInt(),
            round(y * scale).toInt(),
            round(z * scale).toInt()
        )
    }

    private fun auditRawMesh(name: String, mesh: MedalRawMesh): AuditStats {
        assertTrue("$name: empty vertex buffer", mesh.vertexCount > 0)
        assertTrue("$name: empty index buffer", mesh.indexCount > 0)
        assertEquals("$name: index count must be multiple of 3", 0, mesh.indexCount % 3)

        val v = mesh.vertices
        val idx = mesh.indices
        val stride = MedalRawMesh.FLOATS_PER_VERTEX

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        var minU = Float.POSITIVE_INFINITY
        var maxU = Float.NEGATIVE_INFINITY
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY

        for (i in 0 until mesh.vertexCount) {
            val base = i * stride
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
            assertTrue(
                "$name: non-finite tangent quat at vertex $i",
                qx.isFinite() && qy.isFinite() && qz.isFinite() && qw.isFinite()
            )
            assertTrue("$name: non-finite UV0 at vertex $i", tu.isFinite() && tv.isFinite())
            assertTrue("$name: qw must be non-negative for right-handed Filament TBN (got $qw)", qw >= -1e-6f)

            val qLen = sqrt(qx * qx + qy * qy + qz * qz + qw * qw)
            assertTrue("$name: non-unit tangent quat ($qLen) at vertex $i", abs(qLen - 1f) < 1e-3f)

            minX = min(minX, px); maxX = max(maxX, px)
            minY = min(minY, py); maxY = max(maxY, py)
            minZ = min(minZ, pz); maxZ = max(maxZ, pz)
            minU = min(minU, tu); maxU = max(maxU, tu)
            minV = min(minV, tv); maxV = max(maxV, tv)
        }

        assertTrue("$name: minX mismatch", abs(mesh.minX - minX) < 1e-6f)
        assertTrue("$name: maxX mismatch", abs(mesh.maxX - maxX) < 1e-6f)
        assertTrue("$name: minY mismatch", abs(mesh.minY - minY) < 1e-6f)
        assertTrue("$name: maxY mismatch", abs(mesh.maxY - maxY) < 1e-6f)
        assertTrue("$name: minZ mismatch", abs(mesh.minZ - minZ) < 1e-6f)
        assertTrue("$name: maxZ mismatch", abs(mesh.maxZ - maxZ) < 1e-6f)

        val directedEdges = HashMap<Pair<Triple<Int, Int, Int>, Triple<Int, Int, Int>>, Int>(mesh.indexCount)
        var signedVolume = 0.0
        var degenerate = 0
        var invertedNormals = 0

        for (t in 0 until mesh.indexCount step 3) {
            val i0 = idx[t]
            val i1 = idx[t + 1]
            val i2 = idx[t + 2]
            assertTrue(
                "$name: index out of range",
                i0 in 0 until mesh.vertexCount &&
                    i1 in 0 until mesh.vertexCount &&
                    i2 in 0 until mesh.vertexCount
            )

            val b0 = i0 * stride
            val b1 = i1 * stride
            val b2 = i2 * stride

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
            minU = minU, maxU = maxU,
            minV = minV, maxV = maxV,
            signedVolume = signedVolume,
            boundaryEdges = boundaryEdges,
            nonManifoldEdges = nonManifoldEdges,
            degenerateTriangles = degenerate,
            invertedNormalTriangles = invertedNormals
        )

        println(
            "MEDAL_MESH_AUDIT $name verts=${stats.vertices} tris=${stats.triangles} " +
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
        assertTrue(
            "$name: signed volume must be strictly positive (got ${stats.signedVolume})",
            stats.signedVolume > 0.0
        )
    }

    @Test
    fun allThirteenPrimaryMedalMeshesPassStrictWatertightAudit() {
        val meshes = listOf(
            "EmbossedMedal" to MedalMeshes.buildEmbossedMedalRaw(),
            "CandyRollCore" to MedalMeshes.buildCandyRollCoreRaw(),
            "CandyRollWrapper" to MedalMeshes.buildCandyRollWrapperRaw(),
            "StainlessPusherTable" to MedalMeshes.buildStainlessPusherTableRaw(),
            "LowerStainlessDeck" to MedalMeshes.buildLowerStainlessDeckRaw(),
            "FrontStainlessApronAndScrews" to MedalMeshes.buildFrontStainlessApronAndScrewsRaw(),
            "GoldEdgeTrimRails" to MedalMeshes.buildGoldEdgeTrimRailsRaw(),
            "AcrylicCoinChutes" to MedalMeshes.buildAcrylicCoinChutesRaw(),
            "ChuteMetalClamps" to MedalMeshes.buildChuteMetalClampsRaw(),
            "CabinetWallsAndDeck" to MedalMeshes.buildCabinetWallsAndDeckRaw(),
            "WoodSideCheeks" to MedalMeshes.buildWoodSideCheeksRaw(),
            "StainlessHoppers" to MedalMeshes.buildStainlessHoppersRaw(),
            "BackboardPlate" to MedalMeshes.buildBackboardPlateRaw()
        )
        assertEquals("Expected all 13 primary medal pusher builders", 13, meshes.size)
        for ((name, raw) in meshes) {
            val stats = auditRawMesh(name, raw)
            assertWatertightSolid(name, stats)
        }
    }

    @Test
    fun auxiliaryPayoutTroughAndLedMeshesPassWatertightAudit() {
        val trough = auditRawMesh("PayoutTrough", MedalMeshes.buildPayoutTroughRaw())
        assertWatertightSolid("PayoutTrough", trough)
        assertEquals("PayoutTrough minY", -0.140f, trough.minY, 1e-5f)
        assertTrue("PayoutTrough maxY >= -0.095", trough.maxY >= -0.095f)
        assertEquals("PayoutTrough minZ", 0.168f, trough.minZ, 1e-5f)
        assertEquals("PayoutTrough maxZ", 0.245f, trough.maxZ, 1e-5f)

        val leds = auditRawMesh("CheckerAndButtonLeds", MedalMeshes.buildCheckerAndButtonLedsRaw())
        assertWatertightSolid("CheckerAndButtonLeds", leds)
        assertTrue("LEDs include symmetric left/right insert buttons", abs(leds.minX + leds.maxX) < 1e-5f)

        // Split cabinet shell vs striped side walls, front apron vs chrome screws, brass pegs & 3D 7-seg LED strip
        val splitMeshes = listOf(
            "CabinetStripedSideWalls" to MedalMeshes.buildCabinetStripedSideWallsRaw(),
            "CabinetPlainShell" to MedalMeshes.buildCabinetPlainShellRaw(),
            "FrontApronPlate" to MedalMeshes.buildFrontApronPlateRaw(),
            "FrontApronScrews" to MedalMeshes.buildFrontApronScrewsRaw(),
            "BackboardBrassPegs" to MedalMeshes.buildBackboardBrassPegsRaw(),
            "LedConsoleStrip" to MedalMeshes.buildLedConsoleStripRaw(),
            "CheckerLedOnly" to MedalMeshes.buildCheckerLedOnlyRaw(),
            "InsertButtonCapLeft" to MedalMeshes.buildInsertButtonCapRaw(isRight = false),
            "InsertButtonCapRight" to MedalMeshes.buildInsertButtonCapRaw(isRight = true)
        )
        for ((name, raw) in splitMeshes) {
            val stats = auditRawMesh(name, raw)
            assertWatertightSolid(name, stats)
        }
    }

    @Test
    fun embossedMedalMatchesExactPhysicsDimensionsAndPlanarFaceUvs() {
        val raw = MedalMeshes.buildEmbossedMedalRaw()
        val stats = auditRawMesh("EmbossedMedal", raw)
        assertWatertightSolid("EmbossedMedal", stats)

        assertEquals("Medal minX", -0.0122f, stats.minX, 1e-5f)
        assertEquals("Medal maxX", 0.0122f, stats.maxX, 1e-5f)
        assertEquals("Medal minY", -0.00095f, stats.minY, 1e-6f)
        assertEquals("Medal maxY", 0.00095f, stats.maxY, 1e-6f)
        assertEquals("Medal minZ", -0.0122f, stats.minZ, 1e-5f)
        assertEquals("Medal maxZ", 0.0122f, stats.maxZ, 1e-5f)
        assertTrue("Medal UV0 stays cleanly inside [0..1]", stats.minU >= -1e-4f && stats.maxU <= 1.0001f)
        assertTrue("Medal UV0 stays cleanly inside [0..1]", stats.minV >= -1e-4f && stats.maxV <= 1.0001f)
    }

    @Test
    fun candyRollCoreAndPleatedWrapperAlignOnLocalXAxis() {
        val core = auditRawMesh("CandyRollCore", MedalMeshes.buildCandyRollCoreRaw())
        val wrap = auditRawMesh("CandyRollWrapper", MedalMeshes.buildCandyRollWrapperRaw())
        assertWatertightSolid("CandyRollCore", core)
        assertWatertightSolid("CandyRollWrapper", wrap)

        assertEquals("Core minX", -0.0225f, core.minX, 1e-5f)
        assertEquals("Core maxX", 0.0225f, core.maxX, 1e-5f)
        assertEquals("Core maxY", 0.0124f, core.maxY, 1e-5f)
        assertEquals("Core maxZ", 0.0124f, core.maxZ, 1e-5f)

        assertEquals("Wrapper minX (flared fan tails)", -0.0365f, wrap.minX, 1e-5f)
        assertEquals("Wrapper maxX (flared fan tails)", 0.0365f, wrap.maxX, 1e-5f)
        assertEquals("Wrapper body radius Y", 0.0133f, wrap.maxY, 1e-5f)
        assertEquals("Wrapper body radius Z", 0.0133f, wrap.maxZ, 1e-5f)
        assertTrue("Wrapper clears coin core radially", wrap.maxY > core.maxY + 0.0007f)
        assertTrue("Wrapper tails extend cleanly beyond coin core", wrap.maxX > core.maxX + 0.013f)
    }

    @Test
    fun stainlessPusherDeckAndApronMatchMedalWorldContract() {
        val pusher = auditRawMesh("StainlessPusherTable", MedalMeshes.buildStainlessPusherTableRaw())
        assertWatertightSolid("StainlessPusherTable", pusher)
        assertEquals("Pusher minX", -0.206f, pusher.minX, 1e-5f)
        assertEquals("Pusher maxX", 0.206f, pusher.maxX, 1e-5f)
        assertEquals("Pusher minY (0.5mm clearance above deck)", 0.0005f, pusher.minY, 1e-6f)
        assertEquals("Pusher maxY", 0.036f, pusher.maxY, 1e-5f)
        assertEquals("Pusher minZ", -0.255f, pusher.minZ, 1e-5f)
        assertEquals("Pusher maxZ (front pushing face at local z=0)", 0.0f, pusher.maxZ, 1e-6f)

        val deck = auditRawMesh("LowerStainlessDeck", MedalMeshes.buildLowerStainlessDeckRaw())
        assertWatertightSolid("LowerStainlessDeck", deck)
        assertEquals("Deck minX", -0.205f, deck.minX, 1e-5f)
        assertEquals("Deck maxX", 0.205f, deck.maxX, 1e-5f)
        assertEquals("Deck top y=0.0", 0.0f, deck.maxY, 1e-6f)
        assertEquals("Deck minZ", -0.140f, deck.minZ, 1e-5f)
        assertEquals("Deck maxZ", 0.168f, deck.maxZ, 1e-5f)

        val apronRaw = MedalMeshes.buildFrontStainlessApronAndScrewsRaw()
        val apron = auditRawMesh("FrontStainlessApronAndScrews", apronRaw)
        assertWatertightSolid("FrontStainlessApronAndScrews", apron)
        assertEquals("Apron minY", -0.110f, apron.minY, 1e-5f)
        assertTrue("Apron screws project slightly proud of z=0.168", apron.maxZ in 0.169f..0.172f)
        // Confirm all 4 Phillips screw crowns exist at exact x = ±0.165, ±0.055 and y = -0.018
        val screwXs = floatArrayOf(-0.165f, -0.055f, 0.055f, 0.165f)
        val v = apronRaw.vertices
        for (sx in screwXs) {
            var foundCrown = false
            for (i in 0 until apronRaw.vertexCount) {
                val b = i * MedalRawMesh.FLOATS_PER_VERTEX
                if (abs(v[b] - sx) < 0.005f && abs(v[b + 1] - (-0.018f)) < 0.005f && v[b + 2] >= 0.170f) {
                    foundCrown = true
                    break
                }
            }
            assertTrue("Expected machined Phillips screw crown at x=$sx, y=-0.018", foundCrown)
        }
    }

    @Test
    fun acrylicChutesClampsBackboardAndCabinetMatchExactWorldCoords() {
        val chutes = auditRawMesh("AcrylicCoinChutes", MedalMeshes.buildAcrylicCoinChutesRaw())
        assertWatertightSolid("AcrylicCoinChutes", chutes)
        assertTrue("Symmetric left/right chutes", abs(chutes.minX + chutes.maxX) < 1e-4f)
        assertTrue("Chutes reach outer entry wall near ±0.205", chutes.maxX >= 0.200f && chutes.minX <= -0.200f)
        assertTrue("Chutes span angled Y drop 0.084..0.188", chutes.minY <= 0.090f && chutes.maxY >= 0.175f)

        val clamps = auditRawMesh("ChuteMetalClamps", MedalMeshes.buildChuteMetalClampsRaw())
        assertWatertightSolid("ChuteMetalClamps", clamps)
        assertTrue("Symmetric left/right steel clamps", abs(clamps.minX + clamps.maxX) < 1e-4f)

        val backboard = auditRawMesh("BackboardPlate", MedalMeshes.buildBackboardPlateRaw())
        assertWatertightSolid("BackboardPlate", backboard)
        assertEquals("Backboard minX", -0.215f, backboard.minX, 1e-5f)
        assertEquals("Backboard maxX", 0.215f, backboard.maxX, 1e-5f)
        assertEquals("Backboard minY", 0.036f, backboard.minY, 1e-5f)
        assertEquals("Backboard maxY", 0.250f, backboard.maxY, 1e-5f)
        assertEquals("Backboard front face z = -0.236", -0.236f, backboard.maxZ, 1e-5f)
        assertTrue("Backboard UV0 covers exact [0..1]", backboard.minU >= 0f && backboard.maxU <= 1f)
        assertTrue("Backboard UV0 covers exact [0..1]", backboard.minV >= 0f && backboard.maxV <= 1f)

        val hoppers = auditRawMesh("StainlessHoppers", MedalMeshes.buildStainlessHoppersRaw())
        assertWatertightSolid("StainlessHoppers", hoppers)
        assertTrue("Hoppers project forward from backboard z=-0.236", hoppers.minZ <= -0.235f && hoppers.maxZ >= -0.145f)

        val wood = auditRawMesh("WoodSideCheeks", MedalMeshes.buildWoodSideCheeksRaw())
        assertWatertightSolid("WoodSideCheeks", wood)
        assertTrue("Wood cheeks frame outer x ~ ±0.228", wood.maxX >= 0.234f && wood.minX <= -0.234f)
    }

    @Test
    fun sobelNormalHelperProducesAccurateOpenGlTangentSpaceNormals() {
        // 1. Flat heightfield -> neutral tangent-space normal (0, 0, +1) -> RGB (~127, ~127, 255)
        val flat = FloatArray(16 * 16) { 0.5f }
        val flatPx = MedalTextureGenerator.heightfieldToSobelNormalPixels(
            height = flat,
            width = 16,
            heightPx = 16,
            strength = 2.5f,
            tileable = true
        )
        assertEquals(16 * 16, flatPx.size)
        val center = flatPx[8 * 16 + 8]
        val r0 = (center ushr 16) and 0xFF
        val g0 = (center ushr 8) and 0xFF
        val b0 = center and 0xFF
        assertTrue("Flat normal R should be ~127 (got $r0)", r0 in 127..128)
        assertTrue("Flat normal G should be ~127 (got $g0)", g0 in 127..128)
        assertEquals("Flat normal B should be 255", 255, b0)

        // 2. Raised dome centered at (16, 16) in 32x32 heightfield:
        //    Right flank (x=20, y=16) leans +T (R > 150)
        //    Top flank (x=16, y=12, smaller y_px -> higher UV.v) leans +B (G > 150)
        val n = 32
        val dome = FloatArray(n * n) { idx ->
            val x = (idx % n) - 16f
            val y = (idx / n) - 16f
            val d2 = (x * x + y * y) / (10f * 10f)
            (1f - d2).coerceIn(0f, 1f)
        }
        val domePx = MedalTextureGenerator.heightfieldToSobelNormalPixels(
            height = dome,
            width = n,
            heightPx = n,
            strength = 4.0f,
            tileable = false
        )
        val rightSample = domePx[16 * n + 20]
        val rightR = (rightSample ushr 16) and 0xFF
        assertTrue("Raised dome right flank must lean +T (R > 150, got $rightR)", rightR > 150)

        val topSample = domePx[12 * n + 16]
        val topG = (topSample ushr 8) and 0xFF
        assertTrue("Raised dome top flank must lean +B (G > 150, got $topG)", topG > 150)
    }
}
