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
 * Full-body 3D industrial cabinet & playfield hardware meshes for the Daito Giken
 * GRAPHICA (e Re:Zero Onigakari 2 style) pachinko cabinet.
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
            segments = 64,
            radialSteps = 3,
            zBackFn = { _, _ -> -0.008f },
            zFrontFn = { frac, _ -> 0.022f - 0.002f * frac * frac }
        )

        // 1c. Recessed circular playfield shadow-box barrel wall (r = 0.212m, z = 0.000..+0.032m, open front & back).
        // Progress outer wall in +Z and inner wall in -Z so lathe geometric normals point strictly outward!
        lathe(
            segments = 64,
            center = V3(PORTAL_CX, PORTAL_CY, 0f),
            rings = listOf(
                CabRing(0.2126f, 0.0000f, 0f, -1f),
                CabRing(0.2176f, 0.0000f, 0f, -1f),
                CabRing(0.2182f, 0.0006f, 1f, 0f),
                CabRing(0.2182f, 0.0314f, 1f, 0f),
                CabRing(0.2176f, 0.0320f, 0f, 1f),
                CabRing(0.2126f, 0.0320f, 0f, 1f),
                CabRing(0.2120f, 0.0314f, -1f, 0f),
                CabRing(0.2120f, 0.0006f, -1f, 0f),
                CabRing(0.2126f, 0.0000f, 0f, -1f)
            )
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
        // Perimeter speaker skirt frame rails
        beveledBox(-0.258f, 0.258f, -0.198f, -0.192f, 0.028f, 0.044f, bevel = 0.0014f)
        beveledBox(-0.258f, 0.258f, -0.255f, -0.249f, 0.028f, 0.044f, bevel = 0.0014f)
        beveledBox(-0.258f, -0.246f, -0.255f, -0.192f, 0.028f, 0.044f, bevel = 0.0014f)
        beveledBox(0.246f, 0.258f, -0.255f, -0.192f, 0.028f, 0.044f, bevel = 0.0014f)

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

        // 2b. Bottom-left stainless chrome door hinge (-0.258, -0.192)
        cylinderY(cx = -0.256f, cz = 0.036f, yMin = -0.206f, yMax = -0.196f, r = 0.0076f, segments = 24)
        cylinderY(cx = -0.256f, cz = 0.036f, yMin = -0.196f, yMax = -0.184f, r = 0.0090f, segments = 24)
        cylinderY(cx = -0.256f, cz = 0.036f, yMin = -0.184f, yMax = -0.177f, r = 0.0070f, segments = 24)
        // Horizontal lower hinge bracket arm & reinforcing lip
        beveledBox(-0.260f, -0.212f, -0.200f, -0.190f, 0.012f, 0.044f, bevel = 0.0014f)
        beveledBox(-0.260f, -0.246f, -0.192f, -0.176f, 0.012f, 0.032f, bevel = 0.0014f)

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
    // 3. Iconic GRAPHICA Pearl-White Sculpted Lower Armor
    // -------------------------------------------------------------------------

    fun buildGraphicaWhiteArmorMesh(engine: Engine): MeshData =
        buildGraphicaWhiteArmorRaw().upload(engine)

    internal fun buildGraphicaWhiteArmorRaw(): RawMesh = rawMesh {
        // Build left and right sweeping sculpted 3D pearl-white cheeks across y in [-0.192, +0.036].
        // Front surface curves smoothly forward in Z from +0.028m at outer flanks to +0.094m
        // hugging the central PUSH tower bay, with a recessed circular pocket on the lower-right
        // for the GRAPHICA rotary handle!
        fun whiteFrontZ(x: Float, y: Float, isRight: Boolean): Float {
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

        // Parametric sculpted grid for left & right main white cheek armor
        val cols = 14
        val rows = 10
        for (isRight in listOf(false, true)) {
            val sign = if (isRight) 1f else -1f
            val front = Array(rows) { Array(cols) { V3.ZERO } }
            val back = Array(rows) { Array(cols) { V3.ZERO } }

            for (r in 0 until rows) {
                val v = r.toFloat() / (rows - 1)
                for (c in 0 until cols) {
                    // Ensure strictly ascending X across columns for outward CCW winding
                    val u = if (isRight) c.toFloat() / (cols - 1) else 1f - c.toFloat() / (cols - 1)
                    // Inner boundary arcs smoothly around the PUSH tower cylinder (r ~ 0.068m at y = -0.064)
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

                    val zf = whiteFrontZ(x, y, isRight)
                    val zb = 0.022f + 0.006f * (1f - u)
                    front[r][c] = V3(x, y, zf)
                    back[r][c] = V3(x, y, zb)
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
    }

    // -------------------------------------------------------------------------
    // 5. Multi-Layered 3D Metallic Gold & Pearl-Silver Upper Ornate Frame Wings
    // -------------------------------------------------------------------------

    fun buildUpperOrnateFrameMesh(engine: Engine): MeshData =
        buildUpperOrnateFrameRaw().upload(engine)

    internal fun buildUpperOrnateFrameRaw(): RawMesh = rawMesh {
        // 5a. Sculpted 3D main upper frame wings wrapping the circular portal (y in [0.025, 0.550], z in [+0.020, +0.056])
        polarRectShell(
            cx = PORTAL_CX,
            cy = PORTAL_CY,
            rInner = 0.216f,
            xMin = -0.256f,
            xMax = 0.256f,
            yMin = 0.025f,
            yMax = 0.550f,
            segments = 64,
            radialSteps = 5,
            zBackFn = { _, _ -> 0.020f },
            zFrontFn = { frac, angle ->
                // Sculptural cheek bulge peaking mid-wing + raised upper/lower crown ridges
                val cheekArch = sin(frac * PI.toFloat()).coerceAtLeast(0f).pow(0.75f)
                val sideWeight = abs(cos(angle)).pow(0.8f)
                val topWeight = max(0f, sin(angle)).pow(1.4f)
                val baseZ = 0.032f + 0.015f * cheekArch + 0.005f * sideWeight * cheekArch + 0.004f * topWeight
                // Outer edge chamfer back toward cabinet wall
                val edgeDrop = 0.007f * smoothstep(0.80f, 1.0f, frac)
                (baseZ - edgeDrop).coerceIn(0.024f, 0.052f)
            }
        )

        // 5b. Heavy inner circular glass-retaining chrome ring (r = 0.214m, z = +0.022..+0.048m)
        lathe(
            segments = 64,
            center = V3(PORTAL_CX, PORTAL_CY, 0f),
            rings = listOf(
                CabRing(0.2095f, 0.0220f, 0f, -1f),
                CabRing(0.2230f, 0.0220f, 0f, -1f),
                CabRing(0.2242f, 0.0235f, 1f, 0f),
                CabRing(0.2242f, 0.0390f, 1f, 0f),
                CabRing(0.2215f, 0.0445f, 0.65f, 0.76f),
                CabRing(0.2185f, 0.0478f, 0.35f, 0.94f),
                CabRing(0.2155f, 0.0480f, 0f, 1f),
                CabRing(0.2130f, 0.0468f, -0.45f, 0.89f),
                CabRing(0.2110f, 0.0415f, -0.82f, 0.57f),
                CabRing(0.2095f, 0.0350f, -1f, 0f),
                CabRing(0.2095f, 0.0220f, -1f, 0f)
            )
        )

        // 5c. Iconic top-left & top-right angled golden corner fins (y = 0.44..0.55, peaking at z = +0.056m!)
        for (sign in listOf(-1f, 1f)) {
            val topFinPts = listOf(
                V2(sign * 0.145f, 0.548f),
                V2(sign * 0.184f, 0.548f),
                V2(sign * 0.248f, 0.448f),
                V2(sign * 0.246f, 0.418f),
                V2(sign * 0.226f, 0.436f),
                V2(sign * 0.166f, 0.514f)
            )
            extrudeBeveledPoly(topFinPts, zBack = 0.034f, zFront = 0.056f, bevelXY = 0.0030f, bevelZ = 0.0055f)

            // Secondary outer top-corner golden blade ear
            val cornerBlade = listOf(
                V2(sign * 0.205f, 0.548f),
                V2(sign * 0.252f, 0.548f),
                V2(sign * 0.254f, 0.470f),
                V2(sign * 0.236f, 0.486f)
            )
            extrudeBeveledPoly(cornerBlade, zBack = 0.032f, zFront = 0.051f, bevelXY = 0.0025f, bevelZ = 0.0040f)

            // Lower cheek swept golden spear fin flanking the transition to the lower white armor
            val lowerSpear = listOf(
                V2(sign * 0.254f, 0.096f),
                V2(sign * 0.254f, 0.068f),
                V2(sign * 0.176f, 0.026f),
                V2(sign * 0.152f, 0.028f),
                V2(sign * 0.172f, 0.044f),
                V2(sign * 0.238f, 0.088f)
            )
            extrudeBeveledPoly(lowerSpear, zBack = 0.030f, zFront = 0.054f, bevelXY = 0.0024f, bevelZ = 0.0045f)

            // Contoured outer side cheek trim bolster framing the vertical diamond LED rail
            loftY(
                listOf(
                    YSection(0.092f, sign * 0.244f, sign * 0.255f, 0.034f, 0.048f, 0.0020f),
                    YSection(0.180f, sign * 0.244f, sign * 0.256f, 0.034f, 0.052f, 0.0022f),
                    YSection(0.270f, sign * 0.244f, sign * 0.256f, 0.034f, 0.053f, 0.0022f),
                    YSection(0.360f, sign * 0.244f, sign * 0.256f, 0.034f, 0.052f, 0.0022f),
                    YSection(0.448f, sign * 0.244f, sign * 0.255f, 0.034f, 0.048f, 0.0020f)
                )
            )
        }

        // 5d. Upper crown apex ornate sculpted brow crest across top center (y = 0.492..0.550)
        loftX(
            listOf(
                CabXSection(-0.155f, 0.498f, 0.548f, 0.032f, 0.050f, 0.004f),
                CabXSection(-0.080f, 0.494f, 0.550f, 0.032f, 0.054f, 0.0045f),
                CabXSection(0.000f, 0.490f, 0.550f, 0.032f, 0.055f, 0.0045f),
                CabXSection(0.080f, 0.494f, 0.550f, 0.032f, 0.054f, 0.0045f),
                CabXSection(0.155f, 0.498f, 0.548f, 0.032f, 0.050f, 0.004f)
            )
        )
    }

    // -------------------------------------------------------------------------
    // 6. Sculpted 3D Translucent LED Diffuser Wings, Diamonds, Rim & Emblem Jewel
    // -------------------------------------------------------------------------

    fun buildGraphicaLedWingsMesh(engine: Engine): MeshData =
        buildGraphicaLedWingsRaw().upload(engine)

    internal fun buildGraphicaLedWingsRaw(): RawMesh = rawMesh {
        // 6a. Twin iconic diagonal LED light-guide strips embedded along the top edge of lower white armor
        for (sign in listOf(-1f, 1f)) {
            val steps = 12
            val path = List(steps + 1) { i ->
                val t = i.toFloat() / steps // 0 near PUSH bay -> 1 at outer wing edge
                val x = sign * (0.072f + t * 0.176f)
                val y = -0.068f + t * 0.084f - 0.006f * sin(t * PI.toFloat())
                // Follow the compound 3D forward curvature of the white armor proud by +3 mm
                val z = 0.095f - 0.044f * t.pow(1.25f)
                val width = 0.0078f + 0.0032f * sin(t * PI.toFloat())
                val depth = 0.0055f + 0.0018f * (1f - t)
                Cut3D(V3(x, y, z), width, depth)
            }
            sweep3D(path, bevel = 0.36f)

            // 6 sculpted faceted prismatic light-pipe jewels embedded along each diagonal wing
            for (k in 0 until 6) {
                val t = (k + 0.5f) / 6f
                val cx = sign * (0.084f + t * 0.152f)
                val cy = -0.062f + t * 0.074f - 0.005f * sin(t * PI.toFloat())
                val cz = 0.096f - 0.042f * t.pow(1.25f)
                diamondGem(cx, cy, cz, rx = 0.0072f, ry = 0.0095f, depthFront = 0.0048f, depthBack = 0.0025f, uBase = t)
            }
        }

        // 6b. Vertical chains of beveled diamond crystal LED lenses along left & right upper frame wings (x = ±0.236m)
        val diamondYs = floatArrayOf(0.116f, 0.176f, 0.236f, 0.296f, 0.356f, 0.416f)
        for (sign in listOf(-1f, 1f)) {
            for ((idx, dy) in diamondYs.withIndex()) {
                val uPhase = idx.toFloat() / (diamondYs.size - 1)
                diamondGem(
                    cx = sign * 0.236f,
                    cy = dy,
                    cz = 0.048f,
                    rx = 0.0110f,
                    ry = 0.0165f,
                    depthFront = 0.0085f,
                    depthBack = 0.0040f,
                    uBase = uPhase
                )
            }
        }

        // 6c. Glowing circular portal inner rim LED halo (r = 0.208m, z = +0.025..+0.034m)
        arc(
            center = V2(PORTAL_CX, PORTAL_CY),
            radius = 0.2082f,
            width = 0.0026f,
            low = 0.0250f,
            high = 0.0340f,
            fromDeg = 0f,
            toDeg = 360f,
            segments = 64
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
        val radius = 0.050f
        val domeHeight = 0.022f

        // 9a. Smooth ergonomic domed circular cap around local origin (z in [0.000, +0.022])
        val rings = buildList {
            add(CabRing(0.000f, 0.0000f, 0f, -1f))
            add(CabRing(radius - 0.0015f, 0.0000f, 0f, -1f))
            add(CabRing(radius, 0.0015f, 1f, 0f))
            add(CabRing(radius, 0.0062f, 1f, 0f))
            // Subtle stepped specular bezel collar at dome shoulder
            add(CabRing(radius - 0.0018f, 0.0080f, 0.70f, 0.71f))
            add(CabRing(radius - 0.0032f, 0.0084f, 0.30f, 0.95f))
            // Smooth spherical cap rising cleanly to domeHeight = 0.022m
            val domeSteps = 10
            val rShoulder = radius - 0.0032f
            val zShoulder = 0.0084f
            val dz = domeHeight - zShoulder
            for (i in 1 until domeSteps) {
                val theta = (PI * 0.5 * i / domeSteps)
                val r = rShoulder * cos(theta).toFloat()
                val z = zShoulder + dz * sin(theta).toFloat()
                val nr = cos(theta).toFloat() / rShoulder
                val nz = sin(theta).toFloat() / dz
                val nl = sqrt(nr * nr + nz * nz)
                add(CabRing(r, z, nr / nl, nz / nl))
            }
            add(CabRing(0.000f, domeHeight, 0f, 1f))
        }
        lathe(segments = 48, center = V3.ZERO, rings = rings)

        // 9b. 8 subtle machined silver radial grip lugs around the perimeter rim of the cap
        for (i in 0 until 8) {
            val a0 = (i * 45.0 - 9.0) * PI / 180.0
            val a1 = (i * 45.0 + 9.0) * PI / 180.0
            val am = (i * 45.0) * PI / 180.0
            sweep(
                listOf(
                    CabCut(V2(cos(a0).toFloat() * 0.0455f, sin(a0).toFloat() * 0.0455f), 0.0016f, 0.75f),
                    CabCut(V2(cos(am).toFloat() * 0.0462f, sin(am).toFloat() * 0.0462f), 0.0022f, 1.00f),
                    CabCut(V2(cos(a1).toFloat() * 0.0455f, sin(a1).toFloat() * 0.0455f), 0.0016f, 0.75f)
                ),
                low = 0.0050f,
                high = 0.0112f,
                bevel = 0.42f
            )
        }
    }

    // -------------------------------------------------------------------------
    // 10. GRAPHICA Rotary Handle Base & Sculpted V-Spoke Knob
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

        // 10d. Iconic GRAPHICA sculpted upper-left thumb spur / shark-fin grip (extending cleanly to r = 0.042m)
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

        // 10e. Deep V-shaped angled cutaway spokes across the rotary face (iconic GRAPHICA "V" motif!)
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

    fun buildStageAndRightHighwayMesh(engine: Engine): MeshData =
        buildStageAndRightHighwayRaw().upload(engine)

    internal fun buildStageAndRightHighwayRaw(): RawMesh = rawMesh {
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
        // Left bar
        loftY(
            listOf(
                YSection(yOutB, xOutL, xInL, -0.002f, 0.0175f, 0.0022f),
                YSection(yInB, xOutL, xInL, -0.002f, 0.0180f, 0.0022f),
                YSection(yInT, xOutL, xInL, -0.002f, 0.0180f, 0.0022f),
                YSection(yOutT, xOutL, xInL, -0.002f, 0.0175f, 0.0022f)
            )
        )
        // Right bar
        loftY(
            listOf(
                YSection(yOutB, xInR, xOutR, -0.002f, 0.0175f, 0.0022f),
                YSection(yInB, xInR, xOutR, -0.002f, 0.0180f, 0.0022f),
                YSection(yInT, xInR, xOutR, -0.002f, 0.0180f, 0.0022f),
                YSection(yOutT, xInR, xOutR, -0.002f, 0.0175f, 0.0022f)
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

        // 11b. 3D curved Center Stage shelf (x in [-0.074, +0.074], y in [0.194, 0.226], z in [0.000, +0.018])
        // Smooth parabolic stage shelf dipping gently toward center exit above Heso (0, 0.132)
        val stageSteps = 16
        val stageSections = List(stageSteps + 1) { i ->
            val t = -1f + 2f * i / stageSteps // -1..+1
            val x = t * 0.074f
            val dip = 1f - t * t // 1 at center, 0 at edges
            val yBot = 0.204f - 0.010f * dip // 0.194 at center, 0.204 at ends
            val yTop = yBot + 0.018f + 0.004f * (1f - dip)
            CabXSection(x, yBot, yTop, 0.000f, 0.0055f, 0.0012f)
        }
        loftX(stageSections)

        // Sculpted curved front retaining guard rail along the bottom edge of the Center Stage
        val guardPath = List(stageSteps + 1) { i ->
            val t = -1f + 2f * i / stageSteps
            val x = t * 0.074f
            val dip = 1f - t * t
            val y = 0.205f - 0.0095f * dip
            CabCut(V2(x, y), 0.0022f, 0.78f + 0.22f * abs(t))
        }
        sweep(guardPath, low = 0.0045f, high = 0.0180f, bevel = 0.42f)

        // Center V-funnel deflector ribs guiding stage balls smoothly toward Heso (x = 0)
        for (sign in listOf(-1f, 1f)) {
            sweep(
                listOf(
                    CabCut(V2(sign * 0.068f, 0.214f), 0.0020f, 0.85f),
                    CabCut(V2(sign * 0.040f, 0.206f), 0.0024f, 1.00f),
                    CabCut(V2(sign * 0.015f, 0.201f), 0.0020f, 0.80f)
                ),
                low = 0.0040f,
                high = 0.0145f,
                bevel = 0.38f
            )
        }

        // Left Warp Tunnel Roof (connecting left playfield warp entrance smoothly onto the Center Stage)
        loftX(
            listOf(
                CabXSection(-0.094f, 0.220f, 0.246f, 0.0118f, 0.0180f, 0.0016f),
                CabXSection(-0.076f, 0.214f, 0.238f, 0.0118f, 0.0180f, 0.0016f),
                CabXSection(-0.058f, 0.208f, 0.228f, 0.0118f, 0.0172f, 0.0015f)
            )
        )
        // Left warp tunnel upper cheek wall
        sweep(
            listOf(
                CabCut(V2(-0.094f, 0.244f), 0.0026f),
                CabCut(V2(-0.076f, 0.236f), 0.0026f),
                CabCut(V2(-0.058f, 0.226f), 0.0022f)
            ),
            low = 0.000f,
            high = 0.0175f,
            bevel = 0.35f
        )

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
        // Half-screen sculpted 3D angular mecha shutter around local origin (0,0,0):
        // width = 0.090m (x in [-0.045, +0.045]), height = 0.194m (y in [-0.097, +0.097]), z in [+0.013, +0.022]
        // Complementary interlocking jagged diagonal meeting edge along the inner seam!
        val seamPts = listOf(
            Pair(-0.097f, 0.000f),
            Pair(-0.064f, 0.006f),
            Pair(-0.026f, -0.006f),
            Pair(0.018f, 0.006f),
            Pair(0.058f, -0.005f),
            Pair(0.097f, 0.001f)
        )

        val shutterPoly = if (!isRight) {
            // Left shutter: straight outer edge at x = -0.045, interlocking jagged edge on +X reaching +0.045
            buildList {
                add(V2(-0.045f, -0.097f))
                for ((y, dx) in seamPts) {
                    add(V2(0.039f + dx, y))
                }
                add(V2(-0.045f, 0.097f))
            }
        } else {
            // Right shutter: complementary interlocking jagged edge on -X reaching -0.045, straight outer edge at +0.045
            buildList {
                for ((y, dx) in seamPts.asReversed()) {
                    add(V2(-0.039f + dx, y))
                }
                add(V2(0.045f, -0.097f))
                add(V2(0.045f, 0.097f))
            }
        }

        // Main heavy beveled mecha blast-door slab (z = +0.0130..+0.0185m)
        extrudeBeveledPoly(shutterPoly, zBack = 0.0130f, zFront = 0.0185f, bevelXY = 0.0022f, bevelZ = 0.0016f)

        // Embossed 3D angular mecha relief ribs & diagonal armor plating (z = +0.0178..+0.0220m)
        val dirSign = if (isRight) 1f else -1f // points toward outer edge
        val ribOffsets = floatArrayOf(-0.066f, -0.022f, 0.022f, 0.064f)
        for (ry in ribOffsets) {
            sweep(
                listOf(
                    CabCut(V2(dirSign * 0.038f, ry + 0.012f), 0.0044f, 0.90f),
                    CabCut(V2(dirSign * 0.004f, ry), 0.0054f, 1.00f),
                    CabCut(V2(-dirSign * 0.026f, ry - 0.008f), 0.0042f, 0.85f)
                ),
                low = 0.0176f,
                high = 0.0216f,
                bevel = 0.42f
            )
        }

        // Dramatic interlocking half-V emblem boss near the meeting seam (forms a giant V when shut!)
        sweep(
            listOf(
                CabCut(V2(dirSign * 0.028f, 0.044f), 0.0042f, 0.85f),
                CabCut(V2(-dirSign * 0.010f, 0.004f), 0.0058f, 1.00f),
                CabCut(V2(-dirSign * 0.032f, -0.028f), 0.0052f, 0.95f)
            ),
            low = 0.0180f,
            high = 0.0220f,
            bevel = 0.40f
        )

        // Vertical outer mechanical reinforcement stile along outer edge
        val outerX = dirSign * 0.0395f
        loftY(
            listOf(
                YSection(-0.092f, outerX - 0.0045f, outerX + 0.0045f, 0.0176f, 0.0218f, 0.0012f),
                YSection(0.092f, outerX - 0.0045f, outerX + 0.0045f, 0.0176f, 0.0218f, 0.0012f)
            )
        )
    }

    fun buildTitleDropGimmickMesh(engine: Engine): MeshData =
        buildTitleDropGimmickRaw().upload(engine)

    internal fun buildTitleDropGimmickRaw(): RawMesh = rawMesh {
        // Massive sculpted 3D metallic Oni-V Crown / Title Crest around local origin (0,0,0):
        // width = 0.172m (x in [-0.086, +0.086]), height = 0.096m (y in [-0.048, +0.048]), z in [+0.014, +0.026]

        // 12h. Heavy multi-bevel primary V emblem core
        sweep(
            listOf(
                CabCut(V2(-0.060f, 0.022f), 0.0085f, 0.86f),
                CabCut(V2(-0.030f, -0.010f), 0.0102f, 1.00f),
                CabCut(V2(0.000f, -0.0365f), 0.0112f, 1.00f),
                CabCut(V2(0.030f, -0.010f), 0.0102f, 1.00f),
                CabCut(V2(0.060f, 0.022f), 0.0085f, 0.86f)
            ),
            low = 0.0140f,
            high = 0.0248f,
            bevel = 0.42f
        )
        // Secondary inner raised crown ridge nested inside the V
        sweep(
            listOf(
                CabCut(V2(-0.046f, 0.018f), 0.0040f, 0.85f),
                CabCut(V2(0.000f, -0.028f), 0.0052f, 1.00f),
                CabCut(V2(0.046f, 0.018f), 0.0040f, 0.85f)
            ),
            low = 0.0205f,
            high = 0.0256f,
            bevel = 0.45f
        )

        // 12i. Twin swept Oni horns + sharp upper/lower wing blades spanning full width 0.172m
        for (sign in listOf(-1f, 1f)) {
            // Swept Oni horn curving aggressively up to y = +0.048m
            sweep(
                listOf(
                    CabCut(V2(sign * 0.016f, 0.004f), 0.0080f, 1.00f),
                    CabCut(V2(sign * 0.037f, 0.021f), 0.0066f, 0.94f),
                    CabCut(V2(sign * 0.055f, 0.036f), 0.0044f, 0.82f),
                    CabCut(V2(sign * 0.066f, 0.046f), 0.0020f, 0.65f)
                ),
                low = 0.0148f,
                high = 0.0248f,
                bevel = 0.44f
            )

            // Primary upper swept mecha wing blade reaching x = ±0.086m
            sweep(
                listOf(
                    CabCut(V2(sign * 0.030f, 0.006f), 0.0072f, 0.95f),
                    CabCut(V2(sign * 0.061f, 0.014f), 0.0060f, 0.88f),
                    CabCut(V2(sign * 0.0845f, 0.002f), 0.0022f, 0.65f)
                ),
                low = 0.0142f,
                high = 0.0230f,
                bevel = 0.44f
            )

            // Secondary lower swept fang wing blade
            sweep(
                listOf(
                    CabCut(V2(sign * 0.020f, -0.018f), 0.0056f, 0.88f),
                    CabCut(V2(sign * 0.052f, -0.022f), 0.0046f, 0.80f),
                    CabCut(V2(sign * 0.076f, -0.012f), 0.0022f, 0.60f)
                ),
                low = 0.0142f,
                high = 0.0220f,
                bevel = 0.42f
            )
        }

        // 12j. Faceted central Oni ruby boss + octagonal bezel crest peaking at z = +0.0260m
        boss(V3(0f, -0.006f, 0f), 0.0175f, 0.0142f, 0.0232f, sides = 8, bevel = 0.28f)
        diamondGem(
            cx = 0.0f,
            cy = -0.006f,
            cz = 0.0220f,
            rx = 0.0110f,
            ry = 0.0135f,
            depthFront = 0.0040f,
            depthBack = 0.0022f,
            uBase = 0.5f
        )
    }

    // -------------------------------------------------------------------------
    // 13. Crisp Circular Tempered Front Glass Disc
    // -------------------------------------------------------------------------

    fun buildCircularFrontGlassMesh(engine: Engine): MeshData =
        buildCircularFrontGlassRaw().upload(engine)

    internal fun buildCircularFrontGlassRaw(): RawMesh = rawMesh {
        val segments = 64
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
     * Watertight polar-to-rectangle annular 3D sculpted wall:
     * Connects a circular inner portal (cx, cy, rInner) seamlessly to an outer bounding rectangle
     * [xMin..xMax] x [yMin..yMax] with arbitrary 3D sculpted Z depth!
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
        zFrontFn: (Float, Float) -> Float
    ) {
        val fRing = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }
        val bRing = Array(radialSteps + 1) { Array(segments) { V3.ZERO } }

        for (i in 0 until segments) {
            val angle = (2.0 * PI * i / segments).toFloat()
            val dx = cos(angle)
            val dy = sin(angle)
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

        // Front & back annular faces
        for (s in 0 until radialSteps) {
            val v0 = s.toFloat() / radialSteps
            val v1 = (s + 1).toFloat() / radialSteps
            for (i in 0 until segments) {
                val j = (i + 1) % segments
                val u0 = i.toFloat() / segments
                val u1 = (i + 1).toFloat() / segments
                // (+r) x (+theta) = +Z outward front
                facetQuad(fRing[s][i], fRing[s + 1][i], fRing[s + 1][j], fRing[s][j], u0, v0, u1, v1)
                // Reversed for -Z outward back
                facetQuad(bRing[s + 1][i], bRing[s][i], bRing[s][j], bRing[s + 1][j], u0, v1, u1, v0)
            }
        }

        // Inner circular cutout wall (outward normal points toward portal center = -r)
        for (i in 0 until segments) {
            val j = (i + 1) % segments
            facetQuad(fRing[0][i], fRing[0][j], bRing[0][j], bRing[0][i])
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
