package com.vzone.pachinko.render

import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.utils.IBLPrefilterContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Generates a high-resolution (1024x512) Blender Cycles-grade Tokyo pachinko parlor studio HDRI:
 * - Deep dark parlor interior reflection contrast bands across the equatorial/player zone so 11 mm
 *   mirror-chrome steel balls exhibit unmistakable liquid-chrome dark-vs-white 3D curvature
 * - Crisp physical rectangular overhead fluorescent softbox panels + parallel aisle LED tubes
 *   (smooth beveled studio diffuser edges — zero blurry blob or boxy specular artifacts)
 * - Sharp upper-right diamond studio catchlight for pinpoint jewelry glints on balls & brass pins
 * - Tall grazing warm-champagne left & cool-silver right parlor aisle rim strips that naturally
 *   outline chrome steel ball silhouettes without any fake emissive glow
 * - Subtle warm walnut/brass lower parlor floor bounce grounding ball undersides
 */
object ProceduralIblBuilder {

    private const val EQUIRECT_WIDTH = 1024
    private const val EQUIRECT_HEIGHT = 512

    data class EnvironmentHandle(
        val indirectLight: IndirectLight,
        val skybox: Skybox,
        val reflectionsTexture: Texture,
        val skyboxTexture: Texture
    ) {
        fun destroy(engine: Engine) {
            engine.destroyIndirectLight(indirectLight)
            engine.destroySkybox(skybox)
            engine.destroyTexture(reflectionsTexture)
            engine.destroyTexture(skyboxTexture)
        }
    }

    fun buildParlorEnvironment(engine: Engine): EnvironmentHandle {
        val equirect = createHdrEquirectangularTexture(engine, EQUIRECT_WIDTH, EQUIRECT_HEIGHT)

        // Prefilter into GGX specular cubemap via Filament GPU pipeline
        val prefilterContext = IBLPrefilterContext(engine)
        val eqToCube = IBLPrefilterContext.EquirectangularToCubemap(prefilterContext)
        val specularFilter = IBLPrefilterContext.SpecularFilter(prefilterContext)

        val rawCube = eqToCube.run(equirect)
        val reflections = specularFilter.run(rawCube)

        // Clean up temporary equirectangular & prefilter passes immediately
        specularFilter.destroy()
        eqToCube.destroy()
        prefilterContext.destroy()
        engine.destroyTexture(equirect)

        // Calibrated 3-band Cycles studio irradiance spherical harmonics:
        // Neutral-warm overhead softbox dominance + gentle cool/warm lateral sculpting
        // (keeps 24K gold pure warm molten gold, pearl white clean ceramic, and laminated acrylic rich)
        val irradianceSh = floatArrayOf(
            // Band 0 (clean neutral-warm studio ambient base; balanced Cycles contrast)
            0.72f, 0.71f, 0.71f,
            // Band 1 (directional L1: y, z, x)
            0.40f, 0.39f, 0.37f,
            0.45f, 0.45f, 0.46f,
            0.07f, 0.04f, -0.02f,
            // Band 2 (quadrupole contrast for realistic metallic, pearl & crystal bevel depth)
            0.05f, 0.03f, 0.00f,
            0.11f, 0.10f, 0.09f,
            0.14f, 0.13f, 0.12f,
            0.05f, 0.04f, 0.02f,
            0.11f, 0.09f, 0.07f
        )

        val indirectLight = IndirectLight.Builder()
            .reflections(reflections)
            .irradiance(3, irradianceSh)
            .intensity(35_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .color(0.012f, 0.013f, 0.020f, 1.0f)
            .build(engine)

        return EnvironmentHandle(
            indirectLight = indirectLight,
            skybox = skybox,
            reflectionsTexture = reflections,
            skyboxTexture = rawCube
        )
    }

    /**
     * Builds a bright, neutral-warm Japanese game-center fluorescent studio HDRI spanning BOTH
     * +Z and -Z hemispheres so horizontal brushed-silver medals, 24K gold coins, and brushed
     * 304 stainless steel pusher decks reflect luminous arcade ceiling panels (never dark gunmetal!).
     */
    fun buildArcadeBrightEnvironment(engine: Engine): EnvironmentHandle {
        val equirect = createArcadeBrightEquirectTexture(engine, EQUIRECT_WIDTH, EQUIRECT_HEIGHT)

        val prefilterContext = IBLPrefilterContext(engine)
        val eqToCube = IBLPrefilterContext.EquirectangularToCubemap(prefilterContext)
        val specularFilter = IBLPrefilterContext.SpecularFilter(prefilterContext)

        val rawCube = eqToCube.run(equirect)
        val reflections = specularFilter.run(rawCube)

        specularFilter.destroy()
        eqToCube.destroy()
        prefilterContext.destroy()
        engine.destroyTexture(equirect)

        val irradianceSh = floatArrayOf(
            // Band 0: calibrated neutral-warm indoor arcade hall ambient
            0.78f, 0.77f, 0.75f,
            // Band 1: overhead fluorescent troffer dominance (+Y) + gentle front hall fill (+Z)
            0.34f, 0.33f, 0.32f,
            0.16f, 0.15f, 0.14f,
            0.03f, 0.02f, 0.01f,
            // Band 2: rich metallic specular gradient for satin silver coins & brushed 304 steel
            0.04f, 0.03f, 0.02f,
            0.09f, 0.09f, 0.08f,
            0.16f, 0.15f, 0.14f,
            0.05f, 0.04f, 0.03f,
            0.10f, 0.09f, 0.08f
        )

        val indirectLight = IndirectLight.Builder()
            .reflections(reflections)
            .irradiance(3, irradianceSh)
            .intensity(40_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .color(0.052f, 0.055f, 0.064f, 1.0f)
            .build(engine)

        return EnvironmentHandle(
            indirectLight = indirectLight,
            skybox = skybox,
            reflectionsTexture = reflections,
            skyboxTexture = rawCube
        )
    }

    private fun createArcadeBrightEquirectTexture(engine: Engine, width: Int, height: Int): Texture {
        val halfPixels = ShortArray(width * height * 4)
        val oneHalf = floatToHalfInline(1.0f)

        val sinPhiTable = FloatArray(width)
        val cosPhiTable = FloatArray(width)
        val piF = PI.toFloat()
        val invW = 1f / width.toFloat()
        val invH = 1f / height.toFloat()
        for (x in 0 until width) {
            val phi = (((x + 0.5f) * invW) * 2f - 1f) * piF
            sinPhiTable[x] = sin(phi)
            cosPhiTable[x] = cos(phi)
        }

        var outIdx = 0
        for (y in 0 until height) {
            val theta = ((y + 0.5f) * invH) * piF
            val sinT = sin(theta)
            val dy = cos(theta)

            // Physically calibrated Japanese game-center ceiling & room HDRI:
            // Horizontal medals viewed at 23..29 deg pitch reflect along (dy ~ +0.42..+0.50, dz ~ -0.87..-0.91),
            // and the vertical front brushed-stainless apron reflects along (dy ~ +0.42..+0.50, dz ~ +0.87..+0.91)!
            // Placing luminous fluorescent ceiling troffer bays across BOTH grazing -Z and +Z bands (separated by
            // realistic acoustic ceiling mullions) makes satin silver coins gleam bright natural cupronickel silver
            // with silky tonal shifts across every coin face & crisp metallic separation in 14-layer stacks!
            val ceilingMask = smoothstepInline(0.04f, 0.28f, dy)
            val ceilingTileBase = 0.88f + 0.36f * max(0f, dy)
            val wallAndFloorBase = 0.38f + 0.14f * max(0f, -dy)
            val baseLum = ceilingTileBase * ceilingMask + wallAndFloorBase * (1f - ceilingMask)

            val horizonCrease = softRectInline(dy + 0.03f, 0.07f, 0.08f)
            val envLum = baseLum * (1f - 0.22f * horizonCrease)

            val baseR = envLum * 1.005f
            val baseG = envLum * 0.996f
            val baseB = envLum * 0.980f

            val trofferLowY = if (dy > 0.16f && dy < 0.72f) softRectInline(dy - 0.42f, 0.19f, 0.08f) else 0f
            val trofferHighY = if (dy > 0.56f && dy < 0.98f) softRectInline(dy - 0.78f, 0.16f, 0.06f) else 0f
            val cabinetWallY = if (dy > -0.22f && dy < 0.24f) softRectInline(dy - 0.01f, 0.15f, 0.09f) else 0f
            val bokehBandY = if (dy > -0.06f && dy < 0.34f) softRectInline(dy - 0.14f, 0.14f, 0.08f) else 0f

            for (x in 0 until width) {
                val dx = sinT * sinPhiTable[x]
                val dz = sinT * cosPhiTable[x]

                var r = baseR
                var g = baseG
                var b = baseB

                // 1. Primary game-center overhead fluorescent ceiling light banks spanning BOTH -Z (dz = -0.32..-0.99,
                //    reflected directly by flat horizontal silver coins & stainless pusher decks!) AND +Z (dz = +0.32..+0.99,
                //    reflected by the vertical front stainless apron & tilted coins!).
                if (trofferLowY > 0f) {
                    val rearSpan = softRectInline(dz + 0.74f, 0.28f, 0.12f)
                    val frontSpan = softRectInline(dz - 0.72f, 0.28f, 0.12f)
                    // 3 distinct fluorescent bays with natural acoustic ceiling grid beams between them
                    // so coins exhibit photographic metallic gradients instead of flat uniform white!
                    val bayL = softRectInline(dx + 0.56f, 0.17f, 0.06f)
                    val bayC = softRectInline(dx, 0.24f, 0.08f)
                    val bayR = softRectInline(dx - 0.56f, 0.17f, 0.06f)
                    val bayMask = (bayL * 0.92f + bayC * 1.12f + bayR * 0.92f).coerceAtMost(1.18f)
                    // Subtle warm-neutral ceiling cross-baffle ripple along dy for curved metallic gradients
                    val crossGrid = 0.84f + 0.16f * sin(dy * 24.0f)
                    val bankLum = (2.75f * rearSpan + 2.35f * frontSpan) * bayMask * crossGrid * trofferLowY
                    if (bankLum > 0f) {
                        r += bankLum * 1.012f
                        g += bankLum * 0.998f
                        b += bankLum * 0.974f
                    }
                    // Realistic medium-gray acoustic T-bar dividers between ceiling troffers
                    val tbar = softRectInline(abs(dx) - 0.33f, 0.028f, 0.018f) * trofferLowY
                    if (tbar > 0f) {
                        val d = 1f - 0.30f * tbar
                        r *= d; g *= d; b *= d
                    }
                }

                // 2. High-zenith twin parallel fluorescent ceiling tubes
                if (trofferHighY > 0f) {
                    val tubeL = softRectInline(dx + 0.26f, 0.09f, 0.04f)
                    val tubeR = softRectInline(dx - 0.26f, 0.09f, 0.04f)
                    val tubeLum = 3.10f * (tubeL + tubeR) * trofferHighY
                    if (tubeLum > 0f) {
                        r += tubeLum * 1.01f
                        g += tubeLum * 1.00f
                        b += tubeLum * 0.98f
                    }
                }

                // 3. Asymmetric real-hall arcade clutter: steel aisle stanchions, warm tungsten ceiling
                //    downlights, and multi-colored distant cabinet marquee bokeh panels (eliminates sterile
                //    mathematical symmetry so every curved coin edge & stainless panel reflects a lived-in hall!)
                if (cabinetWallY > 0f) {
                    val pillarL = softRectInline(dx + 0.86f, 0.10f, 0.05f) * cabinetWallY
                    val pillarR = softRectInline(dx - 0.80f, 0.13f, 0.06f) * cabinetWallY
                    val pillar = (pillarL + pillarR).coerceAtMost(1f)
                    if (pillar > 0f) {
                        val d = 1f - 0.36f * pillar
                        r *= d; g *= d; b *= d
                    }
                    // Asymmetric warm front-left aisle & cool front-right reflection cards
                    val warmFront = softRectInline(dz - 0.72f, 0.24f, 0.12f) * softRectInline(dx + 0.26f, 0.30f, 0.12f) * cabinetWallY
                    if (warmFront > 0f) {
                        r += 0.72f * warmFront
                        g += 0.62f * warmFront
                        b += 0.48f * warmFront
                    }
                    // Fine horizontal neighboring arcade cabinet light-strip bokeh array
                    val aisleWave = sin(dx * 19.0f + dz * 7.0f) * sin(dy * 26.0f + 0.8f)
                    if (aisleWave > 0.35f) {
                        val bGlow = (aisleWave - 0.35f) * 0.75f * cabinetWallY
                        val warmBias = 0.5f + 0.5f * sin(dx * 7.3f)
                        r += bGlow * (0.65f + 0.55f * warmBias)
                        g += bGlow * (0.68f + 0.22f * warmBias)
                        b += bGlow * (1.05f - 0.45f * warmBias)
                    }
                }

                // 4. Warm halogen ceiling spotlights (3400K accent pools mixing with 5000K fluorescent tubes)
                //    + distant arcade signage reflections for realistic photographic color-temp complexity!
                if (dy > 0.32f && dy < 0.86f) {
                    val spotWave = sin(dx * 11.5f + 0.4f) * sin(dz * 9.5f - 0.6f)
                    if (spotWave > 0.72f) {
                        val s = ((spotWave - 0.72f) / 0.28f)
                        val spotLum = s * s * 1.35f
                        r += spotLum * 1.12f
                        g += spotLum * 0.94f
                        b += spotLum * 0.72f
                    }
                }
                if (bokehBandY > 0f) {
                    val leftWarm = softRectInline(dx + 0.76f, 0.15f, 0.08f) * softRectInline(dz - 0.14f, 0.28f, 0.12f) * bokehBandY
                    val rightCool = softRectInline(dx - 0.76f, 0.15f, 0.08f) * softRectInline(dz - 0.14f, 0.28f, 0.12f) * bokehBandY
                    if (leftWarm > 0f) {
                        r += 0.78f * leftWarm
                        g += 0.64f * leftWarm
                        b += 0.42f * leftWarm
                    }
                    if (rightCool > 0f) {
                        r += 0.48f * rightCool
                        g += 0.62f * rightCool
                        b += 0.80f * rightCool
                    }
                }

                halfPixels[outIdx++] = floatToHalfInline(r)
                halfPixels[outIdx++] = floatToHalfInline(g)
                halfPixels[outIdx++] = floatToHalfInline(b)
                halfPixels[outIdx++] = oneHalf
            }
        }

        val data = ByteBuffer.allocateDirect(halfPixels.size * 2).order(ByteOrder.nativeOrder())
        data.asShortBuffer().put(halfPixels)
        data.position(0)

        val tex = Texture.Builder()
            .width(width)
            .height(height)
            .levels(0xFF)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.RGBA16F)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)

        @Suppress("DEPRECATION")
        val descriptor = Texture.PixelBufferDescriptor(
            data,
            Texture.Format.RGBA,
            Texture.Type.HALF
        )
        tex.setImage(engine, 0, descriptor)
        tex.generateMipmaps(engine)
        return tex
    }

    private fun createHdrEquirectangularTexture(engine: Engine, width: Int, height: Int): Texture {
        val halfPixels = ShortArray(width * height * 4)
        val oneHalf = floatToHalfInline(1.0f)

        // Precompute azimuth trig tables once so 1024x512 synthesis completes without main-thread stall
        val sinPhiTable = FloatArray(width)
        val cosPhiTable = FloatArray(width)
        val piF = PI.toFloat()
        val invW = 1f / width.toFloat()
        val invH = 1f / height.toFloat()
        for (x in 0 until width) {
            val phi = (((x + 0.5f) * invW) * 2f - 1f) * piF
            sinPhiTable[x] = sin(phi)
            cosPhiTable[x] = cos(phi)
        }

        var outIdx = 0
        for (y in 0 until height) {
            val theta = ((y + 0.5f) * invH) * piF // 0 = zenith (+Y), PI = nadir (-Y)
            val sinT = sin(theta)
            val dy = cos(theta)

            // Studio architectural sky-to-parlor horizon transition:
            // Deep dark parlor interior below horizon -> clean soft dark-slate ceiling above
            val upperSky = smoothstepInline(-0.08f, 0.24f, dy)
            val dHoriz = dy + 0.06f
            val darkHorizonBand = if (abs(dHoriz) < 0.45f) exp(-34f * dHoriz * dHoriz) else 0f
            val ceilingBase = 0.032f + 0.175f * upperSky + 0.12f * max(0f, dy)
            val floorBase = 0.020f + 0.036f * max(0f, -dy)
            val envLum = (ceilingBase * upperSky + floorBase * (1f - upperSky)) * (1f - 0.56f * darkHorizonBand)
            val baseR = envLum * 0.96f
            val baseG = envLum * 0.98f
            val baseB = envLum * 1.06f

            // Row-invariant masks hoisted out of the 1024-pixel inner loop
            val frontDarkY = if (dy > -0.62f && dy < 0.34f) {
                (1f - smoothstepInline(0.14f, 0.34f, dy)) * smoothstepInline(-0.62f, -0.22f, dy)
            } else 0f
            val frontCardY = if (dy > -0.06f && dy < 0.54f) softRectInline(dy - 0.24f, 0.16f, 0.14f) else 0f
            val zenithY = if (dy > 0.72f && dy < 0.92f) softRectInline(dy - 0.82f, 0.065f, 0.025f) else 0f
            val rimY = if (dy > -0.54f && dy < 0.70f) softRectInline(dy - 0.08f, 0.44f, 0.18f) else 0f
            val nadirY = if (dy < -0.52f) smoothstepInline(-0.52f, -0.88f, dy) else 0f
            val rearY = if (dy > -0.50f && dy < 0.70f) softRectInline(dy - 0.10f, 0.38f, 0.22f) else 0f
            val mayHitPrimary = dy > 0.28f && dy < 0.80f
            val mayHitMidRib = dy > 0.00f && dy < 0.46f
            val dSpotY = dy - 0.39f
            val dSpotYSq = dSpotY * dSpotY
            val mayHitSpot = dSpotYSq < 0.045f

            for (x in 0 until width) {
                val dx = sinT * sinPhiTable[x]
                val dz = sinT * cosPhiTable[x] // +Z faces the player / viewer in front of the glass

                var r = baseR
                var g = baseG
                var b = baseB

                // Dark player/aisle reflection contrast well straight in front (+Z, equatorial to lower-mid):
                // Carves unmistakable liquid-mirror dark belly band inside every 11 mm chrome steel ball!
                if (frontDarkY > 0f && dz > 0.28f) {
                    val absDx = abs(dx)
                    if (absDx < 0.68f) {
                        val frontDarkMask = smoothstepInline(0.28f, 0.82f, dz) *
                            frontDarkY *
                            (1f - smoothstepInline(0.32f, 0.68f, absDx))
                        val darkFactor = 1f - 0.64f * frontDarkMask
                        r *= darkFactor
                        g *= darkFactor
                        b *= darkFactor
                    }
                }

                // Subtle broad studio front-upper fill card (keeps flat metals & pearl armor luminous)
                if (frontCardY > 0f && dz > 0.35f) {
                    val fc = softRectInline(dx + 0.04f, 0.42f, 0.24f) * frontCardY * smoothstepInline(0.35f, 0.85f, dz)
                    if (fc > 0f) {
                        r += 0.50f * fc
                        g += 0.51f * fc
                        b += 0.54f * fc
                    }
                }

                // 1. Primary overhead parlor ceiling fluorescent troffer grid (multi-bay Cycles reflections,
                //    eliminates flat smooth CG blobs on gold bezels & carves crisp liquid-chrome arcs on steel balls!)
                if (mayHitPrimary && dz > 0.16f) {
                    val tiltedDy = dy - 0.54f + 0.09f * dx
                    val dzSoft = smoothstepInline(0.16f, 0.48f, dz)
                    val bayL = softRectInline(dx + 0.42f, 0.135f, 0.036f)
                    val bayC = softRectInline(dx + 0.02f, 0.155f, 0.040f)
                    val bayR = softRectInline(dx - 0.38f, 0.135f, 0.036f)
                    val yBand = softRectInline(tiltedDy, 0.115f, 0.032f)
                    val yCore = softRectInline(tiltedDy, 0.056f, 0.018f)
                    val primaryDiffuser = (bayL * 0.88f + bayC * 1.05f + bayR * 0.92f) * yBand * dzSoft
                    val primaryHotCore = (bayL * 0.72f + bayC * 1.00f + bayR * 0.76f) * yCore * smoothstepInline(0.24f, 0.54f, dz)
                    val primaryLum = 10.2f * primaryDiffuser + 7.2f * primaryHotCore
                    if (primaryLum > 0f) {
                        r += primaryLum
                        g += primaryLum * 0.985f
                        b += primaryLum * 0.962f
                    }
                    // Dark architectural ceiling mullions between troffer bays (sharp real-world contrast!)
                    val mullion = (softRectInline(dx + 0.22f, 0.024f, 0.012f) +
                        softRectInline(dx - 0.18f, 0.024f, 0.012f)) * yBand * dzSoft
                    if (mullion > 0f) {
                        val mDark = 1f - 0.52f * mullion.coerceAtMost(1f)
                        r *= mDark; g *= mDark; b *= mDark
                    }
                }

                // 2. Parallel upper-zenith parlor aisle LED canopy strip + recessed circular halogen downlights
                if (zenithY > 0f && dz > -0.15f) {
                    val zenithStrip = softRectInline(dx - 0.04f, 0.54f, 0.09f) *
                        zenithY *
                        smoothstepInline(-0.15f, 0.22f, dz)
                    val downlightPulse = 0.65f + 0.35f * sin(dx * 16.0f) * sin(dx * 16.0f)
                    if (zenithStrip > 0f) {
                        r += 7.6f * zenithStrip * downlightPulse
                        g += 7.4f * zenithStrip * downlightPulse
                        b += 7.8f * zenithStrip * downlightPulse
                    }
                }

                // 3. Lower-front counter-angle softbox accent rib + opposite-island signage reflection
                if (mayHitMidRib && dz > 0.45f) {
                    val midRib = softRectInline(dx - 0.26f, 0.22f, 0.06f) *
                        softRectInline(dy - 0.22f - 0.14f * dx, 0.042f, 0.020f) *
                        smoothstepInline(0.50f, 0.84f, dz)
                    val leftSign = softRectInline(dx + 0.34f, 0.18f, 0.06f) *
                        softRectInline(dy - 0.16f + 0.12f * dx, 0.036f, 0.018f) *
                        smoothstepInline(0.45f, 0.80f, dz)
                    if (midRib > 0f) {
                        r += 4.2f * midRib
                        g += 4.15f * midRib
                        b += 4.45f * midRib
                    }
                    if (leftSign > 0f) {
                        r += 2.6f * leftSign
                        g += 2.15f * leftSign
                        b += 1.65f * leftSign
                    }
                }

                // 4. Crisp pinpoint upper-right diamond studio catchlight (only evaluates exp inside tight cone!)
                if (mayHitSpot && dz > 0.65f) {
                    val dSpotX = dx - 0.25f
                    val dSpotZ = dz - 0.885f
                    val spotDistSq = dSpotX * dSpotX + dSpotYSq + dSpotZ * dSpotZ
                    if (spotDistSq < 0.045f) {
                        val keySpot = exp(-240f * spotDistSq)
                        r += 21.0f * keySpot
                        g += 20.6f * keySpot
                        b += 20.0f * keySpot
                    }
                }

                // 5. Tall grazing warm-champagne LEFT parlor aisle softbox strip (natural chrome silhouette rim!)
                if (rimY > 0f && dx < -0.72f && dz > -0.28f && dz < 0.74f) {
                    val leftRim = softRectInline(dx + 0.91f, 0.11f, 0.065f) *
                        rimY *
                        softRectInline(dz - 0.22f, 0.34f, 0.16f)
                    if (leftRim > 0f) {
                        r += 5.8f * leftRim
                        g += 4.6f * leftRim
                        b += 3.0f * leftRim
                    }
                }

                // 6. Tall grazing cool-silver RIGHT parlor aisle softbox strip (natural chrome silhouette rim!)
                if (rimY > 0f && dx > 0.72f && dz > -0.28f && dz < 0.74f) {
                    val rightRim = softRectInline(dx - 0.91f, 0.11f, 0.065f) *
                        rimY *
                        softRectInline(dz - 0.22f, 0.34f, 0.16f)
                    if (rightRim > 0f) {
                        r += 4.8f * rightRim
                        g += 5.1f * rightRim
                        b += 5.8f * rightRim
                    }
                }

                // 7. Subtle warm brass/walnut parlor floor & ball-tray bounce at nadir
                if (nadirY > 0f && dz > -0.10f) {
                    val nadirBounce = nadirY * smoothstepInline(-0.10f, 0.45f, dz)
                    r += 0.52f * nadirBounce
                    g += 0.42f * nadirBounce
                    b += 0.31f * nadirBounce
                }

                // 8. Rear parlor island ambient glow + asymmetric real-parlor aisle cabinet bokeh clutter
                //    (gives gold bezels & 11 mm chrome steel balls genuine indoor hall reflection richness!)
                if (rearY > 0f && dz < -0.30f) {
                    val rearParlor = smoothstepInline(-0.30f, -0.85f, dz) * rearY
                    r += 0.28f * rearParlor
                    g += 0.30f * rearParlor
                    b += 0.38f * rearParlor
                }
                if (dy > -0.18f && dy < 0.42f && abs(dx) > 0.32f) {
                    val parlorBokeh = sin(dx * 21.0f + dy * 11.0f) * sin(dz * 15.0f - dy * 9.0f)
                    if (parlorBokeh > 0.62f) {
                        val bAmt = ((parlorBokeh - 0.62f) / 0.38f) * 1.45f
                        val warmT = 0.5f + 0.5f * cos(dx * 9.0f + dz * 5.0f)
                        r += bAmt * (0.55f + 0.65f * warmT)
                        g += bAmt * (0.48f + 0.38f * warmT)
                        b += bAmt * (1.05f - 0.55f * warmT)
                    }
                }

                halfPixels[outIdx++] = floatToHalfInline(r)
                halfPixels[outIdx++] = floatToHalfInline(g)
                halfPixels[outIdx++] = floatToHalfInline(b)
                halfPixels[outIdx++] = oneHalf
            }
        }

        val data = ByteBuffer.allocateDirect(halfPixels.size * 2).order(ByteOrder.nativeOrder())
        data.asShortBuffer().put(halfPixels)
        data.position(0)

        val tex = Texture.Builder()
            .width(width)
            .height(height)
            .levels(0xFF)
            .sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.RGBA16F)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)

        @Suppress("DEPRECATION") // Filament 1.82.0 Texture.setImage still requires Texture.PixelBufferDescriptor
        val descriptor = Texture.PixelBufferDescriptor(
            data,
            Texture.Format.RGBA,
            Texture.Type.HALF
        )
        tex.setImage(engine, 0, descriptor)
        tex.generateMipmaps(engine)
        return tex
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun softRectInline(coord: Float, halfWidth: Float, feather: Float): Float {
        val d = abs(coord)
        if (d <= halfWidth) return 1f
        val end = halfWidth + feather
        if (d >= end) return 0f
        val t = (d - halfWidth) / feather
        return 1f - t * t * (3f - 2f * t)
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun smoothstepInline(edge0: Float, edge1: Float, x: Float): Float {
        val raw = (x - edge0) / (edge1 - edge0)
        if (raw <= 0f) return 0f
        if (raw >= 1f) return 1f
        return raw * raw * (3f - 2f * raw)
    }

    /**
     * Inline IEEE 754 float32 -> float16 converter (zero boxing, handles HDR values cleanly).
     */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun floatToHalfInline(value: Float): Short {
        val bits = java.lang.Float.floatToRawIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        val exp = ((bits ushr 23) and 0xFF) - 112
        var mant = bits and 0x007FFFFF

        if (exp <= 0) {
            if (exp < -10) return sign.toShort()
            mant = (mant or 0x00800000) ushr (1 - exp)
            return (sign or (mant ushr 13)).toShort()
        }
        if (exp >= 31) {
            return (sign or if (exp == 143) 0x7C00 else 0x7BFF).toShort()
        }
        return (sign or (exp shl 10) or (mant ushr 13)).toShort()
    }
}
