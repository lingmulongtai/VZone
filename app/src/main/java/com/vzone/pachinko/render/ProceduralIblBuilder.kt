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
            // Band 0: balanced neutral-daylight Japanese game-center ambient (zero white-out!)
            0.84f, 0.83f, 0.82f,
            // Band 1: overhead fluorescent ceiling dominance (+Y) with realistic dark horizontal shadow depth
            0.42f, 0.41f, 0.40f,
            0.14f, 0.14f, 0.15f,
            0.03f, 0.02f, 0.01f,
            // Band 2: crisp metallic bevel & stacked coin edge contrast
            0.04f, 0.03f, 0.02f,
            0.08f, 0.08f, 0.07f,
            0.18f, 0.17f, 0.16f,
            0.04f, 0.04f, 0.03f,
            0.09f, 0.09f, 0.08f
        )

        val indirectLight = IndirectLight.Builder()
            .reflections(reflections)
            .irradiance(3, irradianceSh)
            .intensity(31_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .color(0.055f, 0.058f, 0.068f, 1.0f)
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

            // Photoreal high-contrast game-center HDRI:
            // Dark cabinet-interior equatorial band (carves crisp dark/silver stacked coin rims!)
            // transitioning cleanly into bright neutral overhead fluorescent ceiling across BOTH +Z and -Z!
            val upperMask = smoothstepInline(0.10f, 0.34f, dy)
            val zenithLift = max(0f, dy)
            val darkHorizonBand = softRectInline(dy + 0.04f, 0.16f, 0.12f)
            val floorBounce = 0.16f + 0.10f * max(0f, -dy)
            val ceilingAmbient = 0.68f + 0.42f * zenithLift
            val baseLum = (ceilingAmbient * upperMask + floorBounce * (1f - upperMask)) *
                (1f - 0.54f * darkHorizonBand)

            val baseR = baseLum * 0.99f
            val baseG = baseLum * 0.995f
            val baseB = baseLum * 1.005f

            // Overhead fluorescent softbox panel banks across -Z (reflected by horizontal medals!) and +Z
            val midCeilingY = if (dy > 0.24f && dy < 0.78f) softRectInline(dy - 0.48f, 0.17f, 0.10f) else 0f
            val highCeilingY = if (dy > 0.64f) smoothstepInline(0.64f, 0.88f, dy) else 0f

            for (x in 0 until width) {
                val dx = sinT * sinPhiTable[x]
                val dz = sinT * cosPhiTable[x]

                var r = baseR
                var g = baseG
                var b = baseB

                // 1. Crisp neutral-white overhead fluorescent ceiling diffusers over & behind pusher (-Z)
                //    Reflected by flat horizontal silver coin faces -> luminous 72% photographic silver!
                if (midCeilingY > 0f) {
                    val rearBank = softRectInline(dz + 0.62f, 0.26f, 0.12f) *
                        softRectInline(dx, 0.64f, 0.16f) *
                        midCeilingY
                    val frontBank = softRectInline(dz - 0.56f, 0.22f, 0.12f) *
                        softRectInline(dx, 0.60f, 0.16f) *
                        midCeilingY
                    // Dark ceiling grid baffle stripes between diffusers for authentic metallic specular depth
                    val baffle = 1f - 0.38f * softRectInline(abs(dx) - 0.30f, 0.045f, 0.025f)
                    val bankLum = (2.65f * rearBank + 2.05f * frontBank) * baffle
                    if (bankLum > 0f) {
                        r += bankLum * 1.005f
                        g += bankLum * 1.00f
                        b += bankLum * 0.99f
                    }
                }

                // 2. Twin parallel overhead fluorescent tubes spanning the ceiling zenith
                if (highCeilingY > 0f) {
                    val tubeA = softRectInline(dx + 0.28f, 0.09f, 0.04f) * highCeilingY
                    val tubeB = softRectInline(dx - 0.28f, 0.09f, 0.04f) * highCeilingY
                    val tubeLum = 3.25f * (tubeA + tubeB)
                    if (tubeLum > 0f) {
                        r += tubeLum
                        g += tubeLum * 0.996f
                        b += tubeLum * 0.990f
                    }
                }

                // 3. Dark arcade cabinet side/front structural reflection pillars (gives coins solid 3D weight!)
                val contrastRib = softRectInline(dy - 0.02f, 0.22f, 0.10f) * softRectInline(abs(dx) - 0.84f, 0.16f, 0.08f)
                if (contrastRib > 0f) {
                    val darken = 1f - 0.58f * contrastRib
                    r *= darken
                    g *= darken
                    b *= darken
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

                // 1. Primary overhead parlor ceiling fluorescent softbox panel (razor-crisp Cycles specular band!)
                if (mayHitPrimary && dz > 0.22f && dx > -0.66f && dx < 0.54f) {
                    val tiltedDy = dy - 0.54f + 0.10f * dx
                    val dzSoft = smoothstepInline(0.22f, 0.52f, dz)
                    val primaryDiffuser = softRectInline(dx + 0.06f, 0.48f, 0.09f) *
                        softRectInline(tiltedDy, 0.125f, 0.036f) *
                        dzSoft
                    val primaryHotCore = softRectInline(dx + 0.06f, 0.40f, 0.055f) *
                        softRectInline(tiltedDy, 0.062f, 0.022f) *
                        smoothstepInline(0.28f, 0.56f, dz)
                    val primaryLum = 12.6f * primaryDiffuser + 8.6f * primaryHotCore
                    if (primaryLum > 0f) {
                        r += primaryLum
                        g += primaryLum * 0.985f
                        b += primaryLum * 0.965f
                    }
                }

                // 2. Parallel upper-zenith parlor aisle LED canopy strip
                if (zenithY > 0f && dz > -0.15f) {
                    val zenithStrip = softRectInline(dx - 0.04f, 0.58f, 0.10f) *
                        zenithY *
                        smoothstepInline(-0.15f, 0.22f, dz)
                    if (zenithStrip > 0f) {
                        r += 8.8f * zenithStrip
                        g += 8.7f * zenithStrip
                        b += 9.0f * zenithStrip
                    }
                }

                // 3. Lower-front counter-angle softbox accent rib (sculpts curved bezels & brass pin domes!)
                if (mayHitMidRib && dz > 0.55f && dx > -0.10f && dx < 0.62f) {
                    val midRib = softRectInline(dx - 0.26f, 0.26f, 0.08f) *
                        softRectInline(dy - 0.22f - 0.16f * dx, 0.045f, 0.022f) *
                        smoothstepInline(0.55f, 0.85f, dz)
                    if (midRib > 0f) {
                        r += 4.6f * midRib
                        g += 4.55f * midRib
                        b += 4.85f * midRib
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

                // 8. Subtle rear parlor island ambient glow behind cabinet (-Z)
                if (rearY > 0f && dz < -0.30f) {
                    val rearParlor = smoothstepInline(-0.30f, -0.85f, dz) * rearY
                    r += 0.28f * rearParlor
                    g += 0.30f * rearParlor
                    b += 0.38f * rearParlor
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
