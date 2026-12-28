package com.vzone.pachinko.render

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.VertexBuffer
import com.google.android.filament.VertexBuffer.AttributeType
import com.google.android.filament.VertexBuffer.VertexAttribute
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full-body 3D industrial cabinet & playfield hardware meshes for the original
 * VZone flagship curved-armor pachinko cabinet.
 *
 * Coordinate system (SI meters, matching the 480 Hz C++20 physics engine 1:1):
 * - Playfield face: z = 0.0f
 * - Circular glass portal center: (0.0f, 0.270f), inner opening radius ~0.208 m
 * - Full-body cabinet span: x in [-0.260, +0.260], y in [-0.255, +0.555], z in [-0.060, +0.145]
 * - Moving parts (PUSH cap, handle knob, Denchu/Attacker flaps, dual shutters, title gimmick)
 *   are modeled cleanly about local origin (0, 0, 0).
 */
object GraphicaCabinetMeshes {

    private const val PORTAL_CX = 0.0f
    private const val PORTAL_CY = 0.270f
    private const val PUSH_CX = 0.0f
    private const val PUSH_CY = -0.064f
    private const val HANDLE_CX = 0.184f
    private const val HANDLE_CY = -0.146f

    // -------------------------------------------------------------------------
    // 1. Deep Solid Cabinet Chassis + Circular Shadow-Box + Speaker Skirt
    // -------------------------------------------------------------------------

    fun buildCabinetChassisMesh(engine: Engine): MeshData =
        buildCabinetChassisRaw().upload(engine)

    internal fun buildCabinetChassisRaw(): RawMesh = rawMesh {
        // 1a. Deep solid rear cabinet enclosure (z = -0.060..-0.008), behind playfield & recessed LCD.
        beveledBox(-0.258f, 0.258f, -0.255f, 0.555f, -0.060f, -0.008f, bevel = 0.004f)

        // 1b. Upper outer chassis body around the circular playfield cutout (open front & back over r < 0.212m).
        polarRectShell(
            cx = PORTAL_CX,
            cy = PORTAL_CY,
            rInner = 0.212f,
            xMin = -0.258f,
            xMax = 0.258f,
            yMin = 0.024f,
            yMax = 0.555f,
            segments = 96,
            radialSteps = 6,
            zBackFn = { _, _ -> -0.008f },
            zFrontFn = { frac, _ -> 0.022f - 0.002f * frac * frac },
            smoothFront = true,
            smoothInnerWall = true
        )

        // 1c. Recessed circular playfield shadow-box barrel wall (r = 0.212m, z = 0.000..+0.032m, open front & back).
        // 96 radial segments with smooth chamfered front/back bevel rings and strictly outward (+dz, -dr) normals!
        lathe(
            segments = 96,
            center = V3(PORTAL_CX, PORTAL_CY, 0f),
            rings = buildList {
                add(CabRing(0.2128f, 0.0000f, 0f, -1f))
                add(CabRing(0.2174f, 0.0000f, 0f, -1f))
                add(CabRing(0.2180f, 0.0004f, 0.71f, -0.71f))
                add(CabRing(0.2182f, 0.0010f, 1f, 0f))
                add(CabRing(0.2182f, 0.0308f, 1f, 0f))
                // Smoothly rounded front shadow-box rim arc (phi: 1..rimSteps; i=0 is (0.2182, 0.0308) above)
                val rimSteps = 6
                val rMid = 0.2151f
                val rRad = 0.0031f
                val zBase = 0.0308f
                val zRad = 0.0012f
                for (i in 1..rimSteps) {
                    val phi = PI * i / rimSteps
                    val r = rMid + rRad * cos(phi).toFloat()
                    val z = zBase + zRad * sin(phi).toFloat()
                    val nr = cos(phi).toFloat() / rRad
                    val nz = sin(phi).toFloat() / zRad
                    val nl = sqrt(nr * nr + nz * nz)
                    add(CabRing(r, z, nr / nl, nz / nl))
                }
                add(CabRing(0.2120f, 0.0010f, -1f, 0f))
                add(CabRing(0.2122f, 0.0004f, -0.71f, -0.71f))
                add(CabRing(0.2128f, 0.0000f, 0f, -1f))
            }
        )

        // 1d. Lower cabinet inner chassis backing & recessed shelf behind the sculpted white armor.
        beveledBox(-0.256f, 0.256f, -0.192f, 0.028f, -0.008f, 0.028f, bevel = 0.0025f)
        // Upper stepped inner console shelf under the glass portal & PUSH tower base.
        beveledBox(-0.244f, 0.244f, -0.036f, 0.024f, 0.024f, 0.052f, bevel = 0.003f)
        // Central structural mounting bolster behind the protruding crystal PUSH pedestal.
        beveledBox(-0.080f, 0.080f, -0.140f, 0.008f, 0.024f, 0.048f, bevel = 0.003f)

        // 1e. Bottom black speaker grille skirt (y in [-0.255, -0.192]).
        // Acoustic backing bulkhead
        beveledBox(-0.258f, 0.258f, -0.255f, -0.192f, -0.008f, 0.030f, bevel = 0.002f)
        // Perimeter speaker skirt frame rails:
        // Top skirt rail smoothly recesses flush to z = 0.0315m at the far flanks (|x| > 0.204m)
        // so zero dark horizontal stub ever juts out at the left/right edges above the upper ball tray!
        loftX(
            listOf(
                CabXSection(-0.258f, -0.198f, -0.192f, 0.026f, 0.0312f, 0.0010f),
                CabXSection(-0.214f, -0.198f, -0.192f, 0.026f, 0.0320f, 0.0010f),
                CabXSection(-0.196f, -0.198f, -0.192f, 0.028f, 0.0425f, 0.0014f),
                CabXSection(0.196f, -0.198f, -0.192f, 0.028f, 0.0425f, 0.0014f),
                CabXSection(0.214f, -0.198f, -0.192f, 0.026f, 0.0320f, 0.0010f),
                CabXSection(0.258f, -0.198f, -0.192f, 0.026f, 0.0312f, 0.0010f)
            )
        )
        beveledBox(-0.258f, 0.258f, -0.255f, -0.249f, 0.028f, 0.044f, bevel = 0.0014f)
        beveledBox(-0.258f, -0.246f, -0.255f, -0.198f, 0.028f, 0.042f, bevel = 0.0014f)
        beveledBox(0.246f, 0.258f, -0.255f, -0.198f, 0.028f, 0.042f, bevel = 0.0014f)

        // Sculpted horizontal acoustic louvre slats
        val slatCount = 7
        for (i in 0 until slatCount) {
            val t = (i + 0.5f) / slatCount
            val yc = -0.248f + t * 0.049f
            loftX(
                listOf(
                    CabXSection(-0.246f, yc - 0.0018f, yc + 0.0018f, 0.030f, 0.039f, 0.0005f),
                    CabXSection(0.246f, yc - 0.0018f, yc + 0.0018f, 0.030f, 0.039f, 0.0005f)
                )
            )
        }

        // Raised diagonal diamond-lattice grille ribs across the speaker skirt
        val ribSpacing = 0.068f
        val yBot = -0.249f
        val yTop = -0.198f
        val dy = yTop - yBot
        for (k in -4..4) {
            val xStart = k * ribSpacing
            // Up-right diagonal rib
            clipSegmentToRect(xStart - dy * 0.55f, yBot, xStart + dy * 0.55f, yTop, -0.246f, 0.246f, yBot, yTop)?.let { (a, b) ->
                sweep(listOf(CabCut(a, 0.0022f), CabCut(b, 0.0022f)), 0.035f, 0.0445f, bevel = 0.35f)
            }
            // Down-right diagonal rib
            clipSegmentToRect(xStart - dy * 0.55f, yTop, xStart + dy * 0.55f, yBot, -0.246f, 0.246f, yBot, yTop)?.let { (a, b) ->
                sweep(listOf(CabCut(a, 0.0022f), CabCut(b, 0.0022f)), 0.035f, 0.0445f, bevel = 0.35f)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. Authentic Stainless Chrome Hinges, Keyhole Bezel & Hardware Rivets
    // -------------------------------------------------------------------------

    fun buildChromeHingesAndHardwareMesh(engine: Engine): MeshData =
        buildChromeHingesAndHardwareRaw().upload(engine)

    internal fun buildChromeHingesAndHardwareRaw(): RawMesh = rawMesh {
        // 2a. Top-left stainless chrome door hinge (-0.258, 0.542)
        // Stepped multi-knuckle vertical hinge barrel along Y axis
        cylinderY(cx = -0.256f, cz = 0.028f, yMin = 0.525f, yMax = 0.533f, r = 0.0078f, segments = 24)
        cylinderY(cx = -0.256f, cz = 0.028f, yMin = 0.533f, yMax = 0.547f, r = 0.0092f, segments = 24)
        cylinderY(cx = -0.256f, cz = 0.028f, yMin = 0.547f, yMax = 0.555f, r = 0.0080f, segments = 24)
        cylinderY(cx = -0.256f, cz = 0.028f, yMin = 0.555f, yMax = 0.558f, r = 0.0056f, segments = 20)
        // Top-left L-bracket strap wrapping into the upper door crown
        beveledBox(-0.260f, -0.224f, 0.545f, 0.555f, 0.002f, 0.034f, bevel = 0.0015f)
        beveledBox(-0.260f, -0.244f, 0.528f, 0.547f, 0.002f, 0.026f, bevel = 0.0015f)

        // 2b. Bottom-left flush-recessed stainless door pivot seam (cleanly tucked at x <= -0.253, z <= 0.026
        //     with ZERO protruding horizontal bracket stub above the upper ball tray!)
        cylinderY(cx = -0.2568f, cz = 0.0210f, yMin = -0.204f, yMax = -0.196f, r = 0.0034f, segments = 20)
        cylinderY(cx = -0.2568f, cz = 0.0210f, yMin = -0.196f, yMax = -0.184f, r = 0.0038f, segments = 20)
        cylinderY(cx = -0.2568f, cz = 0.0210f, yMin = -0.184f, yMax = -0.176f, r = 0.0034f, segments = 20)
        // Flush vertical seam anchor flange (strictly x in [-0.260, -0.254], flush with door trim bar)
        beveledBox(-0.2600f, -0.2538f, -0.202f, -0.174f, 0.012f, 0.0255f, bevel = 0.0010f)

        // 2c. Right-side door keyhole bezel at (+0.228, -0.082, +0.072)
        val keyCenter = V3(0.228f, -0.082f, 0f)
        lathe(
            segments = 32,
            center = keyCenter,
            rings = listOf(
                CabRing(0.0000f, 0.0600f, 0f, -1f),
                CabRing(0.0112f, 0.0600f, 0f, -1f),
                CabRing(0.0120f, 0.0612f, 1f, 0f),
                CabRing(0.0120f, 0.0728f, 1f, 0f),
                CabRing(0.0110f, 0.0750f, 0.55f, 0.83f),
                CabRing(0.0088f, 0.0756f, 0f, 1f),
                CabRing(0.0076f, 0.0748f, -0.60f, 0.80f),
                CabRing(0.0072f, 0.0715f, -1f, 0f),
                CabRing(0.0066f, 0.0715f, 0f, 1f),
                CabRing(0.0000f, 0.0715f, 0f, 1f)
            )
        )
        // Raised central key-barrel boss & vertical keyhole slot frame
        beveledBox(0.2266f, 0.2294f, -0.0862f, -0.0778f, 0.0710f, 0.0742f, bevel = 0.0004f)
        boss(V3(0.228f, -0.082f, 0f), 0.0046f, 0.0710f, 0.0734f, sides = 16, bevel = 0.25f)

        // 2d. Right-edge chrome door seam trim bar & cabinet fastener rivets
        beveledBox(0.2545f, 0.2600f, -0.184f, 0.544f, 0.014f, 0.025f, bevel = 0.0012f)
        beveledBox(-0.2600f, -0.2545f, -0.172f, 0.520f, 0.014f, 0.025f, bevel = 0.0012f)

        // Machined dome trim rivets along cabinet corners & speaker frame
        val rivetCoords = listOf(
            V3(-0.246f, 0.542f, 0.044f),
            V3(0.246f, 0.542f, 0.044f),
            V3(-0.248f, 0.270f, 0.042f),
            V3(0.248f, 0.270f, 0.042f),
            V3(-0.248f, 0.048f, 0.042f),
            V3(0.248f, 0.048f, 0.042f),
            V3(-0.251f, -0.224f, 0.043f),
            V3(0.251f, -0.224f, 0.043f),
            V3(-0.120f, -0.251f, 0.043f),
            V3(0.120f, -0.251f, 0.043f)
        )
        for (p in rivetCoords) {
            boss(V3(p.x, p.y, 0f), 0.0032f, p.z - 0.002f, p.z + 0.0022f, sides = 12, bevel = 0.35f)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Iconic VZone Pearl-White Sculpted Lower Armor
    // -------------------------------------------------------------------------

    fun buildGraphicaWhiteArmorMesh(engine: Engine): MeshData =
        buildGraphicaWhiteArmorRaw().upload(engine)

    private fun whiteArmorFrontZ(x: Float, y: Float, isRight: Boolean): Float {
        val ax = abs(x)
        // Normalized horizontal travel: 0 at PUSH bay edge (0.050), 1 at outer cabinet edge (0.256)
        val tx = ((ax - 0.050f) / 0.206f).coerceIn(0f, 1f)
        // Smooth forward arch sweeping dramatically out toward the central PUSH tower
        val archX = 1f - tx.pow(1.45f)
        // Upper edge slopes downward smoothly from outer wing (+0.036) toward PUSH bay (-0.018)
        val yTopAtX = -0.018f + 0.054f * tx
        val ty = ((y - (-0.192f)) / (yTopAtX - (-0.192f)).coerceAtLeast(0.04f)).coerceIn(0f, 1f)
        // Sculpted mid-height forward swell (compound curved automotive/mecha surface)
        val swellY = sin(ty * PI.toFloat()).coerceAtLeast(0f).pow(0.75f)
        var z = 0.028f + 0.050f * archX + 0.016f * swellY * (0.35f + 0.65f * archX)

        // Crisp sculpted bevel roll-off along the extreme outer side & bottom edges
        val edgeFadeX = smoothstep(0.84f, 1.0f, tx)
        z -= 0.008f * edgeFadeX
        val bottomRoll = 1f - smoothstep(0.0f, 0.12f, ty)
        z -= 0.007f * bottomRoll

        // Recessed circular ergonomic pocket on the lower-right cheek for the rotary handle
        if (isRight) {
            val dx = x - HANDLE_CX
            val dy = y - HANDLE_CY
            val dist = sqrt(dx * dx + dy * dy)
            val pocket = 1f - smoothstep(0.038f, 0.064f, dist)
            z -= 0.014f * pocket
        }
        return z.coerceIn(0.028f, 0.094f)
    }

    private fun buildWhiteArmorFrontGrid(isRight: Boolean): Array<Array<V3>> {
        val cols = 14
        val rows = 10
        val sign = if (isRight) 1f else -1f
        val front = Array(rows) { Array(cols) { V3.ZERO } }
        for (r in 0 until rows) {
            val v = r.toFloat() / (rows - 1)
            for (c in 0 until cols) {
                val u = if (isRight) c.toFloat() / (cols - 1) else 1f - c.toFloat() / (cols - 1)
                val yOuterTop = 0.036f
                val yInnerTop = -0.014f
                val yBot = -0.192f
                val yTop = yInnerTop + (yOuterTop - yInnerTop) * u.pow(0.92f)
                val y = yBot + (yTop - yBot) * v

                val dyPush = y - PUSH_CY
                val pushClearR = 0.067f
                val circleX = if (abs(dyPush) < pushClearR) {
                    sqrt((pushClearR * pushClearR - dyPush * dyPush).coerceAtLeast(0f))
                } else {
                    0.048f
                }
                val xInner = max(0.048f, circleX)
                val xOuter = 0.256f
                val ax = xInner + (xOuter - xInner) * u
                val x = sign * ax
                front[r][c] = V3(x, y, whiteArmorFrontZ(x, y, isRight))
            }
        }
        return front
    }

    private fun buildLowerTrayChuteFrontGrid(): Array<Array<V3>> {
        val chuteCols = 17
        val chuteRows = 6
        val chuteF = Array(chuteRows) { Array(chuteCols) { V3.ZERO } }
        for (c in 0 until chuteCols) {
            val u = c.toFloat() / (chuteCols - 1)
            val x = -0.136f + u * 0.272f
            val nx = x / 0.136f
            for (r in 0 until chuteRows) {
                val v = r.toFloat() / (chuteRows - 1)
                val y = -0.346f + v * 0.076f // [-0.346, -0.270]
                // Sweeps forward smoothly near the bottom to shoot overflow balls cleanly into the basin
                val zf = 0.0620f - 0.0220f * v.pow(0.75f) + 0.0035f * (1f - nx * nx) * (1f - v)
                chuteF[r][c] = V3(x, y, zf)
            }
        }
        return chuteF
    }

    private fun sampleGridFrontZ(grid: Array<Array<V3>>, x: Float, y: Float, fallbackZ: Float): Float {
        fun triZ(a: V3, b: V3, c: V3): Float? {
            val v0x = b.x - a.x
            val v0y = b.y - a.y
            val v1x = c.x - a.x
            val v1y = c.y - a.y
            val v2x = x - a.x
            val v2y = y - a.y
            val den = v0x * v1y - v1x * v0y
            if (abs(den) < 1e-12f) return null
            val u = (v2x * v1y - v1x * v2y) / den
            val v = (v0x * v2y - v2x * v0y) / den
            return if (u >= -1e-4f && v >= -1e-4f && u + v <= 1f + 1e-4f) {
                a.z + u * (b.z - a.z) + v * (c.z - a.z)
            } else {
                null
            }
        }

        var best = Float.NEGATIVE_INFINITY
        val rows = grid.size
        val cols = grid[0].size
        for (r in 0 until rows - 1) {
            for (c in 0 until cols - 1) {
                val p00 = grid[r][c]
                val p01 = grid[r][c + 1]
                val p11 = grid[r + 1][c + 1]
                val p10 = grid[r + 1][c]
                triZ(p00, p01, p11)?.let { if (it > best) best = it }
                triZ(p00, p11, p10)?.let { if (it > best) best = it }
            }
        }
        return if (best.isFinite()) best else fallbackZ
    }

    internal fun buildGraphicaWhiteArmorRaw(): RawMesh = rawMesh {
        // Build left and right sweeping sculpted 3D pearl-white cheeks across y in [-0.192, +0.036].
        // Front surface curves smoothly forward in Z from +0.028m at outer flanks to +0.094m
        // hugging the central PUSH tower bay, with a recessed circular pocket on the lower-right
        // for the sculpted V-spoke rotary handle!
        val cols = 14
        val rows = 10
        for (isRight in listOf(false, true)) {
            val front = buildWhiteArmorFrontGrid(isRight)
            val back = Array(rows) { Array(cols) { V3.ZERO } }

            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val u = if (isRight) c.toFloat() / (cols - 1) else 1f - c.toFloat() / (cols - 1)
                    val p = front[r][c]
                    val zb = 0.022f + 0.006f * (1f - u)
                    back[r][c] = V3(p.x, p.y, zb)
                }
            }
            sculptedShell(front, back, smoothFront = true)
        }

        // Twin sculpted vertical white PUSH-tower cradle cheeks hugging the clear acrylic barrel
        for (sign in listOf(-1f, 1f)) {
            val colsC = 5
            val rowsC = 10
            val front = Array(rowsC) { Array(colsC) { V3.ZERO } }
            val back = Array(rowsC) { Array(colsC) { V3.ZERO } }
            for (r in 0 until rowsC) {
                val v = r.toFloat() / (rowsC - 1)
                val y = -0.188f + v * 0.172f // y in [-0.188, -0.016]
                val dyPush = y - PUSH_CY
                val cr = 0.0665f
                val innerEdge = if (abs(dyPush) < cr) {
                    sqrt((cr * cr - dyPush * dyPush).coerceAtLeast(0f))
                } else {
                    0.048f + 0.014f * ((abs(dyPush) - cr) / 0.060f).coerceIn(0f, 1f)
                }
                val outerEdge = innerEdge + 0.022f
                val crestZ = 0.094f - 0.010f * abs(v - 0.58f) * 2f
                for (c in 0 until colsC) {
                    val u = if (sign > 0f) c.toFloat() / (colsC - 1) else 1f - c.toFloat() / (colsC - 1)
                    val ax = innerEdge + (outerEdge - innerEdge) * u
                    // Crisp crowned bevel profile across the cradle jaw
                    val crown = sin(u * PI.toFloat()).coerceAtLeast(0f).pow(0.55f)
                    val zf = (crestZ - 0.010f * (1f - crown)).coerceAtLeast(0.072f)
                    front[r][c] = V3(sign * ax, y, zf)
                    back[r][c] = V3(sign * ax, y, 0.042f)
                }
            }
            sculptedShell(front, back, smoothFront = false)
        }

        // Sculpted bottom-center pearl-white connecting chin bridge under the V-cradle
        loftX(
            listOf(
                CabXSection(-0.072f, -0.192f, -0.180f, 0.036f, 0.084f, 0.0025f),
                CabXSection(-0.036f, -0.192f, -0.179f, 0.038f, 0.088f, 0.0025f),
                CabXSection(0.000f, -0.192f, -0.178f, 0.038f, 0.089f, 0.0025f),
                CabXSection(0.036f, -0.192f, -0.179f, 0.038f, 0.088f, 0.0025f),
                CabXSection(0.072f, -0.192f, -0.180f, 0.036f, 0.084f, 0.0025f)
            )
        )
    }

    // -------------------------------------------------------------------------
    // 4. Matte Jet-Black Angled Mecha Armor Inlays + V-Cradle + Mini Control Tray
    // -------------------------------------------------------------------------

    fun buildGraphicaBlackArmorMesh(engine: Engine): MeshData =
        buildGraphicaBlackArmorRaw().upload(engine)

    internal fun buildGraphicaBlackArmorRaw(): RawMesh = rawMesh {
        // 4a. Sharp diagonal jet-black zig-zag mecha chevrons cutting across left & right white armor
        // Modeled as curved 3D faceted armor shells sitting proudly at z = +0.072..+0.092m
        fun chevronZFront(ax: Float): Float {
            val t = ((ax - 0.068f) / 0.186f).coerceIn(0f, 1f)
            return 0.092f - 0.020f * t.pow(1.25f)
        }

        // Left zig-zag black chevron (stations along strictly ascending x from -0.252 to -0.068)
        val leftX = floatArrayOf(-0.252f, -0.218f, -0.186f, -0.152f, -0.118f, -0.086f, -0.068f)
        val leftYBot = floatArrayOf(-0.118f, -0.148f, -0.166f, -0.174f, -0.176f, -0.172f, -0.166f)
        val leftYTop = floatArrayOf(-0.092f, -0.128f, -0.144f, -0.104f, -0.116f, -0.130f, -0.124f)
        buildCurvedArmorBand(leftX, leftYBot, leftYTop, ::chevronZFront, thickness = 0.016f)

        // Right zig-zag black chevron (clearing the rotary handle pocket centered at (+0.184, -0.146))
        val rightX = floatArrayOf(0.068f, 0.086f, 0.116f, 0.144f, 0.174f, 0.214f, 0.248f)
        val rightYBot = floatArrayOf(-0.166f, -0.172f, -0.176f, -0.168f, -0.112f, -0.104f, -0.114f)
        val rightYTop = floatArrayOf(-0.124f, -0.130f, -0.114f, -0.100f, -0.092f, -0.088f, -0.094f)
        buildCurvedArmorBand(rightX, rightYBot, rightYTop, ::chevronZFront, thickness = 0.016f)

        // 4b. Lower-center sculpted matte-black V-cradle directly under the PUSH tower (x in [-0.068, +0.068], y in [-0.190, -0.115])
        val cradlePoly = listOf(
            V2(-0.048f, -0.190f),
            V2(0.048f, -0.190f),
            V2(0.068f, -0.126f),
            V2(0.056f, -0.115f),
            V2(0.032f, -0.126f),
            V2(0.000f, -0.132f),
            V2(-0.032f, -0.126f),
            V2(-0.056f, -0.115f),
            V2(-0.068f, -0.126f)
        )
        extrudeBeveledPoly(cradlePoly, zBack = 0.048f, zFront = 0.092f, bevelXY = 0.0035f, bevelZ = 0.0055f)
        // Raised sculpted diamond-emblem bezel frame inside the V-cradle at (0.0, -0.156)
        val emblemFrame = listOf(
            V2(0.000f, -0.176f),
            V2(0.024f, -0.156f),
            V2(0.000f, -0.136f),
            V2(-0.024f, -0.156f)
        )
        extrudeBeveledPoly(emblemFrame, zBack = 0.088f, zFront = 0.0955f, bevelXY = 0.0022f, bevelZ = 0.0022f)

        // 4c. Recessed right mini-button control tray (x in [+0.092, +0.185], y in [-0.028, +0.008])
        val rightTrayPoly = listOf(
            V2(0.096f, -0.028f),
            V2(0.178f, -0.028f),
            V2(0.185f, -0.018f),
            V2(0.182f, 0.004f),
            V2(0.170f, 0.008f),
            V2(0.098f, 0.006f),
            V2(0.092f, -0.006f)
        )
        extrudeBeveledPoly(rightTrayPoly, zBack = 0.042f, zFront = 0.076f, bevelXY = 0.0028f, bevelZ = 0.0035f)
        // Sculpted tactile mini-buttons mounted inside the right control tray
        boss(V3(0.138f, -0.010f, 0f), 0.0115f, 0.074f, 0.0815f, sides = 20, bevel = 0.26f)
        boss(V3(0.112f, -0.012f, 0f), 0.0065f, 0.074f, 0.0802f, sides = 16, bevel = 0.28f)
        boss(V3(0.165f, -0.008f, 0f), 0.0065f, 0.074f, 0.0802f, sides = 16, bevel = 0.28f)

        // 4d. Matching left dark-matte console intake trim beside the PUSH tower
        val leftTrayPoly = listOf(
            V2(-0.182f, -0.024f),
            V2(-0.096f, -0.026f),
            V2(-0.092f, -0.006f),
            V2(-0.098f, 0.006f),
            V2(-0.172f, 0.006f),
            V2(-0.184f, -0.008f)
        )
        extrudeBeveledPoly(leftTrayPoly, zBack = 0.042f, zFront = 0.072f, bevelXY = 0.0025f, bevelZ = 0.003f)
        // Note: Section 4e (recessed LED wing housings & 9+9 dark divider ribs) lives in
        // buildGraphicaLedHousingMesh() so metallic gold cabinets bind permanent obsidian dividers.
    }

    // -------------------------------------------------------------------------
    // 4e. Permanent Non-Emissive Jet-Black LED Wing Housing & Divider Ribs
    //     Separated from buildGraphicaBlackArmorMesh so metallic gold cabinets
    //     (Phantom Trigger, Golden Knight, Sengoku, etc.) always bind razor-sharp matte obsidian
    //     dividers cradling the 20 crystal prism LED blocks.
    // -------------------------------------------------------------------------

    fun buildGraphicaLedHousingMesh(engine: Engine): MeshData =
        buildGraphicaLedHousingRaw().upload(engine)

    internal fun buildGraphicaLedHousingRaw(): RawMesh = rawMesh {
        // Twin recessed matte jet-black optical LED wing housings & 9 crisp dark separator channels per wing
        // Cradles the 10 individual beveled crystal prism LED lens blocks in buildGraphicaLedWingsRaw()
        // with zero overlap / zero z-fighting so each crystal prism reads sharply instead of flat tape!
        for (sign in listOf(-1f, 1f)) {
            fun wingPt(t: Float): V3 {
                val tc = t.coerceIn(0f, 1f)
                val x = sign * (0.072f + t * 0.176f)
                val y = -0.068f + t * 0.084f - 0.006f * sin(tc * PI.toFloat())
                val z = 0.095f - 0.044f * tc.pow(1.25f)
                return V3(x, y, z)
            }
            fun wingHalfW(t: Float): Float = 0.0078f + 0.0032f * sin(t.coerceIn(0f, 1f) * PI.toFloat())
            fun wingHalfD(t: Float): Float = 0.0055f + 0.0018f * (1f - t.coerceIn(0f, 1f))

            // Recessed dark backing track hugging the compound 3D white armor behind all 10 crystal prisms
            val trackSteps = 14
            val trackPath = List(trackSteps + 1) { i ->
                val t = -0.015f + 1.030f * (i.toFloat() / trackSteps)
                val c = wingPt(t)
                val hw = wingHalfW(t) * 1.12f
                val hd = wingHalfD(t)
                Cut3D(V3(c.x, c.y, c.z - hd * 0.94f), hw, hd * 0.44f)
            }
            sweep3D(trackPath, bevel = 0.30f)

            // 9 physical dark separator divider ribs nestled strictly inside the gaps between the 10 prisms
            // plus 2 crisp dark end-cap bumpers sealing both ends of each diagonal LED wing housing
            val dividerTs = buildList {
                add(-0.006f)
                for (k in 1 until 10) add(k * 0.10f)
                add(1.006f)
            }
            for ((idx, tDiv) in dividerTs.withIndex()) {
                val isEndCap = idx == 0 || idx == dividerTs.lastIndex
                val pPrev = wingPt(tDiv - 0.008f)
                val pNext = wingPt(tDiv + 0.008f)
                val fwd = (pNext - pPrev).unit()
                val refUp = if (abs(fwd.z) < 0.92f) V3(0f, 0f, 1f) else V3(0f, 1f, 0f)
                val left = refUp.cross(fwd).unit()
                val up = fwd.cross(left).unit()
                val center = wingPt(tDiv)
                val hw = wingHalfW(tDiv) * (if (isEndCap) 1.10f else 1.04f)
                val hd = wingHalfD(tDiv)
                val ribHalfLen = if (isEndCap) 0.0015f else 0.00065f
                val ribCenter = center + up * (-hd * 0.18f)
                val ribHalfH = hd * 0.62f
                orientedBeveledBlock(
                    center = ribCenter,
                    fwd = fwd,
                    left = left,
                    up = up,
                    halfL = ribHalfLen,
                    halfW = hw,
                    halfH = ribHalfH,
                    bevel = 0.00028f
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // 4f. Mid-Deck CNC Mirror-Chrome Luxury Accent Trim Assembly
    //     Rendered at identity transform in `materials.graphicaChromeHardware`
    //     across ALL 13 machines to give the mid-console authentic luxury watch-grade
    //     metallic highlights with zero floating, zero z-fighting, and strict clearances
    //     against LED prism blocks, PUSH tower, rotary handle, and upper ball tray!
    // -------------------------------------------------------------------------

    fun buildMidDeckChromeAccentMesh(engine: Engine): MeshData =
        buildMidDeckChromeAccentRaw().upload(engine)

    internal fun buildMidDeckChromeAccentRaw(): RawMesh = rawMesh {
        val leftWhiteGrid = buildWhiteArmorFrontGrid(isRight = false)
        val rightWhiteGrid = buildWhiteArmorFrontGrid(isRight = true)

        // 1a. Left & right swept CNC mirror-chrome wing accent trim rails hugging the exact
        //     triangulated white armor front surface (+1.4 mm proud crown, -1.2 mm tucked rear skirt).
        for (isRight in listOf(false, true)) {
            val sign = if (isRight) 1f else -1f
            val whiteGrid = if (isRight) rightWhiteGrid else leftWhiteGrid
            val zSurf: (Float, Float) -> Float = { px, py ->
                sampleGridFrontZ(whiteGrid, px, py, whiteArmorFrontZ(px, py, isRight))
            }

            // Upper swept diagonal bevel crease rail flanking the PUSH tower & sweeping parallel
            // cleanly beneath the 10-prism diagonal LED wing housing (ax in [0.088, 0.248], >= 4.8 mm LED gap)
            val upperSteps = 28
            val upperPts = List(upperSteps + 1) { i ->
                val t = i.toFloat() / upperSteps
                val ax = 0.088f + t * 0.160f
                val y = -0.086f + t * 0.081f - 0.005f * sin(t * PI.toFloat())
                V2(sign * ax, y)
            }
            surfaceTrimRail(
                pts = upperPts,
                halfWidthFn = { t -> 0.0024f * (0.58f + 0.42f * sin(t * PI.toFloat())) },
                zSurfaceFn = zSurf,
                zBackOffset = -0.0012f,
                zShoulderOffset = 0.0008f,
                zCrownOffset = 0.0014f,
                endTaperLen = 0.0022f
            )

            // Lower swept bevel crease rail hugging the bottom white wing edge cleanly below
            // the black zig-zag chevron (yBot >= -0.176) and cleanly above the upper ball tray (y <= -0.194).
            // Right side stops cleanly at x = +0.136 (+12.5 mm clear of rotary handle collar & thumb-rest shroud!).
            val lowerSteps = if (isRight) 14 else 28
            val axEnd = if (isRight) 0.136f else 0.246f
            val lowerPts = List(lowerSteps + 1) { i ->
                val t = i.toFloat() / lowerSteps
                val ax = 0.086f + t * (axEnd - 0.086f)
                val y = if (isRight) {
                    -0.1852f + 0.0008f * t
                } else {
                    -0.1852f + 0.0040f * t * t
                }
                V2(sign * ax, y)
            }
            surfaceTrimRail(
                pts = lowerPts,
                halfWidthFn = { t -> 0.0021f * (0.62f + 0.38f * sin(t * PI.toFloat())) },
                zSurfaceFn = zSurf,
                zBackOffset = -0.0012f,
                zShoulderOffset = 0.0008f,
                zCrownOffset = 0.0014f,
                endTaperLen = 0.0020f
            )
        }

        // 1b. Chamfered CNC mirror-chrome picture-frame bezel framing the top-right 3-button pod
        //     (buildGraphicaBlackArmorRaw 4c: zFront = 0.0760, buttons at (0.112,-0.012 r=6.5mm),
        //      (0.138,-0.010 r=11.5mm), (0.165,-0.008 r=6.5mm) rising to z = 0.0802..0.0815).
        //     Angled lower-right edge sweeps parallel to the LED wing with strictly positive clearance
        //     against ALL 10 crystal LED prisms AND ALL 3 tactile buttons protruding proudly inside!
        val podOuter = listOf(
            V2(0.0980f, -0.0252f),
            V2(0.1481f, -0.0252f),
            V2(0.1772f, -0.0111f),
            V2(0.1782f, 0.0026f),
            V2(0.1696f, 0.0054f),
            V2(0.0992f, 0.0038f),
            V2(0.0952f, -0.0060f)
        )
        val podInner = listOf(
            V2(0.1000f, -0.0234f),
            V2(0.1489f, -0.0234f),
            V2(0.1754f, -0.0105f),
            V2(0.1760f, 0.0012f),
            V2(0.1690f, 0.0034f),
            V2(0.1010f, 0.0018f),
            V2(0.0974f, -0.0060f)
        )
        chamferedFrameBezel(
            outer = podOuter,
            inner = podInner,
            zBack = 0.0748f,      // -1.2 mm tucked cleanly into rightTrayPoly (zFront = 0.0760)
            zWallTop = 0.0764f,
            zCrown = 0.0774f,     // +1.4 mm proud mirror crown (buttons protrude +2.8..4.1 mm above!)
            zInnerLip = 0.0764f
        )

        // 1c. Chamfered CNC mirror-chrome diamond collar bezel framing the central bottom diamond
        //     accent badge at (0.0, -0.156) directly below the PUSH tower (V-cradle zFront = 0.0920,
        //     black emblemFrame rx=0.024 ry=0.020 zFront=0.0955, LED diamondGem rx=0.0155 ry=0.0135 zMax=0.1040).
        val diaCy = -0.1560f
        val diaOuter = listOf(
            V2(0.0000f, diaCy - 0.0204f),
            V2(0.0244f, diaCy),
            V2(0.0000f, diaCy + 0.0204f),
            V2(-0.0244f, diaCy)
        )
        val diaInner = listOf(
            V2(0.0000f, diaCy - 0.0146f),
            V2(0.0168f, diaCy),
            V2(0.0000f, diaCy + 0.0146f),
            V2(-0.0168f, diaCy)
        )
        chamferedFrameBezel(
            outer = diaOuter,
            inner = diaInner,
            zBack = 0.0908f,      // -1.2 mm tucked cleanly into V-cradle front face (z = 0.0920)
            zWallTop = 0.0960f,
            zCrown = 0.0970f,     // +1.5 mm proud of black emblemFrame (0.0955); LED diamond peaks at 0.1040!
            zInnerLip = 0.0960f
        )
    }

    // -------------------------------------------------------------------------
    // 5. Multi-Layered 3D Metallic Gold & Pearl-Silver Upper Ornate Frame Wings
    // -------------------------------------------------------------------------

    fun buildUpperOrnateFrameMesh(engine: Engine): MeshData =
        buildUpperOrnateFrameRaw().upload(engine)

    internal fun buildUpperOrnateFrameRaw(): RawMesh = rawMesh {
        // 5a. Sculpted 3D main upper frame wings wrapping the circular portal (y in [0.025, 0.550], z in [+0.020, +0.056]).
        // Upgraded to 96 radial segments x 12 radial steps with C2-smooth cheek curvature and smooth interpolated
        // vertex normals so metallic gold/clearcoat reflections sweep like CNC-machined hardware with ZERO faceting!
        polarRectShell(
            cx = PORTAL_CX,
            cy = PORTAL_CY,
            rInner = 0.216f,
            xMin = -0.256f,
            xMax = 0.256f,
            yMin = 0.025f,
            yMax = 0.550f,
            segments = 96,
            radialSteps = 12,
            zBackFn = { _, _ -> 0.020f },
            zFrontFn = { frac, angle ->
                // C2-smooth sculpted cheek dome (zero slope cusps at inner/outer edges or top/bottom poles)
                val s = sin(frac * PI.toFloat()).coerceAtLeast(0f)
                val cheekArch = s * s * (1.24f - 0.24f * s)
                val sideWeight = 0.5f + 0.5f * cos(2f * angle) // smooth cos^2(angle)
                val topWeight = smoothstep(0.15f, 1.0f, sin(angle))
                val baseZ = 0.0300f +
                    0.0145f * cheekArch +
                    0.0032f * sideWeight * cheekArch +
                    0.0036f * topWeight * (0.40f + 0.60f * cheekArch)
                // Gentle outer edge bevel roll-off toward the cabinet flank
                val edgeDrop = 0.0055f * smoothstep(0.76f, 1.0f, frac)
                (baseZ - edgeDrop).coerceIn(0.024f, 0.050f)
            },
            smoothFront = true,
            smoothInnerWall = true
        )

        // 5b. Heavy CNC-machined 96-segment circular glass-retaining electroplated gold/chrome ring
        // (r = 0.2095..0.2275m, z = +0.022..+0.0488m) with dense analytically interpolated normals!
        lathe(
            segments = 96,
            center = V3(PORTAL_CX, PORTAL_CY, 0f),
            rings = buildList {
                // Rear seating base
                add(CabRing(0.2095f, 0.0220f, 0f, -1f))
                add(CabRing(0.2266f, 0.0220f, 0f, -1f))
                // Outer vertical collar wall
                add(CabRing(0.2275f, 0.0230f, 1f, 0f))
                add(CabRing(0.2275f, 0.0365f, 1f, 0f))
                // Machined stepped outer highlight groove shoulder
                add(CabRing(0.2264f, 0.0384f, 0.72f, 0.69f))
                add(CabRing(0.2248f, 0.0394f, 0.35f, 0.94f))
                // Smooth 14-step analytical elliptical crown bevel (phi: 0 -> PI, starting at r=0.2242, z=0.0408)
                val crownSteps = 14
                val rCenter = 0.2172f
                val rx = 0.0070f
                val zBase = 0.0408f
                val rz = 0.0080f
                for (i in 0..crownSteps) {
                    val phi = PI * i / crownSteps
                    val r = rCenter + rx * cos(phi).toFloat()
                    val z = zBase + rz * sin(phi).toFloat()
                    val nr = cos(phi).toFloat() / rx
                    val nz = sin(phi).toFloat() / rz
                    val nl = sqrt(nr * nr + nz * nz)
                    add(CabRing(r, z, nr / nl, nz / nl))
                }
                // Inner luxury watch-bezel step descending to rear flange
                add(CabRing(0.2102f, 0.0352f, -1f, 0f))
                add(CabRing(0.2095f, 0.0342f, -0.82f, 0.57f))
                add(CabRing(0.2095f, 0.0220f, -1f, 0f))
            }
        )

        // 5c. Ornate diagonal corner crown fins + layered stepped inner highlight blades (y = 0.41..0.55, z up to +0.058m!)
        for (sign in listOf(-1f, 1f)) {
            // Primary sweeping diagonal golden crown wing
            val topFinPts = listOf(
                V2(sign * 0.145f, 0.548f),
                V2(sign * 0.186f, 0.548f),
                V2(sign * 0.249f, 0.448f),
                V2(sign * 0.247f, 0.416f),
                V2(sign * 0.226f, 0.436f),
                V2(sign * 0.165f, 0.514f)
            )
            extrudeBeveledPoly(topFinPts, zBack = 0.034f, zFront = 0.056f, bevelXY = 0.0030f, bevelZ = 0.0052f)

            // Layered upper stepped crystal-edge inner fin rib (catches razor-sharp specular streak like ref_1geki_oni2)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.158f, 0.541f), 0.0038f, 0.85f),
                    CabCut(V2(sign * 0.194f, 0.506f), 0.0046f, 1.00f),
                    CabCut(V2(sign * 0.236f, 0.444f), 0.0034f, 0.82f)
                ),
                low = 0.044f,
                high = 0.0582f,
                bevel = 0.44f
            )

            // Secondary outer top-corner golden blade ear
            val cornerBlade = listOf(
                V2(sign * 0.205f, 0.548f),
                V2(sign * 0.252f, 0.548f),
                V2(sign * 0.254f, 0.468f),
                V2(sign * 0.236f, 0.486f)
            )
            extrudeBeveledPoly(cornerBlade, zBack = 0.032f, zFront = 0.052f, bevelXY = 0.0025f, bevelZ = 0.0042f)

            // Lower cheek swept golden spear fin flanking the transition to the lower white armor
            val lowerSpear = listOf(
                V2(sign * 0.254f, 0.098f),
                V2(sign * 0.254f, 0.068f),
                V2(sign * 0.174f, 0.026f),
                V2(sign * 0.150f, 0.028f),
                V2(sign * 0.172f, 0.045f),
                V2(sign * 0.238f, 0.089f)
            )
            extrudeBeveledPoly(lowerSpear, zBack = 0.030f, zFront = 0.054f, bevelXY = 0.0024f, bevelZ = 0.0045f)

            // Layered inner spear ridge accent on lower cheek
            sweep(
                listOf(
                    CabCut(V2(sign * 0.168f, 0.036f), 0.0030f, 0.82f),
                    CabCut(V2(sign * 0.208f, 0.060f), 0.0038f, 1.00f),
                    CabCut(V2(sign * 0.244f, 0.084f), 0.0028f, 0.80f)
                ),
                low = 0.043f,
                high = 0.0562f,
                bevel = 0.44f
            )

            // Contoured outer side cheek trim bolster framing the vertical diamond LED rail
            loftY(
                listOf(
                    YSection(0.092f, sign * 0.245f, sign * 0.255f, 0.034f, 0.048f, 0.0020f),
                    YSection(0.180f, sign * 0.245f, sign * 0.256f, 0.034f, 0.052f, 0.0022f),
                    YSection(0.270f, sign * 0.245f, sign * 0.256f, 0.034f, 0.053f, 0.0022f),
                    YSection(0.360f, sign * 0.245f, sign * 0.256f, 0.034f, 0.052f, 0.0022f),
                    YSection(0.448f, sign * 0.245f, sign * 0.255f, 0.034f, 0.048f, 0.0020f)
                )
            )
        }

        // 5d. Layered concentric crystal trim ribs sweeping outside the 96-segment circular bezel
        // on the 4 diagonal quadrants (staying completely clear of the vertical ±0.236m diamond LEDs!)
        val trimArcs = listOf(
            Triple(36f, 70f, 0.2325f),   // Upper-right inner trim rib
            Triple(110f, 144f, 0.2325f), // Upper-left inner trim rib
            Triple(216f, 248f, 0.2325f), // Lower-left inner trim rib
            Triple(292f, 324f, 0.2325f)  // Lower-right inner trim rib
        )
        for ((fromDeg, toDeg, rad) in trimArcs) {
            val steps = 20
            val ribPath = List(steps + 1) { i ->
                val t = i.toFloat() / steps
                val ang = (fromDeg + (toDeg - fromDeg) * t) * PI / 180.0
                val taper = 0.65f + 0.35f * sin(t * PI.toFloat())
                CabCut(
                    V2(PORTAL_CX + cos(ang).toFloat() * rad, PORTAL_CY + sin(ang).toFloat() * rad),
                    width = 0.0032f * taper,
                    height = 0.80f + 0.20f * sin(t * PI.toFloat())
                )
            }
            sweep(ribPath, low = 0.038f, high = 0.0518f, bevel = 0.44f)
        }

        // 5e. Upper crown apex ornate sculpted brow crest across top center (y = 0.490..0.550)
        loftX(
            listOf(
                CabXSection(-0.155f, 0.498f, 0.548f, 0.032f, 0.050f, 0.0040f),
                CabXSection(-0.080f, 0.494f, 0.550f, 0.032f, 0.0535f, 0.0045f),
                CabXSection(0.000f, 0.490f, 0.550f, 0.032f, 0.0545f, 0.0045f),
                CabXSection(0.080f, 0.494f, 0.550f, 0.032f, 0.0535f, 0.0045f),
                CabXSection(0.155f, 0.498f, 0.548f, 0.032f, 0.050f, 0.0040f)
            )
        )

        // 5f. Crisp sharp-beveled metallic octagonal 7-link chain relief with recessed center studs
        // draped gracefully along the top arch (inspired by the forged gothic chain motif of ref_1geki_oni2.png!)
        val chainCount = 7
        for (i in 0 until chainCount) {
            val u = -1f + 2f * i / (chainCount - 1) // -1..+1
            val cx = u * 0.120f
            val cy = 0.526f - 0.011f * u * u
            // Follow shallow arch tangent + alternating over/under twist for authentic interlocked chain depth
            val slopeRad = atan2(-0.022f * u, 0.120f)
            val twist = if (i % 2 == 0) 0.22f else -0.22f
            val zLow = if (i % 2 == 0) 0.0508f else 0.0518f
            val zHigh = if (i % 2 == 0) 0.0574f else 0.0584f
            facetedChainLink(
                cx = cx,
                cy = cy,
                zLow = zLow,
                zHigh = zHigh,
                angleRad = slopeRad + twist,
                halfLen = 0.0158f,
                halfWid = 0.0074f,
                barWidth = 0.0026f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 6. Sculpted 3D Translucent LED Diffuser Wings, Diamonds, Rim & Emblem Jewel
    // -------------------------------------------------------------------------

    fun buildGraphicaLedWingsMesh(engine: Engine): MeshData =
        buildGraphicaLedWingsRaw().upload(engine)

    internal fun buildGraphicaLedWingsRaw(): RawMesh = rawMesh {
        // 6a. Twin iconic diagonal lower-cabinet LED wing bars flanking the PUSH tower:
        //     Sculpted as 10 individual beveled crystal prism LED lens blocks per wing (20 total)
        //     separated by physical dark separator channels (matching buildGraphicaBlackArmorRaw 4e)
        //     within the exact original 3D curve & outer envelope so light catches faceted 3D prisms!
        val prismCount = 10
        val slotSpan = 1f / prismCount
        val gapMargin = 0.0085f
        for (sign in listOf(-1f, 1f)) {
            fun wingPt(t: Float): V3 {
                val x = sign * (0.072f + t * 0.176f)
                val y = -0.068f + t * 0.084f - 0.006f * sin(t * PI.toFloat())
                // Follow the exact compound 3D forward curvature of the white armor
                val z = 0.095f - 0.044f * t.pow(1.25f)
                return V3(x, y, z)
            }

            for (k in 0 until prismCount) {
                val t0 = k * slotSpan + gapMargin
                val t1 = (k + 1) * slotSpan - gapMargin
                val tMid = (k + 0.5f) * slotSpan
                val p0 = wingPt(t0)
                val p1 = wingPt(t1)
                val center = wingPt(tMid)
                val spanVec = p1 - p0
                val halfLen = spanVec.length() * 0.5f
                val fwd = spanVec.unit()
                val refUp = if (abs(fwd.z) < 0.92f) V3(0f, 0f, 1f) else V3(0f, 1f, 0f)
                val left = refUp.cross(fwd).unit()
                val up = fwd.cross(left).unit()

                val halfWidth = 0.0078f + 0.0032f * sin(tMid * PI.toFloat())
                val halfDepth = 0.0055f + 0.0018f * (1f - tMid)

                crystalPrismBlock(
                    center = center,
                    fwd = fwd,
                    left = left,
                    up = up,
                    halfL = halfLen,
                    halfW = halfWidth,
                    halfD = halfDepth,
                    uStart = t0,
                    uEnd = t1
                )
            }
        }

        // 6b. Side-pillar diamond crystals moved to buildSideFrameCrystalGemsRaw() (LIT multi-faceted PBR!)

        // 6c. Glowing circular portal inner rim LED halo (r = 0.208m, z = +0.025..+0.034m)
        arc(
            center = V2(PORTAL_CX, PORTAL_CY),
            radius = 0.2082f,
            width = 0.0026f,
            low = 0.0250f,
            high = 0.0340f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 96
        )

        // 6d. Bottom-center diamond emblem LED jewel at (0.0, -0.156, +0.096)
        diamondGem(
            cx = 0.0f,
            cy = -0.156f,
            cz = 0.096f,
            rx = 0.0155f,
            ry = 0.0135f,
            depthFront = 0.0080f,
            depthBack = 0.0040f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 6e. 3D Sculpted Side-Frame Faceted Diamond Crystal LEDs
    //     8 crisp beveled diamond crystal pyramids (4 left at x = -0.2145, 4 right at x = +0.2145;
    //     y = 0.165, 0.235, 0.305, 0.375; z in [0.0365, 0.0475], rx = 0.0085 m, ry = 0.0145 m)
    //     with crisp flat table + 8 crown facets + stepped bezel backing collar.
    // -------------------------------------------------------------------------

    fun buildSideFrameCrystalGemsMesh(engine: Engine): MeshData =
        buildSideFrameCrystalGemsRaw().upload(engine)

    internal fun buildSideFrameCrystalGemsRaw(): RawMesh = rawMesh {
        // 12 sculpted 3D multi-faceted beveled diamond crystals (6 left + 6 right at exact x = ±0.236m pillar rail!)
        // Replaces flat UNLIT side diamonds with real LIT clearcoat gemstone prisms!
        val sideXs = floatArrayOf(-0.236f, 0.236f)
        val gemYs = floatArrayOf(0.116f, 0.176f, 0.236f, 0.296f, 0.356f, 0.416f)
        val rx = 0.0108f
        val ry = 0.0162f
        val zMin = 0.0440f
        val zMax = 0.0568f

        for (cx in sideXs) {
            for ((idx, cy) in gemYs.withIndex()) {
                val uPhase = idx.toFloat() / (gemYs.size - 1)
                facetedDiamondLozengeGem(
                    cx = cx,
                    cy = cy,
                    rx = rx,
                    ry = ry,
                    zBase = zMin,
                    zBezelFoot = 0.0448f,
                    zBezelTop = 0.0466f,
                    zStepIn = 0.0474f,
                    zGirdle = 0.0492f,
                    zCrownMid = 0.0532f,
                    zTable = zMax,
                    uBase = uPhase
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // 7. HERO 3D COMPONENT: Protruding Clear-Acrylic & Chrome PUSH Tower Pedestal
    // -------------------------------------------------------------------------

    fun buildCrystalPushHousingMesh(engine: Engine): MeshData =
        buildCrystalPushHousingRaw().upload(engine)

    internal fun buildCrystalPushHousingRaw(): RawMesh = rawMesh {
        val center = V3(PUSH_CX, PUSH_CY, 0f)

        // 7a. Heavy octagonal-rounded stepped pedestal base collar (z = +0.042..+0.072m, r = 0.066m)
        lathe(
            segments = 16,
            center = center,
            rings = listOf(
                CabRing(0.000f, 0.0420f, 0f, -1f),
                CabRing(0.063f, 0.0420f, 0f, -1f),
                CabRing(0.066f, 0.0455f, 0.85f, -0.52f),
                CabRing(0.066f, 0.0650f, 1f, 0f),
                CabRing(0.063f, 0.0710f, 0.60f, 0.80f),
                CabRing(0.056f, 0.0720f, 0f, 1f),
                CabRing(0.052f, 0.0700f, -0.55f, 0.83f),
                CabRing(0.049f, 0.0620f, -1f, 0f),
                CabRing(0.000f, 0.0620f, 0f, 1f)
            )
        )

        // 7b. Stepped transparent cylindrical-faceted outer barrel (hollow annular shell so core LED shines inside!)
        // Spans z = +0.066m to +0.132m, opening smoothly to cradle the r = 0.050m PUSH cap!
        lathe(
            segments = 32,
            center = center,
            rings = listOf(
                CabRing(0.0510f, 0.0660f, 0f, -1f),
                CabRing(0.0615f, 0.0660f, 0f, -1f),
                CabRing(0.0630f, 0.0690f, 1f, 0f),
                CabRing(0.0610f, 0.0980f, 1f, 0.08f),
                CabRing(0.0585f, 0.1180f, 0.96f, 0.28f),
                CabRing(0.0575f, 0.1285f, 0.80f, 0.60f),
                CabRing(0.0550f, 0.1320f, 0f, 1f),
                CabRing(0.0518f, 0.1320f, 0f, 1f),
                CabRing(0.0508f, 0.1295f, -0.65f, 0.76f),
                CabRing(0.0508f, 0.0700f, -1f, 0f),
                CabRing(0.0510f, 0.0660f, -1f, 0f)
            )
        )

        // 7c. 4 sculpted chrome vertical structural side ribs / buttresses flanking the clear tower
        val ribAnglesDeg = floatArrayOf(32f, 148f, 212f, 328f)
        for (deg in ribAnglesDeg) {
            val rad = deg * PI / 180.0
            val dir = V2(cos(rad).toFloat(), sin(rad).toFloat())
            val tangent = V2(-dir.y, dir.x)
            val steps = 5
            val rBase = 0.0615f
            val rTop = 0.0570f
            val halfW = 0.0068f
            val radialThick = 0.0060f

            // Build watertight tapered buttress rib along Z
            val front = Array(steps) { Array(2) { V3.ZERO } }
            val back = Array(steps) { Array(2) { V3.ZERO } }
            for (i in 0 until steps) {
                val t = i.toFloat() / (steps - 1)
                val z = 0.048f + t * 0.080f
                val rIn = rBase + (rTop - rBase) * t - 0.002f
                val rOut = rIn + radialThick * (1f - 0.28f * t)
                val hw = halfW * (1f - 0.25f * t)
                val cIn = V2(PUSH_CX + dir.x * rIn, PUSH_CY + dir.y * rIn)
                val cOut = V2(PUSH_CX + dir.x * rOut, PUSH_CY + dir.y * rOut)
                // Order columns so (col1 - col0) x (row1 - row0) points along +dir (radially outward)
                // Row increases with +Z; so col must increase with -tangent: (-tangent) x (+Z) = +dir!
                front[i][0] = V3(cOut.x + tangent.x * hw, cOut.y + tangent.y * hw, z)
                front[i][1] = V3(cOut.x - tangent.x * hw, cOut.y - tangent.y * hw, z)
                back[i][0] = V3(cIn.x + tangent.x * hw, cIn.y + tangent.y * hw, z)
                back[i][1] = V3(cIn.x - tangent.x * hw, cIn.y - tangent.y * hw, z)
            }
            sculptedShell(front, back, smoothFront = false)
        }

        // 7d. Lower front sculpted acrylic arch bridge framing the bottom of the crystal window
        arc(
            center = V2(PUSH_CX, PUSH_CY),
            radius = 0.0595f,
            width = 0.0052f,
            low = 0.086f,
            high = 0.122f,
            fromDeg = 228f,
            toDeg = 312f,
            segments = 16
        )
    }

    // -------------------------------------------------------------------------
    // 8. Internal Crystal PUSH Core LED Ring + Inverted Diamond Prism Core
    // -------------------------------------------------------------------------

    fun buildCrystalPushCoreLedMesh(engine: Engine): MeshData =
        buildCrystalPushCoreLedRaw().upload(engine)

    internal fun buildCrystalPushCoreLedRaw(): RawMesh = rawMesh {
        val center = V3(PUSH_CX, PUSH_CY, 0f)

        // 8a. Upper internal glowing neon halo ring (z = +0.104..+0.122m)
        lathe(
            segments = 32,
            center = center,
            rings = listOf(
                CabRing(0.0365f, 0.1040f, 0f, -1f),
                CabRing(0.0475f, 0.1040f, 0f, -1f),
                CabRing(0.0492f, 0.1065f, 1f, 0f),
                CabRing(0.0492f, 0.1195f, 1f, 0f),
                CabRing(0.0472f, 0.1220f, 0f, 1f),
                CabRing(0.0372f, 0.1220f, 0f, 1f),
                CabRing(0.0352f, 0.1195f, -1f, 0f),
                CabRing(0.0352f, 0.1065f, -1f, 0f),
                CabRing(0.0365f, 0.1040f, 0f, -1f)
            )
        )

        // 8b. Inverted faceted diamond crystal prism core suspended inside the tower (z = +0.074..+0.124m)
        // Lower apex at z = +0.074m expanding sharply through 12-sided diamond pavilion facets to girdle at z = +0.110m,
        // topped by a brilliant crown plateau at z = +0.124m!
        lathe(
            segments = 12,
            center = center,
            rings = listOf(
                CabRing(0.0000f, 0.0740f, 0f, -1f),
                CabRing(0.0065f, 0.0765f, 0.72f, -0.69f),
                CabRing(0.0175f, 0.0855f, 0.78f, -0.63f),
                CabRing(0.0295f, 0.0975f, 0.75f, -0.66f),
                CabRing(0.0375f, 0.1070f, 0.92f, -0.39f),
                CabRing(0.0385f, 0.1110f, 1.00f, 0.00f),
                CabRing(0.0320f, 0.1180f, 0.68f, 0.73f),
                CabRing(0.0210f, 0.1235f, 0.35f, 0.94f),
                CabRing(0.0000f, 0.1240f, 0f, 1f)
            ),
            knurl = 0.06f
        )
    }

    // -------------------------------------------------------------------------
    // 9. Domed Translucent/Metallic PUSH Button Cap (Local Origin 0,0,0)
    // -------------------------------------------------------------------------

    fun buildCrystalPushCapMesh(engine: Engine): MeshData =
        buildCrystalPushCapRaw().upload(engine)

    internal fun buildCrystalPushCapRaw(): RawMesh = rawMesh {
        // High-precision CNC Japanese arcade PUSH cap around local origin (0,0,0):
        // x, y in [-0.0502, +0.0502], z in [0.000, +0.0245]
        val domeHeight = 0.0212f

        // 9a. CNC-knurled outer chrome ring with 36 razor-sharp faceted knurl flutes
        knurledRing(
            center = V3.ZERO,
            rInner = 0.0446f,
            rValley = 0.0482f,
            rPeak = 0.0502f,
            zBot = 0.0004f,
            zTop = 0.0086f,
            flutes = 36,
            chamfer = 0.0009f
        )

        // 9b. Multi-stepped chamfered watch-bezel collar & domed crystal face with 2 crisp recessed radial V-groove rings
        val rings = buildList {
            // Solid rear mounting floor
            add(CabRing(0.0000f, 0.0000f, 0f, -1f))
            add(CabRing(0.0468f, 0.0000f, 0f, -1f))
            add(CabRing(0.0474f, 0.0010f, 1f, 0f))
            add(CabRing(0.0474f, 0.0082f, 1f, 0f))

            // Stepped chamfered chrome bezel collar rising cleanly above the knurled outer ring
            add(CabRing(0.0464f, 0.0096f, 0.68f, 0.73f))
            add(CabRing(0.0442f, 0.0102f, 0.20f, 0.98f))
            // Recessed bezel step groove (catches sharp dark/bright metallic highlight seam)
            add(CabRing(0.0434f, 0.0092f, -0.70f, 0.71f))
            add(CabRing(0.0422f, 0.0092f, 0f, 1f))
            add(CabRing(0.0414f, 0.0110f, 0.60f, 0.80f))
            add(CabRing(0.0396f, 0.0118f, 0.32f, 0.95f))

            // Outer dome zone (r: 0.0396 -> 0.0342)
            fun addDomeArc(rStart: Float, rEnd: Float, steps: Int) {
                val rRef = 0.0415f
                val zBase = 0.0098f
                val dz = domeHeight - zBase
                for (i in 1..steps) {
                    val t = i.toFloat() / steps
                    val r = rStart + (rEnd - rStart) * t
                    val u = (r / rRef).coerceIn(0f, 0.995f)
                    val z = zBase + dz * sqrt((1f - u * u).coerceAtLeast(0.001f))
                    val slope = (dz * u) / (rRef * sqrt((1f - u * u).coerceAtLeast(0.01f)))
                    val nl = sqrt(slope * slope + 1f)
                    add(CabRing(r, z, slope / nl, 1f / nl))
                }
            }

            addDomeArc(0.0396f, 0.0346f, 3)

            // Crisp recessed radial ring #1 (V-groove at r ~ 0.0332)
            add(CabRing(0.0340f, 0.0148f, -0.75f, 0.66f))
            add(CabRing(0.0332f, 0.0145f, 0f, 1f))
            add(CabRing(0.0324f, 0.0156f, 0.72f, 0.69f))

            // Mid dome zone (r: 0.0324 -> 0.0246)
            addDomeArc(0.0324f, 0.0246f, 4)

            // Crisp recessed radial ring #2 (V-groove at r ~ 0.0232)
            add(CabRing(0.0240f, 0.0178f, -0.75f, 0.66f))
            add(CabRing(0.0232f, 0.0175f, 0f, 1f))
            add(CabRing(0.0224f, 0.0186f, 0.72f, 0.69f))

            // Inner dome zone rising into central jewel setting (r: 0.0224 -> 0.0160 -> 0)
            addDomeArc(0.0224f, 0.0155f, 3)
            add(CabRing(0.0150f, 0.0204f, 0.25f, 0.97f))
            add(CabRing(0.0000f, domeHeight, 0f, 1f))
        }
        lathe(segments = 48, center = V3.ZERO, rings = rings)

        // 9c. 12 precision CNC radial index lug ticks between bezel collar and outer recessed ring
        for (i in 0 until 12) {
            val ang = (i * 30.0) * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0352f, s * 0.0352f), 0.0014f, 0.85f),
                    CabCut(V2(c * 0.0402f, s * 0.0402f), 0.0018f, 1.00f),
                    CabCut(V2(c * 0.0444f, s * 0.0444f), 0.0014f, 0.72f)
                ),
                low = 0.0094f,
                high = 0.0144f,
                bevel = 0.42f
            )
        }

        // 9d. Stepped octagonal jewel bezel cup + faceted 8-point central star/diamond prism boss on dome apex
        boss(V3.ZERO, 0.0172f, 0.0188f, 0.0216f, sides = 8, bevel = 0.30f)

        // 8-pointed sharp star prism crown radiating across r = 0.0164m and peaking at z = +0.0245m
        val apex = V3(0f, 0f, 0.0245f)
        val starVerts = Array(16) { i ->
            val a = (i * PI / 8.0)
            val isTip = i % 2 == 0
            val isMajor = (i / 2) % 2 == 0
            val r = when {
                !isTip -> 0.0074f
                isMajor -> 0.0164f
                else -> 0.0132f
            }
            val z = if (isTip) 0.0214f else 0.0224f
            V3(cos(a).toFloat() * r, sin(a).toFloat() * r, z)
        }
        val starBase = Array(16) { i ->
            V3(starVerts[i].x, starVerts[i].y, 0.0196f)
        }
        for (i in 0 until 16) {
            val j = (i + 1) % 16
            val uVal = i / 16f
            // Faceted jewel crown triangle pointing strictly outward (+Z)
            facetTri(starVerts[i], starVerts[j], apex, uVal, 0.5f)
            // Crisp vertical jewel girdle wall sealing cleanly into the octagonal bezel
            facetQuad(starBase[i], starBase[j], starVerts[j], starVerts[i], uVal, 0f, (i + 1) / 16f, 1f)
        }
        // Seal bottom of star crown prism for watertight 2-manifold geometry
        val starBaseCenter = V3(0f, 0f, 0.0196f)
        for (i in 0 until 16) {
            val j = (i + 1) % 16
            facetTri(starBase[j], starBase[i], starBaseCenter, 0.5f, 0.5f)
        }
    }

    // -------------------------------------------------------------------------
    // 9b. Machine #2 PUSH Cap: Valkyrie Double Hexagonal Tactical Barrier Lock +
    //     Recessed Triangular Core Crystal Dome (r <= 0.0500m, z in [0, +0.0250m])
    // -------------------------------------------------------------------------

    fun buildEvaPushCapMesh(engine: Engine): MeshData =
        buildEvaPushCapRaw().upload(engine)

    internal fun buildEvaPushCapRaw(): RawMesh = rawMesh {
        // 36-flute CNC knurled outer watch bezel + stepped collar + recessed tactical medallion stage
        pushCapKnurledBase(recessR = 0.0325f, recessZ = 0.0142f, outerRimZ = 0.0148f)

        // 3 crisp 120-degree tactical lock index wedges on outer watch collar
        for (i in 0 until 3) {
            val ang = (90.0 + i * 120.0) * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0355f, s * 0.0355f), 0.0028f, 0.90f),
                    CabCut(V2(c * 0.0428f, s * 0.0428f), 0.0034f, 1.00f)
                ),
                low = 0.0102f,
                high = 0.0168f,
                bevel = 0.42f
            )
        }

        // Outer Hexagonal Tactical Barrier Lock Bezel (flat-top at 30 deg, r = 0.0338m)
        val outerHexPath = List(7) { i ->
            val a = ((i % 6) * 60.0 + 30.0) * PI / 180.0
            CabCut(V2(cos(a).toFloat() * 0.0338f, sin(a).toFloat() * 0.0338f), width = 0.0028f)
        }
        sweep(outerHexPath, low = 0.0136f, high = 0.0196f, bevel = 0.44f, closed = true)

        // 6 heavy tactical corner lock clamps anchoring the outer barrier hex into the bezel collar
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0320f, s * 0.0320f), 0.0026f, 1.00f),
                    CabCut(V2(c * 0.0398f, s * 0.0398f), 0.0022f, 0.85f)
                ),
                low = 0.0124f,
                high = 0.0192f,
                bevel = 0.42f
            )
        }

        // Inner Rotated Hexagonal Barrier Resonance Ring (0 deg orientation, r = 0.0252m)
        val innerHexPath = List(7) { i ->
            val a = ((i % 6) * 60.0) * PI / 180.0
            CabCut(V2(cos(a).toFloat() * 0.0252f, sin(a).toFloat() * 0.0252f), width = 0.0023f)
        }
        sweep(innerHexPath, low = 0.0140f, high = 0.0208f, bevel = 0.44f, closed = true)

        // 6 radial cyber-lock bridge struts connecting outer & inner barrier hex rings
        for (i in 0 until 6) {
            val a = (i * 60.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0242f, s * 0.0242f), 0.0018f, 1.0f),
                    CabCut(V2(c * 0.0315f, s * 0.0315f), 0.0022f, 0.90f)
                ),
                low = 0.0142f,
                high = 0.0198f,
                bevel = 0.40f
            )
        }

        // Inverted Equilateral Triangular Tactical Frame (pointing -Y)
        val triR = 0.0196f
        val triVerts2D = List(3) { i ->
            val a = (-90.0 + i * 120.0) * PI / 180.0
            V2(cos(a).toFloat() * triR, sin(a).toFloat() * triR)
        }
        val triFramePath = listOf(
            CabCut(triVerts2D[0], 0.0024f),
            CabCut(triVerts2D[1], 0.0024f),
            CabCut(triVerts2D[2], 0.0024f),
            CabCut(triVerts2D[0], 0.0024f)
        )
        sweep(triFramePath, low = 0.0142f, high = 0.0214f, bevel = 0.44f, closed = true)

        // Recessed Triangular Core Crystal Dome rising cleanly inside the triangular frame to z = +0.0248m
        val coreR = 0.0138f
        val coreSteps = 6
        val coreRings = List(coreSteps) { k ->
            val t = k.toFloat() / (coreSteps - 1) // 0 = base triangle, 1 = apex tip
            val r = coreR * (1f - t * 0.88f)
            val z = 0.0168f + 0.0076f * sin(t * PI.toFloat() * 0.5f)
            Array(3) { i ->
                val a = (-90.0 + i * 120.0) * PI / 180.0
                V3(cos(a).toFloat() * r, sin(a).toFloat() * r, z)
            }
        }
        val coreBase = Array(3) { i ->
            val a = (-90.0 + i * 120.0) * PI / 180.0
            V3(cos(a).toFloat() * coreR, sin(a).toFloat() * coreR, 0.0142f)
        }
        val coreApex = V3(0f, 0f, 0.0248f)
        for (i in 0 until 3) {
            val j = (i + 1) % 3
            // Crisp vertical plinth sealing into recessed well
            facetQuad(coreBase[i], coreBase[j], coreRings[0][j], coreRings[0][i])
            // Stepped domed triangular crystal tiers
            for (k in 0 until coreSteps - 1) {
                facetQuad(coreRings[k][i], coreRings[k][j], coreRings[k + 1][j], coreRings[k + 1][i])
            }
            // Final faceted triangular crystal crown peak
            facetTri(coreRings.last()[i], coreRings.last()[j], coreApex, 0.5f, 0.5f)
        }
        // Seal bottom of core crystal plinth for watertight 2-manifold geometry
        facetTri(coreBase[2], coreBase[1], coreBase[0], 0.5f, 0.5f)
    }

    // -------------------------------------------------------------------------
    // 9c. Machine #3 PUSH Cap: Golden Knight Sculpted Wolf-Fang Crest &
    //     Crossed Sacred Blade Crossguard Boss (r <= 0.0500m, z in [0, +0.0250m])
    // -------------------------------------------------------------------------

    fun buildGaroPushCapMesh(engine: Engine): MeshData =
        buildGaroPushCapRaw().upload(engine)

    internal fun buildGaroPushCapRaw(): RawMesh = rawMesh {
        // 36-flute CNC knurled outer watch bezel + royal domed medallion collar
        pushCapKnurledBase(recessR = 0.0320f, recessZ = 0.0156f, outerRimZ = 0.0152f)

        // 8 forged armored royal shield-rivet lugs around the perimeter watch bezel
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            boss(V3(c * 0.0392f, s * 0.0392f, 0f), 0.0028f, 0.0112f, 0.0168f, sides = 6, bevel = 0.32f)
        }

        // Crossed Twin-Edged Sacred Knight Blades at +/-45 deg spanning r = 0.0345m
        for (deg in floatArrayOf(45f, -45f)) {
            val rad = deg * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val px = -dy
            val py = dx
            val halfLen = 0.0342f
            val waistLen = 0.0260f
            val halfW = 0.0046f
            val zBack = 0.0150f
            val zEdge = 0.0186f
            val zRidge = 0.0226f

            fun pt(along: Float, across: Float, z: Float) =
                V3(dx * along + px * across, dy * along + py * across, z)

            val tipP = pt(halfLen, 0f, zEdge)
            val tipN = pt(-halfLen, 0f, zEdge)
            val pL = pt(waistLen, halfW, zEdge)
            val pR = pt(waistLen, -halfW, zEdge)
            val pF = pt(waistLen, 0f, zRidge)
            val pB = pt(waistLen, 0f, zBack)
            val nL = pt(-waistLen, halfW, zEdge)
            val nR = pt(-waistLen, -halfW, zEdge)
            val nF = pt(-waistLen, 0f, zRidge)
            val nB = pt(-waistLen, 0f, zBack)

            // Main diamond-section blade shaft (strictly outward CCW)
            facetQuad(nR, pR, pF, nF)
            facetQuad(nF, pF, pL, nL)
            facetQuad(nL, pL, pB, nB)
            facetQuad(nB, pB, pR, nR)
            // Positive tip diamond point
            facetTri(pR, tipP, pF)
            facetTri(pF, tipP, pL)
            facetTri(pL, tipP, pB)
            facetTri(pB, tipP, pR)
            // Negative tip diamond point
            facetTri(nF, tipN, nR)
            facetTri(nL, tipN, nF)
            facetTri(nB, tipN, nL)
            facetTri(nR, tipN, nB)
        }

        // Sculpted Golden Wolf-Fang Crest: twin aggressive upper wolf-ear fangs & lower jaw fangs
        for (sign in listOf(-1f, 1f)) {
            val upperWolfFang = listOf(
                V2(sign * 0.006f, 0.004f),
                V2(sign * 0.014f, 0.022f),
                V2(sign * 0.028f, 0.031f),
                V2(sign * 0.029f, 0.014f),
                V2(sign * 0.018f, 0.002f)
            )
            extrudeBeveledPoly(upperWolfFang, zBack = 0.0152f, zFront = 0.0228f, bevelXY = 0.0014f, bevelZ = 0.0022f)

            // Raised golden ridge crest along upper wolf fang
            sweep(
                listOf(
                    CabCut(V2(sign * 0.010f, 0.008f), 0.0022f, 1.00f),
                    CabCut(V2(sign * 0.020f, 0.020f), 0.0020f, 0.96f),
                    CabCut(V2(sign * 0.026f, 0.028f), 0.0010f, 0.72f)
                ),
                low = 0.0200f,
                high = 0.0238f,
                bevel = 0.44f
            )

            // Lower inward-curving wolf jaw fang
            sweep(
                listOf(
                    CabCut(V2(sign * 0.026f, -0.008f), 0.0038f, 1.00f),
                    CabCut(V2(sign * 0.021f, -0.022f), 0.0032f, 0.92f),
                    CabCut(V2(sign * 0.008f, -0.030f), 0.0020f, 0.76f)
                ),
                low = 0.0156f,
                high = 0.0226f,
                bevel = 0.44f
            )
        }

        // Winged Horizontal Sacred Crossguard Boss framing the central jewel
        val crossguard = listOf(
            V2(-0.0265f, 0.002f),
            V2(-0.0160f, -0.0075f),
            V2(0.0000f, -0.0105f),
            V2(0.0160f, -0.0075f),
            V2(0.0265f, 0.002f),
            V2(0.0175f, 0.0085f),
            V2(0.0000f, 0.0110f),
            V2(-0.0175f, 0.0085f)
        )
        extrudeBeveledPoly(crossguard, zBack = 0.0160f, zFront = 0.0228f, bevelXY = 0.0016f, bevelZ = 0.0020f)

        // Central Royal Knight Octagonal Bezel + Crowned Diamond Boss peaking cleanly at z = +0.0248m
        boss(V3.ZERO, 0.0112f, 0.0190f, 0.0234f, sides = 8, bevel = 0.30f)
        diamondGem(0f, 0f, 0.0222f, rx = 0.0072f, ry = 0.0086f, depthFront = 0.0026f, depthBack = 0.0016f, uBase = 0.5f)
    }

    // -------------------------------------------------------------------------
    // 9d. Machine #4 PUSH Cap: Ocean Pearl 9-Flute Scallop Shell Medallion
    //     Cupping a Lustrous Domed Central Pearl (r <= 0.0500m, z in [0, +0.0250m])
    // -------------------------------------------------------------------------

    fun buildOceanPushCapMesh(engine: Engine): MeshData =
        buildOceanPushCapRaw().upload(engine)

    internal fun buildOceanPushCapRaw(): RawMesh = rawMesh {
        // 36-flute CNC knurled outer watch bezel + soft wave-chamfered medallion well
        pushCapKnurledBase(recessR = 0.0348f, recessZ = 0.0138f, outerRimZ = 0.0150f)

        // 12 delicate coastal bead-pearl studs encircling the outer bezel rim
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            boss(
                V3(cos(a).toFloat() * 0.0394f, sin(a).toFloat() * 0.0394f, 0f),
                0.0022f,
                0.0118f,
                0.0166f,
                sides = 12,
                bevel = 0.38f
            )
        }

        // Sculpted 9-Flute Scallop Pearl Shell Medallion fanning smoothly from umbo (0, -0.018) across r <= 0.035m
        val umboY = -0.0180f
        val fluteCols = 37
        val fluteRows = 8
        val shellFront = Array(fluteRows) { Array(fluteCols) { V3.ZERO } }
        val shellBack = Array(fluteRows) { Array(fluteCols) { V3.ZERO } }
        val startDeg = 166f
        val endDeg = 14f
        val ribCount = 9f

        for (c in 0 until fluteCols) {
            val u = c.toFloat() / (fluteCols - 1)
            val angRad = (startDeg + (endDeg - startDeg) * u) * PI / 180.0
            val dx = cos(angRad).toFloat()
            val dy = sin(angRad).toFloat()
            val fluteWave = 0.5f + 0.5f * cos(u * ribCount * 2.0 * PI).toFloat()
            // Keep shell fan cleanly circularly inscribed inside r <= 0.0355m around origin (0, 0)
            val archEnv = 0.80f + 0.20f * sin(u * PI.toFloat())
            val rOuter = (0.0455f * archEnv) + 0.0022f * fluteWave
            val rInner = 0.0062f

            for (r in 0 until fluteRows) {
                val v = r.toFloat() / (fluteRows - 1)
                val rad = rInner + (rOuter - rInner) * v
                var px = dx * rad
                var py = umboY + dy * rad
                // Softly clamp outer shell silhouette within r <= 0.0348m of cap center
                val distFromOrigin = sqrt(px * px + py * py)
                if (distFromOrigin > 0.0348f) {
                    val scale = 0.0348f / distFromOrigin
                    px *= scale
                    py *= scale
                }
                val ribRelief = 0.0036f * fluteWave * smoothstep(0.12f, 0.82f, v)
                val cupDome = 0.0026f * sin(v * PI.toFloat()).coerceAtLeast(0f)
                val zf = (0.0152f + cupDome + ribRelief).coerceIn(0.0150f, 0.0218f)
                val zb = (0.0132f + 0.0005f * (1f - v)).coerceAtMost(zf - 0.0018f)
                shellFront[r][c] = V3(px, py, zf)
                shellBack[r][c] = V3(px, py, zb)
            }
        }
        sculptedShell(shellFront, shellBack, smoothFront = true)

        // Sculpted lower scallop umbo hinge pedestal with twin graceful shell ears (y in [-0.032, -0.014])
        val umboPoly = listOf(
            V2(-0.0195f, -0.0175f),
            V2(-0.0165f, -0.0275f),
            V2(-0.0075f, -0.0305f),
            V2(0.0000f, -0.0325f),
            V2(0.0075f, -0.0305f),
            V2(0.0165f, -0.0275f),
            V2(0.0195f, -0.0175f),
            V2(0.0110f, -0.0140f),
            V2(-0.0110f, -0.0140f)
        )
        extrudeBeveledPoly(umboPoly, zBack = 0.0136f, zFront = 0.0198f, bevelXY = 0.0015f, bevelZ = 0.0018f)

        // Lustrous Domed Central Pearl (r = 0.0146m, centered at (0, -0.002)) peaking smoothly at z = +0.0248m
        val pearlCy = -0.0020f
        val pearlR = 0.0146f
        val pearlZBase = 0.0166f
        val pearlZPeak = 0.0248f
        val pearlDz = pearlZPeak - pearlZBase
        val pearlRings = buildList {
            add(CabRing(0.0000f, 0.0144f, 0f, -1f))
            add(CabRing(pearlR * 0.96f, 0.0144f, 0f, -1f))
            add(CabRing(pearlR, pearlZBase, 1f, 0f))
            val steps = 12
            for (i in 1 until steps) {
                val phi = PI * 0.5 * i / steps
                val r = pearlR * cos(phi).toFloat()
                val z = pearlZBase + pearlDz * sin(phi).toFloat()
                val nr = cos(phi).toFloat() / pearlR
                val nz = sin(phi).toFloat() / pearlDz
                val nl = sqrt(nr * nr + nz * nz)
                add(CabRing(r, z, nr / nl, nz / nl))
            }
            add(CabRing(0.0000f, pearlZPeak, 0f, 1f))
        }
        lathe(segments = 32, center = V3(0f, pearlCy, 0f), rings = pearlRings)

        // 6 delicate sea-crown cradle prongs clasping the base of the central pearl
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0136f, pearlCy + s * 0.0136f), 0.0016f, 1.00f),
                    CabCut(V2(c * 0.0184f, pearlCy + s * 0.0184f), 0.0020f, 0.82f)
                ),
                low = 0.0158f,
                high = 0.0212f,
                bevel = 0.42f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 9e. Machine #5 PUSH Cap: Cyber-Valkyrie 3-Blade Delta Turbine Ring +
    //     Sharp Triangular Resonance Prism (r <= 0.0500m, z in [0, +0.0250m])
    // -------------------------------------------------------------------------

    fun buildCyberPushCapMesh(engine: Engine): MeshData =
        buildCyberPushCapRaw().upload(engine)

    internal fun buildCyberPushCapRaw(): RawMesh = rawMesh {
        // 36-flute CNC knurled outer watch bezel + recessed high-tech turbine chamber
        pushCapKnurledBase(recessR = 0.0345f, recessZ = 0.0138f, outerRimZ = 0.0152f)

        // Crisp concentric turbine stator ring (r = 0.0332m) framing the 3 delta rotor blades
        arc(V2(0f, 0f), radius = 0.0332f, width = 0.0022f, low = 0.0136f, high = 0.0196f, fromDeg = 0f, toDeg = 360f, segments = 48)

        // 3 Futuristic Swept Cyber-Delta Turbine Blades + Outer Intake Cowls at 120-degree intervals
        for (i in 0 until 3) {
            val baseAng = (90.0 + i * 120.0) * PI / 180.0
            fun polar(r: Float, degOff: Double): V2 {
                val a = baseAng + degOff * PI / 180.0
                return V2(cos(a).toFloat() * r, sin(a).toFloat() * r)
            }

            // Swept aerodynamic delta-wing turbine blade arcing from central hub out to stator ring
            val bladePoly = listOf(
                polar(0.0145f, -12.0),
                polar(0.0235f, 6.0),
                polar(0.0338f, 34.0),
                polar(0.0322f, 52.0),
                polar(0.0225f, 32.0),
                polar(0.0150f, 14.0)
            )
            extrudeBeveledPoly(bladePoly, zBack = 0.0138f, zFront = 0.0216f, bevelXY = 0.0014f, bevelZ = 0.0022f)

            // Razor-sharp leading-edge turbine spine catching high-velocity specular streaks
            sweep(
                listOf(
                    CabCut(polar(0.0152f, -4.0), 0.0020f, 1.00f),
                    CabCut(polar(0.0245f, 15.0), 0.0024f, 1.00f),
                    CabCut(polar(0.0328f, 39.0), 0.0014f, 0.78f)
                ),
                low = 0.0188f,
                high = 0.0230f,
                bevel = 0.45f
            )

            // Secondary inner micro-stator vane tucked in the wake of each delta blade
            sweep(
                listOf(
                    CabCut(polar(0.0195f, 64.0), 0.0015f, 0.85f),
                    CabCut(polar(0.0308f, 84.0), 0.0018f, 1.00f)
                ),
                low = 0.0142f,
                high = 0.0196f,
                bevel = 0.42f
            )

            // Outer sculpted aero intake cowl lug spanning across the outer watch collar
            val cowlPoly = listOf(
                polar(0.0345f, -11.0),
                polar(0.0432f, -7.0),
                polar(0.0432f, 7.0),
                polar(0.0345f, 11.0)
            )
            extrudeBeveledPoly(cowlPoly, zBack = 0.0108f, zFront = 0.0176f, bevelXY = 0.0012f, bevelZ = 0.0018f)
        }

        // Raised Triangular Delta Prism Cradle Ring (pointing +Y like a supersonic cyber arrowhead)
        val cradleR = 0.0185f
        val cVerts = List(3) { i ->
            val a = (90.0 + i * 120.0) * PI / 180.0
            V2(cos(a).toFloat() * cradleR, sin(a).toFloat() * cradleR)
        }
        sweep(
            listOf(CabCut(cVerts[0], 0.0022f), CabCut(cVerts[1], 0.0022f), CabCut(cVerts[2], 0.0022f), CabCut(cVerts[0], 0.0022f)),
            low = 0.0148f,
            high = 0.0212f,
            bevel = 0.44f,
            closed = true
        )

        // Sharp 3-Faceted Triangular Resonance Prism peaking cleanly at z = +0.0248m
        val pR = 0.0148f
        val pTop = Array(3) { i ->
            val a = (90.0 + i * 120.0) * PI / 180.0
            V3(cos(a).toFloat() * pR, sin(a).toFloat() * pR, 0.0198f)
        }
        val pBot = Array(3) { i -> pTop[i].copy(z = 0.0148f) }
        val pApex = V3(0f, 0f, 0.0248f)
        for (i in 0 until 3) {
            val j = (i + 1) % 3
            facetTri(pTop[i], pTop[j], pApex, 0.5f, 0.5f)
            facetQuad(pBot[i], pBot[j], pTop[j], pTop[i])
        }
        // Seal bottom of resonance prism for watertight 2-manifold geometry
        facetTri(pBot[2], pBot[1], pBot[0], 0.5f, 0.5f)
    }

    // -------------------------------------------------------------------------
    // 9f. Machine #6 PUSH Cap: Hanemono Vintage Art-Deco Radial Gear Ring
    //     Framing a Bold Beveled 3D "V" Brass Crest (r <= 0.0500m, z in [0, +0.0250m])
    // -------------------------------------------------------------------------

    fun buildHanemonoPushCapMesh(engine: Engine): MeshData =
        buildHanemonoPushCapRaw().upload(engine)

    internal fun buildHanemonoPushCapRaw(): RawMesh = rawMesh {
        // 36-flute CNC knurled outer watch bezel + stepped Art-Deco vintage brass medallion stage
        pushCapKnurledBase(recessR = 0.0355f, recessZ = 0.0146f, outerRimZ = 0.0154f)

        // Vintage Art-Deco 18-Tooth Precision Brass Radial Gear Ring (rInner = 0.0258m, rRoot = 0.0306m, rTip = 0.0358m)
        spurGearRing(
            cx = 0f,
            cy = 0f,
            zLow = 0.0140f,
            zHigh = 0.0204f,
            rInner = 0.0258f,
            rRoot = 0.0306f,
            rTip = 0.0358f,
            teeth = 18,
            bevel = 0.00055f
        )

        // Inner Art-Deco concentric watch-dial stepped bezel ring (r = 0.0238m)
        arc(V2(0f, 0f), radius = 0.0238f, width = 0.0018f, low = 0.0144f, high = 0.0196f, fromDeg = 0f, toDeg = 360f, segments = 48)

        // 6 Art-Deco stepped radial sunburst spokes uniting the gear ring to the outer collar
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0352f, s * 0.0352f), 0.0022f, 1.00f),
                    CabCut(V2(c * 0.0424f, s * 0.0424f), 0.0026f, 0.88f)
                ),
                low = 0.0110f,
                high = 0.0172f,
                bevel = 0.42f
            )
        }

        // Flanking Art-Deco stepped diamond brass rivets inside the dial at (+/-0.0185, -0.004)
        for (sign in listOf(-1f, 1f)) {
            diamondGem(
                cx = sign * 0.0185f,
                cy = -0.0040f,
                cz = 0.0172f,
                rx = 0.0032f,
                ry = 0.0044f,
                depthFront = 0.0022f,
                depthBack = 0.0016f,
                uBase = 0.5f
            )
        }

        // Bold Beveled 3D Vintage Art-Deco "V" Brass Crest peaking cleanly at z = +0.0248m!
        sculptedArtDecoV(
            cx = 0f,
            cy = 0.0005f,
            halfW = 0.0188f,
            halfH = 0.0178f,
            stroke = 0.0056f,
            zLow = 0.0146f,
            zMid = 0.0226f,
            zHigh = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9g. Machine #7 PUSH Cap: Haou / Hokuto Seven-Star Constellation Ring &
    //     Forged Twin Crossed Battle-Gauntlet Star Crest (r <= 0.0500m, z in [0, +0.0248m])
    // -------------------------------------------------------------------------

    fun buildHaouPushCapMesh(engine: Engine): MeshData =
        buildHaouPushCapRaw().upload(engine)

    internal fun buildHaouPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + armored recessed medallion stage
        // matching Golden Knight & Hanemono PUSH cap bounds identically.
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0144f, outerRimZ = 0.0154f)

        // 7-Star Constellation Ring around the outer watch collar (7 faceted diamond stars + 7 shock lugs)
        for (i in 0 until 7) {
            val starAng = (90.0 + i * (360.0 / 7.0)) * PI / 180.0
            val sc = cos(starAng).toFloat()
            val ss = sin(starAng).toFloat()
            boss(V3(sc * 0.0394f, ss * 0.0394f, 0f), 0.0036f, 0.0114f, 0.0158f, sides = 6, bevel = 0.30f)
            diamondGem(
                cx = sc * 0.0394f,
                cy = ss * 0.0394f,
                cz = 0.0154f,
                rx = 0.0029f,
                ry = 0.0035f,
                depthFront = 0.0026f,
                depthBack = 0.0018f,
                uBase = i / 6f
            )

            // Heavy chamfered shock-lug bracket anchored between adjacent collar stars
            val lugAng = (90.0 + (i + 0.5) * (360.0 / 7.0)) * PI / 180.0
            val lc = cos(lugAng).toFloat()
            val ls = sin(lugAng).toFloat()
            sweep(
                listOf(
                    CabCut(V2(lc * 0.0338f, ls * 0.0338f), 0.0026f, 1.00f),
                    CabCut(V2(lc * 0.0424f, ls * 0.0424f), 0.0030f, 0.88f)
                ),
                low = 0.0110f,
                high = 0.0176f,
                bevel = 0.42f
            )
        }

        // Heavy octagonal battle-armor bezel ring framing the deep-relief medallion core
        val armorRing = List(9) { i ->
            val a = ((i % 8) * 45.0 + 22.5) * PI / 180.0
            CabCut(V2(cos(a).toFloat() * 0.0322f, sin(a).toFloat() * 0.0322f), width = 0.0027f)
        }
        sweep(armorRing, low = 0.0138f, high = 0.0204f, bevel = 0.44f, closed = true)

        // Subtle inner machined shock-ring collar uniting the constellation ring
        arc(
            V2(0f, 0f),
            radius = 0.0268f,
            width = 0.0016f,
            low = 0.0142f,
            high = 0.0190f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 42
        )

        // Twin forged horizontal shock-collar bars flanking the central gauntlet crest
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(-0.0235f, sign * 0.0168f), 0.0028f, 0.92f),
                    CabCut(V2(0.0000f, sign * 0.0182f), 0.0032f, 1.00f),
                    CabCut(V2(0.0235f, sign * 0.0168f), 0.0028f, 0.92f)
                ),
                low = 0.0146f,
                high = 0.0208f,
                bevel = 0.42f
            )
        }

        // Forged Twin Crossed Battle-Gauntlet Bars (+/-42 deg) with diamond armor cross-section
        for (deg in floatArrayOf(42f, -42f)) {
            val rad = deg * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val px = -dy
            val py = dx
            val halfLen = 0.0298f
            val waistLen = 0.0222f
            val halfW = 0.0044f
            val zBack = 0.0148f
            val zEdge = 0.0186f
            val zRidge = 0.0226f

            fun pt(along: Float, across: Float, z: Float) =
                V3(dx * along + px * across, dy * along + py * across, z)

            val tipP = pt(halfLen, 0f, zEdge)
            val tipN = pt(-halfLen, 0f, zEdge)
            val pL = pt(waistLen, halfW, zEdge)
            val pR = pt(waistLen, -halfW, zEdge)
            val pF = pt(waistLen, 0f, zRidge)
            val pB = pt(waistLen, 0f, zBack)
            val nL = pt(-waistLen, halfW, zEdge)
            val nR = pt(-waistLen, -halfW, zEdge)
            val nF = pt(-waistLen, 0f, zRidge)
            val nB = pt(-waistLen, 0f, zBack)

            facetQuad(nR, pR, pF, nF)
            facetQuad(nF, pF, pL, nL)
            facetQuad(nL, pL, pB, nB)
            facetQuad(nB, pB, pR, nR)
            facetTri(pR, tipP, pF)
            facetTri(pF, tipP, pL)
            facetTri(pL, tipP, pB)
            facetTri(pB, tipP, pR)
            facetTri(nF, tipN, nR)
            facetTri(nL, tipN, nF)
            facetTri(nB, tipN, nL)
            facetTri(nR, tipN, nB)

            // Armored knuckle-guard cuffs mounted toward both ends of each crossed gauntlet bar
            for (endSign in listOf(-1f, 1f)) {
                boss(
                    V3(dx * endSign * 0.0185f, dy * endSign * 0.0185f, 0f),
                    0.0038f,
                    0.0160f,
                    0.0220f,
                    sides = 6,
                    bevel = 0.30f
                )
            }
        }

        // Deep-relief forged inner hexagonal battle shield housing the central star crest
        val centerHex = List(6) { i ->
            val a = (i * 60.0 + 30.0) * PI / 180.0
            V2(cos(a).toFloat() * 0.0158f, sin(a).toFloat() * 0.0158f)
        }
        extrudeBeveledPoly(centerHex, zBack = 0.0148f, zFront = 0.0214f, bevelXY = 0.0014f, bevelZ = 0.0018f)

        // Diagonal secondary 4-ray iron star crown seated behind the major diamond star
        val diagStar = List(8) { i ->
            val a = (i * 45.0 + 45.0) * PI / 180.0
            val r = if (i % 2 == 0) 0.0142f else 0.0056f
            V2(cos(a).toFloat() * r, sin(a).toFloat() * r)
        }
        extrudeBeveledPoly(diagStar, zBack = 0.0196f, zFront = 0.0234f, bevelXY = 0.0008f, bevelZ = 0.0012f)

        // Central heroic Big Dipper / Fist Star Crown peaking identically at z = +0.0248m
        boss(V3.ZERO, 0.0098f, 0.0198f, 0.0228f, sides = 8, bevel = 0.28f)
        diamondGem(
            cx = 0f,
            cy = 0f,
            cz = 0.0214f,
            rx = 0.0086f,
            ry = 0.0102f,
            depthFront = 0.0034f,
            depthBack = 0.0018f,
            uBase = 0.5f
        )

        // Sweeping inner 7-star Big Dipper arc relief floating along the recessed chamber rim
        val innerStarPts = arrayOf(
            V2(0.0185f, 0.0105f),
            V2(0.0215f, -0.0010f),
            V2(0.0145f, -0.0115f),
            V2(0.0010f, -0.0138f),
            V2(-0.0125f, -0.0110f),
            V2(-0.0205f, -0.0030f),
            V2(-0.0205f, 0.0090f)
        )
        for ((idx, pt) in innerStarPts.withIndex()) {
            diamondGem(
                cx = pt.x,
                cy = pt.y,
                cz = 0.0208f,
                rx = 0.0022f,
                ry = 0.0026f,
                depthFront = 0.0020f,
                depthBack = 0.0016f,
                uBase = idx / 6f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 9h. Machine #8 PUSH Cap: Phantom Heist Combination Safe-Dial &
    //     Trigger-Crosshair CNC PUSH Cap (r <= 0.0500m, z in [0, +0.0248m])
    // -------------------------------------------------------------------------

    fun buildLupinPushCapMesh(engine: Engine): MeshData =
        buildLupinPushCapRaw().upload(engine)

    internal fun buildLupinPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled luxury vault bezel ring + recessed combination dial well
        // matching Haou & Golden Knight PUSH cap exact outer envelope identically.
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0140f, outerRimZ = 0.0154f)

        // Outer stepped combination vault dial track bezel rail (r = 0.0338m)
        arc(
            V2(0f, 0f),
            radius = 0.0338f,
            width = 0.0019f,
            low = 0.0138f,
            high = 0.0190f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // Recessed 12-tooth combination safe-dial ratchet ring nestled inside the dial track
        spurGearRing(
            cx = 0f,
            cy = 0f,
            zLow = 0.0138f,
            zHigh = 0.0194f,
            rInner = 0.0218f,
            rRoot = 0.0248f,
            rTip = 0.0276f,
            teeth = 12,
            bevel = 0.00055f
        )

        // Inner machined crosshair calibration bezel ring (r = 0.0184m)
        arc(
            V2(0f, 0f),
            radius = 0.0184f,
            width = 0.0016f,
            low = 0.0140f,
            high = 0.0194f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 12 raised combination index lugs around the recessed dial track + 12 outer vault collar lugs
        for (i in 0 until 12) {
            val ang = (90.0 - i * 30.0) * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            val isCardinal = i % 3 == 0

            // Raised radial combination index lug seated in the recessed dial track (r = 0.0278..0.0346m)
            sweep(
                listOf(
                    CabCut(V2(c * 0.0278f, s * 0.0278f), if (isCardinal) 0.0024f else 0.0015f, 0.96f),
                    CabCut(V2(c * 0.0314f, s * 0.0314f), if (isCardinal) 0.0028f else 0.0018f, 1.00f),
                    CabCut(V2(c * 0.0346f, s * 0.0346f), if (isCardinal) 0.0022f else 0.0014f, 0.88f)
                ),
                low = 0.0140f,
                high = if (isCardinal) 0.0212f else 0.0198f,
                bevel = 0.42f
            )

            // Outer Swiss-vault collar index boss (octagonal bolts at 12/3/6/9, sleek pins at others)
            boss(
                V3(c * 0.0396f, s * 0.0396f, 0f),
                r = if (isCardinal) 0.0033f else 0.0021f,
                low = 0.0112f,
                high = if (isCardinal) 0.0174f else 0.0162f,
                sides = if (isCardinal) 8 else 12,
                bevel = 0.30f
            )
        }

        // Bold 4-arm sculpted diamond-section heist crosshair reticle blades at 0/90/180/270 deg
        for (deg in floatArrayOf(0f, 90f, 180f, 270f)) {
            val rad = deg * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val px = -dy
            val py = dx

            fun pt(along: Float, across: Float, z: Float) =
                V3(dx * along + px * across, dy * along + py * across, z)

            val rStart = 0.0092f
            val rShoulder = 0.0260f
            val rTip = 0.0318f
            val hwBase = 0.0030f
            val hwMid = 0.0024f
            val zBack = 0.0144f
            val zEdge = 0.0186f
            val zRidge = 0.0222f

            val aL = pt(rStart, hwBase, zEdge)
            val aR = pt(rStart, -hwBase, zEdge)
            val aF = pt(rStart, 0f, zRidge)
            val aB = pt(rStart, 0f, zBack)

            val bL = pt(rShoulder, hwMid, zEdge)
            val bR = pt(rShoulder, -hwMid, zEdge)
            val bF = pt(rShoulder, 0f, zRidge - 0.0005f)
            val bB = pt(rShoulder, 0f, zBack)

            val tip = pt(rTip, 0f, zEdge)

            // Main diamond-section reticle shaft (strictly outward CCW)
            facetQuad(aR, bR, bF, aF)
            facetQuad(aF, bF, bL, aL)
            facetQuad(aL, bL, bB, aB)
            facetQuad(aB, bB, bR, aR)
            // Tapered crosshair spear tip
            facetTri(bR, tip, bF)
            facetTri(bF, tip, bL)
            facetTri(bL, tip, bB)
            facetTri(bB, tip, bR)
            // Seal inner root face inside central diamond bezel (outward -along normal, matching shaft edges)
            facetTri(aR, aF, aB)
            facetTri(aF, aL, aB)

            // Crisp rangefinder cross-tick notch seated at r = 0.0218m on each crosshair arm
            sweep(
                listOf(
                    CabCut(V2(dx * 0.0218f - px * 0.0044f, dy * 0.0218f - py * 0.0044f), 0.0012f, 0.92f),
                    CabCut(V2(dx * 0.0218f + px * 0.0044f, dy * 0.0218f + py * 0.0044f), 0.0012f, 0.92f)
                ),
                low = 0.0170f,
                high = 0.0214f,
                bevel = 0.42f
            )
        }

        // Sculpted Curved Heist Trigger Lever & Lower Trigger-Guard Crest sweeping across the center dial
        // Trigger lever curved blade sweeping from top-right hinge down into lower-right trigger hook
        val triggerLeverPoly = listOf(
            V2(0.0052f, 0.0135f),
            V2(0.0012f, 0.0020f),
            V2(0.0022f, -0.0095f),
            V2(0.0092f, -0.0185f),
            V2(0.0056f, -0.0208f),
            V2(-0.0032f, -0.0128f),
            V2(-0.0056f, -0.0015f),
            V2(-0.0028f, 0.0115f)
        )
        extrudeBeveledPoly(triggerLeverPoly, zBack = 0.0148f, zFront = 0.0226f, bevelXY = 0.0010f, bevelZ = 0.0016f)

        // Crisp dorsal trigger spine rib sweeping along the curved heist trigger lever
        sweep(
            listOf(
                CabCut(V2(0.0014f, 0.0108f), 0.0016f, 0.94f),
                CabCut(V2(-0.0020f, -0.0005f), 0.0019f, 1.00f),
                CabCut(V2(-0.0002f, -0.0112f), 0.0018f, 0.96f),
                CabCut(V2(0.0066f, -0.0188f), 0.0012f, 0.80f)
            ),
            low = 0.0200f,
            high = 0.0238f,
            bevel = 0.45f
        )

        // Lower sculpted pistol trigger-guard arch framing the curved trigger hook (y in [-0.024, -0.006])
        sweep(
            listOf(
                CabCut(V2(-0.0155f, -0.0075f), 0.0020f, 0.90f),
                CabCut(V2(-0.0125f, -0.0185f), 0.0022f, 0.98f),
                CabCut(V2(0.0000f, -0.0235f), 0.0024f, 1.00f),
                CabCut(V2(0.0125f, -0.0185f), 0.0022f, 0.98f),
                CabCut(V2(0.0155f, -0.0075f), 0.0020f, 0.90f)
            ),
            low = 0.0146f,
            high = 0.0216f,
            bevel = 0.44f
        )

        // Central Emerald-Cut Diamond Vault Setting + 4 Corner Prongs peaking identically at z = +0.0248m
        val socketPoly = listOf(
            V2(-0.0070f, -0.0122f),
            V2(0.0070f, -0.0122f),
            V2(0.0106f, -0.0086f),
            V2(0.0106f, 0.0086f),
            V2(0.0070f, 0.0122f),
            V2(-0.0070f, 0.0122f),
            V2(-0.0106f, 0.0086f),
            V2(-0.0106f, -0.0086f)
        )
        extrudeBeveledPoly(socketPoly, zBack = 0.0168f, zFront = 0.0222f, bevelXY = 0.0010f, bevelZ = 0.0014f)

        // 4 diagonal emerald-cut claw prongs gripping the central diamond
        for (sx in listOf(-1f, 1f)) {
            for (sy in listOf(-1f, 1f)) {
                boss(
                    V3(sx * 0.0084f, sy * 0.0098f, 0f),
                    r = 0.0019f,
                    low = 0.0198f,
                    high = 0.0236f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // True step-cut faceted Emerald-Cut Central Diamond peaking cleanly at z = +0.0248m!
        emeraldCutDiamond(
            cx = 0f,
            cy = 0f,
            rx = 0.0090f,
            ry = 0.0108f,
            cornerCut = 0.0030f,
            zBase = 0.0202f,
            zGirdle = 0.0214f,
            zStep1 = 0.0226f,
            zStep2 = 0.0238f,
            zTable = 0.0245f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9i. Machine #9 PUSH Cap: Sengoku Samurai Tsuba (刀鍔) Lattice Disk,
    //     Raised Kabuto Crescent Horns & Central Katana Crest Boss
    //     (r ~ 0.0498m, z in [0, +0.0248m] — exact parity with Phantom/Haou/Knight)
    // -------------------------------------------------------------------------

    fun buildSengokuPushCapMesh(engine: Engine): MeshData =
        buildSengokuPushCapRaw().upload(engine)

    internal fun buildSengokuPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed samurai tsuba medallion stage
        // matching Phantom, Haou & Golden Knight PUSH caps identically.
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 8 forged kabuto armor rivets encircling the watch bezel collar + 4 cardinal armor clamp lugs
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 2 == 0
            boss(
                V3(c * 0.0396f, s * 0.0396f, 0f),
                r = if (isCardinal) 0.0033f else 0.0024f,
                low = 0.0112f,
                high = if (isCardinal) 0.0174f else 0.0164f,
                sides = if (isCardinal) 6 else 12,
                bevel = 0.30f
            )
            if (isCardinal) {
                sweep(
                    listOf(
                        CabCut(V2(c * 0.0332f, s * 0.0332f), 0.0026f, 1.00f),
                        CabCut(V2(c * 0.0424f, s * 0.0424f), 0.0030f, 0.88f)
                    ),
                    low = 0.0112f,
                    high = 0.0178f,
                    bevel = 0.42f
                )
            }
        }

        // Sculpted 4-Lobed Mokko-gata (木瓜形) Samurai Tsuba Outer Rim Ring inside the recessed stage
        val tsubaSegs = 48
        val tsubaRimPath = List(tsubaSegs + 1) { i ->
            val step = if (i == tsubaSegs) 0 else i
            val ang = (2.0 * PI * step / tsubaSegs)
            val lobeR = 0.0316f - 0.0026f * cos(4.0 * ang).toFloat()
            CabCut(
                V2(cos(ang).toFloat() * lobeR, sin(ang).toFloat() * lobeR),
                width = 0.0024f,
                height = 1.0f
            )
        }
        sweep(tsubaRimPath, low = 0.0142f, high = 0.0204f, bevel = 0.44f, closed = true)

        // Inner circular Seppa-dai (切羽台) mounting collar ring framing the central katana boss
        arc(
            center = V2(0f, 0f),
            radius = 0.0176f,
            width = 0.0018f,
            low = 0.0144f,
            high = 0.0198f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 8 Sukashi (透かし) Openwork Samurai Tsuba Radial Lattice Spokes uniting seppa-dai to outer rim
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val rOut = if (i % 2 == 0) 0.0290f else 0.0338f
            sweep(
                listOf(
                    CabCut(V2(c * 0.0170f, s * 0.0170f), if (i % 2 == 0) 0.0022f else 0.0018f, 0.96f),
                    CabCut(V2(c * rOut, s * rOut), if (i % 2 == 0) 0.0024f else 0.0020f, 1.00f)
                ),
                low = 0.0144f,
                high = 0.0194f,
                bevel = 0.42f
            )
        }

        // Twin curved Hitsu-ana (櫃孔 — kogai/kozuka side aperture framing rings) flanking left & right of tsuba
        for (sign in listOf(-1f, 1f)) {
            val hitsuSegs = 20
            val hitsuPath = List(hitsuSegs + 1) { i ->
                val step = if (i == hitsuSegs) 0 else i
                val ang = 2.0 * PI * step / hitsuSegs
                val px = sign * (0.0232f + 0.0038f * cos(ang).toFloat() - 0.0016f * sin(ang).toFloat() * sin(ang).toFloat())
                val py = 0.0094f * sin(ang).toFloat()
                CabCut(V2(px, py), width = 0.0014f, height = 1.0f)
            }
            sweep(hitsuPath, low = 0.0146f, high = 0.0198f, bevel = 0.42f, closed = true)
        }

        // Twin Crossed Miniature Sculpted Katana Blades (+/-36 deg) with diamond armor cross-section & mini tsuba bars
        for (deg in floatArrayOf(36f, -36f)) {
            val rad = deg * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val px = -dy
            val py = dx
            val halfLen = 0.0282f
            val waistLen = 0.0210f
            val halfW = 0.0036f
            val zBack = 0.0154f
            val zEdge = 0.0190f
            val zRidge = 0.0226f

            fun pt(along: Float, across: Float, z: Float) =
                V3(dx * along + px * across, dy * along + py * across, z)

            val tipP = pt(halfLen, 0f, zEdge)
            val tipN = pt(-halfLen, 0f, zEdge)
            val pL = pt(waistLen, halfW, zEdge)
            val pR = pt(waistLen, -halfW, zEdge)
            val pF = pt(waistLen, 0f, zRidge)
            val pB = pt(waistLen, 0f, zBack)
            val nL = pt(-waistLen, halfW, zEdge)
            val nR = pt(-waistLen, -halfW, zEdge)
            val nF = pt(-waistLen, 0f, zRidge)
            val nB = pt(-waistLen, 0f, zBack)

            facetQuad(nR, pR, pF, nF)
            facetQuad(nF, pF, pL, nL)
            facetQuad(nL, pL, pB, nB)
            facetQuad(nB, pB, pR, nR)
            facetTri(pR, tipP, pF)
            facetTri(pF, tipP, pL)
            facetTri(pL, tipP, pB)
            facetTri(pB, tipP, pR)
            facetTri(nF, tipN, nR)
            facetTri(nL, tipN, nF)
            facetTri(nB, tipN, nL)
            facetTri(nR, tipN, nB)

            // Miniature perpendicular tsuba handguard bar on lower hilt end of each crossed katana
            val guardAlong = -0.0165f
            val gCenter = V2(dx * guardAlong, dy * guardAlong)
            sweep(
                listOf(
                    CabCut(gCenter - V2(px, py) * 0.0056f, 0.0014f, 0.90f),
                    CabCut(gCenter + V2(px, py) * 0.0056f, 0.0014f, 0.90f)
                ),
                low = 0.0168f,
                high = 0.0224f,
                bevel = 0.42f
            )
        }

        // Raised Samurai Kabuto Crescent Horns (三日月前立て) cradling the central Katana Crest Boss
        kabutoCrescentHorn(
            cx = 0f,
            cy = 0.0060f,
            rx = 0.0268f,
            ry = 0.0215f,
            halfSpanDeg = 132f,
            wBelly = 0.0044f,
            zBack = 0.0176f,
            zEdge = 0.0208f,
            zRidge = 0.0238f,
            steps = 24
        )

        // Central Bold Katana & Kamon Sun-Crest Boss peaking identically at z = +0.0248m!
        kamonSunMedallion(
            cx = 0f,
            cy = 0.0005f,
            outerR = 0.0126f,
            rayOuterR = 0.0132f,
            jewelR = 0.0074f,
            zBase = 0.0182f,
            zRingTop = 0.0228f,
            zRayTop = 0.0236f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9j. Machine #10 PUSH Cap: Stellar Angel Gothic Cathedral Rose-Window
    //     Filigree Disk (8 Arched Tracery Petals), Twin Curved Celestial
    //     Wing-Brackets & Raised Faceted Star-Halo Crystal Crest Boss
    //     (r ~ 0.0498m, z in [0, +0.0248m] — exact parity with Knight/Phantom/Sengoku)
    // -------------------------------------------------------------------------

    fun buildStellarAngelPushCapMesh(engine: Engine): MeshData =
        buildStellarAngelPushCapRaw().upload(engine)

    internal fun buildStellarAngelPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed cathedral rose-window stage
        // matching Knight, Hanemono, Phantom & Sengoku PUSH caps identically.
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 12 precision celestial star-rivets encircling the outer watch collar + 4 cardinal filigree clasps
        for (i in 0 until 12) {
            val a = (90.0 - i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 3 == 0
            boss(
                V3(c * 0.0396f, s * 0.0396f, 0f),
                r = if (isCardinal) 0.0031f else 0.0020f,
                low = 0.0112f,
                high = if (isCardinal) 0.0174f else 0.0162f,
                sides = if (isCardinal) 8 else 12,
                bevel = 0.30f
            )
            if (isCardinal) {
                sweep(
                    listOf(
                        CabCut(V2(c * 0.0326f, s * 0.0326f), 0.0024f, 1.00f),
                        CabCut(V2(c * 0.0422f, s * 0.0422f), 0.0026f, 0.88f)
                    ),
                    low = 0.0114f,
                    high = 0.0178f,
                    bevel = 0.42f
                )
            }
        }

        // Outer Gothic Cathedral Rose-Window Stone-Tracery Perimeter Ring (r = 0.0334m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0334f,
            width = 0.0019f,
            low = 0.0142f,
            high = 0.0200f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // Inner Gothic Rose-Window Halo Collar Ring (r = 0.0166m) framing the central Star-Halo Crest
        arc(
            center = V2(0f, 0f),
            radius = 0.0166f,
            width = 0.0016f,
            low = 0.0146f,
            high = 0.0206f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 8 Arched Gothic Cathedral Rose-Window Tracery Petals + Radial Mullions + Trefoil Oculi
        for (i in 0 until 8) {
            val centerAng = (i * 45.0) * PI / 180.0
            val spokeAng = (i * 45.0 + 22.5) * PI / 180.0
            val cs = cos(spokeAng).toFloat()
            val ss = sin(spokeAng).toFloat()

            // Pointed Gothic ogive tracery petal arch sweeping cleanly from inner halo to r = 0.0326m
            gothicRoseArchPetal(
                cx = 0f,
                cy = 0f,
                angleCenterRad = centerAng.toFloat(),
                halfSpanRad = (21.5 * PI / 180.0).toFloat(),
                rInner = 0.0164f,
                rPeak = 0.0326f,
                barWidth = 0.00145f,
                zLow = 0.0144f,
                zHigh = 0.0204f
            )

            // Radial cathedral mullion rib separating adjacent arched rose-window bays
            sweep(
                listOf(
                    CabCut(V2(cs * 0.0162f, ss * 0.0162f), 0.0014f, 0.96f),
                    CabCut(V2(cs * 0.0330f, ss * 0.0330f), 0.0016f, 1.00f)
                ),
                low = 0.0144f,
                high = 0.0198f,
                bevel = 0.42f
            )

            // Recessed Gothic quatrefoil oculus boss seated gracefully inside each arched tracery petal
            val ocX = cos(centerAng).toFloat() * 0.0248f
            val ocY = sin(centerAng).toFloat() * 0.0248f
            boss(
                V3(ocX, ocY, 0f),
                r = 0.0024f,
                low = 0.0146f,
                high = 0.0196f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // Twin Curved Celestial Wing-Brackets sweeping symmetrically left & right inside the Rose-Window Disk
        for (sign in listOf(-1f, 1f)) {
            // Curved celestial pinion crescent bracket cradling the central Star-Halo Crest
            val bracketSteps = 10
            val bracketPath = List(bracketSteps + 1) { s ->
                val u = s.toFloat() / bracketSteps
                val ang = (-64.0 + 132.0 * u) * PI / 180.0
                val rad = 0.0196f + 0.0026f * sin(u * PI.toFloat())
                val px = sign * (cos(ang).toFloat() * rad)
                val py = sin(ang).toFloat() * rad * 1.04f
                val w = 0.0015f + 0.0012f * sin(u * PI.toFloat())
                CabCut(V2(px, py), w, 0.78f + 0.22f * sin(u * PI.toFloat()))
            }
            sweep(bracketPath, low = 0.0164f, high = 0.0224f, bevel = 0.45f)

            // 3 Layered Feathered Celestial Wing-Bracket Plumes fanning upward & outward inside r <= 0.0334m
            // Upper soaring wing-bracket plume
            seraphFeatherBlade(
                root = V2(sign * 0.0148f, 0.0075f),
                tip = V2(sign * 0.0280f, 0.0178f),
                archSign = sign,
                archAmt = 0.0024f,
                maxHalfW = 0.0031f,
                zBack = 0.0168f,
                zEdge = 0.0200f,
                zRidge = 0.0228f,
                steps = 8
            )
            // Mid hero wing-bracket plume
            seraphFeatherBlade(
                root = V2(sign * 0.0158f, 0.0005f),
                tip = V2(sign * 0.0324f, 0.0052f),
                archSign = sign,
                archAmt = 0.0020f,
                maxHalfW = 0.0030f,
                zBack = 0.0166f,
                zEdge = 0.0198f,
                zRidge = 0.0226f,
                steps = 8
            )
            // Lower graceful wing-bracket plume
            seraphFeatherBlade(
                root = V2(sign * 0.0150f, -0.0068f),
                tip = V2(sign * 0.0294f, -0.0108f),
                archSign = -sign,
                archAmt = 0.0018f,
                maxHalfW = 0.0027f,
                zBack = 0.0164f,
                zEdge = 0.0194f,
                zRidge = 0.0220f,
                steps = 8
            )
        }

        // Raised Central Star-Halo Bezel Collar + 8 Cathedral Claw Prongs + Faceted 8-Point Star Crystal Boss
        arc(
            center = V2(0f, 0f),
            radius = 0.0132f,
            width = 0.0013f,
            low = 0.0182f,
            high = 0.0224f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )
        for (i in 0 until 8) {
            val ang = (i * 45.0 + 22.5) * PI / 180.0
            boss(
                V3(cos(ang).toFloat() * 0.0124f, sin(ang).toFloat() * 0.0124f, 0f),
                r = 0.0015f,
                low = 0.0192f,
                high = 0.0230f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // Blazing Central Faceted 8-Point Star-Halo Crystal Crest Boss peaking identically at z = +0.0248m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0134f,
            rDiagonal = 0.0106f,
            rValley = 0.0058f,
            zBase = 0.0190f,
            zGirdle = 0.0210f,
            zCrown1 = 0.0226f,
            zCrown2 = 0.0238f,
            zTable = 0.0245f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9k. Machine #11 PUSH Cap: P 雷神・サンダーボルト GOD
    //     Shared 36-flute CNC knurled base + High-Voltage Tesla Coil toroidal
    //     discharge ring + 8 radial capacitor fins + pierced Triple-Tomoe
    //     lightning medallion boss in the center!
    //     (x/y in [-0.04981, +0.04981], z in [0.0, +0.0248m] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildRaijinPushCapMesh(engine: Engine): MeshData =
        buildRaijinPushCapRaw().upload(engine)

    internal fun buildRaijinPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed high-voltage medallion chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 8 High-Voltage Collar Insulator Studs & Radial Clamp Lugs on the watch bezel collar
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 2 == 0
            boss(
                V3(c * 0.0396f, s * 0.0396f, 0f),
                r = if (isCardinal) 0.0032f else 0.0024f,
                low = 0.0112f,
                high = if (isCardinal) 0.0174f else 0.0164f,
                sides = if (isCardinal) 8 else 12,
                bevel = 0.30f
            )
            sweep(
                listOf(
                    CabCut(V2(c * 0.0332f, s * 0.0332f), if (isCardinal) 0.0024f else 0.0018f, 1.00f),
                    CabCut(V2(c * 0.0422f, s * 0.0422f), if (isCardinal) 0.0028f else 0.0021f, 0.88f)
                ),
                low = 0.0114f,
                high = if (isCardinal) 0.0176f else 0.0166f,
                bevel = 0.42f
            )
        }

        // High-Voltage Tesla Coil Toroidal Discharge Ring (smooth 48 x 16 turned specular toroid)
        torusRing(
            center = V3.ZERO,
            majorR = 0.0296f,
            minorR = 0.0033f,
            zCenter = 0.0188f,
            radialSegs = 48,
            tubeSegs = 16
        )
        // Secondary lower induction coil seating ring nested beneath the Tesla toroid
        arc(
            center = V2(0f, 0f),
            radius = 0.0296f,
            width = 0.0019f,
            low = 0.0142f,
            high = 0.0168f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // 16 precision spark-gap discharge nubs ringing the top crest of the Tesla discharge toroid
        for (i in 0 until 16) {
            val a = (i * 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            boss(
                V3(c * 0.0296f, s * 0.0296f, 0f),
                r = if (i % 2 == 0) 0.00155f else 0.00115f,
                low = 0.0208f,
                high = if (i % 2 == 0) 0.0230f else 0.0224f,
                sides = 8,
                bevel = 0.32f
            )
        }

        // 8 Radial High-Voltage Capacitor Fins (radiating cleanly through the Tesla toroid to inner medallion)
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val px = -s
            val py = c

            // Primary sculpted capacitor fin spine blade (r = 0.0156..0.0346)
            sweep(
                listOf(
                    CabCut(V2(c * 0.0156f, s * 0.0156f), 0.0020f, 0.94f),
                    CabCut(V2(c * 0.0230f, s * 0.0230f), 0.0026f, 1.00f),
                    CabCut(V2(c * 0.0344f, s * 0.0344f), 0.0022f, 0.88f)
                ),
                low = 0.0144f,
                high = 0.0218f,
                bevel = 0.44f
            )
            // Twin parallel capacitor heat-sink cooling plates flanking each radial fin
            for (side in listOf(-1f, 1f)) {
                val off = side * 0.0028f
                sweep(
                    listOf(
                        CabCut(V2(c * 0.0182f + px * off, s * 0.0182f + py * off), 0.00095f, 0.90f),
                        CabCut(V2(c * 0.0256f + px * off, s * 0.0256f + py * off), 0.00105f, 1.00f)
                    ),
                    low = 0.0150f,
                    high = 0.0226f,
                    bevel = 0.42f
                )
            }
            // Outer high-voltage electrode terminal nut anchoring each capacitor fin
            boss(
                V3(c * 0.0338f, s * 0.0338f, 0f),
                r = 0.0022f,
                low = 0.0154f,
                high = 0.0228f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // Pierced Triple-Tomoe (三つ巴) Lightning Medallion Boss in Center (peaking cleanly at z = +0.0248m!)
        // Outer pierced medallion halo collar framing the open swirling Tomoe bays
        arc(
            center = V2(0f, 0f),
            radius = 0.0162f,
            width = 0.0017f,
            low = 0.0152f,
            high = 0.0222f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // 3 Sculpted Swirling Mitsudomoe (三つ巴) Commas leaving genuinely pierced apertures around the core
        for (i in 0 until 3) {
            val baseDeg = 90.0 + i * 120.0
            val headAng = baseDeg * PI / 180.0
            val hx = cos(headAng).toFloat() * 0.0088f
            val hy = sin(headAng).toFloat() * 0.0088f
            // Bold domed Tomoe comma head
            boss(V3(hx, hy, 0f), r = 0.0034f, low = 0.0166f, high = 0.0236f, sides = 14, bevel = 0.34f)

            // Gracefully tapered swirling Tomoe crescent tail curving 92 deg clockwise around the medallion
            val tailSteps = 9
            val tailPath = List(tailSteps + 1) { k ->
                val t = k.toFloat() / tailSteps
                val ang = (baseDeg - 92.0 * t) * PI / 180.0
                val rad = 0.0088f + 0.0052f * sin(t * PI.toFloat() * 0.72f)
                val w = 0.0023f * (1f - 0.64f * t)
                val h = 1.00f - 0.24f * t * t
                CabCut(V2(cos(ang).toFloat() * rad, sin(ang).toFloat() * rad), w, h)
            }
            sweep(tailPath, low = 0.0162f, high = 0.0232f, bevel = 0.44f)

            // Miniature jagged lightning spoke uniting each Tomoe swirl cleanly to the pierced halo collar
            val spokeAng = (baseDeg - 48.0) * PI / 180.0
            val sc = cos(spokeAng).toFloat()
            val ss = sin(spokeAng).toFloat()
            val spx = -ss
            val spy = sc
            sweep(
                listOf(
                    CabCut(V2(sc * 0.0112f, ss * 0.0112f), 0.0012f, 0.96f),
                    CabCut(V2(sc * 0.0136f + spx * 0.0011f, ss * 0.0136f + spy * 0.0011f), 0.0012f, 1.00f),
                    CabCut(V2(sc * 0.0160f, ss * 0.0160f), 0.0012f, 0.92f)
                ),
                low = 0.0164f,
                high = 0.0222f,
                bevel = 0.42f
            )
        }

        // Central Faceted Lightning-Eye Medallion Boss peaking identically at z = +0.0248m!
        boss(V3.ZERO, r = 0.0062f, low = 0.0164f, high = 0.0224f, sides = 12, bevel = 0.30f)
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0066f,
            rDiagonal = 0.0054f,
            rValley = 0.0034f,
            zBase = 0.0196f,
            zGirdle = 0.0214f,
            zCrown1 = 0.0228f,
            zCrown2 = 0.0239f,
            zTable = 0.0245f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9l. Machine #12 Grand Anniversary PUSH Cap: e V-ZONE 龍凰・ミレニアム Ω
    //     Shared 36-flute CNC knurled base + Imperial Octagonal Jade-Crown bezel
    //     ring + 16 alternating sculpted Dragon Scales & Phoenix Feathers
    //     radiating around an embossed central Omega (Ω) Millennium Star Crest!
    //     (x/y in [-0.04981, +0.04981], z in [0.0, +0.0248m] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildDragonPhoenixPushCapMesh(engine: Engine): MeshData =
        buildDragonPhoenixPushCapRaw().upload(engine)

    internal fun buildDragonPhoenixPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed imperial medallion chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 8 Imperial Outer Collar Clasps & Octagonal Corner Studs anchoring the Jade-Crown bezel
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            boss(
                V3(c * 0.0398f, s * 0.0398f, 0f),
                r = 0.0028f,
                low = 0.0112f,
                high = 0.0172f,
                sides = 8,
                bevel = 0.30f
            )
            sweep(
                listOf(
                    CabCut(V2(c * 0.0324f, s * 0.0324f), 0.0022f, 1.00f),
                    CabCut(V2(c * 0.0422f, s * 0.0422f), 0.0025f, 0.88f)
                ),
                low = 0.0114f,
                high = 0.0176f,
                bevel = 0.42f
            )
        }

        // Imperial Octagonal Jade-Crown Bezel Ring (stepped 8-sided CNC watch bezel framing the emblem)
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0292f,
            rOuter = 0.0346f,
            zLow = 0.0142f,
            zHigh = 0.0218f,
            phaseDeg = 22.5f
        )
        // Upper stepped Imperial Crown Fillet Ridge riding cleanly atop the octagonal bezel
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0308f,
            rOuter = 0.0332f,
            zLow = 0.0206f,
            zHigh = 0.0228f,
            phaseDeg = 22.5f
        )
        // 8 Faceted Jade-Crown Corner Jewels perched at the 8 octagon corners
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val cx = cos(a).toFloat() * 0.0320f
            val cy = sin(a).toFloat() * 0.0320f
            boss(V3(cx, cy, 0f), r = 0.0020f, low = 0.0208f, high = 0.0234f, sides = 8, bevel = 0.32f)
        }

        // 16 Alternating Sculpted Dragon Scales (even i) & Phoenix Feathers (odd i) radiating from r=0.0156..0.0300
        for (i in 0 until 16) {
            val angDeg = i * 22.5
            val ang = angDeg * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            if (i % 2 == 0) {
                // Sculpted Armored Imperial Dragon Scale Shield (龍鱗)
                dragonScaleShield(
                    cx = c * 0.0226f,
                    cy = s * 0.0226f,
                    angleRad = ang.toFloat(),
                    halfL = 0.0068f,
                    halfW = 0.0033f,
                    zBack = 0.0148f,
                    zEdge = 0.0186f,
                    zRidge = 0.0224f
                )
            } else {
                // Sculpted Swept Phoenix Feather Plume (鳳凰羽)
                seraphFeatherBlade(
                    root = V2(c * 0.0154f, s * 0.0154f),
                    tip = V2(c * 0.0300f, s * 0.0300f),
                    archSign = 1f,
                    archAmt = 0.0017f,
                    maxHalfW = 0.0023f,
                    zBack = 0.0148f,
                    zEdge = 0.0188f,
                    zRidge = 0.0224f,
                    steps = 7
                )
            }
        }

        // Inner Pierced Imperial Halo Collar framing the central Omega (Ω) Millennium Star Crest
        arc(
            center = V2(0f, 0f),
            radius = 0.0160f,
            width = 0.0015f,
            low = 0.0152f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Raised central imperial medallion stage backing the embossed Omega crest
        boss(V3.ZERO, r = 0.0154f, low = 0.0142f, high = 0.0196f, sides = 32, bevel = 0.24f)

        // Bold Embossed Greek Omega (Ω) Millennium Crest (arch + twin flared horizontal serif feet)
        val omegaCy = 0.0014f
        val omegaR = 0.0098f
        val omegaSteps = 22
        val omegaStartDeg = -40.0
        val omegaEndDeg = 220.0
        val omegaArch = List(omegaSteps + 1) { k ->
            val t = k.toFloat() / omegaSteps
            val ang = (omegaStartDeg + (omegaEndDeg - omegaStartDeg) * t) * PI / 180.0
            val swell = 0.86f + 0.14f * sin(t * PI.toFloat())
            CabCut(
                V2(cos(ang).toFloat() * omegaR, omegaCy + sin(ang).toFloat() * omegaR),
                width = 0.0022f * swell,
                height = 0.92f + 0.08f * sin(t * PI.toFloat())
            )
        }
        sweep(omegaArch, low = 0.0190f, high = 0.0242f, bevel = 0.44f)

        // Twin flared horizontal Omega serif feet sweeping cleanly downward & outward
        // (split cleanly into diagonal stem + elbow stud + horizontal serif bar so sharp 63-deg
        //  Omega foot corners stay razor crisp with zero inner-miter pinch!)
        for (sign in listOf(-1f, 1f)) {
            val endAng = (if (sign > 0f) omegaStartDeg else omegaEndDeg) * PI / 180.0
            val footStart = V2(cos(endAng).toFloat() * omegaR, omegaCy + sin(endAng).toFloat() * omegaR)
            val footElbow = V2(sign * 0.0056f, -0.0086f)
            val footTip = V2(sign * 0.0124f, -0.0086f)
            sweep(
                listOf(
                    CabCut(footStart, 0.0019f, 0.96f),
                    CabCut(footElbow, 0.0020f, 1.00f)
                ),
                low = 0.0190f,
                high = 0.0241f,
                bevel = 0.44f
            )
            boss(V3(footElbow.x, footElbow.y, 0f), r = 0.0021f, low = 0.0190f, high = 0.0241f, sides = 8, bevel = 0.30f)
            sweep(
                listOf(
                    CabCut(footElbow, 0.0020f, 1.00f),
                    CabCut(footTip, 0.0021f, 0.96f)
                ),
                low = 0.0190f,
                high = 0.0241f,
                bevel = 0.44f
            )
            // Crisp beveled serif end-cap stud anchoring each Omega foot
            boss(V3(footTip.x, footTip.y, 0f), r = 0.0022f, low = 0.0192f, high = 0.0243f, sides = 8, bevel = 0.30f)
        }

        // Embossed Central Millennium 8-Point Star Crest Boss nestled inside the Omega peaking at exact z = +0.0248m!
        starSapphireBoss(
            cx = 0f,
            cy = omegaCy,
            rCardinal = 0.0068f,
            rDiagonal = 0.0052f,
            rValley = 0.0030f,
            zBase = 0.0190f,
            zGirdle = 0.0212f,
            zCrown1 = 0.0228f,
            zCrown2 = 0.0239f,
            zTable = 0.0245f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9l. Crimson Valkyrie PUSH Cap (e 紅蓮・ヴァルキリー 00):
    //     CNC-machined Hexagonal Platinum-Titanium Turbo-Reactor Housing with
    //     6 swept radial cooling fins, beveled outer turbo-shroud ring, and
    //     raised angular Crimson Valkyrie V-Emblem crest peaking at z = +0.0248m!
    //     (x/y in [-0.04981, +0.04981], z in [0.0, +0.0248m] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildCrimsonValkyriePushCapMesh(engine: Engine): MeshData =
        buildCrimsonValkyriePushCapRaw().upload(engine)

    internal fun buildCrimsonValkyriePushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed turbo-reactor chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Beveled circular outer platinum-titanium turbo-shroud retaining ring
        arc(
            center = V2(0f, 0f),
            radius = 0.0366f,
            width = 0.0019f,
            low = 0.0144f,
            high = 0.0194f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 6 Heavy Machined Perimeter Turbo-Intake Clamp Lugs & Hex Socket Bolts
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0322f, s * 0.0322f), 0.0024f, 1.00f),
                    CabCut(V2(c * 0.0418f, s * 0.0418f), 0.0027f, 0.88f)
                ),
                low = 0.0114f,
                high = 0.0180f,
                bevel = 0.42f
            )
            boss(
                V3(c * 0.0398f, s * 0.0398f, 0f),
                r = 0.0028f,
                low = 0.0114f,
                high = 0.0184f,
                sides = 6,
                bevel = 0.28f
            )
        }

        // Hexagonal Platinum-Titanium Turbo-Reactor Housing (2 stepped concentric 6-sided CNC rings!)
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0272f,
            rOuter = 0.0342f,
            zLow = 0.0142f,
            zHigh = 0.0218f,
            phaseDeg = 30f
        )
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0290f,
            rOuter = 0.0322f,
            zLow = 0.0206f,
            zHigh = 0.0230f,
            phaseDeg = 30f
        )
        // 6 Precision Hex-Corner Titanium Torx Locking Bosses
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            boss(
                V3(cos(a).toFloat() * 0.0306f, sin(a).toFloat() * 0.0306f, 0f),
                r = 0.0022f,
                low = 0.0208f,
                high = 0.0236f,
                sides = 6,
                bevel = 0.30f
            )
        }

        // 6 Sculpted Swept Radial Turbo-Reactor Cooling Fins + 6 Interleaved Micro Heat-Sink Vanes
        for (i in 0 until 6) {
            // Primary swept faceted radial cooling fin at 30, 90, 150, 210, 270, 330 deg
            val finAng = (i * 60.0 + 30.0) * PI / 180.0
            val cf = cos(finAng).toFloat()
            val sf = sin(finAng).toFloat()
            facetedCrystalPlume(
                root = V2(cf * 0.0158f, sf * 0.0158f),
                tip = V2(cf * 0.0290f, sf * 0.0290f),
                archSign = 1f,
                archAmt = 0.0018f,
                maxHalfW = 0.0030f,
                zBack = 0.0148f,
                zEdge = 0.0188f,
                zCrown = 0.0216f,
                zRidge = 0.0230f,
                steps = 7
            )

            // Secondary angled turbine heat-sink cooling louver blade at 0, 60, 120, 180, 240, 300 deg
            val vaneAng = (i * 60.0) * PI / 180.0
            val cv = cos(vaneAng).toFloat()
            val sv = sin(vaneAng).toFloat()
            val tvX = -sv
            val tvY = cv
            sweep(
                listOf(
                    CabCut(V2(cv * 0.0166f - tvX * 0.0008f, sv * 0.0166f - tvY * 0.0008f), 0.0014f, 0.92f),
                    CabCut(V2(cv * 0.0268f + tvX * 0.0014f, sv * 0.0268f + tvY * 0.0014f), 0.0017f, 1.00f)
                ),
                low = 0.0150f,
                high = 0.0214f,
                bevel = 0.44f
            )
            // Twin micro cooling fin ribs flanking each secondary louver
            for (side in listOf(-1f, 1f)) {
                val subAng = vaneAng + side * (11.5 * PI / 180.0)
                val cs = cos(subAng).toFloat()
                val ss = sin(subAng).toFloat()
                sweep(
                    listOf(
                        CabCut(V2(cs * 0.0176f, ss * 0.0176f), 0.0009f, 0.88f),
                        CabCut(V2(cs * 0.0264f, ss * 0.0264f), 0.0010f, 0.96f)
                    ),
                    low = 0.0150f,
                    high = 0.0204f,
                    bevel = 0.42f
                )
            }
        }

        // Inner Precision Reactor Containment Collar framing the Crimson Valkyrie V-Emblem
        arc(
            center = V2(0f, 0f),
            radius = 0.0166f,
            width = 0.0014f,
            low = 0.0150f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )
        // Stepped Hexagonal Central Reactor Core Stage
        boss(V3.ZERO, r = 0.0158f, low = 0.0142f, high = 0.0196f, sides = 6, bevel = 0.24f)

        // Raised Angular Crimson Valkyrie V-Emblem Crest in the center!
        // Sculpted angular chin shield lock anchoring the V-apex at (0, -0.0110)
        val vChinShield = listOf(
            V2(0.0000f, -0.0132f),
            V2(0.0052f, -0.0086f),
            V2(0.0038f, -0.0030f),
            V2(0.0000f, -0.0052f),
            V2(-0.0038f, -0.0030f),
            V2(-0.0052f, -0.0086f)
        )
        extrudeBeveledPoly(vChinShield, zBack = 0.0190f, zFront = 0.0240f, bevelXY = 0.0008f, bevelZ = 0.0012f)

        // Primary & Secondary Twin Swept Razor Valkyrie V-Wing Emblem Arms
        for (sign in listOf(-1f, 1f)) {
            // Primary sweeping Crimson Valkyrie V-Emblem blade
            facetedCrystalPlume(
                root = V2(sign * 0.0008f, -0.0112f),
                tip = V2(sign * 0.0142f, 0.0098f),
                archSign = -sign,
                archAmt = 0.0015f,
                maxHalfW = 0.0029f,
                zBack = 0.0190f,
                zEdge = 0.0218f,
                zCrown = 0.0236f,
                zRidge = 0.0246f,
                steps = 7
            )
            // Secondary upper inner high-speed V-chevron winglet
            facetedCrystalPlume(
                root = V2(sign * 0.0018f, -0.0046f),
                tip = V2(sign * 0.0094f, 0.0094f),
                archSign = -sign,
                archAmt = 0.0010f,
                maxHalfW = 0.0020f,
                zBack = 0.0192f,
                zEdge = 0.0216f,
                zCrown = 0.0232f,
                zRidge = 0.0242f,
                steps = 5
            )
            // Crisp upper V-brow visor fin
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0036f, 0.0056f), 0.0011f, 0.92f),
                    CabCut(V2(sign * 0.0116f, 0.0112f), 0.0012f, 1.00f)
                ),
                low = 0.0194f,
                high = 0.0238f,
                bevel = 0.44f
            )
        }

        // Central Faceted Crimson-Core Diamond Emblem Boss nestled in the V-Emblem peaking at EXACT z = +0.0248m!
        facetedDiamondLozengeGem(
            cx = 0f,
            cy = 0.0014f,
            rx = 0.0046f,
            ry = 0.0068f,
            zBase = 0.0192f,
            zBezelFoot = 0.0198f,
            zBezelTop = 0.0210f,
            zStepIn = 0.0216f,
            zGirdle = 0.0226f,
            zCrownMid = 0.0239f,
            zTable = 0.0248f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 9m. Royal Pharaoh PUSH Cap (P 羽根モノ・ロイヤルファラオ 16R):
    //     Shared 36-flute CNC knurled outer bezel, 3-tier Stepped Octagonal
    //     Pyramid Gold Temple Bezel Ring with 8 perimeter relief lotus studs,
    //     recessed sun-ray temple chamber, and a raised sculpted Royal Scarab
    //     Medallion & Eye-of-Horus Crest peaking crisply at z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildRoyalPharaohPushCapMesh(engine: Engine): MeshData =
        buildRoyalPharaohPushCapRaw().upload(engine)

    internal fun buildRoyalPharaohPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed temple chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Stepped Octagonal Stepped-Pyramid Gold Temple Bezel Ring (3 concentric ziggurat steps)
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0306f,
            rOuter = 0.0362f,
            zLow = 0.0142f,
            zHigh = 0.0196f,
            phaseDeg = 22.5f
        )
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0284f,
            rOuter = 0.0338f,
            zLow = 0.0186f,
            zHigh = 0.0216f,
            phaseDeg = 22.5f
        )
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0268f,
            rOuter = 0.0312f,
            zLow = 0.0206f,
            zHigh = 0.0228f,
            phaseDeg = 22.5f
        )

        // 8 Perimeter Relief Egyptian Lotus Studs anchoring the octagonal temple corners
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val tx = -s
            val ty = c

            // Stepped outer collar clasp lug bridging the knurled bezel to the temple plinth
            sweep(
                listOf(
                    CabCut(V2(c * 0.0330f, s * 0.0330f), 0.0022f, 1.00f),
                    CabCut(V2(c * 0.0418f, s * 0.0418f), 0.0025f, 0.88f)
                ),
                low = 0.0114f,
                high = 0.0180f,
                bevel = 0.42f
            )
            // Central pointed Egyptian lotus relief petal
            dragonScaleShield(
                cx = c * 0.0366f,
                cy = s * 0.0366f,
                angleRad = a.toFloat(),
                halfL = 0.0046f,
                halfW = 0.0022f,
                zBack = 0.0150f,
                zEdge = 0.0198f,
                zRidge = 0.0234f
            )
            // Twin fanned flanking lotus petals
            for (side in listOf(-1f, 1f)) {
                dragonScaleShield(
                    cx = c * 0.0352f + tx * (side * 0.0020f),
                    cy = s * 0.0352f + ty * (side * 0.0020f),
                    angleRad = (a + side * 0.48).toFloat(),
                    halfL = 0.0036f,
                    halfW = 0.0017f,
                    zBack = 0.0152f,
                    zEdge = 0.0194f,
                    zRidge = 0.0226f
                )
            }
            // Faceted lotus-calyx jewel seated cleanly at each octagonal cornice corner
            diamondGem(
                cx = c * 0.0318f,
                cy = s * 0.0318f,
                cz = 0.0220f,
                rx = 0.0020f,
                ry = 0.0020f,
                depthFront = 0.0016f,
                depthBack = 0.0014f,
                uBase = 0.5f
            )
        }

        // Recessed Temple Chamber: 8 radial golden floor sun-ray buttress ribs + inner octagonal sanctuary collar
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0156f, s * 0.0156f), 0.0012f, 0.92f),
                    CabCut(V2(c * 0.0266f, s * 0.0266f), 0.0014f, 1.00f)
                ),
                low = 0.0144f,
                high = 0.0182f,
                bevel = 0.42f
            )
        }
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0168f,
            rOuter = 0.0194f,
            zLow = 0.0144f,
            zHigh = 0.0194f,
            phaseDeg = 22.5f
        )
        // Raised central Royal Medallion Stage backing the Scarab & Eye-of-Horus Crest
        boss(V3.ZERO, r = 0.0162f, low = 0.0142f, high = 0.0184f, sides = 16, bevel = 0.24f)

        // Twin Outstretched 3-Tier Art-Deco Royal Scarab Falcon Wings fanning across the temple chamber
        for (sign in listOf(-1f, 1f)) {
            artDecoFeatherBlade(
                root = V2(sign * 0.0070f, 0.0015f),
                tip = V2(sign * 0.0236f, 0.0055f),
                archSign = sign,
                archAmt = 0.0012f,
                rootHalfW = 0.0020f,
                tipHalfW = 0.0024f,
                zBack = 0.0156f,
                zEdge = 0.0190f,
                zCrown = 0.0212f,
                zRidge = 0.0226f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0075f, -0.0028f),
                tip = V2(sign * 0.0226f, -0.0024f),
                archSign = sign,
                archAmt = 0.0009f,
                rootHalfW = 0.0019f,
                tipHalfW = 0.0022f,
                zBack = 0.0156f,
                zEdge = 0.0188f,
                zCrown = 0.0208f,
                zRidge = 0.0222f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0068f, -0.0070f),
                tip = V2(sign * 0.0194f, -0.0098f),
                archSign = -sign,
                archAmt = 0.0008f,
                rootHalfW = 0.0017f,
                tipHalfW = 0.0020f,
                zBack = 0.0156f,
                zEdge = 0.0184f,
                zCrown = 0.0204f,
                zRidge = 0.0216f,
                steps = 5
            )

            // Articulated Scarab Forelegs sweeping wide to frame the Eye-of-Horus Crest cleanly
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0068f, 0.0030f), 0.00105f, 0.94f),
                    CabCut(V2(sign * 0.0124f, 0.0064f), 0.00105f, 1.00f),
                    CabCut(V2(sign * 0.0144f, 0.0118f), 0.00100f, 0.98f),
                    CabCut(V2(sign * 0.0124f, 0.0168f), 0.00090f, 0.90f)
                ),
                low = 0.0176f,
                high = 0.0222f,
                bevel = 0.42f
            )
            // Articulated Scarab Hindlegs curving gracefully below the carapace
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0062f, -0.0104f), 0.00105f, 0.94f),
                    CabCut(V2(sign * 0.0090f, -0.0144f), 0.00105f, 1.00f),
                    CabCut(V2(sign * 0.0074f, -0.0178f), 0.00100f, 0.94f),
                    CabCut(V2(sign * 0.0034f, -0.0194f), 0.00090f, 0.88f)
                ),
                low = 0.0176f,
                high = 0.0222f,
                bevel = 0.42f
            )
        }

        // Sculpted Royal Scarab Beetle Body (Domed Elytra Carapace + Dorsal Seam + Pronotum Thorax + Head)
        ovalDome(
            cx = 0f,
            cy = -0.0064f,
            rx = 0.0076f,
            ry = 0.0086f,
            zBack = 0.0176f,
            zShoulder = 0.0196f,
            zPeak = 0.0238f,
            segments = 16,
            domeSteps = 4
        )
        // Raised beveled dorsal elytra wing-seam ridge dividing the twin scarab wing cases
        sweep(
            listOf(
                CabCut(V2(0f, -0.0144f), 0.0008f, 0.90f),
                CabCut(V2(0f, -0.0014f), 0.0009f, 1.00f)
            ),
            low = 0.0210f,
            high = 0.0243f,
            bevel = 0.44f
        )
        // Sculpted Scarab Pronotum / Thorax Shield Plate + Central Royal Thorax Glint Jewel
        val scarabThorax = listOf(
            V2(-0.0080f, -0.0012f),
            V2(-0.0044f, -0.0022f),
            V2(0.0044f, -0.0022f),
            V2(0.0080f, -0.0012f),
            V2(0.0072f, 0.0026f),
            V2(0.0038f, 0.0046f),
            V2(-0.0038f, 0.0046f),
            V2(-0.0072f, 0.0026f)
        )
        extrudeBeveledPoly(scarabThorax, zBack = 0.0178f, zFront = 0.0235f, bevelXY = 0.0008f, bevelZ = 0.0012f)
        diamondGem(
            cx = 0f,
            cy = 0.0012f,
            cz = 0.0226f,
            rx = 0.0028f,
            ry = 0.0018f,
            depthFront = 0.0018f,
            depthBack = 0.0012f,
            uBase = 0.5f
        )
        // Serrated Scarab Head / Clypeus Crown
        val scarabHead = listOf(
            V2(-0.0040f, 0.0036f),
            V2(0.0040f, 0.0036f),
            V2(0.0034f, 0.0062f),
            V2(0.0000f, 0.0070f),
            V2(-0.0034f, 0.0062f)
        )
        extrudeBeveledPoly(scarabHead, zBack = 0.0180f, zFront = 0.0226f, bevelXY = 0.0005f, bevelZ = 0.0009f)

        // Raised Eye-of-Horus (Wedjat) Crest nestled above the Scarab peaking crisply at EXACT z = +0.02480m!
        // Subtle oval sclera cushion backing the Eye-of-Horus almond aperture
        ovalDome(
            cx = 0f,
            cy = 0.0120f,
            rx = 0.0088f,
            ry = 0.0046f,
            zBack = 0.0176f,
            zShoulder = 0.0192f,
            zPeak = 0.0216f,
            segments = 16,
            domeSteps = 3
        )
        // Graceful Arched Horus Eyebrow Sweep
        sweep(
            listOf(
                CabCut(V2(-0.0102f, 0.0150f), 0.00085f, 0.90f),
                CabCut(V2(-0.0066f, 0.0174f), 0.00095f, 0.96f),
                CabCut(V2(-0.0026f, 0.0186f), 0.00105f, 1.00f),
                CabCut(V2(0.0018f, 0.0186f), 0.00105f, 1.00f),
                CabCut(V2(0.0064f, 0.0176f), 0.00095f, 0.96f),
                CabCut(V2(0.0114f, 0.0156f), 0.00085f, 0.90f)
            ),
            low = 0.0198f,
            high = 0.0240f,
            bevel = 0.44f
        )
        // Crisp Beveled Upper & Lower Almond Eyelid Arcs
        sweep(
            listOf(
                CabCut(V2(-0.0082f, 0.0120f), 0.00085f, 0.90f),
                CabCut(V2(-0.0042f, 0.0146f), 0.00095f, 0.98f),
                CabCut(V2(0.0000f, 0.0154f), 0.00100f, 1.00f),
                CabCut(V2(0.0042f, 0.0146f), 0.00095f, 0.98f),
                CabCut(V2(0.0082f, 0.0120f), 0.00085f, 0.90f)
            ),
            low = 0.0200f,
            high = 0.0242f,
            bevel = 0.44f
        )
        sweep(
            listOf(
                CabCut(V2(-0.0078f, 0.0117f), 0.00080f, 0.90f),
                CabCut(V2(-0.0040f, 0.0096f), 0.00090f, 0.98f),
                CabCut(V2(0.0000f, 0.0088f), 0.00095f, 1.00f),
                CabCut(V2(0.0040f, 0.0096f), 0.00090f, 0.98f),
                CabCut(V2(0.0078f, 0.0117f), 0.00080f, 0.90f)
            ),
            low = 0.0202f,
            high = 0.0240f,
            bevel = 0.44f
        )
        // Extended Outer Cosmetic Kohl Tail Line (sweeping right, cleanly inside right foreleg)
        sweep(
            listOf(
                CabCut(V2(0.0074f, 0.0120f), 0.00085f, 0.96f),
                CabCut(V2(0.0122f, 0.0114f), 0.00075f, 0.90f)
            ),
            low = 0.0198f,
            high = 0.0238f,
            bevel = 0.44f
        )
        // Characteristic Vertical Falcon Cheek Drop-Bar under the Eye
        sweep(
            listOf(
                CabCut(V2(0.0008f, 0.0092f), 0.00085f, 1.00f),
                CabCut(V2(0.0008f, 0.0052f), 0.00100f, 0.92f)
            ),
            low = 0.0200f,
            high = 0.0238f,
            bevel = 0.44f
        )
        // Characteristic Curled Falcon Spiral Cheek Tail + Terminal Gold Bead (cleanly inside left foreleg)
        sweep(
            listOf(
                CabCut(V2(-0.0016f, 0.0094f), 0.00080f, 0.96f),
                CabCut(V2(-0.0044f, 0.0076f), 0.00080f, 1.00f),
                CabCut(V2(-0.0074f, 0.0070f), 0.00080f, 0.98f),
                CabCut(V2(-0.0098f, 0.0080f), 0.00075f, 0.94f),
                CabCut(V2(-0.0104f, 0.0098f), 0.00070f, 0.90f)
            ),
            low = 0.0200f,
            high = 0.0238f,
            bevel = 0.44f
        )
        boss(V3(-0.0102f, 0.0100f, 0f), r = 0.00115f, low = 0.0202f, high = 0.0240f, sides = 6, bevel = 0.30f)

        // Hero Convex Eye-of-Horus Solar Pupil Dome peaking crisply at EXACT z = +0.02480m!
        ovalDome(
            cx = 0f,
            cy = 0.0120f,
            rx = 0.0032f,
            ry = 0.0032f,
            zBack = 0.0196f,
            zShoulder = 0.0226f,
            zPeak = 0.0248f,
            segments = 16,
            domeSteps = 4
        )
    }

    // -------------------------------------------------------------------------
    // 9n. Prism Aurora PUSH Cap (e V-ZONE プリズム・オーロラ ∞):
    //     Shared 36-flute CNC knurled outer watch bezel, 2-tier Stepped Octagonal
    //     Prism Refraction Bezel Ring, 8 radiating prism light-guide rays, and
    //     a central Faceted Prism Octa-Diamond Crown peaking at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildPrismAuroraPushCapMesh(engine: Engine): MeshData =
        buildPrismAuroraPushCapRaw().upload(engine)

    internal fun buildPrismAuroraPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed prism chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 2-Tier Stepped Octagonal Prism Refraction Bezel Ring
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0292f,
            rOuter = 0.0354f,
            zLow = 0.0142f,
            zHigh = 0.0204f,
            phaseDeg = 22.5f
        )
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0268f,
            rOuter = 0.0326f,
            zLow = 0.0196f,
            zHigh = 0.0226f,
            phaseDeg = 0f
        )

        // 8 Perimeter Prism Corner Clamps & Faceted Refraction Studs
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0324f, s * 0.0324f), 0.0022f, 1.00f),
                    CabCut(V2(c * 0.0418f, s * 0.0418f), 0.0025f, 0.88f)
                ),
                low = 0.0114f,
                high = 0.0184f,
                bevel = 0.42f
            )
            diamondGem(
                cx = c * 0.0332f,
                cy = s * 0.0332f,
                cz = 0.0216f,
                rx = 0.0022f,
                ry = 0.0022f,
                depthFront = 0.0018f,
                depthBack = 0.0014f,
                uBase = i / 8f
            )
        }

        // 8 Radial Faceted Prism Light-Guide Rays sweeping inward from the octagonal collar
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            facetedCrystalPlume(
                root = V2(c * 0.0138f, s * 0.0138f),
                tip = V2(c * 0.0282f, s * 0.0282f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = if (i % 2 == 0) 0.0032f else 0.0024f,
                zBack = 0.0146f,
                zEdge = 0.0188f,
                zCrown = 0.0216f,
                zRidge = 0.0230f,
                steps = 6
            )
        }

        // Inner Octagonal Crystal Stage cradling the Octa-Diamond Crown
        boss(V3.ZERO, r = 0.0168f, low = 0.0142f, high = 0.0188f, sides = 8, bevel = 0.24f)
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0156f,
            rOuter = 0.0186f,
            zLow = 0.0150f,
            zHigh = 0.0212f,
            phaseDeg = 22.5f
        )

        // Hero Central 8-Point Faceted Prism Octa-Diamond Crown peaking at EXACT z = +0.02480m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0150f,
            rDiagonal = 0.0128f,
            rValley = 0.0080f,
            zBase = 0.0160f,
            zGirdle = 0.0192f,
            zCrown1 = 0.0218f,
            zCrown2 = 0.0234f,
            zTable = 0.0244f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9o. Abyssal Tide PUSH Cap (P 深淵海皇・アビスタイド Ω):
    //     Shared 36-flute CNC knurled outer watch bezel, 2-tier Hexagonal
    //     Turbine Shroud Ring, 6 swept hydro-turbine impeller blades, and a
    //     central Abyssal Trident Crest peaking crisply at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildAbyssalTidePushCapMesh(engine: Engine): MeshData =
        buildAbyssalTidePushCapRaw().upload(engine)

    internal fun buildAbyssalTidePushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed abyssal turbine chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 2-Tier Stepped Hexagonal Hydro-Turbine Shroud Ring
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0278f,
            rOuter = 0.0346f,
            zLow = 0.0142f,
            zHigh = 0.0216f,
            phaseDeg = 30f
        )
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0292f,
            rOuter = 0.0324f,
            zLow = 0.0204f,
            zHigh = 0.0228f,
            phaseDeg = 30f
        )

        // 6 Perimeter Hydro-Turbine Clamp Lugs & Hex Rivet Studs
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0322f, s * 0.0322f), 0.0024f, 1.00f),
                    CabCut(V2(c * 0.0418f, s * 0.0418f), 0.0027f, 0.88f)
                ),
                low = 0.0114f,
                high = 0.0180f,
                bevel = 0.42f
            )
            boss(
                V3(c * 0.0398f, s * 0.0398f, 0f),
                r = 0.0026f,
                low = 0.0114f,
                high = 0.0182f,
                sides = 6,
                bevel = 0.28f
            )
        }

        // 6 Swept Hydro-Turbine Impeller Blades spiraling from center collar to hex shroud
        for (i in 0 until 6) {
            val a = (i * 60.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            artDecoFeatherBlade(
                root = V2(c * 0.0138f, s * 0.0138f),
                tip = V2(c * 0.0280f, s * 0.0280f),
                archSign = 1f,
                archAmt = 0.0032f,
                rootHalfW = 0.0026f,
                tipHalfW = 0.0032f,
                zBack = 0.0146f,
                zEdge = 0.0184f,
                zCrown = 0.0212f,
                zRidge = 0.0226f,
                steps = 6
            )
        }

        // Inner Circular Sonar Collar & Hub Stage
        arc(
            center = V2(0f, 0f),
            radius = 0.0168f,
            width = 0.0016f,
            low = 0.0148f,
            high = 0.0216f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )
        boss(V3.ZERO, r = 0.0160f, low = 0.0142f, high = 0.0196f, sides = 12, bevel = 0.24f)

        // Sculpted Central Abyssal Trident Crest inside the Hex-Turbine!
        // Main central trident spear spine
        facetedCrystalPlume(
            root = V2(0f, -0.0148f),
            tip = V2(0f, 0.0168f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0026f,
            zBack = 0.0188f,
            zEdge = 0.0214f,
            zCrown = 0.0232f,
            zRidge = 0.0242f,
            steps = 6
        )
        // Horizontal trident crossguard bar
        sweep(
            listOf(
                CabCut(V2(-0.0108f, 0.0026f), 0.0014f, 0.94f),
                CabCut(V2(0.0108f, 0.0026f), 0.0014f, 0.94f)
            ),
            low = 0.0186f,
            high = 0.0232f,
            bevel = 0.44f
        )
        // Twin flanking curved trident prongs
        for (sign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(sign * 0.0096f, 0.0024f),
                tip = V2(sign * 0.0108f, 0.0144f),
                archSign = -sign,
                archAmt = 0.0022f,
                maxHalfW = 0.0020f,
                zBack = 0.0188f,
                zEdge = 0.0212f,
                zCrown = 0.0228f,
                zRidge = 0.0238f,
                steps = 5
            )
        }
        // Central Domed Abyssal Pearl-Core peaking cleanly at EXACT z = +0.02480m!
        ovalDome(
            cx = 0f,
            cy = 0.0005f,
            rx = 0.0052f,
            ry = 0.0062f,
            zBack = 0.0190f,
            zShoulder = 0.0220f,
            zPeak = 0.0248f,
            segments = 20,
            domeSteps = 5
        )
    }

    // -------------------------------------------------------------------------
    // 9p. Solar Emperor PUSH Cap (e 天照・ソーラーエンペラー 777):
    //     Shared 36-flute CNC knurled outer watch bezel, forged double concentric
    //     Sun-Corona bezel rings, 12 radiating faceted sunburst rays, and a central
    //     multifaceted Solar Jewel Medallion peaking at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildSolarEmperorPushCapMesh(engine: Engine): MeshData =
        buildSolarEmperorPushCapRaw().upload(engine)

    internal fun buildSolarEmperorPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed solar medallion chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Concentric forged Solar Corona Bezel Rings
        arc(
            center = V2(0f, 0f),
            radius = 0.0332f,
            width = 0.0019f,
            low = 0.0146f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0282f,
            width = 0.0015f,
            low = 0.0154f,
            high = 0.0226f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 12 Perimeter Sun-Claw Clamp Lugs & Solar Diamond Pip Studs
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isMajor = i % 2 == 0
            sweep(
                listOf(
                    CabCut(V2(c * 0.0324f, s * 0.0324f), if (isMajor) 0.0020f else 0.0015f, 1.00f),
                    CabCut(V2(c * 0.0416f, s * 0.0416f), if (isMajor) 0.0023f else 0.0017f, 0.88f)
                ),
                low = 0.0114f,
                high = if (isMajor) 0.0184f else 0.0170f,
                bevel = 0.42f
            )
            if (isMajor) {
                diamondGem(
                    cx = c * 0.0332f,
                    cy = s * 0.0332f,
                    cz = 0.0216f,
                    rx = 0.0021f,
                    ry = 0.0021f,
                    depthFront = 0.0018f,
                    depthBack = 0.0013f,
                    uBase = i / 12f
                )
            } else {
                boss(
                    V3(c * 0.0332f, s * 0.0332f, 0f),
                    r = 0.0016f,
                    low = 0.0180f,
                    high = 0.0224f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // 12 Faceted Sunburst Rays radiating from central solar hub to outer corona ring
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isMajor = i % 2 == 0
            facetedCrystalPlume(
                root = V2(c * 0.0128f, s * 0.0128f),
                tip = V2(c * (if (isMajor) 0.0308f else 0.0268f), s * (if (isMajor) 0.0308f else 0.0268f)),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = if (isMajor) 0.0027f else 0.0020f,
                zBack = 0.0146f,
                zEdge = 0.0188f,
                zCrown = if (isMajor) 0.0218f else 0.0208f,
                zRidge = if (isMajor) 0.0232f else 0.0220f,
                steps = 5
            )
        }

        // Inner Solar Setting Collar & Stepped Hub Plinth
        boss(V3.ZERO, r = 0.0160f, low = 0.0142f, high = 0.0192f, sides = 12, bevel = 0.24f)
        arc(
            center = V2(0f, 0f),
            radius = 0.0164f,
            width = 0.0015f,
            low = 0.0154f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // Hero Multifaceted Central Solar Sunburst Jewel Core peaking at EXACT z = +0.02480m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0142f,
            rDiagonal = 0.0126f,
            rValley = 0.0082f,
            zBase = 0.0168f,
            zGirdle = 0.0196f,
            zCrown1 = 0.0220f,
            zCrown2 = 0.0235f,
            zTable = 0.0244f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9q. Cyber-Kruun PUSH Cap (P 羽根モノ・サイバークルーン NEO):
    //     Shared 36-flute CNC knurled outer watch bezel, 2-tier Hexagonal Cyber-Reactor
    //     bezel ring, 6 angular turbine stator blades, 3-node Kruun gyro triad, and
    //     a central hex plasma core peaking crisply at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildCyberKruunPushCapMesh(engine: Engine): MeshData =
        buildCyberKruunPushCapRaw().upload(engine)

    internal fun buildCyberKruunPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed cyber-reactor chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // 2-Tier Counter-Phased Hexagonal Cyber-Reactor Shroud Rings
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0282f,
            rOuter = 0.0348f,
            zLow = 0.0142f,
            zHigh = 0.0214f,
            phaseDeg = 0f
        )
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0246f,
            rOuter = 0.0276f,
            zLow = 0.0168f,
            zHigh = 0.0226f,
            phaseDeg = 30f
        )

        // 6 Perimeter Cyber-Clamp Brackets & Recessed Hex Bolt Studs
        for (i in 0 until 6) {
            val a = (i * 60.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0320f, s * 0.0320f), 0.0024f, 1.00f),
                    CabCut(V2(c * 0.0418f, s * 0.0418f), 0.0026f, 0.88f)
                ),
                low = 0.0114f,
                high = 0.0182f,
                bevel = 0.40f
            )
            boss(
                V3(c * 0.0384f, s * 0.0384f, 0f),
                r = 0.0025f,
                low = 0.0118f,
                high = 0.0188f,
                sides = 6,
                bevel = 0.28f
            )
        }

        // 6 Sleek Angular Cyber-Turbine Stator Blades spiraling across the reactor well
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            artDecoFeatherBlade(
                root = V2(c * 0.0144f, s * 0.0144f),
                tip = V2(c * 0.0278f, s * 0.0278f),
                archSign = -1f,
                archAmt = 0.0026f,
                rootHalfW = 0.0025f,
                tipHalfW = 0.0029f,
                zBack = 0.0146f,
                zEdge = 0.0186f,
                zCrown = 0.0214f,
                zRidge = 0.0228f,
                steps = 5
            )
        }

        // Inner Hexagonal Gyro-Core Collar + 3-Hole Kruun Triad Nodes (90 / 210 / 330 deg)
        boss(V3.ZERO, r = 0.0156f, low = 0.0142f, high = 0.0196f, sides = 6, bevel = 0.24f)
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0132f,
            rOuter = 0.0166f,
            zLow = 0.0154f,
            zHigh = 0.0222f,
            phaseDeg = 0f
        )
        for (k in 0 until 3) {
            val a = (90.0 + k * 120.0) * PI / 180.0
            val nx = cos(a).toFloat() * 0.0094f
            val ny = sin(a).toFloat() * 0.0094f
            boss(V3(nx, ny, 0f), r = 0.0031f, low = 0.0186f, high = 0.0230f, sides = 12, bevel = 0.28f)
        }

        // Central Stepped Hexagonal Plasma-Core Crown peaking cleanly at EXACT z = +0.02480m!
        lathe(
            segments = 6,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0000f, 0.0184f, 0f, -1f),
                CabRing(0.0074f, 0.0184f, 0f, -1f),
                CabRing(0.0078f, 0.0196f, 1f, 0f),
                CabRing(0.0076f, 0.0216f, 0.85f, 0.52f),
                CabRing(0.0052f, 0.0238f, 0.52f, 0.85f),
                CabRing(0.0028f, 0.0246f, 0.20f, 0.98f),
                CabRing(0.0000f, 0.0248f, 0f, 1f)
            )
        )
    }

    // -------------------------------------------------------------------------
    // 9r. Cosmic Leviathan PUSH Cap (Machine #19 — VZone Original):
    //     Shared 36-flute CNC knurled outer watch bezel, sculpted 8-point orbital
    //     bezel ridge with crossing celestial armillary rings, and a beveled
    //     celestial compass-star centerpiece peaking at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildCosmicLeviathanPushCapMesh(engine: Engine): MeshData =
        buildCosmicLeviathanPushCapRaw().upload(engine)

    internal fun buildCosmicLeviathanPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed celestial compass chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Outer Celestial Astrolabe Ring & Inner Compass Degree Ring
        arc(
            center = V2(0f, 0f),
            radius = 0.0334f,
            width = 0.0018f,
            low = 0.0146f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0268f,
            width = 0.0014f,
            low = 0.0152f,
            high = 0.0222f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 8-Point Orbital Bezel Ridge Lugs & Astrolabe Star Studs (every 45 deg)
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 2 == 0
            sweep(
                listOf(
                    CabCut(V2(c * 0.0260f, s * 0.0260f), if (isCardinal) 0.0022f else 0.0016f, 1.00f),
                    CabCut(V2(c * 0.0342f, s * 0.0342f), if (isCardinal) 0.0025f else 0.0019f, 0.96f),
                    CabCut(V2(c * 0.0418f, s * 0.0418f), if (isCardinal) 0.0022f else 0.0016f, 0.84f)
                ),
                low = 0.0114f,
                high = if (isCardinal) 0.0196f else 0.0180f,
                bevel = 0.42f
            )
            if (isCardinal) {
                diamondGem(
                    cx = c * 0.0334f,
                    cy = s * 0.0334f,
                    cz = 0.0216f,
                    rx = 0.0023f,
                    ry = 0.0023f,
                    depthFront = 0.0018f,
                    depthBack = 0.0013f,
                    uBase = i / 8f
                )
            } else {
                boss(
                    V3(c * 0.0334f, s * 0.0334f, 0f),
                    r = 0.0019f,
                    low = 0.0180f,
                    high = 0.0224f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // 8-Point Sculpted Celestial Compass-Star Needles (4 long cardinal + 4 shorter intercardinal)
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 2 == 0
            facetedCrystalPlume(
                root = V2(c * 0.0118f, s * 0.0118f),
                tip = V2(c * (if (isCardinal) 0.0312f else 0.0252f), s * (if (isCardinal) 0.0312f else 0.0252f)),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = if (isCardinal) 0.0030f else 0.0021f,
                zBack = 0.0146f,
                zEdge = 0.0188f,
                zCrown = if (isCardinal) 0.0218f else 0.0208f,
                zRidge = if (isCardinal) 0.0234f else 0.0220f,
                steps = 5
            )
        }

        // Sculpted Omega Horseshoe Orbital Collar Framing the Central Star Crystal
        boss(V3.ZERO, r = 0.0156f, low = 0.0142f, high = 0.0190f, sides = 16, bevel = 0.24f)
        arc(
            center = V2(0f, 0f),
            radius = 0.0158f,
            width = 0.0015f,
            low = 0.0154f,
            high = 0.0220f,
            fromDeg = -50f,
            toDeg = 230f,
            segments = 28
        )
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0096f, -0.0124f), 0.0015f, 0.96f),
                    CabCut(V2(sign * 0.0176f, -0.0124f), 0.0015f, 1.00f)
                ),
                low = 0.0154f,
                high = 0.0220f,
                bevel = 0.40f
            )
        }

        // Central Faceted Celestial Compass-Star Crystal Core peaking at EXACT z = +0.02480m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0138f,
            rDiagonal = 0.0108f,
            rValley = 0.0068f,
            zBase = 0.0168f,
            zGirdle = 0.0196f,
            zCrown1 = 0.0220f,
            zCrown2 = 0.0235f,
            zTable = 0.0244f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9s. Midnight Casino PUSH Cap (Machine #20 — VZone Original):
    //     Shared 36-flute CNC knurled outer watch bezel, beveled VIP casino-chip
    //     ring with 12 distinct edge-spot notch bars, and a central raised
    //     ruby-diamond facet peaking crisply at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildMidnightCasinoPushCapMesh(engine: Engine): MeshData =
        buildMidnightCasinoPushCapRaw().upload(engine)

    internal fun buildMidnightCasinoPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed VIP plaque chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Outer VIP Chip Rim Ring & Inner Roulette Medallion Bezel Ring
        arc(
            center = V2(0f, 0f),
            radius = 0.0338f,
            width = 0.0018f,
            low = 0.0146f,
            high = 0.0212f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0236f,
            width = 0.0015f,
            low = 0.0152f,
            high = 0.0220f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 12 Sculpted VIP Casino-Chip Edge-Spot Notches / Inlay Bars (every 30 deg)
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isStripe = i % 2 == 0
            // Crisp radial casino-chip edge-spot inlay lug bridging outer bezel & medallion ring
            sweep(
                listOf(
                    CabCut(V2(c * 0.0248f, s * 0.0248f), if (isStripe) 0.0028f else 0.0018f, 1.00f),
                    CabCut(V2(c * 0.0342f, s * 0.0342f), if (isStripe) 0.0032f else 0.0020f, 0.96f),
                    CabCut(V2(c * 0.0416f, s * 0.0416f), if (isStripe) 0.0029f else 0.0019f, 0.84f)
                ),
                low = 0.0114f,
                high = if (isStripe) 0.0218f else 0.0188f,
                bevel = 0.36f
            )
            // Recessed casino-chip dot inlay inside each primary edge-spot bar
            if (isStripe) {
                boss(
                    V3(c * 0.0295f, s * 0.0295f, 0f),
                    r = 0.0018f,
                    low = 0.0190f,
                    high = 0.0226f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // 4 Cardinal Micro-Diamond Suit Pips nestled inside the VIP medallion ring
        for (i in 0 until 4) {
            val a = (i * 90.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            diamondGem(
                cx = c * 0.0198f,
                cy = s * 0.0198f,
                cz = 0.0208f,
                rx = 0.0019f,
                ry = 0.0023f,
                depthFront = 0.0018f,
                depthBack = 0.0012f,
                uBase = i / 4f
            )
        }

        // Raised Octagonal Velvet-Gold Medallion Plinth & Sculpted Royal Spade Backing Collar
        boss(V3.ZERO, r = 0.0168f, low = 0.0144f, high = 0.0194f, sides = 8, bevel = 0.24f)
        val miniSpade = listOf(
            V2(-0.0036f, -0.0132f),
            V2(0.0036f, -0.0132f),
            V2(0.0018f, -0.0076f),
            V2(0.0078f, -0.0086f),
            V2(0.0118f, -0.0044f),
            V2(0.0110f, 0.0012f),
            V2(0.0064f, 0.0086f),
            V2(0.0000f, 0.0156f),
            V2(-0.0064f, 0.0086f),
            V2(-0.0110f, 0.0012f),
            V2(-0.0118f, -0.0044f),
            V2(-0.0078f, -0.0086f),
            V2(-0.0018f, -0.0076f)
        )
        extrudeBeveledPoly(miniSpade, zBack = 0.0176f, zFront = 0.0216f, bevelXY = 0.0005f, bevelZ = 0.0008f)

        // Hero Raised Faceted Ruby-Diamond Centerpiece peaking cleanly at EXACT z = +0.02480m!
        royalDiamondFacet(
            cx = 0f,
            cy = 0.0008f,
            rx = 0.0098f,
            ry = 0.0132f,
            zBase = 0.0190f,
            zGirdle = 0.0212f,
            zStep1 = 0.0232f,
            zTable = 0.0244f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9t. Chronos Overdrive PUSH Cap (Machine #21 — VZone Original):
    //     Shared 36-flute CNC knurled outer watch bezel, sculpted raised
    //     astronomical chrono-dial ring with 12 hour-index lugs, twin compass
    //     pointer & crossed chrono-hand relief, and faceted emerald core peaking
    //     crisply at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildChronosOverdrivePushCapMesh(engine: Engine): MeshData =
        buildChronosOverdrivePushCapRaw().upload(engine)

    internal fun buildChronosOverdrivePushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed astronomical dial chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Outer Raised Astronomical Chrono-Dial Ring & Inner Escapement Chapter Ring
        arc(
            center = V2(0f, 0f),
            radius = 0.0338f,
            width = 0.0018f,
            low = 0.0146f,
            high = 0.0216f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0246f,
            width = 0.0014f,
            low = 0.0152f,
            high = 0.0220f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 12 Precision Hour-Index Chrono Bezel Lugs & Cardinal Meridian Diamond Studs (every 30 deg)
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 3 == 0
            sweep(
                listOf(
                    CabCut(V2(c * 0.0252f, s * 0.0252f), if (isCardinal) 0.0024f else 0.0015f, 1.00f),
                    CabCut(V2(c * 0.0342f, s * 0.0342f), if (isCardinal) 0.0028f else 0.0018f, 0.96f),
                    CabCut(V2(c * 0.0416f, s * 0.0416f), if (isCardinal) 0.0024f else 0.0016f, 0.84f)
                ),
                low = 0.0114f,
                high = if (isCardinal) 0.0214f else 0.0188f,
                bevel = 0.38f
            )
            if (isCardinal) {
                diamondGem(
                    cx = c * 0.0338f,
                    cy = s * 0.0338f,
                    cz = 0.0214f,
                    rx = 0.0023f,
                    ry = 0.0023f,
                    depthFront = 0.0018f,
                    depthBack = 0.0012f,
                    uBase = i / 12f
                )
            } else {
                boss(
                    V3(c * 0.0338f, s * 0.0338f, 0f),
                    r = 0.0015f,
                    low = 0.0184f,
                    high = 0.0222f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // Twin Sculpted Astronomical Compass Pointers (N-S meridian + E-W equatorial needles)
        for (i in 0 until 4) {
            val a = (i * 90.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            facetedCrystalPlume(
                root = V2(c * 0.0108f, s * 0.0108f),
                tip = V2(c * 0.0308f, s * 0.0308f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0027f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zCrown = 0.0218f,
                zRidge = 0.0232f,
                steps = 5
            )
        }

        // Crossed Celestial Chrono Hands (10 o'clock hour pointer + 2 o'clock minute pointer + counterweights)
        val chronoHands = listOf(
            Pair(V2(0.0072f, -0.0056f), V2(-0.0215f, 0.0168f)),
            Pair(V2(-0.0080f, -0.0056f), V2(0.0258f, 0.0180f))
        )
        for ((root, tip) in chronoHands) {
            facetedCrystalPlume(
                root = root,
                tip = tip,
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0024f,
                zBack = 0.0162f,
                zEdge = 0.0198f,
                zCrown = 0.0224f,
                zRidge = 0.0238f,
                steps = 5
            )
        }

        // Central Machined Pinion Arbor & Faceted Emerald Chrono Core peaking at EXACT z = +0.02480m!
        boss(V3.ZERO, r = 0.0148f, low = 0.0144f, high = 0.0192f, sides = 16, bevel = 0.24f)
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0132f,
            rDiagonal = 0.0104f,
            rValley = 0.0066f,
            zBase = 0.0168f,
            zGirdle = 0.0196f,
            zCrown1 = 0.0220f,
            zCrown2 = 0.0235f,
            zTable = 0.0244f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 9u. Gold Tower Destiny PUSH Cap (Machine #22 — VZone Original):
    //     Shared 36-flute CNC knurled outer watch bezel, sculpted 3-tier stepped
    //     sanctuary pyramid crown relief, golden V-chevron embrace, and faceted
    //     central V-gem peaking crisply at EXACT z = +0.02480m!
    //     (x/y in [-0.04981, +0.04981], z in [0.00000, +0.02480] — exact 1e-5 m parity)
    // -------------------------------------------------------------------------

    fun buildGoldTowerDestinyPushCapMesh(engine: Engine): MeshData =
        buildGoldTowerDestinyPushCapRaw().upload(engine)

    internal fun buildGoldTowerDestinyPushCapRaw(): RawMesh = rawMesh {
        // Exact 36-flute CNC knurled outer watch bezel + recessed sanctuary crown chamber
        pushCapKnurledBase(recessR = 0.0352f, recessZ = 0.0142f, outerRimZ = 0.0154f)

        // Outer Sanctuary Bezel Ring & 8 Stepped Temple Chevron Lugs
        arc(
            center = V2(0f, 0f),
            radius = 0.0338f,
            width = 0.0018f,
            low = 0.0146f,
            high = 0.0212f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 2 == 0
            sweep(
                listOf(
                    CabCut(V2(c * 0.0256f, s * 0.0256f), if (isCardinal) 0.0026f else 0.0018f, 1.00f),
                    CabCut(V2(c * 0.0342f, s * 0.0342f), if (isCardinal) 0.0030f else 0.0021f, 0.96f),
                    CabCut(V2(c * 0.0416f, s * 0.0416f), if (isCardinal) 0.0026f else 0.0018f, 0.84f)
                ),
                low = 0.0114f,
                high = if (isCardinal) 0.0212f else 0.0188f,
                bevel = 0.38f
            )
            if (isCardinal) {
                diamondGem(
                    cx = c * 0.0338f,
                    cy = s * 0.0338f,
                    cz = 0.0212f,
                    rx = 0.0022f,
                    ry = 0.0022f,
                    depthFront = 0.0018f,
                    depthBack = 0.0012f,
                    uBase = i / 8f
                )
            }
        }

        // Sculpted 3-Tier Stepped Pyramid Crown Relief centered inside the cap
        val tier1 = listOf(
            V2(-0.0240f, -0.0175f),
            V2(0.0240f, -0.0175f),
            V2(0.0225f, 0.0045f),
            V2(0.0145f, 0.0105f),
            V2(-0.0145f, 0.0105f),
            V2(-0.0225f, 0.0045f)
        )
        extrudeBeveledPoly(tier1, zBack = 0.0144f, zFront = 0.0196f, bevelXY = 0.0010f, bevelZ = 0.0012f)

        val tier2 = listOf(
            V2(-0.0178f, -0.0115f),
            V2(0.0178f, -0.0115f),
            V2(0.0158f, 0.0125f),
            V2(0.0095f, 0.0182f),
            V2(-0.0095f, 0.0182f),
            V2(-0.0158f, 0.0125f)
        )
        extrudeBeveledPoly(tier2, zBack = 0.0168f, zFront = 0.0214f, bevelXY = 0.0009f, bevelZ = 0.0011f)

        val tier3 = listOf(
            V2(-0.0110f, -0.0040f),
            V2(0.0110f, -0.0040f),
            V2(0.0088f, 0.0215f),
            V2(0.0000f, 0.0265f),
            V2(-0.0088f, 0.0215f)
        )
        extrudeBeveledPoly(tier3, zBack = 0.0184f, zFront = 0.0228f, bevelXY = 0.0008f, bevelZ = 0.0010f)

        // Pyramid Summit Pinnacle Obelisk Spire
        facetedCrystalPlume(
            root = V2(0f, 0.0185f),
            tip = V2(0f, 0.0315f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0032f,
            zBack = 0.0172f,
            zEdge = 0.0204f,
            zCrown = 0.0226f,
            zRidge = 0.0236f,
            steps = 5
        )

        // Sculpted Bold Golden V-Chevron Embrace cradling the central V-Gem
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0158f, 0.0115f), 0.0022f, 0.92f),
                    CabCut(V2(sign * 0.0082f, -0.0025f), 0.0026f, 1.00f),
                    CabCut(V2(0.0000f, -0.0162f), 0.0024f, 0.96f)
                ),
                low = 0.0176f,
                high = 0.0234f,
                bevel = 0.42f
            )
        }

        // Hero Faceted Central V-Gem Relief peaking cleanly at EXACT z = +0.02480m!
        royalDiamondFacet(
            cx = 0f,
            cy = 0.0015f,
            rx = 0.0096f,
            ry = 0.0128f,
            zBase = 0.0190f,
            zGirdle = 0.0212f,
            zStep1 = 0.0232f,
            zTable = 0.0244f,
            zPeak = 0.0248f
        )
    }

    // -------------------------------------------------------------------------
    // 10. VZone Rotary Handle Base & Sculpted V-Spoke Knob
    // -------------------------------------------------------------------------

    fun buildGraphicaHandleBaseMesh(engine: Engine): MeshData =
        buildGraphicaHandleBaseRaw().upload(engine)

    internal fun buildGraphicaHandleBaseRaw(): RawMesh = rawMesh {
        val center = V3(HANDLE_CX, HANDLE_CY, 0f)

        // 10a. Recessed metallic collar & backplate cup (z = +0.072..+0.098m)
        lathe(
            segments = 40,
            center = center,
            rings = listOf(
                CabRing(0.000f, 0.0720f, 0f, -1f),
                CabRing(0.0465f, 0.0720f, 0f, -1f),
                CabRing(0.0480f, 0.0740f, 1f, 0f),
                CabRing(0.0480f, 0.0940f, 1f, 0f),
                CabRing(0.0462f, 0.0978f, 0.65f, 0.76f),
                CabRing(0.0422f, 0.0985f, 0f, 1f),
                CabRing(0.0398f, 0.0965f, -0.60f, 0.80f),
                CabRing(0.0390f, 0.0790f, -1f, 0f),
                CabRing(0.0375f, 0.0775f, 0f, 1f),
                CabRing(0.000f, 0.0775f, 0f, 1f)
            )
        )

        // 10b. Contoured chrome thumb-rest outer bezel shroud sweeping upper-left/top arc to z = +0.102m
        arc(
            center = V2(HANDLE_CX, HANDLE_CY),
            radius = 0.0462f,
            width = 0.0046f,
            low = 0.078f,
            high = 0.102f,
            fromDeg = 75f,
            toDeg = 225f,
            segments = 24
        )
    }

    fun buildGraphicaHandleKnobMesh(engine: Engine): MeshData =
        buildGraphicaHandleKnobRaw().upload(engine)

    internal fun buildGraphicaHandleKnobRaw(): RawMesh = rawMesh {
        // Modeled around local origin (0, 0, 0), radius <= 0.042m, depth z in [0.000, +0.036m]

        // 10c. Sculpted rounded circular outer rotary ring (r_in = 0.029m, r_out = 0.0375m)
        lathe(
            segments = 48,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0295f, 0.0040f, 0f, -1f),
                CabRing(0.0360f, 0.0040f, 0f, -1f),
                CabRing(0.0378f, 0.0075f, 0.90f, -0.44f),
                CabRing(0.0382f, 0.0220f, 1f, 0f),
                CabRing(0.0372f, 0.0310f, 0.78f, 0.62f),
                CabRing(0.0348f, 0.0355f, 0.32f, 0.95f),
                CabRing(0.0320f, 0.0358f, 0f, 1f),
                CabRing(0.0298f, 0.0332f, -0.60f, 0.80f),
                CabRing(0.0288f, 0.0240f, -1f, 0f),
                CabRing(0.0290f, 0.0070f, -1f, 0f),
                CabRing(0.0295f, 0.0040f, 0f, -1f)
            )
        )

        // 10d. Iconic sculpted upper-left thumb spur / shark-fin grip (extending cleanly to r = 0.042m)
        val spurPoly = listOf(
            V2(-0.025f, 0.025f),
            V2(-0.0415f, 0.014f),
            V2(-0.0418f, 0.003f),
            V2(-0.033f, -0.015f),
            V2(-0.029f, -0.006f),
            V2(-0.024f, 0.018f)
        )
        extrudeBeveledPoly(spurPoly, zBack = 0.006f, zFront = 0.034f, bevelXY = 0.0022f, bevelZ = 0.0045f)

        // Secondary subtle counter-spur tab on upper-right edge matching ref_1geki_oni2.png silhouette
        val rightEarPoly = listOf(
            V2(0.026f, 0.022f),
            V2(0.038f, 0.024f),
            V2(0.0415f, 0.010f),
            V2(0.034f, 0.002f)
        )
        extrudeBeveledPoly(rightEarPoly, zBack = 0.008f, zFront = 0.033f, bevelXY = 0.0018f, bevelZ = 0.0040f)

        // 10e. Deep V-shaped angled cutaway spokes across the rotary face (iconic VZone "V" motif!)
        sweep(
            listOf(
                CabCut(V2(-0.024f, 0.024f), 0.0048f, 0.95f),
                CabCut(V2(-0.012f, -0.003f), 0.0054f, 1.00f),
                CabCut(V2(0.000f, -0.030f), 0.0058f, 1.00f),
                CabCut(V2(0.012f, -0.003f), 0.0054f, 1.00f),
                CabCut(V2(0.024f, 0.024f), 0.0048f, 0.95f)
            ),
            low = 0.010f,
            high = 0.036f,
            bevel = 0.38f
        )

        // Inner backing shaft hub (z = 0.000..+0.016m) uniting knob cleanly to the handle collar
        boss(V3.ZERO, 0.0135f, 0.000f, 0.016f, sides = 24, bevel = 0.22f)
    }

    // -------------------------------------------------------------------------
    // 11. Playfield 3D Stage, Recessed LCD Frame, Right-Shooting Highway,
    //     Through-Gate Arch & Star V-Lamp
    // -------------------------------------------------------------------------

    fun buildStageAndRightHighwayMesh(engine: Engine, includeCenterStage: Boolean = true): MeshData =
        buildStageAndRightHighwayRaw(includeCenterStage).upload(engine)

    internal fun buildStageAndRightHighwayRaw(includeCenterStage: Boolean = true): RawMesh = rawMesh {
        // 11a. Sculpted 3D recessed LCD surround frame (outer x in [-0.092, +0.088], y in [0.226, 0.430],
        //      leaving interior LCD window x in [-0.088, +0.084], y in [0.232, 0.424] completely open!)
        val xInL = -0.088f
        val xInR = 0.084f
        val yInB = 0.232f
        val yInT = 0.424f
        val xOutL = -0.094f
        val xOutR = 0.090f
        val yOutB = 0.226f
        val yOutT = 0.430f

        // 4 mitered trapezoidal beveled frame bars sloping into the recessed LCD at z = -0.002m
        // Top bar
        loftX(
            listOf(
                CabXSection(xOutL, yInT, yOutT, -0.002f, 0.0175f, 0.0022f),
                CabXSection(xInL, yInT, yOutT, -0.002f, 0.0180f, 0.0022f),
                CabXSection(xInR, yInT, yOutT, -0.002f, 0.0180f, 0.0022f),
                CabXSection(xOutR, yInT, yOutT, -0.002f, 0.0175f, 0.0022f)
            )
        )
        // Bottom bar
        loftX(
            listOf(
                CabXSection(xOutL, yOutB, yInB, -0.002f, 0.0175f, 0.0022f),
                CabXSection(xInL, yOutB, yInB, -0.002f, 0.0180f, 0.0022f),
                CabXSection(xInR, yOutB, yInB, -0.002f, 0.0180f, 0.0022f),
                CabXSection(xOutR, yOutB, yInB, -0.002f, 0.0175f, 0.0022f)
            )
        )
        // Left bar (seated cleanly inside the top/bottom frame bars with zero coincident corner edges)
        loftY(
            listOf(
                YSection(yOutB + 0.0010f, xOutL, xInL, -0.0018f, 0.0173f, 0.0021f),
                YSection(yInB + 0.0010f, xOutL, xInL, -0.0018f, 0.0178f, 0.0021f),
                YSection(yInT - 0.0010f, xOutL, xInL, -0.0018f, 0.0178f, 0.0021f),
                YSection(yOutT - 0.0010f, xOutL, xInL, -0.0018f, 0.0173f, 0.0021f)
            )
        )
        // Right bar (seated cleanly inside the top/bottom frame bars with zero coincident corner edges)
        loftY(
            listOf(
                YSection(yOutB + 0.0010f, xInR, xOutR, -0.0018f, 0.0173f, 0.0021f),
                YSection(yInB + 0.0010f, xInR, xOutR, -0.0018f, 0.0178f, 0.0021f),
                YSection(yInT - 0.0010f, xInR, xOutR, -0.0018f, 0.0178f, 0.0021f),
                YSection(yOutT - 0.0010f, xInR, xOutR, -0.0018f, 0.0173f, 0.0021f)
            )
        )
        // 4 sculpted metallic corner gusset caps on the LCD bezel
        val corners = listOf(
            V2(xOutL + 0.006f, yOutT - 0.006f),
            V2(xOutR - 0.006f, yOutT - 0.006f),
            V2(xOutL + 0.006f, yOutB + 0.006f),
            V2(xOutR - 0.006f, yOutB + 0.006f)
        )
        for (c in corners) {
            boss(V3(c.x, c.y, 0f), 0.0072f, 0.011f, 0.0182f, sides = 8, bevel = 0.28f)
        }

        // 11b. High-Craft 48-Segment Beveled Curved Center Stage Cradle & Gracefully Tapered Ball-Guide Deflectors
        //      (x in [-0.0785, +0.0785], y in [0.1875, 0.2275], z in [0.0002, 0.0178])
        //      Mounted on CLASSIC_STAGE (Mode 0) and omitted on Modes 2/3/4 so Wide Ocean Stage,
        //      Cyber Slalom Deck, and Live 56 mm Gold Mini-Kruun saucer sit 100% unobstructed!
        if (includeCenterStage) {
            val stageSteps = 48
        fun stageYBot(t: Float): Float = 0.1945f + 0.0102f * t * t
        fun stageYTop(t: Float): Float = stageYBot(t) + 0.0182f + 0.0046f * t * t

        // 1. Smooth 48-segment bullnose-beveled curved stage cradle shell with 6-station softly rounded entry cheeks
        sculptedStageCradle(
            centerSteps = stageSteps,
            cheekSteps = 6,
            halfSpanCore = 0.0740f,
            cheekExtend = 0.0042f,
            yBotFn = ::stageYBot,
            yTopFn = ::stageYTop,
            zBack = 0.0002f,
            zDeckFn = { t -> 0.0018f + 0.0026f * smoothstep(0.10f, 0.55f, abs(t)) }
        )

        // 2. Smooth 48-segment (24 per side) chamfered lower retaining guard lips + stepped lower outer bevel sills
        //    Sweeping symmetrically inward from rounded entry cheeks & tapering gracefully at the open center chute
        val wingLipSteps = stageSteps / 2
        for (sign in listOf(-1f, 1f)) {
            val guardWing = List(wingLipSteps + 1) { k ->
                val u = k.toFloat() / wingLipSteps // 0 = outer cheek, 1 = central chute shoulder
                val ax = 0.0742f - (0.0742f - 0.0156f) * u
                val t = ax / 0.0740f
                val y = stageYBot(t) + 0.0006f
                val cheekRound = 1f - 0.28f * (1f - smoothstep(0.0f, 0.18f, u))
                val chuteTaper = 1f - 0.18f * smoothstep(0.78f, 1.0f, u)
                val width = (0.0021f * cheekRound * chuteTaper).coerceAtLeast(0.0013f)
                val height = (0.98f * cheekRound * chuteTaper).coerceAtLeast(0.68f)
                CabCut(V2(sign * ax, y), width, height)
            }
            sweep(guardWing, low = 0.0034f, high = 0.0176f, bevel = 0.48f)

            // Stepped lower outer bevel sill molding catching secondary studio specular glint along each wing
            val sillWing = List(wingLipSteps + 1) { k ->
                val u = k.toFloat() / wingLipSteps
                val ax = 0.0734f - (0.0734f - 0.0168f) * u
                val t = ax / 0.0740f
                val y = stageYBot(t) - 0.0005f
                val endTaper = 0.68f + 0.32f * sin(u * PI.toFloat()).coerceAtLeast(0f)
                CabCut(V2(sign * ax, y), 0.00135f * endTaper, 0.72f + 0.28f * endTaper)
            }
            sweep(sillWing, low = 0.0016f, high = 0.0086f, bevel = 0.48f)
        }

        // 3. Smooth 48-segment chamfered upper horizon cowl lip tucked beneath the recessed LCD bezel
        val upperLipPath = List(stageSteps + 1) { i ->
            val t = -1f + 2f * i / stageSteps
            val x = t * 0.0746f
            val y = stageYTop(t) - 0.0015f
            val cheekTaper = 1f - 0.28f * smoothstep(0.84f, 1.0f, abs(t))
            CabCut(V2(x, y), 0.0015f * cheekTaper, 0.78f + 0.22f * cheekTaper)
        }
        sweep(upperLipPath, low = 0.0032f, high = 0.0098f, bevel = 0.48f)

        // 4. Softly rounded left & right entry cheek fairings wrapping smoothly from lower guard lip to upper cowl
        for (sign in listOf(-1f, 1f)) {
            val cheekArcSteps = 16
            val yLowEnd = stageYBot(1f) + 0.0006f
            val yHighEnd = stageYTop(1f) - 0.0015f
            val yMid = (yLowEnd + yHighEnd) * 0.5f
            val yRad = (yHighEnd - yLowEnd) * 0.5f
            val cheekPath = List(cheekArcSteps + 1) { k ->
                val u = k.toFloat() / cheekArcSteps
                val ang = -PI * 0.5 + PI * u
                val cx = sign * (0.0738f + 0.0040f * cos(ang).toFloat())
                val cy = yMid + yRad * sin(ang).toFloat()
                val w = 0.0015f + 0.0005f * sin(u * PI.toFloat())
                val h = 0.68f + 0.26f * (1f - u)
                CabCut(V2(cx, cy), w, h)
            }
            sweep(cheekPath, low = 0.0030f, high = 0.0156f, bevel = 0.48f)
        }

        // 5. Gracefully tapered twin central ball-guide funnel deflectors (smooth C2 S-curve + generous fillet
        //    transitioning into softly tapered teardrop guide noses flanking x = ±0.0115m — ZERO boxy L-tabs!)
        for (sign in listOf(-1f, 1f)) {
            val funnelPts = buildList {
                // Smooth outer-to-inner curved wing approach (17 stations)
                for (k in 0..16) {
                    val u = k / 16f
                    val x = sign * (0.0665f - 0.0500f * u)
                    val y = 0.2000f + 0.0138f * (1f - u).pow(1.62f)
                    val w = 0.00115f + 0.00105f * sin(u * PI.toFloat() * 0.72f)
                    val h = 0.60f + 0.40f * sin(u * PI.toFloat() * 0.66f)
                    add(CabCut(V2(x, y), w, h))
                }
                // Generous curved fillet corner curving smoothly downward into the central spillway guide tab
                add(CabCut(V2(sign * 0.0144f, 0.1984f), 0.00195f, 0.96f))
                add(CabCut(V2(sign * 0.0135f, 0.1962f), 0.00180f, 0.92f))
                add(CabCut(V2(sign * 0.0132f, 0.1938f), 0.00160f, 0.85f))
                // Gracefully tapered teardrop guide nose flanking central drop slot (inner face >= 0.0115m)
                add(CabCut(V2(sign * 0.0133f, 0.1916f), 0.00138f, 0.76f))
                add(CabCut(V2(sign * 0.0136f, 0.1898f), 0.00112f, 0.66f))
                add(CabCut(V2(sign * 0.0140f, 0.1885f), 0.00082f, 0.54f))
            }
            sweep(funnelPts, low = 0.0032f, high = 0.0144f, bevel = 0.48f)
        }

        // 6. Smooth 16-station curved Left Warp Tunnel Roof & sculpted upper cheek fairing
        val warpSteps = 16
        val warpRoofSections = List(warpSteps + 1) { i ->
            val u = i.toFloat() / warpSteps
            val x = -0.0940f + 0.0360f * u
            val yB = 0.2200f - 0.0115f * u + 0.0014f * sin(u * PI.toFloat())
            val yT = 0.2460f - 0.0175f * u + 0.0016f * sin(u * PI.toFloat())
            val zHigh = 0.0178f - 0.0014f * u * u
            val bev = 0.0018f - 0.0003f * u
            CabXSection(x, yB, yT, 0.0118f, zHigh, bev)
        }
        loftX(warpRoofSections)

        val warpCheekPath = List(warpSteps + 1) { i ->
            val u = i.toFloat() / warpSteps
            val x = -0.0940f + 0.0360f * u
            val y = 0.2442f - 0.0176f * u + 0.0016f * sin(u * PI.toFloat())
            val w = 0.0024f - 0.0005f * u * u
            val h = 1.00f - 0.14f * u * u
            CabCut(V2(x, y), w, h)
        }
            sweep(warpCheekPath, low = 0.0002f, high = 0.0174f, bevel = 0.44f)
        }

        // 11c. Right-Shooting Highway (x in [+0.094, +0.192], y in [0.080, 0.430])
        // Inner right-lane metallic divider chute wall (separating LCD / center from right lane)
        sweep(
            listOf(
                CabCut(V2(0.096f, 0.422f), 0.0034f),
                CabCut(V2(0.100f, 0.370f), 0.0036f),
                CabCut(V2(0.104f, 0.310f), 0.0036f),
                CabCut(V2(0.104f, 0.248f), 0.0034f),
                CabCut(V2(0.096f, 0.184f), 0.0032f)
            ),
            low = 0.000f,
            high = 0.0165f,
            bevel = 0.38f
        )

        // Outer curved right-lane metallic chute wall (sweeping gracefully inside the circular portal)
        sweep(
            listOf(
                CabCut(V2(0.118f, 0.430f), 0.0032f),
                CabCut(V2(0.156f, 0.416f), 0.0038f),
                CabCut(V2(0.182f, 0.382f), 0.0040f),
                CabCut(V2(0.191f, 0.326f), 0.0040f),
                CabCut(V2(0.192f, 0.262f), 0.0040f),
                CabCut(V2(0.186f, 0.196f), 0.0038f),
                CabCut(V2(0.172f, 0.142f), 0.0036f),
                CabCut(V2(0.140f, 0.092f), 0.0032f)
            ),
            low = 0.000f,
            high = 0.0165f,
            bevel = 0.38f
        )

        // Sculpted 3D 「鬼」/V-chevron decorative metallic relief rails along the right-shooting highway
        // Kept at low relief z = 0.000..0.0042m so fast right-lane balls ride smoothly over the lane
        val chevronYs = floatArrayOf(0.326f, 0.296f, 0.266f)
        for (cy in chevronYs) {
            sweep(
                listOf(
                    CabCut(V2(0.118f, cy + 0.012f), 0.0022f, 0.85f),
                    CabCut(V2(0.148f, cy - 0.004f), 0.0032f, 1.00f),
                    CabCut(V2(0.178f, cy + 0.012f), 0.0022f, 0.85f)
                ),
                low = 0.000f,
                high = 0.0042f,
                bevel = 0.40f
            )
        }
        // Sculpted flanking horn slash rails framing the 「鬼」 motif along the outer right chute
        sweep(
            listOf(
                CabCut(V2(0.174f, 0.342f), 0.0028f, 0.75f),
                CabCut(V2(0.186f, 0.296f), 0.0036f, 1.00f),
                CabCut(V2(0.174f, 0.248f), 0.0028f, 0.75f)
            ),
            low = 0.004f,
            high = 0.0168f,
            bevel = 0.40f
        )

        // Denchu pocket housing collar flanking (+0.144, 0.228)
        sweep(
            listOf(
                CabCut(V2(0.122f, 0.238f), 0.0024f),
                CabCut(V2(0.122f, 0.220f), 0.0028f),
                CabCut(V2(0.144f, 0.214f), 0.0030f),
                CabCut(V2(0.166f, 0.220f), 0.0028f),
                CabCut(V2(0.166f, 0.238f), 0.0024f)
            ),
            low = 0.000f,
            high = 0.0145f,
            bevel = 0.36f
        )

        // Giant 58 mm Right Attacker recessed receiver surround flanking (+0.126, 0.142)
        sweep(
            listOf(
                CabCut(V2(0.094f, 0.162f), 0.0030f),
                CabCut(V2(0.094f, 0.136f), 0.0034f),
                CabCut(V2(0.126f, 0.130f), 0.0036f),
                CabCut(V2(0.158f, 0.136f), 0.0034f),
                CabCut(V2(0.158f, 0.162f), 0.0030f)
            ),
            low = 0.000f,
            high = 0.0155f,
            bevel = 0.38f
        )
    }

    fun buildThroughGateArchMesh(engine: Engine): MeshData =
        buildThroughGateArchRaw().upload(engine)

    internal fun buildThroughGateArchRaw(): RawMesh = rawMesh {
        // Glowing 3D neon portal arch spanning the Through-Gate at (+0.148, 0.352, z = 0.001..+0.018)
        val cx = 0.148f
        val cy = 0.352f
        val halfSpan = 0.019f

        // Left & right glowing sculpted gate pillars
        for (sign in listOf(-1f, 1f)) {
            val px = cx + sign * halfSpan
            loftY(
                listOf(
                    YSection(cy - 0.009f, px - 0.0034f, px + 0.0034f, 0.0010f, 0.0175f, 0.0012f),
                    YSection(cy, px - 0.0040f, px + 0.0040f, 0.0010f, 0.0180f, 0.0014f),
                    YSection(cy + 0.009f, px - 0.0034f, px + 0.0034f, 0.0010f, 0.0175f, 0.0012f)
                )
            )
            // Pillar apex jewel cap
            boss(V3(px, cy, 0f), 0.0046f, 0.0145f, 0.0182f, sides = 8, bevel = 0.30f)
        }

        // Glowing sculpted overhead arch bridge (z = +0.0130..+0.0180m so 11 mm balls pass cleanly beneath!)
        val bridgeSteps = 10
        val bridgePath = List(bridgeSteps + 1) { i ->
            val t = -1f + 2f * i / bridgeSteps
            val x = cx + t * halfSpan
            val archY = cy + 0.0065f * (1f - t * t)
            CabCut(V2(x, archY), 0.0042f - 0.0008f * abs(t), 1.0f)
        }
        sweep(bridgePath, low = 0.0128f, high = 0.0180f, bevel = 0.42f)

        // Glowing center directional V-crest arrow on top of the gate arch
        diamondGem(cx, cy + 0.007f, 0.0165f, rx = 0.0060f, ry = 0.0045f, depthFront = 0.0020f, depthBack = 0.0018f, uBase = 0.5f)
    }

    fun buildStarVLampMesh(engine: Engine): MeshData =
        buildStarVLampRaw().upload(engine)

    internal fun buildStarVLampRaw(): RawMesh = rawMesh {
        // Sculpted 3D 8-pointed crystal lotus/star V-Lamp at (+0.156, 0.098, z = 0.002..+0.016)
        val cx = 0.156f
        val cy = 0.098f
        val zBack = 0.002f

        // 11d-1. Outer 8-pointed beveled crystal lotus star base (z = 0.002..+0.0105m)
        val starPts = buildList {
            val tips = 8
            for (i in 0 until tips * 2) {
                val angle = (i * PI / tips) + PI / 8.0
                val isTip = i % 2 == 0
                val isMajor = (i / 2) % 2 == 0
                val r = when {
                    !isTip -> 0.0096f
                    isMajor -> 0.0225f
                    else -> 0.0182f
                }
                add(V2(cx + cos(angle).toFloat() * r, cy + sin(angle).toFloat() * r))
            }
        }
        extrudeBeveledPoly(starPts, zBack = zBack, zFront = 0.0105f, bevelXY = 0.0012f, bevelZ = 0.0020f)

        // 11d-2. 8 raised faceted crystal petal ridges radiating from center to each lotus tip
        for (i in 0 until 8) {
            val angle = (i * 2.0 * PI / 8.0) + PI / 8.0
            val isMajor = i % 2 == 0
            val tipR = if (isMajor) 0.0212f else 0.0170f
            val dir = V2(cos(angle).toFloat(), sin(angle).toFloat())
            val side = V2(-dir.y, dir.x)
            val p0 = V3(cx + dir.x * 0.004f, cy + dir.y * 0.004f, 0.0138f)
            val pTip = V3(cx + dir.x * tipR, cy + dir.y * tipR, 0.0092f)
            val pMidL = V3(cx + dir.x * (tipR * 0.56f) + side.x * 0.0044f, cy + dir.y * (tipR * 0.56f) + side.y * 0.0044f, 0.0095f)
            val pMidR = V3(cx + dir.x * (tipR * 0.56f) - side.x * 0.0044f, cy + dir.y * (tipR * 0.56f) - side.y * 0.0044f, 0.0095f)
            val pPeak = V3(cx + dir.x * (tipR * 0.52f), cy + dir.y * (tipR * 0.52f), 0.0140f)
            // Raised faceted diamond petal crystal (strictly outward CCW)
            val uVal = i / 8f
            facetTri(p0, pMidR, pPeak, uVal, 0.5f)
            facetTri(pMidR, pTip, pPeak, uVal, 0.5f)
            facetTri(pTip, pMidL, pPeak, uVal, 0.5f)
            facetTri(pMidL, p0, pPeak, uVal, 0.5f)
        }

        // 11d-3. Center faceted V-Lamp jewel core peaking at z = +0.0160m
        boss(V3(cx, cy, 0f), 0.0085f, 0.0095f, 0.0145f, sides = 8, bevel = 0.30f)
        diamondGem(cx, cy, 0.0138f, rx = 0.0055f, ry = 0.0068f, depthFront = 0.0022f, depthBack = 0.0015f, uBase = 0.5f)
    }

    // -------------------------------------------------------------------------
    // 12. Moving Mechanical Gimmicks (Local Origin 0,0,0)
    //     Denchu Flap, Giant 58 mm Attacker Flap, Dual Shutters, Title Drop Crown
    // -------------------------------------------------------------------------

    fun buildMotorizedDenchuFlapMesh(engine: Engine): MeshData =
        buildMotorizedDenchuFlapRaw().upload(engine)

    internal fun buildMotorizedDenchuFlapRaw(): RawMesh = rawMesh {
        // Local origin (0,0,0), hinged at bottom y = 0; width = 0.036m, height = 0.016m, depth = 0.014m
        // 12a. Bottom hinge barrel along X axis
        cylinderX(cy = 0.0022f, cz = 0.0032f, xMin = -0.0165f, xMax = 0.0165f, r = 0.0022f, segments = 16)

        // 12b. Twin-wing sculpted tulip scoop flaring smoothly outward at top
        loftX(
            listOf(
                CabXSection(-0.0180f, 0.0030f, 0.0160f, 0.0010f, 0.0138f, 0.0016f),
                CabXSection(-0.0130f, 0.0012f, 0.0152f, 0.0005f, 0.0128f, 0.0016f),
                CabXSection(-0.0060f, 0.0004f, 0.0132f, 0.0002f, 0.0112f, 0.0014f),
                CabXSection(0.0000f, 0.0000f, 0.0120f, 0.0000f, 0.0106f, 0.0014f),
                CabXSection(0.0060f, 0.0004f, 0.0132f, 0.0002f, 0.0112f, 0.0014f),
                CabXSection(0.0130f, 0.0012f, 0.0152f, 0.0005f, 0.0128f, 0.0016f),
                CabXSection(0.0180f, 0.0030f, 0.0160f, 0.0010f, 0.0138f, 0.0016f)
            )
        )

        // 12c. Raised twin tulip petal bevel ribs on front face
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0035f, 0.0025f), 0.0016f, 0.85f),
                    CabCut(V2(sign * 0.0105f, 0.0085f), 0.0020f, 1.00f),
                    CabCut(V2(sign * 0.0158f, 0.0145f), 0.0015f, 0.90f)
                ),
                low = 0.0100f,
                high = 0.0140f,
                bevel = 0.42f
            )
        }
    }

    fun buildGiantAttackerFlapMesh(engine: Engine): MeshData =
        buildGiantAttackerFlapRaw().upload(engine)

    internal fun buildGiantAttackerFlapRaw(): RawMesh = rawMesh {
        // Local origin (0,0,0), hinged at bottom y = 0!
        // HUGE 58 mm wide armored crimson-gold scoop door: width = 0.058m, height = 0.020m, depth = 0.015m
        // 12d. Heavy steel bottom hinge axle barrel
        cylinderX(cy = 0.0025f, cz = 0.0035f, xMin = -0.0275f, xMax = 0.0275f, r = 0.0025f, segments = 16)

        // 12e. Main 58 mm wide sculpted beveled armored scoop door body
        loftX(
            listOf(
                CabXSection(-0.0290f, 0.0015f, 0.0185f, 0.0005f, 0.0142f, 0.0018f),
                CabXSection(-0.0245f, 0.0004f, 0.0200f, 0.0000f, 0.0146f, 0.0020f),
                CabXSection(-0.0120f, 0.0000f, 0.0196f, 0.0000f, 0.0126f, 0.0018f),
                CabXSection(0.0000f, 0.0000f, 0.0192f, 0.0000f, 0.0122f, 0.0018f),
                CabXSection(0.0120f, 0.0000f, 0.0196f, 0.0000f, 0.0126f, 0.0018f),
                CabXSection(0.0245f, 0.0004f, 0.0200f, 0.0000f, 0.0146f, 0.0020f),
                CabXSection(0.0290f, 0.0015f, 0.0185f, 0.0005f, 0.0142f, 0.0018f)
            )
        )

        // 12f. Raised metallic directional chevrons (<< >>) flanking center on the armored door face
        for (sign in listOf(-1f, 1f)) {
            for (offset in floatArrayOf(0.0145f, 0.0220f)) {
                sweep(
                    listOf(
                        CabCut(V2(sign * (offset + 0.0038f), 0.0168f), 0.0015f, 0.90f),
                        CabCut(V2(sign * (offset - 0.0015f), 0.0102f), 0.0018f, 1.00f),
                        CabCut(V2(sign * (offset + 0.0038f), 0.0038f), 0.0015f, 0.90f)
                    ),
                    low = 0.0115f,
                    high = 0.0148f,
                    bevel = 0.40f
                )
            }
        }

        // 12g. Prominent sculpted center jewel bar across the middle of the giant 58 mm attacker
        loftX(
            listOf(
                CabXSection(-0.0105f, 0.0068f, 0.0132f, 0.0112f, 0.0144f, 0.0012f),
                CabXSection(-0.0065f, 0.0058f, 0.0142f, 0.0112f, 0.0150f, 0.0014f),
                CabXSection(0.0065f, 0.0058f, 0.0142f, 0.0112f, 0.0150f, 0.0014f),
                CabXSection(0.0105f, 0.0068f, 0.0132f, 0.0112f, 0.0144f, 0.0012f)
            )
        )
    }

    fun buildDualShutterMesh(engine: Engine, isRight: Boolean): MeshData =
        buildDualShutterRaw(isRight).upload(engine)

    internal fun buildDualShutterRaw(isRight: Boolean): RawMesh = rawMesh {
        // Strictly sized forged aerospace half-shutter about local origin (0, 0, 0):
        // x in [-0.042, +0.042] (total closed width <= 0.168 m, 100% INSIDE center LCD frame!),
        // y in [-0.092, +0.092], z in [+0.0045, +0.0085] (strictly BEHIND 11 mm balls & pins,
        // proud only of center LCD at z = 0.0007).
        val dirSign = if (isRight) 1f else -1f // points toward outer edge

        // Complementary 7-point jagged lightning/chevron interlocking inner seam (dx in [-0.004, +0.004])
        val seamPts = listOf(
            Pair(-0.092f, -0.002f),
            Pair(-0.062f, 0.004f),
            Pair(-0.030f, -0.004f),
            Pair(0.000f, 0.004f),
            Pair(0.030f, -0.004f),
            Pair(0.062f, 0.004f),
            Pair(0.092f, -0.002f)
        )

        val shutterPoly = if (!isRight) {
            // Left shutter: straight outer edge at x = -0.042, interlocking jagged seam on +X in [+0.034, +0.042]
            buildList {
                add(V2(-0.042f, -0.092f))
                for ((y, dx) in seamPts) {
                    add(V2(0.038f + dx, y))
                }
                add(V2(-0.042f, 0.092f))
            }
        } else {
            // Right shutter: complementary interlocking jagged seam on -X in [-0.042, -0.034], straight outer edge at x = +0.042
            buildList {
                for ((y, dx) in seamPts.asReversed()) {
                    add(V2(-0.038f + dx, y))
                }
                add(V2(0.042f, -0.092f))
                add(V2(0.042f, 0.092f))
            }
        }

        // 1. Forged stepped metallic base blast-door slab (z = +0.0045..+0.0067m)
        extrudeBeveledPoly(shutterPoly, zBack = 0.0045f, zFront = 0.0067f, bevelXY = 0.0018f, bevelZ = 0.0008f)

        // 2. Stepped mid-tier armored fuselage plate with notched top/bottom aerospace chamfers (z = +0.0062..+0.0075m)
        val innerPlatePoly = listOf(
            V2(dirSign * 0.034f, -0.082f),
            V2(-dirSign * 0.026f, -0.082f),
            V2(-dirSign * 0.031f, -0.058f),
            V2(-dirSign * 0.025f, -0.028f),
            V2(-dirSign * 0.031f, 0.000f),
            V2(-dirSign * 0.025f, 0.028f),
            V2(-dirSign * 0.031f, 0.058f),
            V2(-dirSign * 0.026f, 0.082f),
            V2(dirSign * 0.034f, 0.082f)
        )
        extrudeBeveledPoly(innerPlatePoly, zBack = 0.0062f, zFront = 0.0075f, bevelXY = 0.0015f, bevelZ = 0.00055f)

        // 3. Sharp 3D diagonal aerospace armor ribs catching grazing specular highlights (z = +0.0068..+0.0084m)
        val ribOffsets = floatArrayOf(-0.068f, -0.034f, 0.000f, 0.034f, 0.068f)
        for (ry in ribOffsets) {
            sweep(
                listOf(
                    CabCut(V2(dirSign * 0.034f, (ry + 0.011f).coerceIn(-0.086f, 0.086f)), 0.0032f, 0.88f),
                    CabCut(V2(dirSign * 0.004f, ry), 0.0040f, 1.00f),
                    CabCut(V2(-dirSign * 0.024f, (ry - 0.009f).coerceIn(-0.086f, 0.086f)), 0.0030f, 0.84f)
                ),
                low = 0.0068f,
                high = 0.0084f,
                bevel = 0.44f
            )
        }

        // 4. Forged central interlocking half-chevron V-crest near meeting seam (z = +0.0070..+0.0085m)
        sweep(
            listOf(
                CabCut(V2(dirSign * 0.028f, 0.046f), 0.0036f, 0.88f),
                CabCut(V2(-dirSign * 0.004f, 0.014f), 0.0046f, 1.00f),
                CabCut(V2(-dirSign * 0.028f, -0.016f), 0.0044f, 0.96f),
                CabCut(V2(-dirSign * 0.010f, -0.044f), 0.0034f, 0.85f)
            ),
            low = 0.0070f,
            high = 0.0085f,
            bevel = 0.44f
        )

        // 5. Crisp raised jagged lightning trim rail tracing parallel to the interlocking center seam
        val seamRailPath = seamPts.map { (y, dx) ->
            val sx = if (!isRight) 0.0340f + dx * 0.85f else -0.0340f + dx * 0.85f
            CabCut(V2(sx, y.coerceIn(-0.087f, 0.087f)), 0.0020f, 1.0f)
        }
        sweep(seamRailPath, low = 0.0066f, high = 0.0082f, bevel = 0.44f)

        // 6. Stepped vertical aerospace hinge-stile bolster along outer edge + 4 machined hex rivets
        val outerX = dirSign * 0.0382f
        loftY(
            listOf(
                YSection(-0.090f, outerX - 0.0035f, outerX + 0.0035f, 0.0065f, 0.0084f, 0.0008f),
                YSection(0.090f, outerX - 0.0035f, outerX + 0.0035f, 0.0065f, 0.0084f, 0.0008f)
            )
        )
        for (ry in floatArrayOf(-0.076f, -0.026f, 0.026f, 0.076f)) {
            boss(V3(outerX, ry, 0f), 0.0024f, 0.0074f, 0.0085f, sides = 6, bevel = 0.30f)
        }
    }

    fun buildTitleDropGimmickMesh(engine: Engine): MeshData =
        buildTitleDropGimmickRaw().upload(engine)

    internal fun buildTitleDropGimmickRaw(): RawMesh = rawMesh {
        // Upgraded Multi-Tiered Sculpted 3D Metallic Oni-V Mecha Crown around local origin (0,0,0):
        // Strictly within x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026].
        // Features crisp multi-stepped armor bevel grooves, recessed dark panel-line ribs,
        // segmented twin swept demon-horn crests, layered wing armor plates, and a stepped
        // octagonal diamond jewel core!

        // 12h-1. Deep recessed forged Oni-V structural backing chassis (z = +0.0140..+0.0176m)
        // Provides deep dark shadow troughs between upper stepped armor plates!
        val chassisV = listOf(
            V2(-0.064f, 0.026f),
            V2(-0.044f, 0.028f),
            V2(-0.020f, 0.004f),
            V2(0.000f, -0.012f),
            V2(0.020f, 0.004f),
            V2(0.044f, 0.028f),
            V2(0.064f, 0.026f),
            V2(0.040f, -0.010f),
            V2(0.018f, -0.032f),
            V2(0.000f, -0.0465f),
            V2(-0.018f, -0.032f),
            V2(-0.040f, -0.010f)
        )
        extrudeBeveledPoly(chassisV, zBack = 0.0140f, zFront = 0.0178f, bevelXY = 0.0020f, bevelZ = 0.0014f)

        // 12h-2. Multi-stepped articulated Oni-V armor plates (2 separated segments per arm leaving crisp
        //        recessed dark panel-line bevel grooves between upper cheek, lower jaw & chin fang!)
        for (sign in listOf(-1f, 1f)) {
            // Upper V-arm armored cheek plate (beveled stepped tier z = 0.0168..0.0226m)
            val upperArmPlate = listOf(
                V2(sign * 0.0625f, 0.0245f),
                V2(sign * 0.0455f, 0.0265f),
                V2(sign * 0.0265f, 0.0065f),
                V2(sign * 0.0375f, -0.0055f)
            )
            extrudeBeveledPoly(upperArmPlate, zBack = 0.0168f, zFront = 0.0226f, bevelXY = 0.0016f, bevelZ = 0.0020f)

            // Lower V-arm armored jaw plate (separated by 2.2 mm dark panel-line channel from upper plate!)
            val lowerArmPlate = listOf(
                V2(sign * 0.0345f, -0.0085f),
                V2(sign * 0.0235f, 0.0030f),
                V2(sign * 0.0075f, -0.0145f),
                V2(sign * 0.0125f, -0.0305f)
            )
            extrudeBeveledPoly(lowerArmPlate, zBack = 0.0168f, zFront = 0.0230f, bevelXY = 0.0015f, bevelZ = 0.0022f)

            // Crisp twin-stepped specular armor bevel rails flanking a recessed longitudinal groove on each V-arm
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0585f, 0.0235f), 0.0024f, 0.88f),
                    CabCut(V2(sign * 0.0340f, -0.0015f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.0095f, -0.0265f), 0.0024f, 0.94f)
                ),
                low = 0.0208f,
                high = 0.0248f,
                bevel = 0.45f
            )
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0485f, 0.0245f), 0.0020f, 0.84f),
                    CabCut(V2(sign * 0.0255f, 0.0025f), 0.0024f, 1.00f),
                    CabCut(V2(sign * 0.0065f, -0.0165f), 0.0020f, 0.90f)
                ),
                low = 0.0205f,
                high = 0.0244f,
                bevel = 0.45f
            )

            // Recessed diagonal panel-line ventilation ribs carved across the armor gap
            for (k in 0..2) {
                val t = k / 2f
                val rx = sign * (0.046f - t * 0.026f)
                val ry = 0.012f - t * 0.026f
                sweep(
                    listOf(
                        CabCut(V2(rx - sign * 0.005f, ry + 0.004f), 0.0012f, 1.0f),
                        CabCut(V2(rx + sign * 0.005f, ry - 0.004f), 0.0012f, 0.9f)
                    ),
                    low = 0.0168f,
                    high = 0.0196f,
                    bevel = 0.40f
                )
            }
        }

        // Sharp 4-faceted diamond chin-fang spear point at bottom V apex (y = -0.0470m)
        val chinBaseL = V3(-0.0120f, -0.0245f, 0.0185f)
        val chinBaseR = V3(0.0120f, -0.0245f, 0.0185f)
        val chinRidge = V3(0.0000f, -0.0255f, 0.0252f)
        val chinBack = V3(0.0000f, -0.0255f, 0.0148f)
        val chinTip = V3(0.0000f, -0.0470f, 0.0194f)
        facetTri(chinBaseR, chinRidge, chinTip)
        facetTri(chinRidge, chinBaseL, chinTip)
        facetTri(chinBaseL, chinBack, chinTip)
        facetTri(chinBack, chinBaseR, chinTip)
        facetTri(chinBaseR, chinBack, chinBaseL)
        facetTri(chinBaseR, chinBaseL, chinRidge)

        // 12i. Twin Swept Segmented Demon-Horn Crests + Layered Armor Wing Blades spanning x in [-0.087, +0.087]
        for (sign in listOf(-1f, 1f)) {
            // Swept Oni Demon-Horn Crest curving aggressively up to (+/-0.068, +0.0485)
            val hornPoly = listOf(
                V2(sign * 0.014f, 0.006f),
                V2(sign * 0.026f, 0.026f),
                V2(sign * 0.048f, 0.041f),
                V2(sign * 0.0680f, 0.0485f),
                V2(sign * 0.058f, 0.031f),
                V2(sign * 0.041f, 0.016f),
                V2(sign * 0.022f, 0.000f)
            )
            extrudeBeveledPoly(hornPoly, zBack = 0.0146f, zFront = 0.0230f, bevelXY = 0.0018f, bevelZ = 0.0024f)

            // Razor 45-degree specular dorsal crest spine along the demon horn
            sweep(
                listOf(
                    CabCut(V2(sign * 0.019f, 0.008f), 0.0028f, 0.96f),
                    CabCut(V2(sign * 0.038f, 0.025f), 0.0026f, 1.00f),
                    CabCut(V2(sign * 0.056f, 0.039f), 0.0018f, 0.90f),
                    CabCut(V2(sign * 0.065f, 0.0465f), 0.0010f, 0.72f)
                ),
                low = 0.0202f,
                high = 0.0252f,
                bevel = 0.45f
            )

            // 3 crisp stepped segmented armor collar bands wrapping across each Oni demon horn
            val hornSegs = arrayOf(
                Triple(0.027f, 0.016f, 0.0075f),
                Triple(0.041f, 0.028f, 0.0064f),
                Triple(0.053f, 0.038f, 0.0048f)
            )
            for ((hx, hy, span) in hornSegs) {
                sweep(
                    listOf(
                        CabCut(V2(sign * (hx - span * 0.55f), hy + span * 0.65f), 0.0018f, 0.90f),
                        CabCut(V2(sign * hx, hy), 0.0022f, 1.00f),
                        CabCut(V2(sign * (hx + span * 0.55f), hy - span * 0.65f), 0.0018f, 0.90f)
                    ),
                    low = 0.0198f,
                    high = 0.0244f,
                    bevel = 0.42f
                )
            }

            // Primary upper layered mecha armor wing blade reaching x = +/-0.0870m
            val upperWing = listOf(
                V2(sign * 0.030f, 0.004f),
                V2(sign * 0.062f, 0.018f),
                V2(sign * 0.0870f, 0.008f),
                V2(sign * 0.072f, -0.004f),
                V2(sign * 0.040f, -0.006f)
            )
            extrudeBeveledPoly(upperWing, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0018f, bevelZ = 0.0022f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.036f, 0.004f), 0.0024f, 0.95f),
                    CabCut(V2(sign * 0.063f, 0.011f), 0.0026f, 1.00f),
                    CabCut(V2(sign * 0.083f, 0.006f), 0.0013f, 0.72f)
                ),
                low = 0.0194f,
                high = 0.0238f,
                bevel = 0.45f
            )

            // Secondary lower swept armor fang blade reaching x = +/-0.0790m
            val lowerWing = listOf(
                V2(sign * 0.024f, -0.016f),
                V2(sign * 0.056f, -0.014f),
                V2(sign * 0.0790f, -0.010f),
                V2(sign * 0.062f, -0.026f),
                V2(sign * 0.028f, -0.026f)
            )
            extrudeBeveledPoly(lowerWing, zBack = 0.0140f, zFront = 0.0210f, bevelXY = 0.0016f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.028f, -0.020f), 0.0020f, 0.90f),
                    CabCut(V2(sign * 0.056f, -0.020f), 0.0022f, 1.00f),
                    CabCut(V2(sign * 0.075f, -0.013f), 0.0012f, 0.72f)
                ),
                low = 0.0188f,
                high = 0.0228f,
                bevel = 0.44f
            )
        }

        // 12j. Stepped Octagonal Diamond Jewel Core at (0, -0.005) peaking cleanly at z = +0.0260m
        val jewelCy = -0.0050f
        // Tier 1: Heavy armored outer octagonal crown socket
        boss(V3(0f, jewelCy, 0f), 0.0202f, 0.0144f, 0.0214f, sides = 8, bevel = 0.28f)
        // 4 diagonal armor claw clasps gripping the octagonal jewel housing
        for (i in 0 until 4) {
            val a = (i * 90.0 + 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0138f, jewelCy + s * 0.0138f), 0.0022f, 1.00f),
                    CabCut(V2(c * 0.0222f, jewelCy + s * 0.0222f), 0.0026f, 0.85f)
                ),
                low = 0.0186f,
                high = 0.0238f,
                bevel = 0.42f
            )
        }
        // Tier 2: Mid stepped octagonal crystal gallery bezel
        boss(V3(0f, jewelCy, 0f), 0.0154f, 0.0192f, 0.0232f, sides = 8, bevel = 0.30f)

        // Tier 3: Stepped Octagonal Cut Diamond Jewel Core (girdle -> 8 crown bevels -> stepped table -> apex star)
        val rGirdle = 0.0124f
        val rCrown = 0.0086f
        val rTable = 0.0052f
        val zGirdleBot = 0.0214f
        val zGirdleTop = 0.0228f
        val zCrown = 0.0246f
        val zTable = 0.0254f
        val zApex = 0.0260f
        val girdleBot = Array(8) { i ->
            val a = (i * 45.0 + 22.5) * PI / 180.0
            V3(cos(a).toFloat() * rGirdle, jewelCy + sin(a).toFloat() * rGirdle, zGirdleBot)
        }
        val girdleTop = Array(8) { i -> girdleBot[i].copy(z = zGirdleTop) }
        val crownRing = Array(8) { i ->
            val a = (i * 45.0 + 22.5) * PI / 180.0
            V3(cos(a).toFloat() * rCrown, jewelCy + sin(a).toFloat() * rCrown, zCrown)
        }
        val tableRing = Array(8) { i ->
            val a = (i * 45.0 + 22.5) * PI / 180.0
            V3(cos(a).toFloat() * rTable, jewelCy + sin(a).toFloat() * rTable, zTable)
        }
        val jewelApex = V3(0f, jewelCy, zApex)
        val jewelBot = V3(0f, jewelCy, zGirdleBot)
        for (i in 0 until 8) {
            val j = (i + 1) % 8
            val u0 = i / 8f
            val u1 = (i + 1) / 8f
            facetQuad(girdleBot[i], girdleBot[j], girdleTop[j], girdleTop[i], u0, 0f, u1, 0.25f)
            facetQuad(girdleTop[i], girdleTop[j], crownRing[j], crownRing[i], u0, 0.25f, u1, 0.60f)
            facetQuad(crownRing[i], crownRing[j], tableRing[j], tableRing[i], u0, 0.60f, u1, 0.85f)
            facetTri(tableRing[i], tableRing[j], jewelApex, 0.5f, 1.0f)
            // Seal bottom face of cut diamond core inside Tier 2 bezel for watertight 2-manifold geometry
            facetTri(girdleBot[j], girdleBot[i], jewelBot, 0.5f, 0.0f)
        }
    }

    // -------------------------------------------------------------------------
    // 13. Crisp Circular Tempered Front Glass Disc
    // -------------------------------------------------------------------------

    fun buildCircularFrontGlassMesh(engine: Engine): MeshData =
        buildCircularFrontGlassRaw().upload(engine)

    internal fun buildCircularFrontGlassRaw(): RawMesh = rawMesh {
        val segments = 96
        val radius = 0.211f
        val z = 0.028f
        val n = V3(0f, 0f, 1f)
        val centerIdx = vertex(V3(PORTAL_CX, PORTAL_CY, z), n, 0.5f, 0.5f)
        val ring = IntArray(segments) { i ->
            val angle = 2.0 * PI * i / segments
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            vertex(
                V3(PORTAL_CX + radius * c, PORTAL_CY + radius * s, z),
                n,
                0.5f + 0.5f * c,
                0.5f + 0.5f * s
            )
        }
        for (i in 0 until segments) {
            triangle(centerIdx, ring[i], ring[(i + 1) % segments])
        }
    }

    // -------------------------------------------------------------------------
    // 14. Tokyo Pachinko Parlor Island Side Dividers & Overhead Header Beam
    // -------------------------------------------------------------------------

    fun buildParlorIslandFrameMesh(engine: Engine): MeshData =
        buildParlorIslandFrameRaw().upload(engine)

    internal fun buildParlorIslandFrameRaw(): RawMesh = rawMesh {
        // 14a. Rear dark island backplane baffle behind cabinet & lower fascia (y down to -0.410m, zero shadow leaks!)
        beveledBox(-0.318f, 0.318f, -0.410f, 0.588f, -0.070f, -0.063f, bevel = 0.0014f)

        // 14b. Flanking Japanese pachinko parlor island side dividers (パチンコ島の隣台仕切りパネル)
        // Left: x in [-0.318, -0.264], Right: x in [+0.264, +0.318], y in [-0.410, +0.575], z in [-0.070, +0.068]
        for (sign in listOf(-1f, 1f)) {
            val xInner = sign * 0.264f
            val xOuter = sign * 0.318f

            // Main structural island divider stanchion column framing both upper cabinet & lower ball-tray fascia
            beveledBox(xInner, xOuter, -0.410f, 0.575f, -0.066f, 0.036f, bevel = 0.0028f)

            // Recessed inner cabinet-bay trim flange (frames the 4 mm cabinet reveal all the way to y = -0.402m)
            beveledBox(sign * 0.264f, sign * 0.275f, -0.402f, 0.562f, 0.020f, 0.044f, bevel = 0.0016f)

            // Sleek swept beveled vertical privacy glass-divider fin (隣台仕切りパネル) extending down to y = -0.398m
            loftY(
                listOf(
                    YSection(-0.398f, sign * 0.294f, sign * 0.308f, 0.028f, 0.044f, 0.0020f),
                    YSection(-0.345f, sign * 0.294f, sign * 0.308f, 0.028f, 0.062f, 0.0025f),
                    YSection(-0.270f, sign * 0.294f, sign * 0.308f, 0.028f, 0.068f, 0.0028f),
                    YSection(0.495f, sign * 0.294f, sign * 0.308f, 0.028f, 0.068f, 0.0028f),
                    YSection(0.542f, sign * 0.294f, sign * 0.308f, 0.028f, 0.060f, 0.0025f),
                    YSection(0.570f, sign * 0.294f, sign * 0.308f, 0.028f, 0.044f, 0.0020f)
                )
            )

            // 4 machined metallic divider clamp brackets anchoring the full-height privacy blade
            for (cy in floatArrayOf(-0.345f, -0.155f, 0.185f, 0.485f)) {
                beveledBox(
                    sign * 0.288f,
                    sign * 0.314f,
                    cy - 0.015f,
                    cy + 0.015f,
                    0.030f,
                    0.050f,
                    bevel = 0.0018f
                )
            }

            // Sleek inter-machine smart-pachinko card unit (サンド) front fascia relief + lower dispenser module
            beveledBox(sign * 0.269f, sign * 0.290f, -0.378f, 0.388f, 0.032f, 0.046f, bevel = 0.0020f)
            // Card-reader / IC-coin bezel bay accent inside the upper fascia
            beveledBox(sign * 0.273f, sign * 0.287f, 0.062f, 0.238f, 0.043f, 0.050f, bevel = 0.0014f)
            // Lower card-return / cash-bay recess trim on the smart-pachinko sandwich unit
            beveledBox(sign * 0.273f, sign * 0.287f, -0.348f, -0.258f, 0.043f, 0.050f, bevel = 0.0014f)
            // Horizontal architectural accent bands across the full-height stanchion face
            for (by in floatArrayOf(-0.365f, -0.244f, -0.125f, 0.018f, 0.328f, 0.440f)) {
                beveledBox(
                    sign * 0.266f,
                    sign * 0.292f,
                    by - 0.0045f,
                    by + 0.0045f,
                    0.034f,
                    0.048f,
                    bevel = 0.0010f
                )
            }
        }

        // 14c. Overhead island header beam connecting left & right dividers (y in [+0.558, +0.588])
        beveledBox(-0.318f, 0.318f, 0.558f, 0.588f, -0.068f, 0.044f, bevel = 0.0028f)
        // Forward-stepped parlor cornice visor overhang
        beveledBox(-0.316f, 0.316f, 0.562f, 0.586f, 0.038f, 0.056f, bevel = 0.0022f)
        // Central data-counter / call-lamp mounting plinth (データカウンタ台座)
        loftX(
            listOf(
                CabXSection(-0.128f, 0.564f, 0.586f, 0.048f, 0.056f, 0.0020f),
                CabXSection(-0.106f, 0.563f, 0.587f, 0.048f, 0.064f, 0.0024f),
                CabXSection(0.106f, 0.563f, 0.587f, 0.048f, 0.064f, 0.0024f),
                CabXSection(0.128f, 0.564f, 0.586f, 0.048f, 0.056f, 0.0020f)
            )
        )

        // 14d. Low-profile parlor base counter sill grounding the entire lower fascia at y in [-0.410, -0.398]
        beveledBox(-0.318f, 0.318f, -0.410f, -0.398f, -0.068f, 0.072f, bevel = 0.0018f)
    }

    // -------------------------------------------------------------------------
    // 15. Razor-Sharp 3D Elongated Diamond/Star Spark Crystal (Local Origin 0,0,0)
    // -------------------------------------------------------------------------

    fun buildSparkShardMesh(engine: Engine): MeshData =
        buildSparkShardRaw().upload(engine)

    internal fun buildSparkShardRaw(): RawMesh = rawMesh {
        // Double-sided watertight 16-facet 3D elongated 4-point star spark crystal about (0, 0, 0):
        // exact length = 0.0110 m (X in [-0.0055, +0.0055]),
        // exact width  = 0.0034 m (Y in [-0.0017, +0.0017]),
        // exact thickness = 0.0022 m (Z in [-0.0011, +0.0011]).
        val halfLen = 0.0055f
        val halfWid = 0.0017f
        val halfThick = 0.0011f
        val waistX = 0.00135f
        val waistY = 0.00050f

        val apexF = V3(0f, 0f, halfThick)
        val apexB = V3(0f, 0f, -halfThick)
        // Strictly CCW 8-vertex 4-point star belt in the Z = 0 plane
        val belt = arrayOf(
            V3(halfLen, 0f, 0f),
            V3(waistX, waistY, 0f),
            V3(0f, halfWid, 0f),
            V3(-waistX, waistY, 0f),
            V3(-halfLen, 0f, 0f),
            V3(-waistX, -waistY, 0f),
            V3(0f, -halfWid, 0f),
            V3(waistX, -waistY, 0f)
        )
        val beltUv = arrayOf(
            V2(1.0f, 0.5f),
            V2(0.62f, 0.65f),
            V2(0.5f, 1.0f),
            V2(0.38f, 0.65f),
            V2(0.0f, 0.5f),
            V2(0.38f, 0.35f),
            V2(0.5f, 0.0f),
            V2(0.62f, 0.35f)
        )

        for (i in 0 until 8) {
            val j = (i + 1) % 8
            val a = belt[i]
            val b = belt[j]
            val uva = beltUv[i]
            val uvb = beltUv[j]

            // Front (+Z) razor facet
            val nf = (b - a).cross(apexF - a).unit()
            triangle(
                vertex(a, nf, uva.x, uva.y),
                vertex(b, nf, uvb.x, uvb.y),
                vertex(apexF, nf, 0.5f, 0.5f)
            )

            // Back (-Z) razor facet (double-sided full 3D visibility from every angle)
            val nb = (a - b).cross(apexB - b).unit()
            triangle(
                vertex(b, nb, uvb.x, uvb.y),
                vertex(a, nb, uva.x, uva.y),
                vertex(apexB, nb, 0.5f, 0.5f)
            )
        }
    }

    // -------------------------------------------------------------------------
    // 16. Real 3D Physical Japanese Pachinko Upper Ball Tray (上皿) — 60-Ball Full-Width HCP Pile
    //     x in [-0.204, +0.204], y in [-0.246, -0.194], z in [+0.025, +0.128]
    // -------------------------------------------------------------------------

    /**
     * Curved Japanese pachinko Upper Ball Tray (上皿) tuned for **60 organically close-packed
     * FULL-WIDTH 11.0 mm chrome steel balls (r = 5.5 mm)** arranged in 3 dense tetrahedral HCP
     * staggered rows (`24 + 23 + 13 = 60` balls, tight `12.2 mm` pitch spanning `x in [-0.1550, +0.1256]`):
     * - Row 0 (front-bottom, 24 balls, `i = 0..23`): `col = 23 - i`, `x = -0.1550f + col * 0.0122f`, `z = 0.10820f`
     * - Row 1 (rear-bottom, 23 balls, `i = 24..46`): `col = 22 - (i - 24)`, `x = -0.1550f + (col + 0.5f) * 0.0122f`, `z = 0.09763f`
     * - Row 2 (upper-mound, 13 balls, `i = 47..59`): `col = 12 - (i - 47)`, `x = -0.1550f + (col + 9.5f) * 0.0122f`, `z = 0.10468f`, `y += 0.00996f`
     * - Sloped floor baseline: `tSlope = ((x + 0.175f) / 0.330f).coerceIn(0f, 1f)`, `yBase = -0.2194f - 0.0024f * tSlope`
     */
    fun buildUpperBallTrayMesh(engine: Engine): MeshData =
        buildUpperBallTrayRaw().upload(engine)

    internal fun buildUpperBallTrayRaw(): RawMesh = rawMesh {
        // Ergonomic curved Upper Ball Tray (上皿) with lowered opaque metallic front lip (y_top ~ -0.222)
        // and clean flush-blended end-cheeks (zero floating stub on left edge!) so 60 mirror-chrome steel balls
        // (3 dense tetrahedral HCP staggered rows: 24 + 23 + 13, r = 0.0055 m, 12.2 mm tight pitch spanning
        // FULL-WIDTH x in [-0.1550, +0.1256]) gleam organically behind the smoked crystal acrylic guard rail!
        fun zFrontHull(x: Float): Float {
            val nx = (x / 0.204f).coerceIn(-1f, 1f)
            return 0.1260f - 0.0028f * nx * nx
        }

        fun yFloorAt(x: Float): Float {
            // Sloped inner channel floor sloping smoothly toward right launch feeder (+X)
            val t = ((x + 0.175f) / 0.330f).coerceIn(0f, 1f)
            return -0.2266f - 0.0024f * t // -0.2266 at left -> -0.2290 at right
        }

        // 16a. Main curved tray basin: smooth wide sloped ball bed (+Y) & sculpted ergonomic under-belly (-Y)
        // Convention: col increases along +X, row increases along -Z -> (+X) x (-Z) = +Y strictly outward!
        // Non-uniform Z stations concentrate tessellation across the wide ball channel [0.088..0.118]
        // so zero triangulated floor chord can ever rise toward Row 1 (z = 0.09763) or Row 0 (z = 0.10820).
        val cols = 29
        val vZStops = floatArrayOf(0.00f, 0.07f, 0.14f, 0.22f, 0.30f, 0.38f, 0.50f, 0.66f, 0.83f, 1.00f)
        val rows = vZStops.size
        val floorTop = Array(rows) { Array(cols) { V3.ZERO } }
        val floorBot = Array(rows) { Array(cols) { V3.ZERO } }
        for (c in 0 until cols) {
            val u = c.toFloat() / (cols - 1)
            val x = -0.204f + u * 0.408f
            val nx = x / 0.204f
            val zF = zFrontHull(x)
            val zB = 0.0250f
            val yBase = yFloorAt(x)
            for (r in 0 until rows) {
                val v = vZStops[r] // 0 = front apron, 1 = rear cabinet bulkhead
                val z = zF * (1f - v) + zB * v
                // Wide flat-cradled 3-row chrome ball zone across z in [0.088, 0.116]
                val inBallZone = smoothstep(0.084f, 0.091f, z) * (1f - smoothstep(0.114f, 0.120f, z))
                val rearRise = smoothstep(0.084f, 0.044f, z) * 0.0085f
                val yTop = (yBase - 0.0005f * inBallZone + rearRise).coerceIn(-0.2298f, -0.2170f)

                // Sleek curved outer under-belly peaking downward to y = -0.2455 at center front-mid
                val bellyX = 1f - 0.62f * nx * nx
                val bellyZ = sin((1f - v) * PI.toFloat()).coerceAtLeast(0f).pow(0.65f)
                val yBot = (-0.2355f - 0.0100f * bellyX * (0.30f + 0.70f * bellyZ)).coerceIn(-0.2455f, yTop - 0.0056f)
                floorTop[r][c] = V3(x, yTop, z)
                floorBot[r][c] = V3(x, yBot, z)
            }
        }
        sculptedShell(floorTop, floorBot, smoothFront = true)

        // 16b. Rear angled inner back-wall chute guiding payout balls cleanly behind Row 1 (z <= 0.0840;
        //      Row 1 rear surface = 0.09213 m -> >= +8.1 mm guaranteed rear clearance!)
        val backCols = 23
        val backRows = 5
        val rearFront = Array(backRows) { Array(backCols) { V3.ZERO } }
        val rearBack = Array(backRows) { Array(backCols) { V3.ZERO } }
        for (c in 0 until backCols) {
            val u = c.toFloat() / (backCols - 1)
            val x = -0.196f + u * 0.392f
            val yLow = yFloorAt(x) + 0.0018f
            // Tuck cleanly under white lower armor & rotary handle bezel (y <= -0.194)
            val yHigh = if (x > 0.11f) -0.199f else -0.194f
            for (r in 0 until backRows) {
                val v = r.toFloat() / (backRows - 1)
                val y = yLow + (yHigh - yLow) * v
                // Smooth concave chute sweep from z = 0.0840 at floor back to z = 0.0480 at top
                val zf = 0.0840f - 0.0360f * v.pow(0.85f)
                val zb = 0.0250f
                rearFront[r][c] = V3(x, y, zf)
                rearBack[r][c] = V3(x, y, zb)
            }
        }
        sculptedShell(rearFront, rearBack, smoothFront = true)

        // 16c. Lowered sleek metallic front retaining lip wall (y_top ~ -0.2225 across full 60-ball channel!)
        // Inner face stays >= 0.1190 across ALL 60 balls (Row 0 front surface = 0.1137 m -> >= +5.3 mm gap!)
        val lipCols = 29
        val lipRows = 5
        val lipFront = Array(lipRows) { Array(lipCols) { V3.ZERO } }
        val lipBack = Array(lipRows) { Array(lipCols) { V3.ZERO } }
        for (c in 0 until lipCols) {
            val u = c.toFloat() / (lipCols - 1)
            val x = -0.204f + u * 0.408f
            val nx = x / 0.204f
            val zOutBase = zFrontHull(x)
            val zInBase = zOutBase - 0.0046f
            val yBot = -0.2368f + 0.0032f * nx * nx
            // Lowered opaque lip: -0.2226 at center rising softly to -0.2206 at far flanks (cradles clear guard!)
            val yTop = -0.2226f + 0.0020f * nx * nx
            for (r in 0 until lipRows) {
                val v = r.toFloat() / (lipRows - 1)
                val y = yBot + (yTop - yBot) * v
                val swell = sin(v * PI.toFloat()).coerceAtLeast(0f) * 0.0012f
                val topRoll = smoothstep(0.75f, 1.0f, v) * 0.0009f
                val zf = (zOutBase + swell - topRoll).coerceAtMost(0.1272f)
                val zb = zInBase + smoothstep(0.78f, 1.0f, v) * 0.0005f
                lipFront[r][c] = V3(x, y, zf)
                lipBack[r][c] = V3(x, y, zb)
            }
        }
        sculptedShell(lipFront, lipBack, smoothFront = true)

        // 16d. Flush-integrated chrome mounting clips at the left & right ends of the crystal guard rail
        // Positioned strictly OUTSIDE the full-width 60-ball channel (x = -0.183 and x = +0.161) so ZERO balls are occluded!
        for (cx in floatArrayOf(-0.183f, 0.161f)) {
            val zClip = zFrontHull(cx) - 0.0018f
            beveledBox(cx - 0.0055f, cx + 0.0055f, -0.2255f, -0.2005f, zClip - 0.0044f, zClip + 0.0012f, bevel = 0.0010f)
        }

        // 16e. Flush-blended Left & Right Side Containment Cheeks (smoothly tapered outer profile so ZERO
        //      shelf or stub ever juts out at the far-left edge!)
        for (sign in listOf(-1f, 1f)) {
            val xIn = sign * 0.178f
            val xMid = sign * 0.194f
            val xOut = sign * 0.204f
            val yCheekTop = if (sign > 0f) -0.200f else -0.198f

            val cheekSections = if (sign < 0f) {
                listOf(
                    CabXSection(xOut, -0.236f, yCheekTop - 0.007f, 0.0250f, 0.1180f, 0.0028f),
                    CabXSection(xMid, -0.238f, yCheekTop, 0.0250f, 0.1212f, 0.0024f),
                    CabXSection(xIn, -0.236f, yCheekTop - 0.002f, 0.0250f, 0.1180f, 0.0022f)
                )
            } else {
                listOf(
                    CabXSection(xIn, -0.236f, yCheekTop - 0.002f, 0.0250f, 0.1180f, 0.0022f),
                    CabXSection(xMid, -0.238f, yCheekTop, 0.0250f, 0.1212f, 0.0024f),
                    CabXSection(xOut, -0.236f, yCheekTop - 0.007f, 0.0250f, 0.1180f, 0.0028f)
                )
            }
            loftX(cheekSections)

            // Under-tray structural support gussets anchoring cantilevered tray to lower cabinet
            val gussetX = sign * 0.162f
            beveledBox(gussetX - 0.008f, gussetX + 0.008f, -0.2450f, -0.2330f, 0.0250f, 0.0980f, bevel = 0.0016f)
        }

        // 16f. Authentic functional upper-tray hardware details:
        // Left payout ball dispenser hood (cleanly tucked at y <= -0.196, behind ball channel z <= 0.082)
        loftX(
            listOf(
                CabXSection(-0.184f, -0.208f, -0.196f, 0.044f, 0.082f, 0.0018f),
                CabXSection(-0.146f, -0.210f, -0.198f, 0.044f, 0.080f, 0.0018f)
            )
        )
        // Right launch feeder throat collar (x in [+0.152, +0.184], safely clear of rightmost ball surface +0.1311!)
        loftX(
            listOf(
                CabXSection(0.152f, -0.226f, -0.205f, 0.072f, 0.114f, 0.0018f),
                CabXSection(0.184f, -0.227f, -0.202f, 0.064f, 0.116f, 0.0020f)
            )
        )
        // Left-front chrome ball-eject release slider tab mounted below the lowered lip on the tray apron
        beveledBox(-0.132f, -0.094f, -0.2365f, -0.2265f, 0.1195f, 0.1268f, bevel = 0.0015f)
    }

    // -------------------------------------------------------------------------
    // 16b. Curved Smoked Translucent Crystal Acrylic Upper Tray Guard Rail
    //      x in [-0.178, +0.156], y in [-0.223, -0.200], z in [+0.117, +0.124]
    // -------------------------------------------------------------------------

    fun buildUpperTrayClearGuardMesh(engine: Engine): MeshData =
        buildUpperTrayClearGuardRaw().upload(engine)

    internal fun buildUpperTrayClearGuardRaw(): RawMesh = rawMesh {
        // Curved sleek crystal acrylic guard rail sitting cleanly in front of ALL 60 tightly packed tray balls
        // (Row 0 front-most surface = 0.1137 m; guard inner face >= 0.1178 m -> >= +4.1 mm guaranteed gap!).
        // Wide crystal window x in [-0.178, +0.156], y in [-0.2230, -0.2005] frames ALL 3 rows (24 + 23 + 13)!
        val xMin = -0.178f
        val xMax = 0.156f
        val xMid = (xMin + xMax) * 0.5f // -0.011f
        val halfSpan = (xMax - xMin) * 0.5f // 0.167f

        val cols = 29
        val rows = 7
        val front = Array(rows) { Array(cols) { V3.ZERO } }
        val back = Array(rows) { Array(cols) { V3.ZERO } }

        // Vertical profile fractions along y in [-0.2230, -0.2005] with crisp upper crystal bevel crown
        val vStops = floatArrayOf(0.00f, 0.14f, 0.45f, 0.62f, 0.84f, 0.94f, 1.00f)
        // Subtle horizontal optical refraction flute & top chamfer taper
        val zOutDelta = floatArrayOf(-0.0005f, 0.0000f, 0.0003f, 0.0000f, 0.0001f, -0.0004f, -0.0012f)
        val zInDelta = floatArrayOf(0.0003f, 0.0000f, 0.0001f, 0.0000f, 0.0000f, 0.0004f, 0.0010f)

        for (c in 0 until cols) {
            val u = c.toFloat() / (cols - 1)
            val x = xMin + (xMax - xMin) * u
            val nx = ((x - xMid) / halfSpan).coerceIn(-1f, 1f)
            // Gentle forward bow matching the curved upper ball tray apron across full width
            val zOutBase = 0.1236f - 0.0022f * nx * nx
            val zInBase = zOutBase - 0.0036f // 3.6 mm thick molded crystal acrylic (>= 0.1178 everywhere!)
            val yBot = -0.2230f
            // Gentle ergonomic crown rise toward the flanks, peaking cleanly at -0.2005
            val yTop = -0.2022f + 0.0017f * nx * nx

            for (r in 0 until rows) {
                val t = vStops[r]
                val y = yBot + (yTop - yBot) * t
                val zf = (zOutBase + zOutDelta[r]).coerceIn(0.1190f, 0.1240f)
                val zb = (zInBase + zInDelta[r]).coerceIn(0.1174f, zf - 0.0012f)
                front[r][c] = V3(x, y, zf)
                back[r][c] = V3(x, y, zb)
            }
        }
        sculptedShell(front, back, smoothFront = true)
    }

    // -------------------------------------------------------------------------
    // 16b2. Upper Ball Tray Track Contact-Shadow Twin-Rail V-Groove Rail
    //       Seated cleanly along the sloped upper ball tray deck directly beneath
    //       Row 1 (z = 0.09864) and Row 0 (z = 0.10860) chrome steel balls with
    //       guaranteed clearance above the tray floor (zero z-fighting) and below
    //       all 78 balls (even at max launch jiggle + jitter) & clear acrylic guard!
    //       Rendered in obsidian-gunmetal (`cabinetChassisObsidian`) to ground every ball.
    // -------------------------------------------------------------------------

    fun buildUpperTrayBallTrackAoMesh(engine: Engine): MeshData =
        buildUpperTrayBallTrackAoRaw().upload(engine)

    internal fun buildUpperTrayBallTrackAoRaw(): RawMesh = rawMesh {
        // Full ball-channel span x in [-0.1700, +0.1480] (strictly inside left cheek -0.178 & right feeder +0.152)
        // Z span [0.0906, 0.1164] (strictly clear of rear chute 0.0840, clear guard 0.1174, front lip 0.1190)
        // Follows the exact upper-tray slope dy(x) = -0.0024 * ((x + 0.175) / 0.330).coerceIn(0, 1)
        val xStations = floatArrayOf(
            -0.1700f, -0.1680f, -0.1500f, -0.1200f, -0.0900f, -0.0600f, -0.0300f,
            0.0000f, 0.0300f, 0.0600f, 0.0900f, 0.1200f, 0.1460f, 0.1480f
        )
        // Cross-section Z stops in STRICTLY DESCENDING order so (+X) x (-Z) = +Y strictly outward in sculptedShell!
        // Twin V-grooves centered right under Row 0 (z = 0.10860) & Row 1 (z = 0.09864) + center divider spine + front shadow lip!
        val zStops = floatArrayOf(
            0.11640f, // 0: front shadow-lip outer skirt
            0.11520f, // 1: front shadow-lip outer crown
            0.11390f, // 2: front shadow-lip inner crown
            0.11180f, // 3: Row 0 front V-rail upper slope
            0.11000f, // 4: Row 0 front V-rail lower shoulder
            0.10860f, // 5: Row 0 V-groove contact-shadow trough center
            0.10720f, // 6: Row 0 rear V-rail lower shoulder
            0.10540f, // 7: Row 0 rear V-rail upper slope
            0.10400f, // 8: central twin-row divider spine front crest
            0.10320f, // 9: central twin-row divider spine rear crest
            0.10190f, // 10: Row 1 front V-rail upper slope
            0.10010f, // 11: Row 1 front V-rail lower shoulder
            0.09864f, // 12: Row 1 V-groove contact-shadow trough center
            0.09720f, // 13: Row 1 rear V-rail lower shoulder
            0.09540f, // 14: Row 1 rear V-rail upper slope
            0.09320f, // 15: rear guide-rail inner crown
            0.09200f, // 16: rear guide-rail outer crown
            0.09060f  // 17: rear guide-rail outer skirt
        )
        // Height above base yFloorRef = -0.22645f + dy(x) (tray floor sits at -0.22710.. -0.22674 + dy -> >= +0.29 mm clear!)
        // Resting ball south pole is at -0.22490f + dy (max jiggle -0.22560f + dy) -> >= +0.45 mm ball clearance everywhere!
        val yBaseRef = -0.22645f
        val topOffsets = floatArrayOf(
            0.00055f, // 0: front outer beveled lip edge (-0.22590)
            0.00280f, // 1: front shadow-lip crest (-0.22365; below clear guard -0.2230!)
            0.00280f, // 2: front shadow-lip inner crest (-0.22365)
            0.00100f, // 3: Row 0 front V-slope (-0.22545)
            0.00050f, // 4: Row 0 lower V-shoulder (-0.22595)
            0.00040f, // 5: Row 0 V-groove trough (-0.22605)
            0.00050f, // 6: Row 0 rear lower V-shoulder (-0.22595)
            0.00100f, // 7: Row 0 rear V-slope (-0.22545)
            0.00248f, // 8: central divider spine crest (-0.22397; >= +0.42 mm clear even at max jiggle!)
            0.00248f, // 9: central divider spine crest (-0.22397)
            0.00100f, // 10: Row 1 front V-slope (-0.22545)
            0.00050f, // 11: Row 1 lower V-shoulder (-0.22595)
            0.00040f, // 12: Row 1 V-groove trough (-0.22605)
            0.00050f, // 13: Row 1 rear lower V-shoulder (-0.22595)
            0.00100f, // 14: Row 1 rear V-slope (-0.22545)
            0.00230f, // 15: rear guide-rail crest (-0.22415)
            0.00230f, // 16: rear guide-rail crest (-0.22415)
            0.00055f  // 17: rear outer beveled skirt (-0.22590)
        )

        val cols = xStations.size
        val rows = zStops.size
        val topGrid = Array(rows) { Array(cols) { V3.ZERO } }
        val botGrid = Array(rows) { Array(cols) { V3.ZERO } }

        for (c in 0 until cols) {
            val x = xStations[c]
            val tSlope = ((x + 0.175f) / 0.330f).coerceIn(0f, 1f)
            val dy = -0.0024f * tSlope
            val yBot = yBaseRef + dy
            // Subtle CNC chamfer taper at the two terminal end-noses (c == 0 and c == cols - 1)
            val endScale = if (c == 0 || c == cols - 1) 0.42f else 1.0f
            for (r in 0 until rows) {
                val z = zStops[r]
                val h = max(0.00036f, topOffsets[r] * endScale)
                topGrid[r][c] = V3(x, yBot + h, z)
                botGrid[r][c] = V3(x, yBot, z)
            }
        }
        sculptedShell(topGrid, botGrid, smoothFront = false)
    }

    // -------------------------------------------------------------------------
    // 16c. Real Japanese Pachinko Lower Cabinet Fascia & Lower Ball Tray (下皿)
    //      x in [-0.258, +0.258], y in [-0.395, -0.240], z in [-0.045, +0.105]
    // -------------------------------------------------------------------------

    fun buildLowerBallTrayAndFasciaMesh(engine: Engine): MeshData =
        buildLowerBallTrayAndFasciaRaw().upload(engine)

    internal fun buildLowerBallTrayAndFasciaRaw(): RawMesh = rawMesh {
        // 1. Solid armored lower cabinet chassis bulkhead (seals 100% of frame down to y = -0.395, ZERO void!)
        beveledBox(-0.258f, 0.258f, -0.395f, -0.240f, -0.045f, 0.036f, bevel = 0.0030f)

        // Seamless upper fascia transition collar tucked cleanly beneath upper skirt & upper tray under-belly
        beveledBox(-0.258f, 0.258f, -0.256f, -0.246f, 0.026f, 0.046f, bevel = 0.0016f)

        // Heavy contoured bottom armored chin plinth / valence skirt (y in [-0.395, -0.368], z up to +0.070)
        loftX(
            listOf(
                CabXSection(-0.258f, -0.395f, -0.370f, 0.028f, 0.056f, 0.0028f),
                CabXSection(-0.220f, -0.395f, -0.368f, 0.028f, 0.066f, 0.0030f),
                CabXSection(-0.140f, -0.395f, -0.366f, 0.028f, 0.070f, 0.0032f),
                CabXSection(0.140f, -0.395f, -0.366f, 0.028f, 0.070f, 0.0032f),
                CabXSection(0.220f, -0.395f, -0.368f, 0.028f, 0.066f, 0.0030f),
                CabXSection(0.258f, -0.395f, -0.370f, 0.028f, 0.056f, 0.0028f)
            )
        )

        // 2. Sculpted Dark Armored Lower Frame Cheeks flanking the central 下皿 (left & right)
        val cheekCols = 7
        val cheekRows = 9
        for (isRight in listOf(false, true)) {
            val sign = if (isRight) 1f else -1f
            val front = Array(cheekRows) { Array(cheekCols) { V3.ZERO } }
            val back = Array(cheekRows) { Array(cheekCols) { V3.ZERO } }
            for (r in 0 until cheekRows) {
                val v = r.toFloat() / (cheekRows - 1)
                val y = -0.395f + v * 0.148f // [-0.395, -0.247]
                val swellY = sin(v * PI.toFloat()).coerceAtLeast(0f).pow(0.65f)
                for (c in 0 until cheekCols) {
                    // Ascending X across columns so (+X) x (+Y) = +Z outward!
                    val u = if (isRight) c.toFloat() / (cheekCols - 1) else 1f - c.toFloat() / (cheekCols - 1)
                    val ax = 0.145f + u * (0.258f - 0.145f)
                    val x = sign * ax
                    // Sweep gracefully backward toward cabinet edges + recessed acoustic pocket around (x ~ ±0.198, y ~ -0.324)
                    val dxSpk = (ax - 0.198f) / 0.036f
                    val dySpk = (y - (-0.324f)) / 0.034f
                    val spkRecess = (1f - smoothstep(0.65f, 1.15f, sqrt(dxSpk * dxSpk + dySpk * dySpk))) * 0.011f
                    val archX = 1f - u.pow(1.35f)
                    val zf = (0.044f + 0.018f * archX + 0.005f * swellY - spkRecess).coerceIn(0.040f, 0.068f)
                    val zb = 0.028f
                    front[r][c] = V3(x, y, zf)
                    back[r][c] = V3(x, y, zb)
                }
            }
            sculptedShell(front, back, smoothFront = true)

            // Crisp outer vertical armored edge stile framing left & right cabinet corners down to y = -0.395
            val stileX = sign * 0.2515f
            loftY(
                listOf(
                    YSection(-0.395f, stileX - 0.0065f, stileX + 0.0065f, 0.032f, 0.052f, 0.0018f),
                    YSection(-0.320f, stileX - 0.0065f, stileX + 0.0065f, 0.032f, 0.056f, 0.0020f),
                    YSection(-0.246f, stileX - 0.0065f, stileX + 0.0065f, 0.032f, 0.052f, 0.0018f)
                )
            )
        }

        // 3. Left & Right Recessed Twin Louver Speaker Grilles (centered at x ~ ±0.198, y ~ -0.324)
        for (sign in listOf(-1f, 1f)) {
            val cx = sign * 0.198f
            val cy = -0.324f
            val halfW = 0.037f
            val halfH = 0.034f
            val frameT = 0.0046f

            // Perimeter recessed speaker bezel frame (4 mitered beveled bars)
            beveledBox(cx - halfW, cx + halfW, cy + halfH - frameT, cy + halfH, 0.046f, 0.065f, bevel = 0.0012f)
            beveledBox(cx - halfW, cx + halfW, cy - halfH, cy - halfH + frameT, 0.046f, 0.065f, bevel = 0.0012f)
            beveledBox(cx - halfW, cx - halfW + frameT, cy - halfH, cy + halfH, 0.046f, 0.065f, bevel = 0.0012f)
            beveledBox(cx + halfW - frameT, cx + halfW, cy - halfH, cy + halfH, 0.046f, 0.065f, bevel = 0.0012f)

            // Central vertical twin-chamber divider bar creating crisp twin louver bays
            beveledBox(cx - 0.0028f, cx + 0.0028f, cy - halfH + frameT, cy + halfH - frameT, 0.044f, 0.062f, bevel = 0.0008f)

            // 8 angled precision acoustic louver slats across both twin speaker bays
            val slatCount = 8
            val innerYMin = cy - halfH + frameT + 0.0025f
            val innerYMax = cy + halfH - frameT - 0.0025f
            val xSpanIn = halfW - frameT
            for (i in 0 until slatCount) {
                val t = (i + 0.5f) / slatCount
                val sy = innerYMin + t * (innerYMax - innerYMin)
                // Left louver chamber slat
                loftX(
                    listOf(
                        CabXSection(cx - xSpanIn, sy - 0.0016f, sy + 0.0016f, 0.044f, 0.0585f, 0.0005f),
                        CabXSection(cx - 0.0026f, sy - 0.0016f, sy + 0.0016f, 0.044f, 0.0585f, 0.0005f)
                    )
                )
                // Right louver chamber slat
                loftX(
                    listOf(
                        CabXSection(cx + 0.0026f, sy - 0.0016f, sy + 0.0016f, 0.044f, 0.0585f, 0.0005f),
                        CabXSection(cx + xSpanIn, sy - 0.0016f, sy + 0.0016f, 0.044f, 0.0585f, 0.0005f)
                    )
                )
            }
        }

        // 4. Central Contoured Lower Ball Tray (下皿) Catching Basin
        //    x in [-0.145, +0.145], y in [-0.365, -0.268], z in [+0.035, +0.102]
        fun zLowerBow(x: Float): Float {
            val nx = (x / 0.145f).coerceIn(-1f, 1f)
            return 0.1012f - 0.0115f * nx * nx
        }

        // 4a. Recessed basin catching floor (+Y) & contoured curved under-belly (-Y)
        val bCols = 21
        val bRows = 8
        val basinTop = Array(bRows) { Array(bCols) { V3.ZERO } }
        val basinBot = Array(bRows) { Array(bCols) { V3.ZERO } }
        for (c in 0 until bCols) {
            val u = c.toFloat() / (bCols - 1)
            val x = -0.145f + u * 0.290f
            val nx = x / 0.145f
            val zF = zLowerBow(x)
            val zB = 0.0350f
            for (r in 0 until bRows) {
                val v = r.toFloat() / (bRows - 1) // 0 = front lip, 1 = rear bulkhead
                val z = zF * (1f - v) + zB * v
                // Concave catching bowl dipping smoothly toward center drain port (0, -0.352, +0.072)
                val bowlX = 1f - nx * nx
                val bowlZ = sin((1f - v) * PI.toFloat()).coerceAtLeast(0f)
                val yTop = (-0.3445f - 0.0065f * bowlX * bowlZ + 0.0050f * v * v).coerceIn(-0.3525f, -0.3360f)
                // Ergonomic outer under-belly sweeping gracefully down to y = -0.3650 at front-center
                val belly = (1f - 0.55f * nx * nx) * (0.35f + 0.65f * bowlZ)
                val yBot = (-0.3540f - 0.0110f * belly).coerceIn(-0.3650f, yTop - 0.0065f)
                basinTop[r][c] = V3(x, yTop, z)
                basinBot[r][c] = V3(x, yBot, z)
            }
        }
        sculptedShell(basinTop, basinBot, smoothFront = true)

        // 4b. Concave sloped overflow ball-chute backwall inside the lower tray mouth (y in [-0.346, -0.270])
        val chuteF = buildLowerTrayChuteFrontGrid()
        val chuteRows = chuteF.size
        val chuteCols = chuteF[0].size
        val chuteB = Array(chuteRows) { r ->
            Array(chuteCols) { c ->
                val p = chuteF[r][c]
                V3(p.x, p.y, 0.0350f)
            }
        }
        sculptedShell(chuteF, chuteB, smoothFront = true)

        // 4c. Contoured curved lower-tray front catching lip wall peaking cleanly at z = +0.102m
        val lipCols = 21
        val lipRows = 6
        val lLipF = Array(lipRows) { Array(lipCols) { V3.ZERO } }
        val lLipB = Array(lipRows) { Array(lipCols) { V3.ZERO } }
        for (c in 0 until lipCols) {
            val u = c.toFloat() / (lipCols - 1)
            val x = -0.145f + u * 0.290f
            val nx = x / 0.145f
            val zOut = zLowerBow(x)
            val zIn = zOut - 0.0072f
            val yBot = -0.3585f + 0.0040f * nx * nx
            val yTop = -0.3245f + 0.0110f * nx * nx // low scoop in center for scooping balls, rising cleanly into cheeks
            for (r in 0 until lipRows) {
                val v = r.toFloat() / (lipRows - 1)
                val y = yBot + (yTop - yBot) * v
                val swell = sin(v * PI.toFloat()).coerceAtLeast(0f) * 0.0014f
                val topRoll = smoothstep(0.74f, 1.0f, v) * 0.0018f
                val zf = (zOut + swell - topRoll).coerceAtMost(0.1020f)
                val zb = zIn + smoothstep(0.76f, 1.0f, v) * 0.0012f
                lLipF[r][c] = V3(x, y, zf)
                lLipB[r][c] = V3(x, y, zb)
            }
        }
        sculptedShell(lLipF, lLipB, smoothFront = true)

        // Subtle curved metallic trim bead crowning the lower tray front lip (z <= +0.1045m)
        val beadSteps = 20
        val beadPath = List(beadSteps + 1) { i ->
            val t = -1f + 2f * i / beadSteps
            val x = t * 0.143f
            val y = -0.3238f + 0.0110f * t * t
            val z = (zLowerBow(x) - 0.0016f).coerceAtMost(0.1018f)
            Cut3D(V3(x, y, z), width = 0.0024f, halfDepth = 0.0022f)
        }
        sweep3D(beadPath, bevel = 0.42f)

        // 4d. Sculpted upper overflow visor brow crowning the top of the 下皿 mouth (y in [-0.278, -0.268])
        loftX(
            listOf(
                CabXSection(-0.145f, -0.278f, -0.268f, 0.035f, 0.068f, 0.0022f),
                CabXSection(-0.085f, -0.277f, -0.268f, 0.035f, 0.075f, 0.0024f),
                CabXSection(0.000f, -0.276f, -0.268f, 0.035f, 0.077f, 0.0024f),
                CabXSection(0.085f, -0.277f, -0.268f, 0.035f, 0.075f, 0.0024f),
                CabXSection(0.145f, -0.278f, -0.268f, 0.035f, 0.068f, 0.0022f)
            )
        )

        // 4e. Left & Right Contoured Basin Containment Side Walls sealing 下皿 cleanly into the armored cheeks
        for (sign in listOf(-1f, 1f)) {
            val xA = sign * 0.133f
            val xB = sign * 0.145f
            val loX = min(xA, xB)
            val hiX = max(xA, xB)
            loftX(
                listOf(
                    CabXSection(loX, -0.360f, -0.270f, 0.035f, 0.0915f, 0.0022f),
                    CabXSection(hiX, -0.360f, -0.270f, 0.035f, 0.0915f, 0.0022f)
                )
            )
        }

        // 4f. Recessed center ball-drain port grate inside the bottom of the 下皿 basin
        beveledBox(-0.028f, 0.028f, -0.3515f, -0.3465f, 0.065f, 0.083f, bevel = 0.0010f)
        for (gx in floatArrayOf(-0.018f, -0.006f, 0.006f, 0.018f)) {
            beveledBox(gx - 0.0018f, gx + 0.0018f, -0.3485f, -0.3452f, 0.067f, 0.081f, bevel = 0.0005f)
        }

        // 5. Silver Ball-Eject Lever / Knob on Right-of-Basin (玉抜きレバー at x ~ +0.156..+0.230, y ~ -0.272)
        // Beveled mechanical lever housing plate above right speaker beside the 下皿 mouth
        beveledBox(0.154f, 0.234f, -0.284f, -0.254f, 0.052f, 0.068f, bevel = 0.0022f)
        // Machined cylindrical detent collar + horizontal eject-lever axle
        boss(V3(0.172f, -0.269f, 0f), 0.0108f, 0.064f, 0.080f, sides = 24, bevel = 0.26f)
        // Sculpted ergonomic ball-eject lever arm + thumb-grip knob extending proudly to z = +0.096m
        loftX(
            listOf(
                CabXSection(0.164f, -0.275f, -0.263f, 0.075f, 0.091f, 0.0022f),
                CabXSection(0.184f, -0.276f, -0.262f, 0.076f, 0.095f, 0.0024f),
                CabXSection(0.204f, -0.275f, -0.263f, 0.078f, 0.096f, 0.0024f),
                CabXSection(0.214f, -0.273f, -0.265f, 0.077f, 0.092f, 0.0020f)
            )
        )
        // Secondary machined silver release-lock button right beside the eject lever
        boss(V3(0.223f, -0.269f, 0f), 0.0062f, 0.066f, 0.076f, sides = 16, bevel = 0.30f)

        // 6. Subtle Beveled Control Pad / Volume Cross-Key Bezel on Left Cheek (十字キー at x ~ -0.194, y ~ -0.269)
        // Recessed beveled control-pad housing plate balancing the right eject-lever bay symmetrically
        beveledBox(-0.234f, -0.154f, -0.284f, -0.254f, 0.052f, 0.068f, bevel = 0.0022f)
        // Circular recessed D-pad well collar
        boss(V3(-0.206f, -0.269f, 0f), 0.0132f, 0.065f, 0.0715f, sides = 24, bevel = 0.28f)
        // Sculpted 3D Volume/Brightness Cross-Key (十字キー) arms
        beveledBox(-0.2165f, -0.1955f, -0.2722f, -0.2658f, 0.069f, 0.0765f, bevel = 0.0012f)
        beveledBox(-0.2092f, -0.2028f, -0.2795f, -0.2585f, 0.069f, 0.0765f, bevel = 0.0012f)
        // Central tactile dimple cap on the cross-key
        boss(V3(-0.206f, -0.269f, 0f), 0.0034f, 0.074f, 0.0775f, sides = 12, bevel = 0.30f)
        // Twin auxiliary volume/brightness tactile buttons beside the cross-key
        boss(V3(-0.172f, -0.263f, 0f), 0.0052f, 0.066f, 0.0748f, sides = 16, bevel = 0.30f)
        boss(V3(-0.172f, -0.275f, 0f), 0.0052f, 0.066f, 0.0748f, sides = 16, bevel = 0.30f)
    }

    // -------------------------------------------------------------------------
    // 16d. CNC Mirror-Chrome Lower Deck Trim Assembly (下皿リップ・スピーカー枠・四隅リベット・払出口フードリップ)
    //      Rendered in `materials.graphicaChromeHardware` at identity transform,
    //      hugging buildLowerBallTrayAndFasciaRaw() & buildLowerTrayWellDetailRaw() cleanly with zero z-fighting!
    //      x in [-0.2544, +0.2544], y in [-0.3854, -0.2586], z in [+0.0495, +0.1040]
    // -------------------------------------------------------------------------

    fun buildLowerDeckChromeTrimMesh(engine: Engine): MeshData =
        buildLowerDeckChromeTrimRaw().upload(engine)

    internal fun buildLowerDeckChromeTrimRaw(): RawMesh = rawMesh {
        // 1. Beveled mirror-chrome front lip highlight rail hugging the top-front edge of the lower ball tray scoop
        //    Matches buildLowerBallTrayAndFasciaRaw() scoop curve yTop = -0.3245 + 0.0110 * nx^2 and
        //    bow curve zLowerBow = 0.1012 - 0.0115 * nx^2, sitting cleanly proud of both the lip wall
        //    (zMax <= 0.1020), the dark trim bead (zMax <= 0.1018, yTop <= -0.3214 -> -0.3104), and side walls (zMax = 0.0915).
        val mainSteps = 28
        val xMainHalf = 0.1428f
        val xEndHalf = 0.1442f
        val lipSections = buildList {
            fun makeSection(x: Float, endInset: Float, bevel: Float): CabXSection {
                val nx = (x / 0.145f).coerceIn(-1f, 1f)
                val yCenter = -0.3230f + 0.0110f * nx * nx
                val zFront = 0.1040f - 0.0102f * nx * nx
                val zBack = zFront - 0.0046f
                return CabXSection(
                    x = x,
                    yMin = yCenter - 0.0038f + endInset,
                    yMax = yCenter + 0.0030f - endInset,
                    zMin = zBack + endInset,
                    zMax = zFront - endInset,
                    bevel = bevel
                )
            }
            add(makeSection(-xEndHalf, endInset = 0.0009f, bevel = 0.0006f))
            for (i in 0..mainSteps) {
                val t = -1f + 2f * i / mainSteps
                add(makeSection(t * xMainHalf, endInset = 0f, bevel = 0.0013f))
            }
            add(makeSection(xEndHalf, endInset = 0.0009f, bevel = 0.0006f))
        }
        loftX(lipSections)

        // 2. Left & right continuous 45-deg-mitered chamfered rectangular mirror-chrome speaker bezel picture-frames
        //    Cleanly frames buildLowerBallTrayAndFasciaRaw() twin speaker grilles at (x = ±0.198, y = -0.324,
        //    dark bezel outer ±0.037 x ±0.034, inner bay ±0.0324 x ±0.0294, z in [0.046, 0.065]).
        //    Outer skirt seats deep into the curved lower cheek (z = 0.0495 < cheek zf >= 0.0520) while
        //    the stepped CNC mirror crown rises cleanly to z = 0.0686 (+3.6 mm proud of dark bezel z = 0.0650).
        val outerHalfW = 0.0398f
        val outerHalfH = 0.0366f
        val outerCornerCut = 0.0054f
        val rimW = 0.0066f // Inner aperture: ±0.0332 x ±0.0300 (100% clears twin louver bays ±0.0324 x ±0.0294!)
        val miterCutRatio = 2f - sqrt(2f) // Exact uniform perpendicular offset ratio for 45-deg corners

        // Cyclic CNC watch-bezel profile: (inward offset d in [0..rimW], z in [0.0495..0.0686])
        val frameProfile = listOf(
            (rimW - 0.0004f) to 0.0495f, // 0: inner rear seating edge
            0.0004f to 0.0495f,          // 1: outer rear seating edge
            0.0000f to 0.0502f,          // 2: outer skirt lower lip
            0.0000f to 0.0660f,          // 3: outer CNC vertical wall clearing dark bezel 0.0650
            0.0009f to 0.0676f,          // 4: 45-deg outer mirror specular chamfer
            0.0020f to 0.0686f,          // 5: outer flat specular crown crest
            0.0044f to 0.0686f,          // 6: inner flat specular crown crest
            0.0057f to 0.0674f,          // 7: 45-deg inner picture-frame reveal bevel
            rimW to 0.0656f,             // 8: inner aperture crisp lip
            rimW to 0.0502f              // 9: inner vertical reveal wall
        )

        for (sign in listOf(-1f, 1f)) {
            val cx = sign * 0.198f
            val cy = -0.324f

            fun chamferedRectRing(d: Float, z: Float): Array<V3> {
                val hw = outerHalfW - d
                val hh = outerHalfH - d
                val c = (outerCornerCut - miterCutRatio * d).coerceAtLeast(0.0008f)
                // Strictly CCW 8-corner chamfered rectangle in XY plane
                return arrayOf(
                    V3(cx - hw + c, cy - hh, z),
                    V3(cx + hw - c, cy - hh, z),
                    V3(cx + hw, cy - hh + c, z),
                    V3(cx + hw, cy + hh - c, z),
                    V3(cx + hw - c, cy + hh, z),
                    V3(cx - hw + c, cy + hh, z),
                    V3(cx - hw, cy + hh - c, z),
                    V3(cx - hw, cy - hh + c, z)
                )
            }

            val rings = frameProfile.map { (d, z) -> chamferedRectRing(d, z) }
            val nBands = rings.size
            for (m in 0 until nBands) {
                val r0 = rings[m]
                val r1 = rings[(m + 1) % nBands]
                val v0 = m.toFloat() / nBands
                val v1 = (m + 1).toFloat() / nBands
                for (k in 0 until 8) {
                    val kn = (k + 1) % 8
                    val u0 = k / 8f
                    val u1 = (k + 1) / 8f
                    facetQuad(r0[k], r0[kn], r1[kn], r1[k], u0, v0, u1, v1)
                }
            }
        }

        // 3. Four subtle CNC mirror-chrome domed corner rivets flanking the lower deck fascia
        //    Vertically aligned at x = ±0.251 (matching upper cabinet corner rivets & outer armored stile center):
        //    - Upper pair (y = -0.262): seated solidly into outer stile (zMax = 0.05286), peaking at z = 0.0566
        //    - Lower pair (y = -0.382): seated solidly into bottom chin plinth (zMax = 0.05695..0.05874), peaking at z = 0.0620
        val rivetSpecs = listOf(
            Triple(-0.251f, -0.262f, 0.0510f to 0.0566f),
            Triple(0.251f, -0.262f, 0.0510f to 0.0566f),
            Triple(-0.251f, -0.382f, 0.0548f to 0.0620f),
            Triple(0.251f, -0.382f, 0.0548f to 0.0620f)
        )
        val rivetR = 0.0034f
        for ((rx, ry, zPair) in rivetSpecs) {
            val z0 = zPair.first
            val z1 = zPair.second
            val dz = z1 - z0
            val domeBaseR = rivetR * 0.78f
            val domeBaseZ = z0 + dz * 0.74f
            val domeRise = z1 - domeBaseZ
            val profile = buildList {
                add(0f to z0)
                add(rivetR * 0.94f to z0)
                add(rivetR to (z0 + dz * 0.08f))
                add(rivetR to (z0 + dz * 0.62f))
                add(rivetR * 0.92f to (z0 + dz * 0.72f))
                add(domeBaseR to domeBaseZ)
                val domeSteps = 5
                for (i in 1 until domeSteps) {
                    val phi = PI * 0.5 * i / domeSteps
                    add((domeBaseR * cos(phi).toFloat()) to (domeBaseZ + domeRise * sin(phi).toFloat()))
                }
                add(0f to z1)
            }
            val rings = profile.mapIndexed { i, (r, z) ->
                when {
                    i == 0 -> CabRing(r, z, 0f, -1f)
                    i == profile.lastIndex -> CabRing(r, z, 0f, 1f)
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
                        CabRing(r, z, nr / nl, nz / nl)
                    }
                }
            }
            lathe(segments = 20, rings = rings, center = V3(rx, ry, 0f))
        }

        // 4. Micro CNC mirror-chrome lower spill-sill accent bar crowning the ball-dispenser outlet lip!
        //    Mounted on buildLowerTrayWellDetailRaw() 3c lower beveled spill sill (x in [-0.048, +0.048],
        //    y in [-0.2970, -0.2932], piecewise-linear front face peaking at z = 0.0534 at center and
        //    0.0526 at x = ±0.0480). Sitting at y in [-0.2961, -0.2941] puts it >10 mm BELOW the upper
        //    overflow visor sightline (-0.2839 even at 10-deg SIDE_3D pitch), so it gleams 100% unoccluded
        //    from BOTH PARLOR_3D and SIDE_3D while staying >31 mm behind the front tray lip!
        fun zDispenserSillFront(x: Float): Float {
            val ax = abs(x).coerceAtMost(0.0480f)
            return 0.0534f - (0.0534f - 0.0526f) * (ax / 0.0480f)
        }
        fun sillSection(x: Float, isEndCap: Boolean): CabXSection {
            val zSill = zDispenserSillFront(x)
            return if (isEndCap) {
                CabXSection(
                    x = x,
                    yMin = -0.29580f,
                    yMax = -0.29440f,
                    zMin = zSill - 0.00095f,
                    zMax = zSill + 0.00088f,
                    bevel = 0.00038f
                )
            } else {
                CabXSection(
                    x = x,
                    yMin = -0.29610f,
                    yMax = -0.29410f,
                    zMin = zSill - 0.00100f,
                    zMax = zSill + 0.00115f,
                    bevel = 0.00055f
                )
            }
        }
        loftX(
            listOf(
                sillSection(-0.0402f, isEndCap = true),
                sillSection(-0.0392f, isEndCap = false),
                sillSection(-0.0300f, isEndCap = false),
                sillSection(-0.0150f, isEndCap = false),
                sillSection(0.0000f, isEndCap = false),
                sillSection(0.0150f, isEndCap = false),
                sillSection(0.0300f, isEndCap = false),
                sillSection(0.0392f, isEndCap = false),
                sillSection(0.0402f, isEndCap = true)
            )
        )
    }

    // -------------------------------------------------------------------------
    // 16e. Recessed Obsidian Lower Ball Tray Well Detail (下皿奥壁ディフューザーリブ・払出口フード)
    //      Rendered at identity transform in `materials.opticalBoreBlack` (ultra-matte dark obsidian)
    //      inside the recessed backwall of buildLowerBallTrayAndFasciaRaw() to eliminate the plain
    //      light-grey flat backwall with 9 sculpted vertical structural/acoustic diffuser ribs and
    //      a recessed dark rectangular upper ball-dispenser outlet hood/chute!
    //      x in [-0.123, +0.123], y in [-0.335, -0.278], strictly behind front catching lip & chrome rail!
    // -------------------------------------------------------------------------

    fun buildLowerTrayWellDetailMesh(engine: Engine): MeshData =
        buildLowerTrayWellDetailRaw().upload(engine)

    internal fun buildLowerTrayWellDetailRaw(): RawMesh = rawMesh {
        val chuteGrid = buildLowerTrayChuteFrontGrid()
        val zChute: (Float, Float) -> Float = { px, py ->
            val nx = (px / 0.136f).coerceIn(-1f, 1f)
            val v = ((py - (-0.346f)) / 0.076f).coerceIn(0f, 1f)
            val fallback = 0.0620f - 0.0220f * v.pow(0.75f) + 0.0035f * (1f - nx * nx) * (1f - v)
            sampleGridFrontZ(chuteGrid, px, py, fallback)
        }

        // 1. Contoured ultra-matte recessed dark acoustic well liner hugging the lower tray chute backwall
        //    (+0.8 mm strictly proud of triangulated chute backwall, -1.4 mm tucked cleanly behind it!)
        val linerCols = 17
        val linerRows = 9
        val linerFront = Array(linerRows) { Array(linerCols) { V3.ZERO } }
        val linerBack = Array(linerRows) { Array(linerCols) { V3.ZERO } }
        for (r in 0 until linerRows) {
            val v = r.toFloat() / (linerRows - 1)
            val y = -0.3350f + v * (-0.2780f - (-0.3350f))
            for (c in 0 until linerCols) {
                val u = c.toFloat() / (linerCols - 1)
                val x = -0.1230f + u * 0.2460f
                val zBase = zChute(x, y)
                linerFront[r][c] = V3(x, y, zBase + 0.0008f)
                linerBack[r][c] = V3(x, y, zBase - 0.0014f)
            }
        }
        sculptedShell(linerFront, linerBack, smoothFront = true)

        // 2. 9 sculpted recessed vertical structural/acoustic diffuser ribs spanning across the well
        //    (x = -0.112, -0.084, -0.056, -0.028, 0.000, +0.028, +0.056, +0.084, +0.112;
        //     z crest proudly +2.4 mm in front of the tray backwall, strictly inside [+1.2..2.8 mm]!).
        //    Outer 6 ribs span full height [-0.334, -0.280]; center 3 ribs terminate cleanly under
        //    the upper ball-dispenser outlet sill at y = -0.2965!
        val ribXs = floatArrayOf(-0.112f, -0.084f, -0.056f, -0.028f, 0.000f, 0.028f, 0.056f, 0.084f, 0.112f)
        for (rx in ribXs) {
            val underHood = abs(rx) <= 0.036f
            val yStart = -0.3335f
            val yEnd = if (underHood) -0.2980f else -0.2805f
            val steps = if (underHood) 10 else 14
            val pts = List(steps + 1) { i ->
                val t = i.toFloat() / steps
                V2(rx, yStart + (yEnd - yStart) * t)
            }
            surfaceTrimRail(
                pts = pts,
                halfWidthFn = { t -> 0.0032f * (0.76f + 0.24f * sin(t * PI.toFloat())) },
                zSurfaceFn = zChute,
                zBackOffset = -0.0014f,
                zShoulderOffset = 0.0015f,
                zCrownOffset = 0.0024f,
                endTaperLen = 0.0014f
            )
        }

        // 3. Recessed dark rectangular upper ball-dispenser outlet hood/slot centered along the upper well
        //    (x in [-0.048, +0.048], y in [-0.297, -0.278], strictly below upper visor brow yMin = -0.276
        //     and >= 36 mm strictly behind front tray catching lip zIn = 0.094 & chrome rail zMin = 0.088!).
        val hoodHalfW = 0.0480f
        val slotHalfW = 0.0405f
        val yHoodTop = -0.2780f
        val ySlotTop = -0.2825f
        val ySlotBot = -0.2932f
        val yHoodBot = -0.2970f
        val zHoodBack = 0.0404f // Anchored cleanly behind chute backwall (z >= 0.0418) & in front of rear wall (0.0350)

        // 3a. Overhanging beveled upper dispenser outlet hood brow
        loftX(
            listOf(
                CabXSection(-hoodHalfW, ySlotTop, yHoodTop, zHoodBack, 0.0552f, 0.0012f),
                CabXSection(-slotHalfW, ySlotTop, yHoodTop, zHoodBack, 0.0568f, 0.0014f),
                CabXSection(0.0000f, ySlotTop, yHoodTop, zHoodBack, 0.0574f, 0.0014f),
                CabXSection(slotHalfW, ySlotTop, yHoodTop, zHoodBack, 0.0568f, 0.0014f),
                CabXSection(hoodHalfW, ySlotTop, yHoodTop, zHoodBack, 0.0552f, 0.0012f)
            )
        )

        // 3b. Left & right tapered beveled dispenser chute side cheek walls
        for (sign in listOf(-1f, 1f)) {
            val loX = min(sign * slotHalfW, sign * hoodHalfW)
            val hiX = max(sign * slotHalfW, sign * hoodHalfW)
            loftY(
                listOf(
                    YSection(yHoodBot, loX, hiX, zHoodBack, 0.0528f, 0.0011f),
                    YSection(ySlotBot, loX, hiX, zHoodBack, 0.0536f, 0.0012f),
                    YSection(ySlotTop, loX, hiX, zHoodBack, 0.0556f, 0.0012f),
                    YSection(yHoodTop, loX, hiX, zHoodBack, 0.0554f, 0.0011f)
                )
            )
        }

        // 3c. Lower beveled overflow ball-spill sill lip under the rectangular outlet slot
        loftX(
            listOf(
                CabXSection(-hoodHalfW, yHoodBot, ySlotBot, zHoodBack, 0.0526f, 0.0010f),
                CabXSection(0.0000f, yHoodBot, ySlotBot, zHoodBack, 0.0534f, 0.0011f),
                CabXSection(hoodHalfW, yHoodBot, ySlotBot, zHoodBack, 0.0526f, 0.0010f)
            )
        )

        // 3d. Recessed internal overflow chute baffle louvers inside the rectangular dispenser mouth
        //     so oblique views reveal genuine multi-tiered dark pachinko payout-chute depth!
        for (yLouv in floatArrayOf(-0.2856f, -0.2902f)) {
            val zB = zChute(0f, yLouv)
            loftX(
                listOf(
                    CabXSection(-slotHalfW + 0.0012f, yLouv - 0.0011f, yLouv + 0.0011f, zB - 0.0010f, zB + 0.0044f, 0.0004f),
                    CabXSection(slotHalfW - 0.0012f, yLouv - 0.0011f, yLouv + 0.0011f, zB - 0.0010f, zB + 0.0044f, 0.0004f)
                )
            )
        }
        // Subtle vertical center overflow-lane guide divider inside the recessed dispenser throat
        beveledBox(-0.0016f, 0.0016f, ySlotBot, ySlotTop, zHoodBack, 0.0496f, bevel = 0.0004f)
    }

    // -------------------------------------------------------------------------
    // 17. Machine Gimmick #1: Valkyrie Cyber Twin-Horn V-Fin Crest & Hex Barrier Core
    //     Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildEvaCoreGimmickMesh(engine: Engine): MeshData =
        buildEvaCoreGimmickRaw().upload(engine)

    internal fun buildEvaCoreGimmickRaw(): RawMesh = rawMesh {
        val coreY = -0.003f

        // 17a. Stepped Hexagonal Barrier Armor Backing Frame (outer r = 0.030m, inner hex collar r = 0.0215m)
        val outerHex = List(6) { i ->
            val a = (i * 60.0 + 30.0) * PI / 180.0
            V2(cos(a).toFloat() * 0.0300f, coreY + sin(a).toFloat() * 0.0300f)
        }
        extrudeBeveledPoly(outerHex, zBack = 0.0140f, zFront = 0.0196f, bevelXY = 0.0022f, bevelZ = 0.0018f)

        // Raised perimeter hexagonal barrier resonance frame bars (sharp faceted cyber ring)
        val outerHexPath = List(7) { i ->
            val a = ((i % 6) * 60.0 + 30.0) * PI / 180.0
            CabCut(V2(cos(a).toFloat() * 0.0272f, coreY + sin(a).toFloat() * 0.0272f), width = 0.0030f)
        }
        sweep(outerHexPath, low = 0.0180f, high = 0.0234f, bevel = 0.42f, closed = true)

        // Inner nested rotated hexagonal barrier ring framing the core orb
        val innerHexPath = List(7) { i ->
            val a = ((i % 6) * 60.0) * PI / 180.0
            CabCut(V2(cos(a).toFloat() * 0.0188f, coreY + sin(a).toFloat() * 0.0188f), width = 0.0024f)
        }
        sweep(innerHexPath, low = 0.0188f, high = 0.0242f, bevel = 0.42f, closed = true)

        // 6 radial locking cyber-pylon struts uniting the inner and outer hex rings
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(dx * 0.0180f, coreY + dy * 0.0180f), 0.0020f, 1.0f),
                    CabCut(V2(dx * 0.0290f, coreY + dy * 0.0290f), 0.0026f, 0.90f)
                ),
                low = 0.0184f,
                high = 0.0240f,
                bevel = 0.40f
            )
        }

        // 17b. Central Radiant Spherical Barrier Core Orb peaking cleanly at z = +0.0260m
        val orbR = 0.0146f
        val orbZBase = 0.0172f
        val orbZPeak = 0.0260f
        val orbDz = orbZPeak - orbZBase
        val orbRings = buildList {
            add(CabRing(0.0000f, 0.0155f, 0f, -1f))
            add(CabRing(orbR, 0.0155f, 0f, -1f))
            add(CabRing(orbR, orbZBase, 1f, 0f))
            val steps = 8
            for (i in 1 until steps) {
                val phi = (PI * 0.5 * i / steps)
                val r = orbR * cos(phi).toFloat()
                val z = orbZBase + orbDz * sin(phi).toFloat()
                val nr = cos(phi).toFloat() / orbR
                val nz = sin(phi).toFloat() / orbDz
                val nl = sqrt(nr * nr + nz * nz)
                add(CabRing(r, z, nr / nl, nz / nl))
            }
            add(CabRing(0.0000f, orbZPeak, 0f, 1f))
        }
        lathe(segments = 24, center = V3(0f, coreY, 0f), rings = orbRings)

        // 17c. Iconic Valkyrie Vertical Forehead Horn Blade rising to y = +0.0490m
        val centerHorn = listOf(
            V2(-0.0075f, 0.018f),
            V2(0.0075f, 0.018f),
            V2(0.0046f, 0.036f),
            V2(0.0000f, 0.0490f),
            V2(-0.0046f, 0.036f)
        )
        extrudeBeveledPoly(centerHorn, zBack = 0.0148f, zFront = 0.0236f, bevelXY = 0.0018f, bevelZ = 0.0024f)
        // Razor central specular spine along the forehead horn
        sweep(
            listOf(
                CabCut(V2(0f, 0.020f), 0.0022f, 1.0f),
                CabCut(V2(0f, 0.045f), 0.0010f, 0.78f)
            ),
            low = 0.0210f,
            high = 0.0252f,
            bevel = 0.45f
        )

        // 17d. Lower Chin-Guard Spear Point reaching y = -0.0480m
        val chinSpear = listOf(
            V2(-0.0120f, -0.022f),
            V2(0.0000f, -0.0480f),
            V2(0.0120f, -0.022f),
            V2(0.0000f, -0.016f)
        )
        extrudeBeveledPoly(chinSpear, zBack = 0.0144f, zFront = 0.0228f, bevelXY = 0.0018f, bevelZ = 0.0022f)

        // 17e. Twin Swept Angular Valkyrie V-Fin Horns + Layered Mecha Side Wings (x in [-0.087, +0.087])
        for (sign in listOf(-1f, 1f)) {
            // Primary sweeping upper Valkyrie V-Fin Horn (angular mecha silhouette reaching ±0.0865, +0.047)
            val upperVFin = listOf(
                V2(sign * 0.020f, 0.006f),
                V2(sign * 0.026f, 0.018f),
                V2(sign * 0.058f, 0.034f),
                V2(sign * 0.0865f, 0.0470f),
                V2(sign * 0.070f, 0.024f),
                V2(sign * 0.040f, 0.010f)
            )
            extrudeBeveledPoly(upperVFin, zBack = 0.0146f, zFront = 0.0234f, bevelXY = 0.0020f, bevelZ = 0.0024f)

            // Raised leading-edge specular cyber ridge on the upper V-fin
            sweep(
                listOf(
                    CabCut(V2(sign * 0.024f, 0.012f), 0.0026f, 0.92f),
                    CabCut(V2(sign * 0.056f, 0.029f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.082f, 0.043f), 0.0014f, 0.72f)
                ),
                low = 0.0206f,
                high = 0.0250f,
                bevel = 0.44f
            )

            // Secondary horizontal notched cyber wing blade reaching x = ±0.084m
            val midWing = listOf(
                V2(sign * 0.025f, -0.009f),
                V2(sign * 0.066f, -0.006f),
                V2(sign * 0.0840f, 0.007f),
                V2(sign * 0.062f, 0.010f),
                V2(sign * 0.028f, 0.006f)
            )
            extrudeBeveledPoly(midWing, zBack = 0.0140f, zFront = 0.0216f, bevelXY = 0.0018f, bevelZ = 0.0020f)

            // Lower swept mecha stabilizer fang reaching (±0.068, -0.034)
            val lowerFin = listOf(
                V2(sign * 0.018f, -0.020f),
                V2(sign * 0.046f, -0.032f),
                V2(sign * 0.0690f, -0.0330f),
                V2(sign * 0.056f, -0.018f),
                V2(sign * 0.024f, -0.012f)
            )
            extrudeBeveledPoly(lowerFin, zBack = 0.0142f, zFront = 0.0220f, bevelXY = 0.0018f, bevelZ = 0.0020f)
        }
    }

    // -------------------------------------------------------------------------
    // 18. Machine Gimmick #2: Golden Knight Wolf-Fang Crest & Twin-Edged Sacred Greatsword
    //     Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildGaroSwordGimmickMesh(engine: Engine): MeshData =
        buildGaroSwordGimmickRaw().upload(engine)

    internal fun buildGaroSwordGimmickRaw(): RawMesh = rawMesh {
        // 18a. Central Royal Knight Crest Backing Shield uniting fangs & greatsword
        val shieldPoly = listOf(
            V2(-0.034f, 0.022f),
            V2(0.000f, 0.030f),
            V2(0.034f, 0.022f),
            V2(0.038f, -0.006f),
            V2(0.020f, -0.028f),
            V2(0.000f, -0.034f),
            V2(-0.020f, -0.028f),
            V2(-0.038f, -0.006f)
        )
        extrudeBeveledPoly(shieldPoly, zBack = 0.0140f, zFront = 0.0186f, bevelXY = 0.0024f, bevelZ = 0.0016f)

        // 18b. Broad Crossed Sculpted Golden Wolf-Fang Crest flanking both sides (x in [-0.087, +0.087])
        for (sign in listOf(-1f, 1f)) {
            // Giant Upper Golden Wolf-Ear / Upper Saber Fang sweeping sharply to (±0.087, +0.044)
            val upperFang = listOf(
                V2(sign * 0.016f, 0.006f),
                V2(sign * 0.028f, 0.024f),
                V2(sign * 0.060f, 0.038f),
                V2(sign * 0.0870f, 0.0440f),
                V2(sign * 0.072f, 0.022f),
                V2(sign * 0.046f, 0.008f),
                V2(sign * 0.020f, -0.002f)
            )
            extrudeBeveledPoly(upperFang, zBack = 0.0144f, zFront = 0.0230f, bevelXY = 0.0022f, bevelZ = 0.0024f)

            // Raised forged golden fang spine crest along the upper wolf fang
            sweep(
                listOf(
                    CabCut(V2(sign * 0.024f, 0.014f), 0.0032f, 0.94f),
                    CabCut(V2(sign * 0.056f, 0.029f), 0.0034f, 1.00f),
                    CabCut(V2(sign * 0.082f, 0.040f), 0.0015f, 0.70f)
                ),
                low = 0.0204f,
                high = 0.0246f,
                bevel = 0.44f
            )

            // Broad Crossed Mid-Lower Wolf Jaw Fang sweeping wide out to ±0.084 then hooking down like a predator fang
            val midJawFang = listOf(
                V2(sign * 0.022f, 0.004f),
                V2(sign * 0.058f, 0.006f),
                V2(sign * 0.0840f, -0.006f),
                V2(sign * 0.066f, -0.018f),
                V2(sign * 0.034f, -0.012f)
            )
            extrudeBeveledPoly(midJawFang, zBack = 0.0142f, zFront = 0.0222f, bevelXY = 0.0020f, bevelZ = 0.0022f)

            // Lower curved interlocking wolf fang claw hooking inward around the greatsword blade
            sweep(
                listOf(
                    CabCut(V2(sign * 0.058f, -0.014f), 0.0056f, 1.00f),
                    CabCut(V2(sign * 0.050f, -0.032f), 0.0048f, 0.92f),
                    CabCut(V2(sign * 0.032f, -0.042f), 0.0034f, 0.80f),
                    CabCut(V2(sign * 0.020f, -0.034f), 0.0018f, 0.62f)
                ),
                low = 0.0146f,
                high = 0.0234f,
                bevel = 0.44f
            )
        }

        // 18c. Central Twin-Edged Diamond-Beveled Vertical Sacred Greatsword Blade (y in [-0.049, +0.014])
        // True 4-facet diamond cross-section so left & right blade bevels flash at opposing specular angles!
        val bladeY = floatArrayOf(0.0135f, -0.0040f, -0.0220f, -0.0355f)
        val bladeW = floatArrayOf(0.0132f, 0.0114f, 0.0102f, 0.0086f)
        val zBladeBack = 0.0148f
        val zBladeEdge = 0.0196f
        val zBladeRidge = 0.0252f

        for (k in 0 until bladeY.lastIndex) {
            val y0 = bladeY[k]
            val y1 = bladeY[k + 1]
            val w0 = bladeW[k]
            val w1 = bladeW[k + 1]
            val r0 = V3(w0, y0, zBladeEdge)
            val f0 = V3(0f, y0, zBladeRidge)
            val l0 = V3(-w0, y0, zBladeEdge)
            val b0 = V3(0f, y0, zBladeBack)
            val r1 = V3(w1, y1, zBladeEdge)
            val f1 = V3(0f, y1, zBladeRidge)
            val l1 = V3(-w1, y1, zBladeEdge)
            val b1 = V3(0f, y1, zBladeBack)
            // Strictly outward CCW around the vertical sword shaft
            facetQuad(r0, f0, f1, r1)
            facetQuad(f0, l0, l1, f1)
            facetQuad(l0, b0, b1, l1)
            facetQuad(b0, r0, r1, b1)
        }
        // Razor diamond greatsword point converging cleanly to (0, -0.0490, zBladeEdge)
        val yLast = bladeY.last()
        val wLast = bladeW.last()
        val tip = V3(0f, -0.0490f, zBladeEdge)
        val rL = V3(wLast, yLast, zBladeEdge)
        val fL = V3(0f, yLast, zBladeRidge)
        val lL = V3(-wLast, yLast, zBladeEdge)
        val bL = V3(0f, yLast, zBladeBack)
        facetTri(rL, fL, tip)
        facetTri(fL, lL, tip)
        facetTri(lL, bL, tip)
        facetTri(bL, rL, tip)
        // Seal top base of blade inside the crossguard
        facetTri(rL.copy(x = bladeW[0], y = bladeY[0]), bL.copy(y = bladeY[0]), lL.copy(x = -bladeW[0], y = bladeY[0]))
        facetTri(rL.copy(x = bladeW[0], y = bladeY[0]), lL.copy(x = -bladeW[0], y = bladeY[0]), fL.copy(y = bladeY[0]))

        // 18d. Ornate Winged Knight Crossguard, Ribbed Hilt & Crowned Pommel (y in [+0.010, +0.049])
        val guardPoly = listOf(
            V2(-0.036f, 0.015f),
            V2(-0.024f, 0.010f),
            V2(0.000f, 0.007f),
            V2(0.024f, 0.010f),
            V2(0.036f, 0.015f),
            V2(0.028f, 0.024f),
            V2(0.000f, 0.026f),
            V2(-0.028f, 0.024f)
        )
        extrudeBeveledPoly(guardPoly, zBack = 0.0152f, zFront = 0.0246f, bevelXY = 0.0022f, bevelZ = 0.0026f)

        // Sculpted sword hilt grip + ribbed grip bands + flared golden pommel reaching y = +0.0490m
        loftY(
            listOf(
                YSection(0.023f, -0.0062f, 0.0062f, 0.0160f, 0.0234f, 0.0016f),
                YSection(0.030f, -0.0052f, 0.0052f, 0.0164f, 0.0230f, 0.0015f),
                YSection(0.038f, -0.0058f, 0.0058f, 0.0162f, 0.0234f, 0.0016f),
                YSection(0.044f, -0.0105f, 0.0105f, 0.0156f, 0.0244f, 0.0020f),
                YSection(0.0490f, -0.0045f, 0.0045f, 0.0172f, 0.0226f, 0.0014f)
            )
        )

        // Prominent faceted hilt jewel boss at (0, +0.0165) peaking cleanly at z = +0.0260m
        boss(V3(0f, 0.0165f, 0f), 0.0105f, 0.0218f, 0.0244f, sides = 8, bevel = 0.30f)
        diamondGem(
            cx = 0f,
            cy = 0.0165f,
            cz = 0.0236f,
            rx = 0.0072f,
            ry = 0.0086f,
            depthFront = 0.0024f,
            depthBack = 0.0016f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 19. Machine Gimmick #3: Ocean Pearl Fluted 3D Scallop Shell Dome + Coral/Trident Wings
    //     Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildOceanPearlGimmickMesh(engine: Engine): MeshData =
        buildOceanPearlGimmickRaw().upload(engine)

    internal fun buildOceanPearlGimmickRaw(): RawMesh = rawMesh {
        val shellCx = 0.0f
        val shellCy = -0.014f

        // 19a. Giant Fluted 3D Scallop Pearl Shell Dome with 11 sculpted radiating sinusoidal ribs
        // Angle decreases from 170 deg -> 10 deg as col increases so (pR - pL) x (pT - pB) points strictly +Z!
        val fluteCols = 45
        val fluteRows = 9
        val shellFront = Array(fluteRows) { Array(fluteCols) { V3.ZERO } }
        val shellBack = Array(fluteRows) { Array(fluteCols) { V3.ZERO } }
        val startDeg = 168f
        val endDeg = 12f
        val ribCount = 11f

        for (c in 0 until fluteCols) {
            val u = c.toFloat() / (fluteCols - 1) // 0 = left edge (168 deg), 1 = right edge (12 deg)
            val angRad = (startDeg + (endDeg - startDeg) * u) * PI / 180.0
            val dx = cos(angRad).toFloat()
            val dy = sin(angRad).toFloat()
            // 11 sculpted radiating scallop flutes & scalloped wavy outer edge
            val fluteWave = 0.5f + 0.5f * cos(u * ribCount * 2.0 * PI).toFloat()
            // Fan radius taller at top center (+0.048m) and gracefully tapered at flanks
            val archEnv = 0.84f + 0.16f * sin(u * PI.toFloat())
            val rOuter = (0.0565f * archEnv) + 0.0026f * fluteWave
            val rInner = 0.0085f

            for (r in 0 until fluteRows) {
                val v = r.toFloat() / (fluteRows - 1) // 0 = umbo hinge, 1 = scalloped rim
                val rad = rInner + (rOuter - rInner) * v
                val px = (shellCx + dx * rad).coerceIn(-0.060f, 0.060f)
                val py = (shellCy + dy * rad).coerceIn(-0.036f, 0.0485f)

                // Concave pearl-cradling inner cup curving into proud 3D fluted ribs toward the outer shell rim
                val ribDepth = 0.0036f * fluteWave * smoothstep(0.15f, 0.85f, v)
                val rimArch = 0.0028f * sin(v * PI.toFloat()).coerceAtLeast(0f)
                val zFront = (0.0168f + rimArch + ribDepth).coerceIn(0.0164f, 0.0234f)
                val zBack = (0.0140f + 0.0008f * (1f - v)).coerceAtMost(zFront - 0.0022f)
                shellFront[r][c] = V3(px, py, zFront)
                shellBack[r][c] = V3(px, py, zBack)
            }
        }
        sculptedShell(shellFront, shellBack, smoothFront = true)

        // 19b. Sculpted lower scallop shell hinge / umbo pedestal with twin curved shell ears (y down to -0.047m)
        val umboPoly = listOf(
            V2(-0.030f, -0.022f),
            V2(-0.024f, -0.038f),
            V2(-0.012f, -0.043f),
            V2(0.000f, -0.0475f),
            V2(0.012f, -0.043f),
            V2(0.024f, -0.038f),
            V2(0.030f, -0.022f),
            V2(0.018f, -0.016f),
            V2(-0.018f, -0.016f)
        )
        extrudeBeveledPoly(umboPoly, zBack = 0.0142f, zFront = 0.0216f, bevelXY = 0.0022f, bevelZ = 0.0022f)

        // 19c. Radiant Central 3D Sphere Pearl (r = 0.0164m) blooming cleanly to z = +0.0260m
        val pearlCy = -0.006f
        val pearlR = 0.0164f
        val pearlZBase = 0.0170f
        val pearlZPeak = 0.0260f
        val pearlDz = pearlZPeak - pearlZBase
        val pearlRings = buildList {
            add(CabRing(0.0000f, 0.0152f, 0f, -1f))
            add(CabRing(pearlR * 0.96f, 0.0152f, 0f, -1f))
            add(CabRing(pearlR, pearlZBase, 1f, 0f))
            val steps = 10
            for (i in 1 until steps) {
                val phi = (PI * 0.5 * i / steps)
                val r = pearlR * cos(phi).toFloat()
                val z = pearlZBase + pearlDz * sin(phi).toFloat()
                val nr = cos(phi).toFloat() / pearlR
                val nz = sin(phi).toFloat() / pearlDz
                val nl = sqrt(nr * nr + nz * nz)
                add(CabRing(r, z, nr / nl, nz / nl))
            }
            add(CabRing(0.0000f, pearlZPeak, 0f, 1f))
        }
        lathe(segments = 32, center = V3(0f, pearlCy, 0f), rings = pearlRings)

        // Delicate 6-prong sculpted sea-crown pearl cradle ring embracing the pearl base
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(dx * 0.0155f, pearlCy + dy * 0.0155f), 0.0020f, 1.00f),
                    CabCut(V2(dx * 0.0210f, pearlCy + dy * 0.0210f), 0.0024f, 0.85f)
                ),
                low = 0.0170f,
                high = 0.0226f,
                bevel = 0.42f
            )
        }

        // 19d. Twin Curved Coral / Trident Wings flanking left & right (x in [-0.086, +0.086])
        for (sign in listOf(-1f, 1f)) {
            // Upper sweeping trident-wave wing curving gracefully to barbed tip (±0.086, +0.038)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.036f, -0.004f), 0.0056f, 0.92f),
                    CabCut(V2(sign * 0.056f, 0.010f), 0.0052f, 1.00f),
                    CabCut(V2(sign * 0.074f, 0.026f), 0.0038f, 0.90f),
                    CabCut(V2(sign * 0.0855f, 0.0375f), 0.0018f, 0.68f)
                ),
                low = 0.0144f,
                high = 0.0234f,
                bevel = 0.44f
            )

            // Mid curved trident center prong sweeping out to (±0.085, +0.002)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.040f, -0.012f), 0.0050f, 0.92f),
                    CabCut(V2(sign * 0.064f, -0.006f), 0.0044f, 1.00f),
                    CabCut(V2(sign * 0.0845f, 0.0035f), 0.0018f, 0.68f)
                ),
                low = 0.0142f,
                high = 0.0226f,
                bevel = 0.44f
            )

            // Lower sweeping coral wave scroll curling gracefully out and down to (±0.076, -0.038)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.028f, -0.022f), 0.0046f, 0.92f),
                    CabCut(V2(sign * 0.048f, -0.024f), 0.0042f, 0.98f),
                    CabCut(V2(sign * 0.066f, -0.029f), 0.0030f, 0.86f),
                    CabCut(V2(sign * 0.0760f, -0.0385f), 0.0016f, 0.66f)
                ),
                low = 0.0142f,
                high = 0.0220f,
                bevel = 0.42f
            )

            // Twin miniature droplet pearls nested in the coral fork
            boss(V3(sign * 0.058f, 0.002f, 0f), 0.0048f, 0.0165f, 0.0238f, sides = 16, bevel = 0.35f)
            boss(V3(sign * 0.046f, -0.018f, 0f), 0.0042f, 0.0165f, 0.0230f, sides = 16, bevel = 0.35f)
        }
    }

    // -------------------------------------------------------------------------
    // 20. Machine Gimmick #4: 6-Blade Swept Cyber-Valkyrie Energy Wings & Triangular Resonance Prism
    //     Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildCyberWingGimmickMesh(engine: Engine): MeshData =
        buildCyberWingGimmickRaw().upload(engine)

    internal fun buildCyberWingGimmickRaw(): RawMesh = rawMesh {
        // 20a. Central Inverted Futuristic Delta/Triangular Resonance Armor Frame
        val deltaFrame = listOf(
            V2(-0.031f, 0.025f),
            V2(0.000f, 0.032f),
            V2(0.031f, 0.025f),
            V2(0.027f, 0.012f),
            V2(0.000f, -0.0470f),
            V2(-0.027f, 0.012f)
        )
        extrudeBeveledPoly(deltaFrame, zBack = 0.0140f, zFront = 0.0206f, bevelXY = 0.0022f, bevelZ = 0.0020f)

        // Upper technological crown stabilizer fin peaking at y = +0.0485m
        val topFin = listOf(
            V2(-0.012f, 0.026f),
            V2(0.012f, 0.026f),
            V2(0.006f, 0.042f),
            V2(0.000f, 0.0485f),
            V2(-0.006f, 0.042f)
        )
        extrudeBeveledPoly(topFin, zBack = 0.0146f, zFront = 0.0226f, bevelXY = 0.0016f, bevelZ = 0.0020f)

        // Raised triangular frame border rails framing the central resonance prism
        val triRail = listOf(
            CabCut(V2(0.000f, -0.0355f), 0.0028f, 1.0f),
            CabCut(V2(0.0235f, 0.0190f), 0.0028f, 1.0f),
            CabCut(V2(-0.0235f, 0.0190f), 0.0028f, 1.0f),
            CabCut(V2(0.000f, -0.0355f), 0.0028f, 1.0f)
        )
        sweep(triRail, low = 0.0190f, high = 0.0238f, bevel = 0.44f, closed = true)

        // 20b. Sharp 3-Faceted Central Triangular Resonance Prism peaking cleanly at z = +0.0260m
        val prismApex = V3(0f, 0.001f, 0.0260f)
        val pTopL = V3(-0.0175f, 0.0155f, 0.0212f)
        val pTopR = V3(0.0175f, 0.0155f, 0.0212f)
        val pBot = V3(0.0000f, -0.0250f, 0.0212f)
        val pBaseTopL = pTopL.copy(z = 0.0192f)
        val pBaseTopR = pTopR.copy(z = 0.0192f)
        val pBaseBot = pBot.copy(z = 0.0192f)
        // Strictly outward CCW triangular prism faces (+Z)
        facetTri(pBot, pTopR, prismApex, 0.5f, 0.5f)
        facetTri(pTopR, pTopL, prismApex, 0.5f, 0.5f)
        facetTri(pTopL, pBot, prismApex, 0.5f, 0.5f)
        // Crisp prism plinth walls anchoring cleanly into the delta armor
        facetQuad(pBaseBot, pBaseTopR, pTopR, pBot)
        facetQuad(pBaseTopR, pBaseTopL, pTopL, pTopR)
        facetQuad(pBaseTopL, pBaseBot, pBot, pTopL)
        // Seal bottom of central resonance prism for watertight 2-manifold geometry
        facetTri(pBaseBot, pBaseTopL, pBaseTopR, 0.5f, 0.5f)

        // 20c. 6-Blade Swept Cyber-Valkyrie Energy Wings (3 layered technological blades per side = 6 blades total!)
        for (sign in listOf(-1f, 1f)) {
            // Wing-root hexagonal mechanical thruster-hinge pod anchoring all 3 blades
            boss(V3(sign * 0.0255f, 0.005f, 0f), 0.0096f, 0.0152f, 0.0246f, sides = 6, bevel = 0.28f)

            // Blade #1 (Upper Swept Primary Pinion Feather reaching ±0.0875, +0.0480)
            val blade1 = listOf(
                V2(sign * 0.022f, 0.014f),
                V2(sign * 0.056f, 0.036f),
                V2(sign * 0.0875f, 0.0480f),
                V2(sign * 0.072f, 0.028f),
                V2(sign * 0.046f, 0.016f),
                V2(sign * 0.024f, 0.006f)
            )
            extrudeBeveledPoly(blade1, zBack = 0.0154f, zFront = 0.0234f, bevelXY = 0.0018f, bevelZ = 0.0022f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.028f, 0.014f), 0.0024f, 0.92f),
                    CabCut(V2(sign * 0.058f, 0.031f), 0.0026f, 1.00f),
                    CabCut(V2(sign * 0.082f, 0.044f), 0.0012f, 0.70f)
                ),
                low = 0.0210f,
                high = 0.0248f,
                bevel = 0.45f
            )

            // Blade #2 (Mid High-Velocity Cyber Energy Feather reaching ±0.0850, +0.0120)
            val blade2 = listOf(
                V2(sign * 0.024f, 0.004f),
                V2(sign * 0.060f, 0.014f),
                V2(sign * 0.0850f, 0.0120f),
                V2(sign * 0.068f, -0.001f),
                V2(sign * 0.040f, -0.006f),
                V2(sign * 0.020f, -0.004f)
            )
            extrudeBeveledPoly(blade2, zBack = 0.0148f, zFront = 0.0224f, bevelXY = 0.0018f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.028f, 0.002f), 0.0022f, 0.90f),
                    CabCut(V2(sign * 0.058f, 0.008f), 0.0024f, 1.00f),
                    CabCut(V2(sign * 0.080f, 0.010f), 0.0012f, 0.70f)
                ),
                low = 0.0202f,
                high = 0.0238f,
                bevel = 0.45f
            )

            // Blade #3 (Lower Swept Stabilizer Energy Feather reaching ±0.0725, -0.0320)
            val blade3 = listOf(
                V2(sign * 0.018f, -0.010f),
                V2(sign * 0.050f, -0.014f),
                V2(sign * 0.0725f, -0.0320f),
                V2(sign * 0.054f, -0.030f),
                V2(sign * 0.030f, -0.024f),
                V2(sign * 0.012f, -0.020f)
            )
            extrudeBeveledPoly(blade3, zBack = 0.0142f, zFront = 0.0214f, bevelXY = 0.0016f, bevelZ = 0.0018f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.020f, -0.015f), 0.0020f, 0.90f),
                    CabCut(V2(sign * 0.046f, -0.021f), 0.0022f, 1.00f),
                    CabCut(V2(sign * 0.067f, -0.029f), 0.0011f, 0.70f)
                ),
                low = 0.0194f,
                high = 0.0228f,
                bevel = 0.45f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 21. Machine Gimmick #6: Vintage Art-Deco Brass Mechanical Twin-Wing V-Crown Yakumono
    //     Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildHanemonoWingGimmickMesh(engine: Engine): MeshData =
        buildHanemonoWingGimmickRaw().upload(engine)

    internal fun buildHanemonoWingGimmickRaw(): RawMesh = rawMesh {
        // 21a. Central Vintage Art-Deco Octagonal Escutcheon Chassis & Crown Finials
        val escutcheon = listOf(
            V2(-0.024f, 0.031f),
            V2(0.000f, 0.036f),
            V2(0.024f, 0.031f),
            V2(0.033f, 0.014f),
            V2(0.033f, -0.016f),
            V2(0.020f, -0.034f),
            V2(0.000f, -0.041f),
            V2(-0.020f, -0.034f),
            V2(-0.033f, -0.016f),
            V2(-0.033f, 0.014f)
        )
        extrudeBeveledPoly(escutcheon, zBack = 0.0140f, zFront = 0.0194f, bevelXY = 0.0020f, bevelZ = 0.0018f)

        // 5-Ray Stepped Art-Deco Sunburst Crown Crest peaking cleanly at y = +0.0488m
        val crownRaySpecs = arrayOf(
            // (angleDeg from +Y, length from base, baseHalfW, midHalfW)
            floatArrayOf(0f, 0.0268f, 0.0044f, 0.0032f),
            floatArrayOf(-26f, 0.0252f, 0.0036f, 0.0025f),
            floatArrayOf(26f, 0.0252f, 0.0036f, 0.0025f),
            floatArrayOf(-48f, 0.0238f, 0.0030f, 0.0020f),
            floatArrayOf(48f, 0.0238f, 0.0030f, 0.0020f)
        )
        for (spec in crownRaySpecs) {
            val rad = (90.0 - spec[0]) * PI / 180.0
            val dir = V2(cos(rad).toFloat(), sin(rad).toFloat())
            val perp = V2(-dir.y, dir.x)
            val origin = V2(0f, 0.0220f)
            val len = spec[1]
            val bw = spec[2]
            val mw = spec[3]
            val rayPoly = listOf(
                origin - perp * bw,
                origin + perp * bw,
                origin + dir * (len * 0.72f) + perp * mw,
                origin + dir * len,
                origin + dir * (len * 0.72f) - perp * mw
            )
            extrudeBeveledPoly(rayPoly, zBack = 0.0146f, zFront = 0.0226f, bevelXY = 0.0009f, bevelZ = 0.0018f)
        }

        // Lower Art-Deco stepped teardrop tail finial reaching y = -0.0480m
        val bottomFinial = listOf(
            V2(-0.0125f, -0.030f),
            V2(0.0125f, -0.030f),
            V2(0.0065f, -0.041f),
            V2(0.0000f, -0.0480f),
            V2(-0.0065f, -0.041f)
        )
        extrudeBeveledPoly(bottomFinial, zBack = 0.0144f, zFront = 0.0222f, bevelXY = 0.0014f, bevelZ = 0.0018f)

        // 21b. Exposed Interlocking Mechanical Brass Clockwork Gears + Articulated Feathered Twin Wings
        for (sign in listOf(-1f, 1f)) {
            // Primary Exposed 12-Tooth Brass Spur Gear at (+/-0.0315, +0.0045)
            val gearCx = sign * 0.0315f
            val gearCy = 0.0045f
            spurGearRing(
                cx = gearCx,
                cy = gearCy,
                zLow = 0.0150f,
                zHigh = 0.0226f,
                rInner = 0.0062f,
                rRoot = 0.0124f,
                rTip = 0.0154f,
                teeth = 12,
                bevel = 0.00050f
            )
            // 4 clockwork gear spokes + machined hex axle nut
            for (k in 0 until 4) {
                val a = (k * 90.0 + 45.0) * PI / 180.0
                val c = cos(a).toFloat()
                val s = sin(a).toFloat()
                sweep(
                    listOf(
                        CabCut(V2(gearCx + c * 0.0032f, gearCy + s * 0.0032f), 0.0014f, 1.0f),
                        CabCut(V2(gearCx + c * 0.0085f, gearCy + s * 0.0085f), 0.0014f, 1.0f)
                    ),
                    low = 0.0162f,
                    high = 0.0214f,
                    bevel = 0.40f
                )
            }
            boss(V3(gearCx, gearCy, 0f), 0.0048f, 0.0154f, 0.0242f, sides = 6, bevel = 0.30f)

            // Meshing Secondary Exposed 10-Tooth Lower Brass Pinion Gear at (+/-0.0225, -0.0195)
            val pinCx = sign * 0.0225f
            val pinCy = -0.0195f
            spurGearRing(
                cx = pinCx,
                cy = pinCy,
                zLow = 0.0146f,
                zHigh = 0.0214f,
                rInner = 0.0038f,
                rRoot = 0.0078f,
                rTip = 0.0102f,
                teeth = 10,
                bevel = 0.00045f
            )
            boss(V3(pinCx, pinCy, 0f), 0.0034f, 0.0150f, 0.0230f, sides = 6, bevel = 0.30f)

            // Mechanical brass articulated wing-knuckle linkage arm + pivot rivet
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0315f, 0.0045f), 0.0032f, 1.00f),
                    CabCut(V2(sign * 0.0445f, 0.0110f), 0.0038f, 0.96f)
                ),
                low = 0.0176f,
                high = 0.0238f,
                bevel = 0.42f
            )
            boss(V3(sign * 0.0435f, 0.0105f, 0f), 0.0044f, 0.0156f, 0.0244f, sides = 8, bevel = 0.30f)

            // 4 Articulated Overlapping Stepped Art-Deco Feathered Brass Wing Plates (x out to +/-0.0870m!)
            // Feather #1 (Primary sweeping upper pinion plume reaching +/-0.0870, +0.0445)
            val feather1 = listOf(
                V2(sign * 0.036f, 0.016f),
                V2(sign * 0.062f, 0.036f),
                V2(sign * 0.0870f, 0.0445f),
                V2(sign * 0.078f, 0.026f),
                V2(sign * 0.056f, 0.014f),
                V2(sign * 0.038f, 0.007f)
            )
            extrudeBeveledPoly(feather1, zBack = 0.0154f, zFront = 0.0234f, bevelXY = 0.0016f, bevelZ = 0.0022f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.042f, 0.014f), 0.0020f, 0.92f),
                    CabCut(V2(sign * 0.064f, 0.028f), 0.0022f, 1.00f),
                    CabCut(V2(sign * 0.082f, 0.040f), 0.0011f, 0.72f)
                ),
                low = 0.0210f,
                high = 0.0246f,
                bevel = 0.45f
            )

            // Feather #2 (Secondary mid-upper Art-Deco brass feather reaching +/-0.0855, +0.0185)
            val feather2 = listOf(
                V2(sign * 0.038f, 0.008f),
                V2(sign * 0.064f, 0.020f),
                V2(sign * 0.0855f, 0.0185f),
                V2(sign * 0.074f, 0.005f),
                V2(sign * 0.048f, -0.002f),
                V2(sign * 0.036f, -0.002f)
            )
            extrudeBeveledPoly(feather2, zBack = 0.0148f, zFront = 0.0224f, bevelXY = 0.0016f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.042f, 0.004f), 0.0018f, 0.90f),
                    CabCut(V2(sign * 0.064f, 0.013f), 0.0020f, 1.00f),
                    CabCut(V2(sign * 0.081f, 0.016f), 0.0010f, 0.72f)
                ),
                low = 0.0202f,
                high = 0.0238f,
                bevel = 0.45f
            )

            // Feather #3 (Mid-lower aerodynamic brass vane reaching +/-0.0785, -0.0065)
            val feather3 = listOf(
                V2(sign * 0.034f, -0.003f),
                V2(sign * 0.058f, 0.002f),
                V2(sign * 0.0785f, -0.0065f),
                V2(sign * 0.064f, -0.016f),
                V2(sign * 0.038f, -0.014f),
                V2(sign * 0.030f, -0.011f)
            )
            extrudeBeveledPoly(feather3, zBack = 0.0144f, zFront = 0.0216f, bevelXY = 0.0015f, bevelZ = 0.0018f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.036f, -0.007f), 0.0017f, 0.90f),
                    CabCut(V2(sign * 0.058f, -0.006f), 0.0019f, 1.00f),
                    CabCut(V2(sign * 0.074f, -0.008f), 0.0010f, 0.72f)
                ),
                low = 0.0196f,
                high = 0.0230f,
                bevel = 0.45f
            )

            // Feather #4 (Lower curved covert brass feather reaching +/-0.0650, -0.0295)
            val feather4 = listOf(
                V2(sign * 0.028f, -0.014f),
                V2(sign * 0.048f, -0.016f),
                V2(sign * 0.0650f, -0.0295f),
                V2(sign * 0.048f, -0.032f),
                V2(sign * 0.030f, -0.025f),
                V2(sign * 0.022f, -0.022f)
            )
            extrudeBeveledPoly(feather4, zBack = 0.0140f, zFront = 0.0208f, bevelXY = 0.0014f, bevelZ = 0.0018f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.030f, -0.019f), 0.0015f, 0.90f),
                    CabCut(V2(sign * 0.048f, -0.023f), 0.0017f, 1.00f),
                    CabCut(V2(sign * 0.060f, -0.029f), 0.0009f, 0.72f)
                ),
                low = 0.0190f,
                high = 0.0222f,
                bevel = 0.44f
            )
        }

        // 21c. Proud Sculpted Central Vintage Art-Deco "V" Brass Badge peaking cleanly at z = +0.0258m!
        val badgeFrame = listOf(
            V2(-0.0245f, 0.0245f),
            V2(0.0000f, 0.0285f),
            V2(0.0245f, 0.0245f),
            V2(0.0210f, -0.0060f),
            V2(0.0000f, -0.0300f),
            V2(-0.0210f, -0.0060f)
        )
        extrudeBeveledPoly(badgeFrame, zBack = 0.0178f, zFront = 0.0220f, bevelXY = 0.0018f, bevelZ = 0.0018f)

        sculptedArtDecoV(
            cx = 0f,
            cy = 0.0005f,
            halfW = 0.0210f,
            halfH = 0.0220f,
            stroke = 0.0062f,
            zLow = 0.0202f,
            zMid = 0.0242f,
            zHigh = 0.0258f
        )

        // Small vintage Art-Deco diamond crown jewel nestled cleanly inside the top valley of the "V"
        diamondGem(
            cx = 0f,
            cy = 0.0155f,
            cz = 0.0224f,
            rx = 0.0052f,
            ry = 0.0066f,
            depthFront = 0.0032f,
            depthBack = 0.0016f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 21b. Machine Gimmick #7: Haou / Hokuto Seven-Star Battle Crest & Clenched Gauntlet Emblem
    //      Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.050, +0.050], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildHaouFistEmblemGimmickMesh(engine: Engine): MeshData =
        buildHaouFistEmblemGimmickRaw().upload(engine)

    internal fun buildHaouFistEmblemGimmickRaw(): RawMesh = rawMesh {
        // 21b-a. Heavy Forged Hexagonal Iron-Plate Backing & Armored Perimeter Frame
        val ironHexBacking = listOf(
            V2(-0.026f, 0.036f),
            V2(0.026f, 0.036f),
            V2(0.044f, 0.000f),
            V2(0.026f, -0.036f),
            V2(-0.026f, -0.036f),
            V2(-0.044f, 0.000f)
        )
        extrudeBeveledPoly(ironHexBacking, zBack = 0.0140f, zFront = 0.0196f, bevelXY = 0.0024f, bevelZ = 0.0018f)

        // Heavy chamfered perimeter iron bezel bars outlining the hexagonal battle plate
        val hexFramePath = listOf(
            CabCut(V2(-0.0245f, 0.0332f), 0.0032f, 1.0f),
            CabCut(V2(0.0245f, 0.0332f), 0.0032f, 1.0f),
            CabCut(V2(0.0408f, 0.0000f), 0.0034f, 1.0f),
            CabCut(V2(0.0245f, -0.0332f), 0.0032f, 1.0f),
            CabCut(V2(-0.0245f, -0.0332f), 0.0032f, 1.0f),
            CabCut(V2(-0.0408f, 0.0000f), 0.0034f, 1.0f),
            CabCut(V2(-0.0245f, 0.0332f), 0.0032f, 1.0f)
        )
        sweep(hexFramePath, low = 0.0182f, high = 0.0234f, bevel = 0.42f, closed = true)

        // 6 forged hexagonal armor corner bolts locking the backing plate
        val hexBoltCoords = arrayOf(
            V2(-0.0245f, 0.0332f),
            V2(0.0245f, 0.0332f),
            V2(0.0408f, 0.0000f),
            V2(0.0245f, -0.0332f),
            V2(-0.0245f, -0.0332f),
            V2(-0.0408f, 0.0000f)
        )
        for (p in hexBoltCoords) {
            boss(V3(p.x, p.y, 0f), 0.0040f, 0.0180f, 0.0244f, sides = 6, bevel = 0.28f)
        }

        // Armored top battle-crest spike reaching y = +0.0488m & lower anvil chin-fang reaching y = -0.0486m
        val topCrest = listOf(
            V2(-0.0155f, 0.030f),
            V2(0.0155f, 0.030f),
            V2(0.0085f, 0.042f),
            V2(0.0000f, 0.0488f),
            V2(-0.0085f, 0.042f)
        )
        extrudeBeveledPoly(topCrest, zBack = 0.0146f, zFront = 0.0230f, bevelXY = 0.0014f, bevelZ = 0.0020f)
        sweep(
            listOf(CabCut(V2(0f, 0.032f), 0.0022f, 1.0f), CabCut(V2(0f, 0.046f), 0.0011f, 0.78f)),
            low = 0.0204f,
            high = 0.0248f,
            bevel = 0.44f
        )

        val botAnvil = listOf(
            V2(-0.0165f, -0.030f),
            V2(-0.0085f, -0.042f),
            V2(0.0000f, -0.0486f),
            V2(0.0085f, -0.042f),
            V2(0.0165f, -0.030f)
        )
        extrudeBeveledPoly(botAnvil, zBack = 0.0144f, zFront = 0.0226f, bevelXY = 0.0014f, bevelZ = 0.0020f)
        sweep(
            listOf(CabCut(V2(0f, -0.032f), 0.0022f, 1.0f), CabCut(V2(0f, -0.046f), 0.0011f, 0.78f)),
            low = 0.0200f,
            high = 0.0244f,
            bevel = 0.44f
        )

        // 21b-b. Twin Heavy Horizontal Shock-Collar Bars across upper & lower battle plate
        for (barY in floatArrayOf(0.0218f, -0.0222f)) {
            val collarBar = listOf(
                V2(-0.056f, barY - 0.0046f),
                V2(0.056f, barY - 0.0046f),
                V2(0.059f, barY),
                V2(0.056f, barY + 0.0046f),
                V2(-0.056f, barY + 0.0046f),
                V2(-0.059f, barY)
            )
            extrudeBeveledPoly(collarBar, zBack = 0.0156f, zFront = 0.0236f, bevelXY = 0.0012f, bevelZ = 0.0018f)

            // Twin proud shock-rib rails flanking a recessed center channel
            for (dy in floatArrayOf(-0.0028f, 0.0028f)) {
                sweep(
                    listOf(
                        CabCut(V2(-0.053f, barY + dy), 0.0013f, 0.96f),
                        CabCut(V2(0.000f, barY + dy), 0.0014f, 1.00f),
                        CabCut(V2(0.053f, barY + dy), 0.0013f, 0.96f)
                    ),
                    low = 0.0218f,
                    high = 0.0246f,
                    bevel = 0.44f
                )
            }

            // Heavy outer hydraulic shock-collar clamps anchoring the volcanic side wings
            for (sign in listOf(-1f, 1f)) {
                boss(V3(sign * 0.048f, barY, 0f), 0.0062f, 0.0160f, 0.0246f, sides = 8, bevel = 0.28f)
            }
        }

        // 21b-c. Twin Jagged Volcanic Flame-Blade Side Wings (strictly x in [-0.0872, +0.0872])
        for (sign in listOf(-1f, 1f)) {
            // Primary Upper Volcanic Flame-Blade with fierce jagged trailing edge notch
            val upperFlame = listOf(
                V2(sign * 0.036f, 0.016f),
                V2(sign * 0.058f, 0.033f),
                V2(sign * 0.066f, 0.028f),
                V2(sign * 0.0870f, 0.0445f),
                V2(sign * 0.078f, 0.024f),
                V2(sign * 0.069f, 0.020f),
                V2(sign * 0.054f, 0.010f),
                V2(sign * 0.038f, 0.008f)
            )
            extrudeBeveledPoly(upperFlame, zBack = 0.0148f, zFront = 0.0230f, bevelXY = 0.0015f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.042f, 0.015f), 0.0024f, 0.90f),
                    CabCut(V2(sign * 0.064f, 0.026f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.083f, 0.040f), 0.0012f, 0.72f)
                ),
                low = 0.0204f,
                high = 0.0248f,
                bevel = 0.45f
            )

            // Mid Jagged Volcanic Cleaver Blade flaring horizontally out to ±0.0858m
            val midBlade = listOf(
                V2(sign * 0.039f, 0.008f),
                V2(sign * 0.062f, 0.014f),
                V2(sign * 0.068f, 0.009f),
                V2(sign * 0.0858f, 0.0055f),
                V2(sign * 0.074f, -0.005f),
                V2(sign * 0.062f, -0.003f),
                V2(sign * 0.048f, -0.011f),
                V2(sign * 0.038f, -0.006f)
            )
            extrudeBeveledPoly(midBlade, zBack = 0.0144f, zFront = 0.0224f, bevelXY = 0.0015f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.042f, 0.001f), 0.0023f, 0.92f),
                    CabCut(V2(sign * 0.064f, 0.004f), 0.0026f, 1.00f),
                    CabCut(V2(sign * 0.082f, 0.005f), 0.0012f, 0.70f)
                ),
                low = 0.0198f,
                high = 0.0242f,
                bevel = 0.45f
            )

            // Lower Slashing Volcanic Fang Blade curving downward to (±0.0772, -0.0362)
            val lowerFlame = listOf(
                V2(sign * 0.034f, -0.012f),
                V2(sign * 0.056f, -0.014f),
                V2(sign * 0.0772f, -0.0362f),
                V2(sign * 0.063f, -0.034f),
                V2(sign * 0.054f, -0.026f),
                V2(sign * 0.034f, -0.024f)
            )
            extrudeBeveledPoly(lowerFlame, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0014f, bevelZ = 0.0018f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.040f, -0.018f), 0.0021f, 0.90f),
                    CabCut(V2(sign * 0.058f, -0.024f), 0.0024f, 1.00f),
                    CabCut(V2(sign * 0.073f, -0.033f), 0.0011f, 0.72f)
                ),
                low = 0.0192f,
                high = 0.0234f,
                bevel = 0.44f
            )

            // Fierce upper volcanic magma spur horn flanking the top shock-collar clamp
            val magmaSpur = listOf(
                V2(sign * 0.046f, 0.024f),
                V2(sign * 0.064f, 0.043f),
                V2(sign * 0.058f, 0.026f)
            )
            extrudeBeveledPoly(magmaSpur, zBack = 0.0146f, zFront = 0.0222f, bevelXY = 0.0010f, bevelZ = 0.0018f)
        }

        // 21b-d. Sculpted Clenched Armored Gauntlet Emblem nested cleanly behind the 7-star relief
        // Heavy wrist-cuff brace plate
        val wristCuff = listOf(
            V2(-0.022f, -0.0175f),
            V2(0.022f, -0.0175f),
            V2(0.024f, -0.0105f),
            V2(-0.024f, -0.0105f)
        )
        extrudeBeveledPoly(wristCuff, zBack = 0.0176f, zFront = 0.0218f, bevelXY = 0.0010f, bevelZ = 0.0012f)

        // 4 armored clenched knuckle-guard ridges across the fist core
        val knuckleXs = floatArrayOf(-0.0165f, -0.0055f, 0.0055f, 0.0165f)
        val knuckleTopYs = floatArrayOf(0.0145f, 0.0165f, 0.0162f, 0.0138f)
        for (k in knuckleXs.indices) {
            val kx = knuckleXs[k]
            val kyTop = knuckleTopYs[k]
            val plate = listOf(
                V2(kx - 0.0044f, -0.0105f),
                V2(kx + 0.0044f, -0.0105f),
                V2(kx + 0.0040f, kyTop),
                V2(kx - 0.0040f, kyTop)
            )
            extrudeBeveledPoly(plate, zBack = 0.0178f, zFront = 0.0222f, bevelXY = 0.0009f, bevelZ = 0.0012f)
        }

        // Curved armored thumb-guard bar locking diagonally across the lower gauntlet face
        sweep(
            listOf(
                CabCut(V2(-0.020f, -0.012f), 0.0034f, 0.92f),
                CabCut(V2(-0.004f, -0.007f), 0.0038f, 1.00f),
                CabCut(V2(0.012f, -0.009f), 0.0032f, 0.88f)
            ),
            low = 0.0190f,
            high = 0.0226f,
            bevel = 0.42f
        )

        // 21b-e. Bold Central Relief Crimson-Star Constellation Crest
        // 4-star bowl (Dubhe, Merak, Phecda, Megrez) + 3-star handle (Alioth, Mizar, Alkaid)
        val dipperStars = arrayOf(
            V2(0.0225f, 0.0135f),   // 0: Dubhe (bowl top-right)
            V2(0.0255f, -0.0015f),  // 1: Merak (bowl bot-right)
            V2(0.0080f, -0.0040f),  // 2: Phecda (bowl bot-left)
            V2(0.0060f, 0.0105f),   // 3: Megrez (bowl top-left / junction)
            V2(-0.0060f, 0.0130f),  // 4: Alioth (handle 1)
            V2(-0.0175f, 0.0070f),  // 5: Mizar (handle 2)
            V2(-0.0265f, -0.0065f)  // 6: Alkaid (handle tip)
        )
        val dipperLinks = arrayOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 0,
            3 to 4, 4 to 5, 5 to 6
        )
        // Crisp forged constellation connector beams linking the 7 stars
        for ((aIdx, bIdx) in dipperLinks) {
            sweep(
                listOf(
                    CabCut(dipperStars[aIdx], 0.0013f, 1.0f),
                    CabCut(dipperStars[bIdx], 0.0013f, 1.0f)
                ),
                low = 0.0216f,
                high = 0.0242f,
                bevel = 0.42f
            )
        }
        // 7 crisp oversized faceted diamond stars (peaking cleanly at z = +0.0259m <= 0.0260m!)
        val starRx = floatArrayOf(0.0048f, 0.0044f, 0.0042f, 0.0045f, 0.0043f, 0.0046f, 0.0052f)
        val starRy = floatArrayOf(0.0056f, 0.0052f, 0.0049f, 0.0053f, 0.0051f, 0.0054f, 0.0060f)
        for (i in dipperStars.indices) {
            val s = dipperStars[i]
            diamondGem(
                cx = s.x,
                cy = s.y,
                cz = 0.0231f,
                rx = starRx[i],
                ry = starRy[i],
                depthFront = 0.0028f,
                depthBack = 0.0023f,
                uBase = i / 6f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 21c. Machine Gimmick #8: Phantom Heist Emerald-Cut Diamond Vault Crest,
    //      12-Tooth Combination Safe-Dial Ring & Swept Golden Heist Trigger-Wings
    //      Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.044, +0.044], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildLupinTriggerEmblemGimmickMesh(engine: Engine): MeshData =
        buildLupinTriggerEmblemGimmickRaw().upload(engine)

    internal fun buildLupinTriggerEmblemGimmickRaw(): RawMesh = rawMesh {
        // 21c-a. Sculpted Chamfered Octagonal Bank-Vault Backing Chassis + Top/Bottom Crest Finials
        val vaultBacking = listOf(
            V2(-0.028f, 0.032f),
            V2(0.028f, 0.032f),
            V2(0.042f, 0.016f),
            V2(0.042f, -0.016f),
            V2(0.028f, -0.032f),
            V2(-0.028f, -0.032f),
            V2(-0.042f, -0.016f),
            V2(-0.042f, 0.016f)
        )
        extrudeBeveledPoly(vaultBacking, zBack = 0.0140f, zFront = 0.0186f, bevelXY = 0.0022f, bevelZ = 0.0016f)

        // Top 12-o'clock vault combination index crown finial (strictly y <= +0.0432m)
        val topIndexFinial = listOf(
            V2(-0.0165f, 0.028f),
            V2(0.0165f, 0.028f),
            V2(0.0105f, 0.038f),
            V2(0.0000f, 0.0432f),
            V2(-0.0105f, 0.038f)
        )
        extrudeBeveledPoly(topIndexFinial, zBack = 0.0146f, zFront = 0.0226f, bevelXY = 0.0014f, bevelZ = 0.0018f)
        // Sharp downward-pointing 12-o'clock combination marker arrow ridge
        sweep(
            listOf(
                CabCut(V2(0f, 0.0410f), 0.0014f, 0.85f),
                CabCut(V2(0f, 0.0335f), 0.0026f, 1.00f)
            ),
            low = 0.0204f,
            high = 0.0246f,
            bevel = 0.44f
        )

        // Bottom sculpted heist trigger-lock chin finial (strictly y >= -0.0432m)
        val botLockFinial = listOf(
            V2(-0.0165f, -0.028f),
            V2(-0.0105f, -0.038f),
            V2(0.0000f, -0.0432f),
            V2(0.0105f, -0.038f),
            V2(0.0165f, -0.028f)
        )
        extrudeBeveledPoly(botLockFinial, zBack = 0.0144f, zFront = 0.0222f, bevelXY = 0.0014f, bevelZ = 0.0018f)
        sweep(
            listOf(
                CabCut(V2(0f, -0.0330f), 0.0024f, 1.00f),
                CabCut(V2(0f, -0.0410f), 0.0013f, 0.82f)
            ),
            low = 0.0200f,
            high = 0.0242f,
            bevel = 0.44f
        )

        // 4 horizontal bank-vault locking bolt cylinders anchoring the safe chassis to the trigger-wings
        for (sy in listOf(-1f, 1f)) {
            cylinderX(cy = sy * 0.0168f, cz = 0.0188f, xMin = -0.0465f, xMax = -0.0315f, r = 0.0032f, segments = 16)
            cylinderX(cy = sy * 0.0168f, cz = 0.0188f, xMin = 0.0315f, xMax = 0.0465f, r = 0.0032f, segments = 16)
        }

        // 21c-b. Intricate 12-Tooth Combination Safe-Dial Ring surrounding the central Emerald Diamond
        spurGearRing(
            cx = 0f,
            cy = 0f,
            zLow = 0.0156f,
            zHigh = 0.0226f,
            rInner = 0.0222f,
            rRoot = 0.0284f,
            rTip = 0.0342f,
            teeth = 12,
            bevel = 0.00075f
        )

        // Raised inner stepped combination vernier bezel ring
        arc(
            center = V2(0f, 0f),
            radius = 0.0234f,
            width = 0.0020f,
            low = 0.0188f,
            high = 0.0234f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 12 precision combination safe-dial index lugs radially ringing the dial face
        for (i in 0 until 12) {
            val a = (90.0 - i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isMajor = i % 3 == 0
            sweep(
                listOf(
                    CabCut(V2(c * 0.0244f, s * 0.0244f), if (isMajor) 0.0021f else 0.0014f, 0.95f),
                    CabCut(V2(c * 0.0308f, s * 0.0308f), if (isMajor) 0.0023f else 0.0015f, 1.00f)
                ),
                low = 0.0208f,
                high = if (isMajor) 0.0242f else 0.0236f,
                bevel = 0.42f
            )
        }

        // 4 cardinal vault-spoke lock bridges locking the safe-dial ring to the emerald diamond bezel
        for (i in 0 until 4) {
            val a = (i * 90.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0155f, s * 0.0155f), 0.0030f, 1.00f),
                    CabCut(V2(c * 0.0238f, s * 0.0238f), 0.0026f, 0.92f)
                ),
                low = 0.0176f,
                high = 0.0228f,
                bevel = 0.42f
            )
        }

        // 21c-c. Sleek Swept Golden Heist Trigger-Wings flanking Left & Right (x in [-0.0870, +0.0870])
        for (sign in listOf(-1f, 1f)) {
            // Primary Upper Swept Heist Wing Blade sweeping cleanly to (±0.0870, +0.0285)
            val upperTriggerWing = listOf(
                V2(sign * 0.031f, 0.006f),
                V2(sign * 0.048f, 0.022f),
                V2(sign * 0.068f, 0.030f),
                V2(sign * 0.0870f, 0.0285f),
                V2(sign * 0.075f, 0.015f),
                V2(sign * 0.056f, 0.008f),
                V2(sign * 0.033f, -0.002f)
            )
            extrudeBeveledPoly(upperTriggerWing, zBack = 0.0144f, zFront = 0.0228f, bevelXY = 0.0018f, bevelZ = 0.0022f)

            // Crisp beveled upper wing leading-edge specular ridge
            sweep(
                listOf(
                    CabCut(V2(sign * 0.036f, 0.009f), 0.0024f, 0.92f),
                    CabCut(V2(sign * 0.058f, 0.020f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.083f, 0.026f), 0.0013f, 0.76f)
                ),
                low = 0.0202f,
                high = 0.0246f,
                bevel = 0.45f
            )

            // Mid Sleek Speed-Line Trigger Spear Blade tucked between upper & lower wings out to ±0.0825m
            val midSpearWing = listOf(
                V2(sign * 0.033f, 0.002f),
                V2(sign * 0.064f, 0.006f),
                V2(sign * 0.0825f, 0.000f),
                V2(sign * 0.066f, -0.008f),
                V2(sign * 0.034f, -0.007f)
            )
            extrudeBeveledPoly(midSpearWing, zBack = 0.0146f, zFront = 0.0222f, bevelXY = 0.0014f, bevelZ = 0.0018f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.036f, -0.002f), 0.0019f, 0.90f),
                    CabCut(V2(sign * 0.062f, 0.000f), 0.0022f, 1.00f),
                    CabCut(V2(sign * 0.079f, 0.000f), 0.0011f, 0.74f)
                ),
                low = 0.0196f,
                high = 0.0238f,
                bevel = 0.45f
            )

            // Lower Swept Heist Trigger-Guard Wing Fin hooking sleekly to (±0.0785, -0.0245)
            val lowerTriggerWing = listOf(
                V2(sign * 0.030f, -0.010f),
                V2(sign * 0.056f, -0.011f),
                V2(sign * 0.0785f, -0.0245f),
                V2(sign * 0.064f, -0.0345f),
                V2(sign * 0.046f, -0.0295f),
                V2(sign * 0.029f, -0.021f)
            )
            extrudeBeveledPoly(lowerTriggerWing, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0016f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.034f, -0.016f), 0.0022f, 0.90f),
                    CabCut(V2(sign * 0.056f, -0.022f), 0.0025f, 1.00f),
                    CabCut(V2(sign * 0.074f, -0.025f), 0.0012f, 0.76f)
                ),
                low = 0.0192f,
                high = 0.0236f,
                bevel = 0.44f
            )

            // Diamond-stud inlays seated in chamfered hexagonal bezels along each swept heist wing (4 per side)
            val wingStuds = arrayOf(
                Triple(0.047f, 0.0145f, 0.0036f),
                Triple(0.060f, 0.0205f, 0.0032f),
                Triple(0.073f, 0.0235f, 0.0026f),
                Triple(0.053f, -0.0215f, 0.0032f)
            )
            for ((idx, stud) in wingStuds.withIndex()) {
                val sx = sign * stud.first
                val sy = stud.second
                val sr = stud.third
                boss(V3(sx, sy, 0f), r = sr * 1.15f, low = 0.0206f, high = 0.0234f, sides = 6, bevel = 0.30f)
                diamondGem(
                    cx = sx,
                    cy = sy,
                    cz = 0.0226f,
                    rx = sr * 0.88f,
                    ry = sr * 1.08f,
                    depthFront = 0.0026f,
                    depthBack = 0.0018f,
                    uBase = (idx + 0.5f) / wingStuds.size
                )
            }
        }

        // 21c-d. Bold Central Faceted Emerald-Cut Diamond Vault Crest peaking cleanly at z = +0.0260m
        val bezelRx = 0.0196f
        val bezelRy = 0.0234f
        val bezelCut = 0.0064f
        val emeraldBezel = listOf(
            V2(-bezelRx + bezelCut, -bezelRy),
            V2(bezelRx - bezelCut, -bezelRy),
            V2(bezelRx, -bezelRy + bezelCut),
            V2(bezelRx, bezelRy - bezelCut),
            V2(bezelRx - bezelCut, bezelRy),
            V2(-bezelRx + bezelCut, bezelRy),
            V2(-bezelRx, bezelRy - bezelCut),
            V2(-bezelRx, -bezelRy + bezelCut)
        )
        extrudeBeveledPoly(emeraldBezel, zBack = 0.0170f, zFront = 0.0226f, bevelXY = 0.0016f, bevelZ = 0.0018f)

        // 4 sculpted luxury corner claw prongs gripping the emerald-cut bevel corners
        for (sx in listOf(-1f, 1f)) {
            for (sy in listOf(-1f, 1f)) {
                boss(
                    V3(sx * 0.0156f, sy * 0.0188f, 0f),
                    r = 0.0026f,
                    low = 0.0202f,
                    high = 0.0246f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // Multi-tier step-cut faceted Emerald-Cut Diamond Crest (strictly closed & peaking at z = +0.0260m!)
        emeraldCutDiamond(
            cx = 0f,
            cy = 0f,
            rx = 0.0170f,
            ry = 0.0206f,
            cornerCut = 0.0056f,
            zBase = 0.0206f,
            zGirdle = 0.0220f,
            zStep1 = 0.0235f,
            zStep2 = 0.0249f,
            zTable = 0.0257f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21d. Machine Gimmick #9: Sengoku Crossed Sculpted Katana Blades,
    //      Samurai Kabuto Crescent-Horn Crest (三日月前立て) & Faceted Kamon Sun-Crest Medallion
    //      Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.044, +0.044], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildSengokuKatanaGimmickMesh(engine: Engine): MeshData =
        buildSengokuKatanaGimmickRaw().upload(engine)

    internal fun buildSengokuKatanaGimmickRaw(): RawMesh = rawMesh {
        // 21d-a. Forged Samurai Kabuto Armored Backing Shield, Top Maedate Crown Finial & Lower Shikoro Lamellae
        val kabutoBacking = listOf(
            V2(-0.028f, 0.028f),
            V2(0.028f, 0.028f),
            V2(0.040f, 0.010f),
            V2(0.036f, -0.016f),
            V2(0.024f, -0.030f),
            V2(-0.024f, -0.030f),
            V2(-0.036f, -0.016f),
            V2(-0.040f, 0.010f)
        )
        extrudeBeveledPoly(kabutoBacking, zBack = 0.0140f, zFront = 0.0176f, bevelXY = 0.0020f, bevelZ = 0.0014f)

        // Top Kabuto Maedate Flame-Spear Finial peaking cleanly at y = +0.0432m (strictly <= +0.044)
        val topKabutoFinial = listOf(
            V2(-0.0170f, 0.024f),
            V2(0.0170f, 0.024f),
            V2(0.0105f, 0.036f),
            V2(0.0000f, 0.0432f),
            V2(-0.0105f, 0.036f)
        )
        extrudeBeveledPoly(topKabutoFinial, zBack = 0.0144f, zFront = 0.0222f, bevelXY = 0.0014f, bevelZ = 0.0018f)
        sweep(
            listOf(
                CabCut(V2(0f, 0.0260f), 0.0024f, 1.00f),
                CabCut(V2(0f, 0.0405f), 0.0012f, 0.80f)
            ),
            low = 0.0200f,
            high = 0.0244f,
            bevel = 0.44f
        )

        // Lower Stepped Armored Shikoro (錣 — samurai neck-guard) Chin Plate reaching y = -0.0428m
        val botShikoro = listOf(
            V2(-0.0220f, -0.024f),
            V2(-0.0140f, -0.036f),
            V2(0.0000f, -0.0428f),
            V2(0.0140f, -0.036f),
            V2(0.0220f, -0.024f)
        )
        extrudeBeveledPoly(botShikoro, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0014f, bevelZ = 0.0018f)
        // 3 horizontal armored shikoro lamellae lames across the lower chin guard
        val lameSpecs = arrayOf(
            Triple(-0.0285f, 0.0175f, 0.0234f),
            Triple(-0.0338f, 0.0135f, 0.0236f),
            Triple(-0.0385f, 0.0078f, 0.0232f)
        )
        for ((ly, lx, lz) in lameSpecs) {
            sweep(
                listOf(
                    CabCut(V2(-lx, ly + 0.0014f), 0.0014f, 0.88f),
                    CabCut(V2(0f, ly), 0.0017f, 1.00f),
                    CabCut(V2(lx, ly + 0.0014f), 0.0014f, 0.88f)
                ),
                low = 0.0196f,
                high = lz,
                bevel = 0.42f
            )
        }

        // Twin Sculpted Kabuto Fukigaeshi (吹返 — flared helmet ear-guard wings) flanking the crest
        for (sign in listOf(-1f, 1f)) {
            val fukigaeshi = listOf(
                V2(sign * 0.030f, 0.016f),
                V2(sign * 0.049f, 0.022f),
                V2(sign * 0.056f, 0.010f),
                V2(sign * 0.048f, -0.004f),
                V2(sign * 0.032f, -0.002f)
            )
            extrudeBeveledPoly(fukigaeshi, zBack = 0.0144f, zFront = 0.0204f, bevelXY = 0.0014f, bevelZ = 0.0016f)
            boss(V3(sign * 0.0455f, 0.0110f, 0f), r = 0.0032f, low = 0.0186f, high = 0.0224f, sides = 8, bevel = 0.30f)
        }

        // 21d-b. Twin Crossed Sculpted Curved Katana Blades (日本刀 — Shinogi-Zukuri Beveled Geometry)
        //        with Ornamental Tsuba Handguards, Habaki Collars & Diamond-Wrapped Tsuka Hilts!
        //        Tips sweep cleanly to (±0.0866, +0.0378); hilts & kashira pommels lock at (∓0.081, -0.037).
        for (sign in listOf(-1f, 1f)) {
            val zOff = if (sign > 0f) 0.0000f else 0.0003f
            curvedKatanaAssembly(
                sign = sign,
                pivotY = -0.0040f,
                angleDeg = 22.5f,
                zBack = 0.0144f + zOff,
                zMune = 0.0178f + zOff,
                zShinogi = 0.0210f + zOff,
                zHa = 0.0172f + zOff
            )
        }

        // 21d-c. Gleaming Samurai Kabuto Crescent-Horn Crest (三日月前立て — Date Masamune Style)
        //        Sweeps heroically in front of the crossed katanas (x in [-0.062, +0.062], y up to +0.0424)
        kabutoCrescentHorn(
            cx = 0f,
            cy = 0.0155f,
            rx = 0.0575f,
            ry = 0.0385f,
            halfSpanDeg = 132f,
            wBelly = 0.0068f,
            zBack = 0.0192f,
            zEdge = 0.0222f,
            zRidge = 0.0252f,
            steps = 28
        )

        // Secondary nested inner crescent filigree brow ridge catching studio specular streaks
        kabutoCrescentHorn(
            cx = 0f,
            cy = 0.0135f,
            rx = 0.0455f,
            ry = 0.0315f,
            halfSpanDeg = 112f,
            wBelly = 0.0026f,
            zBack = 0.0206f,
            zEdge = 0.0228f,
            zRidge = 0.0246f,
            steps = 22
        )

        // 21d-d. Central Faceted Kamon Sun-Crest Medallion (家紋日輪紋章) peaking cleanly at z = +0.0260m!
        kamonSunMedallion(
            cx = 0f,
            cy = 0.0005f,
            outerR = 0.0216f,
            rayOuterR = 0.0242f,
            jewelR = 0.0114f,
            zBase = 0.0180f,
            zRingTop = 0.0238f,
            zRayTop = 0.0248f,
            zPeak = 0.0260f
        )

        // 4 Samurai Hoshi (星 — golden dome armor studs) anchoring the Kamon medallion cardinal diagonals
        for (i in 0 until 4) {
            val ang = (i * 90.0 + 45.0) * PI / 180.0
            val sx = cos(ang).toFloat() * 0.0176f
            val sy = 0.0005f + sin(ang).toFloat() * 0.0176f
            boss(V3(sx, sy, 0f), r = 0.0028f, low = 0.0216f, high = 0.0250f, sides = 10, bevel = 0.34f)
        }
    }

    // -------------------------------------------------------------------------
    // 21e. Machine Gimmick #10: Stellar Angel Six-Winged Celestial Seraph Halo Crest
    //      Three layered feathered archangel wing-tiers sweeping symmetrically left & right
    //      with crisp beveled feather quills, framing a pierced 12-ray Gothic Rose-Window
    //      Halo Ring and a radiant central 8-Point Star Sapphire Crystal Boss!
    //      Local origin (0, 0, 0), x in [-0.088, +0.088], y in [-0.044, +0.044], z in [+0.014, +0.026]
    // -------------------------------------------------------------------------

    fun buildStellarAngelGimmickMesh(engine: Engine): MeshData =
        buildStellarAngelGimmickRaw().upload(engine)

    internal fun buildStellarAngelGimmickRaw(): RawMesh = rawMesh {
        // 21e-a. Pierced 12-Ray Gothic Rose-Window Halo Ring (openwork tracery bays + 12 radiant sunburst rays)
        // Outer stepped Gothic cathedral halo bezel ring (r = 0.0312m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0312f,
            width = 0.0023f,
            low = 0.0154f,
            high = 0.0224f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Outer delicate halo filigree rim collar catching secondary specular reflections (r = 0.0334m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0334f,
            width = 0.0012f,
            low = 0.0150f,
            high = 0.0204f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Inner Gothic rose-window collar ring (r = 0.0200m) framing the central Star Sapphire Boss
        arc(
            center = V2(0f, 0f),
            radius = 0.0200f,
            width = 0.0018f,
            low = 0.0166f,
            high = 0.0228f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 12 Pierced Gothic Rose-Window Lancet Arch Bays + 12 Radial Mullions + 12 Radiant Beveled Halo Rays
        for (i in 0 until 12) {
            val rayAng = (90.0 - i * 30.0) * PI / 180.0
            val bayAng = (90.0 - i * 30.0 - 15.0) * PI / 180.0
            val cr = cos(rayAng).toFloat()
            val sr = sin(rayAng).toFloat()
            val isVerticalAxis = (i == 0 || i == 6)
            val isPrimaryRay = (i % 2 == 0)

            // Pierced Gothic ogive arch tracery spanning between adjacent radial mullions (open rose-window!)
            gothicRoseArchPetal(
                cx = 0f,
                cy = 0f,
                angleCenterRad = bayAng.toFloat(),
                halfSpanRad = (14.2 * PI / 180.0).toFloat(),
                rInner = 0.0200f,
                rPeak = 0.0308f,
                barWidth = 0.00125f,
                zLow = 0.0160f,
                zHigh = 0.0220f
            )

            // Radial Gothic mullion bridging inner collar to outer halo ring
            sweep(
                listOf(
                    CabCut(V2(cr * 0.0196f, sr * 0.0196f), 0.00135f, 0.96f),
                    CabCut(V2(cr * 0.0318f, sr * 0.0318f), 0.00150f, 1.00f)
                ),
                low = 0.0160f,
                high = 0.0222f,
                bevel = 0.42f
            )

            // Radiant beveled Gothic Halo Ray projecting outward from outer halo ring (strictly inside y in ±0.0434m)
            val rayStartR = 0.0308f
            val rayTipR = when {
                isVerticalAxis -> 0.0432f
                isPrimaryRay -> 0.0412f
                else -> 0.0384f
            }
            val rayHalfW = when {
                isVerticalAxis -> 0.0036f
                isPrimaryRay -> 0.0026f
                else -> 0.0019f
            }
            val rayZR = if (isVerticalAxis) 0.0246f else if (isPrimaryRay) 0.0234f else 0.0222f
            val rayZE = if (isVerticalAxis) 0.0196f else 0.0188f
            val rayZB = 0.0148f

            val px = -sr
            val py = cr
            val shoulderR = rayStartR + (rayTipR - rayStartR) * 0.34f
            fun rPt(along: Float, across: Float, z: Float) =
                V3(cr * along + px * across, sr * along + py * across, z)

            val bL = rPt(rayStartR, rayHalfW * 0.82f, rayZE)
            val bR = rPt(rayStartR, -rayHalfW * 0.82f, rayZE)
            val bF = rPt(rayStartR, 0f, rayZR - 0.0006f)
            val bB = rPt(rayStartR, 0f, rayZB)
            val sL = rPt(shoulderR, rayHalfW, rayZE)
            val sR = rPt(shoulderR, -rayHalfW, rayZE)
            val sF = rPt(shoulderR, 0f, rayZR)
            val sB = rPt(shoulderR, 0f, rayZB)
            val tip = rPt(rayTipR, 0f, rayZE + 0.0004f)

            // Strictly outward diamond-section faceted sunburst ray spear
            facetQuad(bR, sR, sF, bF)
            facetQuad(bF, sF, sL, bL)
            facetQuad(bL, sL, sB, bB)
            facetQuad(bB, sB, sR, bR)
            facetTri(sR, tip, sF)
            facetTri(sF, tip, sL)
            facetTri(sL, tip, sB)
            facetTri(sB, tip, sR)
            // Seal inner root face cleanly inside halo bezel
            facetTri(bR, bF, bB)
            facetTri(bF, bL, bB)

            // Small cathedral halo pearl stud crowning the outer bezel at each ray root
            boss(
                V3(cr * 0.0314f, sr * 0.0314f, 0f),
                r = if (isPrimaryRay) 0.0021f else 0.0015f,
                low = 0.0196f,
                high = if (isPrimaryRay) 0.0238f else 0.0226f,
                sides = 8,
                bevel = 0.32f
            )
        }

        // 12-o'clock Cathedral Crown Diamond Jewel & 6-o'clock Celestial Pendant Diamond
        diamondGem(0f, 0.0355f, 0.0224f, rx = 0.0038f, ry = 0.0052f, depthFront = 0.0026f, depthBack = 0.0020f, uBase = 0.5f)
        diamondGem(0f, -0.0355f, 0.0220f, rx = 0.0034f, ry = 0.0048f, depthFront = 0.0024f, depthBack = 0.0018f, uBase = 0.5f)

        // 21e-b. Six-Winged Celestial Seraph Archangel Wing-Tiers (3 Layered Feathered Wing-Tiers x Left & Right)
        for (sign in listOf(-1f, 1f)) {
            // --- WING TIER 1 (Upper Soaring Crown Seraph Wings) ---
            // Sculpted upper pinion coverlet arch anchoring the soaring upper feathers to the halo
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0255f, 0.0185f), 0.0034f, 0.92f),
                    CabCut(V2(sign * 0.0420f, 0.0305f), 0.0038f, 1.00f),
                    CabCut(V2(sign * 0.0605f, 0.0378f), 0.0024f, 0.84f)
                ),
                low = 0.0156f,
                high = 0.0234f,
                bevel = 0.45f
            )
            // 3 soaring beveled upper archangel feather quills (strictly y <= +0.0426m, |x| <= 0.084m)
            seraphFeatherBlade(
                root = V2(sign * 0.0250f, 0.0195f),
                tip = V2(sign * 0.0670f, 0.0408f),
                archSign = sign,
                archAmt = 0.0034f,
                maxHalfW = 0.0038f,
                zBack = 0.0146f,
                zEdge = 0.0190f,
                zRidge = 0.0234f,
                steps = 10
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0285f, 0.0155f),
                tip = V2(sign * 0.0775f, 0.0338f),
                archSign = sign,
                archAmt = 0.0036f,
                maxHalfW = 0.0041f,
                zBack = 0.0148f,
                zEdge = 0.0194f,
                zRidge = 0.0238f,
                steps = 10
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0305f, 0.0110f),
                tip = V2(sign * 0.0835f, 0.0242f),
                archSign = sign,
                archAmt = 0.0032f,
                maxHalfW = 0.0040f,
                zBack = 0.0150f,
                zEdge = 0.0196f,
                zRidge = 0.0240f,
                steps = 10
            )

            // --- WING TIER 2 (Primary Hero Archangel Sweeping Wings — full ±0.0868m wingspan!) ---
            // Sculpted layered armored wing-shoulder coverlet plate & sweeping leading pinion ridge
            val shoulderCoverlet = listOf(
                V2(sign * 0.0280f, 0.0115f),
                V2(sign * 0.0490f, 0.0145f),
                V2(sign * 0.0630f, 0.0070f),
                V2(sign * 0.0560f, -0.0065f),
                V2(sign * 0.0400f, -0.0110f),
                V2(sign * 0.0275f, -0.0070f)
            )
            extrudeBeveledPoly(shoulderCoverlet, zBack = 0.0146f, zFront = 0.0226f, bevelXY = 0.0018f, bevelZ = 0.0022f)

            sweep(
                listOf(
                    CabCut(V2(sign * 0.0305f, 0.0085f), 0.0030f, 0.94f),
                    CabCut(V2(sign * 0.0510f, 0.0115f), 0.0034f, 1.00f),
                    CabCut(V2(sign * 0.0705f, 0.0128f), 0.0020f, 0.80f)
                ),
                low = 0.0198f,
                high = 0.0248f,
                bevel = 0.45f
            )

            // 4 dramatic layered primary archangel feather quills fanning majestically out to ±0.0868m!
            seraphFeatherBlade(
                root = V2(sign * 0.0315f, 0.0068f),
                tip = V2(sign * 0.0868f, 0.0124f),
                archSign = sign,
                archAmt = 0.0034f,
                maxHalfW = 0.0044f,
                zBack = 0.0154f,
                zEdge = 0.0202f,
                zRidge = 0.0246f,
                steps = 12
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0320f, 0.0012f),
                tip = V2(sign * 0.0856f, 0.0010f),
                archSign = sign,
                archAmt = 0.0028f,
                maxHalfW = 0.0042f,
                zBack = 0.0152f,
                zEdge = 0.0198f,
                zRidge = 0.0242f,
                steps = 12
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0312f, -0.0045f),
                tip = V2(sign * 0.0812f, -0.0102f),
                archSign = sign,
                archAmt = 0.0022f,
                maxHalfW = 0.0039f,
                zBack = 0.0150f,
                zEdge = 0.0194f,
                zRidge = 0.0236f,
                steps = 10
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0298f, -0.0098f),
                tip = V2(sign * 0.0740f, -0.0196f),
                archSign = sign,
                archAmt = 0.0018f,
                maxHalfW = 0.0036f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zRidge = 0.0230f,
                steps = 10
            )

            // 3 faceted sapphire micro-jewel inlays mounted along the primary wing-shoulder coverlet
            val shoulderGems = arrayOf(
                Triple(0.0385f, 0.0055f, 0.0028f),
                Triple(0.0475f, 0.0025f, 0.0025f),
                Triple(0.0550f, -0.0015f, 0.0022f)
            )
            for ((idx, g) in shoulderGems.withIndex()) {
                val gx = sign * g.first
                val gy = g.second
                val gr = g.third
                boss(V3(gx, gy, 0f), r = gr * 1.15f, low = 0.0206f, high = 0.0236f, sides = 6, bevel = 0.30f)
                diamondGem(
                    cx = gx,
                    cy = gy,
                    cz = 0.0228f,
                    rx = gr * 0.85f,
                    ry = gr * 1.05f,
                    depthFront = 0.0022f,
                    depthBack = 0.0016f,
                    uBase = (idx + 0.5f) / shoulderGems.size
                )
            }

            // --- WING TIER 3 (Lower Sweeping Cherub Pinion Wings) ---
            // Sculpted lower pinion anchor rib
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0250f, -0.0165f), 0.0028f, 0.90f),
                    CabCut(V2(sign * 0.0410f, -0.0260f), 0.0032f, 1.00f),
                    CabCut(V2(sign * 0.0550f, -0.0315f), 0.0020f, 0.80f)
                ),
                low = 0.0148f,
                high = 0.0222f,
                bevel = 0.44f
            )
            // 3 graceful downward-sweeping beveled lower cherub feathers (strictly y >= -0.0422m)
            seraphFeatherBlade(
                root = V2(sign * 0.0282f, -0.0142f),
                tip = V2(sign * 0.0680f, -0.0272f),
                archSign = -sign,
                archAmt = 0.0026f,
                maxHalfW = 0.0035f,
                zBack = 0.0144f,
                zEdge = 0.0186f,
                zRidge = 0.0226f,
                steps = 10
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0260f, -0.0182f),
                tip = V2(sign * 0.0590f, -0.0342f),
                archSign = -sign,
                archAmt = 0.0026f,
                maxHalfW = 0.0033f,
                zBack = 0.0142f,
                zEdge = 0.0182f,
                zRidge = 0.0222f,
                steps = 10
            )
            seraphFeatherBlade(
                root = V2(sign * 0.0225f, -0.0218f),
                tip = V2(sign * 0.0468f, -0.0398f),
                archSign = -sign,
                archAmt = 0.0022f,
                maxHalfW = 0.0030f,
                zBack = 0.0142f,
                zEdge = 0.0180f,
                zRidge = 0.0218f,
                steps = 9
            )
        }

        // 21e-c. Radiant Central 8-Point Star Sapphire Crystal Boss peaking cleanly at z = +0.0260m!
        // Multi-stepped octagonal cathedral jewel cradle & 8 corner claw prongs
        val starCradle = List(8) { i ->
            val a = (i * 45.0 + 22.5) * PI / 180.0
            V2(cos(a).toFloat() * 0.0196f, sin(a).toFloat() * 0.0196f)
        }
        extrudeBeveledPoly(starCradle, zBack = 0.0168f, zFront = 0.0224f, bevelXY = 0.0016f, bevelZ = 0.0018f)

        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            boss(
                V3(cos(a).toFloat() * 0.0166f, sin(a).toFloat() * 0.0166f, 0f),
                r = 0.0022f,
                low = 0.0198f,
                high = 0.0244f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // Central Blazing 8-Point Faceted Star Sapphire Crystal Boss peaking cleanly at z = +0.0260m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0186f,
            rDiagonal = 0.0148f,
            rValley = 0.0078f,
            zBase = 0.0190f,
            zGirdle = 0.0214f,
            zCrown1 = 0.0234f,
            zCrown2 = 0.0249f,
            zTable = 0.0257f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f. Machine Gimmick #11: P 雷神・サンダーボルト GOD
    //      Japanese Thunder-God Tomoe Drum Halo Ring (8 radial miniature thunder drums
    //      orbiting a central pierced golden storm ring) + twin jagged sculpted
    //      lightning-bolt shoulder crests + raised faceted storm-eye central boss!
    //      Exact envelope parity with StellarAngel / SengokuKatana:
    //      x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildRaijinGodGimmickMesh(engine: Engine): MeshData =
        buildRaijinGodGimmickRaw().upload(engine)

    internal fun buildRaijinGodGimmickRaw(): RawMesh = rawMesh {
        // 21f-a. Central Pierced Golden Storm Halo Ring (雷太鼓輪)
        // Outer heavy golden storm halo ring (r = 0.0314m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0314f,
            width = 0.0021f,
            low = 0.0148f,
            high = 0.0220f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Outer secondary lightning-corona filigree rim (r = 0.0338m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0338f,
            width = 0.0011f,
            low = 0.0144f,
            high = 0.0198f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Inner pierced storm-eye collar ring (r = 0.0194m) leaving openwork bays between inner & outer rings
        arc(
            center = V2(0f, 0f),
            radius = 0.0194f,
            width = 0.0018f,
            low = 0.0156f,
            high = 0.0226f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // 8 Radial Jagged Lightning Spokes + 8 Orbiting Miniature Raijin Tomoe Thunder Drums (雷太鼓)
        // At 90 deg and 270 deg: rOrbit (0.0358) + drumR (0.0074) = exact ±0.0432 m!
        val drumOrbitR = 0.0358f
        val drumOuterR = 0.0074f
        for (i in 0 until 8) {
            val angDeg = i * 45.0
            val ang = angDeg * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            val px = -s
            val py = c

            // Jagged zigzag lightning spoke inside the pierced golden storm ring (r = 0.0192..0.0318)
            val zigzag = if (i % 2 == 0) 1f else -1f
            sweep(
                listOf(
                    CabCut(V2(c * 0.0192f, s * 0.0192f), 0.00145f, 0.96f),
                    CabCut(V2(c * 0.0236f + px * (0.0018f * zigzag), s * 0.0236f + py * (0.0018f * zigzag)), 0.00150f, 1.00f),
                    CabCut(V2(c * 0.0274f - px * (0.0018f * zigzag), s * 0.0274f - py * (0.0018f * zigzag)), 0.00150f, 1.00f),
                    CabCut(V2(c * 0.0318f, s * 0.0318f), 0.00155f, 0.96f)
                ),
                low = 0.0156f,
                high = 0.0218f,
                bevel = 0.42f
            )

            // Forged drum mounting yoke bracket locking each thunder drum solidly onto the outer storm halo ring
            sweep(
                listOf(
                    CabCut(V2(c * 0.0308f, s * 0.0308f), 0.0024f, 0.94f),
                    CabCut(V2(c * drumOrbitR, s * drumOrbitR), 0.0026f, 1.00f)
                ),
                low = 0.0144f,
                high = 0.0196f,
                bevel = 0.40f
            )

            // Sculpted Miniature Japanese Taiko Thunder Drum with embossed 3D Mitsudomoe drumhead!
            tomoeThunderDrum(
                cx = c * drumOrbitR,
                cy = s * drumOrbitR,
                outerR = drumOuterR,
                zBack = 0.0144f,
                zRimTop = 0.0226f,
                zFace = 0.0210f,
                zRelief = 0.0238f,
                phaseDeg = angDeg.toFloat()
            )

            // Half-angle pierced storm-ring arc bead ornament (at 22.5 + i*45 deg)
            val midAng = (angDeg + 22.5) * PI / 180.0
            val mc = cos(midAng).toFloat()
            val ms = sin(midAng).toFloat()
            arc(
                center = V2(0f, 0f),
                radius = 0.0254f,
                width = 0.0011f,
                low = 0.0160f,
                high = 0.0208f,
                fromDeg = (angDeg + 13.5).toFloat(),
                toDeg = (angDeg + 31.5).toFloat(),
                segments = 6
            )
            boss(
                V3(mc * 0.0254f, ms * 0.0254f, 0f),
                r = 0.0019f,
                low = 0.0168f,
                high = 0.0224f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // 21f-b. Twin Jagged Sculpted Lightning-Bolt Shoulder Crests (symmetric x in [-0.0868, +0.0868])
        for (sign in listOf(-1f, 1f)) {
            // Armored Raijin Cloud-Scroll Shoulder Mantle seated cleanly at z = 0.0142m
            val cloudMantle = listOf(
                V2(sign * 0.0275f, 0.0185f),
                V2(sign * 0.0470f, 0.0205f),
                V2(sign * 0.0565f, 0.0075f),
                V2(sign * 0.0545f, -0.0075f),
                V2(sign * 0.0440f, -0.0165f),
                V2(sign * 0.0275f, -0.0145f)
            )
            extrudeBeveledPoly(cloudMantle, zBack = 0.0142f, zFront = 0.0220f, bevelXY = 0.0016f, bevelZ = 0.0020f)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0305f, 0.0150f), 0.0024f, 0.92f),
                    CabCut(V2(sign * 0.0480f, 0.0140f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.0525f, 0.0005f), 0.0026f, 0.96f),
                    CabCut(V2(sign * 0.0445f, -0.0125f), 0.0022f, 0.88f)
                ),
                low = 0.0196f,
                high = 0.0242f,
                bevel = 0.44f
            )

            // Bolt 1: Hero Primary Jagged Thunderbolt Crest shooting cleanly to exact x = ±0.0868m!
            val primaryBolt = listOf(
                V2(sign * 0.0320f, 0.0125f),
                V2(sign * 0.0530f, 0.0250f),
                V2(sign * 0.0575f, 0.0155f),
                V2(sign * 0.0710f, 0.0230f),
                V2(sign * 0.0745f, 0.0150f),
                V2(sign * 0.0868f, 0.0135f),
                V2(sign * 0.0705f, 0.0055f),
                V2(sign * 0.0670f, 0.0135f),
                V2(sign * 0.0530f, 0.0050f),
                V2(sign * 0.0490f, 0.0145f),
                V2(sign * 0.0320f, 0.0025f)
            )
            extrudeBeveledPoly(primaryBolt, zBack = 0.0144f, zFront = 0.0226f, bevelXY = 0.0012f, bevelZ = 0.0018f)
            // Proud dorsal lightning ridge segments catching razor golden flash lines without acute-corner pinch
            jaggedRidgeSegments(
                listOf(
                    Triple(V2(sign * 0.0345f, 0.0078f), 0.0019f, 0.94f),
                    Triple(V2(sign * 0.0512f, 0.0195f), 0.0020f, 1.00f),
                    Triple(V2(sign * 0.0554f, 0.0106f), 0.0018f, 0.94f),
                    Triple(V2(sign * 0.0690f, 0.0180f), 0.0017f, 0.98f),
                    Triple(V2(sign * 0.0724f, 0.0106f), 0.0015f, 0.90f),
                    Triple(V2(sign * 0.0836f, 0.0132f), 0.0009f, 0.72f)
                ),
                low = 0.0204f,
                high = 0.0248f
            )

            // Bolt 2: Upper High-Voltage Crown Thunderbolt sweeping up & out (strictly y <= +0.0415m)
            val upperBolt = listOf(
                V2(sign * 0.0290f, 0.0230f),
                V2(sign * 0.0470f, 0.0385f),
                V2(sign * 0.0505f, 0.0315f),
                V2(sign * 0.0640f, 0.0415f),
                V2(sign * 0.0665f, 0.0355f),
                V2(sign * 0.0775f, 0.0365f),
                V2(sign * 0.0630f, 0.0280f),
                V2(sign * 0.0605f, 0.0335f),
                V2(sign * 0.0475f, 0.0245f),
                V2(sign * 0.0445f, 0.0310f),
                V2(sign * 0.0290f, 0.0150f)
            )
            extrudeBeveledPoly(upperBolt, zBack = 0.0144f, zFront = 0.0222f, bevelXY = 0.0010f, bevelZ = 0.0016f)
            jaggedRidgeSegments(
                listOf(
                    Triple(V2(sign * 0.0315f, 0.0192f), 0.0016f, 0.92f),
                    Triple(V2(sign * 0.0458f, 0.0345f), 0.0017f, 1.00f),
                    Triple(V2(sign * 0.0492f, 0.0282f), 0.0015f, 0.92f),
                    Triple(V2(sign * 0.0622f, 0.0372f), 0.0015f, 0.96f),
                    Triple(V2(sign * 0.0745f, 0.0358f), 0.0009f, 0.72f)
                ),
                low = 0.0200f,
                high = 0.0242f
            )

            // Bolt 3: Lower Swept Arc-Discharge Thunderbolt curving downward & out (strictly y >= -0.0320m)
            val lowerBolt = listOf(
                V2(sign * 0.0310f, -0.0065f),
                V2(sign * 0.0510f, -0.0085f),
                V2(sign * 0.0545f, -0.0165f),
                V2(sign * 0.0685f, -0.0165f),
                V2(sign * 0.0715f, -0.0235f),
                V2(sign * 0.0805f, -0.0315f),
                V2(sign * 0.0665f, -0.0295f),
                V2(sign * 0.0645f, -0.0230f),
                V2(sign * 0.0500f, -0.0245f),
                V2(sign * 0.0470f, -0.0165f),
                V2(sign * 0.0300f, -0.0155f)
            )
            extrudeBeveledPoly(lowerBolt, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0010f, bevelZ = 0.0016f)
            jaggedRidgeSegments(
                listOf(
                    Triple(V2(sign * 0.0330f, -0.0112f), 0.0016f, 0.92f),
                    Triple(V2(sign * 0.0490f, -0.0128f), 0.0017f, 1.00f),
                    Triple(V2(sign * 0.0522f, -0.0204f), 0.0015f, 0.92f),
                    Triple(V2(sign * 0.0664f, -0.0200f), 0.0015f, 0.96f),
                    Triple(V2(sign * 0.0772f, -0.0296f), 0.0009f, 0.72f)
                ),
                low = 0.0196f,
                high = 0.0236f
            )

            // 3 Faceted Shoulder Spark-Diamonds set along the Raijin cloud mantle
            val sparkStuds = arrayOf(
                Triple(0.0365f, 0.0085f, 0.0026f),
                Triple(0.0445f, 0.0020f, 0.0025f),
                Triple(0.0405f, -0.0075f, 0.0024f)
            )
            for ((idx, st) in sparkStuds.withIndex()) {
                val sx = sign * st.first
                val sy = st.second
                val sr = st.third
                boss(V3(sx, sy, 0f), r = sr * 1.15f, low = 0.0202f, high = 0.0234f, sides = 6, bevel = 0.30f)
                diamondGem(
                    cx = sx,
                    cy = sy,
                    cz = 0.0226f,
                    rx = sr * 0.86f,
                    ry = sr * 1.04f,
                    depthFront = 0.0020f,
                    depthBack = 0.0015f,
                    uBase = (idx + 0.5f) / sparkStuds.size
                )
            }
        }

        // 21f-c. Raised Faceted Storm-Eye Central Boss peaking cleanly at z = +0.0260m!
        // Armored octagonal storm-core housing seated cleanly at z = 0.0142m
        val stormSocket = List(8) { i ->
            val a = (i * 45.0 + 22.5) * PI / 180.0
            V2(cos(a).toFloat() * 0.0192f, sin(a).toFloat() * 0.0192f)
        }
        extrudeBeveledPoly(stormSocket, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0016f, bevelZ = 0.0018f)

        // 8 armored storm-claw bezel studs framing the central storm-eye boss
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            boss(
                V3(cos(a).toFloat() * 0.0166f, sin(a).toFloat() * 0.0166f, 0f),
                r = 0.0021f,
                low = 0.0194f,
                high = 0.0242f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // 3 Raised Sculpted Mitsudomoe Vortex Swirl Ribbons orbiting the faceted storm-eye jewel
        for (i in 0 until 3) {
            val startDeg = 90.0 + i * 120.0
            val swirlSteps = 8
            val swirlPath = List(swirlSteps + 1) { k ->
                val t = k.toFloat() / swirlSteps
                val ang = (startDeg - 86.0 * t) * PI / 180.0
                val rad = 0.0124f + 0.0034f * sin(t * PI.toFloat() * 0.70f)
                val w = 0.0019f * (1f - 0.52f * t)
                CabCut(V2(cos(ang).toFloat() * rad, sin(ang).toFloat() * rad), w, 1.0f - 0.16f * t)
            }
            sweep(swirlPath, low = 0.0192f, high = 0.0242f, bevel = 0.44f)
        }

        // Raised Faceted 8-Point Storm-Eye Central Boss peaking cleanly at exact z = +0.0260m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0168f,
            rDiagonal = 0.0136f,
            rValley = 0.0076f,
            zBase = 0.0194f,
            zGirdle = 0.0216f,
            zCrown1 = 0.0236f,
            zCrown2 = 0.0250f,
            zTable = 0.0257f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f2. Machine #12 Grand Anniversary Hero Gimmick: e V-ZONE 龍凰・ミレニアム Ω
    //       Sculpted Imperial Twin-Crest Dragon & Rising Phoenix Millennium Crown:
    //       Central pierced imperial infinity ring + embossed Dragon-Fang /
    //       Phoenix-Tail Yin-Yang emblem core + left swept armored Dragon Crest
    //       horn & shingled scales + right layered feathered Phoenix Crest wing
    //       plumes + 12-o'clock crown jewel pinnacle!
    //       Exact envelope parity with RaijinGod / StellarAngel:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildDragonPhoenixGimmickMesh(engine: Engine): MeshData =
        buildDragonPhoenixGimmickRaw().upload(engine)

    internal fun buildDragonPhoenixGimmickRaw(): RawMesh = rawMesh {
        // 21f2-a. Central Pierced Imperial Infinity Ring (雙龍鳳凰・無限輪)
        // Outer heavy golden imperial halo ring (r = 0.0318m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0318f,
            width = 0.0020f,
            low = 0.0146f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Outer delicate filigree imperial corona collar (r = 0.0342m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0342f,
            width = 0.0010f,
            low = 0.0144f,
            high = 0.0196f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Inner pierced imperial collar ring (r = 0.0196m) creating genuine openwork bays
        arc(
            center = V2(0f, 0f),
            radius = 0.0196f,
            width = 0.0017f,
            low = 0.0154f,
            high = 0.0226f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )

        // Interlocking 3D Imperial Infinity (∞) Figure-8 Twin Braided Ribbons uniting Dragon (left) & Phoenix (right)
        // Built as two smooth non-self-intersecting 3D S-braided figure-8 ribbons weaving across x in [-0.044, +0.044]
        val infSteps = 24
        for (branch in listOf(-1f, 1f)) {
            val path = List(infSteps + 1) { k ->
                val t = -1f + 2f * (k.toFloat() / infSteps) // -1..+1 left-to-right across infinity loop
                val ang = t * PI
                val x = (0.0425 * sin(ang * 0.5)).toFloat() * (1f + 0.10f * cos(ang * 0.5).toFloat())
                // Upper-to-lower S-curve for branch=+1; mirrored lower-to-upper for branch=-1
                val y = branch * (0.0195f * sin(ang).toFloat())
                val zMid = 0.0186f + branch * 0.0011f * cos(ang * 0.5).toFloat()
                val w = 0.0016f + 0.0005f * abs(sin(ang)).toFloat()
                Cut3D(V3(x, y, zMid), w, 0.0024f)
            }
            sweep3D(path, bevel = 0.36f)
        }
        // Left & right curved outer infinity end-caps sealing the ∞ figure-8 loops cleanly at x = ±0.0425m
        for (sign in listOf(-1f, 1f)) {
            arc(
                center = V2(sign * 0.0260f, 0f),
                radius = 0.0178f,
                width = 0.0016f,
                low = 0.0154f,
                high = 0.0216f,
                fromDeg = if (sign > 0f) -78f else 102f,
                toDeg = if (sign > 0f) 78f else 258f,
                segments = 16
            )
        }

        // 12 Pierced Imperial Cloud-Fretwork Spokes & Jewelled Bezel Studs inside the openwork halo bays
        for (i in 0 until 12) {
            val angDeg = 90.0 - i * 30.0
            val ang = angDeg * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0194f, s * 0.0194f), 0.0013f, 0.94f),
                    CabCut(V2(c * 0.0320f, s * 0.0320f), 0.0015f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0218f,
                bevel = 0.42f
            )
            boss(
                V3(c * 0.0318f, s * 0.0318f, 0f),
                r = if (i % 3 == 0) 0.0021f else 0.0015f,
                low = 0.0188f,
                high = if (i % 3 == 0) 0.0236f else 0.0224f,
                sides = 8,
                bevel = 0.32f
            )
        }

        // 21f2-b. 12-o'clock Crown Jewel Pinnacle (exact y = +0.0432m!) & 6-o'clock Millennium Pendant Finial (exact y = -0.0432m!)
        // Stepped Imperial Lotus Crown Seat cradling the 12-o'clock pinnacle jewel
        val crownBase = listOf(
            V2(-0.0175f, 0.0285f),
            V2(0.0175f, 0.0285f),
            V2(0.0215f, 0.0348f),
            V2(0.0110f, 0.0388f),
            V2(0.0000f, 0.0365f),
            V2(-0.0110f, 0.0388f),
            V2(-0.0215f, 0.0348f)
        )
        extrudeBeveledPoly(crownBase, zBack = 0.0144f, zFront = 0.0220f, bevelXY = 0.0011f, bevelZ = 0.0016f)

        // Central faceted Crown Jewel Pinnacle Spire peaking cleanly at exact y = +0.0432m!
        facetedCrystalPlume(
            root = V2(0f, 0.0288f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0.0f,
            maxHalfW = 0.0046f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0234f,
            zRidge = 0.0252f,
            steps = 8
        )
        // Twin flanking curved imperial crown prongs cradling the central pinnacle diamond
        for (sign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(sign * 0.0082f, 0.0305f),
                tip = V2(sign * 0.0142f, 0.0408f),
                archSign = -sign,
                archAmt = 0.0012f,
                maxHalfW = 0.0024f,
                zBack = 0.0148f,
                zEdge = 0.0192f,
                zCrown = 0.0222f,
                zRidge = 0.0238f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0155f, 0.0290f),
                tip = V2(sign * 0.0235f, 0.0372f),
                archSign = -sign,
                archAmt = 0.0010f,
                maxHalfW = 0.0020f,
                zBack = 0.0146f,
                zEdge = 0.0188f,
                zCrown = 0.0214f,
                zRidge = 0.0228f,
                steps = 6
            )
        }
        // Proud 12-o'clock Crown Pinnacle Diamond Gem seated inside the imperial crown tiara
        diamondGem(
            cx = 0f,
            cy = 0.0348f,
            cz = 0.0226f,
            rx = 0.0042f,
            ry = 0.0056f,
            depthFront = 0.0028f,
            depthBack = 0.0020f,
            uBase = 0.5f
        )

        // 6-o'clock Millennium Pendant Anchor Finial reaching exact y = -0.0432m!
        val pendantBase = listOf(
            V2(-0.0145f, -0.0290f),
            V2(-0.0175f, -0.0345f),
            V2(-0.0085f, -0.0385f),
            V2(0.0000f, -0.0368f),
            V2(0.0085f, -0.0385f),
            V2(0.0175f, -0.0345f),
            V2(0.0145f, -0.0290f)
        )
        extrudeBeveledPoly(pendantBase, zBack = 0.0144f, zFront = 0.0216f, bevelXY = 0.0010f, bevelZ = 0.0015f)
        facetedCrystalPlume(
            root = V2(0f, -0.0292f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0.0f,
            maxHalfW = 0.0040f,
            zBack = 0.0148f,
            zEdge = 0.0192f,
            zCrown = 0.0226f,
            zRidge = 0.0244f,
            steps = 8
        )
        diamondGem(
            cx = 0f,
            cy = -0.0348f,
            cz = 0.0222f,
            rx = 0.0036f,
            ry = 0.0048f,
            depthFront = 0.0024f,
            depthBack = 0.0018f,
            uBase = 0.5f
        )

        // 21f2-c. LEFT WING (x < 0): Swept Armored Dragon Crest Horn & Shingled Scales (青龍・角鱗紋)
        // Armored Draconic Shoulder Pauldron seated cleanly at z = 0.0142m
        val dragonPauldron = listOf(
            V2(-0.0270f, 0.0195f),
            V2(-0.0485f, 0.0235f),
            V2(-0.0605f, 0.0095f),
            V2(-0.0565f, -0.0085f),
            V2(-0.0455f, -0.0190f),
            V2(-0.0270f, -0.0160f)
        )
        extrudeBeveledPoly(dragonPauldron, zBack = 0.0142f, zFront = 0.0220f, bevelXY = 0.0015f, bevelZ = 0.0019f)

        // Primary Great Imperial Dragon Crest Horn sweeping boldly to exact x = -0.0868m!
        imperialDragonHorn(
            pts = arrayOf(
                V2(-0.0285f, 0.0075f),
                V2(-0.0375f, 0.0120f),
                V2(-0.0475f, 0.0168f),
                V2(-0.0575f, 0.0185f),
                V2(-0.0675f, 0.0168f),
                V2(-0.0775f, 0.0150f),
                V2(-0.0868f, 0.0145f)
            ),
            rootHalfW = 0.0056f,
            zBack = 0.0144f,
            zEdge = 0.0194f,
            zCrown = 0.0230f,
            zRidge = 0.0250f,
            knuckleCount = 4
        )

        // Upper Swept Antler Dragon Crown Horn (curving upward & left, strictly y <= +0.0405m)
        imperialDragonHorn(
            pts = arrayOf(
                V2(-0.0285f, 0.0185f),
                V2(-0.0385f, 0.0275f),
                V2(-0.0495f, 0.0350f),
                V2(-0.0605f, 0.0392f),
                V2(-0.0710f, 0.0402f),
                V2(-0.0790f, 0.0375f)
            ),
            rootHalfW = 0.0044f,
            zBack = 0.0144f,
            zEdge = 0.0190f,
            zCrown = 0.0224f,
            zRidge = 0.0242f,
            knuckleCount = 3
        )
        // Secondary upward stag-dragon horn tine branching off the upper antler
        imperialDragonHorn(
            pts = arrayOf(
                V2(-0.0475f, 0.0320f),
                V2(-0.0510f, 0.0365f),
                V2(-0.0550f, 0.0405f),
                V2(-0.0590f, 0.0412f)
            ),
            rootHalfW = 0.0024f,
            zBack = 0.0148f,
            zEdge = 0.0186f,
            zCrown = 0.0212f,
            zRidge = 0.0226f,
            knuckleCount = 0
        )

        // Mid-Lower Armored Dragon Cheek Fang Sweeper Blade
        imperialDragonHorn(
            pts = arrayOf(
                V2(-0.0295f, -0.0055f),
                V2(-0.0415f, -0.0065f),
                V2(-0.0540f, -0.0105f),
                V2(-0.0670f, -0.0148f),
                V2(-0.0795f, -0.0135f)
            ),
            rootHalfW = 0.0042f,
            zBack = 0.0144f,
            zEdge = 0.0188f,
            zCrown = 0.0220f,
            zRidge = 0.0238f,
            knuckleCount = 3
        )

        // Lower Recurved Dragon Jaw / Fang Crest Blade (strictly y >= -0.0335m)
        imperialDragonHorn(
            pts = arrayOf(
                V2(-0.0285f, -0.0155f),
                V2(-0.0395f, -0.0225f),
                V2(-0.0515f, -0.0290f),
                V2(-0.0640f, -0.0330f),
                V2(-0.0755f, -0.0305f)
            ),
            rootHalfW = 0.0036f,
            zBack = 0.0142f,
            zEdge = 0.0184f,
            zCrown = 0.0214f,
            zRidge = 0.0230f,
            knuckleCount = 2
        )

        // 7 Overlapping Armored Imperial Dragon Scales (龍鱗) shingled cleanly across the left crest
        val dragonScales = arrayOf(
            // Inner tier (hugging the halo shoulder)
            floatArrayOf(-0.0345f, 0.0115f, 158f, 0.0068f, 0.0044f, 0.0238f),
            floatArrayOf(-0.0375f, 0.0010f, 178f, 0.0072f, 0.0046f, 0.0244f),
            floatArrayOf(-0.0345f, -0.0105f, 202f, 0.0068f, 0.0044f, 0.0238f),
            // Outer overlapping scale tier
            floatArrayOf(-0.0475f, 0.0150f, 162f, 0.0066f, 0.0042f, 0.0242f),
            floatArrayOf(-0.0510f, 0.0035f, 176f, 0.0070f, 0.0044f, 0.0248f),
            floatArrayOf(-0.0485f, -0.0085f, 196f, 0.0066f, 0.0042f, 0.0240f),
            // Far armored gauntlet ridge scale
            floatArrayOf(-0.0625f, 0.0070f, 172f, 0.0060f, 0.0038f, 0.0240f)
        )
        for (sc in dragonScales) {
            dragonScaleShield(
                cx = sc[0],
                cy = sc[1],
                angleRad = (sc[2] * PI / 180.0).toFloat(),
                halfL = sc[3],
                halfW = sc[4],
                zBack = 0.0168f,
                zEdge = 0.0204f,
                zRidge = sc[5]
            )
        }
        // 2 Fierce Dragon-Shoulder Emerald/Gold Spine Gems
        diamondGem(-0.0410f, 0.0075f, 0.0232f, rx = 0.0026f, ry = 0.0032f, depthFront = 0.0020f, depthBack = 0.0014f, uBase = 0.25f)
        diamondGem(-0.0420f, -0.0055f, 0.0230f, rx = 0.0024f, ry = 0.0030f, depthFront = 0.0019f, depthBack = 0.0014f, uBase = 0.35f)

        // 21f2-d. RIGHT WING (x > 0): Layered Feathered Phoenix Crest Wing Plumes (鳳凰・羽翼紋)
        // Sculpted Phoenix Shoulder Pinion Coverlet Arch seated cleanly at z = 0.0142m
        val phoenixMantle = listOf(
            V2(0.0270f, 0.0195f),
            V2(0.0465f, 0.0245f),
            V2(0.0565f, 0.0095f),
            V2(0.0535f, -0.0080f),
            V2(0.0425f, -0.0180f),
            V2(0.0270f, -0.0155f)
        )
        extrudeBeveledPoly(phoenixMantle, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0014f, bevelZ = 0.0018f)
        // Sweeping golden phoenix wing-bow ridge anchoring the layered plumes
        sweep(
            listOf(
                CabCut(V2(0.0295f, 0.0175f), 0.0026f, 0.92f),
                CabCut(V2(0.0445f, 0.0225f), 0.0030f, 1.00f),
                CabCut(V2(0.0535f, 0.0105f), 0.0028f, 0.96f),
                CabCut(V2(0.0475f, -0.0085f), 0.0024f, 0.88f)
            ),
            low = 0.0188f,
            high = 0.0240f,
            bevel = 0.44f
        )

        // TIER 1: Upper Soaring Phoenix Crown Plumes (3 layered feathered quills, strictly y <= +0.0408m)
        seraphFeatherBlade(
            root = V2(0.0285f, 0.0195f),
            tip = V2(0.0785f, 0.0398f),
            archSign = 1f,
            archAmt = 0.0046f,
            maxHalfW = 0.0046f,
            zBack = 0.0146f,
            zEdge = 0.0194f,
            zRidge = 0.0240f,
            steps = 11
        )
        seraphFeatherBlade(
            root = V2(0.0330f, 0.0155f),
            tip = V2(0.0745f, 0.0315f),
            archSign = 1f,
            archAmt = 0.0038f,
            maxHalfW = 0.0042f,
            zBack = 0.0146f,
            zEdge = 0.0192f,
            zRidge = 0.0236f,
            steps = 10
        )
        seraphFeatherBlade(
            root = V2(0.0355f, 0.0110f),
            tip = V2(0.0685f, 0.0235f),
            archSign = 1f,
            archAmt = 0.0030f,
            maxHalfW = 0.0038f,
            zBack = 0.0148f,
            zEdge = 0.0192f,
            zRidge = 0.0232f,
            steps = 9
        )

        // TIER 2: Primary Hero Phoenix Wing Plumes (longest quill reaching exact x = +0.0868m!)
        seraphFeatherBlade(
            root = V2(0.0310f, 0.0055f),
            tip = V2(0.0868f, 0.0115f),
            archSign = 1f,
            archAmt = 0.0036f,
            maxHalfW = 0.0050f,
            zBack = 0.0144f,
            zEdge = 0.0196f,
            zRidge = 0.0246f,
            steps = 12
        )
        seraphFeatherBlade(
            root = V2(0.0320f, -0.0005f),
            tip = V2(0.0825f, 0.0005f),
            archSign = 1f,
            archAmt = 0.0030f,
            maxHalfW = 0.0045f,
            zBack = 0.0144f,
            zEdge = 0.0192f,
            zRidge = 0.0240f,
            steps = 11
        )
        seraphFeatherBlade(
            root = V2(0.0310f, -0.0060f),
            tip = V2(0.0775f, -0.0100f),
            archSign = 1f,
            archAmt = 0.0026f,
            maxHalfW = 0.0041f,
            zBack = 0.0144f,
            zEdge = 0.0188f,
            zRidge = 0.0234f,
            steps = 10
        )

        // TIER 3: Lower Flowing Phoenix Tail Streamer Plumes (3 graceful sweeping tail plumes, strictly y >= -0.0360m)
        seraphFeatherBlade(
            root = V2(0.0300f, -0.0105f),
            tip = V2(0.0795f, -0.0225f),
            archSign = -1f,
            archAmt = 0.0032f,
            maxHalfW = 0.0040f,
            zBack = 0.0142f,
            zEdge = 0.0186f,
            zRidge = 0.0230f,
            steps = 10
        )
        seraphFeatherBlade(
            root = V2(0.0285f, -0.0140f),
            tip = V2(0.0705f, -0.0305f),
            archSign = -1f,
            archAmt = 0.0034f,
            maxHalfW = 0.0037f,
            zBack = 0.0142f,
            zEdge = 0.0184f,
            zRidge = 0.0226f,
            steps = 9
        )
        seraphFeatherBlade(
            root = V2(0.0265f, -0.0170f),
            tip = V2(0.0575f, -0.0355f),
            archSign = -1f,
            archAmt = 0.0028f,
            maxHalfW = 0.0033f,
            zBack = 0.0142f,
            zEdge = 0.0182f,
            zRidge = 0.0220f,
            steps = 8
        )

        // 3 Overlapping Phoenix Covert Feathers + 3 Phoenix Tail Eye-Spot Ocelli (鳳凰眼紋)
        val ocelli = arrayOf(
            Triple(0.0435f, 0.0125f, 0.0027f),
            Triple(0.0545f, 0.0065f, 0.0026f),
            Triple(0.0455f, -0.0075f, 0.0024f)
        )
        for ((idx, oc) in ocelli.withIndex()) {
            boss(V3(oc.first, oc.second, 0f), r = oc.third * 1.15f, low = 0.0200f, high = 0.0234f, sides = 10, bevel = 0.30f)
            diamondGem(
                cx = oc.first,
                cy = oc.second,
                cz = 0.0226f,
                rx = oc.third * 0.85f,
                ry = oc.third * 1.05f,
                depthFront = 0.0021f,
                depthBack = 0.0014f,
                uBase = 0.65f + idx * 0.10f
            )
        }

        // 21f2-e. Central Embossed Dragon-Fang / Phoenix-Tail Yin-Yang Emblem Core (z peaking at exact +0.0260m!)
        // Solid circular imperial medallion plinth seated cleanly at z = 0.0142m
        boss(V3.ZERO, r = 0.0188f, low = 0.0142f, high = 0.0214f, sides = 32, bevel = 0.24f)
        // Outer raised Yin-Yang medallion bezel collar
        arc(
            center = V2(0f, 0f),
            radius = 0.0174f,
            width = 0.0014f,
            low = 0.0196f,
            high = 0.0234f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // Embossed S-Curve Yin-Yang Divider Ribbon separating Dragon-Fang (left/top) & Phoenix-Tail (right/bottom)
        val yySteps = 14
        val yySPath = List(yySteps + 1) { k ->
            val u = k.toFloat() / yySteps // 0 (bottom) -> 1 (top)
            val y = -0.0160f + 0.0320f * u
            val x = -0.0054f * sin(u * 2f * PI.toFloat())
            val w = 0.0015f + 0.0005f * sin(u * PI.toFloat())
            CabCut(V2(x, y), w, 0.90f + 0.10f * sin(u * PI.toFloat()))
        }
        sweep(yySPath, low = 0.0202f, high = 0.0242f, bevel = 0.44f)

        // Left/Upper Yin-Yang Half: Embossed Dragon-Fang Crescent Swirl (龍牙) + Dragon-Eye Jewel
        val fangSteps = 10
        val dragonFangSwirl = List(fangSteps + 1) { k ->
            val t = k.toFloat() / fangSteps
            val ang = (95.0 + 165.0 * t) * PI / 180.0
            val rad = 0.0138f - 0.0022f * t * t
            val w = 0.0025f * (1f - 0.56f * t)
            CabCut(V2(cos(ang).toFloat() * rad, sin(ang).toFloat() * rad), w, 1.0f - 0.18f * t)
        }
        sweep(dragonFangSwirl, low = 0.0204f, high = 0.0246f, bevel = 0.44f)
        // Bold Dragon-Eye faceted boss on left-upper Yin-Yang lobe
        boss(V3(-0.0064f, 0.0062f, 0f), r = 0.0033f, low = 0.0206f, high = 0.0244f, sides = 10, bevel = 0.30f)
        diamondGem(-0.0064f, 0.0062f, 0.0234f, rx = 0.0022f, ry = 0.0024f, depthFront = 0.0020f, depthBack = 0.0012f, uBase = 0.35f)

        // Right/Lower Yin-Yang Half: Embossed Phoenix-Tail Crescent Swirl (鳳尾) + Phoenix-Eye Jewel
        val phoenixTailSwirl = List(fangSteps + 1) { k ->
            val t = k.toFloat() / fangSteps
            val ang = (-85.0 + 165.0 * t) * PI / 180.0
            val rad = 0.0138f - 0.0022f * t * t
            val w = 0.0025f * (1f - 0.56f * t)
            CabCut(V2(cos(ang).toFloat() * rad, sin(ang).toFloat() * rad), w, 1.0f - 0.18f * t)
        }
        sweep(phoenixTailSwirl, low = 0.0204f, high = 0.0246f, bevel = 0.44f)
        // Bold Phoenix-Eye faceted boss on right-lower Yin-Yang lobe
        boss(V3(0.0064f, -0.0062f, 0f), r = 0.0033f, low = 0.0206f, high = 0.0244f, sides = 10, bevel = 0.30f)
        diamondGem(0.0064f, -0.0062f, 0.0234f, rx = 0.0022f, ry = 0.0024f, depthFront = 0.0020f, depthBack = 0.0012f, uBase = 0.65f)

        // Central Millennium Star Crest Boss at (0, 0) where Dragon & Phoenix converge, peaking at exact z = +0.0260m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0094f,
            rDiagonal = 0.0074f,
            rValley = 0.0044f,
            zBase = 0.0202f,
            zGirdle = 0.0222f,
            zCrown1 = 0.0238f,
            zCrown2 = 0.0251f,
            zTable = 0.0257f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f3. Machine Gimmick #13: Crimson Valkyrie Aegis Drop-Down Emblem
    //       (e 紅蓮・ヴァルキリー 00):
    //       Twin Swept Mecha-Valkyrie Aegis Thruster Wings (multi-layered serrated
    //       feather blades + afterburner thruster vents) flanking a central angular
    //       Valkyrie V-Crest Visor Core & precision twin-halo ring!
    //       Exact envelope parity with DragonPhoenixGimmick / RaijinGodGimmick:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildCrimsonValkyrieGimmickMesh(engine: Engine): MeshData =
        buildCrimsonValkyrieGimmickRaw().upload(engine)

    internal fun buildCrimsonValkyrieGimmickRaw(): RawMesh = rawMesh {
        // 21f3-a. Precision Twin-Halo Gyro Ring Assembly (openwork mechanical bay between halos)
        // Outer Aegis Halo Ring (r = 0.0322m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0322f,
            width = 0.0017f,
            low = 0.0146f,
            high = 0.0218f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Inner Precision Gyro-Halo Ring (r = 0.0226m)
        arc(
            center = V2(0f, 0f),
            radius = 0.0226f,
            width = 0.0015f,
            low = 0.0152f,
            high = 0.0226f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // 8 Radial Aegis Vernier Struts & Precision Locking Bosses bridging inner & outer halos
        for (i in 0 until 8) {
            val ang = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0222f, s * 0.0222f), 0.0014f, 0.94f),
                    CabCut(V2(c * 0.0324f, s * 0.0324f), 0.0016f, 1.00f)
                ),
                low = 0.0154f,
                high = 0.0220f,
                bevel = 0.42f
            )
            boss(
                V3(c * 0.0322f, s * 0.0322f, 0f),
                r = 0.0020f,
                low = 0.0184f,
                high = 0.0234f,
                sides = 6,
                bevel = 0.30f
            )
        }

        // 21f3-b. 12-o'clock Valkyrie Crown Spear-Finial (exact yMax = +0.0432m!)
        //         & 6-o'clock Aegis Ventral Keel-Finial (exact yMin = -0.0432m!)
        val crownTiara = listOf(
            V2(-0.0165f, 0.0290f),
            V2(0.0165f, 0.0290f),
            V2(0.0205f, 0.0352f),
            V2(0.0105f, 0.0384f),
            V2(0.0000f, 0.0362f),
            V2(-0.0105f, 0.0384f),
            V2(-0.0205f, 0.0352f)
        )
        extrudeBeveledPoly(crownTiara, zBack = 0.0144f, zFront = 0.0222f, bevelXY = 0.0010f, bevelZ = 0.0016f)
        // Central Valkyrie Crown Spear Spire peaking cleanly at EXACT y = +0.0432m!
        facetedCrystalPlume(
            root = V2(0f, 0.0285f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0.0f,
            maxHalfW = 0.0044f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0234f,
            zRidge = 0.0252f,
            steps = 7
        )
        // Twin angled Valkyrie crown sensor-ear blades flanking the 12-o'clock spear
        for (sign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(sign * 0.0095f, 0.0308f),
                tip = V2(sign * 0.0182f, 0.0402f),
                archSign = -sign,
                archAmt = 0.0010f,
                maxHalfW = 0.0022f,
                zBack = 0.0148f,
                zEdge = 0.0192f,
                zCrown = 0.0222f,
                zRidge = 0.0238f,
                steps = 5
            )
        }

        // 6-o'clock Ventral Aegis Keel Rudder-Finial reaching EXACT y = -0.0432m!
        val keelBase = listOf(
            V2(-0.0142f, -0.0292f),
            V2(-0.0172f, -0.0348f),
            V2(-0.0082f, -0.0382f),
            V2(0.0000f, -0.0365f),
            V2(0.0082f, -0.0382f),
            V2(0.0172f, -0.0348f),
            V2(0.0142f, -0.0292f)
        )
        extrudeBeveledPoly(keelBase, zBack = 0.0144f, zFront = 0.0218f, bevelXY = 0.0010f, bevelZ = 0.0015f)
        facetedCrystalPlume(
            root = V2(0f, -0.0290f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0.0f,
            maxHalfW = 0.0040f,
            zBack = 0.0148f,
            zEdge = 0.0192f,
            zCrown = 0.0226f,
            zRidge = 0.0246f,
            steps = 7
        )
        for (sign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(sign * 0.0088f, -0.0308f),
                tip = V2(sign * 0.0160f, -0.0390f),
                archSign = sign,
                archAmt = 0.0009f,
                maxHalfW = 0.0020f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zCrown = 0.0218f,
                zRidge = 0.0232f,
                steps = 5
            )
        }

        // 21f3-c. Twin Swept Mecha-Valkyrie Aegis Thruster Wings (100% mirror-symmetric L & R!)
        for (sign in listOf(-1f, 1f)) {
            // Armored Wing-Root Aegis Thruster Nacelle / Pauldron (seated cleanly at z = 0.0142m)
            val nacellePts = listOf(
                V2(sign * 0.0260f, 0.0205f),
                V2(sign * 0.0475f, 0.0242f),
                V2(sign * 0.0585f, 0.0110f),
                V2(sign * 0.0550f, -0.0085f),
                V2(sign * 0.0435f, -0.0185f),
                V2(sign * 0.0260f, -0.0155f)
            )
            extrudeBeveledPoly(nacellePts, zBack = 0.0142f, zFront = 0.0220f, bevelXY = 0.0014f, bevelZ = 0.0018f)

            // Swept Armored Wing-Spar Leading-Edge Spine Rib
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0290f, 0.0175f), 0.0024f, 0.92f),
                    CabCut(V2(sign * 0.0455f, 0.0222f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.0555f, 0.0108f), 0.0026f, 0.96f),
                    CabCut(V2(sign * 0.0490f, -0.0088f), 0.0022f, 0.88f)
                ),
                low = 0.0188f,
                high = 0.0242f,
                bevel = 0.44f
            )

            // 3 Sculpted Tiered Afterburner Thruster Vent Pods along each wing nacelle
            val ventSpecs = arrayOf(
                Triple(0.0395f, 0.0132f, 0.0032f),
                Triple(0.0455f, 0.0020f, 0.0035f),
                Triple(0.0405f, -0.0095f, 0.0030f)
            )
            for ((vx, vy, vr) in ventSpecs) {
                // Outer chamfered hexagonal vernier thruster bell shroud
                boss(V3(sign * vx, vy, 0f), r = vr * 1.18f, low = 0.0196f, high = 0.0236f, sides = 6, bevel = 0.28f)
                // Inner raised thruster exhaust nozzle ring + intake louver fin
                hexagonalBezelRing(
                    cx = sign * vx,
                    cy = vy,
                    rInner = vr * 0.56f,
                    rOuter = vr * 0.96f,
                    zLow = 0.0220f,
                    zHigh = 0.0248f,
                    phaseDeg = 30f
                )
            }

            // 3 Serrated Mecha Armor Leading-Edge Saw-Notch Winglets along the upper wing spar
            val serrations = arrayOf(
                Pair(V2(sign * 0.0365f, 0.0205f), V2(sign * 0.0510f, 0.0342f)),
                Pair(V2(sign * 0.0485f, 0.0185f), V2(sign * 0.0655f, 0.0298f)),
                Pair(V2(sign * 0.0565f, 0.0100f), V2(sign * 0.0725f, 0.0195f))
            )
            for ((sRoot, sTip) in serrations) {
                facetedCrystalPlume(
                    root = sRoot,
                    tip = sTip,
                    archSign = sign,
                    archAmt = 0.0012f,
                    maxHalfW = 0.0022f,
                    zBack = 0.0156f,
                    zEdge = 0.0198f,
                    zCrown = 0.0226f,
                    zRidge = 0.0240f,
                    steps = 5
                )
            }

            // TIER 1: Upper Swept Mecha-Valkyrie Aegis Pinion Feather Blades (2 blades per wing)
            facetedCrystalPlume(
                root = V2(sign * 0.0285f, 0.0188f),
                tip = V2(sign * 0.0802f, 0.0396f),
                archSign = sign,
                archAmt = 0.0040f,
                maxHalfW = 0.0044f,
                zBack = 0.0146f,
                zEdge = 0.0194f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 9
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0335f, 0.0138f),
                tip = V2(sign * 0.0745f, 0.0285f),
                archSign = sign,
                archAmt = 0.0032f,
                maxHalfW = 0.0039f,
                zBack = 0.0146f,
                zEdge = 0.0192f,
                zCrown = 0.0226f,
                zRidge = 0.0240f,
                steps = 8
            )

            // TIER 2: Hero Primary Mach-Blade Wings (longest razor blade peaking at EXACT x = ±0.0868m!)
            facetedCrystalPlume(
                root = V2(sign * 0.0305f, 0.0062f),
                tip = V2(sign * 0.0868f, 0.0122f),
                archSign = sign,
                archAmt = 0.0030f,
                maxHalfW = 0.0048f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0234f,
                zRidge = 0.0250f,
                steps = 10
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0320f, -0.0005f),
                tip = V2(sign * 0.0820f, -0.0005f),
                archSign = sign,
                archAmt = 0.0024f,
                maxHalfW = 0.0043f,
                zBack = 0.0144f,
                zEdge = 0.0192f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 9
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0310f, -0.0072f),
                tip = V2(sign * 0.0760f, -0.0132f),
                archSign = -sign,
                archAmt = 0.0022f,
                maxHalfW = 0.0038f,
                zBack = 0.0144f,
                zEdge = 0.0188f,
                zCrown = 0.0222f,
                zRidge = 0.0236f,
                steps = 8
            )

            // TIER 3: Lower Swept Afterburner Tail Feather Blades (2 blades per wing, strictly y >= -0.036m)
            facetedCrystalPlume(
                root = V2(sign * 0.0295f, -0.0128f),
                tip = V2(sign * 0.0705f, -0.0268f),
                archSign = -sign,
                archAmt = 0.0028f,
                maxHalfW = 0.0036f,
                zBack = 0.0142f,
                zEdge = 0.0186f,
                zCrown = 0.0218f,
                zRidge = 0.0232f,
                steps = 8
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0270f, -0.0168f),
                tip = V2(sign * 0.0565f, -0.0358f),
                archSign = -sign,
                archAmt = 0.0024f,
                maxHalfW = 0.0032f,
                zBack = 0.0142f,
                zEdge = 0.0184f,
                zCrown = 0.0214f,
                zRidge = 0.0226f,
                steps = 7
            )
        }

        // 21f3-d. Central Angular Valkyrie V-Crest Visor Core (peaking at EXACT z = +0.0260m!)
        // Armored hexagonal core plinth seated cleanly at z = 0.0142m
        boss(V3.ZERO, r = 0.0196f, low = 0.0142f, high = 0.0212f, sides = 6, bevel = 0.24f)
        // Stepped angular Valkyrie visor shield mask plate
        val visorMask = listOf(
            V2(0.0000f, -0.0165f),
            V2(0.0142f, -0.0068f),
            V2(0.0168f, 0.0068f),
            V2(0.0088f, 0.0156f),
            V2(0.0000f, 0.0132f),
            V2(-0.0088f, 0.0156f),
            V2(-0.0168f, 0.0068f),
            V2(-0.0142f, -0.0068f)
        )
        extrudeBeveledPoly(visorMask, zBack = 0.0194f, zFront = 0.0232f, bevelXY = 0.0011f, bevelZ = 0.0014f)

        // Sculpted Twin Angular Valkyrie V-Crest Chevron Fins & Slanted Visor Brow Guards
        for (sign in listOf(-1f, 1f)) {
            // Hero sweeping outer Valkyrie V-Crest blade (from chin lock up-outward across the visor!)
            facetedCrystalPlume(
                root = V2(sign * 0.0010f, -0.0124f),
                tip = V2(sign * 0.0242f, 0.0148f),
                archSign = -sign,
                archAmt = 0.0018f,
                maxHalfW = 0.0032f,
                zBack = 0.0198f,
                zEdge = 0.0224f,
                zCrown = 0.0242f,
                zRidge = 0.0254f,
                steps = 7
            )
            // Secondary upper inner Valkyrie V-antenna crest blade
            facetedCrystalPlume(
                root = V2(sign * 0.0022f, -0.0038f),
                tip = V2(sign * 0.0156f, 0.0188f),
                archSign = -sign,
                archAmt = 0.0012f,
                maxHalfW = 0.0022f,
                zBack = 0.0200f,
                zEdge = 0.0222f,
                zCrown = 0.0238f,
                zRidge = 0.0250f,
                steps = 5
            )
            // Slanted optical visor brow hood flanking the central diamond sensor eye
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0046f, 0.0032f), 0.0014f, 0.92f),
                    CabCut(V2(sign * 0.0134f, 0.0086f), 0.0016f, 1.00f)
                ),
                low = 0.0208f,
                high = 0.0246f,
                bevel = 0.44f
            )
        }

        // Central Crimson Valkyrie Visor Diamond Core peaking at EXACT z = +0.0260m!
        facetedDiamondLozengeGem(
            cx = 0f,
            cy = 0.0018f,
            rx = 0.0058f,
            ry = 0.0086f,
            zBase = 0.0204f,
            zBezelFoot = 0.0210f,
            zBezelTop = 0.0222f,
            zStepIn = 0.0228f,
            zGirdle = 0.0238f,
            zCrownMid = 0.0250f,
            zTable = 0.0260f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 21f4. Machine Gimmick #14: Royal Pharaoh Winged Sun-Disk Crown Emblem
    //       (P 羽根モノ・ロイヤルファラオ 16R):
    //       Central raised domed golden solar orb surrounded by a beveled
    //       cartouche halo ring, flanked by symmetrical twin flared Art-Deco
    //       Falcon Wings (multi-tiered stepped golden feather blades), twin
    //       rearing Uraeus Cobra Hood Finials crowning the top arc, and a
    //       sharp Ankh / Obelisk keystone pendant anchoring the bottom center!
    //       Exact envelope parity with CrimsonValkyrieGimmick / DragonPhoenixGimmick:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildRoyalPharaohGimmickMesh(engine: Engine): MeshData =
        buildRoyalPharaohGimmickRaw().upload(engine)

    internal fun buildRoyalPharaohGimmickRaw(): RawMesh = rawMesh {
        // 21f4-a. Central Raised Domed Golden Solar Orb & Beveled Cartouche Halo Ring
        // Grounded stepped solar medallion plinth seated cleanly at z = 0.0142m
        boss(V3.ZERO, r = 0.0188f, low = 0.0142f, high = 0.0196f, sides = 32, bevel = 0.24f)

        // 16-Ray Golden Solar Corona Bezel Collar encircling the domed solar orb
        val solarCorona = List(32) { i ->
            val ang = (i * 11.25) * PI / 180.0
            val r = if (i % 2 == 0) 0.0176f else 0.0138f
            V2(cos(ang).toFloat() * r, sin(ang).toFloat() * r)
        }
        extrudeBeveledPoly(solarCorona, zBack = 0.0188f, zFront = 0.0214f, bevelXY = 0.0005f, bevelZ = 0.0007f)

        // Hero Raised Smooth Domed Golden Solar Orb (Ra Sun-Disk) peaking at EXACT z = +0.0260m!
        ovalDome(
            cx = 0f,
            cy = 0f,
            rx = 0.0134f,
            ry = 0.0134f,
            zBack = 0.0176f,
            zShoulder = 0.0200f,
            zPeak = 0.0260f,
            segments = 32,
            domeSteps = 7
        )

        // Outer & Inner Beveled Royal Cartouche Halo Rings (openwork golden gallery between halos)
        arc(
            center = V2(0f, 0f),
            radius = 0.0308f,
            width = 0.0019f,
            low = 0.0146f,
            high = 0.0220f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0206f,
            width = 0.0016f,
            low = 0.0154f,
            high = 0.0228f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // 8 Symmetrical Radiant Lotus-Papyrus Openwork Halo Spokes & Gold Cartouche Studs
        for (i in 0 until 8) {
            val ang = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(ang).toFloat()
            val s = sin(ang).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0204f, s * 0.0204f), 0.0013f, 0.94f),
                    CabCut(V2(c * 0.0310f, s * 0.0310f), 0.0015f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0218f,
                bevel = 0.42f
            )
            boss(
                V3(c * 0.0308f, s * 0.0308f, 0f),
                r = 0.0019f,
                low = 0.0186f,
                high = 0.0234f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // 21f4-b. Twin Rearing Uraeus Cobra Hood Finials & Royal Solar-Crown Spire (EXACT yMax = +0.0432m!)
        // Compact Stepped Egyptian Temple Cornice Seat cradling the central Solar Pyramidion
        val crownCornice = listOf(
            V2(-0.0092f, 0.0286f),
            V2(0.0092f, 0.0286f),
            V2(0.0076f, 0.0346f),
            V2(0.0000f, 0.0362f),
            V2(-0.0076f, 0.0346f)
        )
        extrudeBeveledPoly(crownCornice, zBack = 0.0144f, zFront = 0.0218f, bevelXY = 0.0008f, bevelZ = 0.0014f)

        // Central Royal Solar Pyramidion Crown Spire peaking cleanly at EXACT y = +0.0432m!
        facetedCrystalPlume(
            root = V2(0f, 0.0282f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0.0f,
            maxHalfW = 0.0040f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0234f,
            zRidge = 0.0250f,
            steps = 6
        )

        // Twin Symmetrical Rearing Uraeus Cobras with flared spade hoods flanking the top crown arc
        for (sign in listOf(-1f, 1f)) {
            // Iconic Flared Teardrop/Spade Uraeus Cobra Hood Shield rising cleanly from the upper cartouche arc
            val cobraHood = listOf(
                V2(sign * 0.0132f, 0.0258f),
                V2(sign * 0.0204f, 0.0268f),
                V2(sign * 0.0246f, 0.0324f),
                V2(sign * 0.0236f, 0.0372f),
                V2(sign * 0.0182f, 0.0402f),
                V2(sign * 0.0124f, 0.0384f),
                V2(sign * 0.0110f, 0.0330f)
            )
            extrudeBeveledPoly(cobraHood, zBack = 0.0146f, zFront = 0.0216f, bevelXY = 0.0008f, bevelZ = 0.0013f)

            // Smooth S-Rearing Uraeus Cobra Spine rising through the center of the flared hood to regal arched head
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0156f, 0.0220f), 0.0019f, 0.90f),
                    CabCut(V2(sign * 0.0176f, 0.0268f), 0.0021f, 0.96f),
                    CabCut(V2(sign * 0.0182f, 0.0322f), 0.0022f, 1.00f),
                    CabCut(V2(sign * 0.0170f, 0.0368f), 0.0020f, 1.00f),
                    CabCut(V2(sign * 0.0138f, 0.0394f), 0.0017f, 0.96f),
                    CabCut(V2(sign * 0.0102f, 0.0390f), 0.0014f, 0.92f)
                ),
                low = 0.0160f,
                high = 0.0240f,
                bevel = 0.44f
            )

            // 3 Sculpted Horizontal Golden Cloisonne Uraeus Hood Rib Chevrons inset cleanly across each cobra hood
            val ribSpecs = arrayOf(
                Triple(0.0130f, 0.0222f, 0.0306f),
                Triple(0.0126f, 0.0230f, 0.0336f),
                Triple(0.0134f, 0.0218f, 0.0364f)
            )
            for ((xIn, xOut, yRib) in ribSpecs) {
                sweep(
                    listOf(
                        CabCut(V2(sign * xIn, yRib), 0.00080f, 0.94f),
                        CabCut(V2(sign * xOut, yRib + 0.0003f), 0.00085f, 1.00f)
                    ),
                    low = 0.0204f,
                    high = 0.0232f,
                    bevel = 0.42f
                )
            }

            // Crowned Mini Solar-Disk Finial perched cleanly atop each rearing Uraeus cobra head
            boss(
                V3(sign * 0.0146f, 0.0410f, 0f),
                r = 0.0019f,
                low = 0.0188f,
                high = 0.0244f,
                sides = 10,
                bevel = 0.30f
            )
            // Gleaming Faceted Uraeus Cobra Eye Glint
            diamondGem(
                cx = sign * 0.0130f,
                cy = 0.0384f,
                cz = 0.0234f,
                rx = 0.0012f,
                ry = 0.0014f,
                depthFront = 0.0014f,
                depthBack = 0.0010f,
                uBase = 0.5f
            )
        }

        // 21f4-c. Sharp Ankh / Obelisk Keystone Pendant Anchoring the Bottom Center (EXACT yMin = -0.0432m!)
        // Royal Cartouche Shen-Knot Horizontal Base Bar with Twin Gold End-Clasps
        sweep(
            listOf(
                CabCut(V2(-0.0156f, -0.0278f), 0.0021f, 0.96f),
                CabCut(V2(0.0156f, -0.0278f), 0.0021f, 0.96f)
            ),
            low = 0.0152f,
            high = 0.0226f,
            bevel = 0.44f
        )
        for (sign in listOf(-1f, 1f)) {
            boss(V3(sign * 0.0160f, -0.0278f, 0f), r = 0.0023f, low = 0.0152f, high = 0.0232f, sides = 8, bevel = 0.30f)
        }

        // Genuinely Pierced Sculpted 3D Royal Ankh (☥) Oval Loop crowning the Shen-Knot crossbar
        val ankhSegs = 16
        val ankhLoop = List(ankhSegs + 1) { k ->
            val step = if (k == ankhSegs) 0 else k
            val ang = (2.0 * PI * step / ankhSegs)
            val rx = 0.0044f * (1f + 0.14f * sin(ang).toFloat())
            val px = cos(ang).toFloat() * rx
            val py = -0.0234f + sin(ang).toFloat() * 0.0044f
            CabCut(V2(px, py), 0.00125f, 1.0f)
        }
        sweep(ankhLoop, low = 0.0172f, high = 0.0238f, bevel = 0.42f, closed = true)

        // Flared Art-Deco Ankh Horizontal Crossbar Arms
        val ankhCrossbar = listOf(
            V2(-0.0124f, -0.0294f),
            V2(0.0124f, -0.0294f),
            V2(0.0110f, -0.0266f),
            V2(-0.0110f, -0.0266f)
        )
        extrudeBeveledPoly(ankhCrossbar, zBack = 0.0154f, zFront = 0.0236f, bevelXY = 0.0007f, bevelZ = 0.0012f)

        // Stepped Obelisk Keystone Backing Apron
        val obeliskApron = listOf(
            V2(-0.0108f, -0.0290f),
            V2(-0.0128f, -0.0342f),
            V2(-0.0068f, -0.0378f),
            V2(0.0000f, -0.0366f),
            V2(0.0068f, -0.0378f),
            V2(0.0128f, -0.0342f),
            V2(0.0108f, -0.0290f)
        )
        extrudeBeveledPoly(obeliskApron, zBack = 0.0144f, zFront = 0.0216f, bevelXY = 0.0009f, bevelZ = 0.0014f)

        // Sharp Royal Obelisk Keystone Pendant Spire descending to EXACT y = -0.0432m!
        facetedCrystalPlume(
            root = V2(0f, -0.0268f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0.0f,
            maxHalfW = 0.0040f,
            zBack = 0.0148f,
            zEdge = 0.0194f,
            zCrown = 0.0232f,
            zRidge = 0.0250f,
            steps = 7
        )
        // Twin flanking Papyrus / Lotus Pendant Guard Blades + Central Ankh Knot Diamond Jewel
        for (sign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(sign * 0.0076f, -0.0296f),
                tip = V2(sign * 0.0150f, -0.0386f),
                archSign = sign,
                archAmt = 0.0008f,
                maxHalfW = 0.0019f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zCrown = 0.0218f,
                zRidge = 0.0232f,
                steps = 5
            )
        }
        diamondGem(
            cx = 0f,
            cy = -0.0282f,
            cz = 0.0228f,
            rx = 0.0030f,
            ry = 0.0034f,
            depthFront = 0.0020f,
            depthBack = 0.0014f,
            uBase = 0.5f
        )

        // 21f4-d. Symmetrical Twin Flared Art-Deco Falcon Wings (Multi-Tiered Stepped Golden Feather Blades!)
        for (sign in listOf(-1f, 1f)) {
            // Stepped Golden Wing-Shoulder Pectoral Mantle seated cleanly at z = 0.0142m
            val wingMantle = listOf(
                V2(sign * 0.0258f, 0.0205f),
                V2(sign * 0.0468f, 0.0246f),
                V2(sign * 0.0588f, 0.0135f),
                V2(sign * 0.0545f, -0.0065f),
                V2(sign * 0.0428f, -0.0175f),
                V2(sign * 0.0258f, -0.0155f)
            )
            extrudeBeveledPoly(wingMantle, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0013f, bevelZ = 0.0017f)

            // Double Stepped Leading-Edge Wing-Bow Golden Cornice Bars (classic Egyptian winged sun-disk collar)
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0280f, 0.0195f), 0.0024f, 0.94f),
                    CabCut(V2(sign * 0.0455f, 0.0238f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.0595f, 0.0195f), 0.0025f, 0.96f),
                    CabCut(V2(sign * 0.0715f, 0.0245f), 0.0020f, 0.90f)
                ),
                low = 0.0188f,
                high = 0.0244f,
                bevel = 0.44f
            )
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0285f, 0.0138f), 0.0020f, 0.92f),
                    CabCut(V2(sign * 0.0445f, 0.0168f), 0.0023f, 1.00f),
                    CabCut(V2(sign * 0.0550f, 0.0092f), 0.0021f, 0.96f),
                    CabCut(V2(sign * 0.0480f, -0.0082f), 0.0018f, 0.88f)
                ),
                low = 0.0180f,
                high = 0.0234f,
                bevel = 0.44f
            )

            // TIER 1: Primary Cascading Art-Deco Golden Flight-Feather Blades (8 stepped graduated blades!)
            // Upper Leading-Edge Royal Pinion Flare
            artDecoFeatherBlade(
                root = V2(sign * 0.0275f, 0.0215f),
                tip = V2(sign * 0.0815f, 0.0372f),
                archSign = sign,
                archAmt = 0.0022f,
                rootHalfW = 0.0034f,
                tipHalfW = 0.0038f,
                zBack = 0.0146f,
                zEdge = 0.0194f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 6
            )
            // HERO LONGEST PRIMARY FALCON PINION #1 — reaching EXACT x = ±0.0868m!
            artDecoFeatherBlade(
                root = V2(sign * 0.0305f, 0.0155f),
                tip = V2(sign * 0.0868f, 0.0225f),
                archSign = sign,
                archAmt = 0.0022f,
                rootHalfW = 0.0038f,
                tipHalfW = 0.0044f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0234f,
                zRidge = 0.0250f,
                steps = 7
            )
            // Primary Stepped Pinion #2
            artDecoFeatherBlade(
                root = V2(sign * 0.0320f, 0.0085f),
                tip = V2(sign * 0.0825f, 0.0102f),
                archSign = sign,
                archAmt = 0.0020f,
                rootHalfW = 0.0036f,
                tipHalfW = 0.0041f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 6
            )
            // Primary Stepped Pinion #3
            artDecoFeatherBlade(
                root = V2(sign * 0.0320f, 0.0012f),
                tip = V2(sign * 0.0770f, -0.0012f),
                archSign = sign,
                archAmt = 0.0018f,
                rootHalfW = 0.0034f,
                tipHalfW = 0.0039f,
                zBack = 0.0144f,
                zEdge = 0.0192f,
                zCrown = 0.0226f,
                zRidge = 0.0242f,
                steps = 6
            )
            // Primary Stepped Pinion #4
            artDecoFeatherBlade(
                root = V2(sign * 0.0310f, -0.0055f),
                tip = V2(sign * 0.0705f, -0.0118f),
                archSign = -sign,
                archAmt = 0.0016f,
                rootHalfW = 0.0033f,
                tipHalfW = 0.0037f,
                zBack = 0.0144f,
                zEdge = 0.0188f,
                zCrown = 0.0222f,
                zRidge = 0.0236f,
                steps = 6
            )
            // Lower Stepped Graduated Feather #5
            artDecoFeatherBlade(
                root = V2(sign * 0.0295f, -0.0112f),
                tip = V2(sign * 0.0628f, -0.0215f),
                archSign = -sign,
                archAmt = 0.0016f,
                rootHalfW = 0.0031f,
                tipHalfW = 0.0035f,
                zBack = 0.0142f,
                zEdge = 0.0186f,
                zCrown = 0.0218f,
                zRidge = 0.0232f,
                steps = 6
            )
            // Lower Stepped Graduated Feather #6
            artDecoFeatherBlade(
                root = V2(sign * 0.0275f, -0.0158f),
                tip = V2(sign * 0.0535f, -0.0298f),
                archSign = -sign,
                archAmt = 0.0015f,
                rootHalfW = 0.0029f,
                tipHalfW = 0.0032f,
                zBack = 0.0142f,
                zEdge = 0.0184f,
                zCrown = 0.0214f,
                zRidge = 0.0226f,
                steps = 5
            )
            // Lower Inner Stepped Feather #7
            artDecoFeatherBlade(
                root = V2(sign * 0.0248f, -0.0195f),
                tip = V2(sign * 0.0425f, -0.0348f),
                archSign = -sign,
                archAmt = 0.0014f,
                rootHalfW = 0.0026f,
                tipHalfW = 0.0029f,
                zBack = 0.0142f,
                zEdge = 0.0182f,
                zCrown = 0.0210f,
                zRidge = 0.0222f,
                steps = 5
            )

            // TIER 2: Proud Overlapping Stepped Cloisonne Mid-Covert Feather Blades (4 blades per wing)
            artDecoFeatherBlade(
                root = V2(sign * 0.0315f, 0.0152f),
                tip = V2(sign * 0.0645f, 0.0208f),
                archSign = sign,
                archAmt = 0.0014f,
                rootHalfW = 0.0028f,
                tipHalfW = 0.0032f,
                zBack = 0.0182f,
                zEdge = 0.0212f,
                zCrown = 0.0238f,
                zRidge = 0.0252f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0325f, 0.0072f),
                tip = V2(sign * 0.0605f, 0.0084f),
                archSign = sign,
                archAmt = 0.0012f,
                rootHalfW = 0.0027f,
                tipHalfW = 0.0031f,
                zBack = 0.0182f,
                zEdge = 0.0210f,
                zCrown = 0.0236f,
                zRidge = 0.0250f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0315f, -0.0008f),
                tip = V2(sign * 0.0555f, -0.0032f),
                archSign = -sign,
                archAmt = 0.0011f,
                rootHalfW = 0.0026f,
                tipHalfW = 0.0029f,
                zBack = 0.0180f,
                zEdge = 0.0208f,
                zCrown = 0.0234f,
                zRidge = 0.0246f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0295f, -0.0082f),
                tip = V2(sign * 0.0490f, -0.0138f),
                archSign = -sign,
                archAmt = 0.0010f,
                rootHalfW = 0.0024f,
                tipHalfW = 0.0027f,
                zBack = 0.0178f,
                zEdge = 0.0204f,
                zCrown = 0.0228f,
                zRidge = 0.0242f,
                steps = 5
            )

            // Twin Faceted Royal Lapis-Gold Shoulder Jewels seated proudly on the upper wing-bow arch
            diamondGem(
                cx = sign * 0.0385f,
                cy = 0.0218f,
                cz = 0.0236f,
                rx = 0.0024f,
                ry = 0.0028f,
                depthFront = 0.0019f,
                depthBack = 0.0014f,
                uBase = 0.35f
            )
            diamondGem(
                cx = sign * 0.0510f,
                cy = 0.0226f,
                cz = 0.0236f,
                rx = 0.0022f,
                ry = 0.0026f,
                depthFront = 0.0018f,
                depthBack = 0.0014f,
                uBase = 0.65f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 21f5. Machine Gimmick #14: Prism Aurora (e V-ZONE プリズム・オーロラ ∞)
    //       8-point faceted Prism Aurora Starburst core surrounded by concentric
    //       octagonal refracting halos, crown & pendant refraction spires, and
    //       Twin Swept Refracting Crystal Wings!
    //       Exact envelope parity:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildPrismAuroraGimmickMesh(engine: Engine): MeshData =
        buildPrismAuroraGimmickRaw().upload(engine)

    internal fun buildPrismAuroraGimmickRaw(): RawMesh = rawMesh {
        // 21f5-a. Central 8-Point Faceted Prism Aurora Starburst Core & Concentric Halos
        boss(V3.ZERO, r = 0.0218f, low = 0.0142f, high = 0.0196f, sides = 8, bevel = 0.24f)

        // Outer & Inner Beveled Octagonal Prism Refraction Halo Rings
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0272f,
            rOuter = 0.0318f,
            zLow = 0.0146f,
            zHigh = 0.0222f,
            phaseDeg = 22.5f
        )
        imperialOctagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0192f,
            rOuter = 0.0230f,
            zLow = 0.0154f,
            zHigh = 0.0230f,
            phaseDeg = 0f
        )

        // 8 Radial Prism Light-Guide Spokes + Octagonal Corner Diamond Studs
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0212f, s * 0.0212f), 0.0014f, 0.94f),
                    CabCut(V2(c * 0.0298f, s * 0.0298f), 0.0016f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0220f,
                bevel = 0.42f
            )
            diamondGem(
                cx = c * 0.0295f,
                cy = s * 0.0295f,
                cz = 0.0218f,
                rx = 0.0020f,
                ry = 0.0020f,
                depthFront = 0.0016f,
                depthBack = 0.0012f,
                uBase = i / 8f
            )
        }

        // Hero Central 8-Point Faceted Prism Aurora Starburst Core peaking at EXACT z = +0.0260m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0186f,
            rDiagonal = 0.0150f,
            rValley = 0.0086f,
            zBase = 0.0180f,
            zGirdle = 0.0206f,
            zCrown1 = 0.0232f,
            zCrown2 = 0.0248f,
            zTable = 0.0256f,
            zPeak = 0.0260f
        )

        // 21f5-b. Upper Aurora Crown Spire (EXACT yMax = +0.0432m) & Lower Pendulum Spire (EXACT yMin = -0.0432m)
        facetedCrystalPlume(
            root = V2(0f, 0.0250f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0044f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0234f,
            zRidge = 0.0252f,
            steps = 6
        )
        facetedCrystalPlume(
            root = V2(0f, -0.0250f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0044f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0234f,
            zRidge = 0.0252f,
            steps = 6
        )
        for (sign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(sign * 0.0088f, 0.0262f),
                tip = V2(sign * 0.0154f, 0.0394f),
                archSign = sign,
                archAmt = 0.0008f,
                maxHalfW = 0.0022f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zCrown = 0.0220f,
                zRidge = 0.0234f,
                steps = 5
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0088f, -0.0262f),
                tip = V2(sign * 0.0154f, -0.0394f),
                archSign = -sign,
                archAmt = 0.0008f,
                maxHalfW = 0.0022f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zCrown = 0.0220f,
                zRidge = 0.0234f,
                steps = 5
            )
        }

        // 21f5-c. Twin Swept Refracting Crystal Wings (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            val wingMantle = listOf(
                V2(sign * 0.0256f, 0.0192f),
                V2(sign * 0.0458f, 0.0228f),
                V2(sign * 0.0568f, 0.0120f),
                V2(sign * 0.0532f, -0.0072f),
                V2(sign * 0.0412f, -0.0172f),
                V2(sign * 0.0256f, -0.0150f)
            )
            extrudeBeveledPoly(wingMantle, zBack = 0.0142f, zFront = 0.0216f, bevelXY = 0.0012f, bevelZ = 0.0016f)

            // 6 Graduated Swept Refracting Crystal Plumes per wing
            facetedCrystalPlume(
                root = V2(sign * 0.0270f, 0.0195f),
                tip = V2(sign * 0.0790f, 0.0365f),
                archSign = sign,
                archAmt = 0.0018f,
                maxHalfW = 0.0036f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 6
            )
            // Hero Longest Refracting Crystal Wingtip reaching EXACT x = ±0.0868m!
            facetedCrystalPlume(
                root = V2(sign * 0.0295f, 0.0130f),
                tip = V2(sign * 0.0868f, 0.0215f),
                archSign = sign,
                archAmt = 0.0020f,
                maxHalfW = 0.0042f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0234f,
                zRidge = 0.0252f,
                steps = 7
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0305f, 0.0055f),
                tip = V2(sign * 0.0815f, 0.0085f),
                archSign = sign,
                archAmt = 0.0018f,
                maxHalfW = 0.0039f,
                zBack = 0.0144f,
                zEdge = 0.0192f,
                zCrown = 0.0228f,
                zRidge = 0.0246f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0300f, -0.0020f),
                tip = V2(sign * 0.0750f, -0.0045f),
                archSign = sign,
                archAmt = 0.0016f,
                maxHalfW = 0.0037f,
                zBack = 0.0144f,
                zEdge = 0.0190f,
                zCrown = 0.0224f,
                zRidge = 0.0240f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0285f, -0.0095f),
                tip = V2(sign * 0.0670f, -0.0175f),
                archSign = -sign,
                archAmt = 0.0015f,
                maxHalfW = 0.0034f,
                zBack = 0.0142f,
                zEdge = 0.0186f,
                zCrown = 0.0218f,
                zRidge = 0.0234f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0260f, -0.0160f),
                tip = V2(sign * 0.0555f, -0.0285f),
                archSign = -sign,
                archAmt = 0.0014f,
                maxHalfW = 0.0030f,
                zBack = 0.0142f,
                zEdge = 0.0184f,
                zCrown = 0.0214f,
                zRidge = 0.0228f,
                steps = 5
            )

            // Tier-2 Proud Secondary Refracting Overlay Shards + Twin Wing-Bow Prism Jewels
            facetedCrystalPlume(
                root = V2(sign * 0.0315f, 0.0135f),
                tip = V2(sign * 0.0630f, 0.0195f),
                archSign = sign,
                archAmt = 0.0012f,
                maxHalfW = 0.0030f,
                zBack = 0.0182f,
                zEdge = 0.0212f,
                zCrown = 0.0238f,
                zRidge = 0.0252f,
                steps = 5
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0315f, 0.0020f),
                tip = V2(sign * 0.0570f, -0.0010f),
                archSign = -sign,
                archAmt = 0.0010f,
                maxHalfW = 0.0028f,
                zBack = 0.0180f,
                zEdge = 0.0210f,
                zCrown = 0.0234f,
                zRidge = 0.0248f,
                steps = 5
            )
            diamondGem(
                cx = sign * 0.0410f,
                cy = 0.0155f,
                cz = 0.0232f,
                rx = 0.0025f,
                ry = 0.0028f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.30f
            )
            diamondGem(
                cx = sign * 0.0535f,
                cy = 0.0175f,
                cz = 0.0232f,
                rx = 0.0022f,
                ry = 0.0025f,
                depthFront = 0.0018f,
                depthBack = 0.0014f,
                uBase = 0.70f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 21f6. Machine Gimmick #15: Abyssal Tide (P 深淵海皇・アビスタイド Ω)
    //       Sculpted Abyssal Trident Crest + Sonar Containment Halos + Dual
    //       Swept Hydro-Fin Blades!
    //       Exact envelope parity:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildAbyssalTideGimmickMesh(engine: Engine): MeshData =
        buildAbyssalTideGimmickRaw().upload(engine)

    internal fun buildAbyssalTideGimmickRaw(): RawMesh = rawMesh {
        // 21f6-a. Central Trench Sonar Ring & Grounded Plinth
        boss(V3.ZERO, r = 0.0210f, low = 0.0142f, high = 0.0196f, sides = 24, bevel = 0.24f)
        arc(
            center = V2(0f, 0f),
            radius = 0.0308f,
            width = 0.0019f,
            low = 0.0148f,
            high = 0.0220f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0224f,
            width = 0.0016f,
            low = 0.0154f,
            high = 0.0228f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )
        for (i in 0 until 8) {
            val a = (i * 45.0 + 22.5) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0204f, s * 0.0204f), 0.0013f, 0.94f),
                    CabCut(V2(c * 0.0310f, s * 0.0310f), 0.0015f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0218f,
                bevel = 0.42f
            )
            boss(
                V3(c * 0.0308f, s * 0.0308f, 0f),
                r = 0.0019f,
                low = 0.0186f,
                high = 0.0234f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // 21f6-b. Sculpted Abyssal Trident Crest (EXACT yMax = +0.0432m, yMin = -0.0432m!)
        // Main Center Trident Spear Blade rising to EXACT y = +0.0432m
        facetedCrystalPlume(
            root = V2(0f, -0.0220f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0044f,
            zBack = 0.0152f,
            zEdge = 0.0200f,
            zCrown = 0.0236f,
            zRidge = 0.0252f,
            steps = 8
        )
        // Lower Abyssal Keel Anchor Spear descending to EXACT y = -0.0432m
        facetedCrystalPlume(
            root = V2(0f, -0.0160f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0040f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0232f,
            zRidge = 0.0250f,
            steps = 6
        )

        // Trident Horizontal Crossguard Collar & Twin Curved Barbed Outer Trident Prongs
        val tridentCrossguard = listOf(
            V2(-0.0208f, 0.0124f),
            V2(0.0208f, 0.0124f),
            V2(0.0182f, 0.0190f),
            V2(0.0000f, 0.0206f),
            V2(-0.0182f, 0.0190f)
        )
        extrudeBeveledPoly(tridentCrossguard, zBack = 0.0152f, zFront = 0.0230f, bevelXY = 0.0008f, bevelZ = 0.0012f)

        for (sign in listOf(-1f, 1f)) {
            // Swept Curved Barbed Outer Trident Prong
            facetedCrystalPlume(
                root = V2(sign * 0.0172f, 0.0152f),
                tip = V2(sign * 0.0178f, 0.0398f),
                archSign = -sign,
                archAmt = 0.0034f,
                maxHalfW = 0.0034f,
                zBack = 0.0150f,
                zEdge = 0.0196f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 6
            )
            // Lower Anchor Guard Fin
            facetedCrystalPlume(
                root = V2(sign * 0.0082f, -0.0270f),
                tip = V2(sign * 0.0154f, -0.0384f),
                archSign = sign,
                archAmt = 0.0009f,
                maxHalfW = 0.0020f,
                zBack = 0.0148f,
                zEdge = 0.0190f,
                zCrown = 0.0220f,
                zRidge = 0.0234f,
                steps = 5
            )
        }

        // Hero Domed Bioluminescent Abyssal Core Pearl peaking at EXACT z = +0.0260m!
        ovalDome(
            cx = 0f,
            cy = 0.0010f,
            rx = 0.0096f,
            ry = 0.0114f,
            zBack = 0.0180f,
            zShoulder = 0.0208f,
            zPeak = 0.0260f,
            segments = 24,
            domeSteps = 6
        )

        // 21f6-c. Dual Swept Hydro-Fin Blades (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            val finMantle = listOf(
                V2(sign * 0.0258f, 0.0195f),
                V2(sign * 0.0470f, 0.0238f),
                V2(sign * 0.0588f, 0.0128f),
                V2(sign * 0.0545f, -0.0068f),
                V2(sign * 0.0425f, -0.0170f),
                V2(sign * 0.0258f, -0.0150f)
            )
            extrudeBeveledPoly(finMantle, zBack = 0.0142f, zFront = 0.0218f, bevelXY = 0.0013f, bevelZ = 0.0017f)

            // Swept Hydro-Fin Leading-Edge Dorsal Rib
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0282f, 0.0188f), 0.0024f, 0.94f),
                    CabCut(V2(sign * 0.0458f, 0.0232f), 0.0027f, 1.00f),
                    CabCut(V2(sign * 0.0600f, 0.0192f), 0.0024f, 0.96f),
                    CabCut(V2(sign * 0.0725f, 0.0242f), 0.0020f, 0.90f)
                ),
                low = 0.0188f,
                high = 0.0244f,
                bevel = 0.44f
            )

            // 6 Swept Curved Hydro-Fin Blades per wing
            artDecoFeatherBlade(
                root = V2(sign * 0.0276f, 0.0212f),
                tip = V2(sign * 0.0808f, 0.0368f),
                archSign = sign,
                archAmt = 0.0022f,
                rootHalfW = 0.0034f,
                tipHalfW = 0.0038f,
                zBack = 0.0146f,
                zEdge = 0.0194f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 6
            )
            // HERO LONGEST DORSAL HYDRO-FIN BLADE reaching EXACT x = ±0.0868m!
            artDecoFeatherBlade(
                root = V2(sign * 0.0305f, 0.0150f),
                tip = V2(sign * 0.0868f, 0.0222f),
                archSign = sign,
                archAmt = 0.0022f,
                rootHalfW = 0.0038f,
                tipHalfW = 0.0044f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0234f,
                zRidge = 0.0250f,
                steps = 7
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0318f, 0.0078f),
                tip = V2(sign * 0.0818f, 0.0094f),
                archSign = sign,
                archAmt = 0.0020f,
                rootHalfW = 0.0036f,
                tipHalfW = 0.0040f,
                zBack = 0.0144f,
                zEdge = 0.0192f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 6
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0316f, 0.0005f),
                tip = V2(sign * 0.0755f, -0.0025f),
                archSign = sign,
                archAmt = 0.0018f,
                rootHalfW = 0.0034f,
                tipHalfW = 0.0038f,
                zBack = 0.0144f,
                zEdge = 0.0190f,
                zCrown = 0.0224f,
                zRidge = 0.0240f,
                steps = 6
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0302f, -0.0068f),
                tip = V2(sign * 0.0675f, -0.0145f),
                archSign = -sign,
                archAmt = 0.0016f,
                rootHalfW = 0.0032f,
                tipHalfW = 0.0035f,
                zBack = 0.0142f,
                zEdge = 0.0186f,
                zCrown = 0.0218f,
                zRidge = 0.0234f,
                steps = 6
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0278f, -0.0132f),
                tip = V2(sign * 0.0568f, -0.0265f),
                archSign = -sign,
                archAmt = 0.0015f,
                rootHalfW = 0.0029f,
                tipHalfW = 0.0032f,
                zBack = 0.0142f,
                zEdge = 0.0184f,
                zCrown = 0.0214f,
                zRidge = 0.0228f,
                steps = 5
            )

            // Tier-2 Proud Overlay Hydro-Fins + Bioluminescent Sonar Jewels
            artDecoFeatherBlade(
                root = V2(sign * 0.0315f, 0.0145f),
                tip = V2(sign * 0.0640f, 0.0200f),
                archSign = sign,
                archAmt = 0.0014f,
                rootHalfW = 0.0028f,
                tipHalfW = 0.0032f,
                zBack = 0.0182f,
                zEdge = 0.0212f,
                zCrown = 0.0238f,
                zRidge = 0.0252f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0315f, 0.0025f),
                tip = V2(sign * 0.0575f, 0.0005f),
                archSign = -sign,
                archAmt = 0.0011f,
                rootHalfW = 0.0026f,
                tipHalfW = 0.0029f,
                zBack = 0.0180f,
                zEdge = 0.0208f,
                zCrown = 0.0234f,
                zRidge = 0.0246f,
                steps = 5
            )
            diamondGem(
                cx = sign * 0.0405f,
                cy = 0.0212f,
                cz = 0.0234f,
                rx = 0.0024f,
                ry = 0.0027f,
                depthFront = 0.0019f,
                depthBack = 0.0014f,
                uBase = 0.35f
            )
            diamondGem(
                cx = sign * 0.0525f,
                cy = 0.0220f,
                cz = 0.0234f,
                rx = 0.0022f,
                ry = 0.0025f,
                depthFront = 0.0018f,
                depthBack = 0.0014f,
                uBase = 0.65f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 21f7. Machine Gimmick #16: Solar Emperor (e 天照・ソーラーエンペラー 777)
    //       Radiant 12-Ray Solar Sun-Disk Crest: forged concentric sun halo rings,
    //       12 faceted sunburst rays radiating cleanly, and a central multifaceted
    //       solar jewel core!
    //       Exact envelope parity:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildSolarEmperorGimmickMesh(engine: Engine): MeshData =
        buildSolarEmperorGimmickRaw().upload(engine)

    internal fun buildSolarEmperorGimmickRaw(): RawMesh = rawMesh {
        // 21f7-a. Forged Concentric Solar Halo Rings & Grounded Plinth
        boss(V3.ZERO, r = 0.0220f, low = 0.0142f, high = 0.0196f, sides = 24, bevel = 0.24f)
        arc(
            center = V2(0f, 0f),
            radius = 0.0318f,
            width = 0.0020f,
            low = 0.0146f,
            high = 0.0224f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0224f,
            width = 0.0017f,
            low = 0.0154f,
            high = 0.0232f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // 12 Radial Solar Halo Bridges + Alternating Perimeter Sun-Diamond Studs
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0205f, s * 0.0205f), 0.0013f, 0.94f),
                    CabCut(V2(c * 0.0320f, s * 0.0320f), 0.0015f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0220f,
                bevel = 0.42f
            )
            if (i % 2 == 0) {
                diamondGem(
                    cx = c * 0.0318f,
                    cy = s * 0.0318f,
                    cz = 0.0220f,
                    rx = 0.0021f,
                    ry = 0.0021f,
                    depthFront = 0.0018f,
                    depthBack = 0.0013f,
                    uBase = i / 12f
                )
            } else {
                boss(
                    V3(c * 0.0318f, s * 0.0318f, 0f),
                    r = 0.0018f,
                    low = 0.0182f,
                    high = 0.0230f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // 21f7-b. 12 Radiating Faceted Sunburst Rays (Elliptical Imperial Solar Silhouette)
        // Zenith (+90 deg) & Nadir (-90 deg) Vertical Crown Rays reaching EXACT y = ±0.0432m!
        for (ySign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(0f, ySign * 0.0235f),
                tip = V2(0f, ySign * 0.0432f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0046f,
                zBack = 0.0146f,
                zEdge = 0.0196f,
                zCrown = 0.0234f,
                zRidge = 0.0252f,
                steps = 6
            )
        }

        // Flanking Left & Right Armored Solar Mantle + 5 Symmetric Faceted Sunburst Rays per Side
        // (2 vertical + 2*5 lateral = 12 primary sunburst rays!)
        for (sign in listOf(-1f, 1f)) {
            val solarMantle = listOf(
                V2(sign * 0.0250f, 0.0205f),
                V2(sign * 0.0468f, 0.0235f),
                V2(sign * 0.0585f, 0.0110f),
                V2(sign * 0.0585f, -0.0110f),
                V2(sign * 0.0468f, -0.0235f),
                V2(sign * 0.0250f, -0.0205f)
            )
            extrudeBeveledPoly(solarMantle, zBack = 0.0142f, zFront = 0.0214f, bevelXY = 0.0012f, bevelZ = 0.0016f)

            // Ray 1 (60 deg / 120 deg): Upper steep solar ray
            facetedCrystalPlume(
                root = V2(sign * 0.0135f, 0.0235f),
                tip = V2(sign * 0.0375f, 0.0402f),
                archSign = sign,
                archAmt = 0.0008f,
                maxHalfW = 0.0034f,
                zBack = 0.0146f,
                zEdge = 0.0192f,
                zCrown = 0.0226f,
                zRidge = 0.0242f,
                steps = 6
            )
            // Ray 2 (30 deg / 150 deg): Upper-wide solar flare wing ray
            facetedCrystalPlume(
                root = V2(sign * 0.0235f, 0.0145f),
                tip = V2(sign * 0.0755f, 0.0322f),
                archSign = sign,
                archAmt = 0.0016f,
                maxHalfW = 0.0040f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 6
            )
            // Ray 3 (0 deg / 180 deg): HERO Equatorial Solar Spear Ray reaching EXACT x = ±0.0868m!
            facetedCrystalPlume(
                root = V2(sign * 0.0265f, 0.0000f),
                tip = V2(sign * 0.0868f, 0.0000f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0048f,
                zBack = 0.0144f,
                zEdge = 0.0198f,
                zCrown = 0.0236f,
                zRidge = 0.0254f,
                steps = 7
            )
            // Ray 4 (-30 deg / -150 deg): Lower-wide solar flare wing ray
            facetedCrystalPlume(
                root = V2(sign * 0.0235f, -0.0145f),
                tip = V2(sign * 0.0755f, -0.0322f),
                archSign = -sign,
                archAmt = 0.0016f,
                maxHalfW = 0.0040f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 6
            )
            // Ray 5 (-60 deg / -120 deg): Lower steep solar ray
            facetedCrystalPlume(
                root = V2(sign * 0.0135f, -0.0235f),
                tip = V2(sign * 0.0375f, -0.0402f),
                archSign = -sign,
                archAmt = 0.0008f,
                maxHalfW = 0.0034f,
                zBack = 0.0146f,
                zEdge = 0.0192f,
                zCrown = 0.0226f,
                zRidge = 0.0242f,
                steps = 6
            )

            // Secondary Tier-2 Proud Solar Crown Rib Overlays + Wing-Shoulder Solar Jewels
            for (ySign in listOf(-1f, 1f)) {
                facetedCrystalPlume(
                    root = V2(sign * 0.0310f, ySign * 0.0115f),
                    tip = V2(sign * 0.0665f, ySign * 0.0185f),
                    archSign = sign * ySign,
                    archAmt = 0.0012f,
                    maxHalfW = 0.0029f,
                    zBack = 0.0182f,
                    zEdge = 0.0212f,
                    zCrown = 0.0238f,
                    zRidge = 0.0250f,
                    steps = 5
                )
            }
            diamondGem(
                cx = sign * 0.0470f,
                cy = 0.0000f,
                cz = 0.0234f,
                rx = 0.0032f,
                ry = 0.0028f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.50f
            )
        }

        // 21f7-c. Central Multifaceted Solar Jewel Core peaking at EXACT z = +0.0260m!
        boss(V3.ZERO, r = 0.0184f, low = 0.0164f, high = 0.0216f, sides = 12, bevel = 0.26f)
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0176f,
            rDiagonal = 0.0156f,
            rValley = 0.0094f,
            zBase = 0.0182f,
            zGirdle = 0.0208f,
            zCrown1 = 0.0232f,
            zCrown2 = 0.0248f,
            zTable = 0.0256f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f8. Machine Gimmick #17: Cyber-Kruun (P 羽根モノ・サイバークルーン NEO)
    //       Futuristic Cyber-Kruun Reactor Wing Crest: sleek angular cyber-wings
    //       framing a counter-phased hexagonal neon gyro-reactor core with a
    //       3-node Kruun triad!
    //       Exact envelope parity:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildCyberKruunGimmickMesh(engine: Engine): MeshData =
        buildCyberKruunGimmickRaw().upload(engine)

    internal fun buildCyberKruunGimmickRaw(): RawMesh = rawMesh {
        // 21f8-a. Counter-Phased Hexagonal Cyber-Reactor Shroud Rings & Cooling Spokes
        boss(V3.ZERO, r = 0.0214f, low = 0.0142f, high = 0.0196f, sides = 6, bevel = 0.24f)
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0274f,
            rOuter = 0.0324f,
            zLow = 0.0146f,
            zHigh = 0.0222f,
            phaseDeg = 30f
        )
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0194f,
            rOuter = 0.0234f,
            zLow = 0.0156f,
            zHigh = 0.0232f,
            phaseDeg = 0f
        )

        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0196f, s * 0.0196f), 0.0016f, 0.94f),
                    CabCut(V2(c * 0.0312f, s * 0.0312f), 0.0018f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0222f,
                bevel = 0.40f
            )
            boss(
                V3(c * 0.0308f, s * 0.0308f, 0f),
                r = 0.0022f,
                low = 0.0184f,
                high = 0.0236f,
                sides = 6,
                bevel = 0.30f
            )
        }

        // 3-Hole Cyber-Kruun Gyro Triad Orbiting Inside the Hex Reactor + Hex Core Crystal peaking at EXACT z = +0.0260m!
        for (k in 0 until 3) {
            val a = (90.0 + k * 120.0) * PI / 180.0
            val gx = cos(a).toFloat() * 0.0124f
            val gy = sin(a).toFloat() * 0.0124f
            boss(V3(gx, gy, 0f), r = 0.0040f, low = 0.0182f, high = 0.0236f, sides = 12, bevel = 0.28f)
            diamondGem(
                cx = gx,
                cy = gy,
                cz = 0.0232f,
                rx = 0.0020f,
                ry = 0.0020f,
                depthFront = 0.0016f,
                depthBack = 0.0012f,
                uBase = k / 3f
            )
        }
        lathe(
            segments = 6,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0000f, 0.0180f, 0f, -1f),
                CabRing(0.0102f, 0.0180f, 0f, -1f),
                CabRing(0.0108f, 0.0196f, 1f, 0f),
                CabRing(0.0104f, 0.0222f, 0.85f, 0.52f),
                CabRing(0.0070f, 0.0246f, 0.52f, 0.85f),
                CabRing(0.0034f, 0.0256f, 0.20f, 0.98f),
                CabRing(0.0000f, 0.0260f, 0f, 1f)
            )
        )

        // 21f8-b. Symmetric Upper & Lower Angular Cyber-Stabilizer Spires (EXACT y = ±0.0432m!)
        for (ySign in listOf(-1f, 1f)) {
            val finPoly = listOf(
                V2(-0.0096f, ySign * 0.0268f),
                V2(0.0096f, ySign * 0.0268f),
                V2(0.0056f, ySign * 0.0365f),
                V2(0.0000f, ySign * 0.0432f),
                V2(-0.0056f, ySign * 0.0365f)
            )
            extrudeBeveledPoly(finPoly, zBack = 0.0146f, zFront = 0.0226f, bevelXY = 0.0007f, bevelZ = 0.0012f)
            sweep(
                listOf(
                    CabCut(V2(0f, ySign * 0.0250f), 0.0020f, 0.96f),
                    CabCut(V2(0f, ySign * 0.0398f), 0.0012f, 1.00f)
                ),
                low = 0.0192f,
                high = 0.0246f,
                bevel = 0.42f
            )
        }

        // 21f8-c. Sleek Angular Cyber-Wings Framing the Hex Gyro-Reactor (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            // Angular stealth-fighter cyber wing chassis plate
            val cyberMantle = listOf(
                V2(sign * 0.0248f, 0.0205f),
                V2(sign * 0.0495f, 0.0248f),
                V2(sign * 0.0630f, 0.0145f),
                V2(sign * 0.0565f, -0.0110f),
                V2(sign * 0.0430f, -0.0205f),
                V2(sign * 0.0248f, -0.0180f)
            )
            extrudeBeveledPoly(cyberMantle, zBack = 0.0142f, zFront = 0.0216f, bevelXY = 0.0011f, bevelZ = 0.0015f)

            // Crisp angled cyber leading-edge armor spine
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0278f, 0.0202f), 0.0025f, 0.94f),
                    CabCut(V2(sign * 0.0485f, 0.0252f), 0.0028f, 1.00f),
                    CabCut(V2(sign * 0.0655f, 0.0218f), 0.0022f, 0.96f)
                ),
                low = 0.0188f,
                high = 0.0246f,
                bevel = 0.42f
            )

            // 5 Stepped Angular Cyber-Wing Thruster Blades per side
            // Blade 1: Upper forward-swept cyber intake fin
            artDecoFeatherBlade(
                root = V2(sign * 0.0285f, 0.0222f),
                tip = V2(sign * 0.0792f, 0.0362f),
                archSign = sign,
                archAmt = 0.0010f,
                rootHalfW = 0.0034f,
                tipHalfW = 0.0038f,
                zBack = 0.0146f,
                zEdge = 0.0196f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 5
            )
            // Blade 2: HERO Primary Cyber Wingtip Blade reaching EXACT x = ±0.0868m!
            artDecoFeatherBlade(
                root = V2(sign * 0.0308f, 0.0135f),
                tip = V2(sign * 0.0868f, 0.0195f),
                archSign = sign,
                archAmt = 0.0008f,
                rootHalfW = 0.0040f,
                tipHalfW = 0.0046f,
                zBack = 0.0144f,
                zEdge = 0.0198f,
                zCrown = 0.0236f,
                zRidge = 0.0252f,
                steps = 6
            )
            // Blade 3: Mid-deck cyber stator vane
            artDecoFeatherBlade(
                root = V2(sign * 0.0315f, 0.0035f),
                tip = V2(sign * 0.0802f, 0.0045f),
                archSign = sign,
                archAmt = 0.0006f,
                rootHalfW = 0.0036f,
                tipHalfW = 0.0040f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 5
            )
            // Blade 4: Lower-mid cyber thrust vane
            artDecoFeatherBlade(
                root = V2(sign * 0.0305f, -0.0068f),
                tip = V2(sign * 0.0715f, -0.0128f),
                archSign = -sign,
                archAmt = 0.0008f,
                rootHalfW = 0.0033f,
                tipHalfW = 0.0036f,
                zBack = 0.0142f,
                zEdge = 0.0190f,
                zCrown = 0.0224f,
                zRidge = 0.0240f,
                steps = 5
            )
            // Blade 5: Ventral stabilizer winglet
            artDecoFeatherBlade(
                root = V2(sign * 0.0275f, -0.0160f),
                tip = V2(sign * 0.0580f, -0.0290f),
                archSign = -sign,
                archAmt = 0.0009f,
                rootHalfW = 0.0030f,
                tipHalfW = 0.0032f,
                zBack = 0.0142f,
                zEdge = 0.0186f,
                zCrown = 0.0218f,
                zRidge = 0.0232f,
                steps = 5
            )

            // Embedded Micro-Hex Cyber Power Cell + Twin Wing-Root Sensor Jewels
            hexagonalBezelRing(
                cx = sign * 0.0448f,
                cy = 0.0065f,
                rInner = 0.0044f,
                rOuter = 0.0072f,
                zLow = 0.0200f,
                zHigh = 0.0244f,
                phaseDeg = 0f
            )
            diamondGem(
                cx = sign * 0.0448f,
                cy = 0.0065f,
                cz = 0.0234f,
                rx = 0.0028f,
                ry = 0.0028f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.45f
            )
            boss(
                V3(sign * 0.0420f, -0.0095f, 0f),
                r = 0.0034f,
                low = 0.0200f,
                high = 0.0238f,
                sides = 6,
                bevel = 0.28f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 21f9. Machine Gimmick #19: Cosmic Leviathan (VZone Original)
    //       Sculpted celestial astrolabe ring + sweeping twin cosmic sea-serpent
    //       fin-wings + central faceted Omega star crystal!
    //       Exact envelope parity:
    //       x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildCosmicLeviathanGimmickMesh(engine: Engine): MeshData =
        buildCosmicLeviathanGimmickRaw().upload(engine)

    internal fun buildCosmicLeviathanGimmickRaw(): RawMesh = rawMesh {
        // 21f9-a. Celestial Astrolabe Ring & Twin Crossing Elliptical Armillary Arcs
        boss(V3.ZERO, r = 0.0222f, low = 0.0142f, high = 0.0196f, sides = 24, bevel = 0.24f)
        arc(
            center = V2(0f, 0f),
            radius = 0.0324f,
            width = 0.0020f,
            low = 0.0146f,
            high = 0.0226f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        // Twin crossed tilted elliptical orbital astrolabe rings (±26 deg)
        for (tiltDeg in floatArrayOf(-26f, 26f)) {
            val tilt = tiltDeg * PI / 180.0
            val ct = cos(tilt).toFloat()
            val st = sin(tilt).toFloat()
            val segs = 40
            val ellipsePath = List(segs + 1) { i ->
                val step = if (i == segs) 0 else i
                val ang = 2.0 * PI * step / segs
                val ex = cos(ang).toFloat() * 0.0332f
                val ey = sin(ang).toFloat() * 0.0168f
                CabCut(V2(ex * ct - ey * st, ex * st + ey * ct), 0.0014f, 0.96f)
            }
            sweep(ellipsePath, low = 0.0156f, high = 0.0222f, bevel = 0.40f, closed = true)
        }

        // 8 Astrolabe Degree-Tick Bridges & Alternating Celestial Diamond Markers
        for (i in 0 until 8) {
            val a = (i * 45.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0204f, s * 0.0204f), 0.0013f, 0.92f),
                    CabCut(V2(c * 0.0324f, s * 0.0324f), 0.0016f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0220f,
                bevel = 0.40f
            )
            if (i % 2 == 0) {
                diamondGem(
                    cx = c * 0.0324f,
                    cy = s * 0.0324f,
                    cz = 0.0222f,
                    rx = 0.0022f,
                    ry = 0.0022f,
                    depthFront = 0.0018f,
                    depthBack = 0.0013f,
                    uBase = i / 8f
                )
            } else {
                boss(
                    V3(c * 0.0324f, s * 0.0324f, 0f),
                    r = 0.0018f,
                    low = 0.0180f,
                    high = 0.0230f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // Zenith (+Y) & Nadir (-Y) Celestial Meridian Needle Spires peaking at EXACT y = ±0.0432m!
        for (ySign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(0f, ySign * 0.0250f),
                tip = V2(0f, ySign * 0.0432f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0044f,
                zBack = 0.0146f,
                zEdge = 0.0196f,
                zCrown = 0.0232f,
                zRidge = 0.0250f,
                steps = 6
            )
            // Twin crescent astral cheek horns flanking zenith & nadir spires
            for (xSign in listOf(-1f, 1f)) {
                facetedCrystalPlume(
                    root = V2(xSign * 0.0095f, ySign * 0.0290f),
                    tip = V2(xSign * 0.0245f, ySign * 0.0398f),
                    archSign = xSign * ySign,
                    archAmt = 0.0014f,
                    maxHalfW = 0.0024f,
                    zBack = 0.0146f,
                    zEdge = 0.0190f,
                    zCrown = 0.0222f,
                    zRidge = 0.0238f,
                    steps = 5
                )
            }
        }

        // 21f9-b. Sweeping Twin Cosmic Sea-Serpent Fin-Wings (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            // Hydrodynamic armored leviathan shoulder mantle
            val finMantle = listOf(
                V2(sign * 0.0255f, 0.0195f),
                V2(sign * 0.0485f, 0.0240f),
                V2(sign * 0.0600f, 0.0105f),
                V2(sign * 0.0560f, -0.0125f),
                V2(sign * 0.0430f, -0.0215f),
                V2(sign * 0.0255f, -0.0185f)
            )
            extrudeBeveledPoly(finMantle, zBack = 0.0142f, zFront = 0.0216f, bevelXY = 0.0011f, bevelZ = 0.0015f)

            // HERO Sinuous Cosmic Sea-Serpent Dorsal Spine Horn arching to EXACT x = ±0.0868m!
            imperialDragonHorn(
                pts = arrayOf(
                    V2(sign * 0.0250f, 0.0175f),
                    V2(sign * 0.0385f, 0.0245f),
                    V2(sign * 0.0545f, 0.0265f),
                    V2(sign * 0.0705f, 0.0215f),
                    V2(sign * 0.0815f, 0.0155f),
                    V2(sign * 0.0868f, 0.0105f)
                ),
                rootHalfW = 0.0042f,
                zBack = 0.0144f,
                zEdge = 0.0200f,
                zCrown = 0.0238f,
                zRidge = 0.0254f,
                knuckleCount = 3
            )

            // 4 Sweeping Cosmic Sea-Serpent Fin-Wing Plumes fanning beneath the dorsal spine
            facetedCrystalPlume(
                root = V2(sign * 0.0280f, 0.0210f),
                tip = V2(sign * 0.0735f, 0.0365f),
                archSign = sign,
                archAmt = 0.0022f,
                maxHalfW = 0.0033f,
                zBack = 0.0146f,
                zEdge = 0.0192f,
                zCrown = 0.0226f,
                zRidge = 0.0242f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0300f, 0.0055f),
                tip = V2(sign * 0.0835f, -0.0020f),
                archSign = sign,
                archAmt = 0.0024f,
                maxHalfW = 0.0040f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0232f,
                zRidge = 0.0248f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0285f, -0.0085f),
                tip = V2(sign * 0.0730f, -0.0195f),
                archSign = -sign,
                archAmt = 0.0020f,
                maxHalfW = 0.0036f,
                zBack = 0.0144f,
                zEdge = 0.0192f,
                zCrown = 0.0226f,
                zRidge = 0.0242f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0245f, -0.0175f),
                tip = V2(sign * 0.0565f, -0.0325f),
                archSign = -sign,
                archAmt = 0.0016f,
                maxHalfW = 0.0030f,
                zBack = 0.0142f,
                zEdge = 0.0186f,
                zCrown = 0.0218f,
                zRidge = 0.0234f,
                steps = 5
            )

            // Twin Celestial Fin-Shoulder Star Jewels
            diamondGem(
                cx = sign * 0.0465f,
                cy = 0.0040f,
                cz = 0.0232f,
                rx = 0.0032f,
                ry = 0.0028f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.35f
            )
            diamondGem(
                cx = sign * 0.0425f,
                cy = -0.0105f,
                cz = 0.0226f,
                rx = 0.0024f,
                ry = 0.0022f,
                depthFront = 0.0018f,
                depthBack = 0.0012f,
                uBase = 0.65f
            )
        }

        // 21f9-c. Central Sculpted Omega Collar & Faceted Omega Star Crystal peaking at EXACT z = +0.0260m!
        arc(
            center = V2(0f, 0f),
            radius = 0.0184f,
            width = 0.0017f,
            low = 0.0168f,
            high = 0.0238f,
            fromDeg = -50f,
            toDeg = 230f,
            segments = 32
        )
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0110f, -0.0142f), 0.0018f, 0.96f),
                    CabCut(V2(sign * 0.0212f, -0.0142f), 0.0018f, 1.00f)
                ),
                low = 0.0168f,
                high = 0.0238f,
                bevel = 0.42f
            )
        }
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0162f,
            rDiagonal = 0.0128f,
            rValley = 0.0076f,
            zBase = 0.0180f,
            zGirdle = 0.0208f,
            zCrown1 = 0.0232f,
            zCrown2 = 0.0248f,
            zTable = 0.0256f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f10. Machine Gimmick #20: Midnight Casino (VZone Original)
    //        Sculpted luxury 24K roulette crown ring with 12 radial frets +
    //        Art-Deco VIP chandelier wings + royal faceted diamond/spade emblem
    //        centerpiece!
    //        Exact envelope parity:
    //        x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildMidnightCasinoGimmickMesh(engine: Engine): MeshData =
        buildMidnightCasinoGimmickRaw().upload(engine)

    internal fun buildMidnightCasinoGimmickRaw(): RawMesh = rawMesh {
        // 21f10-a. Luxury 24K Roulette Wheel Crown Ring with 12 Radial Frets
        boss(V3.ZERO, r = 0.0234f, low = 0.0142f, high = 0.0192f, sides = 24, bevel = 0.24f)
        // Outer roulette ball-track rim & inner pocket bezel collar
        arc(
            center = V2(0f, 0f),
            radius = 0.0338f,
            width = 0.0022f,
            low = 0.0144f,
            high = 0.0230f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0242f,
            width = 0.0016f,
            low = 0.0154f,
            high = 0.0226f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // 12 Crisp Radial Roulette Pocket Frets + Alternating Canoe Ball Deflectors & Turret Rivets
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            sweep(
                listOf(
                    CabCut(V2(c * 0.0236f, s * 0.0236f), 0.0014f, 0.94f),
                    CabCut(V2(c * 0.0340f, s * 0.0340f), 0.0017f, 1.00f)
                ),
                low = 0.0156f,
                high = 0.0228f,
                bevel = 0.42f
            )
            if (i % 2 == 0) {
                diamondGem(
                    cx = c * 0.0338f,
                    cy = s * 0.0338f,
                    cz = 0.0224f,
                    rx = 0.0022f,
                    ry = 0.0022f,
                    depthFront = 0.0019f,
                    depthBack = 0.0013f,
                    uBase = i / 12f
                )
            } else {
                boss(
                    V3(c * 0.0338f, s * 0.0338f, 0f),
                    r = 0.0018f,
                    low = 0.0184f,
                    high = 0.0234f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // Top 3-Prong Royal Crown Finial peaking at EXACT y = +0.0432m
        facetedCrystalPlume(
            root = V2(0f, 0.0295f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0044f,
            zBack = 0.0148f,
            zEdge = 0.0198f,
            zCrown = 0.0234f,
            zRidge = 0.0250f,
            steps = 5
        )
        for (xSign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(xSign * 0.0095f, 0.0298f),
                tip = V2(xSign * 0.0188f, 0.0405f),
                archSign = xSign,
                archAmt = 0.0008f,
                maxHalfW = 0.0028f,
                zBack = 0.0148f,
                zEdge = 0.0192f,
                zCrown = 0.0224f,
                zRidge = 0.0240f,
                steps = 5
            )
        }
        // Bottom Inverted Royal Diamond-Drop Finial peaking at EXACT y = -0.0432m
        facetedCrystalPlume(
            root = V2(0f, -0.0295f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0042f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0232f,
            zRidge = 0.0248f,
            steps = 5
        )

        // 21f10-b. Flanking Luxury Art-Deco VIP Casino Plaque Wings (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            val vipPlaque = listOf(
                V2(sign * 0.0280f, 0.0210f),
                V2(sign * 0.0520f, 0.0245f),
                V2(sign * 0.0640f, 0.0120f),
                V2(sign * 0.0640f, -0.0120f),
                V2(sign * 0.0520f, -0.0245f),
                V2(sign * 0.0280f, -0.0210f)
            )
            extrudeBeveledPoly(vipPlaque, zBack = 0.0142f, zFront = 0.0214f, bevelXY = 0.0012f, bevelZ = 0.0015f)

            // 3 Tiered Art-Deco Grand-Chandelier VIP Fan Wings per side
            artDecoFeatherBlade(
                root = V2(sign * 0.0305f, 0.0165f),
                tip = V2(sign * 0.0785f, 0.0315f),
                archSign = sign,
                archAmt = 0.0012f,
                rootHalfW = 0.0038f,
                tipHalfW = 0.0044f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 5
            )
            // HERO Equatorial VIP Wing Spear reaching EXACT x = ±0.0868m!
            artDecoFeatherBlade(
                root = V2(sign * 0.0325f, 0.0000f),
                tip = V2(sign * 0.0868f, 0.0000f),
                archSign = 1f,
                archAmt = 0f,
                rootHalfW = 0.0044f,
                tipHalfW = 0.0050f,
                zBack = 0.0144f,
                zEdge = 0.0200f,
                zCrown = 0.0236f,
                zRidge = 0.0252f,
                steps = 6
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0305f, -0.0165f),
                tip = V2(sign * 0.0785f, -0.0315f),
                archSign = -sign,
                archAmt = 0.0012f,
                rootHalfW = 0.0038f,
                tipHalfW = 0.0044f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 5
            )

            // Raised Art-Deco Roulette Chevron Trim & Inlaid Suit Diamond Gem on Each Wing Shoulder
            diamondGem(
                cx = sign * 0.0490f,
                cy = 0.0000f,
                cz = 0.0234f,
                rx = 0.0034f,
                ry = 0.0044f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.50f
            )
            for (ySign in listOf(-1f, 1f)) {
                boss(
                    V3(sign * 0.0465f, ySign * 0.0128f, 0f),
                    r = 0.0026f,
                    low = 0.0198f,
                    high = 0.0236f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // 21f10-c. Royal Sculpted Spade Backing Emblem + Faceted Ruby-Diamond Centerpiece (EXACT z = +0.0260m!)
        val royalSpade = listOf(
            V2(-0.0052f, -0.0175f),
            V2(0.0052f, -0.0175f),
            V2(0.0024f, -0.0100f),
            V2(0.0048f, -0.0114f),
            V2(0.0102f, -0.0116f),
            V2(0.0148f, -0.0068f),
            V2(0.0142f, -0.0002f),
            V2(0.0092f, 0.0082f),
            V2(0.0044f, 0.0142f),
            V2(0.0000f, 0.0205f),
            V2(-0.0044f, 0.0142f),
            V2(-0.0092f, 0.0082f),
            V2(-0.0142f, -0.0002f),
            V2(-0.0148f, -0.0068f),
            V2(-0.0102f, -0.0116f),
            V2(-0.0048f, -0.0114f),
            V2(-0.0024f, -0.0100f)
        )
        extrudeBeveledPoly(royalSpade, zBack = 0.0176f, zFront = 0.0234f, bevelXY = 0.0006f, bevelZ = 0.0010f)

        royalDiamondFacet(
            cx = 0f,
            cy = 0.0010f,
            rx = 0.0108f,
            ry = 0.0142f,
            zBase = 0.0202f,
            zGirdle = 0.0226f,
            zStep1 = 0.0246f,
            zTable = 0.0256f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f11. Machine Gimmick #21: Chronos Overdrive (VZone Original)
    //        Sculpted interlocking astronomical clockwork chrono-ring with
    //        12 peripheral hour teeth, twin crossed celestial clock hands,
    //        meshed flanking pinion wings, and a faceted central emerald core boss!
    //        Exact envelope parity:
    //        x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildChronosOverdriveGimmickMesh(engine: Engine): MeshData =
        buildChronosOverdriveGimmickRaw().upload(engine)

    internal fun buildChronosOverdriveGimmickRaw(): RawMesh = rawMesh {
        // 21f11-a. Interlocking Astronomical Clockwork Chrono-Ring & Inner Escapement Chapter Ring
        boss(V3.ZERO, r = 0.0226f, low = 0.0142f, high = 0.0192f, sides = 24, bevel = 0.24f)
        arc(
            center = V2(0f, 0f),
            radius = 0.0332f,
            width = 0.0022f,
            low = 0.0144f,
            high = 0.0228f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 48
        )
        arc(
            center = V2(0f, 0f),
            radius = 0.0242f,
            width = 0.0016f,
            low = 0.0152f,
            high = 0.0222f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // 12 Peripheral Machined Hour Gear Teeth + Radial Horological Spokes (every 30 deg)
        for (i in 0 until 12) {
            val a = (i * 30.0) * PI / 180.0
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            val isCardinal = i % 3 == 0
            // Radial spoke bridging inner escapement ring & outer chrono-ring
            sweep(
                listOf(
                    CabCut(V2(c * 0.0236f, s * 0.0236f), if (isCardinal) 0.0017f else 0.0013f, 0.94f),
                    CabCut(V2(c * 0.0334f, s * 0.0334f), if (isCardinal) 0.0020f else 0.0015f, 1.00f)
                ),
                low = 0.0154f,
                high = 0.0224f,
                bevel = 0.42f
            )
            // Sculpted peripheral hour gear tooth projecting radially to r = 0.0398 m
            sweep(
                listOf(
                    CabCut(V2(c * 0.0332f, s * 0.0332f), if (isCardinal) 0.0026f else 0.0021f, 1.00f),
                    CabCut(V2(c * 0.0372f, s * 0.0372f), if (isCardinal) 0.0022f else 0.0017f, 0.96f),
                    CabCut(V2(c * 0.0398f, s * 0.0398f), if (isCardinal) 0.0015f else 0.0012f, 0.86f)
                ),
                low = 0.0148f,
                high = if (isCardinal) 0.0232f else 0.0222f,
                bevel = 0.38f
            )
            if (isCardinal) {
                diamondGem(
                    cx = c * 0.0332f,
                    cy = s * 0.0332f,
                    cz = 0.0224f,
                    rx = 0.0023f,
                    ry = 0.0023f,
                    depthFront = 0.0019f,
                    depthBack = 0.0013f,
                    uBase = i / 12f
                )
            } else {
                boss(
                    V3(c * 0.0332f, s * 0.0332f, 0f),
                    r = 0.0017f,
                    low = 0.0184f,
                    high = 0.0232f,
                    sides = 8,
                    bevel = 0.30f
                )
            }
        }

        // Zenith (12 o'clock) & Nadir (6 o'clock) Meridian Crown Needles peaking at EXACT y = ±0.0432m!
        for (ySign in listOf(-1f, 1f)) {
            facetedCrystalPlume(
                root = V2(0f, ySign * 0.0290f),
                tip = V2(0f, ySign * 0.0432f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0040f,
                zBack = 0.0148f,
                zEdge = 0.0196f,
                zCrown = 0.0232f,
                zRidge = 0.0248f,
                steps = 5
            )
        }

        // 21f11-b. Flanking Interlocking Clockwork Pinion Wings (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            val bridgePlate = listOf(
                V2(sign * 0.0285f, 0.0205f),
                V2(sign * 0.0525f, 0.0235f),
                V2(sign * 0.0635f, 0.0110f),
                V2(sign * 0.0635f, -0.0110f),
                V2(sign * 0.0525f, -0.0235f),
                V2(sign * 0.0285f, -0.0205f)
            )
            extrudeBeveledPoly(bridgePlate, zBack = 0.0142f, zFront = 0.0212f, bevelXY = 0.0012f, bevelZ = 0.0015f)

            // Meshed secondary horological pinion ring centered on each wing shoulder
            val pinionCx = sign * 0.0495f
            arc(
                center = V2(pinionCx, 0f),
                radius = 0.0162f,
                width = 0.0016f,
                low = 0.0154f,
                high = 0.0228f,
                fromDeg = 0f,
                toDeg = 360f,
                segments = 28
            )
            for (k in 0 until 6) {
                val a = (k * 60.0) * PI / 180.0
                val cx = cos(a).toFloat()
                val sy = sin(a).toFloat()
                sweep(
                    listOf(
                        CabCut(V2(pinionCx + cx * 0.0055f, sy * 0.0055f), 0.0012f, 0.94f),
                        CabCut(V2(pinionCx + cx * 0.0162f, sy * 0.0162f), 0.0014f, 1.00f)
                    ),
                    low = 0.0162f,
                    high = 0.0224f,
                    bevel = 0.40f
                )
            }
            diamondGem(
                cx = pinionCx,
                cy = 0f,
                cz = 0.0234f,
                rx = 0.0034f,
                ry = 0.0034f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.45f
            )

            // 3 Swept Chrono-Escapement Wing Blades per side (Equatorial balance spear reaches EXACT ±0.0868m!)
            facetedCrystalPlume(
                root = V2(sign * 0.0305f, 0.0165f),
                tip = V2(sign * 0.0780f, 0.0315f),
                archSign = sign,
                archAmt = 0.0016f,
                maxHalfW = 0.0038f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0330f, 0.0000f),
                tip = V2(sign * 0.0868f, 0.0000f),
                archSign = 1f,
                archAmt = 0f,
                maxHalfW = 0.0044f,
                zBack = 0.0144f,
                zEdge = 0.0200f,
                zCrown = 0.0236f,
                zRidge = 0.0252f,
                steps = 6
            )
            facetedCrystalPlume(
                root = V2(sign * 0.0305f, -0.0165f),
                tip = V2(sign * 0.0780f, -0.0315f),
                archSign = -sign,
                archAmt = 0.0016f,
                maxHalfW = 0.0038f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 6
            )
        }

        // 21f11-c. Twin Crossed Celestial Clock Hands (Hour Hand 10 o'clock + Minute Hand 2 o'clock)
        facetedCrystalPlume(
            root = V2(0.0095f, -0.0078f),
            tip = V2(-0.0268f, 0.0220f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0034f,
            zBack = 0.0176f,
            zEdge = 0.0212f,
            zCrown = 0.0236f,
            zRidge = 0.0248f,
            steps = 6
        )
        facetedCrystalPlume(
            root = V2(-0.0102f, -0.0072f),
            tip = V2(0.0318f, 0.0226f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0030f,
            zBack = 0.0182f,
            zEdge = 0.0216f,
            zCrown = 0.0240f,
            zRidge = 0.0252f,
            steps = 6
        )

        // 21f11-d. Faceted Central Emerald Core Boss peaking at EXACT z = +0.0260m!
        starSapphireBoss(
            cx = 0f,
            cy = 0f,
            rCardinal = 0.0160f,
            rDiagonal = 0.0126f,
            rValley = 0.0075f,
            zBase = 0.0182f,
            zGirdle = 0.0210f,
            zCrown1 = 0.0234f,
            zCrown2 = 0.0248f,
            zTable = 0.0256f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21f12. Machine Gimmick #22: Gold Tower Destiny (VZone Original)
    //        Majestic 3-tier stepped 24K golden destiny pyramid crown flanked by
    //        twin soaring sanctuary wings and a faceted central V-medallion keystone!
    //        Exact envelope parity:
    //        x in [-0.0868, +0.0868], y in [-0.0432, +0.0432], z in [0.0142, 0.0260]
    // -------------------------------------------------------------------------

    fun buildGoldTowerDestinyGimmickMesh(engine: Engine): MeshData =
        buildGoldTowerDestinyGimmickRaw().upload(engine)

    internal fun buildGoldTowerDestinyGimmickRaw(): RawMesh = rawMesh {
        // 21f12-a. Majestic 3-Tier Stepped 24K Golden Destiny Pyramid Crown
        val tier1Base = listOf(
            V2(-0.0420f, -0.0285f),
            V2(0.0420f, -0.0285f),
            V2(0.0390f, 0.0055f),
            V2(0.0265f, 0.0125f),
            V2(-0.0265f, 0.0125f),
            V2(-0.0390f, 0.0055f)
        )
        extrudeBeveledPoly(tier1Base, zBack = 0.0142f, zFront = 0.0204f, bevelXY = 0.0013f, bevelZ = 0.0015f)

        val tier2Mid = listOf(
            V2(-0.0310f, -0.0195f),
            V2(0.0310f, -0.0195f),
            V2(0.0278f, 0.0170f),
            V2(0.0175f, 0.0235f),
            V2(-0.0175f, 0.0235f),
            V2(-0.0278f, 0.0170f)
        )
        extrudeBeveledPoly(tier2Mid, zBack = 0.0158f, zFront = 0.0222f, bevelXY = 0.0012f, bevelZ = 0.0014f)

        val tier3Crown = listOf(
            V2(-0.0195f, -0.0095f),
            V2(0.0195f, -0.0095f),
            V2(0.0160f, 0.0285f),
            V2(0.0000f, 0.0345f),
            V2(-0.0160f, 0.0285f)
        )
        extrudeBeveledPoly(tier3Crown, zBack = 0.0174f, zFront = 0.0238f, bevelXY = 0.0010f, bevelZ = 0.0012f)

        // Radiant Sanctuary Arch Crown Halo framing the stepped pyramid summit
        arc(
            center = V2(0f, 0f),
            radius = 0.0262f,
            width = 0.0017f,
            low = 0.0164f,
            high = 0.0234f,
            fromDeg = -25f,
            toDeg = 205f,
            segments = 32
        )

        // Apex Pyramid Obelisk Pinnacle (+Y) & Inverted Sanctuary Keystone Pendant (-Y) peaking at EXACT y = ±0.0432m!
        facetedCrystalPlume(
            root = V2(0f, 0.0255f),
            tip = V2(0f, 0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0046f,
            zBack = 0.0148f,
            zEdge = 0.0198f,
            zCrown = 0.0234f,
            zRidge = 0.0252f,
            steps = 6
        )
        facetedCrystalPlume(
            root = V2(0f, -0.0245f),
            tip = V2(0f, -0.0432f),
            archSign = 1f,
            archAmt = 0f,
            maxHalfW = 0.0044f,
            zBack = 0.0148f,
            zEdge = 0.0196f,
            zCrown = 0.0232f,
            zRidge = 0.0248f,
            steps = 6
        )

        // 21f12-b. Twin Soaring Sanctuary Wings (EXACT x in [-0.0868, +0.0868]!)
        for (sign in listOf(-1f, 1f)) {
            // Flanking stepped temple tower obelisk pinnacles on Tier 2/3 shoulders
            facetedCrystalPlume(
                root = V2(sign * 0.0140f, 0.0215f),
                tip = V2(sign * 0.0235f, 0.0398f),
                archSign = sign,
                archAmt = 0.0008f,
                maxHalfW = 0.0028f,
                zBack = 0.0156f,
                zEdge = 0.0198f,
                zCrown = 0.0228f,
                zRidge = 0.0242f,
                steps = 5
            )

            // Armored sanctuary wing buttress mantle
            val wingMantle = listOf(
                V2(sign * 0.0320f, 0.0200f),
                V2(sign * 0.0535f, 0.0235f),
                V2(sign * 0.0630f, 0.0100f),
                V2(sign * 0.0620f, -0.0120f),
                V2(sign * 0.0495f, -0.0225f),
                V2(sign * 0.0320f, -0.0200f)
            )
            extrudeBeveledPoly(wingMantle, zBack = 0.0142f, zFront = 0.0214f, bevelXY = 0.0012f, bevelZ = 0.0015f)

            // 4 Soaring Tiered Sanctuary Wing Pinions per side (Hero spear reaches EXACT x = ±0.0868m!)
            artDecoFeatherBlade(
                root = V2(sign * 0.0295f, 0.0175f),
                tip = V2(sign * 0.0755f, 0.0355f),
                archSign = sign,
                archAmt = 0.0016f,
                rootHalfW = 0.0036f,
                tipHalfW = 0.0042f,
                zBack = 0.0144f,
                zEdge = 0.0194f,
                zCrown = 0.0228f,
                zRidge = 0.0244f,
                steps = 5
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0325f, 0.0045f),
                tip = V2(sign * 0.0868f, 0.0090f),
                archSign = sign,
                archAmt = 0.0014f,
                rootHalfW = 0.0044f,
                tipHalfW = 0.0050f,
                zBack = 0.0144f,
                zEdge = 0.0200f,
                zCrown = 0.0236f,
                zRidge = 0.0252f,
                steps = 6
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0315f, -0.0080f),
                tip = V2(sign * 0.0805f, -0.0115f),
                archSign = -sign,
                archAmt = 0.0012f,
                rootHalfW = 0.0040f,
                tipHalfW = 0.0044f,
                zBack = 0.0144f,
                zEdge = 0.0196f,
                zCrown = 0.0230f,
                zRidge = 0.0246f,
                steps = 6
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0285f, -0.0175f),
                tip = V2(sign * 0.0645f, -0.0295f),
                archSign = -sign,
                archAmt = 0.0012f,
                rootHalfW = 0.0034f,
                tipHalfW = 0.0038f,
                zBack = 0.0144f,
                zEdge = 0.0192f,
                zCrown = 0.0224f,
                zRidge = 0.0240f,
                steps = 5
            )

            // Twin Sanctuary Wing Shoulder Ruby-Diamond Seals
            diamondGem(
                cx = sign * 0.0495f,
                cy = 0.0035f,
                cz = 0.0234f,
                rx = 0.0034f,
                ry = 0.0042f,
                depthFront = 0.0020f,
                depthBack = 0.0014f,
                uBase = 0.40f
            )
            boss(
                V3(sign * 0.0455f, -0.0120f, 0f),
                r = 0.0026f,
                low = 0.0198f,
                high = 0.0236f,
                sides = 8,
                bevel = 0.30f
            )
        }

        // 21f12-c. Bold Sculpted Golden V-Chevron Frame & Faceted Central V-Medallion Keystone (EXACT z = +0.0260m!)
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0210f, 0.0145f), 0.0030f, 0.94f),
                    CabCut(V2(sign * 0.0108f, -0.0040f), 0.0036f, 1.00f),
                    CabCut(V2(0.0000f, -0.0220f), 0.0034f, 0.96f)
                ),
                low = 0.0176f,
                high = 0.0248f,
                bevel = 0.42f
            )
        }

        royalDiamondFacet(
            cx = 0f,
            cy = 0.0015f,
            rx = 0.0112f,
            ry = 0.0148f,
            zBase = 0.0198f,
            zGirdle = 0.0224f,
            zStep1 = 0.0244f,
            zTable = 0.0256f,
            zPeak = 0.0260f
        )
    }

    // -------------------------------------------------------------------------
    // 21g. Multi-Material Articulated Kinetic Crystal Wing / Lightning-Feather Half
    //      Anchored cleanly at pivot (0, 0, 0), extending outward to +X when isRight = true:
    //      x in [0.008, 0.084], y in [-0.022, +0.028], z in [0.0175, 0.0268]
    //      (mirrored cleanly to -X when isRight = false).
    //      Rendered in dedicated glowing gemstone PBR (`gimmickCrystalGem`) with kinetic Z-rotation!
    // -------------------------------------------------------------------------

    fun buildArticulatedGimmickCrystalMesh(engine: Engine, isRight: Boolean): MeshData =
        buildArticulatedGimmickCrystalRaw(isRight).upload(engine)

    internal fun buildArticulatedGimmickCrystalRaw(isRight: Boolean): RawMesh = rawMesh {
        val sign = if (isRight) 1f else -1f

        // 1. Jewel-cut faceted crystal hinge mantle anchored squarely at |x| = 0.0080m
        val rootMantle = listOf(
            V2(sign * 0.0080f, -0.0088f),
            V2(sign * 0.0195f, -0.0112f),
            V2(sign * 0.0285f, -0.0055f),
            V2(sign * 0.0305f, 0.0030f),
            V2(sign * 0.0235f, 0.0118f),
            V2(sign * 0.0115f, 0.0108f),
            V2(sign * 0.0080f, 0.0068f)
        )
        extrudeBeveledPoly(rootMantle, zBack = 0.0175f, zFront = 0.0244f, bevelXY = 0.0018f, bevelZ = 0.0020f)

        // Sparkling shoulder prism diamond crowning the root mantle (peaking at z = 0.0268m!)
        diamondGem(
            cx = sign * 0.0178f,
            cy = 0.0010f,
            cz = 0.0236f,
            rx = 0.0064f,
            ry = 0.0074f,
            depthFront = 0.0032f,
            depthBack = 0.0026f,
            uBase = 0.25f
        )

        // 2. Three Layered Swept Faceted Crystal Plumes with crisp 8-facet diamond beveled ridges!
        // Plume 1 (Upper Sweeping Lightning-Crystal Plume, strictly y <= +0.0280m)
        facetedCrystalPlume(
            root = V2(sign * 0.0135f, 0.0062f),
            tip = V2(sign * 0.0755f, 0.0258f),
            archSign = sign,
            archAmt = 0.0020f,
            maxHalfW = 0.0054f,
            zBack = 0.0178f,
            zEdge = 0.0214f,
            zCrown = 0.0246f,
            zRidge = 0.0264f,
            steps = 12
        )

        // Plume 2 (Hero Primary Crystal Wing Spear — full span to exact |x| = 0.0840m & z = 0.0268m!)
        facetedCrystalPlume(
            root = V2(sign * 0.0115f, 0.0005f),
            tip = V2(sign * 0.0840f, 0.0062f),
            archSign = sign,
            archAmt = 0.0028f,
            maxHalfW = 0.0066f,
            zBack = 0.0176f,
            zEdge = 0.0218f,
            zCrown = 0.0250f,
            zRidge = 0.0268f,
            steps = 14
        )

        // Plume 3 (Lower Swept Razor Crystal Feather Plume, strictly y >= -0.0220m)
        facetedCrystalPlume(
            root = V2(sign * 0.0135f, -0.0052f),
            tip = V2(sign * 0.0685f, -0.0196f),
            archSign = -sign,
            archAmt = 0.0016f,
            maxHalfW = 0.0050f,
            zBack = 0.0175f,
            zEdge = 0.0210f,
            zCrown = 0.0240f,
            zRidge = 0.0258f,
            steps = 12
        )

        // 3. Twin Secondary Faceted Diamond Crest Shards nesting cleanly along the upper & lower wing ridges
        facetedCrystalPlume(
            root = V2(sign * 0.0210f, 0.0058f),
            tip = V2(sign * 0.0560f, 0.0178f),
            archSign = sign,
            archAmt = 0.0014f,
            maxHalfW = 0.0032f,
            zBack = 0.0212f,
            zEdge = 0.0234f,
            zCrown = 0.0252f,
            zRidge = 0.0266f,
            steps = 8
        )
        facetedCrystalPlume(
            root = V2(sign * 0.0215f, -0.0042f),
            tip = V2(sign * 0.0535f, -0.0112f),
            archSign = -sign,
            archAmt = 0.0012f,
            maxHalfW = 0.0030f,
            zBack = 0.0208f,
            zEdge = 0.0230f,
            zCrown = 0.0246f,
            zRidge = 0.0260f,
            steps = 8
        )
    }

    // -------------------------------------------------------------------------
    // 21h. Multi-Material Articulated Sengoku Mirror-Steel Katana Blade Half
    //      Curved Shinogi-Zukuri (鎬造り) katana anchored at hilt pivot (0, 0, 0),
    //      extending outward to +X when isRight = true:
    //      x in [0.006, 0.092], y in [-0.010, +0.018], z in [0.0205, 0.0265]
    //      (mirrored cleanly to -X when isRight = false), with raised shinogi ridge,
    //      sharp yokote/kissaki tip, and stepped habaki collar!
    // -------------------------------------------------------------------------

    fun buildSengokuArticulatedBladeMesh(engine: Engine, isRight: Boolean): MeshData =
        buildSengokuArticulatedBladeRaw(isRight).upload(engine)

    internal fun buildSengokuArticulatedBladeRaw(isRight: Boolean): RawMesh = rawMesh {
        val sign = if (isRight) 1f else -1f

        // 1. Machined Seppa / Hilt Collar Flange seated squarely at |x| = 0.0060m
        beveledBox(
            x0 = sign * 0.0060f,
            x1 = sign * 0.0092f,
            y0 = -0.0096f,
            y1 = 0.0084f,
            z0 = 0.0205f,
            z1 = 0.0265f,
            bevel = 0.0012f
        )

        // 2. Tapered Faceted Habaki (鎺) Blade Collar cradling the blade root (|x| in [0.0084, 0.0178])
        val habakiSections = listOf(
            CabXSection(0.0084f, -0.0084f, 0.0072f, 0.0206f, 0.0264f, 0.0014f),
            CabXSection(0.0128f, -0.0080f, 0.0068f, 0.0207f, 0.0263f, 0.0014f),
            CabXSection(0.0178f, -0.0072f, 0.0062f, 0.0210f, 0.0258f, 0.0012f)
        )
        if (isRight) {
            loftX(habakiSections)
        } else {
            loftX(habakiSections.asReversed().map { s -> s.copy(x = -s.x) })
        }
        // Decorative stepped habaki locking rib ring
        beveledBox(
            x0 = sign * 0.0102f,
            x1 = sign * 0.0116f,
            y0 = -0.0086f,
            y1 = 0.0076f,
            z0 = 0.0206f,
            z1 = 0.0264f,
            bevel = 0.0005f
        )

        // 3. Curved Shinogi-Zukuri (鎬造り) Mirror-Steel Katana Blade with Sori, Yokote & Razor Kissaki Tip
        val xStart = 0.0155f
        val xEnd = 0.0920f
        val stations = 24
        val curvePts = Array(stations + 1) { i ->
            val t = i.toFloat() / stations
            val ax = xStart + (xEnd - xStart) * t
            val y = -0.0014f + 0.0174f * t.pow(1.82f)
            V2(sign * ax, y)
        }

        val bladeRings = Array(stations) { i ->
            val t = i.toFloat() / stations
            val c = curvePts[i]
            val fwd = (curvePts[min(stations, i + 1)] - curvePts[max(0, i - 1)]).unit()
            val left = fwd.left() // fwd x left = +Z strictly regardless of sign!

            // Authentic Japanese katana taper + crisp yokote/fukura sweep into kissaki after t = 0.833 (station 20)
            val wMuneEnv: Float
            val wHaEnv: Float
            if (t <= 0.835f) {
                val u = t / 0.835f
                wMuneEnv = 1.00f - 0.18f * u
                wHaEnv = 1.00f - 0.22f * u
            } else {
                val kt = (t - 0.835f) / 0.165f
                wMuneEnv = 0.82f * (1f - 0.56f * kt * kt)
                wHaEnv = 0.78f * (1f - 0.74f * kt * kt)
            }
            val wMune = 0.0046f * wMuneEnv
            val wHa = 0.0056f * wHaEnv

            val thickEnv = 1.0f - 0.24f * t * t
            val zBack = 0.0208f + 0.0005f * t * t
            val zMune = 0.0208f + (0.0235f - 0.0208f) * thickEnv
            val zShinogi = 0.0208f + (0.0263f - 0.0208f) * thickEnv
            val zHa = 0.0208f + (0.0226f - 0.0208f) * thickEnv

            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)

            // Strictly convex & strictly CCW in (left, +Z) for both +X (right) and -X (left) blades!
            if (sign > 0f) {
                arrayOf(
                    p(-wHa * 0.34f, zBack),
                    p(wMune * 0.74f, zBack),
                    p(wMune, zMune),
                    p(wMune * 0.36f, zShinogi),
                    p(-wHa * 0.14f, zShinogi - 0.00035f),
                    p(-wHa, zHa)
                )
            } else {
                arrayOf(
                    p(-wMune * 0.74f, zBack),
                    p(wHa * 0.34f, zBack),
                    p(wHa, zHa),
                    p(wHa * 0.14f, zShinogi - 0.00035f),
                    p(-wMune * 0.36f, zShinogi),
                    p(-wMune, zMune)
                )
            }
        }

        // Sharp faceted shinogi-zukuri mirror-steel bevel bands
        // Mirror quad diagonal when sign < 0 so curved sori faces are bit-exact left/right mirror images!
        for (i in 0 until stations - 1) {
            val rA = bladeRings[i]
            val rB = bladeRings[i + 1]
            val u0 = i.toFloat() / stations
            val u1 = (i + 1).toFloat() / stations
            for (j in 0 until 6) {
                val k = (j + 1) % 6
                if (sign > 0f) {
                    facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 6f, u1, (j + 1) / 6f)
                } else {
                    facetQuad(rA[k], rB[k], rB[j], rA[j], u0, (j + 1) / 6f, u1, j / 6f)
                }
            }
        }

        // Closed root seal anchored cleanly inside the habaki collar (-fwd outward)
        val rootCenter = V3(curvePts[0].x, curvePts[0].y, 0.0234f)
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(bladeRings[0][k], bladeRings[0][j], rootCenter, 0f, 0.5f)
        }

        // Razor Kissaki (切先) curved katana point converging cleanly to exact |x| = 0.0920m, y = +0.0176m!
        val kissakiTip = V3(sign * xEnd, 0.0176f, 0.0231f)
        val lastRing = bladeRings.last()
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(lastRing[j], lastRing[k], kissakiTip, 1f, 0.5f)
        }
    }

    // -------------------------------------------------------------------------
    // 22. Vintage Hanemono Articulated Brass Mechanical Wing Paddle (羽根モノ 機械羽根)
    //     Local pivot at (0, 0, 0) — mounted at (±0.068f, 0.372f, 0f), rotated around Z by ±wingOpenAngle
    //     Length ~0.038 m extending inward/upward from pivot, z in [+0.002, +0.017]
    // -------------------------------------------------------------------------

    fun buildHanemonoMechanicalWingMesh(engine: Engine, isRight: Boolean): MeshData =
        buildHanemonoMechanicalWingRaw(isRight).upload(engine)

    internal fun buildHanemonoMechanicalWingRaw(isRight: Boolean): RawMesh = rawMesh {
        // Left wing (isRight = false) mounts at (-0.068, 0.372) and extends inward (+X) & upward (+Y);
        // Right wing (isRight = true) mounts at (+0.068, 0.372) and extends inward (-X) & upward (+Y).
        val inward = if (isRight) -1f else 1f
        // Unit spine vector pointing inward/upward: length ~0.038 m -> tip at (inward * 0.0220, +0.0310)
        val spine = V2(inward * 0.5787f, 0.8155f)
        // Perpendicular pointing toward the inner/lower ball-scooping trough edge (facing the funnel mouth)
        val scoopDir = V2(inward * 0.8155f, -0.5787f)

        fun pt(along: Float, acrossScoop: Float): V2 =
            V2(
                spine.x * along + scoopDir.x * acrossScoop,
                spine.y * along + scoopDir.y * acrossScoop
            )

        // 22a. Turned Mechanical Brass Hinge Collar Barrel centered cleanly at local pivot (0, 0, 0)
        //      Spans z in [0.0020, 0.0168] with stepped flanges, central bushing groove & hex axle cap!
        lathe(
            segments = 32,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0000f, 0.0020f, 0f, -1f),
                CabRing(0.0056f, 0.0020f, 0f, -1f),
                CabRing(0.0063f, 0.0027f, 0.72f, -0.69f),
                CabRing(0.0064f, 0.0046f, 1f, 0f),
                CabRing(0.0054f, 0.0054f, 0.85f, 0.53f),
                CabRing(0.0054f, 0.0128f, 1f, 0f),
                CabRing(0.0064f, 0.0136f, 0.85f, -0.53f),
                CabRing(0.0064f, 0.0156f, 1f, 0f),
                CabRing(0.0058f, 0.0164f, 0.68f, 0.73f),
                CabRing(0.0045f, 0.0166f, 0f, 1f),
                CabRing(0.0000f, 0.0166f, 0f, 1f)
            )
        )
        // Proud machined hexagonal hinge axle bolt nut peaking cleanly at z = 0.0170
        boss(V3.ZERO, r = 0.0033f, low = 0.0148f, high = 0.0170f, sides = 6, bevel = 0.28f)

        // 22b. Primary Articulated Brass Wing Paddle Body (length ~0.038 m, concave inner scoop edge,
        //      sweeping tapered outer Art-Deco silhouette; extrudeBeveledPoly guarantees CCW winding!)
        val paddlePoly = listOf(
            pt(0.0018f, -0.0048f),
            pt(0.0040f, 0.0046f),
            pt(0.0140f, 0.0036f),
            pt(0.0255f, 0.0038f),
            pt(0.0340f, 0.0048f),
            pt(0.0382f, 0.0054f),
            pt(0.0372f, 0.0012f),
            pt(0.0315f, -0.0046f),
            pt(0.0205f, -0.0074f),
            pt(0.0095f, -0.0072f)
        )
        extrudeBeveledPoly(
            paddlePoly,
            zBack = 0.0034f,
            zFront = 0.0152f,
            bevelXY = 0.0009f,
            bevelZ = 0.0016f
        )

        // 22c. Curved Inner Ball-Scooping Trough Edge (dual front & rear retaining flanges + hooked tip
        //      cradling 11 mm steel balls as the wing opens and scoops them into the Kruun funnel!)
        val troughCurve = listOf(
            CabCut(pt(0.0042f, 0.0048f), width = 0.0015f, height = 0.88f),
            CabCut(pt(0.0110f, 0.0039f), width = 0.0017f, height = 0.96f),
            CabCut(pt(0.0190f, 0.0036f), width = 0.0018f, height = 1.00f),
            CabCut(pt(0.0275f, 0.0041f), width = 0.0018f, height = 1.00f),
            CabCut(pt(0.0342f, 0.0052f), width = 0.0016f, height = 0.94f),
            CabCut(pt(0.0380f, 0.0062f), width = 0.0012f, height = 0.82f)
        )
        // Front retaining trough lip (proud z up to +0.0169)
        sweep(troughCurve, low = 0.0130f, high = 0.0169f, bevel = 0.42f)
        // Rear retaining trough guide lip (recessed z down to +0.0021)
        sweep(troughCurve, low = 0.0021f, high = 0.0056f, bevel = 0.42f)

        // Curved inner trough floor bridge spanning the paddle spine behind the lips
        val troughBed = listOf(
            CabCut(pt(0.0048f, 0.0034f), width = 0.0013f, height = 0.92f),
            CabCut(pt(0.0155f, 0.0025f), width = 0.0015f, height = 1.00f),
            CabCut(pt(0.0270f, 0.0028f), width = 0.0015f, height = 1.00f),
            CabCut(pt(0.0365f, 0.0044f), width = 0.0011f, height = 0.85f)
        )
        sweep(troughBed, low = 0.0038f, high = 0.0146f, bevel = 0.38f)

        // 22d. Three Articulated Overlapping Art-Deco Beveled Brass Feather Ribs along Outer Wing Flank
        // Feather vane #1 (distal tip plume reaching 0.0382 m)
        val feather1 = listOf(
            pt(0.0205f, -0.0035f),
            pt(0.0368f, 0.0018f),
            pt(0.0380f, -0.0018f),
            pt(0.0320f, -0.0068f),
            pt(0.0225f, -0.0080f)
        )
        extrudeBeveledPoly(feather1, zBack = 0.0044f, zFront = 0.0158f, bevelXY = 0.0007f, bevelZ = 0.0014f)
        sweep(
            listOf(
                CabCut(pt(0.0215f, -0.0046f), width = 0.0011f, height = 0.92f),
                CabCut(pt(0.0295f, -0.0036f), width = 0.0013f, height = 1.00f),
                CabCut(pt(0.0365f, -0.0008f), width = 0.0008f, height = 0.74f)
            ),
            low = 0.0140f,
            high = 0.0168f,
            bevel = 0.44f
        )

        // Feather vane #2 (mid-span overlapping brass vane)
        val feather2 = listOf(
            pt(0.0115f, -0.0038f),
            pt(0.0255f, -0.0032f),
            pt(0.0285f, -0.0082f),
            pt(0.0210f, -0.0102f),
            pt(0.0125f, -0.0088f)
        )
        extrudeBeveledPoly(feather2, zBack = 0.0040f, zFront = 0.0156f, bevelXY = 0.0007f, bevelZ = 0.0014f)
        sweep(
            listOf(
                CabCut(pt(0.0125f, -0.0052f), width = 0.0011f, height = 0.92f),
                CabCut(pt(0.0205f, -0.0062f), width = 0.0013f, height = 1.00f),
                CabCut(pt(0.0272f, -0.0074f), width = 0.0008f, height = 0.74f)
            ),
            low = 0.0138f,
            high = 0.0166f,
            bevel = 0.44f
        )

        // Feather vane #3 (proximal covert vane near hinge shoulder)
        val feather3 = listOf(
            pt(0.0045f, -0.0042f),
            pt(0.0155f, -0.0050f),
            pt(0.0185f, -0.0098f),
            pt(0.0115f, -0.0108f),
            pt(0.0050f, -0.0084f)
        )
        extrudeBeveledPoly(feather3, zBack = 0.0038f, zFront = 0.0152f, bevelXY = 0.0007f, bevelZ = 0.0013f)
        sweep(
            listOf(
                CabCut(pt(0.0058f, -0.0058f), width = 0.0010f, height = 0.90f),
                CabCut(pt(0.0122f, -0.0074f), width = 0.0012f, height = 1.00f),
                CabCut(pt(0.0172f, -0.0090f), width = 0.0007f, height = 0.74f)
            ),
            low = 0.0136f,
            high = 0.0163f,
            bevel = 0.44f
        )

        // Central dorsal stiffening spine rib & brass shoulder rivets
        sweep(
            listOf(
                CabCut(pt(0.0052f, -0.0004f), width = 0.0015f, height = 0.95f),
                CabCut(pt(0.0180f, -0.0006f), width = 0.0016f, height = 1.00f),
                CabCut(pt(0.0320f, 0.0012f), width = 0.0011f, height = 0.80f)
            ),
            low = 0.0138f,
            high = 0.0167f,
            bevel = 0.44f
        )
        val r1 = pt(0.0088f, -0.0010f)
        val r2 = pt(0.0145f, -0.0020f)
        boss(V3(r1.x, r1.y, 0f), r = 0.0015f, low = 0.0144f, high = 0.0169f, sides = 10, bevel = 0.30f)
        boss(V3(r2.x, r2.y, 0f), r = 0.0013f, low = 0.0144f, high = 0.0167f, sides = 10, bevel = 0.30f)
    }

    // -------------------------------------------------------------------------
    // 23. Ornate Vintage Art-Deco Brass & Theater-Arch Hanemono Yakumono House (羽根モノ 役物ハウス)
    //     Frames the open 3D Physical 3-Hole Kruun Saucer (center = (0, 0.258), R = 0.044 m)
    //     GUARANTEED 100% OPEN & UNOBSTRUCTED interior over r <= 0.046 m around (0, 0.258)!
    // -------------------------------------------------------------------------

    fun buildHanemonoYakumonoHouseMesh(engine: Engine): MeshData =
        buildHanemonoYakumonoHouseRaw().upload(engine)

    internal fun buildHanemonoYakumonoHouseRaw(): RawMesh = rawMesh {
        val kruunCx = 0.0f
        val kruunCy = 0.258f

        // 23a. Twin Side Fluted Brass Columns (x = ±0.072, y in [0.195, 0.375], z in [0.000, 0.0180])
        for (sign in listOf(-1f, 1f)) {
            val colX = sign * 0.072f

            // Stepped Art-Deco column plinth base (y in [0.192, 0.210])
            beveledBox(colX - 0.0088f, colX + 0.0088f, 0.1920f, 0.2015f, 0.0000f, 0.0172f, bevel = 0.0015f)
            beveledBox(colX - 0.0074f, colX + 0.0074f, 0.2015f, 0.2105f, 0.0000f, 0.0164f, bevel = 0.0013f)

            // Tall tapered column shaft core (y in [0.210, 0.360])
            loftY(
                listOf(
                    YSection(0.2100f, colX - 0.0064f, colX + 0.0064f, 0.0000f, 0.0156f, 0.0015f),
                    YSection(0.2850f, colX - 0.0060f, colX + 0.0060f, 0.0000f, 0.0158f, 0.0015f),
                    YSection(0.3600f, colX - 0.0064f, colX + 0.0064f, 0.0000f, 0.0156f, 0.0015f)
                )
            )

            // 3 crisp vertical Art-Deco brass flute ribs running up each column face
            for (fx in floatArrayOf(-0.0036f, 0.0000f, 0.0036f)) {
                val ribX = colX + fx
                sweep(
                    listOf(
                        CabCut(V2(ribX, 0.2120f), width = 0.0011f, height = 0.88f),
                        CabCut(V2(ribX, 0.2850f), width = 0.0013f, height = 1.00f),
                        CabCut(V2(ribX, 0.3580f), width = 0.0011f, height = 0.88f)
                    ),
                    low = 0.0136f,
                    high = 0.0176f,
                    bevel = 0.44f
                )
            }

            // Two ornamental mid-column machined brass collar bands (y = 0.258 & y = 0.312)
            for (bandY in floatArrayOf(0.258f, 0.312f)) {
                beveledBox(
                    colX - 0.0076f, colX + 0.0076f,
                    bandY - 0.0030f, bandY + 0.0030f,
                    0.0005f, 0.0180f,
                    bevel = 0.0010f
                )
            }

            // Sculpted Art-Deco stepped column capital (y in [0.360, 0.376])
            beveledBox(colX - 0.0076f, colX + 0.0076f, 0.3600f, 0.3680f, 0.0000f, 0.0168f, bevel = 0.0013f)
            beveledBox(colX - 0.0092f, colX + 0.0092f, 0.3680f, 0.3765f, 0.0000f, 0.0176f, bevel = 0.0015f)

            // Integrated recessed wing-hinge seating flange directly behind (±0.068, 0.372)
            boss(V3(sign * 0.068f, 0.372f, 0f), r = 0.0066f, low = 0.0000f, high = 0.0026f, sides = 20, bevel = 0.22f)

            // 23b. Upper Funnel Chute Walls feeding wing-scooped balls down to the Kruun (y ~ 0.315..0.365)
            // Leaves a wide 44 mm central funnel throat (x in [-0.022, +0.022]) above Kruun top rim (y = 0.302);
            // minimum distance to Kruun center (0, 0.258) is >= 0.056 m (100% clear of r <= 0.046)!
            val funnelPath = listOf(
                CabCut(V2(sign * 0.0650f, 0.3645f), width = 0.0032f, height = 0.96f),
                CabCut(V2(sign * 0.0525f, 0.3490f), width = 0.0034f, height = 1.00f),
                CabCut(V2(sign * 0.0385f, 0.3325f), width = 0.0032f, height = 0.98f),
                CabCut(V2(sign * 0.0235f, 0.3175f), width = 0.0028f, height = 0.88f)
            )
            sweep(funnelPath, low = 0.0008f, high = 0.0156f, bevel = 0.40f)

            // Raised decorative brass molding rib along the outer shoulder of each funnel chute wall
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0620f, 0.3540f), width = 0.0016f, height = 0.90f),
                    CabCut(V2(sign * 0.0465f, 0.3360f), width = 0.0018f, height = 1.00f),
                    CabCut(V2(sign * 0.0295f, 0.3200f), width = 0.0014f, height = 0.82f)
                ),
                low = 0.0128f,
                high = 0.0168f,
                bevel = 0.44f
            )

            // Sculpted Kruun amphitheater side cheek baffle curving gracefully at r = 0.0545 m (> 0.046!)
            val sideArcSteps = 10
            val sideStartDeg = if (sign > 0f) -32f else 148f
            val sideEndDeg = if (sign > 0f) 32f else 212f
            val sideArcPath = List(sideArcSteps + 1) { i ->
                val t = i.toFloat() / sideArcSteps
                val ang = (sideStartDeg + (sideEndDeg - sideStartDeg) * t) * PI / 180.0
                val taper = 0.82f + 0.18f * sin(t * PI.toFloat())
                CabCut(
                    V2(kruunCx + cos(ang).toFloat() * 0.0545f, kruunCy + sin(ang).toFloat() * 0.0545f),
                    width = 0.0030f * taper,
                    height = 0.88f + 0.12f * sin(t * PI.toFloat())
                )
            }
            sweep(sideArcPath, low = 0.0006f, high = 0.0152f, bevel = 0.40f)

            // Twin horizontal structural brass tie struts bridging the Kruun cheek arc to the fluted column
            for (tieY in floatArrayOf(0.236f, 0.280f)) {
                val innerX = sign * 0.0535f
                val outerX = sign * 0.0670f
                val loX = min(innerX, outerX)
                val hiX = max(innerX, outerX)
                beveledBox(loX, hiX, tieY - 0.0028f, tieY + 0.0028f, 0.0010f, 0.0144f, bevel = 0.0009f)
            }

            // Curved lower theater gallery rail curving at r = 0.0540 m from column base to V-ZONE podium
            val lowArcSteps = 8
            val lowStartDeg = if (sign > 0f) 298f else 206f
            val lowEndDeg = if (sign > 0f) 334f else 242f
            val lowArcPath = List(lowArcSteps + 1) { i ->
                val t = i.toFloat() / lowArcSteps
                val ang = (lowStartDeg + (lowEndDeg - lowStartDeg) * t) * PI / 180.0
                CabCut(
                    V2(kruunCx + cos(ang).toFloat() * 0.0540f, kruunCy + sin(ang).toFloat() * 0.0540f),
                    width = 0.0030f,
                    height = 0.92f
                )
            }
            sweep(lowArcPath, low = 0.0008f, high = 0.0148f, bevel = 0.40f)

            // Lower diagonal wing brace anchoring column base (x = ±0.066, y = 0.197) into the V-ZONE podium
            sweep(
                listOf(
                    CabCut(V2(sign * 0.0660f, 0.1975f), width = 0.0034f, height = 0.92f),
                    CabCut(V2(sign * 0.0480f, 0.1995f), width = 0.0034f, height = 0.96f),
                    CabCut(V2(sign * 0.0310f, 0.2015f), width = 0.0032f, height = 1.00f)
                ),
                low = 0.0008f,
                high = 0.0152f,
                bevel = 0.40f
            )

            // Decorative Art-Deco arch spandrel corner fin linking arch shoulder into column capital
            val spandrelPoly = listOf(
                V2(sign * 0.0630f, 0.3755f),
                V2(sign * 0.0805f, 0.3755f),
                V2(sign * 0.0775f, 0.3910f),
                V2(sign * 0.0615f, 0.3995f)
            )
            extrudeBeveledPoly(spandrelPoly, zBack = 0.0020f, zFront = 0.0156f, bevelXY = 0.0012f, bevelZ = 0.0016f)
        }

        // 23c. Graceful Curved Top Brass Theater Archway (y ~ 0.375..0.415)
        val archSteps = 28
        val outerArchPath = List(archSteps + 1) { i ->
            val t = i.toFloat() / archSteps
            val ang = PI * (1.0 - t) // left (PI) over apex (PI/2) to right (0)
            val crown = sin(t * PI.toFloat())
            CabCut(
                V2(cos(ang).toFloat() * 0.0720f, 0.3740f + sin(ang).toFloat() * 0.0385f),
                width = 0.0044f + 0.0014f * crown,
                height = 0.90f + 0.10f * crown
            )
        }
        sweep(outerArchPath, low = 0.0008f, high = 0.0176f, bevel = 0.42f)

        // Concentric stepped inner brass arch soffit molding
        val innerArchPath = List(archSteps + 1) { i ->
            val t = i.toFloat() / archSteps
            val ang = PI * (1.0 - t)
            val crown = sin(t * PI.toFloat())
            CabCut(
                V2(cos(ang).toFloat() * 0.0628f, 0.3740f + sin(ang).toFloat() * 0.0315f),
                width = 0.0024f + 0.0006f * crown,
                height = 0.92f + 0.08f * crown
            )
        }
        sweep(innerArchPath, low = 0.0016f, high = 0.0158f, bevel = 0.42f)

        // Ornate Art-Deco 5-ray sunburst keystone crest crowning the top arch apex (0, 0.4125)
        val keystoneBase = listOf(
            V2(-0.0155f, 0.4065f),
            V2(0.0155f, 0.4065f),
            V2(0.0195f, 0.4165f),
            V2(0.0000f, 0.4220f),
            V2(-0.0195f, 0.4165f)
        )
        extrudeBeveledPoly(keystoneBase, zBack = 0.0030f, zFront = 0.0174f, bevelXY = 0.0012f, bevelZ = 0.0018f)

        val archRays = arrayOf(
            floatArrayOf(0f, 0.0155f, 0.0024f),
            floatArrayOf(-28f, 0.0135f, 0.0019f),
            floatArrayOf(28f, 0.0135f, 0.0019f),
            floatArrayOf(-52f, 0.0115f, 0.0016f),
            floatArrayOf(52f, 0.0115f, 0.0016f)
        )
        for (ray in archRays) {
            val rad = (90.0 - ray[0]) * PI / 180.0
            val dir = V2(cos(rad).toFloat(), sin(rad).toFloat())
            val orig = V2(0f, 0.4095f)
            sweep(
                listOf(
                    CabCut(orig + dir * 0.0025f, width = ray[2], height = 0.96f),
                    CabCut(orig + dir * ray[1], width = ray[2] * 0.55f, height = 0.80f)
                ),
                low = 0.0142f,
                high = 0.0184f,
                bevel = 0.44f
            )
        }
        diamondGem(
            cx = 0.0f,
            cy = 0.4135f,
            cz = 0.0156f,
            rx = 0.0046f,
            ry = 0.0054f,
            depthFront = 0.0028f,
            depthBack = 0.0014f,
            uBase = 0.5f
        )

        // 23d. Proud Sculpted V-ZONE Ruby Podium Plinth directly beneath front-center V-hole at (0, 0.212)
        //      All podium vertices strictly satisfy y <= 0.2108 -> dist to Kruun center (0, 0.258) >= 0.0472 m!
        // Tier 1: Wide stepped brass Art-Deco podium base terrace
        val podiumBasePoly = listOf(
            V2(-0.0350f, 0.1915f),
            V2(0.0350f, 0.1915f),
            V2(0.0310f, 0.2065f),
            V2(0.0190f, 0.2098f),
            V2(-0.0190f, 0.2098f),
            V2(-0.0310f, 0.2065f)
        )
        extrudeBeveledPoly(podiumBasePoly, zBack = 0.0000f, zFront = 0.0154f, bevelXY = 0.0014f, bevelZ = 0.0018f)

        // Tier 2: Raised beveled V-ZONE ruby pedestal crown sitting right under y = 0.212
        val podiumCrownPoly = listOf(
            V2(-0.0255f, 0.1945f),
            V2(0.0255f, 0.1945f),
            V2(0.0215f, 0.2078f),
            V2(0.0120f, 0.2108f),
            V2(-0.0120f, 0.2108f),
            V2(-0.0215f, 0.2078f)
        )
        extrudeBeveledPoly(podiumCrownPoly, zBack = 0.0040f, zFront = 0.0170f, bevelXY = 0.0012f, bevelZ = 0.0016f)

        // Proud sculpted Art-Deco "V" emblem framing the central ruby plinth jewel
        sculptedArtDecoV(
            cx = 0.0f,
            cy = 0.2020f,
            halfW = 0.0122f,
            halfH = 0.0070f,
            stroke = 0.0032f,
            zLow = 0.0150f,
            zMid = 0.0174f,
            zHigh = 0.0184f
        )

        // Center faceted Ruby Diamond Jewel crowning the V-ZONE podium plinth (y_top = 0.2098 < 0.2115!)
        diamondGem(
            cx = 0.0f,
            cy = 0.2044f,
            cz = 0.0156f,
            rx = 0.0046f,
            ry = 0.0052f,
            depthFront = 0.0029f,
            depthBack = 0.0014f,
            uBase = 0.5f
        )

        // Twin machined brass corner stud rivets flanking the V-ZONE podium plinth
        boss(V3(-0.0195f, 0.2015f, 0f), r = 0.0024f, low = 0.0150f, high = 0.0180f, sides = 12, bevel = 0.30f)
        boss(V3(0.0195f, 0.2015f, 0f), r = 0.0024f, low = 0.0150f, high = 0.0180f, sides = 12, bevel = 0.30f)
    }

    // -------------------------------------------------------------------------
    // 24. Articulated Side Interlock Blade-Claw (合体ギミック!! Left & Right Pair)
    //     Local pivot at (0, 0, 0); mounted inside upper-left (-0.165, 0.355) &
    //     upper-right (+0.165, 0.355) cabinet frame at z in [0.042, 0.056] m
    //     (cleanly +14 mm in front of the z = 0.028 m playfield glass & LCD bezel).
    //     Parked tucked along the circular portal ring at idle; swings inward &
    //     slams together dead-center over the LCD during SP/PUSH/CRASH/UPGRADE!
    // -------------------------------------------------------------------------

    fun buildSideInterlockClawMesh(engine: Engine, isRight: Boolean): MeshData =
        buildSideInterlockClawRaw(isRight).upload(engine)

    internal fun buildSideInterlockClawRaw(isRight: Boolean): RawMesh = rawMesh {
        val sign = if (isRight) 1f else -1f
        val inward = -sign

        // 24a. CNC-Turned Articulated Pivot Hinge Turret anchored at local (0, 0)
        //      Spans exact z in [0.0420, 0.0558] with stepped bearing collar & axle dome
        lathe(
            segments = 28,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0000f, 0.0420f, 0f, -1f),
                CabRing(0.0142f, 0.0420f, 0f, -1f),
                CabRing(0.0150f, 0.0430f, 0.78f, -0.62f),
                CabRing(0.0150f, 0.0512f, 1f, 0f),
                CabRing(0.0142f, 0.0524f, 0.80f, 0.60f),
                CabRing(0.0108f, 0.0542f, 0.45f, 0.89f),
                CabRing(0.0068f, 0.0554f, 0.30f, 0.95f),
                CabRing(0.0000f, 0.0558f, 0f, 1f)
            )
        )
        // Machined hexagonal locking bezel ring framing the pivot axle cap
        hexagonalBezelRing(
            cx = 0f,
            cy = 0f,
            rInner = 0.0092f,
            rOuter = 0.0138f,
            zLow = 0.0508f,
            zHigh = 0.0546f,
            phaseDeg = 30f
        )

        // 24b. Armored Hydraulic Shoulder Gauntlet wrapping pivot into the sweeping blade root
        val shoulderPoly = listOf(
            V2(inward * -0.0070f, -0.0110f),
            V2(inward * 0.0160f, -0.0210f),
            V2(inward * 0.0480f, -0.0200f),
            V2(inward * 0.0540f, -0.0080f),
            V2(inward * 0.0440f, 0.0100f),
            V2(inward * 0.0140f, 0.0140f),
            V2(inward * -0.0070f, 0.0090f)
        )
        extrudeBeveledPoly(shoulderPoly, zBack = 0.0430f, zFront = 0.0532f, bevelXY = 0.0020f, bevelZ = 0.0024f)

        // 24c. Primary Swept Crescent Interlocking Blade-Claw (curves along outer ring when tucked,
        //      reaches exact |x| = 0.1635 m so left & right tips lock tightly at x = ±1.5 mm!)
        val mainSteps = 10
        val mainPts = Array(mainSteps + 1) { i ->
            val t = i.toFloat() / mainSteps
            val ax = 0.0120f + (0.1635f - 0.0120f) * t
            val y = -0.0040f - 0.0160f * t - 0.0160f * sin(t * PI.toFloat())
            V2(inward * ax, y)
        }
        imperialDragonHorn(
            pts = mainPts,
            rootHalfW = 0.0108f,
            zBack = 0.0430f,
            zEdge = 0.0488f,
            zCrown = 0.0534f,
            zRidge = 0.0560f,
            knuckleCount = 3
        )

        // 24d. Upper Interlocking Crown Pincer Blade branching cleanly from mid-arm
        artDecoFeatherBlade(
            root = V2(inward * 0.0440f, -0.0110f),
            tip = V2(inward * 0.1520f, 0.0115f),
            archSign = -inward,
            archAmt = 0.0048f,
            rootHalfW = 0.0068f,
            tipHalfW = 0.0036f,
            zBack = 0.0436f,
            zEdge = 0.0484f,
            zCrown = 0.0524f,
            zRidge = 0.0550f,
            steps = 8
        )

        // 24e. Lower Serrated Talon Fang sweeping beneath the primary interlocking jaw
        artDecoFeatherBlade(
            root = V2(inward * 0.0500f, -0.0240f),
            tip = V2(inward * 0.1360f, -0.0440f),
            archSign = inward,
            archAmt = 0.0042f,
            rootHalfW = 0.0062f,
            tipHalfW = 0.0030f,
            zBack = 0.0434f,
            zEdge = 0.0480f,
            zCrown = 0.0518f,
            zRidge = 0.0542f,
            steps = 7
        )

        // 24f. Sculpted Dorsal Armor Plates & 3 Faceted Energy-Crest Jewel Studs along spine
        dragonScaleShield(
            cx = inward * 0.0320f,
            cy = -0.0090f,
            angleRad = if (isRight) (PI + 0.24).toFloat() else -0.24f,
            halfL = 0.0155f,
            halfW = 0.0095f,
            zBack = 0.0496f,
            zEdge = 0.0528f,
            zRidge = 0.0556f
        )
        dragonScaleShield(
            cx = inward * 0.0720f,
            cy = -0.0230f,
            angleRad = if (isRight) (PI + 0.06).toFloat() else -0.06f,
            halfL = 0.0135f,
            halfW = 0.0076f,
            zBack = 0.0492f,
            zEdge = 0.0524f,
            zRidge = 0.0554f
        )
        for ((idx, tStud) in floatArrayOf(0.28f, 0.52f, 0.74f).withIndex()) {
            val sx = inward * (0.0120f + (0.1635f - 0.0120f) * tStud)
            val sy = -0.0040f - 0.0160f * tStud - 0.0160f * sin(tStud * PI.toFloat())
            val scale = 1f - 0.18f * idx
            diamondGem(
                cx = sx,
                cy = sy,
                cz = 0.0528f,
                rx = 0.0056f * scale,
                ry = 0.0038f * scale,
                depthFront = 0.0032f,
                depthBack = 0.0030f,
                uBase = tStud
            )
        }
    }

    // -------------------------------------------------------------------------
    // 25. Rotating 12-Tooth Mechanical Halo Gear + Rising Faceted V Crest
    //     Local origin (0, 0, 0), rTip = 0.0440 m, z in [0.0010, 0.0130] m.
    //     Perched at top-center (0.0, 0.445, 0.048) -> clears portal ring & glass,
    //     spins gently at idle and surges +Z at 540–720 deg/s during climax!
    // -------------------------------------------------------------------------

    fun buildRotatingHaloGearMesh(engine: Engine): MeshData =
        buildRotatingHaloGearRaw().upload(engine)

    internal fun buildRotatingHaloGearRaw(): RawMesh = rawMesh {
        // 25a. Closed CNC-Turned Outer Gear Pitch Ring (r in [0.0258, 0.0362], z in [0.0010, 0.0088])
        lathe(
            segments = 48,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0268f, 0.0010f, 0f, -1f),
                CabRing(0.0352f, 0.0010f, 0f, -1f),
                CabRing(0.0362f, 0.0020f, 0.71f, -0.71f),
                CabRing(0.0362f, 0.0076f, 1f, 0f),
                CabRing(0.0350f, 0.0088f, 0.71f, 0.71f),
                CabRing(0.0270f, 0.0088f, 0f, 1f),
                CabRing(0.0258f, 0.0076f, -0.71f, 0.71f),
                CabRing(0.0258f, 0.0020f, -1f, 0f),
                CabRing(0.0268f, 0.0010f, -0.71f, -0.71f)
            )
        )

        // 25b. 12 Precision Involute Mechanical Gear Teeth radially spaced every 30 deg (exact rTip = 0.0440 m!)
        val toothCount = 12
        val rRoot = 0.0342f
        val rTipShoulder = 0.0434f
        val rTipApex = 0.0440f
        for (i in 0 until toothCount) {
            val a = i * (2.0 * PI / toothCount)
            fun polar(r: Float, da: Double): V2 =
                V2((r * cos(a + da)).toFloat(), (r * sin(a + da)).toFloat())
            val toothPoly = listOf(
                polar(rRoot, -0.135),
                polar(rTipShoulder, -0.066),
                polar(rTipApex, 0.0),
                polar(rTipShoulder, 0.066),
                polar(rRoot, 0.135)
            )
            extrudeBeveledPoly(toothPoly, zBack = 0.0014f, zFront = 0.0092f, bevelXY = 0.0008f, bevelZ = 0.0012f)

            // 12 Machined Gear-Face Rivet Studs offset 15 deg between teeth for high-RPM specular strobe
            val aStud = a + PI / toothCount
            val rStud = 0.0309f
            boss(
                center = V3((rStud * cos(aStud)).toFloat(), (rStud * sin(aStud)).toFloat(), 0f),
                r = 0.0021f,
                low = 0.0080f,
                high = 0.0102f,
                sides = 8,
                bevel = 0.25f
            )
        }

        // 25c. 6 Open-Worked Beveled Radial Structural Spokes connecting hub to gear pitch ring
        for (i in 0 until 6) {
            val a = (i * 60.0 + 30.0) * PI / 180.0
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            val px = -dy
            val py = dx
            val r0 = 0.0120f
            val r1 = 0.0272f
            val hw = 0.0030f
            val spokePoly = listOf(
                V2(dx * r0 - px * hw, dy * r0 - py * hw),
                V2(dx * r1 - px * hw, dy * r1 - py * hw),
                V2(dx * r1 + px * hw, dy * r1 + py * hw),
                V2(dx * r0 + px * hw, dy * r0 + py * hw)
            )
            extrudeBeveledPoly(spokePoly, zBack = 0.0020f, zFront = 0.0076f, bevelXY = 0.0007f, bevelZ = 0.0010f)
        }

        // 25d. Central Stepped Turbine Hub Collar (r = 0.0158 m, z in [0.0010, 0.0102])
        lathe(
            segments = 36,
            center = V3.ZERO,
            rings = listOf(
                CabRing(0.0000f, 0.0010f, 0f, -1f),
                CabRing(0.0148f, 0.0010f, 0f, -1f),
                CabRing(0.0158f, 0.0020f, 0.71f, -0.71f),
                CabRing(0.0158f, 0.0086f, 1f, 0f),
                CabRing(0.0144f, 0.0100f, 0.71f, 0.71f),
                CabRing(0.0000f, 0.0102f, 0f, 1f)
            )
        )

        // 25e. Sculpted Rising Faceted Heroic 'V' Crest crowning the gear hub (peaking at z = 0.0130 m!)
        for (sign in listOf(-1f, 1f)) {
            artDecoFeatherBlade(
                root = V2(sign * 0.0008f, -0.0190f),
                tip = V2(sign * 0.0245f, 0.0205f),
                archSign = -sign,
                archAmt = 0.0032f,
                rootHalfW = 0.0046f,
                tipHalfW = 0.0032f,
                zBack = 0.0064f,
                zEdge = 0.0094f,
                zCrown = 0.0118f,
                zRidge = 0.0130f,
                steps = 7
            )
            artDecoFeatherBlade(
                root = V2(sign * 0.0080f, -0.0040f),
                tip = V2(sign * 0.0285f, 0.0105f),
                archSign = -sign,
                archAmt = 0.0018f,
                rootHalfW = 0.0030f,
                tipHalfW = 0.0018f,
                zBack = 0.0068f,
                zEdge = 0.0092f,
                zCrown = 0.0110f,
                zRidge = 0.0122f,
                steps = 6
            )
        }
        // Central faceted diamond keystone crest embedded in the V-apex
        diamondGem(
            cx = 0.0f,
            cy = -0.0040f,
            cz = 0.0102f,
            rx = 0.0058f,
            ry = 0.0078f,
            depthFront = 0.0028f,
            depthBack = 0.0024f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 26. Iconic Parlor 3D Revolving Pato-Light Siren Dome Assembly (パトランプ)
    //     3 modular watertight meshes mounted atop the cabinet crown:
    //     - buildTopPatoCollarMesh: machined chrome collar + cooling fins + rear plinth mount
    //     - buildTopPatoBeaconMesh: 24-flute translucent ruby/gold optical siren dome
    //     - buildTopPatoReflectorMesh: spinning parabolic mirror reflector vane + halogen core
    // -------------------------------------------------------------------------

    fun buildTopPatoCollarMesh(engine: Engine): MeshData =
        buildTopPatoCollarRaw().upload(engine)

    internal fun buildTopPatoCollarRaw(): RawMesh = rawMesh {
        // Stepped CNC mirror-chrome siren pedestal collar along local Y axis (y in [-0.0220, -0.0040])
        cylinderY(cx = 0f, cz = 0f, yMin = -0.0220f, yMax = -0.0160f, r = 0.0285f, segments = 36)
        cylinderY(cx = 0f, cz = 0f, yMin = -0.0160f, yMax = -0.0128f, r = 0.0256f, segments = 36)
        cylinderY(cx = 0f, cz = 0f, yMin = -0.0128f, yMax = -0.0102f, r = 0.0274f, segments = 36)
        cylinderY(cx = 0f, cz = 0f, yMin = -0.0102f, yMax = -0.0040f, r = 0.0262f, segments = 36)

        // 8 machined perimeter mounting cap-screws around the base flange
        for (i in 0 until 8) {
            val a = i * (2.0 * PI / 8.0)
            cylinderY(
                cx = (0.0242f * cos(a)).toFloat(),
                cz = (0.0242f * sin(a)).toFloat(),
                yMin = -0.0160f,
                yMax = -0.0110f,
                r = 0.0020f,
                segments = 10
            )
        }

        // Solid rear cantilevered mounting lug bolting cleanly into the cabinet header plinth
        beveledBox(
            x0 = -0.0235f,
            x1 = 0.0235f,
            y0 = -0.0215f,
            y1 = -0.0065f,
            z0 = -0.0320f,
            z1 = 0.0040f,
            bevel = 0.0020f
        )
    }

    fun buildTopPatoBeaconMesh(engine: Engine): MeshData =
        buildTopPatoBeaconRaw().upload(engine)

    internal fun buildTopPatoBeaconRaw(): RawMesh = rawMesh {
        // 24-flute optical Fresnel ruby/gold revolving beacon dome about local Y axis
        // Outer crest radius = 0.0249 m (trough = 0.0227 m), y in [-0.0055, +0.0360] m
        flutedPatoDomeY(
            segments = 96,
            flutes = 24,
            rBase = 0.0238f,
            yBase = -0.0055f,
            yCylTop = 0.0175f,
            yApex = 0.0360f,
            fluteAmp = 0.0011f
        )
    }

    fun buildTopPatoReflectorMesh(engine: Engine): MeshData =
        buildTopPatoReflectorRaw().upload(engine)

    internal fun buildTopPatoReflectorRaw(): RawMesh = rawMesh {
        // Spinning inner parabolic mirror reflector vane + halogen filament core strictly inside r <= 0.0175 m!
        // 26a. Drive spindle, rotary platter base & glowing halogen bulb capsule
        cylinderY(cx = 0f, cz = 0f, yMin = -0.0030f, yMax = 0.0015f, r = 0.0155f, segments = 28)
        cylinderY(cx = 0f, cz = 0f, yMin = -0.0030f, yMax = 0.0245f, r = 0.0026f, segments = 20)
        cylinderY(cx = 0f, cz = 0f, yMin = 0.0055f, yMax = 0.0195f, r = 0.0052f, segments = 24)

        // 26b. Curved concave parabolic mirror scoop behind the bulb, opening toward +Z to project the sweeping beam!
        val arcSteps = 10
        val maxAng = 72.0 * PI / 180.0
        val rInner = 0.0112f
        val rOuter = 0.0166f
        val scoopPtsXZ = buildList {
            // Outer arc from -maxAng to +maxAng around -Z
            for (i in 0..arcSteps) {
                val a = -maxAng + (2.0 * maxAng) * i / arcSteps
                add(V2((rOuter * sin(a)).toFloat(), (-rOuter * cos(a)).toFloat()))
            }
            // Inner concave arc returning from +maxAng to -maxAng
            for (i in arcSteps downTo 0) {
                val a = -maxAng + (2.0 * maxAng) * i / arcSteps
                add(V2((rInner * sin(a)).toFloat(), (-rInner * cos(a)).toFloat()))
            }
        }
        extrudeBeveledPolyY(
            rawPtsXZ = scoopPtsXZ,
            yMin = 0.0012f,
            yMax = 0.0258f,
            bevelXZ = 0.0006f,
            bevelY = 0.0008f
        )

        // 26c. Rear machined counterweight spine & top retention collar ring
        beveledBox(
            x0 = -0.0024f,
            x1 = 0.0024f,
            y0 = 0.0020f,
            y1 = 0.0235f,
            z0 = -0.0172f,
            z1 = -0.0140f,
            bevel = 0.0006f
        )
        cylinderY(cx = 0f, cz = 0f, yMin = 0.0235f, yMax = 0.0265f, r = 0.0058f, segments = 20)
    }

    // -------------------------------------------------------------------------
    // 27. Physical 3D Left Inter-Machine Smart Sand Unit (台間サンド)
    //     x in [-0.358, -0.265], y in [-0.408, +0.545], z in [-0.066, +0.088]
    //     Flush beside the left edge of the main cabinet with recessed bill throat,
    //     recessed IC card reader bay, tactile 玉貸し/返却 buttons, USB port,
    //     staff-call housing, chrome ball dispenser chute nozzle, and animated bill/card!
    // -------------------------------------------------------------------------

    fun buildParlorSandBodyMesh(engine: Engine): MeshData =
        buildParlorSandBodyRaw().upload(engine)

    internal fun buildParlorSandBodyRaw(): RawMesh = rawMesh {
        // 27a. Main full-height brushed gunmetal vertical structural column
        beveledBox(-0.358f, -0.265f, -0.408f, 0.545f, -0.066f, 0.048f, bevel = 0.0026f)

        // 27b. Upper display & staff-call housing bay (y in [0.280, +0.542])
        beveledBox(-0.355f, -0.268f, 0.280f, 0.540f, 0.044f, 0.064f, bevel = 0.0022f)
        // Seamless mitered recessed staff call-button housing surround (y in [0.380, 0.445])
        chamferedFrameBezel(
            outer = listOf(
                V2(-0.352f, 0.380f),
                V2(-0.272f, 0.380f),
                V2(-0.272f, 0.445f),
                V2(-0.352f, 0.445f)
            ),
            inner = listOf(
                V2(-0.338f, 0.393f),
                V2(-0.286f, 0.393f),
                V2(-0.286f, 0.432f),
                V2(-0.338f, 0.432f)
            ),
            zBack = 0.060f,
            zWallTop = 0.072f,
            zCrown = 0.074f,
            zInnerLip = 0.071f
        )
        // Tactile staff-call plunger boss inside recessed bay
        beveledBox(-0.335f, -0.289f, 0.396f, 0.429f, 0.062f, 0.076f, bevel = 0.0016f)
        // Upper acoustic/heat-vent louver ribs (y in [0.464, 0.526])
        for (k in 0 until 5) {
            val ly = 0.468f + k * 0.013f
            beveledBox(-0.346f, -0.278f, ly - 0.0025f, ly + 0.0025f, 0.062f, 0.069f, bevel = 0.0007f)
        }
        // Mid-upper status window bezel recess framing LED display panel (y in [0.294, 0.362])
        beveledBox(-0.348f, -0.276f, 0.294f, 0.362f, 0.061f, 0.070f, bevel = 0.0016f)

        // 27c. Angled ergonomic upper bill-acceptor & IC-card control faceplate
        //      (y in [-0.185, +0.280], projecting forward cleanly to z = +0.088m!)
        // Solid rear backing behind recessed bill & IC card pockets so throat cavities are deeply shadowed
        loftY(
            listOf(
                YSection(-0.185f, -0.356f, -0.267f, 0.044f, 0.064f, 0.0022f),
                YSection(-0.130f, -0.356f, -0.267f, 0.044f, 0.070f, 0.0022f),
                YSection(-0.080f, -0.356f, -0.267f, 0.044f, 0.074f, 0.0022f),
                YSection(0.000f, -0.356f, -0.267f, 0.044f, 0.062f, 0.0022f),
                YSection(0.220f, -0.356f, -0.267f, 0.044f, 0.062f, 0.0022f),
                YSection(0.279f, -0.356f, -0.267f, 0.044f, 0.064f, 0.0022f)
            )
        )

        // Sloped upper visor brow above the bill-acceptor bay (y in [0.215, 0.279], projecting to z = +0.088)
        loftY(
            listOf(
                YSection(0.215f, -0.355f, -0.268f, 0.0585f, 0.088f, 0.0022f),
                YSection(0.242f, -0.355f, -0.268f, 0.0585f, 0.086f, 0.0022f),
                YSection(0.279f, -0.355f, -0.268f, 0.0585f, 0.066f, 0.0020f)
            )
        )

        // Recessed bill-acceptor throat bay (y in [0.125, 0.215]):
        // Left & right sculpted cheek walls flanking a deep physical throat (x in [-0.345, -0.279])
        // so the 0.062m wide animated banknote slides cleanly into the pocket!
        beveledBox(-0.3545f, -0.345f, 0.126f, 0.217f, 0.0575f, 0.0878f, bevel = 0.0016f)
        beveledBox(-0.279f, -0.2685f, 0.126f, 0.217f, 0.0575f, 0.0878f, bevel = 0.0016f)
        // Lower sloped bill-guide intake ramp beneath the bill throat (y in [0.083, 0.128])
        loftY(
            listOf(
                YSection(0.083f, -0.355f, -0.268f, 0.0582f, 0.086f, 0.0020f),
                YSection(0.112f, -0.355f, -0.268f, 0.0582f, 0.088f, 0.0020f),
                YSection(0.128f, -0.355f, -0.268f, 0.0582f, 0.085f, 0.0018f)
            )
        )

        // Recessed IC card reader bay (y in [0.005, 0.082]):
        // Upper & lower chamfered card jaws + side cheeks framing a real physical horizontal card slot
        // at x in [-0.342, -0.282], y in [0.036, 0.052] (clears 0.054m wide x 0.0018m thick IC card!)
        beveledBox(-0.3545f, -0.342f, 0.0055f, 0.0845f, 0.0575f, 0.0858f, bevel = 0.0016f)
        beveledBox(-0.282f, -0.2685f, 0.0055f, 0.0845f, 0.0575f, 0.0858f, bevel = 0.0016f)
        // Upper IC throat jaw (y in [0.052, 0.084])
        loftY(
            listOf(
                YSection(0.052f, -0.3435f, -0.2805f, 0.0585f, 0.084f, 0.0015f),
                YSection(0.068f, -0.3435f, -0.2805f, 0.0585f, 0.087f, 0.0018f),
                YSection(0.084f, -0.3435f, -0.2805f, 0.0585f, 0.086f, 0.0018f)
            )
        )
        // Lower IC throat jaw / finger shelf (y in [0.005, 0.036])
        loftY(
            listOf(
                YSection(0.005f, -0.3435f, -0.2805f, 0.0585f, 0.085f, 0.0018f),
                YSection(0.022f, -0.3435f, -0.2805f, 0.0585f, 0.087f, 0.0018f),
                YSection(0.036f, -0.3435f, -0.2805f, 0.0585f, 0.084f, 0.0015f)
            )
        )

        // Ergonomic control button deck (y in [-0.132, +0.006])
        loftY(
            listOf(
                YSection(-0.132f, -0.3548f, -0.2682f, 0.060f, 0.076f, 0.0020f),
                YSection(-0.078f, -0.3548f, -0.2682f, 0.060f, 0.082f, 0.0020f),
                YSection(-0.015f, -0.3548f, -0.2682f, 0.060f, 0.084f, 0.0020f),
                YSection(0.006f, -0.3548f, -0.2682f, 0.060f, 0.085f, 0.0020f)
            )
        )
        // Tactile button boss for 玉貸し (Ball Dispense: y in [-0.068, -0.020])
        beveledBox(-0.341f, -0.283f, -0.068f, -0.020f, 0.078f, 0.088f, bevel = 0.0022f)
        // Tactile button boss for 返却 (IC Card Return: y in [-0.118, -0.078])
        beveledBox(-0.337f, -0.287f, -0.118f, -0.078f, 0.075f, 0.085f, bevel = 0.0020f)

        // Seamless mitered recessed USB charging port housing (y in [-0.165, -0.135])
        chamferedFrameBezel(
            outer = listOf(
                V2(-0.348f, -0.165f),
                V2(-0.276f, -0.165f),
                V2(-0.276f, -0.135f),
                V2(-0.348f, -0.135f)
            ),
            inner = listOf(
                V2(-0.324f, -0.156f),
                V2(-0.300f, -0.156f),
                V2(-0.300f, -0.144f),
                V2(-0.324f, -0.144f)
            ),
            zBack = 0.064f,
            zWallTop = 0.0745f,
            zCrown = 0.0762f,
            zInnerLip = 0.0735f
        )
        // Inner USB-A tongue contact tab recessed inside the socket
        beveledBox(-0.319f, -0.305f, -0.1515f, -0.1485f, 0.066f, 0.0745f, bevel = 0.0004f)

        // Ball chute exit housing bolster at lower right edge of console (x=-0.270, y=-0.165)
        beveledBox(-0.292f, -0.266f, -0.184f, -0.146f, 0.062f, 0.080f, bevel = 0.0018f)

        // 27d. Lower card-box & cash-stacker cabinet module (y in [-0.408, -0.185])
        beveledBox(-0.354f, -0.268f, -0.405f, -0.187f, 0.0445f, 0.066f, bevel = 0.0022f)
        // Upper cash-stacker security door panel & lower maintenance access panel
        beveledBox(-0.348f, -0.274f, -0.284f, -0.194f, 0.063f, 0.070f, bevel = 0.0016f)
        beveledBox(-0.348f, -0.274f, -0.396f, -0.294f, 0.063f, 0.070f, bevel = 0.0016f)
        // Lower cooling louver slats on cash-stacker door
        for (k in 0 until 4) {
            val ly = -0.384f + k * 0.011f
            beveledBox(-0.340f, -0.282f, ly - 0.0022f, ly + 0.0022f, 0.068f, 0.073f, bevel = 0.0006f)
        }
    }

    fun buildParlorSandChromeMesh(engine: Engine): MeshData =
        buildParlorSandChromeRaw().upload(engine)

    internal fun buildParlorSandChromeRaw(): RawMesh = rawMesh {
        // 27e. Machined stainless-chrome trim bezel framing the bill-acceptor mouth (y in [0.125, 0.215])
        val billOuter = listOf(
            V2(-0.350f, 0.125f),
            V2(-0.274f, 0.125f),
            V2(-0.274f, 0.215f),
            V2(-0.350f, 0.215f)
        )
        val billInner = listOf(
            V2(-0.344f, 0.131f),
            V2(-0.280f, 0.131f),
            V2(-0.280f, 0.209f),
            V2(-0.344f, 0.209f)
        )
        chamferedFrameBezel(billOuter, billInner, zBack = 0.0830f, zWallTop = 0.0885f, zCrown = 0.0908f, zInnerLip = 0.0865f)
        // Machined horizontal chrome bill-feed throat lips & internal stainless feed roller
        beveledBox(-0.344f, -0.280f, 0.181f, 0.186f, 0.074f, 0.0885f, bevel = 0.0009f)
        beveledBox(-0.344f, -0.280f, 0.154f, 0.159f, 0.074f, 0.0885f, bevel = 0.0009f)
        cylinderX(cy = 0.170f, cz = 0.068f, xMin = -0.341f, xMax = -0.283f, r = 0.0032f, segments = 16)

        // 27f. Machined stainless-chrome IC card throat lips & surround bezel (y in [0.008, 0.080])
        val icOuter = listOf(
            V2(-0.347f, 0.008f),
            V2(-0.277f, 0.008f),
            V2(-0.277f, 0.080f),
            V2(-0.347f, 0.080f)
        )
        val icInner = listOf(
            V2(-0.341f, 0.014f),
            V2(-0.283f, 0.014f),
            V2(-0.283f, 0.074f),
            V2(-0.341f, 0.074f)
        )
        chamferedFrameBezel(icOuter, icInner, zBack = 0.0815f, zWallTop = 0.0868f, zCrown = 0.0890f, zInnerLip = 0.0850f)
        // Upper & lower polished card-guide throat lips framing y in [0.037, 0.051]
        beveledBox(-0.341f, -0.283f, 0.0515f, 0.0560f, 0.074f, 0.0888f, bevel = 0.0009f)
        beveledBox(-0.341f, -0.283f, 0.0320f, 0.0365f, 0.074f, 0.0888f, bevel = 0.0009f)

        // 27g. Button collars for 玉貸し & 返却 + USB port chrome trim + staff-call collar + cash-box key lock
        val lendOuter = listOf(
            V2(-0.345f, -0.071f),
            V2(-0.279f, -0.071f),
            V2(-0.279f, -0.017f),
            V2(-0.345f, -0.017f)
        )
        val lendInner = listOf(
            V2(-0.340f, -0.066f),
            V2(-0.284f, -0.066f),
            V2(-0.284f, -0.022f),
            V2(-0.340f, -0.022f)
        )
        chamferedFrameBezel(lendOuter, lendInner, zBack = 0.0800f, zWallTop = 0.0850f, zCrown = 0.0870f, zInnerLip = 0.0840f)

        val retOuter = listOf(
            V2(-0.341f, -0.121f),
            V2(-0.283f, -0.121f),
            V2(-0.283f, -0.075f),
            V2(-0.341f, -0.075f)
        )
        val retInner = listOf(
            V2(-0.336f, -0.116f),
            V2(-0.288f, -0.116f),
            V2(-0.288f, -0.080f),
            V2(-0.336f, -0.080f)
        )
        chamferedFrameBezel(retOuter, retInner, zBack = 0.0760f, zWallTop = 0.0820f, zCrown = 0.0842f, zInnerLip = 0.0810f)

        // USB-A receptacle stainless trim collar
        val usbOuter = listOf(
            V2(-0.326f, -0.159f),
            V2(-0.298f, -0.159f),
            V2(-0.298f, -0.141f),
            V2(-0.326f, -0.141f)
        )
        val usbInner = listOf(
            V2(-0.322f, -0.155f),
            V2(-0.302f, -0.155f),
            V2(-0.302f, -0.145f),
            V2(-0.322f, -0.145f)
        )
        chamferedFrameBezel(usbOuter, usbInner, zBack = 0.0725f, zWallTop = 0.0772f, zCrown = 0.0792f, zInnerLip = 0.0762f)

        // Top staff-call bezel collar & lower cash-stacker tubular key lock
        val callOuter = listOf(
            V2(-0.342f, 0.388f),
            V2(-0.282f, 0.388f),
            V2(-0.282f, 0.437f),
            V2(-0.342f, 0.437f)
        )
        val callInner = listOf(
            V2(-0.336f, 0.394f),
            V2(-0.288f, 0.394f),
            V2(-0.288f, 0.431f),
            V2(-0.336f, 0.431f)
        )
        chamferedFrameBezel(callOuter, callInner, zBack = 0.0700f, zWallTop = 0.0748f, zCrown = 0.0770f, zInnerLip = 0.0740f)
        boss(V3(-0.312f, -0.238f, 0f), r = 0.0086f, low = 0.067f, high = 0.0745f, sides = 24, bevel = 0.25f)
        boss(V3(-0.312f, -0.238f, 0f), r = 0.0046f, low = 0.072f, high = 0.0768f, sides = 16, bevel = 0.25f)

        // 27h. Curved stainless-steel ball dispenser chute nozzle (玉払出ノズル)
        //      Anchors cleanly into the Sand body at (-0.270, -0.165, 0.082) and arches forward
        //      and slightly downward to (-0.232, -0.195, 0.126), clearing cabinet white armor
        //      (z <= 0.040 at x <= -0.232) by > 35 mm and terminating cleanly beside upper tray left entrance!
        // Turned stainless anchor collar mounted onto the Sand exit bolster
        boss(V3(-0.270f, -0.165f, 0f), r = 0.0135f, low = 0.0740f, high = 0.0845f, sides = 24, bevel = 0.22f)

        // 14-station curved watertight open-top stainless steel U-channel ball delivery spout
        val chuteSteps = 14
        val spine = Array(chuteSteps + 1) { i ->
            val t = i.toFloat() / chuteSteps
            val x = -0.270f + 0.038f * t
            val y = -0.165f - 0.030f * t.pow(1.30f) + 0.0038f * sin(t * PI.toFloat())
            val z = 0.082f + 0.044f * t.pow(0.86f)
            V3(x, y, z)
        }

        // Concave U-channel cross-section in local (right, up) plane, strictly CCW so outward normals point away from metal!
        val outerHalfW = 0.0096f
        val innerHalfW = 0.0074f
        val outerBotY = -0.0086f
        val innerBotY = -0.0064f
        val rimTopY = 0.0052f
        val uProfile2D = listOf(
            V2(-outerHalfW * 0.62f, outerBotY),
            V2(outerHalfW * 0.62f, outerBotY),
            V2(outerHalfW, outerBotY + 0.0034f),
            V2(outerHalfW, rimTopY),
            V2(innerHalfW, rimTopY),
            V2(innerHalfW, innerBotY + 0.0026f),
            V2(innerHalfW * 0.56f, innerBotY),
            V2(-innerHalfW * 0.56f, innerBotY),
            V2(-innerHalfW, innerBotY + 0.0026f),
            V2(-innerHalfW, rimTopY),
            V2(-outerHalfW, rimTopY),
            V2(-outerHalfW, outerBotY + 0.0034f)
        )
        val nProf = uProfile2D.size
        val rings = Array(chuteSteps + 1) { i ->
            val c = spine[i]
            val prev = spine[max(0, i - 1)]
            val next = spine[min(chuteSteps, i + 1)]
            val fwd = (next - prev).unit()
            val right = fwd.cross(V3(0f, 1f, 0f)).unit()
            val up = right.cross(fwd).unit()
            val t = i.toFloat() / chuteSteps
            // Subtle spout flare at exit lip for authentic stamped stainless spout silhouette
            val flare = 1.0f + 0.10f * smoothstep(0.75f, 1.0f, t)
            Array(nProf) { p ->
                val pt2 = uProfile2D[p]
                c + right * (pt2.x * flare) + up * (pt2.y * flare)
            }
        }
        for (i in 0 until chuteSteps) {
            val rA = rings[i]
            val rB = rings[i + 1]
            val u0 = i.toFloat() / chuteSteps
            val u1 = (i + 1).toFloat() / chuteSteps
            for (p in 0 until nProf) {
                val q = (p + 1) % nProf
                facetQuad(rA[p], rA[q], rB[q], rB[p], u0, p.toFloat() / nProf, u1, (p + 1).toFloat() / nProf)
            }
        }
        // Watertight ear-clipped end caps at chute root (-fwd) and delivery lip (+fwd)
        val capTris = earClipTriangulate(uProfile2D)
        val rootRing = rings[0]
        val tipRing = rings[chuteSteps]
        for (k in capTris.indices step 3) {
            val a = capTris[k]
            val b = capTris[k + 1]
            val c = capTris[k + 2]
            facetTri(rootRing[a], rootRing[c], rootRing[b], 0f, 0.5f)
            facetTri(tipRing[a], tipRing[b], tipRing[c], 1f, 0.5f)
        }
    }

    fun buildParlorSandLedMesh(engine: Engine): MeshData =
        buildParlorSandLedRaw().upload(engine)

    internal fun buildParlorSandLedRaw(): RawMesh = rawMesh {
        // 27i. Bill-acceptor throat arrow indicators (3 glowing upward-pointing chevrons on the intake ramp)
        for (k in 0 until 3) {
            val cy = 0.100f + k * 0.0085f
            val arrowPoly = listOf(
                V2(-0.324f, cy - 0.0024f),
                V2(-0.312f, cy + 0.0026f),
                V2(-0.300f, cy - 0.0024f),
                V2(-0.304f, cy - 0.0038f),
                V2(-0.312f, cy - 0.0002f),
                V2(-0.320f, cy - 0.0038f)
            )
            extrudeBeveledPoly(arrowPoly, zBack = 0.0865f, zFront = 0.0908f, bevelXY = 0.0004f, bevelZ = 0.0007f)
        }
        // Glowing bill-throat upper slit bar
        beveledBox(-0.340f, -0.284f, 0.194f, 0.200f, 0.0845f, 0.0905f, bevel = 0.0010f)

        // 27j. IC card reader surround illuminated halo ring (4 crisp LED bars)
        beveledBox(-0.343f, -0.281f, 0.068f, 0.073f, 0.0845f, 0.0900f, bevel = 0.0010f)
        beveledBox(-0.343f, -0.281f, 0.015f, 0.020f, 0.0845f, 0.0900f, bevel = 0.0010f)
        beveledBox(-0.344f, -0.339f, 0.020f, 0.068f, 0.0845f, 0.0900f, bevel = 0.0009f)
        beveledBox(-0.285f, -0.280f, 0.020f, 0.068f, 0.0845f, 0.0900f, bevel = 0.0009f)

        // 27k. 玉貸し (Ball Dispense) button perimeter halo
        beveledBox(-0.343f, -0.281f, -0.021f, -0.017f, 0.0835f, 0.0890f, bevel = 0.0009f)
        beveledBox(-0.343f, -0.281f, -0.071f, -0.067f, 0.0835f, 0.0890f, bevel = 0.0009f)
        beveledBox(-0.344f, -0.340f, -0.067f, -0.021f, 0.0835f, 0.0890f, bevel = 0.0009f)
        beveledBox(-0.284f, -0.280f, -0.067f, -0.021f, 0.0835f, 0.0890f, bevel = 0.0009f)

        // 27l. Vertical edge light bar running down the outer left spine of the Sand column (x ≈ -0.356)
        beveledBox(-0.3595f, -0.3545f, -0.370f, 0.525f, 0.044f, 0.052f, bevel = 0.0012f)

        // 27m. Top staff-call lamp beacon dome & crown indicator strip (y ≈ 0.415)
        ovalDome(
            cx = -0.312f,
            cy = 0.4125f,
            rx = 0.0175f,
            ry = 0.0125f,
            zBack = 0.0735f,
            zShoulder = 0.0768f,
            zPeak = 0.0835f,
            segments = 24,
            domeSteps = 5
        )
        beveledBox(-0.344f, -0.280f, 0.528f, 0.540f, 0.056f, 0.067f, bevel = 0.0014f)
    }

    // -------------------------------------------------------------------------
    // 28. Animated 3D Paper Banknote & 3D IC Smart-Card (Centered at Local Origin 0,0,0)
    //     Banknote: width=0.062m (X), height=0.072m (Y), thickness=0.0014m (Z)
    //     IC Card:  width=0.054m (X), thickness=0.0018m (Y), depth=0.082m (Z)
    // -------------------------------------------------------------------------

    fun buildParlorAnimatedBillMesh(engine: Engine): MeshData =
        buildParlorAnimatedBillRaw().upload(engine)

    internal fun buildParlorAnimatedBillRaw(): RawMesh = rawMesh {
        // Crisp thin rectangular 3D paper banknote centered at (0, 0, 0):
        // x in [-0.0310, +0.0310] (0.062m), y in [-0.0360, +0.0360] (0.072m), z in [-0.0007, +0.0007] (0.0014m)
        beveledBox(-0.0310f, 0.0310f, -0.0360f, 0.0360f, -0.00050f, 0.00050f, bevel = 0.00018f)

        // Raised micro-embossed front/back banknote guilloche security border & holographic central oval seal
        // staying strictly within z in [-0.00070, +0.00070]
        val outerBorder = listOf(
            V2(-0.0275f, -0.0325f),
            V2(0.0275f, -0.0325f),
            V2(0.0275f, 0.0325f),
            V2(-0.0275f, 0.0325f)
        )
        val innerBorder = listOf(
            V2(-0.0252f, -0.0302f),
            V2(0.0252f, -0.0302f),
            V2(0.0252f, 0.0302f),
            V2(-0.0252f, 0.0302f)
        )
        chamferedFrameBezel(outerBorder, innerBorder, zBack = 0.00042f, zWallTop = 0.00056f, zCrown = 0.00068f, zInnerLip = 0.00054f)
        ovalDome(
            cx = 0f,
            cy = 0.002f,
            rx = 0.0115f,
            ry = 0.0155f,
            zBack = 0.00040f,
            zShoulder = 0.00054f,
            zPeak = 0.00070f,
            segments = 20,
            domeSteps = 3
        )
        // Rear micro-embossed security stripe grounding back face at -0.00070m
        beveledBox(-0.0240f, 0.0240f, -0.0060f, 0.0060f, -0.00070f, -0.00042f, bevel = 0.00010f)
    }

    fun buildParlorAnimatedIcCardMesh(engine: Engine): MeshData =
        buildParlorAnimatedIcCardRaw().upload(engine)

    internal fun buildParlorAnimatedIcCardRaw(): RawMesh = rawMesh {
        // Rounded/beveled ISO-ID1 thin 3D IC smart-card centered at (0, 0, 0):
        // width=0.054m (X in [-0.027, +0.027]), thickness=0.0018m (Y in [-0.0009, +0.0009]), depth=0.082m (Z in [-0.041, +0.041])
        val hx = 0.0270f
        val hz = 0.0410f
        val cr = 0.0034f
        val arcSegs = 5
        val roundedXZ = buildList {
            // 4 rounded corners in XZ plane
            val corners = arrayOf(
                Triple(hx - cr, hz - cr, 0.0),
                Triple(-(hx - cr), hz - cr, PI * 0.5),
                Triple(-(hx - cr), -(hz - cr), PI),
                Triple(hx - cr, -(hz - cr), PI * 1.5)
            )
            for ((cx, cz, startAng) in corners) {
                for (s in 0..arcSegs) {
                    val a = startAng + (PI * 0.5) * s / arcSegs
                    add(V2(cx + cos(a).toFloat() * cr, cz + sin(a).toFloat() * cr))
                }
            }
        }
        extrudeBeveledPolyY(
            rawPtsXZ = roundedXZ,
            yMin = -0.00072f,
            yMax = 0.00072f,
            bevelXZ = 0.00028f,
            bevelY = 0.00024f
        )

        // Raised micro-embossed EMV smart-chip pad on top (+Y) face peaking at exact y = +0.00090m
        beveledBox(-0.0175f, -0.0055f, 0.00060f, 0.00090f, -0.0185f, -0.0075f, bevel = 0.00012f)
        // Embossed insertion direction chevron near leading (-Z) card edge
        val arrowXZ = listOf(
            V2(-0.0075f, -0.0265f),
            V2(0.0000f, -0.0345f),
            V2(0.0075f, -0.0265f),
            V2(0.0040f, -0.0265f),
            V2(0.0000f, -0.0308f),
            V2(-0.0040f, -0.0265f)
        )
        extrudeBeveledPolyY(arrowXZ, yMin = 0.00060f, yMax = 0.00086f, bevelXZ = 0.00012f, bevelY = 0.00008f)
        // Rear magnetic stripe micro-relief on bottom (-Y) face reaching exact y = -0.00090m
        beveledBox(0.0105f, 0.0215f, -0.00090f, -0.00060f, -0.0385f, 0.0385f, bevel = 0.00010f)
    }

    // -------------------------------------------------------------------------
    // 29. Full Surrounding Tokyo Parlor Island Architecture (x in [-1.12, +1.12])
    //     - Walnut Island Counter Desk w/ real recessed cup-holder pocket & coaster tray
    //     - Japanese Canned Coffee sitting neatly in left counter cup holder
    //     - Smoked Acrylic Inter-Seat Privacy Divider Panels (分煙ボード)
    //     - Flanking Left/Right Neighbor Cabinets, Overhead Canopy & Hall Plinths
    //     - Ambient Neighbor & Overhead Canopy / Under-Counter LED Strips
    // -------------------------------------------------------------------------

    fun buildParlorWalnutCounterMesh(engine: Engine): MeshData =
        buildParlorWalnutCounterRaw().upload(engine)

    internal fun buildParlorWalnutCounterRaw(): RawMesh = rawMesh {
        // 29a. Continuous luxury dark-walnut counter slab (x in [-1.12, +1.12], y in [-0.468, -0.412], z in [-0.070, +0.255])
        // Split cleanly around the REAL recessed circular cup-holder pocket at (x = -0.312, z = +0.182, r = 0.0315m)!
        val cupCx = -0.312f
        val cupCz = 0.182f
        val tileHalf = 0.042f // x in [-0.354, -0.270], z in [+0.140, +0.224]

        // Left slab wing (x in [-1.12, -0.353]) & Right slab wing (x in [-0.271, +1.12])
        beveledBox(-1.120f, cupCx - tileHalf + 0.001f, -0.468f, -0.412f, -0.070f, 0.236f, bevel = 0.0022f)
        beveledBox(cupCx + tileHalf - 0.001f, 1.120f, -0.468f, -0.412f, -0.070f, 0.236f, bevel = 0.0022f)
        // Rear & front bridge segments inside cup-holder column x in [-0.354, -0.270] (non-coincident vertical seams!)
        beveledBox(cupCx - tileHalf, cupCx + tileHalf, -0.4675f, -0.4122f, -0.0695f, cupCz - tileHalf + 0.001f, bevel = 0.0016f)
        beveledBox(cupCx - tileHalf, cupCx + tileHalf, -0.4675f, -0.4122f, cupCz + tileHalf - 0.001f, 0.2355f, bevel = 0.0016f)

        // Solid counter floor directly underneath the recessed cup-holder pocket (y in [-0.4678, -0.433], 1 mm clear of can bottom -0.432!)
        beveledBox(cupCx - tileHalf - 0.0005f, cupCx + tileHalf + 0.0005f, -0.4678f, -0.4332f, cupCz - tileHalf - 0.0005f, cupCz + tileHalf + 0.0005f, bevel = 0.0012f)
        // Watertight annular polar-to-rect walnut top tile framing the real circular cup-holder bore (r = 0.0315m)!
        polarRectShellY(
            cx = cupCx,
            cz = cupCz,
            rInner = 0.0315f,
            xMin = cupCx - tileHalf,
            xMax = cupCx + tileHalf,
            zMin = cupCz - tileHalf,
            zMax = cupCz + tileHalf,
            yBot = -0.4330f,
            yTop = -0.4120f,
            segments = 48,
            radialSteps = 3
        )
        // Stepped recessed cup-holder collar bezel rim lining the hole (rInner = 0.0300m, rOuter = 0.0365m)
        latheY(
            segments = 48,
            center = V3(cupCx, 0f, cupCz),
            rings = listOf(
                CabRing(0.0300f, -0.4334f, 0f, -1f),
                CabRing(0.0322f, -0.4334f, 0f, -1f),
                CabRing(0.0322f, -0.4140f, 1f, 0f),
                CabRing(0.0365f, -0.4140f, 0f, -1f),
                CabRing(0.0365f, -0.4112f, 1f, 0f),
                CabRing(0.0352f, -0.4102f, 0.55f, 0.83f),
                CabRing(0.0312f, -0.4102f, 0f, 1f),
                CabRing(0.0300f, -0.4114f, -0.71f, 0.71f),
                CabRing(0.0300f, -0.4334f, -1f, 0f)
            )
        )

        // 29b. Bullnose beveled ergonomic front armrest edge spanning full width x in [-1.12, +1.12], z in [+0.232, +0.255]
        val bullnosePtsYZ = listOf(
            V2(-0.4680f, 0.2320f),
            V2(-0.4680f, 0.2440f),
            V2(-0.4635f, 0.2512f),
            V2(-0.4545f, 0.2546f),
            V2(-0.4400f, 0.2550f),
            V2(-0.4255f, 0.2546f),
            V2(-0.4165f, 0.2512f),
            V2(-0.4120f, 0.2440f),
            V2(-0.4120f, 0.2320f)
        )
        extrudeBeveledPolyX(bullnosePtsYZ, xMin = -1.120f, xMax = 1.120f, bevelYZ = 0.0012f, bevelX = 0.0030f)

        // 29c. Recessed right-side personal coaster tray on the player desk (x in [+0.218, +0.312], z in [+0.146, +0.222])
        // Non-overlapping corner trim rails so zero edges coincide
        beveledBox(0.218f, 0.312f, -0.413f, -0.4092f, 0.146f, 0.153f, bevel = 0.0010f)
        beveledBox(0.218f, 0.312f, -0.413f, -0.4092f, 0.215f, 0.222f, bevel = 0.0010f)
        beveledBox(0.2185f, 0.2255f, -0.4128f, -0.4094f, 0.1525f, 0.2155f, bevel = 0.0009f)
        beveledBox(0.3045f, 0.3115f, -0.4128f, -0.4094f, 0.1525f, 0.2155f, bevel = 0.0009f)

        // 29d. Under-counter structural leg apron, cantilevered pilasters & floor kick-plate down to y = -0.780m
        // Full-width recessed vertical knee-panel bulkhead
        beveledBox(-1.119f, 1.119f, -0.780f, -0.4675f, -0.0695f, 0.068f, bevel = 0.0025f)
        // Stepped under-counter horizontal fascia support beam
        beveledBox(-1.118f, 1.118f, -0.514f, -0.4672f, 0.062f, 0.172f, bevel = 0.0024f)
        // 4 Swept architectural walnut leg pilasters dividing the parlor seats down to floor y = -0.780m
        val pilasterPtsYZ = listOf(
            V2(-0.7795f, 0.060f),
            V2(-0.7795f, 0.118f),
            V2(-0.5600f, 0.165f),
            V2(-0.4675f, 0.208f),
            V2(-0.4675f, 0.060f)
        )
        for (px in floatArrayOf(-1.085f, -0.367f, 0.323f, 1.085f)) {
            extrudeBeveledPolyX(pilasterPtsYZ, xMin = px - 0.022f, xMax = px + 0.022f, bevelYZ = 0.0025f, bevelX = 0.0025f)
        }
        // Continuous floor toe-kick baseboard plinth (y in [-0.780, -0.728])
        beveledBox(-1.118f, 1.118f, -0.7798f, -0.728f, -0.0685f, 0.105f, bevel = 0.0022f)
    }

    fun buildParlorBeverageCanMesh(engine: Engine): MeshData =
        buildParlorBeverageCanRaw().upload(engine)

    internal fun buildParlorBeverageCanRaw(): RawMesh = rawMesh {
        // 29e. Sculpted 3D Japanese canned coffee / parlor drink can seated in left counter cup holder:
        //      center (x = -0.312, z = +0.182), bottom y = -0.4320, top y = -0.3160, radius = 0.0265m!
        val cx = -0.312f
        val cz = 0.182f
        val profile = listOf(
            // Concave aluminum domed base & rolled bottom chime
            CabRing(0.0000f, -0.4288f, 0f, -1f),
            CabRing(0.0155f, -0.4294f, -0.18f, -0.98f),
            CabRing(0.0195f, -0.4316f, -0.60f, -0.80f),
            CabRing(0.0222f, -0.4320f, 0f, -1f),
            CabRing(0.0234f, -0.4314f, 0.65f, -0.76f),
            // Tapered lower heel rising to full 53mm diameter cylindrical aluminum body
            CabRing(0.0265f, -0.4242f, 0.96f, -0.28f),
            CabRing(0.0265f, -0.3980f, 1f, 0f),
            // Subtle tactile Japanese canned coffee bead rings
            CabRing(0.0261f, -0.3965f, 1f, 0f),
            CabRing(0.0265f, -0.3950f, 1f, 0f),
            CabRing(0.0265f, -0.3335f, 1f, 0f),
            // Tapered brushed-aluminum upper neck cone
            CabRing(0.0258f, -0.3292f, 0.92f, 0.39f),
            CabRing(0.0238f, -0.3210f, 0.94f, 0.34f),
            // Rolled double-seam top rim peaking at exact y = -0.3160m
            CabRing(0.0246f, -0.3186f, 0.96f, 0.28f),
            CabRing(0.0244f, -0.3166f, 0.65f, 0.76f),
            CabRing(0.0233f, -0.3160f, 0f, 1f),
            CabRing(0.0222f, -0.3168f, -0.71f, 0.71f),
            // Recessed top lid deck
            CabRing(0.0216f, -0.3198f, -1f, 0f),
            CabRing(0.0205f, -0.3202f, 0f, 1f),
            CabRing(0.0000f, -0.3202f, 0f, 1f)
        )
        latheY(segments = 48, center = V3(cx, 0f, cz), rings = profile)

        // 29f. Sculpted Stay-On Aluminum Pull-Tab Relief & Rivet on Recessed Lid Deck (y <= -0.3172m)
        // Central stamped aluminum rivet stud
        cylinderY(cx = cx, cz = cz, yMin = -0.3204f, yMax = -0.3180f, r = 0.0022f, segments = 16)
        // Scored teardrop drink opening rim boss ahead of rivet (+Z side)
        val mouthXZ = List(16) { i ->
            val a = 2.0 * PI * i / 16
            V2(cx + cos(a).toFloat() * 0.0058f, cz + 0.0092f + sin(a).toFloat() * 0.0072f)
        }
        extrudeBeveledPolyY(mouthXZ, yMin = -0.3204f, yMax = -0.3193f, bevelXZ = 0.0004f, bevelY = 0.0002f)
        // Sculpted stay-on pull-tab body with finger-lift tail (-Z side)
        val tabXZ = listOf(
            V2(cx - 0.0046f, cz + 0.0052f),
            V2(cx + 0.0046f, cz + 0.0052f),
            V2(cx + 0.0058f, cz - 0.0055f),
            V2(cx + 0.0048f, cz - 0.0148f),
            V2(cx - 0.0048f, cz - 0.0148f),
            V2(cx - 0.0058f, cz - 0.0055f)
        )
        extrudeBeveledPolyY(tabXZ, yMin = -0.3194f, yMax = -0.3176f, bevelXZ = 0.0005f, bevelY = 0.0003f)
        // Slight raised finger-pull lip at rear edge of pull-tab
        beveledBox(cx - 0.0042f, cx + 0.0042f, -0.3182f, -0.3170f, cz - 0.0145f, cz - 0.0110f, bevel = 0.0004f)
    }

    fun buildParlorAcrylicPartitionsMesh(engine: Engine): MeshData =
        buildParlorAcrylicPartitionsRaw().upload(engine)

    internal fun buildParlorAcrylicPartitionsRaw(): RawMesh = rawMesh {
        // 29g. Real smoked-glass/acrylic inter-seat privacy divider panels (分煙ボード)
        //      Left:  x in [-0.372, -0.362] (clears Sand unit x = -0.358 & counter cup holder)
        //      Right: x in [+0.318, +0.328] (clears main cabinet x = +0.264 & rotary handle)
        //      Height: y in [-0.412, +0.585], projecting cleanly to z = +0.188m with ergonomic swept front curve!
        val yMin = -0.412f
        val yMax = 0.585f
        val zBack = -0.056f
        val curveSteps = 20

        val contourYZ = buildList {
            // Straight rear mounting edge anchored flush along island stanchion
            add(V2(yMin, zBack))
            // Smooth swept ergonomic front curve from counter seat (z=0.145) peaking at chest/playfield (z=0.188)
            // and sweeping back cleanly under overhead canopy (z=0.088)
            for (i in 0..curveSteps) {
                val t = i.toFloat() / curveSteps
                val y = yMin + (yMax - yMin) * t
                val zFront = when {
                    t < 0.25f -> {
                        val u = t / 0.25f
                        0.144f + (0.188f - 0.144f) * sin(u * PI * 0.5).toFloat()
                    }
                    t <= 0.72f -> 0.188f
                    else -> {
                        val u = (t - 0.72f) / 0.28f
                        0.188f - (0.188f - 0.088f) * (1f - cos(u * PI * 0.5).toFloat())
                    }
                }
                add(V2(y, zFront))
            }
            add(V2(yMax, zBack))
        }

        // Left smoked acrylic privacy panel (x in [-0.372, -0.362])
        extrudeBeveledPolyX(contourYZ, xMin = -0.372f, xMax = -0.362f, bevelYZ = 0.0014f, bevelX = 0.0012f)
        // Right smoked acrylic privacy panel (x in [+0.318, +0.328])
        extrudeBeveledPolyX(contourYZ, xMin = 0.318f, xMax = 0.328f, bevelYZ = 0.0014f, bevelX = 0.0012f)
    }

    fun buildParlorNeighborCabinetsMesh(engine: Engine): MeshData =
        buildParlorNeighborCabinetsRaw().upload(engine)

    internal fun buildParlorNeighborCabinetsRaw(): RawMesh = rawMesh {
        // 29h. Flanking Neighbor Pachinko Cabinets along the same island row:
        //      Left neighbor centered at x = -0.685m; Right neighbor centered at x = +0.635m
        for (cx in floatArrayOf(-0.685f, 0.635f)) {
            // Full-height dark anodized neighbor cabinet rear enclosure
            beveledBox(cx - 0.256f, cx + 0.256f, -0.410f, 0.575f, -0.070f, 0.018f, bevel = 0.0035f)

            // Upper circular playfield portal bezel housing (real recessed circular cutout around r = 0.205m!)
            polarRectShell(
                cx = cx,
                cy = PORTAL_CY,
                rInner = 0.205f,
                xMin = cx - 0.256f,
                xMax = cx + 0.256f,
                yMin = 0.028f,
                yMax = 0.562f,
                segments = 48,
                radialSteps = 3,
                zBackFn = { _, _ -> 0.014f },
                zFrontFn = { frac, _ -> 0.054f - 0.008f * frac * frac },
                smoothFront = true,
                smoothInnerWall = true
            )
            // Turned circular portal outer trim ring + recessed playfield interior LCD relief
            lathe(
                segments = 48,
                center = V3(cx, PORTAL_CY, 0f),
                rings = listOf(
                    CabRing(0.204f, 0.020f, -1f, 0f),
                    CabRing(0.214f, 0.020f, 0f, -1f),
                    CabRing(0.216f, 0.052f, 1f, 0f),
                    CabRing(0.212f, 0.058f, 0.55f, 0.83f),
                    CabRing(0.206f, 0.058f, 0f, 1f),
                    CabRing(0.204f, 0.052f, -1f, 0f),
                    CabRing(0.204f, 0.020f, -1f, 0f)
                )
            )
            // Recessed center LCD & top speaker crown relief inside neighbor cabinet
            beveledBox(cx - 0.095f, cx + 0.095f, 0.220f, 0.415f, 0.014f, 0.026f, bevel = 0.0020f)
            beveledBox(cx - 0.165f, cx + 0.165f, 0.525f, 0.578f, 0.022f, 0.068f, bevel = 0.0032f)

            // Neighbor lower curved armor console, PUSH pedestal boss & rotary handle silhouette
            beveledBox(cx - 0.254f, cx + 0.254f, -0.194f, 0.028f, 0.018f, 0.062f, bevel = 0.0035f)
            boss(V3(cx, PUSH_CY, 0f), r = 0.052f, low = 0.056f, high = 0.096f, sides = 24, bevel = 0.20f)
            boss(V3(cx + HANDLE_CX, HANDLE_CY, 0f), r = 0.044f, low = 0.056f, high = 0.094f, sides = 24, bevel = 0.22f)

            // Neighbor upper ball tray (上皿) & lower ball tray fascia (下皿)
            beveledBox(cx - 0.202f, cx + 0.202f, -0.242f, -0.198f, 0.025f, 0.116f, bevel = 0.0035f)
            beveledBox(cx - 0.254f, cx + 0.254f, -0.406f, -0.248f, 0.018f, 0.058f, bevel = 0.0032f)
            beveledBox(cx - 0.142f, cx + 0.142f, -0.362f, -0.275f, 0.054f, 0.092f, bevel = 0.0032f)
        }

        // Flanking inter-machine stanchion columns & end-of-island architectural piers (seamless row x in [-1.12, +1.12])
        beveledBox(-1.120f, -0.941f, -0.410f, 0.587f, -0.072f, 0.072f, bevel = 0.0035f)
        beveledBox(-0.429f, -0.374f, -0.410f, 0.587f, -0.070f, 0.056f, bevel = 0.0028f)
        beveledBox(0.330f, 0.379f, -0.410f, 0.587f, -0.070f, 0.056f, bevel = 0.0028f)
        beveledBox(0.891f, 1.120f, -0.410f, 0.587f, -0.072f, 0.072f, bevel = 0.0035f)

        // 29i. Continuous Overhead Parlor Island Header Canopy (x in [-1.12, +1.12], y in [0.588, 0.720], z in [-0.075, +0.085])
        beveledBox(-1.120f, 1.120f, 0.588f, 0.720f, -0.075f, 0.056f, bevel = 0.0035f)
        // Stepped forward-projecting architectural header cornice visor
        beveledBox(-1.119f, 1.119f, 0.648f, 0.719f, 0.050f, 0.085f, bevel = 0.0030f)
        // Recessed soffit divider ribs framing each seat bay cleanly
        for (rx in floatArrayOf(-1.040f, -0.367f, 0.323f, 1.040f)) {
            beveledBox(rx - 0.014f, rx + 0.014f, 0.5885f, 0.652f, 0.044f, 0.082f, bevel = 0.0018f)
        }
        // Overhead recessed seat number plinths (center No. 777 mount + flanking neighbor data-lamp mounts)
        for (px in floatArrayOf(-0.685f, 0.000f, 0.635f)) {
            beveledBox(px - 0.145f, px + 0.145f, 0.594f, 0.692f, 0.052f, 0.082f, bevel = 0.0026f)
            // Recessed seat-plate inner trim frame
            beveledBox(px - 0.118f, px + 0.118f, 0.606f, 0.678f, 0.078f, 0.086f, bevel = 0.0016f)
        }

        // 29j. Distant Tokyo Parlor Hall Floor, Back-Island Wall & Ceiling Soffit Plinths
        //      (strictly clear of all camera presets while eliminating any floating black void!)
        // Rear continuous parlor island back-wall bulkhead (strictly z <= -0.076)
        beveledBox(-1.460f, 1.460f, -0.785f, 0.980f, -0.155f, -0.076f, bevel = 0.0040f)
        // Continuous parlor aisle carpeted floor slab extending cleanly under the player seat (y <= -0.780)
        beveledBox(-1.458f, 1.458f, -0.825f, -0.780f, -0.153f, 0.920f, bevel = 0.0040f)
        // Overhead parlor ceiling soffit & acoustic coffer beams (y >= +0.920)
        beveledBox(-1.458f, 1.458f, 0.920f, 0.978f, -0.153f, 0.640f, bevel = 0.0040f)
        beveledBox(-1.118f, 1.118f, 0.721f, 0.922f, -0.110f, 0.020f, bevel = 0.0040f)
        // Far-left & far-right hall aisle end-wall architectural pilasters (|x| >= 1.38)
        beveledBox(-1.456f, -1.380f, -0.779f, 0.919f, -0.151f, 0.440f, bevel = 0.0040f)
        beveledBox(1.380f, 1.456f, -0.779f, 0.919f, -0.151f, 0.440f, bevel = 0.0040f)
    }

    fun buildParlorNeighborLedsMesh(engine: Engine): MeshData =
        buildParlorNeighborLedsRaw().upload(engine)

    internal fun buildParlorNeighborLedsRaw(): RawMesh = rawMesh {
        // 29k. Ambient LED accent trims on Left (-0.685) & Right (+0.635) neighbor cabinets
        for (cx in floatArrayOf(-0.685f, 0.635f)) {
            // Subtle circular playfield portal rim glow ring
            arc(
                center = V2(cx, PORTAL_CY),
                radius = 0.209f,
                width = 0.0024f,
                low = 0.0545f,
                high = 0.0605f,
                fromDeg = 0f,
                toDeg = 360f,
                segments = 48
            )
            // Twin flanking vertical side-pillar neon accent bars
            for (side in listOf(-1f, 1f)) {
                beveledBox(
                    cx + side * 0.244f - 0.0042f,
                    cx + side * 0.244f + 0.0042f,
                    0.055f,
                    0.515f,
                    0.050f,
                    0.058f,
                    bevel = 0.0012f
                )
                // Diagonal lower-wing ambient LED accent bar
                sweep(
                    listOf(
                        CabCut(V2(cx + side * 0.072f, -0.064f), 0.0046f, 0.95f),
                        CabCut(V2(cx + side * 0.228f, -0.006f), 0.0040f, 0.90f)
                    ),
                    low = 0.060f,
                    high = 0.068f,
                    bevel = 0.36f
                )
            }
            // Neighbor PUSH console subtle halo ring
            arc(
                center = V2(cx, PUSH_CY),
                radius = 0.052f,
                width = 0.0026f,
                low = 0.088f,
                high = 0.095f,
                fromDeg = 0f,
                toDeg = 360f,
                segments = 28
            )
        }

        // Overhead seat-number plinth beacon strips (left neighbor, center No. 777, right neighbor)
        for (px in floatArrayOf(-0.685f, 0.000f, 0.635f)) {
            beveledBox(px - 0.128f, px + 0.128f, 0.683f, 0.693f, 0.078f, 0.088f, bevel = 0.0014f)
        }

        // 29l. Warm overhead island canopy downlight lens strips (segmented across all 3 seat bays)
        beveledBox(-0.960f, -0.410f, 0.640f, 0.648f, 0.056f, 0.078f, bevel = 0.0014f)
        beveledBox(-0.300f, 0.290f, 0.640f, 0.648f, 0.056f, 0.078f, bevel = 0.0014f)
        beveledBox(0.390f, 0.960f, 0.640f, 0.648f, 0.056f, 0.078f, bevel = 0.0014f)

        // 29m. Under-counter warm cove-light bar & floor toe-kick floor-glow bar
        beveledBox(-1.050f, 1.050f, -0.476f, -0.468f, 0.168f, 0.184f, bevel = 0.0014f)
        beveledBox(-1.050f, 1.050f, -0.776f, -0.766f, 0.104f, 0.114f, bevel = 0.0014f)
    }

    // -------------------------------------------------------------------------
    // 30. Physical 3D Stackable Dolubako (玉箱 / ドル箱) — Local Origin (0,0,0),
    //     Bottom Flush at y = 0.0f, Interlocks Cleanly when Stacked at dy = 0.084m!
    //     Crate:      x in [-0.105, +0.105], y in [0.000, +0.088], z in [-0.069, +0.069]
    //     Ball Mound: x in [-0.088, +0.088], y in [0.042, +0.104], z in [-0.054, +0.054]
    // -------------------------------------------------------------------------

    fun buildParlorDolubakoCrateMesh(engine: Engine): MeshData =
        buildParlorDolubakoCrateRaw().upload(engine)

    internal fun buildParlorDolubakoCrateRaw(): RawMesh = rawMesh {
        // 30a. Sculpted watertight hollow tapered polycarbonate basket with:
        //      - Recessed bottom stacking foot skirt (y in [0.000, 0.0074]) nesting cleanly at dy = 0.084m
        //      - Tapered rectangular translucent basket wall (hollow cavity clears 0.088 x 0.054 ball mound!)
        //      - Flared structural top lip rim (y in [0.078, 0.088], x in [-0.105, +0.105], z in [-0.069, +0.069])
        roundedRectProfileY(
            stations = listOf(
                RoundedRectYStation(y = 0.0000f, hx = 0.0878f, hz = 0.0538f, cr = 0.0080f),
                RoundedRectYStation(y = 0.0012f, hx = 0.0890f, hz = 0.0550f, cr = 0.0086f),
                RoundedRectYStation(y = 0.0056f, hx = 0.0894f, hz = 0.0554f, cr = 0.0086f),
                RoundedRectYStation(y = 0.0074f, hx = 0.0940f, hz = 0.0586f, cr = 0.0100f),
                RoundedRectYStation(y = 0.0420f, hx = 0.0972f, hz = 0.0615f, cr = 0.0105f),
                RoundedRectYStation(y = 0.0764f, hx = 0.1000f, hz = 0.0640f, cr = 0.0110f),
                RoundedRectYStation(y = 0.0786f, hx = 0.1048f, hz = 0.0688f, cr = 0.0120f),
                RoundedRectYStation(y = 0.0864f, hx = 0.1050f, hz = 0.0690f, cr = 0.0120f),
                RoundedRectYStation(y = 0.0880f, hx = 0.1036f, hz = 0.0676f, cr = 0.0114f),
                RoundedRectYStation(y = 0.0880f, hx = 0.0964f, hz = 0.0606f, cr = 0.0096f),
                RoundedRectYStation(y = 0.0862f, hx = 0.0950f, hz = 0.0592f, cr = 0.0094f),
                RoundedRectYStation(y = 0.0420f, hx = 0.0924f, hz = 0.0570f, cr = 0.0088f),
                RoundedRectYStation(y = 0.0120f, hx = 0.0894f, hz = 0.0544f, cr = 0.0080f),
                RoundedRectYStation(y = 0.0098f, hx = 0.0858f, hz = 0.0512f, cr = 0.0072f)
            ),
            cornerSegs = 4,
            smoothWalls = false
        )

        // 30b. Molded ergonomic side carry handle bars on left & right ends (open finger grip under flared lip)
        for (side in listOf(-1f, 1f)) {
            val xIn = side * 0.0962f
            val xOut = side * 0.1044f
            // Twin side handle gusset brackets anchored into tapered end wall
            for (zSign in listOf(-1f, 1f)) {
                beveledBox(
                    x0 = min(xIn, xOut),
                    x1 = max(xIn, xOut),
                    y0 = 0.0558f,
                    y1 = 0.0772f,
                    z0 = zSign * 0.0325f - 0.0040f,
                    z1 = zSign * 0.0325f + 0.0040f,
                    bevel = 0.0012f
                )
            }
            // Ergonomic horizontal grab bar spanning between gussets (clear finger slot at y in [0.065, 0.077])
            val xBarIn = side * 0.0992f
            val xBarOut = side * 0.1046f
            beveledBox(
                x0 = min(xBarIn, xBarOut),
                x1 = max(xBarIn, xBarOut),
                y0 = 0.0562f,
                y1 = 0.0648f,
                z0 = -0.0355f,
                z1 = 0.0355f,
                bevel = 0.0016f
            )
            // Subtle end-wall lower vertical reinforcement ribs beneath handle gussets
            for (zSign in listOf(-1f, 1f)) {
                val ribZ = zSign * 0.0325f
                val xBotIn = side * 0.0934f
                val xBotOut = side * 0.0968f
                val xTopIn = side * 0.0972f
                val xTopOut = side * 0.1008f
                loftY(
                    listOf(
                        YSection(0.0110f, min(xBotIn, xBotOut), max(xBotIn, xBotOut), ribZ - 0.0022f, ribZ + 0.0022f, 0.0007f),
                        YSection(0.0545f, min(xTopIn, xTopOut), max(xTopIn, xTopOut), ribZ - 0.0022f, ribZ + 0.0022f, 0.0007f)
                    )
                )
            }
        }

        // 30c. Subtle molded vertical structural stiffening ribs along front (+Z) & back (-Z) tapered walls
        val ribXs = floatArrayOf(-0.072f, -0.048f, -0.024f, 0.000f, 0.024f, 0.048f, 0.072f)
        for (zSide in listOf(-1f, 1f)) {
            for (rx in ribXs) {
                val zBotIn = zSide * 0.0580f
                val zBotOut = zSide * 0.0616f
                val zTopIn = zSide * 0.0628f
                val zTopOut = zSide * 0.0664f
                loftY(
                    listOf(
                        YSection(0.0110f, rx - 0.0022f, rx + 0.0022f, min(zBotIn, zBotOut), max(zBotIn, zBotOut), 0.0007f),
                        YSection(0.0762f, rx - 0.0022f, rx + 0.0022f, min(zTopIn, zTopOut), max(zTopIn, zTopOut), 0.0007f)
                    )
                )
            }
        }
    }

    fun buildParlorDolubakoBallMoundMesh(engine: Engine): MeshData =
        buildParlorDolubakoBallMoundRaw().upload(engine)

    internal fun buildParlorDolubakoBallMoundRaw(): RawMesh = rawMesh {
        // 30d. Smooth watertight curved chrome ball-bed pillow filling the Dolubako interior
        //      x in [-0.088, +0.088], y in [0.042, +0.0958], z in [-0.054, +0.054]
        roundedRectProfileY(
            stations = listOf(
                RoundedRectYStation(y = 0.0420f, hx = 0.0868f, hz = 0.0528f, cr = 0.0080f),
                RoundedRectYStation(y = 0.0442f, hx = 0.0880f, hz = 0.0540f, cr = 0.0085f),
                RoundedRectYStation(y = 0.0680f, hx = 0.0872f, hz = 0.0532f, cr = 0.0085f),
                RoundedRectYStation(y = 0.0785f, hx = 0.0805f, hz = 0.0472f, cr = 0.0095f),
                RoundedRectYStation(y = 0.0865f, hx = 0.0665f, hz = 0.0372f, cr = 0.0105f),
                RoundedRectYStation(y = 0.0920f, hx = 0.0440f, hz = 0.0235f, cr = 0.0090f),
                RoundedRectYStation(y = 0.0950f, hx = 0.0210f, hz = 0.0105f, cr = 0.0045f)
            ),
            cornerSegs = 4,
            topCapY = 0.0958f,
            smoothWalls = true
        )

        // 30e. 39 Gleaming Faceted Chrome Pachinko Balls (10x6 UV spheres, r = 0.0086m) packed
        //      cheek-to-cheek across the top dome mound so IBL flashes across every stacked box!
        //      Center hero ball peaks at EXACT y = 0.1040m!
        val ballR = 0.0086f
        fun placeMoundBall(bx: Float, bz: Float) {
            val nx = bx / 0.084f
            val nz = bz / 0.050f
            val r2 = (nx * nx + nz * nz).coerceAtMost(1.05f)
            val cy = 0.0954f - 0.0165f * r2
            uvSphere(cx = bx, cy = cy, cz = bz, radius = ballR, lonSegs = 10, latSegs = 6)
        }

        // Center spine row (9 balls along z = 0)
        for (i in -4..4) {
            placeMoundBall(i * 0.0186f, 0.0000f)
        }
        // Inner staggered flanking rows (2 x 8 = 16 balls along z = ±0.0172m)
        for (zSign in listOf(-1f, 1f)) {
            for (k in 0 until 8) {
                val bx = (-3.5f + k) * 0.0186f
                placeMoundBall(bx, zSign * 0.0172f)
            }
        }
        // Outer staggered flanking rows (2 x 7 = 14 balls along z = ±0.0342m)
        for (zSign in listOf(-1f, 1f)) {
            for (i in -3..3) {
                placeMoundBall(i * 0.0186f, zSign * 0.0342f)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 31. Deep Tokyo Parlor Hall Architecture & Physical 3D Overhead Seat Data
    //     Lamp Console (台間データランプ実体3D) + 20-Flute Overhead Call Dome
    //     Strictly clear of center cabinet (all verts y > 0.588m) & cameras!
    // -------------------------------------------------------------------------

    fun buildParlorHallDepthMesh(engine: Engine): MeshData =
        buildParlorHallDepthRaw().upload(engine)

    internal fun buildParlorHallDepthRaw(): RawMesh = rawMesh {
        // 31a. Overhead Parlor Ceiling Louver Slats & Architectural Coffer Cross-Beams
        //      x in [-1.42, +1.42], y in [0.855, 0.922], z in [-0.12, +0.58]
        // Twin full-span longitudinal ceiling spine girders (rear & front fascia)
        beveledBox(-1.420f, 1.420f, 0.858f, 0.922f, -0.120f, -0.068f, bevel = 0.0032f)
        beveledBox(-1.420f, 1.420f, 0.858f, 0.922f, 0.528f, 0.580f, bevel = 0.0032f)
        // Central longitudinal coffer tie-beam separating rear & front ceiling light bays
        beveledBox(-1.418f, 1.418f, 0.878f, 0.921f, 0.210f, 0.254f, bevel = 0.0028f)

        // 5 Transverse architectural coffer cross-beams framing all 3 seat bays + aisle ends
        for (bx in floatArrayOf(-1.400f, -0.710f, 0.000f, 0.660f, 1.400f)) {
            beveledBox(bx - 0.019f, bx + 0.019f, 0.855f, 0.919f, -0.114f, 0.574f, bevel = 0.0026f)
        }

        // 10 Sculpted parallel ceiling louver slats (rear & front banks, sitting cleanly below light panels y >= 0.894!)
        val louverZs = floatArrayOf(
            -0.036f, 0.012f, 0.060f, 0.108f, 0.156f,
            0.296f, 0.344f, 0.392f, 0.440f, 0.488f
        )
        for (lz in louverZs) {
            beveledBox(-1.376f, 1.376f, 0.860f, 0.890f, lz - 0.0075f, lz + 0.0075f, bevel = 0.0018f)
        }

        // 31b. Physical 3D Overhead Seat Data Lamp Unit mounted flush above center machine:
        //      x in [-0.172, +0.172], y in [0.592, 0.706], z in [0.070, 0.112]
        //      plus central top chrome beacon collar y in [0.698, 0.712]!
        // Angled glossy gunmetal main counter housing (downward-tilted player-readable front fascia)
        val centerCounterYZ = listOf(
            V2(0.5920f, 0.0700f),
            V2(0.5920f, 0.0940f),
            V2(0.6060f, 0.0975f),
            V2(0.6920f, 0.1030f),
            V2(0.7040f, 0.1010f),
            V2(0.7040f, 0.0700f)
        )
        extrudeBeveledPolyX(centerCounterYZ, xMin = -0.136f, xMax = 0.136f, bevelYZ = 0.0018f, bevelX = 0.0022f)

        // Recessed 7-segment meter visor hood (upper anti-glare brow projecting cleanly to z = 0.1120m!)
        beveledBox(-0.132f, 0.132f, 0.684f, 0.706f, 0.082f, 0.1120f, bevel = 0.0020f)
        // Left & right stepped visor hood cheeks
        beveledBox(-0.132f, -0.116f, 0.606f, 0.686f, 0.083f, 0.1095f, bevel = 0.0016f)
        beveledBox(0.116f, 0.132f, 0.606f, 0.686f, 0.083f, 0.1095f, bevel = 0.0016f)
        // Lower angled meter chin sill + 3 recessed tactile mini-menu buttons
        beveledBox(-0.130f, 0.130f, 0.594f, 0.614f, 0.080f, 0.1055f, bevel = 0.0018f)
        for (mx in floatArrayOf(-0.044f, 0.000f, 0.044f)) {
            beveledBox(mx - 0.011f, mx + 0.011f, 0.598f, 0.608f, 0.1035f, 0.1085f, bevel = 0.0010f)
        }
        // Vertical 7-segment display mullions dividing BB / RB / Spin readout bays
        for (mx in floatArrayOf(-0.042f, 0.042f)) {
            beveledBox(mx - 0.0038f, mx + 0.0038f, 0.613f, 0.685f, 0.095f, 0.1045f, bevel = 0.0009f)
        }

        // Twin flanking call-indicator wing pods spanning exact x in [-0.172, -0.132] & [+0.132, +0.172]
        for (side in listOf(-1f, 1f)) {
            val xInner = side * 0.133f
            val xOuter = side * 0.172f
            val lo = min(xInner, xOuter)
            val hi = max(xInner, xOuter)
            if (side > 0f) {
                loftX(
                    listOf(
                        CabXSection(lo, 0.598f, 0.698f, 0.072f, 0.1075f, 0.0022f),
                        CabXSection(hi, 0.610f, 0.688f, 0.074f, 0.1030f, 0.0022f)
                    )
                )
            } else {
                loftX(
                    listOf(
                        CabXSection(lo, 0.610f, 0.688f, 0.074f, 0.1030f, 0.0022f),
                        CabXSection(hi, 0.598f, 0.698f, 0.072f, 0.1075f, 0.0022f)
                    )
                )
            }
        }

        // Central top turned chrome beacon collar (y in [0.698, 0.712], centered at cx=0, cz=0.092)
        latheY(
            segments = 36,
            center = V3(0f, 0f, 0.092f),
            rings = listOf(
                CabRing(0.0000f, 0.6980f, 0f, -1f),
                CabRing(0.0252f, 0.6980f, 0f, -1f),
                CabRing(0.0260f, 0.6996f, 1f, 0f),
                CabRing(0.0260f, 0.7086f, 1f, 0f),
                CabRing(0.0250f, 0.7112f, 0.65f, 0.76f),
                CabRing(0.0242f, 0.7120f, 0f, 1f),
                CabRing(0.0230f, 0.7106f, -0.71f, 0.71f),
                CabRing(0.0226f, 0.7062f, -1f, 0f),
                CabRing(0.0000f, 0.7062f, 0f, 1f)
            )
        )
        // Rear collar anchor lug tying the beacon turret cleanly to header canopy
        beveledBox(-0.024f, 0.024f, 0.6985f, 0.7075f, 0.0715f, 0.0915f, bevel = 0.0014f)

        // 31c. Flanking Neighbor Overhead Data-Lamp Silhouettes at x = -0.685 and x = +0.635
        //      (y in [0.596, 0.694], z in [0.070, 0.102])
        for (nx in floatArrayOf(-0.685f, 0.635f)) {
            val neighborYZ = listOf(
                V2(0.5960f, 0.0700f),
                V2(0.5960f, 0.0910f),
                V2(0.6840f, 0.0975f),
                V2(0.6930f, 0.0960f),
                V2(0.6930f, 0.0700f)
            )
            extrudeBeveledPolyX(neighborYZ, xMin = nx - 0.146f, xMax = nx + 0.146f, bevelYZ = 0.0018f, bevelX = 0.0022f)
            // Neighbor upper visor brow & lower sill
            beveledBox(nx - 0.144f, nx + 0.144f, 0.678f, 0.694f, 0.080f, 0.1020f, bevel = 0.0018f)
            beveledBox(nx - 0.142f, nx + 0.142f, 0.5965f, 0.610f, 0.078f, 0.0990f, bevel = 0.0016f)
            // Neighbor flanking call pods
            for (side in listOf(-1f, 1f)) {
                val p0 = nx + side * 0.144f
                val p1 = nx + side * 0.168f
                beveledBox(min(p0, p1), max(p0, p1), 0.602f, 0.688f, 0.072f, 0.0995f, bevel = 0.0018f)
            }
        }
    }

    fun buildParlorHallDepthLedMesh(engine: Engine): MeshData =
        buildParlorHallDepthLedRaw().upload(engine)

    internal fun buildParlorHallDepthLedRaw(): RawMesh = rawMesh {
        // 31d. Glowing Recessed Warm-White/Cool-Cyan Overhead Ceiling Light-Panel Strips
        //      (y in [0.892, 0.918], z in [0.08, 0.52]) — nestled above louvers & between cross-beams!
        val bayRanges = arrayOf(
            -1.350f to -0.750f,
            -0.655f to -0.055f,
            0.055f to 0.605f,
            0.715f to 1.350f
        )
        for ((x0, x1) in bayRanges) {
            // Rear ceiling light-panel strip
            beveledBox(x0, x1, 0.896f, 0.918f, 0.080f, 0.188f, bevel = 0.0020f)
            // Front ceiling light-panel strip
            beveledBox(x0, x1, 0.892f, 0.916f, 0.300f, 0.520f, bevel = 0.0020f)
        }

        // 31e. Glowing Digital Accent Strips on Center 3D Overhead Seat Data-Lamp Visor
        // 3 recessed 7-segment meter readout bars (BB / RB / Total Spins)
        beveledBox(-0.108f, -0.052f, 0.634f, 0.664f, 0.0985f, 0.1050f, bevel = 0.0012f)
        beveledBox(-0.032f, 0.032f, 0.632f, 0.666f, 0.0985f, 0.1055f, bevel = 0.0012f)
        beveledBox(0.052f, 0.108f, 0.634f, 0.664f, 0.0985f, 0.1050f, bevel = 0.0012f)
        // Upper visor crown digital accent strip
        beveledBox(-0.124f, 0.124f, 0.690f, 0.698f, 0.1065f, 0.1120f, bevel = 0.0010f)
        // Twin flanking vertical call-pod lens glow bars
        beveledBox(-0.164f, -0.145f, 0.616f, 0.682f, 0.1025f, 0.1085f, bevel = 0.0012f)
        beveledBox(0.145f, 0.164f, 0.616f, 0.682f, 0.1025f, 0.1085f, bevel = 0.0012f)

        // Neighbor overhead data-lamp subtle glowing readout bars at x = -0.685 & +0.635
        for (nx in floatArrayOf(-0.685f, 0.635f)) {
            beveledBox(nx - 0.118f, nx + 0.118f, 0.632f, 0.660f, 0.0950f, 0.1010f, bevel = 0.0012f)
            beveledBox(nx - 0.130f, nx + 0.130f, 0.681f, 0.689f, 0.0975f, 0.1025f, bevel = 0.0010f)
        }
    }

    fun buildParlorOverheadCallDomeMesh(engine: Engine): MeshData =
        buildParlorOverheadCallDomeRaw().upload(engine)

    internal fun buildParlorOverheadCallDomeRaw(): RawMesh = rawMesh {
        // 31f. Sculpted 20-Flute Translucent Call-Beacon Turret Dome mounted cleanly atop
        //      the 3D Overhead Seat Data Lamp: cx = 0f, y in [0.706, 0.744], cz = 0.092f, r ≈ 0.024m!
        flutedPatoDomeY(
            segments = 80,
            flutes = 20,
            rBase = 0.0230f,
            yBase = 0.7060f,
            yCylTop = 0.7275f,
            yApex = 0.7440f,
            fluteAmp = 0.0010f,
            cx = 0.0f,
            cz = 0.0920f
        )
    }
}

// =============================================================================
// Private Math, Ear-Clipping & High-Craft 3D Sculpting Primitives
// =============================================================================

private const val VERTEX_STRIDE = 9 * Float.SIZE_BYTES

internal class RawMesh(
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
        require(indexCount > 0) { "Cannot upload empty geometry" }
        val vertexBytes = ByteBuffer.allocateDirect(vertexCount * VERTEX_STRIDE).order(ByteOrder.nativeOrder())
        vertexBytes.asFloatBuffer().put(vertices, 0, vertexCount * 9)
        val indexBytes = ByteBuffer.allocateDirect(indexCount * Int.SIZE_BYTES).order(ByteOrder.nativeOrder())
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
}

private data class V2(val x: Float, val y: Float) {
    operator fun plus(o: V2) = V2(x + o.x, y + o.y)
    operator fun minus(o: V2) = V2(x - o.x, y - o.y)
    operator fun times(s: Float) = V2(x * s, y * s)
    fun left() = V2(-y, x)
    fun right() = V2(y, -x)
    fun dot(o: V2) = x * o.x + y * o.y
    fun cross(o: V2) = x * o.y - y * o.x
    fun length() = sqrt(x * x + y * y)
    fun unit(): V2 {
        val l = length()
        return if (l > 1e-9f) this * (1f / l) else V2(1f, 0f)
    }
}

private data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3(x * s, y * s, z * s)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(x * x + y * y + z * z)
    fun unit(): V3 {
        val l = length()
        return if (l > 1e-9f) this * (1f / l) else FRONT_Z
    }

    companion object {
        val ZERO = V3(0f, 0f, 0f)
        val FRONT_Z = V3(0f, 0f, 1f)
    }
}

private data class CabRing(val r: Float, val z: Float, val nr: Float = 1f, val nz: Float = 0f)
private data class CabCut(val center: V2, val width: Float, val height: Float = 1f)
private data class Cut3D(val center: V3, val width: Float, val halfDepth: Float)
private data class CabXSection(
    val x: Float,
    val yMin: Float,
    val yMax: Float,
    val zMin: Float,
    val zMax: Float,
    val bevel: Float
)
private data class YSection(
    val y: Float,
    val xMin: Float,
    val xMax: Float,
    val zMin: Float,
    val zMax: Float,
    val bevel: Float
)
private data class RoundedRectYStation(
    val y: Float,
    val hx: Float,
    val hz: Float,
    val cr: Float
)
private data class Quat4(val x: Float, val y: Float, val z: Float, val w: Float)

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Shortest rotation from +Z to unit normal N, matching Filament's quaternion tangent-frame convention. */
private fun normalToTangentQuat(nx: Float, ny: Float, nz: Float): Quat4 {
    val lenSq = nx * nx + ny * ny + nz * nz
    if (lenSq < 1e-16f) return Quat4(0f, 0f, 0f, 1f)
    val inv = 1f / sqrt(lenSq)
    val ux = nx * inv
    val uy = ny * inv
    val uz = nz * inv
    val radial = sqrt(ux * ux + uy * uy)
    if (radial < 1e-7f) {
        return if (uz < 0f) Quat4(1f, 0f, 0f, 0f) else Quat4(0f, 0f, 0f, 1f)
    }
    val w: Float
    val scale: Float
    if (uz >= 0f) {
        w = sqrt((1f + uz) * 0.5f)
        scale = 0.5f / w
    } else {
        val sine = sqrt((1f - uz) * 0.5f)
        w = radial / (2f * sine)
        scale = sine / radial
    }
    return Quat4(-uy * scale, ux * scale, 0f, w)
}

private inline fun rawMesh(block: CabinetMeshBuilder.() -> Unit): RawMesh =
    CabinetMeshBuilder().apply(block).finish()

private class CabinetMeshBuilder {
    private var vertices = FloatArray(9 * 512)
    private var indices = IntArray(1536)
    private var vertexCount = 0
    private var indexCount = 0
    private var minX = Float.POSITIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var minZ = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY
    private var maxZ = Float.NEGATIVE_INFINITY

    fun vertex(p: V3, n: V3, u: Float, v: Float): Int {
        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
        if (p.z < minZ) minZ = p.z
        if (p.x > maxX) maxX = p.x
        if (p.y > maxY) maxY = p.y
        if (p.z > maxZ) maxZ = p.z

        val q = normalToTangentQuat(n.x, n.y, n.z)
        var i = vertexCount * 9
        if (i >= vertices.size) vertices = vertices.copyOf(vertices.size * 2)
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
        if (a == b || b == c || c == a) return
        if (indexCount + 3 > indices.size) indices = indices.copyOf(indices.size * 2)
        indices[indexCount++] = a
        indices[indexCount++] = b
        indices[indexCount++] = c
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        triangle(a, b, c)
        triangle(a, c, d)
    }

    fun facetTri(a: V3, b: V3, c: V3, u: Float = 0.5f, v: Float = 0.5f) {
        val n = (b - a).cross(c - a)
        if (n.length() < 1e-10f) return
        val un = n.unit()
        triangle(vertex(a, un, u, v), vertex(b, un, u, v), vertex(c, un, u, v))
    }

    fun facetQuad(a: V3, b: V3, c: V3, d: V3, u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f) {
        val n = (c - a).cross(d - b)
        if (n.length() < 1e-10f) return
        val un = n.unit()
        quad(
            vertex(a, un, u0, v0),
            vertex(b, un, u1, v0),
            vertex(c, un, u1, v1),
            vertex(d, un, u0, v1)
        )
    }

    /** Watertight beveled rectangular solid. */
    fun beveledBox(x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, bevel: Float) {
        val loX = min(x0, x1)
        val hiX = max(x0, x1)
        val loY = min(y0, y1)
        val hiY = max(y0, y1)
        val loZ = min(z0, z1)
        val hiZ = max(z0, z1)
        val b = minOf(bevel, (hiX - loX) * 0.30f, (hiY - loY) * 0.30f, (hiZ - loZ) * 0.30f)
        if (b <= 1e-6f) {
            loftX(listOf(CabXSection(loX, loY, hiY, loZ, hiZ, 0f), CabXSection(hiX, loY, hiY, loZ, hiZ, 0f)))
        } else {
            loftX(
                listOf(
                    CabXSection(loX, loY + b, hiY - b, loZ + b, hiZ - b, b * 0.5f),
                    CabXSection(loX + b, loY, hiY, loZ, hiZ, b),
                    CabXSection(hiX - b, loY, hiY, loZ, hiZ, b),
                    CabXSection(hiX, loY + b, hiY - b, loZ + b, hiZ - b, b * 0.5f)
                )
            )
        }
    }

    /** Surface of revolution about +Z axis. Profile rings progress back-to-front. */
    fun lathe(segments: Int, rings: List<CabRing>, center: V3 = V3.ZERO, knurl: Float = 0f) {
        val radial = Array(segments + 1) { i ->
            val angle = 2.0 * PI * (i % segments) / segments
            V3(cos(angle).toFloat(), sin(angle).toFloat(), 0f)
        }
        var previous = 0
        for ((row, ring) in rings.withIndex()) {
            val start = vertexCount
            val v = row.toFloat() / max(1, rings.lastIndex)
            val axis = V3(center.x, center.y, center.z + ring.z)
            if (ring.r == 0f) {
                vertex(axis, V3(0f, 0f, ring.nz), 0.5f, v)
            } else {
                for ((i, dir) in radial.withIndex()) {
                    val r = if (i % 2 == 0) ring.r else ring.r * (1f - knurl)
                    val n = (dir * ring.nr + V3(0f, 0f, ring.nz)).unit()
                    vertex(axis + dir * r, n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        rings[row - 1].r == 0f && ring.r == 0f -> Unit
                        rings[row - 1].r == 0f -> triangle(previous, b + 1, b)
                        ring.r == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    /** Turned chamfered cylindrical boss along +Z. */
    fun boss(center: V3, r: Float, low: Float, high: Float, sides: Int, bevel: Float = 0.20f) {
        val cut = minOf(r * bevel, (high - low) * 0.30f)
        lathe(
            sides,
            listOf(
                CabRing(0f, low, 0f, -1f),
                CabRing(r - cut, low, 0f, -1f),
                CabRing(r, low + cut, 1f, 0f),
                CabRing(r, high - cut, 1f, 0f),
                CabRing(r - cut, high, 0f, 1f),
                CabRing(0f, high, 0f, 1f)
            ),
            center
        )
    }

    /** Watertight beveled cylinder oriented along the Y axis (for authentic vertical door hinges). */
    fun cylinderY(cx: Float, cz: Float, yMin: Float, yMax: Float, r: Float, segments: Int) {
        val cut = minOf(r * 0.16f, (yMax - yMin) * 0.22f)
        val profile = listOf(
            CabRing(0f, yMin, 0f, -1f),
            CabRing(r - cut, yMin, 0f, -1f),
            CabRing(r, yMin + cut, 1f, 0f),
            CabRing(r, yMax - cut, 1f, 0f),
            CabRing(r - cut, yMax, 0f, 1f),
            CabRing(0f, yMax, 0f, 1f)
        )
        // Map local (x, y, z) -> world (cx + z_rad, y_axis, cz + x_rad) preserving right-handedness:
        // e1=(+X), e2=(+Z), e3=(-Y)? Better: local X -> world +Z, local Y -> world +X, local Z -> world +Y!
        // Check det: (0,0,1) x (1,0,0) = (0,1,0) -> +Y! Strictly right-handed (+1 det)!
        val radial = Array(segments + 1) { i ->
            val angle = 2.0 * PI * (i % segments) / segments
            V3(sin(angle).toFloat(), 0f, cos(angle).toFloat())
        }
        var previous = 0
        for ((row, ring) in profile.withIndex()) {
            val start = vertexCount
            val v = row.toFloat() / profile.lastIndex
            val axis = V3(cx, ring.z, cz)
            if (ring.r == 0f) {
                vertex(axis, V3(0f, ring.nz, 0f), 0.5f, v)
            } else {
                for ((i, dir) in radial.withIndex()) {
                    val n = (dir * ring.nr + V3(0f, ring.nz, 0f)).unit()
                    vertex(axis + dir * ring.r, n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        profile[row - 1].r == 0f -> triangle(previous, b + 1, b)
                        ring.r == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    /** Watertight beveled cylinder oriented along the X axis (for horizontal flap hinge pins). */
    fun cylinderX(cy: Float, cz: Float, xMin: Float, xMax: Float, r: Float, segments: Int) {
        val cut = minOf(r * 0.16f, (xMax - xMin) * 0.22f)
        val profile = listOf(
            CabRing(0f, xMin, 0f, -1f),
            CabRing(r - cut, xMin, 0f, -1f),
            CabRing(r, xMin + cut, 1f, 0f),
            CabRing(r, xMax - cut, 1f, 0f),
            CabRing(r - cut, xMax, 0f, 1f),
            CabRing(0f, xMax, 0f, 1f)
        )
        // Right-handed mapping: local X -> world +Y, local Y -> world +Z, local Z -> world +X
        // Check: (+Y) x (+Z) = (+X)! Strictly right-handed!
        val radial = Array(segments + 1) { i ->
            val angle = 2.0 * PI * (i % segments) / segments
            V3(0f, cos(angle).toFloat(), sin(angle).toFloat())
        }
        var previous = 0
        for ((row, ring) in profile.withIndex()) {
            val start = vertexCount
            val v = row.toFloat() / profile.lastIndex
            val axis = V3(ring.z, cy, cz)
            if (ring.r == 0f) {
                vertex(axis, V3(ring.nz, 0f, 0f), 0.5f, v)
            } else {
                for ((i, dir) in radial.withIndex()) {
                    val n = (dir * ring.nr + V3(ring.nz, 0f, 0f)).unit()
                    vertex(axis + dir * ring.r, n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        profile[row - 1].r == 0f -> triangle(previous, b + 1, b)
                        ring.r == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    /** Crisp 8-faceted bipyramidal diamond crystal jewel (◇) with LED-friendly UVs. */
    fun diamondGem(
        cx: Float,
        cy: Float,
        cz: Float,
        rx: Float,
        ry: Float,
        depthFront: Float,
        depthBack: Float,
        uBase: Float
    ) {
        val apexF = V3(cx, cy, cz + depthFront)
        val apexB = V3(cx, cy, cz - depthBack)
        val belt = arrayOf(
            V3(cx + rx, cy, cz),
            V3(cx, cy + ry, cz),
            V3(cx - rx, cy, cz),
            V3(cx, cy - ry, cz)
        )
        for (i in 0 until 4) {
            val a = belt[i]
            val b = belt[(i + 1) % 4]
            // Front crown facet (+Z outward CCW)
            val nf = (b - a).cross(apexF - a).unit()
            triangle(
                vertex(a, nf, uBase, 0.15f),
                vertex(b, nf, uBase, 0.15f),
                vertex(apexF, nf, uBase, 0.50f)
            )
            // Back pavilion facet (-Z outward CCW)
            val nb = (a - b).cross(apexB - b).unit()
            triangle(
                vertex(b, nb, uBase, 0.15f),
                vertex(a, nb, uBase, 0.15f),
                vertex(apexB, nb, uBase, 0.50f)
            )
        }
    }

    /**
     * Watertight multi-tier step-cut Emerald-Cut Diamond jewel with 8-sided chamfered rectangular
     * girdle, 3 crisp stepped crown bevel tiers, beveled table, subtle glint peak, and closed base.
     */
    fun emeraldCutDiamond(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        cornerCut: Float,
        zBase: Float,
        zGirdle: Float,
        zStep1: Float,
        zStep2: Float,
        zTable: Float,
        zPeak: Float
    ) {
        fun octRing(scale: Float, z: Float): Array<V3> {
            val a = rx * scale
            val b = ry * scale
            val c = minOf(cornerCut * scale, a * 0.42f, b * 0.42f)
            return arrayOf(
                V3(cx - a + c, cy - b, z),
                V3(cx + a - c, cy - b, z),
                V3(cx + a, cy - b + c, z),
                V3(cx + a, cy + b - c, z),
                V3(cx + a - c, cy + b, z),
                V3(cx - a + c, cy + b, z),
                V3(cx - a, cy + b - c, z),
                V3(cx - a, cy - b + c, z)
            )
        }

        val r0 = octRing(1.00f, zBase)
        val r1 = octRing(1.00f, zGirdle)
        val r2 = octRing(0.84f, zStep1)
        val r3 = octRing(0.65f, zStep2)
        val r4 = octRing(0.42f, zTable)
        val pBot = V3(cx, cy, zBase)
        val pTop = V3(cx, cy, zPeak)

        for (i in 0 until 8) {
            val j = (i + 1) % 8
            val u0 = i / 8f
            val u1 = (i + 1) / 8f
            facetTri(r0[j], r0[i], pBot, 0.5f, 0.0f)
            facetQuad(r0[i], r0[j], r1[j], r1[i], u0, 0.05f, u1, 0.25f)
            facetQuad(r1[i], r1[j], r2[j], r2[i], u0, 0.25f, u1, 0.52f)
            facetQuad(r2[i], r2[j], r3[j], r3[i], u0, 0.52f, u1, 0.78f)
            facetQuad(r3[i], r3[j], r4[j], r4[i], u0, 0.78f, u1, 0.94f)
            facetTri(r4[i], r4[j], pTop, 0.5f, 1.0f)
        }
    }

    /**
     * Watertight multi-faceted 3D beveled crystal prism LED lens block oriented in a right-handed
     * `(fwd, left, up)` frame, with graduated LED shader UVs (`v = 0.02` framed rims -> `0.50` bright core).
     */
    fun crystalPrismBlock(
        center: V3,
        fwd: V3,
        left: V3,
        up: V3,
        halfL: Float,
        halfW: Float,
        halfD: Float,
        uStart: Float,
        uEnd: Float
    ) {
        fun pt(a: Float, b: Float, h: Float): V3 = center + fwd * a + left * b + up * h
        fun octRing(a: Float, b: Float, h: Float, cutFrac: Float): Array<Pair<V3, Float>> {
            val c = minOf(a, b) * cutFrac
            val coords = arrayOf(
                -a + c to -b,
                a - c to -b,
                a to -b + c,
                a to b - c,
                a - c to b,
                -a + c to b,
                -a to b - c,
                -a to -b + c
            )
            return Array(8) { idx ->
                val (la, lb) = coords[idx]
                val u = uStart + (uEnd - uStart) * (0.5f + 0.5f * (la / halfL.coerceAtLeast(1e-6f)))
                pt(la, lb, h) to u
            }
        }

        fun uvQuad(
            a: V3, ua: Float, va: Float,
            b: V3, ub: Float, vb: Float,
            c: V3, uc: Float, vc: Float,
            d: V3, ud: Float, vd: Float
        ) {
            val n = (c - a).cross(d - b)
            if (n.length() < 1e-10f) return
            val un = n.unit()
            quad(
                vertex(a, un, ua, va),
                vertex(b, un, ub, vb),
                vertex(c, un, uc, vc),
                vertex(d, un, ud, vd)
            )
        }

        fun uvTri(
            a: V3, ua: Float, va: Float,
            b: V3, ub: Float, vb: Float,
            c: V3, uc: Float, vc: Float
        ) {
            val n = (b - a).cross(c - a)
            if (n.length() < 1e-10f) return
            val un = n.unit()
            triangle(
                vertex(a, un, ua, va),
                vertex(b, un, ub, vb),
                vertex(c, un, uc, vc)
            )
        }

        val r0 = octRing(halfL * 0.94f, halfW * 0.94f, -halfD * 0.80f, 0.24f)
        val r1 = octRing(halfL * 1.00f, halfW * 1.00f, halfD * 0.12f, 0.26f)
        val r2 = octRing(halfL * 0.78f, halfW * 0.68f, halfD * 0.72f, 0.22f)
        val r3 = octRing(halfL * 0.44f, halfW * 0.30f, halfD * 1.02f, 0.14f)
        val pBot = pt(0f, 0f, -halfD * 0.80f)
        val pApex = pt(0f, 0f, halfD * 1.18f)
        val uMid = (uStart + uEnd) * 0.5f

        for (i in 0 until 8) {
            val j = (i + 1) % 8
            // Closed bottom plinth cap (-up)
            uvTri(r0[j].first, r0[j].second, 0.02f, r0[i].first, r0[i].second, 0.02f, pBot, uMid, 0.02f)
            // Vertical crystal plinth side wall
            uvQuad(
                r0[i].first, r0[i].second, 0.02f,
                r0[j].first, r0[j].second, 0.02f,
                r1[j].first, r1[j].second, 0.08f,
                r1[i].first, r1[i].second, 0.08f
            )
            // Steep faceted lower prism bevel
            uvQuad(
                r1[i].first, r1[i].second, 0.08f,
                r1[j].first, r1[j].second, 0.08f,
                r2[j].first, r2[j].second, 0.28f,
                r2[i].first, r2[i].second, 0.28f
            )
            // Upper crown crystal chamfer
            uvQuad(
                r2[i].first, r2[i].second, 0.28f,
                r2[j].first, r2[j].second, 0.28f,
                r3[j].first, r3[j].second, 0.44f,
                r3[i].first, r3[i].second, 0.44f
            )
            // Luminous central prism crown peak (+up)
            uvTri(r3[i].first, r3[i].second, 0.44f, r3[j].first, r3[j].second, 0.44f, pApex, uMid, 0.50f)
        }
    }

    /**
     * Watertight chamfered solid block oriented in a right-handed `(fwd, left, up)` basis
     * (used for matte-black LED prism separator channels).
     */
    fun orientedBeveledBlock(
        center: V3,
        fwd: V3,
        left: V3,
        up: V3,
        halfL: Float,
        halfW: Float,
        halfH: Float,
        bevel: Float
    ) {
        val c = minOf(bevel, halfL * 0.34f, halfW * 0.34f, halfH * 0.34f)
        fun pt(a: Float, b: Float, h: Float): V3 = center + fwd * a + left * b + up * h
        fun octRing(a: Float, b: Float, h: Float, cut: Float): Array<V3> = arrayOf(
            pt(-a + cut, -b, h),
            pt(a - cut, -b, h),
            pt(a, -b + cut, h),
            pt(a, b - cut, h),
            pt(a - cut, b, h),
            pt(-a + cut, b, h),
            pt(-a, b - cut, h),
            pt(-a, -b + cut, h)
        )
        val r0 = octRing(halfL - c, halfW - c, -halfH, c * 0.5f)
        val r1 = octRing(halfL, halfW, -halfH + c, c)
        val r2 = octRing(halfL, halfW, halfH - c, c)
        val r3 = octRing(halfL - c, halfW - c, halfH, c * 0.5f)
        val pBot = pt(0f, 0f, -halfH)
        val pTop = pt(0f, 0f, halfH)
        for (i in 0 until 8) {
            val j = (i + 1) % 8
            facetTri(r0[j], r0[i], pBot)
            facetQuad(r0[i], r0[j], r1[j], r1[i])
            facetQuad(r1[i], r1[j], r2[j], r2[i])
            facetQuad(r2[i], r2[j], r3[j], r3[i])
            facetTri(r3[i], r3[j], pTop)
        }
    }

    /** Watertight circular arc sweep in XY plane. */
    fun arc(
        center: V2,
        radius: Float,
        width: Float,
        low: Float,
        high: Float,
        fromDeg: Float,
        toDeg: Float,
        segments: Int
    ) {
        val closed = abs(toDeg - fromDeg) >= 359.99f
        val path = List(segments + 1) { i ->
            val step = if (closed && i == segments) 0 else i
            val angle = (fromDeg + (toDeg - fromDeg) * step / segments) * PI / 180.0
            CabCut(center + V2(cos(angle).toFloat(), sin(angle).toFloat()) * radius, width)
        }
        sweep(path, low, high, closed = closed)
    }

    /** Watertight chamfered octagonal sweep along a 2D XY path (LED-ready UVs). */
    fun sweep(
        path: List<CabCut>,
        low: Float,
        high: Float,
        bevel: Float = 0.44f,
        closed: Boolean = false
    ) {
        if (path.size < 2) return
        fun before(i: Int) = if (i > 0) i - 1 else if (closed) path.lastIndex - 1 else 0
        fun after(i: Int) = if (i < path.lastIndex) i + 1 else if (closed) 1 else i

        val lengths = FloatArray(path.size)
        val sections = path.mapIndexed { i, cut ->
            val c = cut.center
            if (i > 0) lengths[i] = lengths[i - 1] + (c - path[i - 1].center).length()
            val dir = path[after(i)].center - path[before(i)].center
            val left = dir.left().unit()
            val w = cut.width
            val top = low + (high - low) * cut.height
            val b = minOf(w * bevel, (top - low) * 0.36f)
            fun pt(offset: Float, z: Float) = V3(c.x + left.x * offset, c.y + left.y * offset, z)
            arrayOf(
                pt(-w + b, low), pt(w - b, low),
                pt(w, low + b), pt(w, top - b),
                pt(w - b, top), pt(-w + b, top),
                pt(-w, top - b), pt(-w, low + b)
            )
        }
        val totalLen = lengths.last().coerceAtLeast(1e-6f)
        val across = floatArrayOf(0.15f, 0.85f, 1.0f, 1.0f, 0.85f, 0.15f, 0.0f, 0.0f)

        for (j in 0..7) {
            val k = (j + 1) % 8
            for ((i, section) in sections.withIndex()) {
                val a = section[j]
                val b = section[k]
                val next = sections[after(i)]
                val prev = sections[before(i)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k])).unit()
                val u = lengths[i] / totalLen
                val start = vertex(a, n, u, across[j])
                vertex(b, n, u, across[k])
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }

        if (!closed) {
            for (i in listOf(0, path.lastIndex)) {
                val d = if (i == 0) path[0].center - path[1].center else path[i].center - path[i - 1].center
                val n = V3(d.x, d.y, 0f).unit()
                val start = vertexCount
                val ring = sections[i]
                for (j in ring.indices) {
                    vertex(ring[j], n, i.toFloat() / path.lastIndex, j / 7f)
                }
                for (j in 1..6) {
                    if (i == 0) triangle(start, start + j + 1, start + j)
                    else triangle(start, start + j, start + j + 1)
                }
            }
        }
    }

    /** Watertight chamfered octagonal sweep along a full 3D curve (for compound-curved LED wings). */
    fun sweep3D(path: List<Cut3D>, bevel: Float = 0.36f) {
        if (path.size < 2) return
        val lengths = FloatArray(path.size)
        val sections = path.mapIndexed { i, cut ->
            val c = cut.center
            if (i > 0) lengths[i] = lengths[i - 1] + (c - path[i - 1].center).length()
            val prev = path[max(0, i - 1)].center
            val next = path[min(path.lastIndex, i + 1)].center
            val fwd = (next - prev).unit()
            // Build an upright orthonormal frame where `up` leans toward +Z and `left` = up x fwd
            val refUp = if (abs(fwd.z) < 0.92f) V3(0f, 0f, 1f) else V3(0f, 1f, 0f)
            val left = refUp.cross(fwd).unit()
            val up = fwd.cross(left).unit()
            val w = cut.width
            val d = cut.halfDepth
            val b = minOf(w * bevel, d * bevel)
            fun pt(lOff: Float, uOff: Float) = c + left * lOff + up * uOff
            // CCW in (left, up) plane viewed from forward end
            arrayOf(
                pt(-w + b, -d), pt(w - b, -d),
                pt(w, -d + b), pt(w, d - b),
                pt(w - b, d), pt(-w + b, d),
                pt(-w, d - b), pt(-w, -d + b)
            )
        }
        val totalLen = lengths.last().coerceAtLeast(1e-6f)
        val across = floatArrayOf(0.15f, 0.85f, 1.0f, 1.0f, 0.85f, 0.15f, 0.0f, 0.0f)

        for (j in 0..7) {
            val k = (j + 1) % 8
            for ((i, section) in sections.withIndex()) {
                val a = section[j]
                val b = section[k]
                val prev = sections[max(0, i - 1)]
                val next = sections[min(sections.lastIndex, i + 1)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k])).unit()
                val u = lengths[i] / totalLen
                val start = vertex(a, n, u, across[j])
                vertex(b, n, u, across[k])
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }
        for (i in listOf(0, path.lastIndex)) {
            val n = if (i == 0) (path[0].center - path[1].center).unit()
            else (path[i].center - path[i - 1].center).unit()
            val start = vertexCount
            val ring = sections[i]
            for (j in ring.indices) vertex(ring[j], n, i.toFloat() / path.lastIndex, j / 7f)
            for (j in 1..6) {
                if (i == 0) triangle(start, start + j + 1, start + j)
                else triangle(start, start + j, start + j + 1)
            }
        }
    }

    /** Watertight chamfered loft across strictly ascending X stations. */
    fun loftX(sections: List<CabXSection>) {
        require(sections.size >= 2)
        val rings = sections.map { s ->
            val b = minOf(s.bevel, (s.yMax - s.yMin) * 0.35f, (s.zMax - s.zMin) * 0.35f)
            arrayOf(
                V3(s.x, s.yMin + b, s.zMin), V3(s.x, s.yMax - b, s.zMin),
                V3(s.x, s.yMax, s.zMin + b), V3(s.x, s.yMax, s.zMax - b),
                V3(s.x, s.yMax - b, s.zMax), V3(s.x, s.yMin + b, s.zMax),
                V3(s.x, s.yMin, s.zMax - b), V3(s.x, s.yMin, s.zMin + b)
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
                val prev = rings[max(0, i - 1)]
                val next = rings[min(rings.lastIndex, i + 1)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k])).unit()
                val u = (sections[i].x - sections.first().x) / xSpan
                val start = vertex(a, n, u, v0)
                vertex(b, n, u, v1)
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }
        for (i in listOf(0, rings.lastIndex)) {
            val s = sections[i]
            val n = if (i == 0) V3(-1f, 0f, 0f) else V3(1f, 0f, 0f)
            val ySpan = (s.yMax - s.yMin).coerceAtLeast(1e-6f)
            val zSpan = (s.zMax - s.zMin).coerceAtLeast(1e-6f)
            val start = vertexCount
            for (p in rings[i]) vertex(p, n, (p.y - s.yMin) / ySpan, (p.z - s.zMin) / zSpan)
            for (j in 1..6) {
                if (i == 0) triangle(start, start + j + 1, start + j)
                else triangle(start, start + j, start + j + 1)
            }
        }
    }

    /** Watertight chamfered loft across strictly ascending Y stations. */
    fun loftY(sections: List<YSection>) {
        require(sections.size >= 2)
        // Cross-section CCW when viewed from +Y: (+X, -Z) -> (-X, -Z) -> (-X, +Z) -> (+X, +Z)
        // Check: moving from (+X,-Z) to (-X,-Z) is (-X); cross with (+Y) = (-X)x(+Y) = (-Z) -> outward!
        val rings = sections.map { s ->
            val loX = min(s.xMin, s.xMax)
            val hiX = max(s.xMin, s.xMax)
            val b = minOf(s.bevel, (hiX - loX) * 0.35f, (s.zMax - s.zMin) * 0.35f)
            arrayOf(
                V3(hiX - b, s.y, s.zMin), V3(loX + b, s.y, s.zMin),
                V3(loX, s.y, s.zMin + b), V3(loX, s.y, s.zMax - b),
                V3(loX + b, s.y, s.zMax), V3(hiX - b, s.y, s.zMax),
                V3(hiX, s.y, s.zMax - b), V3(hiX, s.y, s.zMin + b)
            )
        }
        val ySpan = (sections.last().y - sections.first().y).coerceAtLeast(1e-6f)
        for (j in 0..7) {
            val k = (j + 1) % 8
            val v0 = j / 8f
            val v1 = (j + 1) / 8f
            for ((i, ring) in rings.withIndex()) {
                val a = ring[j]
                val b = ring[k]
                val prev = rings[max(0, i - 1)]
                val next = rings[min(rings.lastIndex, i + 1)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k])).unit()
                val u = (sections[i].y - sections.first().y) / ySpan
                val start = vertex(a, n, u, v0)
                vertex(b, n, u, v1)
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }
        for (i in listOf(0, rings.lastIndex)) {
            val s = sections[i]
            val loX = min(s.xMin, s.xMax)
            val hiX = max(s.xMin, s.xMax)
            val n = if (i == 0) V3(0f, -1f, 0f) else V3(0f, 1f, 0f)
            val xSpan = (hiX - loX).coerceAtLeast(1e-6f)
            val zSpan = (s.zMax - s.zMin).coerceAtLeast(1e-6f)
            val start = vertexCount
            for (p in rings[i]) vertex(p, n, (p.x - loX) / xSpan, (p.z - s.zMin) / zSpan)
            for (j in 1..6) {
                if (i == 0) triangle(start, start + j + 1, start + j)
                else triangle(start, start + j, start + j + 1)
            }
        }
    }

    /**
     * Watertight 3D sculpted shell between matching (rows x cols) front and back grids.
     * Convention: `col` progresses roughly along +X, `row` progresses roughly along +Y,
     * and `front` lies in +Z relative to `back`.
     */
    fun sculptedShell(front: Array<Array<V3>>, back: Array<Array<V3>>, smoothFront: Boolean) {
        val rows = front.size
        val cols = front[0].size
        require(rows >= 2 && cols >= 2)

        // Front surface
        if (smoothFront) {
            val idx = Array(rows) { IntArray(cols) }
            for (r in 0 until rows) {
                val v = r.toFloat() / (rows - 1)
                for (c in 0 until cols) {
                    val u = c.toFloat() / (cols - 1)
                    val pL = front[r][max(0, c - 1)]
                    val pR = front[r][min(cols - 1, c + 1)]
                    val pB = front[max(0, r - 1)][c]
                    val pT = front[min(rows - 1, r + 1)][c]
                    val n = (pR - pL).cross(pT - pB).unit()
                    idx[r][c] = vertex(front[r][c], n, u, v)
                }
            }
            for (r in 0 until rows - 1) {
                for (c in 0 until cols - 1) {
                    quad(idx[r][c], idx[r][c + 1], idx[r + 1][c + 1], idx[r + 1][c])
                }
            }
        } else {
            for (r in 0 until rows - 1) {
                val v0 = r.toFloat() / (rows - 1)
                val v1 = (r + 1).toFloat() / (rows - 1)
                for (c in 0 until cols - 1) {
                    val u0 = c.toFloat() / (cols - 1)
                    val u1 = (c + 1).toFloat() / (cols - 1)
                    facetQuad(front[r][c], front[r][c + 1], front[r + 1][c + 1], front[r + 1][c], u0, v0, u1, v1)
                }
            }
        }

        // Back surface (reversed winding for outward -Z normal)
        for (r in 0 until rows - 1) {
            val v0 = r.toFloat() / (rows - 1)
            val v1 = (r + 1).toFloat() / (rows - 1)
            for (c in 0 until cols - 1) {
                val u0 = c.toFloat() / (cols - 1)
                val u1 = (c + 1).toFloat() / (cols - 1)
                facetQuad(back[r][c + 1], back[r][c], back[r + 1][c], back[r + 1][c + 1], u1, v0, u0, v1)
            }
        }

        // 4 watertight perimeter walls
        for (c in 0 until cols - 1) {
            // Bottom edge (r = 0, outward -Y)
            facetQuad(front[0][c], back[0][c], back[0][c + 1], front[0][c + 1])
            // Top edge (r = rows - 1, outward +Y)
            facetQuad(front[rows - 1][c], front[rows - 1][c + 1], back[rows - 1][c + 1], back[rows - 1][c])
        }
        for (r in 0 until rows - 1) {
            // Left edge (c = 0, outward -X)
            facetQuad(front[r][0], front[r + 1][0], back[r + 1][0], back[r][0])
            // Right edge (c = cols - 1, outward +X)
            facetQuad(front[r][cols - 1], back[r][cols - 1], back[r + 1][cols - 1], front[r + 1][cols - 1])
        }
    }

    /** Builds a sculpted 3D curved mecha armor band across strictly ascending X stations. */
    fun buildCurvedArmorBand(
        xs: FloatArray,
        yBots: FloatArray,
        yTops: FloatArray,
        zFrontFn: (Float) -> Float,
        thickness: Float
    ) {
        val cols = xs.size
        val rows = 4
        val front = Array(rows) { Array(cols) { V3.ZERO } }
        val back = Array(rows) { Array(cols) { V3.ZERO } }
        val profileV = floatArrayOf(0f, 0.16f, 0.84f, 1f)
        val crownOffset = floatArrayOf(-0.0032f, 0f, 0f, -0.0032f)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x = xs[c]
                val y = yBots[c] + (yTops[c] - yBots[c]) * profileV[r]
                val zf = zFrontFn(abs(x)) + crownOffset[r]
                val zb = zf - thickness
                front[r][c] = V3(x, y, zf)
                back[r][c] = V3(x, y, zb)
            }
        }
        sculptedShell(front, back, smoothFront = false)
    }

    /**
     * Watertight CNC-machined knurled cylindrical chrome ring with [flutes] sharp faceted ridges.
     * Every flute flank uses true geometric face normals so PBR reflections alternate crisply!
     */
    fun knurledRing(
        center: V3,
        rInner: Float,
        rValley: Float,
        rPeak: Float,
        zBot: Float,
        zTop: Float,
        flutes: Int,
        chamfer: Float
    ) {
        val n = flutes * 2
        val c = minOf(chamfer, (zTop - zBot) * 0.25f, (rValley - rInner) * 0.45f)
        val outBot = Array(n) { V3.ZERO }
        val outTop = Array(n) { V3.ZERO }
        val midBot = Array(n) { V3.ZERO }
        val midTop = Array(n) { V3.ZERO }
        val inBot = Array(n) { V3.ZERO }
        val inTop = Array(n) { V3.ZERO }

        for (i in 0 until n) {
            val ang = 2.0 * PI * i / n
            val dx = cos(ang).toFloat()
            val dy = sin(ang).toFloat()
            val rOut = if (i % 2 == 0) rValley else rPeak
            val rMid = rOut - c
            outBot[i] = V3(center.x + dx * rOut, center.y + dy * rOut, center.z + zBot + c)
            outTop[i] = V3(center.x + dx * rOut, center.y + dy * rOut, center.z + zTop - c)
            midBot[i] = V3(center.x + dx * rMid, center.y + dy * rMid, center.z + zBot)
            midTop[i] = V3(center.x + dx * rMid, center.y + dy * rMid, center.z + zTop)
            inBot[i] = V3(center.x + dx * rInner, center.y + dy * rInner, center.z + zBot)
            inTop[i] = V3(center.x + dx * rInner, center.y + dy * rInner, center.z + zTop)
        }

        for (i in 0 until n) {
            val j = (i + 1) % n
            val u0 = i.toFloat() / n
            val u1 = (i + 1).toFloat() / n
            // Sharp faceted outer knurl flute wall (+r outward)
            facetQuad(outBot[i], outBot[j], outTop[j], outTop[i], u0, 0.2f, u1, 0.8f)
            // Top chamfer bevel (+r, +Z outward)
            facetQuad(outTop[i], outTop[j], midTop[j], midTop[i], u0, 0.8f, u1, 0.9f)
            // Top flat annular ring (+Z outward)
            facetQuad(midTop[i], midTop[j], inTop[j], inTop[i], u0, 0.9f, u1, 1.0f)
            // Bottom chamfer bevel (+r, -Z outward)
            facetQuad(midBot[i], midBot[j], outBot[j], outBot[i], u0, 0.1f, u1, 0.2f)
            // Bottom flat annular ring (-Z outward)
            facetQuad(inBot[i], inBot[j], midBot[j], midBot[i], u0, 0.0f, u1, 0.1f)
            // Inner bore wall (-r outward into bore)
            facetQuad(inTop[i], inTop[j], inBot[j], inBot[i], u0, 1.0f, u1, 0.0f)
        }
    }

    /**
     * Shared 36-flute CNC knurled outer watch bezel (`r <= 0.0500m`, `z >= 0.0000m`) +
     * multi-stepped chamfered collar + sculpted circular medallion stage for bespoke PUSH caps.
     */
    fun pushCapKnurledBase(recessR: Float, recessZ: Float, outerRimZ: Float) {
        // Exact 36-flute CNC knurled outer chrome ring (strictly rPeak = 0.0500m)
        knurledRing(
            center = V3.ZERO,
            rInner = 0.0446f,
            rValley = 0.0480f,
            rPeak = 0.0500f,
            zBot = 0.0004f,
            zTop = 0.0086f,
            flutes = 36,
            chamfer = 0.0009f
        )

        // Multi-stepped chamfered watch-bezel collar descending cleanly into the medallion stage
        val rimOuterR = (recessR + 0.0040f).coerceAtMost(0.0410f)
        val rimPeakR = (recessR + 0.0018f).coerceAtMost(0.0390f)
        val rings = listOf(
            CabRing(0.0000f, 0.0000f, 0f, -1f),
            CabRing(0.0468f, 0.0000f, 0f, -1f),
            CabRing(0.0474f, 0.0010f, 1f, 0f),
            CabRing(0.0474f, 0.0082f, 1f, 0f),
            CabRing(0.0464f, 0.0096f, 0.68f, 0.73f),
            CabRing(0.0442f, 0.0102f, 0.20f, 0.98f),
            CabRing(0.0434f, 0.0092f, -0.70f, 0.71f),
            CabRing(0.0422f, 0.0092f, 0f, 1f),
            CabRing(0.0414f, 0.0112f, 0.60f, 0.80f),
            CabRing(rimOuterR, outerRimZ * 0.92f, 0.40f, 0.92f),
            CabRing(rimPeakR, outerRimZ, 0.05f, 1.00f),
            CabRing(recessR + 0.0006f, (outerRimZ + recessZ) * 0.5f, -0.65f, 0.76f),
            CabRing(recessR, recessZ, 0f, 1f),
            CabRing(recessR * 0.52f, recessZ + 0.0006f, 0.04f, 1.00f),
            CabRing(0.0000f, recessZ + 0.0010f, 0f, 1f)
        )
        lathe(segments = 48, center = V3.ZERO, rings = rings)
    }

    /**
     * Watertight precision 3D involute-style annular spur gear ring with crisp chamfered tooth flanks.
     * Strictly outward normals and positive signed volume across all [teeth] trapezoidal teeth.
     */
    fun spurGearRing(
        cx: Float,
        cy: Float,
        zLow: Float,
        zHigh: Float,
        rInner: Float,
        rRoot: Float,
        rTip: Float,
        teeth: Int,
        bevel: Float = 0.0005f
    ) {
        val b = minOf(bevel, (zHigh - zLow) * 0.26f, (rRoot - rInner) * 0.35f)
        val n = teeth * 4
        // Tooth angular layout per period: valley [0..0.34], rising flank [0.34..0.46],
        // tip land [0.46..0.76], falling flank [0.76..0.88] -> 4 stations per tooth!
        val phaseFracs = floatArrayOf(0.00f, 0.36f, 0.48f, 0.84f)
        val phaseRadii = floatArrayOf(rRoot, rRoot, rTip, rTip)
        val period = (2.0 * PI) / teeth

        val stations = Array(n) { idx ->
            val tooth = idx / 4
            val sub = idx % 4
            val ang = (tooth + phaseFracs[sub]) * period
            val dx = cos(ang).toFloat()
            val dy = sin(ang).toFloat()
            val rOut = phaseRadii[sub]
            // 8-point closed cross-section loop oriented so (+theta) x (step) points strictly outward!
            arrayOf(
                V3(cx + dx * (rOut - b), cy + dy * (rOut - b), zLow),
                V3(cx + dx * rOut, cy + dy * rOut, zLow + b),
                V3(cx + dx * rOut, cy + dy * rOut, zHigh - b),
                V3(cx + dx * (rOut - b), cy + dy * (rOut - b), zHigh),
                V3(cx + dx * (rInner + b), cy + dy * (rInner + b), zHigh),
                V3(cx + dx * rInner, cy + dy * rInner, zHigh - b),
                V3(cx + dx * rInner, cy + dy * rInner, zLow + b),
                V3(cx + dx * (rInner + b), cy + dy * (rInner + b), zLow)
            )
        }

        for (i in 0 until n) {
            val j = (i + 1) % n
            val u0 = i.toFloat() / n
            val u1 = (i + 1).toFloat() / n
            val s0 = stations[i]
            val s1 = stations[j]
            for (p in 0 until 8) {
                val q = (p + 1) % 8
                facetQuad(s0[p], s1[p], s1[q], s0[q], u0, p / 8f, u1, (p + 1) / 8f)
            }
        }
    }

    /**
     * Watertight sculpted 3D Samurai Kabuto Crescent-Horn Crest (三日月前立て) with a crisp
     * beveled dorsal ridge tapering cleanly to razor-sharp crescent horn tips at ±[halfSpanDeg].
     */
    fun kabutoCrescentHorn(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        halfSpanDeg: Float,
        wBelly: Float,
        zBack: Float,
        zEdge: Float,
        zRidge: Float,
        steps: Int = 24
    ) {
        val halfSpanRad = halfSpanDeg * PI / 180.0
        fun arcPt(s: Float): V2 {
            val ang = s * halfSpanRad
            val x = cx + rx * (0.92f * sin(ang).toFloat() + 0.14f * s)
            val y = cy - ry * cos(ang).toFloat()
            return V2(x, y)
        }

        val pts = Array(steps + 1) { i ->
            val s = -1f + 2f * i / steps
            arcPt(s)
        }

        // Build 6-vertex strictly convex CCW beveled crescent cross-sections for interior stations 1..steps-1
        val rings = Array(steps - 1) { idx ->
            val i = idx + 1
            val s = -1f + 2f * i / steps
            val c = pts[i]
            val fwd = (pts[i + 1] - pts[i - 1]).unit()
            val left = fwd.left() // points radially inward toward crescent center; fwd x left = +Z
            val taper = cos(s * PI * 0.5).toFloat().coerceAtLeast(0.14f).pow(0.78f)
            val hw = wBelly * taper
            val zR = zEdge + (zRidge - zEdge) * (0.55f + 0.45f * taper)
            val zB = zEdge - (zEdge - zBack) * (0.55f + 0.45f * taper)
            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)
            arrayOf(
                p(-hw * 0.48f, zB),
                p(hw * 0.48f, zB),
                p(hw, zEdge),
                p(hw * 0.18f, zR),
                p(-hw * 0.18f, zR),
                p(-hw, zEdge)
            )
        }

        // Connect adjacent stations (outward CCW quads)
        for (r in 0 until rings.lastIndex) {
            val rA = rings[r]
            val rB = rings[r + 1]
            val u0 = (r + 1).toFloat() / steps
            val u1 = (r + 2).toFloat() / steps
            for (j in 0 until 6) {
                val k = (j + 1) % 6
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 6f, u1, (j + 1) / 6f)
            }
        }

        // Seal razor-sharp left horn tip (s = -1) & right horn tip (s = +1) cleanly
        val tipLeft = V3(pts.first().x, pts.first().y, zEdge)
        val tipRight = V3(pts.last().x, pts.last().y, zEdge)
        val firstRing = rings.first()
        val lastRing = rings.last()
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(firstRing[k], firstRing[j], tipLeft, 0f, 0.5f)
            facetTri(lastRing[j], lastRing[k], tipRight, 1f, 0.5f)
        }
    }

    /**
     * Full sculpted curved Japanese Katana assembly (shinogi-zukuri beveled curved blade with sori,
     * habaki collar, ornamental tsuba handguard, fuchi/kashira collars & diamond-wrapped tsuka hilt).
     * [sign] = +1 sweeps lower-left hilt to upper-right kissaki tip; [sign] = -1 mirrors across X = 0.
     */
    fun curvedKatanaAssembly(
        sign: Float,
        pivotY: Float,
        angleDeg: Float,
        zBack: Float,
        zMune: Float,
        zShinogi: Float,
        zHa: Float
    ) {
        val rad = angleDeg * PI / 180.0
        val ca = cos(rad).toFloat()
        val sa = sin(rad).toFloat()
        // Blade forward direction in XY: (+sign*ca, +sa); upward sori direction: (-sign*sa, +ca)
        val axisDir = V2(sign * ca, sa)
        val upDir = V2(-sign * sa, ca)
        val pivot = V2(0f, pivotY)

        fun bladeCenter(along: Float, soriOffset: Float = 0f): V2 =
            pivot + axisDir * along + upDir * soriOffset

        // 1. Curved Shinogi-Zukuri (鎬造り) Katana Blade from habaki (along = -0.041) to kissaki tip (along = +0.0955)
        val bladeStart = -0.0410f
        val bladeEnd = 0.0955f
        val stations = 18
        val curvePts = Array(stations + 1) { i ->
            val t = i.toFloat() / stations
            val along = bladeStart + (bladeEnd - bladeStart) * t
            val sori = 0.0054f * t * t
            bladeCenter(along, sori)
        }

        // Build 6-vertex shinogi-zukuri rings for stations 0..stations-1, converging cleanly to kissaki tip
        val bladeRings = Array(stations) { i ->
            val t = i.toFloat() / stations
            val c = curvePts[i]
            val fwd = (curvePts[min(stations, i + 1)] - curvePts[max(0, i - 1)]).unit()
            val left = fwd.left() // fwd x left = +Z strictly regardless of sign!

            // Authentic tapering: gentle distal taper along shinogi-ji, then crisp kissaki fukura sweep after yokote (t > 0.82)
            val widthEnv = if (t < 0.82f) {
                1.0f - 0.18f * (t / 0.82f)
            } else {
                val kt = (t - 0.82f) / 0.18f
                0.82f * (1f - 0.56f * kt * kt)
            }
            val wMune = 0.0044f * widthEnv
            val wHa = 0.0052f * widthEnv
            val thickEnv = 1.0f - 0.22f * t * t
            val zS = zBack + (zShinogi - zBack) * thickEnv
            val zM = zBack + (zMune - zBack) * thickEnv
            val zH = zBack + (zHa - zBack) * thickEnv

            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)

            // For sign > 0: +left is the upper Mune (spine) side, -left is the lower Ha (cutting edge).
            // For sign < 0: -left is the upper Mune (spine) side, +left is the lower Ha (cutting edge).
            // Both rings remain strictly convex & strictly CCW in (left, +Z)!
            if (sign > 0f) {
                arrayOf(
                    p(-wHa * 0.36f, zBack),
                    p(wMune * 0.72f, zBack),
                    p(wMune, zM),
                    p(wMune * 0.34f, zS),
                    p(-wHa * 0.16f, zS - 0.0004f),
                    p(-wHa, zH)
                )
            } else {
                arrayOf(
                    p(-wMune * 0.72f, zBack),
                    p(wHa * 0.36f, zBack),
                    p(wHa, zH),
                    p(wHa * 0.16f, zS - 0.0004f),
                    p(-wMune * 0.34f, zS),
                    p(-wMune, zM)
                )
            }
        }

        // Blade body bevel facets
        for (i in 0 until stations - 1) {
            val rA = bladeRings[i]
            val rB = bladeRings[i + 1]
            val u0 = i.toFloat() / stations
            val u1 = (i + 1).toFloat() / stations
            for (j in 0 until 6) {
                val k = (j + 1) % 6
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 6f, u1, (j + 1) / 6f)
            }
        }
        // Closed habaki root end cap (-fwd outward)
        val rootCenter = V3(curvePts[0].x, curvePts[0].y, (zBack + zShinogi) * 0.5f)
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(bladeRings[0][k], bladeRings[0][j], rootCenter, 0f, 0.5f)
        }
        // Razor Kissaki (切先) curved katana tip cap (+fwd outward, lifted slightly toward upper mune spine)
        val tipPos2D = curvePts.last() + upDir * 0.0012f
        val kissakiTip = V3(tipPos2D.x, tipPos2D.y, (zMune + zHa) * 0.5f)
        val lastBladeRing = bladeRings.last()
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(lastBladeRing[j], lastBladeRing[k], kissakiTip, 1f, 0.5f)
        }

        // Basis for oriented hilt/tsuba/habaki hardware (strictly right-handed: fwd3 x left3 = +Z)
        val fwd3 = V3(axisDir.x, axisDir.y, 0f).unit()
        val up3 = V3(0f, 0f, 1f)
        val left3 = up3.cross(fwd3).unit() // (-axisDir.y, axisDir.x, 0)

        // 2. Stepped Brass Habaki (鎺 — blade collar right ahead of the tsuba)
        val habakiC = bladeCenter(-0.0380f)
        orientedBeveledBlock(
            center = V3(habakiC.x, habakiC.y, (zBack + zShinogi + 0.0012f) * 0.5f),
            fwd = fwd3,
            left = left3,
            up = up3,
            halfL = 0.0036f,
            halfW = 0.0060f,
            halfH = (zShinogi - zBack) * 0.5f + 0.0006f,
            bevel = 0.0008f
        )

        // 3. Ornamental Samurai Tsuba (刀鍔 — handguard) oriented perpendicular to blade axis
        val tsubaC = bladeCenter(-0.0442f)
        val tsubaZMid = (zBack + zShinogi + 0.0020f) * 0.5f
        val tsubaHalfH = (zShinogi - zBack) * 0.5f + 0.0011f
        orientedBeveledBlock(
            center = V3(tsubaC.x, tsubaC.y, tsubaZMid),
            fwd = fwd3,
            left = left3,
            up = up3,
            halfL = 0.0028f,
            halfW = 0.0114f,
            halfH = tsubaHalfH,
            bevel = 0.0010f
        )
        // Twin ornamental sukashi rim bosses crowning both ends of the katana tsuba
        for (endS in listOf(-1f, 1f)) {
            val tipP = tsubaC + upDir * (endS * 0.0094f)
            boss(V3(tipP.x, tipP.y, 0f), r = 0.0025f, low = zBack + 0.0004f, high = zShinogi + 0.0016f, sides = 10, bevel = 0.30f)
        }

        // 4. Diamond-Wrapped Samurai Tsuka (柄 — hilt from along = -0.0470 to -0.0855)
        sweep(
            listOf(
                CabCut(bladeCenter(-0.0468f), 0.0044f, 0.98f),
                CabCut(bladeCenter(-0.0660f), 0.0042f, 1.00f),
                CabCut(bladeCenter(-0.0855f), 0.0045f, 0.98f)
            ),
            low = zBack + 0.0004f,
            high = zShinogi + 0.0006f,
            bevel = 0.40f
        )
        // Fuchi (collar next to tsuba) & Kashira (pommel cap at hilt butt)
        for (collarAlong in floatArrayOf(-0.0492f, -0.0856f)) {
            val cc = bladeCenter(collarAlong)
            orientedBeveledBlock(
                center = V3(cc.x, cc.y, (zBack + zShinogi + 0.0014f) * 0.5f),
                fwd = fwd3,
                left = left3,
                up = up3,
                halfL = 0.0022f,
                halfW = 0.0054f,
                halfH = (zShinogi - zBack) * 0.5f + 0.0008f,
                bevel = 0.0007f
            )
        }
        // 5 Sculpted Diamond-Wrapped Tsukaito (柄糸) Grip Chevrons along the hilt face
        for (k in 0 until 5) {
            val along = -0.0548f - k * 0.0064f
            val dc = bladeCenter(along)
            val lFwd = fwd3 * 0.0028f
            val lSide = left3 * 0.0038f
            val zBelt = zShinogi + 0.0004f
            val zTop = zShinogi + 0.0019f
            val zBot = zShinogi - 0.0012f
            val belt = arrayOf(
                V3(dc.x, dc.y, zBelt) + lFwd,
                V3(dc.x, dc.y, zBelt) + lSide,
                V3(dc.x, dc.y, zBelt) - lFwd,
                V3(dc.x, dc.y, zBelt) - lSide
            )
            val apexF = V3(dc.x, dc.y, zTop)
            val apexB = V3(dc.x, dc.y, zBot)
            for (e in 0 until 4) {
                val a = belt[e]
                val b = belt[(e + 1) % 4]
                facetTri(a, b, apexF, k / 4f, 0.5f)
                facetTri(b, a, apexB, k / 4f, 0.15f)
            }
        }
    }

    /**
     * Faceted Samurai Kamon Sun-Crest Medallion (家紋日輪紋章): stepped armored circular collar,
     * 8 alternating major/minor beveled sun-ray petals, inner ring & multi-tier faceted jewel dome.
     */
    fun kamonSunMedallion(
        cx: Float,
        cy: Float,
        outerR: Float,
        rayOuterR: Float,
        jewelR: Float,
        zBase: Float,
        zRingTop: Float,
        zRayTop: Float,
        zPeak: Float
    ) {
        val center = V3(cx, cy, 0f)
        // Stepped armored circular Kamon backing medallion
        lathe(
            segments = 32,
            center = center,
            rings = listOf(
                CabRing(0.0000f, zBase, 0f, -1f),
                CabRing(outerR * 0.96f, zBase, 0f, -1f),
                CabRing(outerR, zBase + 0.0008f, 1f, 0f),
                CabRing(outerR, zRingTop - 0.0012f, 1f, 0f),
                CabRing(outerR * 0.94f, zRingTop - 0.0004f, 0.60f, 0.80f),
                CabRing(outerR * 0.84f, zRingTop - 0.0004f, 0f, 1f),
                CabRing(outerR * 0.78f, zRingTop - 0.0014f, -0.60f, 0.80f),
                CabRing(outerR * 0.56f, zRingTop - 0.0014f, 0f, 1f),
                CabRing(0.0000f, zRingTop - 0.0010f, 0f, 1f)
            )
        )

        // Outer raised circular Kamon frame rail
        arc(
            center = V2(cx, cy),
            radius = outerR * 0.92f,
            width = outerR * 0.10f,
            low = zRingTop - 0.0022f,
            high = zRingTop,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 36
        )

        // 8 Faceted Beveled Kamon Sun-Ray Petals (cardinals longer than diagonals)
        val rayStar = List(16) { i ->
            val a = (i * 22.5) * PI / 180.0
            val isTip = i % 2 == 0
            val isMajor = (i / 2) % 2 == 0
            val r = when {
                !isTip -> jewelR * 0.82f
                isMajor -> rayOuterR
                else -> rayOuterR * 0.84f
            }
            V2(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r)
        }
        extrudeBeveledPoly(
            rayStar,
            zBack = zRingTop - 0.0024f,
            zFront = zRayTop,
            bevelXY = minOf(outerR * 0.055f, 0.0010f),
            bevelZ = minOf((zRayTop - zRingTop + 0.0024f) * 0.30f, 0.0012f)
        )

        // Inner stepped sun-crest bezel collar & 12-faceted brilliant crown jewel peaking cleanly at zPeak
        boss(center, r = jewelR * 1.08f, low = zRingTop - 0.0018f, high = zRayTop - 0.0002f, sides = 12, bevel = 0.28f)
        val zJBase = zRayTop - 0.0018f
        val zJMid = zJBase + (zPeak - zJBase) * 0.45f
        val zJShoulder = zJBase + (zPeak - zJBase) * 0.78f
        val zJTable = zJBase + (zPeak - zJBase) * 0.94f
        lathe(
            segments = 12,
            center = center,
            rings = listOf(
                CabRing(0.0000f, zJBase, 0f, -1f),
                CabRing(jewelR, zJBase, 0f, -1f),
                CabRing(jewelR, zJMid, 1f, 0f),
                CabRing(jewelR * 0.76f, zJShoulder, 0.65f, 0.76f),
                CabRing(jewelR * 0.42f, zJTable, 0.35f, 0.94f),
                CabRing(0.0000f, zPeak, 0f, 1f)
            )
        )
    }

    /**
     * Watertight sculpted 3D feathered archangel wing quill curving gracefully from [root] to [tip]
     * with a crisp raised central rachis ridge (`zRidge`), beveled vane edges (`zEdge`), and closed
     * beveled back (`zBack`). [archSign] = +1 arches toward +left; -1 arches toward -left.
     */
    fun seraphFeatherBlade(
        root: V2,
        tip: V2,
        archSign: Float,
        archAmt: Float,
        maxHalfW: Float,
        zBack: Float,
        zEdge: Float,
        zRidge: Float,
        steps: Int = 10
    ) {
        require(steps >= 4)
        val chord = tip - root
        val uDir = chord.unit()
        // Arch normal points upward on both left & right wings when archSign matches wing sign
        val archDir = uDir.left() * (if (archSign >= 0f) 1f else -1f)

        val pts = Array(steps + 1) { i ->
            val t = i.toFloat() / steps
            val arch = sin(t * PI.toFloat()).coerceAtLeast(0f) * (1f - 0.15f * t)
            root + chord * t + archDir * (archAmt * arch)
        }

        // Build 6-vertex strictly convex CCW beveled feather rings for stations 0..steps-1
        val rings = Array(steps) { i ->
            val t = i.toFloat() / steps
            val c = pts[i]
            val fwd = (pts[min(steps, i + 1)] - pts[max(0, i - 1)]).unit()
            val left = fwd.left() // fwd x left = +Z strictly regardless of wing side
            // Organic archangel feather silhouette: full beveled mid-vane tapering cleanly to quill tip
            val wEnv = (0.36f + 0.64f * sin(t.pow(0.76f) * PI.toFloat()).coerceAtLeast(0f)) * (1f - 0.20f * t * t)
            val hw = (maxHalfW * wEnv).coerceAtLeast(maxHalfW * 0.22f)
            val thickEnv = 1.0f - 0.24f * t * t
            val zR = zEdge + (zRidge - zEdge) * thickEnv
            val zB = zEdge - (zEdge - zBack) * thickEnv
            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)
            arrayOf(
                p(-hw * 0.44f, zB),
                p(hw * 0.44f, zB),
                p(hw, zEdge),
                p(hw * 0.15f, zR),
                p(-hw * 0.15f, zR),
                p(-hw, zEdge)
            )
        }

        // Faceted beveled feather vane bands (strictly outward CCW)
        for (i in 0 until steps - 1) {
            val rA = rings[i]
            val rB = rings[i + 1]
            val u0 = i.toFloat() / steps
            val u1 = (i + 1).toFloat() / steps
            for (j in 0 until 6) {
                val k = (j + 1) % 6
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 6f, u1, (j + 1) / 6f)
            }
        }

        // Closed pinion root cap (-fwd outward)
        val rootCenter = V3(pts[0].x, pts[0].y, (zBack + zRidge) * 0.5f)
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(rings[0][k], rings[0][j], rootCenter, 0f, 0.5f)
        }

        // Crisp pointed feather quill tip cap (+fwd outward)
        val tipPt = V3(pts[steps].x, pts[steps].y, zEdge + (zRidge - zEdge) * 0.18f)
        val lastRing = rings.last()
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(lastRing[j], lastRing[k], tipPt, 1f, 0.5f)
        }
    }

    /**
     * Watertight pointed Gothic Cathedral Ogive Arch tracery rib sweeping symmetrically from
     * `(rInner, angleCenter - halfSpan)` up to a sharp Gothic cusp at `(rPeak, angleCenter)`
     * and back down to `(rInner, angleCenter + halfSpan)` — leaving a genuinely pierced rose-window aperture!
     */
    fun gothicRoseArchPetal(
        cx: Float,
        cy: Float,
        angleCenterRad: Float,
        halfSpanRad: Float,
        rInner: Float,
        rPeak: Float,
        barWidth: Float,
        zLow: Float,
        zHigh: Float
    ) {
        val halfSteps = 6
        val path = buildList {
            // Left lancet curve climbing from base to pointed cathedral apex
            for (k in 0..halfSteps) {
                val u = k.toFloat() / halfSteps
                val ang = angleCenterRad - halfSpanRad * (1f - u).pow(1.22f)
                val r = rInner + (rPeak - rInner) * sin(u * PI * 0.5).toFloat().pow(0.86f)
                val w = barWidth * (0.92f + 0.14f * sin(u * PI.toFloat()))
                val h = 0.88f + 0.12f * u
                add(CabCut(V2(cx + cos(ang) * r, cy + sin(ang) * r), w, h))
            }
            // Right lancet curve descending symmetrically from cathedral apex back to inner collar
            for (k in 1..halfSteps) {
                val u = 1f - k.toFloat() / halfSteps
                val ang = angleCenterRad + halfSpanRad * (1f - u).pow(1.22f)
                val r = rInner + (rPeak - rInner) * sin(u * PI * 0.5).toFloat().pow(0.86f)
                val w = barWidth * (0.92f + 0.14f * sin(u * PI.toFloat()))
                val h = 0.88f + 0.12f * u
                add(CabCut(V2(cx + cos(ang) * r, cy + sin(ang) * r), w, h))
            }
        }
        sweep(path, low = zLow, high = zHigh, bevel = 0.44f)
    }

    /**
     * Watertight blazing 8-Point Faceted Star Sapphire Crystal Boss (4 cardinal rays, 4 diagonal rays,
     * 8 sharp crystal valleys) rising through multi-tier star-cut bevel facets to a radiant star apex at [zPeak].
     */
    fun starSapphireBoss(
        cx: Float,
        cy: Float,
        rCardinal: Float,
        rDiagonal: Float,
        rValley: Float,
        zBase: Float,
        zGirdle: Float,
        zCrown1: Float,
        zCrown2: Float,
        zTable: Float,
        zPeak: Float
    ) {
        fun starRing(scale: Float, z: Float): Array<V3> = Array(16) { i ->
            val ang = (i * 22.5) * PI / 180.0
            val r = when {
                i % 4 == 0 -> rCardinal * scale
                i % 4 == 2 -> rDiagonal * scale
                else -> rValley * scale
            }
            V3(cx + cos(ang).toFloat() * r, cy + sin(ang).toFloat() * r, z)
        }

        val r0 = starRing(0.94f, zBase)
        val r1 = starRing(1.00f, zGirdle)
        val r2 = starRing(0.76f, zCrown1)
        val r3 = starRing(0.46f, zCrown2)
        val r4 = starRing(0.22f, zTable)
        val pBot = V3(cx, cy, zBase)
        val pTop = V3(cx, cy, zPeak)

        for (i in 0 until 16) {
            val j = (i + 1) % 16
            val u0 = i / 16f
            val u1 = (i + 1) / 16f
            facetTri(r0[j], r0[i], pBot, 0.5f, 0.0f)
            facetQuad(r0[i], r0[j], r1[j], r1[i], u0, 0.08f, u1, 0.24f)
            facetQuad(r1[i], r1[j], r2[j], r2[i], u0, 0.24f, u1, 0.50f)
            facetQuad(r2[i], r2[j], r3[j], r3[i], u0, 0.50f, u1, 0.76f)
            facetQuad(r3[i], r3[j], r4[j], r4[i], u0, 0.76f, u1, 0.94f)
            facetTri(r4[i], r4[j], pTop, 0.5f, 1.0f)
        }
    }

    /**
     * Emits a zigzagging beveled dorsal lightning ridge as discrete straight segments united by
     * crisp octagonal elbow studs so acute lightning reversals never pinch or invert normals.
     */
    fun jaggedRidgeSegments(
        nodes: List<Triple<V2, Float, Float>>,
        low: Float,
        high: Float
    ) {
        if (nodes.size < 2) return
        for (i in 0 until nodes.lastIndex) {
            val (p0, w0, h0) = nodes[i]
            val (p1, w1, h1) = nodes[i + 1]
            sweep(
                listOf(CabCut(p0, w0, h0), CabCut(p1, w1, h1)),
                low = low,
                high = high,
                bevel = 0.44f
            )
            if (i > 0) {
                val topZ = low + (high - low) * h0
                boss(V3(p0.x, p0.y, 0f), r = w0 * 1.06f, low = low, high = topZ, sides = 8, bevel = 0.32f)
            }
        }
    }

    /**
     * Watertight smooth turned toroidal discharge ring (for Raijin Tesla Coil topload).
     * Closed cyclic cross-section with exact bit-identical seam ring and strictly outward analytical normals.
     */
    fun torusRing(
        center: V3,
        majorR: Float,
        minorR: Float,
        zCenter: Float,
        radialSegs: Int,
        tubeSegs: Int
    ) {
        val rings = List(tubeSegs + 1) { i ->
            val idx = i % tubeSegs
            val phi = 2.0 * PI * idx / tubeSegs
            val nr = sin(phi).toFloat()
            val nz = -cos(phi).toFloat()
            CabRing(majorR + minorR * nr, zCenter + minorR * nz, nr, nz)
        }
        lathe(segments = radialSegs, center = center, rings = rings)
    }

    /**
     * Watertight miniature Japanese Taiko Thunder Drum (雷太鼓) with barrel-swelled hoop rim,
     * recessed taut drumhead skin, and embossed 3D Mitsudomoe (三つ巴) relief swirl.
     * Uses 20 radial segments (divisible by 4) so 0/90/180/270 deg poles sit at exact ±[outerR].
     */
    fun tomoeThunderDrum(
        cx: Float,
        cy: Float,
        outerR: Float,
        zBack: Float,
        zRimTop: Float,
        zFace: Float,
        zRelief: Float,
        phaseDeg: Float
    ) {
        val profile = listOf(
            0.0000f to zBack,
            outerR * 0.84f to zBack,
            outerR * 0.96f to (zBack + 0.0008f),
            outerR to (zBack + 0.0020f),
            outerR to (zRimTop - 0.0020f),
            outerR * 0.95f to (zRimTop - 0.0006f),
            outerR * 0.90f to zRimTop,
            outerR * 0.82f to zRimTop,
            outerR * 0.76f to (zFace + 0.0004f),
            outerR * 0.70f to zFace,
            0.0000f to (zFace + 0.00018f)
        )
        val rings = profile.mapIndexed { i, (r, z) ->
            when {
                i == 0 -> CabRing(r, z, 0f, -1f)
                i == profile.lastIndex -> CabRing(r, z, 0f, 1f)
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
                    CabRing(r, z, nr / nl, nz / nl)
                }
            }
        }
        lathe(segments = 20, center = V3(cx, cy, 0f), rings = rings)

        // Embossed 3D Mitsudomoe (三つ巴) relief commas on the taut drumhead
        val rHeadOrbit = outerR * 0.34f
        val rTailOrbit = outerR * 0.46f
        for (k in 0 until 3) {
            val baseDeg = phaseDeg + k * 120.0
            val a0 = baseDeg * PI / 180.0
            boss(
                V3(cx + cos(a0).toFloat() * rHeadOrbit, cy + sin(a0).toFloat() * rHeadOrbit, 0f),
                r = outerR * 0.17f,
                low = zFace - 0.0003f,
                high = zRelief,
                sides = 8,
                bevel = 0.32f
            )
            val tailSteps = 4
            val tailPath = List(tailSteps + 1) { s ->
                val t = s.toFloat() / tailSteps
                val ang = (baseDeg - 76.0 * t) * PI / 180.0
                val rad = rHeadOrbit + (rTailOrbit - rHeadOrbit) * sin(t * PI.toFloat() * 0.72f)
                val w = outerR * (0.115f - 0.055f * t)
                CabCut(V2(cx + cos(ang).toFloat() * rad, cy + sin(ang).toFloat() * rad), w, 1.0f - 0.25f * t)
            }
            sweep(tailPath, low = zFace - 0.0003f, high = zRelief - 0.00025f, bevel = 0.42f)
        }
    }

    /**
     * Watertight 8-facet diamond crystal plume blade sweeping from [root] to sharp spear [tip]
     * with crisp razor diamond dorsal ridge (`zRidge`), upper crown facets (`zCrown`), sharp
     * girdle edges (`zEdge`), and faceted pavilion keel (`zBack`). Symmetric for left & right wings!
     */
    fun facetedCrystalPlume(
        root: V2,
        tip: V2,
        archSign: Float,
        archAmt: Float,
        maxHalfW: Float,
        zBack: Float,
        zEdge: Float,
        zCrown: Float,
        zRidge: Float,
        steps: Int = 12
    ) {
        require(steps >= 4)
        val chord = tip - root
        val uDir = chord.unit()
        val archDir = uDir.left() * (if (archSign >= 0f) 1f else -1f)

        val pts = Array(steps + 1) { i ->
            val t = i.toFloat() / steps
            val arch = sin(t * PI.toFloat()).coerceAtLeast(0f) * (1f - 0.16f * t)
            root + chord * t + archDir * (archAmt * arch)
        }

        // 8-vertex strictly convex CCW faceted diamond cross-section at stations 0..steps-1
        val rings = Array(steps) { i ->
            val t = i.toFloat() / steps
            val c = pts[i]
            val fwd = (pts[min(steps, i + 1)] - pts[max(0, i - 1)]).unit()
            val left = fwd.left() // fwd x left = +Z strictly regardless of wing side!
            val wEnv = (0.34f + 0.66f * sin(t.pow(0.74f) * PI.toFloat()).coerceAtLeast(0f)) * (1f - 0.22f * t * t)
            val hw = (maxHalfW * wEnv).coerceAtLeast(maxHalfW * 0.20f)
            val thickEnv = 1.0f - 0.26f * t * t
            val zR = zEdge + (zRidge - zEdge) * thickEnv
            val zC = zEdge + (zCrown - zEdge) * thickEnv
            val zB = zEdge - (zEdge - zBack) * thickEnv
            val zP = zB + (zEdge - zB) * 0.38f

            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)
            arrayOf(
                p(0f, zB),
                p(hw * 0.56f, zP),
                p(hw, zEdge),
                p(hw * 0.50f, zC),
                p(0f, zR),
                p(-hw * 0.50f, zC),
                p(-hw, zEdge),
                p(-hw * 0.56f, zP)
            )
        }

        for (i in 0 until steps - 1) {
            val rA = rings[i]
            val rB = rings[i + 1]
            val u0 = i.toFloat() / steps
            val u1 = (i + 1).toFloat() / steps
            for (j in 0 until 8) {
                val k = (j + 1) % 8
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 8f, u1, (j + 1) / 8f)
            }
        }

        // Closed root seal (-fwd outward)
        val rootCenter = V3(pts[0].x, pts[0].y, (zBack + zRidge) * 0.5f)
        for (j in 0 until 8) {
            val k = (j + 1) % 8
            facetTri(rings[0][k], rings[0][j], rootCenter, 0f, 0.5f)
        }

        // Razor faceted crystal spear tip (+fwd outward)
        val tipPt = V3(pts[steps].x, pts[steps].y, zEdge + (zRidge - zEdge) * 0.16f)
        val lastRing = rings.last()
        for (j in 0 until 8) {
            val k = (j + 1) % 8
            facetTri(lastRing[j], lastRing[k], tipPt, 1f, 0.5f)
        }
    }

    /**
     * Watertight 8-faceted beveled side-frame diamond lozenge crystal gem with stepped bezel
     * backing collar, crisp crystal girdle, 8 lower + 8 upper crown facets, and flat diamond table.
     */
    fun facetedDiamondLozengeGem(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        zBase: Float,
        zBezelFoot: Float,
        zBezelTop: Float,
        zStepIn: Float,
        zGirdle: Float,
        zCrownMid: Float,
        zTable: Float,
        uBase: Float
    ) {
        fun lozengeRing(scale: Float, z: Float): Array<V3> {
            val a = rx * scale
            val b = ry * scale
            val sx = a * 0.56f
            val sy = b * 0.56f
            // Strictly convex CCW 8-point diamond lozenge spanning exact [-a, +a] x [-b, +b]
            return arrayOf(
                V3(cx + a, cy, z),
                V3(cx + sx, cy + sy, z),
                V3(cx, cy + b, z),
                V3(cx - sx, cy + sy, z),
                V3(cx - a, cy, z),
                V3(cx - sx, cy - sy, z),
                V3(cx, cy - b, z),
                V3(cx + sx, cy - sy, z)
            )
        }

        val r0 = lozengeRing(0.95f, zBase)
        val r1 = lozengeRing(1.00f, zBezelFoot)
        val r2 = lozengeRing(1.00f, zBezelTop)
        val r3 = lozengeRing(0.86f, zStepIn)
        val r4 = lozengeRing(0.88f, zGirdle)
        val r5 = lozengeRing(0.64f, zCrownMid)
        val r6 = lozengeRing(0.36f, zTable)
        val pBot = V3(cx, cy, zBase)
        val pTop = V3(cx, cy, zTable)

        for (i in 0 until 8) {
            val j = (i + 1) % 8
            val u0 = uBase
            val u1 = uBase
            // Closed bezel backing underside (-Z)
            facetTri(r0[j], r0[i], pBot, u0, 0.02f)
            // Bezel backing step chamfer & outer rim
            facetQuad(r0[i], r0[j], r1[j], r1[i], u0, 0.04f, u1, 0.08f)
            facetQuad(r1[i], r1[j], r2[j], r2[i], u0, 0.08f, u1, 0.14f)
            // Crisp inward dark bezel backing step shelf
            facetQuad(r2[i], r2[j], r3[j], r3[i], u0, 0.14f, u1, 0.18f)
            // Crisp diamond crystal girdle wall
            facetQuad(r3[i], r3[j], r4[j], r4[i], u0, 0.18f, u1, 0.24f)
            // 8 lower crown facets
            facetQuad(r4[i], r4[j], r5[j], r5[i], u0, 0.24f, u1, 0.36f)
            // 8 upper crown facets converging to flat diamond table
            facetQuad(r5[i], r5[j], r6[j], r6[i], u0, 0.36f, u1, 0.46f)
            // Crisp flat octagonal diamond table (+Z)
            facetTri(r6[i], r6[j], pTop, u0, 0.50f)
        }
    }

    /**
     * Watertight multi-chamfered curved stage cradle loft with smooth U-interpolated specular normals
     * across [centerSteps] curved segments and [cheekSteps] softly rounded elliptical entry cheek stations
     * at each flank (12-vertex strictly convex CCW bullnose-beveled cross-section).
     */
    fun sculptedStageCradle(
        centerSteps: Int,
        cheekSteps: Int,
        halfSpanCore: Float,
        cheekExtend: Float,
        yBotFn: (Float) -> Float,
        yTopFn: (Float) -> Float,
        zBack: Float,
        zDeckFn: (Float) -> Float
    ) {
        data class CradleStation(val x: Float, val yBot: Float, val yTop: Float, val zDeck: Float)

        val stations = ArrayList<CradleStation>(centerSteps + cheekSteps * 2 + 1)
        val yBotEnd = yBotFn(1f)
        val yTopEnd = yTopFn(1f)
        val yMidEnd = (yBotEnd + yTopEnd) * 0.5f
        val yHalfEnd = (yTopEnd - yBotEnd) * 0.5f
        val zDeckEnd = zDeckFn(1f)

        // Left softly rounded elliptical entry cheek (strictly ascending x from -(core+extend) -> -core)
        for (s in 0 until cheekSteps) {
            val phi = (PI * 0.5 * s / cheekSteps)
            val cosP = cos(phi).toFloat()
            val sinP = sin(phi).toFloat()
            val x = -(halfSpanCore + cheekExtend * cosP)
            val hScale = 0.44f + 0.56f * sinP.pow(0.75f)
            val zScale = 0.46f + 0.54f * sinP.pow(0.70f)
            val yB = yMidEnd - yHalfEnd * hScale
            val yT = yMidEnd + yHalfEnd * hScale
            val zD = zBack + (zDeckEnd - zBack) * zScale
            stations.add(CradleStation(x, yB, yT, zD))
        }
        // Smooth parabolic curved cradle body
        for (i in 0..centerSteps) {
            val t = -1f + 2f * i / centerSteps
            stations.add(CradleStation(t * halfSpanCore, yBotFn(t), yTopFn(t), zDeckFn(t)))
        }
        // Right softly rounded elliptical entry cheek (strictly ascending x from +core -> +(core+extend))
        for (s in 1..cheekSteps) {
            val phi = (PI * 0.5 * (cheekSteps - s) / cheekSteps)
            val cosP = cos(phi).toFloat()
            val sinP = sin(phi).toFloat()
            val x = halfSpanCore + cheekExtend * cosP
            val hScale = 0.44f + 0.56f * sinP.pow(0.75f)
            val zScale = 0.46f + 0.54f * sinP.pow(0.70f)
            val yB = yMidEnd - yHalfEnd * hScale
            val yT = yMidEnd + yHalfEnd * hScale
            val zD = zBack + (zDeckEnd - zBack) * zScale
            stations.add(CradleStation(x, yB, yT, zD))
        }

        // 12-vertex strictly convex CCW bullnose-beveled cross-section (viewed from +X)
        val rings = stations.map { st ->
            val h = (st.yTop - st.yBot).coerceAtLeast(0.002f)
            val d = (st.zDeck - zBack).coerceAtLeast(0.001f)
            val bB = minOf(0.0007f, h * 0.14f, d * 0.24f)
            val rY = minOf(0.0025f, h * 0.24f)
            val rZ = minOf(0.0016f, d * 0.40f)
            arrayOf(
                V3(st.x, st.yBot + bB, zBack),
                V3(st.x, st.yTop - bB, zBack),
                V3(st.x, st.yTop, zBack + bB),
                V3(st.x, st.yTop, st.zDeck - rZ),
                V3(st.x, st.yTop - rY * 0.28f, st.zDeck - rZ * 0.34f),
                V3(st.x, st.yTop - rY * 0.72f, st.zDeck - rZ * 0.08f),
                V3(st.x, st.yTop - rY, st.zDeck),
                V3(st.x, st.yBot + rY, st.zDeck),
                V3(st.x, st.yBot + rY * 0.72f, st.zDeck - rZ * 0.08f),
                V3(st.x, st.yBot + rY * 0.28f, st.zDeck - rZ * 0.34f),
                V3(st.x, st.yBot, st.zDeck - rZ),
                V3(st.x, st.yBot, zBack + bB)
            )
        }

        val xMin = stations.first().x
        val xSpan = (stations.last().x - xMin).coerceAtLeast(1e-6f)
        for (j in 0 until 12) {
            val k = (j + 1) % 12
            val v0 = j / 12f
            val v1 = (j + 1) / 12f
            for ((i, ring) in rings.withIndex()) {
                val a = ring[j]
                val b = ring[k]
                val prev = rings[max(0, i - 1)]
                val next = rings[min(rings.lastIndex, i + 1)]
                val n = (b - a).cross((next[j] - prev[j]) + (next[k] - prev[k])).unit()
                val u = (stations[i].x - xMin) / xSpan
                val start = vertex(a, n, u, v0)
                vertex(b, n, u, v1)
                if (i > 0) quad(start - 2, start - 1, start + 1, start)
            }
        }

        // Closed convex end-cap seals at both softly rounded cheek noses
        for (i in listOf(0, rings.lastIndex)) {
            val st = stations[i]
            val n = if (i == 0) V3(-1f, 0f, 0f) else V3(1f, 0f, 0f)
            val ySpan = (st.yTop - st.yBot).coerceAtLeast(1e-6f)
            val zSpan = (st.zDeck - zBack).coerceAtLeast(1e-6f)
            val start = vertexCount
            for (p in rings[i]) vertex(p, n, (p.y - st.yBot) / ySpan, (p.z - zBack) / zSpan)
            for (j in 1..10) {
                if (i == 0) triangle(start, start + j + 1, start + j)
                else triangle(start, start + j, start + j + 1)
            }
        }
    }

    /**
     * Bold double-beveled vintage Art-Deco 3D "V" brass crest with crisp horizontal upper serifs
     * and a proud inner specular ridge peaking at [zHigh].
     */
    fun sculptedArtDecoV(
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        stroke: Float,
        zLow: Float,
        zMid: Float,
        zHigh: Float
    ) {
        val topY = cy + halfH
        val botY = cy - halfH
        val serifY = topY - stroke * 0.72f
        val innerBotY = botY + stroke * 1.38f
        val serifInX = (halfW - stroke * 0.58f).coerceAtLeast(stroke * 0.5f)
        val outerNeckX = halfW - stroke * 0.34f
        val innerTopX = (halfW - stroke * 1.18f).coerceAtLeast(stroke * 0.25f)
        val botHalfW = stroke * 0.42f

        // 1. Main sculpted beveled Art-Deco "V" serifed brass body (concave simple polygon -> ear-clipped!)
        val vPoly = listOf(
            V2(cx - halfW, topY),
            V2(cx - innerTopX, topY),
            V2(cx - innerTopX, serifY),
            V2(cx - innerTopX + stroke * 0.14f, serifY),
            V2(cx, innerBotY),
            V2(cx + innerTopX - stroke * 0.14f, serifY),
            V2(cx + innerTopX, serifY),
            V2(cx + innerTopX, topY),
            V2(cx + halfW, topY),
            V2(cx + halfW, serifY),
            V2(cx + outerNeckX, serifY),
            V2(cx + botHalfW, botY),
            V2(cx - botHalfW, botY),
            V2(cx - outerNeckX, serifY),
            V2(cx - halfW, serifY)
        )
        extrudeBeveledPoly(
            vPoly,
            zBack = zLow,
            zFront = zMid,
            bevelXY = minOf(stroke * 0.18f, 0.0012f),
            bevelZ = minOf((zMid - zLow) * 0.28f, 0.0018f)
        )

        // 2. Proud sharp-crested inner V specular ridge sweeping down to the sharp V apex at z = zHigh!
        val ridgeX = (outerNeckX + innerTopX) * 0.5f
        val ridgeW = stroke * 0.24f
        sweep(
            listOf(
                CabCut(V2(cx - ridgeX, topY - stroke * 0.32f), ridgeW * 0.88f, 0.90f),
                CabCut(V2(cx - ridgeX * 0.46f, cy - halfH * 0.08f), ridgeW, 0.98f),
                CabCut(V2(cx, botY + stroke * 0.55f), ridgeW * 1.05f, 1.00f),
                CabCut(V2(cx + ridgeX * 0.46f, cy - halfH * 0.08f), ridgeW, 0.98f),
                CabCut(V2(cx + ridgeX, topY - stroke * 0.32f), ridgeW * 0.88f, 0.90f)
            ),
            low = zMid - (zHigh - zMid) * 0.65f,
            high = zHigh,
            bevel = 0.45f
        )

        // 3. Crisp top serif bevel cap bars flanking left & right upper arms
        for (sign in listOf(-1f, 1f)) {
            val ax = cx + sign * (halfW - stroke * 0.14f)
            val bx = cx + sign * (innerTopX + stroke * 0.14f)
            val lo = min(ax, bx)
            val hi = max(ax, bx)
            if (hi - lo > 0.002f) {
                sweep(
                    listOf(
                        CabCut(V2(lo, topY - stroke * 0.34f), ridgeW * 0.78f, 0.92f),
                        CabCut(V2(hi, topY - stroke * 0.34f), ridgeW * 0.78f, 0.92f)
                    ),
                    low = zMid - (zHigh - zMid) * 0.55f,
                    high = zHigh - (zHigh - zMid) * 0.18f,
                    bevel = 0.42f
                )
            }
        }
    }

    /**
     * Watertight crisp sharp-beveled metallic octagonal chain link with a recessed forged center stud.
     * Built with explicit sharp-crested facets (no soft clay rounding) so every edge flashes metallically.
     */
    fun facetedChainLink(
        cx: Float,
        cy: Float,
        zLow: Float,
        zHigh: Float,
        angleRad: Float,
        halfLen: Float,
        halfWid: Float,
        barWidth: Float
    ) {
        val ca = cos(angleRad)
        val sa = sin(angleRad)
        fun toWorld(lx: Float, ly: Float, z: Float): V3 =
            V3(cx + lx * ca - ly * sa, cy + lx * sa + ly * ca, z)

        fun octagon2D(hl: Float, hw: Float): Array<V2> {
            val ch = minOf(hw * 0.44f, hl * 0.34f)
            // Strictly CCW 8-vertex forged elongated octagon
            return arrayOf(
                V2(-hl + ch, -hw),
                V2(hl - ch, -hw),
                V2(hl, -hw + ch),
                V2(hl, hw - ch),
                V2(hl - ch, hw),
                V2(-hl + ch, hw),
                V2(-hl, hw - ch),
                V2(-hl, -hw + ch)
            )
        }

        val li = (halfLen - barWidth).coerceAtLeast(halfLen * 0.45f)
        val wi = (halfWid - barWidth).coerceAtLeast(halfWid * 0.35f)
        val lm = (halfLen + li) * 0.5f
        val wm = (halfWid + wi) * 0.5f

        val outer2D = octagon2D(halfLen, halfWid)
        val mid2D = octagon2D(lm, wm)
        val inner2D = octagon2D(li, wi)

        val zShoulder = zHigh - (zHigh - zLow) * 0.38f

        val oBot = Array(8) { i -> toWorld(outer2D[i].x, outer2D[i].y, zLow) }
        val oMid = Array(8) { i -> toWorld(outer2D[i].x, outer2D[i].y, zShoulder) }
        val crest = Array(8) { i -> toWorld(mid2D[i].x, mid2D[i].y, zHigh) }
        val iMid = Array(8) { i -> toWorld(inner2D[i].x, inner2D[i].y, zShoulder) }
        val iBot = Array(8) { i -> toWorld(inner2D[i].x, inner2D[i].y, zLow) }

        for (i in 0 until 8) {
            val j = (i + 1) % 8
            val u0 = i / 8f
            val u1 = (i + 1) / 8f
            // Crisp vertical outer metallic flank (+outward)
            facetQuad(oBot[i], oBot[j], oMid[j], oMid[i], u0, 0.0f, u1, 0.3f)
            // Razor 45-deg outer crown bevel (+outward, +Z)
            facetQuad(oMid[i], oMid[j], crest[j], crest[i], u0, 0.3f, u1, 0.5f)
            // Razor 45-deg inner aperture bevel (-outward, +Z)
            facetQuad(crest[i], crest[j], iMid[j], iMid[i], u0, 0.5f, u1, 0.7f)
            // Crisp vertical inner aperture wall (-outward)
            facetQuad(iMid[i], iMid[j], iBot[j], iBot[i], u0, 0.7f, u1, 1.0f)
            // Flat back seating face (-Z)
            facetQuad(iBot[i], iBot[j], oBot[j], oBot[i], u0, 0.0f, u1, 1.0f)
        }

        // Recessed forged center crossbar stud + faceted octagonal center rivet stud
        val zStudTop = zHigh - (zHigh - zLow) * 0.24f
        val barHalfX = (barWidth * 0.62f).coerceAtMost(li * 0.45f)
        val barHalfY = (wi + barWidth * 0.35f)
        val crossPts = listOf(
            V2(-barHalfX, -barHalfY),
            V2(barHalfX, -barHalfY),
            V2(barHalfX, barHalfY),
            V2(-barHalfX, barHalfY)
        ).map { p -> V2(cx + p.x * ca - p.y * sa, cy + p.x * sa + p.y * ca) }
        extrudeBeveledPoly(crossPts, zBack = zLow, zFront = zStudTop - 0.0006f, bevelXY = 0.0004f, bevelZ = 0.0006f)

        // Recessed faceted octagonal center stud rivet sitting visibly below the outer link crest
        boss(V3(cx, cy, 0f), minOf(wi * 0.85f, 0.0030f), zLow + 0.0004f, zStudTop, sides = 8, bevel = 0.32f)
    }

    /**
     * Watertight polar-to-rectangle annular 3D sculpted wall:
     * Connects a circular inner portal (cx, cy, rInner) seamlessly to an outer bounding rectangle
     * [xMin..xMax] x [yMin..yMax] with arbitrary 3D sculpted Z depth!
     * Set [smoothFront] and [smoothInnerWall] true for seamless CNC-machined specular shading.
     */
    fun polarRectShell(
        cx: Float,
        cy: Float,
        rInner: Float,
        xMin: Float,
        xMax: Float,
        yMin: Float,
        yMax: Float,
        segments: Int,
        radialSteps: Int,
        zBackFn: (Float, Float) -> Float,
        zFrontFn: (Float, Float) -> Float,
        smoothFront: Boolean = false,
        smoothInnerWall: Boolean = false
    ) {
        val fRing = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }
        val bRing = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }
        val dirX = FloatArray(segments)
        val dirY = FloatArray(segments)

        for (i in 0 until segments) {
            val angle = (2.0 * PI * i / segments).toFloat()
            val dx = cos(angle)
            val dy = sin(angle)
            dirX[i] = dx
            dirY[i] = dy
            val rOuter = rayRectDistance(cx, cy, dx, dy, xMin, xMax, yMin, yMax).coerceAtLeast(rInner + 0.003f)
            for (s in 0..radialSteps) {
                val frac = s.toFloat() / radialSteps
                val r = rInner + (rOuter - rInner) * frac
                val px = cx + dx * r
                val py = cy + dy * r
                fRing[s][i] = V3(px, py, zFrontFn(frac, angle))
                bRing[s][i] = V3(px, py, zBackFn(frac, angle))
            }
        }

        // Front annular face
        if (smoothFront) {
            // Area-weighted smooth vertex normal accumulation across all incident triangles (zero seam at i = 0)
            val normAcc = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }
            for (s in 0 until radialSteps) {
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val p00 = fRing[s][i]
                    val p10 = fRing[s + 1][i]
                    val p11 = fRing[s + 1][j]
                    val p01 = fRing[s][j]
                    val n1 = (p10 - p00).cross(p11 - p00)
                    val n2 = (p11 - p00).cross(p01 - p00)
                    normAcc[s][i] = normAcc[s][i] + n1 + n2
                    normAcc[s + 1][i] = normAcc[s + 1][i] + n1
                    normAcc[s + 1][j] = normAcc[s + 1][j] + n1 + n2
                    normAcc[s][j] = normAcc[s][j] + n2
                }
            }
            val fIdx = Array(radialSteps + 1) { IntArray(segments + 1) }
            for (s in 0..radialSteps) {
                val v = s.toFloat() / radialSteps
                for (i in 0..segments) {
                    val wrap = i % segments
                    val n = normAcc[s][wrap].unit()
                    fIdx[s][i] = vertex(fRing[s][wrap], n, i.toFloat() / segments, v)
                }
            }
            for (s in 0 until radialSteps) {
                for (i in 0 until segments) {
                    quad(fIdx[s][i], fIdx[s + 1][i], fIdx[s + 1][i + 1], fIdx[s][i + 1])
                }
            }
        } else {
            for (s in 0 until radialSteps) {
                val v0 = s.toFloat() / radialSteps
                val v1 = (s + 1).toFloat() / radialSteps
                for (i in 0 until segments) {
                    val j = (i + 1) % segments
                    val u0 = i.toFloat() / segments
                    val u1 = (i + 1).toFloat() / segments
                    // (+r) x (+theta) = +Z outward front
                    facetQuad(fRing[s][i], fRing[s + 1][i], fRing[s + 1][j], fRing[s][j], u0, v0, u1, v1)
                }
            }
        }

        // Back annular face (flat -Z outward)
        for (s in 0 until radialSteps) {
            val v0 = s.toFloat() / radialSteps
            val v1 = (s + 1).toFloat() / radialSteps
            for (i in 0 until segments) {
                val j = (i + 1) % segments
                val u0 = i.toFloat() / segments
                val u1 = (i + 1).toFloat() / segments
                facetQuad(bRing[s + 1][i], bRing[s][i], bRing[s][j], bRing[s + 1][j], u0, v1, u1, v0)
            }
        }

        // Inner circular cutout wall (outward normal points toward portal center = -r)
        if (smoothInnerWall) {
            val fWall = IntArray(segments + 1)
            val bWall = IntArray(segments + 1)
            for (i in 0..segments) {
                val wrap = i % segments
                val n = V3(-dirX[wrap], -dirY[wrap], 0f)
                val u = i.toFloat() / segments
                fWall[i] = vertex(fRing[0][wrap], n, u, 1f)
                bWall[i] = vertex(bRing[0][wrap], n, u, 0f)
            }
            for (i in 0 until segments) {
                quad(fWall[i], fWall[i + 1], bWall[i + 1], bWall[i])
            }
        } else {
            for (i in 0 until segments) {
                val j = (i + 1) % segments
                facetQuad(fRing[0][i], fRing[0][j], bRing[0][j], bRing[0][i])
            }
        }

        // Outer rectangular perimeter wall (outward normal points away from cabinet = +r)
        val last = radialSteps
        for (i in 0 until segments) {
            val j = (i + 1) % segments
            facetQuad(fRing[last][i], bRing[last][i], bRing[last][j], fRing[last][j])
        }
    }

    /** Watertight beveled extrusion of any simple 2D polygon (convex or concave) using ear-clipping. */
    fun extrudeBeveledPoly(
        rawPts: List<V2>,
        zBack: Float,
        zFront: Float,
        bevelXY: Float = 0f,
        bevelZ: Float = 0f
    ) {
        if (rawPts.size < 3) return
        val pts = ensureCcw(rawPts)
        val n = pts.size
        val dz = zFront - zBack
        val safeBz = min(bevelZ, dz * 0.36f)
        val insetPts = if (bevelXY > 1e-6f && safeBz > 1e-6f) {
            safeInsetPolygon(pts, bevelXY) ?: safeInsetPolygon(pts, bevelXY * 0.45f)
        } else {
            null
        }

        val capPoly = insetPts ?: pts
        val tris = earClipTriangulate(capPoly)

        // Bounds for normalized UVs
        var minPx = Float.POSITIVE_INFINITY
        var maxPx = Float.NEGATIVE_INFINITY
        var minPy = Float.POSITIVE_INFINITY
        var maxPy = Float.NEGATIVE_INFINITY
        for (p in pts) {
            minPx = min(minPx, p.x)
            maxPx = max(maxPx, p.x)
            minPy = min(minPy, p.y)
            maxPy = max(maxPy, p.y)
        }
        val spanX = (maxPx - minPx).coerceAtLeast(1e-6f)
        val spanY = (maxPy - minPy).coerceAtLeast(1e-6f)

        // Front cap (+Z)
        val frontN = V3(0f, 0f, 1f)
        val frontIdx = IntArray(capPoly.size) { i ->
            val p = capPoly[i]
            vertex(V3(p.x, p.y, zFront), frontN, (p.x - minPx) / spanX, (p.y - minPy) / spanY)
        }
        for (t in tris.indices step 3) {
            triangle(frontIdx[tris[t]], frontIdx[tris[t + 1]], frontIdx[tris[t + 2]])
        }

        // Back cap (-Z)
        val backN = V3(0f, 0f, -1f)
        val backIdx = IntArray(capPoly.size) { i ->
            val p = capPoly[i]
            vertex(V3(p.x, p.y, zBack), backN, (p.x - minPx) / spanX, (p.y - minPy) / spanY)
        }
        for (t in tris.indices step 3) {
            triangle(backIdx[tris[t]], backIdx[tris[t + 2]], backIdx[tris[t + 1]])
        }

        // Perimeter side & bevel walls
        if (insetPts != null) {
            val z1 = zBack + safeBz
            val z2 = zFront - safeBz
            for (i in 0 until n) {
                val j = (i + 1) % n
                val bi = V3(insetPts[i].x, insetPts[i].y, zBack)
                val bj = V3(insetPts[j].x, insetPts[j].y, zBack)
                val m1i = V3(pts[i].x, pts[i].y, z1)
                val m1j = V3(pts[j].x, pts[j].y, z1)
                val m2i = V3(pts[i].x, pts[i].y, z2)
                val m2j = V3(pts[j].x, pts[j].y, z2)
                val fi = V3(insetPts[i].x, insetPts[i].y, zFront)
                val fj = V3(insetPts[j].x, insetPts[j].y, zFront)
                facetQuad(bi, bj, m1j, m1i)
                facetQuad(m1i, m1j, m2j, m2i)
                facetQuad(m2i, m2j, fj, fi)
            }
        } else {
            for (i in 0 until n) {
                val j = (i + 1) % n
                facetQuad(
                    V3(pts[i].x, pts[i].y, zBack),
                    V3(pts[j].x, pts[j].y, zBack),
                    V3(pts[j].x, pts[j].y, zFront),
                    V3(pts[i].x, pts[i].y, zFront)
                )
            }
        }
    }

    /**
     * Watertight CNC-chamfered regular hexagonal hollow turbo-reactor bezel ring (6-sided parity
     * to [imperialOctagonalBezelRing] with strictly outward normals and exact corner miters).
     */
    fun hexagonalBezelRing(
        cx: Float,
        cy: Float,
        rInner: Float,
        rOuter: Float,
        zLow: Float,
        zHigh: Float,
        phaseDeg: Float = 30f
    ) {
        val sides = 6
        val bZ = minOf((zHigh - zLow) * 0.24f, 0.0012f)
        val bR = minOf((rOuter - rInner) * 0.22f, 0.0010f)
        val stations = Array(sides) { i ->
            val ang = (phaseDeg + i * 60.0) * PI / 180.0
            val dx = cos(ang).toFloat()
            val dy = sin(ang).toFloat()
            arrayOf(
                V3(cx + dx * (rOuter - bR), cy + dy * (rOuter - bR), zLow),
                V3(cx + dx * rOuter, cy + dy * rOuter, zLow + bZ),
                V3(cx + dx * rOuter, cy + dy * rOuter, zHigh - bZ),
                V3(cx + dx * (rOuter - bR), cy + dy * (rOuter - bR), zHigh),
                V3(cx + dx * (rInner + bR), cy + dy * (rInner + bR), zHigh),
                V3(cx + dx * rInner, cy + dy * rInner, zHigh - bZ),
                V3(cx + dx * rInner, cy + dy * rInner, zLow + bZ),
                V3(cx + dx * (rInner + bR), cy + dy * (rInner + bR), zLow)
            )
        }
        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val u0 = i.toFloat() / sides
            val u1 = (i + 1).toFloat() / sides
            val s0 = stations[i]
            val s1 = stations[j]
            for (p in 0 until 8) {
                val q = (p + 1) % 8
                facetQuad(s0[p], s1[p], s1[q], s0[q], u0, p / 8f, u1, (p + 1) / 8f)
            }
        }
    }

    /**
     * Watertight CNC-chamfered closed picture-frame / collar bezel connecting matched CCW
     * [outer] and [inner] 2D loops with a 10-band luxury watch-bezel cross-section.
     */
    fun chamferedFrameBezel(
        outer: List<V2>,
        inner: List<V2>,
        zBack: Float,
        zWallTop: Float,
        zCrown: Float,
        zInnerLip: Float
    ) {
        require(outer.size >= 3 && outer.size == inner.size)
        val n = outer.size
        val epsZ = minOf(0.0004f, (zWallTop - zBack) * 0.25f)
        val profile = listOf(
            0.94f to zBack,
            0.06f to zBack,
            0.00f to (zBack + epsZ),
            0.00f to zWallTop,
            0.12f to (zWallTop + (zCrown - zWallTop) * 0.58f),
            0.26f to zCrown,
            0.74f to zCrown,
            0.88f to (zInnerLip + (zCrown - zInnerLip) * 0.58f),
            1.00f to zInnerLip,
            1.00f to (zBack + epsZ)
        )
        val rings = profile.map { (t, z) ->
            Array(n) { k ->
                val o = outer[k]
                val inn = inner[k]
                V3(o.x + (inn.x - o.x) * t, o.y + (inn.y - o.y) * t, z)
            }
        }
        val bands = rings.size
        for (m in 0 until bands) {
            val r0 = rings[m]
            val r1 = rings[(m + 1) % bands]
            val v0 = m.toFloat() / bands
            val v1 = (m + 1).toFloat() / bands
            for (k in 0 until n) {
                val kn = (k + 1) % n
                facetQuad(r0[k], r0[kn], r1[kn], r1[k], k.toFloat() / n, v0, (k + 1).toFloat() / n, v1)
            }
        }
    }

    /**
     * Watertight 6-facet CNC-beveled trim rail / structural rib hugging an arbitrary curved 3D
     * surface `zSurfaceFn(x, y)` with exact rear embedment [zBackOffset], proud beveled shoulders
     * [zShoulderOffset], flat mirror crest [zCrownOffset], and tapered CNC spear end-caps.
     */
    fun surfaceTrimRail(
        pts: List<V2>,
        halfWidthFn: (Float) -> Float,
        zSurfaceFn: (Float, Float) -> Float,
        zBackOffset: Float,
        zShoulderOffset: Float,
        zCrownOffset: Float,
        endTaperLen: Float = 0.0018f
    ) {
        val count = pts.size
        require(count >= 2)
        val rings = Array(count) { i ->
            val t = i.toFloat() / (count - 1)
            val c = pts[i]
            val fwd = (pts[min(count - 1, i + 1)] - pts[max(0, i - 1)]).unit()
            val left = fwd.left()
            val hw = halfWidthFn(t).coerceAtLeast(0.0005f)
            fun p(lOff: Float, dz: Float): V3 {
                val px = c.x + left.x * lOff
                val py = c.y + left.y * lOff
                return V3(px, py, zSurfaceFn(px, py) + dz)
            }
            arrayOf(
                p(-hw * 0.86f, zBackOffset),
                p(hw * 0.86f, zBackOffset),
                p(hw, zShoulderOffset),
                p(hw * 0.36f, zCrownOffset),
                p(-hw * 0.36f, zCrownOffset),
                p(-hw, zShoulderOffset)
            )
        }
        for (i in 0 until count - 1) {
            val rA = rings[i]
            val rB = rings[i + 1]
            val u0 = i.toFloat() / (count - 1)
            val u1 = (i + 1).toFloat() / (count - 1)
            for (j in 0 until 6) {
                val k = (j + 1) % 6
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 6f, u1, (j + 1) / 6f)
            }
        }
        val zMidOff = (zBackOffset + zCrownOffset) * 0.5f
        val fwdStart = (pts[1] - pts[0]).unit()
        val pStart2 = pts[0] - fwdStart * endTaperLen
        val startApex = V3(pStart2.x, pStart2.y, zSurfaceFn(pStart2.x, pStart2.y) + zMidOff)
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(rings[0][k], rings[0][j], startApex, 0f, 0.5f)
        }
        val fwdEnd = (pts[count - 1] - pts[count - 2]).unit()
        val pEnd2 = pts[count - 1] + fwdEnd * endTaperLen
        val endApex = V3(pEnd2.x, pEnd2.y, zSurfaceFn(pEnd2.x, pEnd2.y) + zMidOff)
        val lastRing = rings.last()
        for (j in 0 until 6) {
            val k = (j + 1) % 6
            facetTri(lastRing[j], lastRing[k], endApex, 1f, 0.5f)
        }
    }

    /**
     * Watertight CNC-chamfered regular octagonal hollow watch-bezel ring (for Imperial Jade-Crown bezel).
     * Strictly outward normals and exact corner miters across all 8 octagonal sides.
     */
    fun imperialOctagonalBezelRing(
        cx: Float,
        cy: Float,
        rInner: Float,
        rOuter: Float,
        zLow: Float,
        zHigh: Float,
        phaseDeg: Float = 22.5f
    ) {
        val sides = 8
        val bZ = minOf((zHigh - zLow) * 0.24f, 0.0012f)
        val bR = minOf((rOuter - rInner) * 0.22f, 0.0010f)
        val stations = Array(sides) { i ->
            val ang = (phaseDeg + i * 45.0) * PI / 180.0
            val dx = cos(ang).toFloat()
            val dy = sin(ang).toFloat()
            // 8-point closed beveled bezel section oriented so (+theta) x (step) points strictly outward!
            arrayOf(
                V3(cx + dx * (rOuter - bR), cy + dy * (rOuter - bR), zLow),
                V3(cx + dx * rOuter, cy + dy * rOuter, zLow + bZ),
                V3(cx + dx * rOuter, cy + dy * rOuter, zHigh - bZ),
                V3(cx + dx * (rOuter - bR), cy + dy * (rOuter - bR), zHigh),
                V3(cx + dx * (rInner + bR), cy + dy * (rInner + bR), zHigh),
                V3(cx + dx * rInner, cy + dy * rInner, zHigh - bZ),
                V3(cx + dx * rInner, cy + dy * rInner, zLow + bZ),
                V3(cx + dx * (rInner + bR), cy + dy * (rInner + bR), zLow)
            )
        }
        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val u0 = i.toFloat() / sides
            val u1 = (i + 1).toFloat() / sides
            val s0 = stations[i]
            val s1 = stations[j]
            for (p in 0 until 8) {
                val q = (p + 1) % 8
                facetQuad(s0[p], s1[p], s1[q], s0[q], u0, p / 8f, u1, (p + 1) / 8f)
            }
        }
    }

    /**
     * Watertight 6-faceted armored imperial dragon scale shield (龍鱗) oriented along [angleRad],
     * with crisp raised central dorsal ridge keel (`zRidge`), beveled flanks (`zEdge`), and closed base (`zBack`).
     */
    fun dragonScaleShield(
        cx: Float,
        cy: Float,
        angleRad: Float,
        halfL: Float,
        halfW: Float,
        zBack: Float,
        zEdge: Float,
        zRidge: Float
    ) {
        val ca = cos(angleRad)
        val sa = sin(angleRad)
        fun pt(along: Float, across: Float, z: Float): V3 =
            V3(cx + ca * along - sa * across, cy + sa * along + ca * across, z)

        // Strictly convex CCW 6-point armored scale shield outline in (along, across) plane
        val baseCoords = arrayOf(
            -halfL to 0f,
            -halfL * 0.45f to -halfW * 0.86f,
            halfL * 0.25f to -halfW,
            halfL to 0f,
            halfL * 0.25f to halfW,
            -halfL * 0.45f to halfW * 0.86f
        )
        fun scaleRing(scale: Float, alongShift: Float, z: Float): Array<V3> = Array(6) { i ->
            val (la, lb) = baseCoords[i]
            pt(la * scale + alongShift, lb * scale, z)
        }
        val rBot = scaleRing(0.86f, 0f, zBack)
        val rEdge = scaleRing(1.00f, 0f, zEdge)
        val rCrown = scaleRing(0.42f, halfL * 0.08f, zEdge + (zRidge - zEdge) * 0.72f)
        val pBot = pt(0f, 0f, zBack)
        val pTop = pt(halfL * 0.14f, 0f, zRidge)

        for (i in 0 until 6) {
            val j = (i + 1) % 6
            val u0 = i / 6f
            val u1 = (i + 1) / 6f
            facetTri(rBot[j], rBot[i], pBot, 0.5f, 0.0f)
            facetQuad(rBot[i], rBot[j], rEdge[j], rEdge[i], u0, 0.1f, u1, 0.4f)
            facetQuad(rEdge[i], rEdge[j], rCrown[j], rCrown[i], u0, 0.4f, u1, 0.8f)
            facetTri(rCrown[i], rCrown[j], pTop, 0.5f, 1.0f)
        }
    }

    /**
     * Watertight 8-faceted swept armored Eastern Dragon Horn sweeping along an arbitrary 2D spine
     * from [pts].first() to a razor-sharp pointed horn tip at exact [pts].last(), with optional
     * sculpted draconic horn knuckle ridges (`knuckleCount`).
     */
    fun imperialDragonHorn(
        pts: Array<V2>,
        rootHalfW: Float,
        zBack: Float,
        zEdge: Float,
        zCrown: Float,
        zRidge: Float,
        knuckleCount: Int = 3
    ) {
        val steps = pts.lastIndex
        require(steps >= 2)
        val rings = Array(steps) { i ->
            val t = i.toFloat() / steps
            val c = pts[i]
            val fwd = (pts[min(steps, i + 1)] - pts[max(0, i - 1)]).unit()
            val left = fwd.left() // fwd x left = +Z strictly regardless of horn direction!
            val knuckle = if (knuckleCount > 0) {
                1f + 0.14f * sin(t * knuckleCount * PI.toFloat()).pow(2)
            } else {
                1f
            }
            val taper = (1f - 0.70f * t.pow(1.15f)).coerceAtLeast(0.24f)
            val hw = rootHalfW * taper * knuckle
            val thickEnv = 1f - 0.28f * t * t
            val zR = zEdge + (zRidge - zEdge) * thickEnv
            val zC = zEdge + (zCrown - zEdge) * thickEnv
            val zB = zEdge - (zEdge - zBack) * thickEnv
            val zP = zB + (zEdge - zB) * 0.38f

            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)
            arrayOf(
                p(0f, zB),
                p(hw * 0.56f, zP),
                p(hw, zEdge),
                p(hw * 0.50f, zC),
                p(0f, zR),
                p(-hw * 0.50f, zC),
                p(-hw, zEdge),
                p(-hw * 0.56f, zP)
            )
        }

        for (i in 0 until steps - 1) {
            val rA = rings[i]
            val rB = rings[i + 1]
            val u0 = i.toFloat() / steps
            val u1 = (i + 1).toFloat() / steps
            for (j in 0 until 8) {
                val k = (j + 1) % 8
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 8f, u1, (j + 1) / 8f)
            }
        }

        // Closed armored horn root seal (-fwd outward)
        val rootCenter = V3(pts[0].x, pts[0].y, (zBack + zRidge) * 0.5f)
        for (j in 0 until 8) {
            val k = (j + 1) % 8
            facetTri(rings[0][k], rings[0][j], rootCenter, 0f, 0.5f)
        }

        // Sharp pointed dragon horn tip (+fwd outward at EXACT pts.last()!)
        val tipPt = V3(pts[steps].x, pts[steps].y, zEdge + (zRidge - zEdge) * 0.16f)
        val lastRing = rings.last()
        for (j in 0 until 8) {
            val k = (j + 1) % 8
            facetTri(lastRing[j], lastRing[k], tipPt, 1f, 0.5f)
        }
    }

    /**
     * Watertight turned elliptical convex dome (circular when [rx] == [ry]) rising smoothly
     * from flat back [zBack] through cylindrical shoulder [zShoulder] to exact apex [zPeak]
     * with analytical outward normals and seamless quantized seam welding.
     */
    fun ovalDome(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        zBack: Float,
        zShoulder: Float,
        zPeak: Float,
        segments: Int = 24,
        domeSteps: Int = 6
    ) {
        require(segments >= 8 && domeSteps >= 2)
        val h = (zPeak - zShoulder).coerceAtLeast(1e-4f)
        val bCut = minOf((zShoulder - zBack) * 0.25f, min(rx, ry) * 0.08f)
        val profile = buildList {
            add(Triple(0.00f, zBack, 0f to -1f))
            add(Triple(0.94f, zBack, 0f to -1f))
            add(Triple(1.00f, zBack + bCut, 1f to 0f))
            add(Triple(1.00f, zShoulder, 1f to 0f))
            for (k in 1 until domeSteps) {
                val phi = PI * 0.5 * k / domeSteps
                val s = cos(phi).toFloat()
                val z = zShoulder + h * sin(phi).toFloat()
                add(Triple(s, z, (h * cos(phi).toFloat()) to sin(phi).toFloat()))
            }
            add(Triple(0.00f, zPeak, 0f to 1f))
        }

        val radial = Array(segments + 1) { i ->
            val ang = 2.0 * PI * (i % segments) / segments
            cos(ang).toFloat() to sin(ang).toFloat()
        }

        var previous = 0
        for ((row, entry) in profile.withIndex()) {
            val (s, z, nWeights) = entry
            val start = vertexCount
            val v = row.toFloat() / profile.lastIndex
            if (s == 0f) {
                vertex(V3(cx, cy, z), V3(0f, 0f, if (nWeights.second < 0f) -1f else 1f), 0.5f, v)
            } else {
                for ((i, cs) in radial.withIndex()) {
                    val (c, sn) = cs
                    val px = cx + c * rx * s
                    val py = cy + sn * ry * s
                    val n = V3((nWeights.first / rx) * c, (nWeights.first / ry) * sn, nWeights.second).unit()
                    vertex(V3(px, py, z), n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                val prevS = profile[row - 1].first
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        prevS == 0f && s == 0f -> Unit
                        prevS == 0f -> triangle(previous, b + 1, b)
                        s == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    /**
     * Watertight 8-faceted Art-Deco Egyptian falcon feather blade sweeping from [root] to a crisp
     * geometric chevron spear tip at exact [tip], holding broad architectural stepped bevel shoulders
     * along its mid-shaft before chiseling cleanly to the spear apex.
     */
    fun artDecoFeatherBlade(
        root: V2,
        tip: V2,
        archSign: Float,
        archAmt: Float,
        rootHalfW: Float,
        tipHalfW: Float,
        zBack: Float,
        zEdge: Float,
        zCrown: Float,
        zRidge: Float,
        steps: Int = 6
    ) {
        require(steps >= 4)
        val chord = tip - root
        val uDir = chord.unit()
        val archDir = uDir.left() * (if (archSign >= 0f) 1f else -1f)

        val pts = Array(steps + 1) { i ->
            val t = i.toFloat() / steps
            val arch = sin(t * PI.toFloat()).coerceAtLeast(0f) * (1f - 0.20f * t)
            root + chord * t + archDir * (archAmt * arch)
        }

        val rings = Array(steps) { i ->
            val t = i.toFloat() / steps
            val c = pts[i]
            val fwd = (pts[min(steps, i + 1)] - pts[max(0, i - 1)]).unit()
            val left = fwd.left()
            val hw = if (t <= 0.78f) {
                val u = t / 0.78f
                rootHalfW + (tipHalfW - rootHalfW) * smoothstep(0f, 1f, u)
            } else {
                val u = (t - 0.78f) / 0.22f
                tipHalfW * (1f - 0.32f * u)
            }
            val thickEnv = 1.0f - 0.20f * t * t
            val zR = zEdge + (zRidge - zEdge) * thickEnv
            val zC = zEdge + (zCrown - zEdge) * thickEnv
            val zB = zEdge - (zEdge - zBack) * thickEnv
            val zP = zB + (zEdge - zB) * 0.40f

            fun p(lOff: Float, z: Float) = V3(c.x + left.x * lOff, c.y + left.y * lOff, z)
            arrayOf(
                p(0f, zB),
                p(hw * 0.62f, zP),
                p(hw, zEdge),
                p(hw * 0.56f, zC),
                p(0f, zR),
                p(-hw * 0.56f, zC),
                p(-hw, zEdge),
                p(-hw * 0.62f, zP)
            )
        }

        for (i in 0 until steps - 1) {
            val rA = rings[i]
            val rB = rings[i + 1]
            val u0 = i.toFloat() / steps
            val u1 = (i + 1).toFloat() / steps
            for (j in 0 until 8) {
                val k = (j + 1) % 8
                facetQuad(rA[j], rA[k], rB[k], rB[j], u0, j / 8f, u1, (j + 1) / 8f)
            }
        }

        val rootCenter = V3(pts[0].x, pts[0].y, (zBack + zRidge) * 0.5f)
        for (j in 0 until 8) {
            val k = (j + 1) % 8
            facetTri(rings[0][k], rings[0][j], rootCenter, 0f, 0.5f)
        }

        val tipPt = V3(pts[steps].x, pts[steps].y, zEdge + (zRidge - zEdge) * 0.18f)
        val lastRing = rings.last()
        for (j in 0 until 8) {
            val k = (j + 1) % 8
            facetTri(lastRing[j], lastRing[k], tipPt, 1f, 0.5f)
        }
    }

    /**
     * Watertight beveled vertical extrusion along +Y of any simple 2D polygon in the (X, Z) plane.
     * Uses the even cyclic permutation `(Z, X, Y)` (det = +1) so CCW triangulation & bevel normals
     * are strictly outward with positive signed volume.
     */
    fun extrudeBeveledPolyY(
        rawPtsXZ: List<V2>,
        yMin: Float,
        yMax: Float,
        bevelXZ: Float = 0f,
        bevelY: Float = 0f
    ) {
        if (rawPtsXZ.size < 3) return
        // Map input (x, z) -> cyclic (u = z, v = x) so (u, v, y) -> V3(v, y, u) has det +1!
        val ptsZX = ensureCcw(rawPtsXZ.map { V2(it.y, it.x) })
        val n = ptsZX.size
        val dy = yMax - yMin
        val safeBy = min(bevelY, dy * 0.36f)
        val insetPts = if (bevelXZ > 1e-6f && safeBy > 1e-6f) {
            safeInsetPolygon(ptsZX, bevelXZ) ?: safeInsetPolygon(ptsZX, bevelXZ * 0.45f)
        } else {
            null
        }

        val capPoly = insetPts ?: ptsZX
        val tris = earClipTriangulate(capPoly)

        var minU = Float.POSITIVE_INFINITY
        var maxU = Float.NEGATIVE_INFINITY
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        for (p in ptsZX) {
            minU = min(minU, p.x); maxU = max(maxU, p.x)
            minV = min(minV, p.y); maxV = max(maxV, p.y)
        }
        val spanU = (maxU - minU).coerceAtLeast(1e-6f)
        val spanV = (maxV - minV).coerceAtLeast(1e-6f)
        fun toV3(p: V2, y: Float) = V3(p.y, y, p.x)

        // Top cap (+Y)
        val topN = V3(0f, 1f, 0f)
        val topIdx = IntArray(capPoly.size) { i ->
            val p = capPoly[i]
            vertex(toV3(p, yMax), topN, (p.x - minU) / spanU, (p.y - minV) / spanV)
        }
        for (t in tris.indices step 3) {
            triangle(topIdx[tris[t]], topIdx[tris[t + 1]], topIdx[tris[t + 2]])
        }

        // Bottom cap (-Y)
        val botN = V3(0f, -1f, 0f)
        val botIdx = IntArray(capPoly.size) { i ->
            val p = capPoly[i]
            vertex(toV3(p, yMin), botN, (p.x - minU) / spanU, (p.y - minV) / spanV)
        }
        for (t in tris.indices step 3) {
            triangle(botIdx[tris[t]], botIdx[tris[t + 2]], botIdx[tris[t + 1]])
        }

        if (insetPts != null) {
            val y1 = yMin + safeBy
            val y2 = yMax - safeBy
            for (i in 0 until n) {
                val j = (i + 1) % n
                val bi = toV3(insetPts[i], yMin)
                val bj = toV3(insetPts[j], yMin)
                val m1i = toV3(ptsZX[i], y1)
                val m1j = toV3(ptsZX[j], y1)
                val m2i = toV3(ptsZX[i], y2)
                val m2j = toV3(ptsZX[j], y2)
                val ti = toV3(insetPts[i], yMax)
                val tj = toV3(insetPts[j], yMax)
                facetQuad(bi, bj, m1j, m1i)
                facetQuad(m1i, m1j, m2j, m2i)
                facetQuad(m2i, m2j, tj, ti)
            }
        } else {
            for (i in 0 until n) {
                val j = (i + 1) % n
                facetQuad(
                    toV3(ptsZX[i], yMin),
                    toV3(ptsZX[j], yMin),
                    toV3(ptsZX[j], yMax),
                    toV3(ptsZX[i], yMax)
                )
            }
        }
    }

    /**
     * Watertight fluted optical Pato-Light siren dome revolved about +Y with analytical outward
     * normals along all [flutes] vertical Fresnel ribs and seamless crown-pole closure.
     */
    fun flutedPatoDomeY(
        segments: Int,
        flutes: Int,
        rBase: Float,
        yBase: Float,
        yCylTop: Float,
        yApex: Float,
        fluteAmp: Float,
        cx: Float = 0f,
        cz: Float = 0f
    ) {
        data class DomeStation(val r: Float, val y: Float, val fluteScale: Float)

        val domeH = (yApex - yCylTop).coerceAtLeast(0.004f)
        val stations = buildList {
            // Closed flat bottom seating base (no flutes at gasket seam)
            add(DomeStation(0.0f, yBase, 0.0f))
            add(DomeStation(rBase * 0.94f, yBase, 0.0f))
            add(DomeStation(rBase, yBase + 0.0014f, 0.0f))
            // Smooth fluted cylindrical lens skirt rising to dome shoulder
            val cylSteps = 6
            for (s in 1..cylSteps) {
                val t = s.toFloat() / cylSteps
                val y = (yBase + 0.0014f) + (yCylTop - (yBase + 0.0014f)) * t
                val fScale = smoothstep(0.0f, 0.30f, t)
                add(DomeStation(rBase, y, fScale))
            }
            // Elliptical hemispherical dome crown with tapering Fresnel flutes converging smoothly to apex
            val domeSteps = 8
            for (k in 1 until domeSteps) {
                val phi = PI * 0.5 * k / domeSteps
                val r = rBase * cos(phi).toFloat()
                val y = yCylTop + domeH * sin(phi).toFloat()
                val fScale = (1f - smoothstep(0.35f, 0.92f, k.toFloat() / domeSteps)) * cos(phi).toFloat()
                add(DomeStation(r, y, fScale))
            }
            add(DomeStation(0.0f, yApex, 0.0f))
        }

        val ringCount = stations.size
        // Precompute exact 3D ring vertices (wrapping index segments == 0 cleanly)
        val grid = Array(ringCount) { row ->
            val st = stations[row]
            if (st.r == 0f) {
                arrayOf(V3(cx, st.y, cz))
            } else {
                Array(segments + 1) { i ->
                    val wrap = i % segments
                    val ang = 2.0 * PI * wrap / segments
                    val rad = st.r + fluteAmp * st.fluteScale * cos(flutes * ang).toFloat()
                    V3(cx + sin(ang).toFloat() * rad, st.y, cz + cos(ang).toFloat() * rad)
                }
            }
        }

        var previous = 0
        for (row in 0 until ringCount) {
            val st = stations[row]
            val start = vertexCount
            val v = row.toFloat() / (ringCount - 1)
            if (st.r == 0f) {
                val n = if (row == 0) V3(0f, -1f, 0f) else V3(0f, 1f, 0f)
                vertex(grid[row][0], n, 0.5f, v)
            } else {
                for (i in 0..segments) {
                    val wrap = i % segments
                    val prevI = (wrap - 1 + segments) % segments
                    val nextI = (wrap + 1) % segments
                    val pCurr = grid[row][wrap]
                    val tTheta = grid[row][nextI] - grid[row][prevI]
                    val pBelow = if (row > 0) {
                        val bRow = grid[row - 1]
                        if (bRow.size == 1) bRow[0] else bRow[wrap]
                    } else pCurr
                    val pAbove = if (row < ringCount - 1) {
                        val aRow = grid[row + 1]
                        if (aRow.size == 1) aRow[0] else aRow[wrap]
                    } else pCurr
                    val tRow = pAbove - pBelow
                    val rawN = tTheta.cross(tRow)
                    val n = if (rawN.length() > 1e-10f) rawN.unit() else V3(pCurr.x - cx, 0f, pCurr.z - cz).unit()
                    vertex(pCurr, n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                val prevR = stations[row - 1].r
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        prevR == 0f && st.r == 0f -> Unit
                        prevR == 0f -> triangle(previous, b + 1, b)
                        st.r == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    /**
     * Watertight lofted rounded-rectangle profile stacked along Y (supports both hollow open-top
     * basket walls via folded outer->rim->inner->floor profiles and convex dome pillows).
     */
    fun roundedRectProfileY(
        stations: List<RoundedRectYStation>,
        cornerSegs: Int = 4,
        botCapY: Float = stations.first().y,
        topCapY: Float = stations.last().y,
        smoothWalls: Boolean = false
    ) {
        require(stations.size >= 2 && cornerSegs >= 1)
        val n = 4 * (cornerSegs + 1)
        val rings = Array(stations.size) { row ->
            val st = stations[row]
            val cr = minOf(st.cr, st.hx * 0.48f, st.hz * 0.48f).coerceAtLeast(1e-4f)
            val ix = st.hx - cr
            val iz = st.hz - cr
            val pts = Array(n) { V3.ZERO }
            var idx = 0
            // 4 rounded corners in +theta (Z->X) order so (+theta) x (+Y) = outward!
            val corners = arrayOf(
                Triple(ix, iz, 0.0),
                Triple(ix, -iz, PI * 0.5),
                Triple(-ix, -iz, PI),
                Triple(-ix, iz, PI * 1.5)
            )
            for ((cx, cz, startAng) in corners) {
                for (s in 0..cornerSegs) {
                    val ang = startAng + (PI * 0.5) * s / cornerSegs
                    pts[idx++] = V3(cx + sin(ang).toFloat() * cr, st.y, cz + cos(ang).toFloat() * cr)
                }
            }
            pts
        }

        if (smoothWalls) {
            val rows = rings.size
            val normAcc = Array(rows) { Array(n) { V3.ZERO } }
            for (r in 0 until rows - 1) {
                val r0 = rings[r]
                val r1 = rings[r + 1]
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val p00 = r0[i]
                    val p01 = r0[j]
                    val p11 = r1[j]
                    val p10 = r1[i]
                    val n1 = (p01 - p00).cross(p11 - p00)
                    val n2 = (p11 - p00).cross(p10 - p00)
                    normAcc[r][i] = normAcc[r][i] + n1 + n2
                    normAcc[r][j] = normAcc[r][j] + n1
                    normAcc[r + 1][j] = normAcc[r + 1][j] + n1 + n2
                    normAcc[r + 1][i] = normAcc[r + 1][i] + n2
                }
            }
            val gridIdx = Array(rows) { IntArray(n + 1) }
            for (r in 0 until rows) {
                val v = r.toFloat() / (rows - 1)
                for (i in 0..n) {
                    val w = i % n
                    gridIdx[r][i] = vertex(rings[r][w], normAcc[r][w].unit(), i.toFloat() / n, v)
                }
            }
            for (r in 0 until rows - 1) {
                for (i in 0 until n) {
                    quad(gridIdx[r][i], gridIdx[r][i + 1], gridIdx[r + 1][i + 1], gridIdx[r + 1][i])
                }
            }
        } else {
            for (r in 0 until rings.lastIndex) {
                val r0 = rings[r]
                val r1 = rings[r + 1]
                val v0 = r.toFloat() / rings.lastIndex
                val v1 = (r + 1).toFloat() / rings.lastIndex
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    facetQuad(r0[i], r0[j], r1[j], r1[i], i.toFloat() / n, v0, (i + 1).toFloat() / n, v1)
                }
            }
        }

        // Bottom closed cap (-Y outward) & top/inner-floor closed cap (+Y outward)
        val pBot = V3(0f, botCapY, 0f)
        val pTop = V3(0f, topCapY, 0f)
        val firstRing = rings.first()
        val lastRing = rings.last()
        for (i in 0 until n) {
            val j = (i + 1) % n
            facetTri(pBot, firstRing[j], firstRing[i], 0.5f, 0.0f)
            facetTri(lastRing[i], lastRing[j], pTop, 0.5f, 1.0f)
        }
    }

    /** Watertight smooth UV sphere centered at `(cx, cy, cz)` revolved via [latheY]. */
    fun uvSphere(
        cx: Float,
        cy: Float,
        cz: Float,
        radius: Float,
        lonSegs: Int = 10,
        latSegs: Int = 6
    ) {
        require(lonSegs >= 6 && latSegs >= 4)
        val rings = buildList {
            add(CabRing(0f, -radius, 0f, -1f))
            for (k in 1 until latSegs) {
                val phi = -PI * 0.5 + PI * k / latSegs
                val c = cos(phi).toFloat()
                val s = sin(phi).toFloat()
                add(CabRing(radius * c, radius * s, c, s))
            }
            add(CabRing(0f, radius, 0f, 1f))
        }
        latheY(segments = lonSegs, rings = rings, center = V3(cx, cy, cz))
    }

    /**
     * Watertight 8-point royal playing-card ruby-diamond jewel with crisp faceted girdle,
     * stepped crown bevels, and sharp radiant apex peaking cleanly at [zPeak].
     */
    fun royalDiamondFacet(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        zBase: Float,
        zGirdle: Float,
        zStep1: Float,
        zTable: Float,
        zPeak: Float
    ) {
        fun ring(scale: Float, z: Float): Array<V3> {
            val a = rx * scale
            val b = ry * scale
            val sx = a * 0.52f
            val sy = b * 0.52f
            return arrayOf(
                V3(cx + a, cy, z),
                V3(cx + sx, cy + sy, z),
                V3(cx, cy + b, z),
                V3(cx - sx, cy + sy, z),
                V3(cx - a, cy, z),
                V3(cx - sx, cy - sy, z),
                V3(cx, cy - b, z),
                V3(cx + sx, cy - sy, z)
            )
        }
        val r0 = ring(0.94f, zBase)
        val r1 = ring(1.00f, zGirdle)
        val r2 = ring(0.72f, zStep1)
        val r3 = ring(0.38f, zTable)
        val pBot = V3(cx, cy, zBase)
        val pTop = V3(cx, cy, zPeak)
        for (i in 0 until 8) {
            val j = (i + 1) % 8
            val u0 = i / 8f
            val u1 = (i + 1) / 8f
            facetTri(r0[j], r0[i], pBot, 0.5f, 0.0f)
            facetQuad(r0[i], r0[j], r1[j], r1[i], u0, 0.1f, u1, 0.35f)
            facetQuad(r1[i], r1[j], r2[j], r2[i], u0, 0.35f, u1, 0.70f)
            facetQuad(r2[i], r2[j], r3[j], r3[i], u0, 0.70f, u1, 0.92f)
            facetTri(r3[i], r3[j], pTop, 0.5f, 1.0f)
        }
    }

    /**
     * Watertight surface of revolution about the +Y axis (`ring.z` holds Y offset relative to `center.y`,
     * `ring.nr` is radial normal, `ring.nz` is Y normal). Strictly right-handed (+1 det) with outward normals.
     */
    fun latheY(segments: Int, rings: List<CabRing>, center: V3 = V3.ZERO) {
        val radial = Array(segments + 1) { i ->
            val angle = 2.0 * PI * (i % segments) / segments
            V3(sin(angle).toFloat(), 0f, cos(angle).toFloat())
        }
        var previous = 0
        for ((row, ring) in rings.withIndex()) {
            val start = vertexCount
            val v = row.toFloat() / max(1, rings.lastIndex)
            val axis = V3(center.x, center.y + ring.z, center.z)
            if (ring.r == 0f) {
                vertex(axis, V3(0f, ring.nz, 0f), 0.5f, v)
            } else {
                for ((i, dir) in radial.withIndex()) {
                    val n = (dir * ring.nr + V3(0f, ring.nz, 0f)).unit()
                    vertex(axis + dir * ring.r, n, i.toFloat() / segments, v)
                }
            }
            if (row > 0) {
                repeat(segments) { i ->
                    val a = previous + i
                    val b = start + i
                    when {
                        rings[row - 1].r == 0f && ring.r == 0f -> Unit
                        rings[row - 1].r == 0f -> triangle(previous, b + 1, b)
                        ring.r == 0f -> triangle(a, a + 1, start)
                        else -> quad(a, a + 1, b + 1, b)
                    }
                }
            }
            previous = start
        }
    }

    /**
     * Watertight beveled extrusion along +X of any simple 2D polygon in the (Y, Z) plane
     * (`p.x` = world Y, `p.y` = world Z). Uses even cyclic permutation (Y, Z, X) with det = +1.
     */
    fun extrudeBeveledPolyX(
        rawPtsYZ: List<V2>,
        xMin: Float,
        xMax: Float,
        bevelYZ: Float = 0f,
        bevelX: Float = 0f
    ) {
        if (rawPtsYZ.size < 3) return
        val ptsYZ = ensureCcw(rawPtsYZ)
        val n = ptsYZ.size
        val dx = xMax - xMin
        val safeBx = min(bevelX, dx * 0.36f)
        val insetPts = if (bevelYZ > 1e-6f && safeBx > 1e-6f) {
            safeInsetPolygon(ptsYZ, bevelYZ) ?: safeInsetPolygon(ptsYZ, bevelYZ * 0.45f)
        } else {
            null
        }

        val capPoly = insetPts ?: ptsYZ
        val tris = earClipTriangulate(capPoly)

        var minU = Float.POSITIVE_INFINITY
        var maxU = Float.NEGATIVE_INFINITY
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        for (p in ptsYZ) {
            minU = min(minU, p.x); maxU = max(maxU, p.x)
            minV = min(minV, p.y); maxV = max(maxV, p.y)
        }
        val spanU = (maxU - minU).coerceAtLeast(1e-6f)
        val spanV = (maxV - minV).coerceAtLeast(1e-6f)
        fun toV3(p: V2, x: Float) = V3(x, p.x, p.y)

        // Right cap (+X)
        val rightN = V3(1f, 0f, 0f)
        val rightIdx = IntArray(capPoly.size) { i ->
            val p = capPoly[i]
            vertex(toV3(p, xMax), rightN, (p.x - minU) / spanU, (p.y - minV) / spanV)
        }
        for (t in tris.indices step 3) {
            triangle(rightIdx[tris[t]], rightIdx[tris[t + 1]], rightIdx[tris[t + 2]])
        }

        // Left cap (-X)
        val leftN = V3(-1f, 0f, 0f)
        val leftIdx = IntArray(capPoly.size) { i ->
            val p = capPoly[i]
            vertex(toV3(p, xMin), leftN, (p.x - minU) / spanU, (p.y - minV) / spanV)
        }
        for (t in tris.indices step 3) {
            triangle(leftIdx[tris[t]], leftIdx[tris[t + 2]], leftIdx[tris[t + 1]])
        }

        if (insetPts != null) {
            val x1 = xMin + safeBx
            val x2 = xMax - safeBx
            for (i in 0 until n) {
                val j = (i + 1) % n
                val li = toV3(insetPts[i], xMin)
                val lj = toV3(insetPts[j], xMin)
                val m1i = toV3(ptsYZ[i], x1)
                val m1j = toV3(ptsYZ[j], x1)
                val m2i = toV3(ptsYZ[i], x2)
                val m2j = toV3(ptsYZ[j], x2)
                val ri = toV3(insetPts[i], xMax)
                val rj = toV3(insetPts[j], xMax)
                facetQuad(li, lj, m1j, m1i)
                facetQuad(m1i, m1j, m2j, m2i)
                facetQuad(m2i, m2j, rj, ri)
            }
        } else {
            for (i in 0 until n) {
                val j = (i + 1) % n
                facetQuad(
                    toV3(ptsYZ[i], xMin),
                    toV3(ptsYZ[j], xMin),
                    toV3(ptsYZ[j], xMax),
                    toV3(ptsYZ[i], xMax)
                )
            }
        }
    }

    /**
     * Watertight horizontal polar-to-rectangle annular slab in the XZ plane, extruded from [yBot] to [yTop],
     * connecting circular hole `(cx, cz, rInner)` seamlessly to outer rectangle `[xMin..xMax] x [zMin..zMax]`.
     */
    fun polarRectShellY(
        cx: Float,
        cz: Float,
        rInner: Float,
        xMin: Float,
        xMax: Float,
        zMin: Float,
        zMax: Float,
        yBot: Float,
        yTop: Float,
        segments: Int,
        radialSteps: Int
    ) {
        val tRing = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }
        val bRing = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }

        // Even cyclic permutation (Z, X, Y) -> dz = cos(a), dx = sin(a) so (+r) x (+theta) = +Y outward!
        for (i in 0 until segments) {
            val angle = (2.0 * PI * i / segments).toFloat()
            val dz = cos(angle)
            val dx = sin(angle)
            val rOuter = rayRectDistance(cz, cx, dz, dx, zMin, zMax, xMin, xMax).coerceAtLeast(rInner + 0.002f)
            for (s in 0..radialSteps) {
                val frac = s.toFloat() / radialSteps
                val r = rInner + (rOuter - rInner) * frac
                val px = cx + dx * r
                val pz = cz + dz * r
                tRing[s][i] = V3(px, yTop, pz)
                bRing[s][i] = V3(px, yBot, pz)
            }
        }

        // Top annular face (+Y) & bottom annular face (-Y)
        for (s in 0 until radialSteps) {
            val v0 = s.toFloat() / radialSteps
            val v1 = (s + 1).toFloat() / radialSteps
            for (i in 0 until segments) {
                val j = (i + 1) % segments
                val u0 = i.toFloat() / segments
                val u1 = (i + 1).toFloat() / segments
                facetQuad(tRing[s][i], tRing[s + 1][i], tRing[s + 1][j], tRing[s][j], u0, v0, u1, v1)
                facetQuad(bRing[s + 1][i], bRing[s][i], bRing[s][j], bRing[s + 1][j], u0, v1, u1, v0)
            }
        }

        // Inner circular bore wall (-r outward into pocket) & outer rectangular wall (+r outward)
        val last = radialSteps
        for (i in 0 until segments) {
            val j = (i + 1) % segments
            facetQuad(tRing[0][i], tRing[0][j], bRing[0][j], bRing[0][i])
            facetQuad(tRing[last][i], bRing[last][i], bRing[last][j], tRing[last][j])
        }
    }

    fun finish(): RawMesh {
        require(indexCount > 0) { "Empty mesh geometry" }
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
}

// =============================================================================
// 2D Polygon & Ray Utilities
// =============================================================================

private fun rayRectDistance(
    cx: Float,
    cy: Float,
    dx: Float,
    dy: Float,
    xMin: Float,
    xMax: Float,
    yMin: Float,
    yMax: Float
): Float {
    var tMin = Float.POSITIVE_INFINITY
    if (dx > 1e-7f) tMin = min(tMin, (xMax - cx) / dx)
    else if (dx < -1e-7f) tMin = min(tMin, (xMin - cx) / dx)
    if (dy > 1e-7f) tMin = min(tMin, (yMax - cy) / dy)
    else if (dy < -1e-7f) tMin = min(tMin, (yMin - cy) / dy)
    return tMin
}

private fun clipSegmentToRect(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    xMin: Float,
    xMax: Float,
    yMin: Float,
    yMax: Float
): Pair<V2, V2>? {
    var t0 = 0f
    var t1 = 1f
    val dx = x1 - x0
    val dy = y1 - y0
    val p = floatArrayOf(-dx, dx, -dy, dy)
    val q = floatArrayOf(x0 - xMin, xMax - x0, y0 - yMin, yMax - y0)
    for (i in 0 until 4) {
        if (abs(p[i]) < 1e-9f) {
            if (q[i] < 0f) return null
        } else {
            val r = q[i] / p[i]
            if (p[i] < 0f) {
                if (r > t1) return null
                if (r > t0) t0 = r
            } else {
                if (r < t0) return null
                if (r < t1) t1 = r
            }
        }
    }
    val a = V2(x0 + t0 * dx, y0 + t0 * dy)
    val b = V2(x0 + t1 * dx, y0 + t1 * dy)
    return if ((b - a).length() > 0.004f) Pair(a, b) else null
}

private fun polygonSignedArea(pts: List<V2>): Float {
    var area = 0f
    for (i in pts.indices) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        area += a.x * b.y - b.x * a.y
    }
    return area * 0.5f
}

private fun ensureCcw(pts: List<V2>): List<V2> =
    if (polygonSignedArea(pts) >= 0f) pts else pts.asReversed()

private fun safeInsetPolygon(ccwPts: List<V2>, inset: Float): List<V2>? {
    val n = ccwPts.size
    val out = ArrayList<V2>(n)
    for (i in 0 until n) {
        val prev = ccwPts[(i + n - 1) % n]
        val curr = ccwPts[i]
        val next = ccwPts[(i + 1) % n]
        val e1 = (curr - prev).unit()
        val e2 = (next - curr).unit()
        val n1 = e1.left()
        val n2 = e2.left()
        val bis = n1 + n2
        val bisLen = bis.length()
        if (bisLen < 1e-5f) return null
        val dir = bis * (1f / bisLen)
        val cosHalf = dir.dot(n1).coerceAtLeast(0.45f)
        val dist = min(inset / cosHalf, inset * 2.2f)
        out.add(curr + dir * dist)
    }
    if (polygonSignedArea(out) <= 1e-8f) return null
    for (i in 0 until n) {
        val j = (i + 1) % n
        val oldEdge = ccwPts[j] - ccwPts[i]
        val newEdge = out[j] - out[i]
        val oldLenSq = oldEdge.dot(oldEdge)
        if (oldEdge.dot(newEdge) <= 0.08f * oldLenSq) return null
    }
    return out
}

private fun pointInTri2D(p: V2, a: V2, b: V2, c: V2): Boolean {
    val c1 = (b - a).cross(p - a)
    val c2 = (c - b).cross(p - b)
    val c3 = (a - c).cross(p - c)
    return c1 >= -1e-9f && c2 >= -1e-9f && c3 >= -1e-9f
}

/** Ear-clipping triangulator for any simple CCW 2D polygon. Returns index triplets into `pts`. */
private fun earClipTriangulate(pts: List<V2>): IntArray {
    val n = pts.size
    if (n < 3) return IntArray(0)
    val rem = MutableList(n) { it }
    val out = IntArray((n - 2) * 3)
    var outIdx = 0

    while (rem.size > 3) {
        var clipped = false
        for (i in rem.indices) {
            val iPrev = rem[(i + rem.size - 1) % rem.size]
            val iCurr = rem[i]
            val iNext = rem[(i + 1) % rem.size]
            val a = pts[iPrev]
            val b = pts[iCurr]
            val c = pts[iNext]
            if ((b - a).cross(c - b) <= 1e-10f) continue

            var containsOther = false
            for (k in rem.indices) {
                val idx = rem[k]
                if (idx == iPrev || idx == iCurr || idx == iNext) continue
                if (pointInTri2D(pts[idx], a, b, c)) {
                    containsOther = true
                    break
                }
            }
            if (!containsOther) {
                out[outIdx++] = iPrev
                out[outIdx++] = iCurr
                out[outIdx++] = iNext
                rem.removeAt(i)
                clipped = true
                break
            }
        }
        if (!clipped) {
            // Fallback for near-collinear corner: clip the best-scoring positive ear
            var bestIdx = 0
            var bestCross = Float.NEGATIVE_INFINITY
            for (i in rem.indices) {
                val iPrev = rem[(i + rem.size - 1) % rem.size]
                val iCurr = rem[i]
                val iNext = rem[(i + 1) % rem.size]
                val cr = (pts[iCurr] - pts[iPrev]).cross(pts[iNext] - pts[iCurr])
                if (cr > bestCross) {
                    bestCross = cr
                    bestIdx = i
                }
            }
            val iPrev = rem[(bestIdx + rem.size - 1) % rem.size]
            val iCurr = rem[bestIdx]
            val iNext = rem[(bestIdx + 1) % rem.size]
            out[outIdx++] = iPrev
            out[outIdx++] = iCurr
            out[outIdx++] = iNext
            rem.removeAt(bestIdx)
        }
    }
    out[outIdx++] = rem[0]
    out[outIdx++] = rem[1]
    out[outIdx] = rem[2]
    return out
}
