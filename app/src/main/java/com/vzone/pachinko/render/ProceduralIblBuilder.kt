package com.vzone.pachinko.render

import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.utils.IBLPrefilterContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Generates a neutral-luxury HDR pachinko-parlor studio lighting environment:
 * - Pure-white overhead parlor linear LED tube + front studio ceramic sheen fill
 * - Warm champagne-gold front-left rim bar
 * - Crisp neutral-silver / subtle warm-rose front-right rim bar (eliminates greenish tint on 24K gold!)
 * - Bold dark equatorial studio band so 11 mm mirror-chrome steel balls show unmistakable 3D curvature
 * - Neutral-warm lower studio bounce and pinpoint overhead diamond specular glint
 */
object ProceduralIblBuilder {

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
        val eqWidth = 256
        val eqHeight = 128
        val equirect = createHdrEquirectangularTexture(engine, eqWidth, eqHeight)

        // Prefilter into specular cubemap via Filament GPU pipeline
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

        // 3-band irradiance spherical harmonics balanced for neutral-warm luxury studio light:
        // keeps 24K gold pure warm molten gold, pearl white ceramic-bright, and Eva violet/green saturated.
        val irradianceSh = floatArrayOf(
            // Band 0 (clean neutral-warm studio ambient base; no blue/green excess!)
            0.74f, 0.72f, 0.71f,
            // Band 1 (directional L1: y, z, x)
            0.35f, 0.34f, 0.32f,
            0.48f, 0.47f, 0.46f,
            0.09f, 0.06f, 0.02f,
            // Band 2 (quadrupole contrast for realistic metallic, pearl & crystal depth)
            0.06f, 0.04f, 0.01f,
            0.10f, 0.09f, 0.08f,
            0.12f, 0.11f, 0.10f,
            0.06f, 0.05f, 0.03f,
            0.10f, 0.08f, 0.06f
        )

        val indirectLight = IndirectLight.Builder()
            .reflections(reflections)
            .irradiance(3, irradianceSh)
            .intensity(32_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .color(0.016f, 0.016f, 0.024f, 1.0f)
            .build(engine)

        return EnvironmentHandle(
            indirectLight = indirectLight,
            skybox = skybox,
            reflectionsTexture = reflections,
            skyboxTexture = rawCube
        )
    }

    private fun createHdrEquirectangularTexture(engine: Engine, width: Int, height: Int): Texture {
        val data = ByteBuffer.allocateDirect(width * height * 4 * 2).order(ByteOrder.nativeOrder())

        for (y in 0 until height) {
            val v = (y + 0.5f) / height.toFloat()
            val theta = v * PI.toFloat() // 0 = zenith (+Y), PI = nadir (-Y)
            val sinT = sin(theta)
            val cosT = cos(theta)

            for (x in 0 until width) {
                val u = (x + 0.5f) / width.toFloat()
                val phi = (u * 2f - 1f) * PI.toFloat()
                val dx = sinT * sin(phi)
                val dy = cosT
                val dz = sinT * cos(phi) // +Z is toward viewer in front of pachinko glass

                // True photoreal chrome-ball & electroplated 24K gold studio environment (ZERO dark-box reflection!):
                // Crisp horizon transition (dy in [-0.16, +0.08]) produces razor-sharp metallic studio reflection bands
                // across gold bezels, candy-anodized lower decks, and 11mm mirror-chrome steel balls!
                val horizonT = ((dy + 0.16f) / 0.24f).coerceIn(0f, 1f)
                val skySmooth = horizonT * horizonT * (3f - 2f * horizonT)
                val baseLum = 0.055f + 0.68f * skySmooth + 0.28f * max(0f, dy)
                // Polished front-center specular gradient so +Z normals gleam like mirror chrome & electroplated gold
                val frontSheen = exp(-2.8f * ((dx + 0.06f) * (dx + 0.06f) + (dy - 0.16f) * (dy - 0.16f) + (dz - 0.98f) * (dz - 0.98f)))
                var r = baseLum * 0.99f + 0.72f * frontSheen
                var g = baseLum * 0.99f + 0.73f * frontSheen
                var b = baseLum * 1.04f + 0.77f * frontSheen

                // 1. Razor-sharp primary parlor overhead fluorescent light bar (crisp architectural band across gold & chrome!)
                val stripCoord = (dy - 0.52f) + 0.20f * dx
                val overheadStrip = exp(-96f * stripCoord * stripCoord) *
                    exp(-2.4f * (dz - 0.76f) * (dz - 0.76f)) *
                    exp(-1.5f * (dx + 0.10f) * (dx + 0.10f))
                r += 10.5f * overheadStrip
                g += 10.3f * overheadStrip
                b += 10.2f * overheadStrip

                // 1b. Secondary lower counter-angle architectural studio strip (eliminates flat waxy gold on curved bezels!)
                val strip2Coord = (dy - 0.16f) - 0.26f * dx
                val studioRib = exp(-125f * strip2Coord * strip2Coord) *
                    exp(-3.2f * (dz - 0.88f) * (dz - 0.88f)) *
                    exp(-1.4f * (dx - 0.18f) * (dx - 0.18f))
                r += 5.4f * studioRib
                g += 5.3f * studioRib
                b += 5.6f * studioRib

                // 2. Crisp asymmetric pinpoint diamond catchlight (upper-right specular glint on every 11mm ball & pin head!)
                val keySpot = exp(-175f * ((dx - 0.24f) * (dx - 0.24f) + (dy - 0.36f) * (dy - 0.36f) + (dz - 0.90f) * (dz - 0.90f)))
                r += 15.5f * keySpot
                g += 15.2f * keySpot
                b += 14.8f * keySpot

                // 3. Strictly grazing warm champagne-gold left rim (illuminates cabinet bevels without boxing spheres!)
                val leftGold = exp(-24f * (dx + 0.90f) * (dx + 0.90f)) *
                    exp(-6f * (dz - 0.16f) * (dz - 0.16f)) *
                    exp(-2.2f * (dy - 0.04f) * (dy - 0.04f))
                r += 3.6f * leftGold
                g += 2.7f * leftGold
                b += 1.3f * leftGold

                // 4. Strictly grazing cool-silver right rim (keeps 24K gold pure & edges sculptural!)
                val rightSilver = exp(-24f * (dx - 0.90f) * (dx - 0.90f)) *
                    exp(-6f * (dz - 0.16f) * (dz - 0.16f)) *
                    exp(-2.2f * (dy - 0.04f) * (dy - 0.04f))
                r += 3.2f * rightSilver
                g += 3.1f * rightSilver
                b += 3.3f * rightSilver

                // 5. Subtle warm brass parlor floor bounce at nadir (grounds bottom edge of chrome balls)
                val nadirBounce = exp(-18f * (dy + 0.84f) * (dy + 0.84f)) *
                    exp(-3.5f * (dz - 0.30f) * (dz - 0.30f))
                r += 0.58f * nadirBounce
                g += 0.46f * nadirBounce
                b += 0.32f * nadirBounce

                data.putShort(floatToHalf(r))
                data.putShort(floatToHalf(g))
                data.putShort(floatToHalf(b))
                data.putShort(floatToHalf(1.0f))
            }
        }
        data.flip()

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

    /**
     * IEEE 754 float32 -> float16 converter (avoids API-level quirks & handles HDR values cleanly).
     */
    private fun floatToHalf(value: Float): Short {
        val bits = java.lang.Float.floatToIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        var exp = ((bits ushr 23) and 0xFF) - 112
        var mant = bits and 0x007FFFFF

        if (exp <= 0) {
            if (exp < -10) return sign.toShort()
            mant = (mant or 0x00800000) ushr (1 - exp)
            return (sign or (mant ushr 13)).toShort()
        } else if (exp == 143) {
            return (sign or 0x7C00).toShort()
        } else if (exp > 30) {
            return (sign or 0x7BFF).toShort()
        }
        return (sign or (exp shl 10) or (mant ushr 13)).toShort()
    }
}
