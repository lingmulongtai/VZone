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

                // Base ultra-dark neutral studio horizon band around equator so chrome balls show bold 3D curvature
                val darkHorizonMask = 1.0f - 0.88f * exp(-18f * dy * dy)
                var r = (0.055f + 0.065f * max(0f, dy)) * darkHorizonMask
                var g = (0.053f + 0.063f * max(0f, dy)) * darkHorizonMask
                var b = (0.058f + 0.066f * max(0f, dy)) * darkHorizonMask

                // 1. Pure-white overhead parlor linear LED tube (razor-sharp white streak on chrome balls & pearl gloss)
                val overheadStrip = exp(-55f * (dy - 0.78f) * (dy - 0.78f)) *
                    exp(-5.0f * (dz - 0.48f) * (dz - 0.48f))
                r += 12.2f * overheadStrip
                g += 12.0f * overheadStrip
                b += 11.8f * overheadStrip

                // 1b. Soft broad pure-white upper studio diffuser (gives Pearl White ceramic luxury gloss)
                val ceramicSoftbox = exp(-14f * (dy - 0.52f) * (dy - 0.52f)) *
                    exp(-6.5f * (dz - 0.82f) * (dz - 0.82f)) *
                    exp(-3.0f * dx * dx)
                r += 2.6f * ceramicSoftbox
                g += 2.55f * ceramicSoftbox
                b += 2.50f * ceramicSoftbox

                // 2. Front-left warm champagne-gold vertical rim bar (rich golden highlights & warm brass contrast)
                val leftGold = exp(-36f * (dx + 0.74f) * (dx + 0.74f)) *
                    exp(-10f * (dz - 0.56f) * (dz - 0.56f)) *
                    exp(-3.5f * (dy - 0.12f) * (dy - 0.12f))
                r += 7.2f * leftGold
                g += 5.4f * leftGold
                b += 2.5f * leftGold

                // 3. Front-right crisp neutral-silver / warm-rose vertical rim bar
                //    (replaces cyan strip so 24K gold stays 100% pure molten gold with ZERO greenish tint,
                //     while chrome steel balls & violet/neon-green armor retain razor-sharp metallic separation)
                val rightRoseSilver = exp(-36f * (dx - 0.74f) * (dx - 0.74f)) *
                    exp(-10f * (dz - 0.56f) * (dz - 0.56f)) *
                    exp(-3.5f * (dy - 0.12f) * (dy - 0.12f))
                r += 6.8f * rightRoseSilver
                g += 5.9f * rightRoseSilver
                b += 6.0f * rightRoseSilver

                // 4. Clean neutral-warm studio lower bounce (lifts lower armor cheeks cleanly without green/blue cast)
                val lowerBounce = exp(-28f * (dy + 0.62f) * (dy + 0.62f)) *
                    exp(-7f * (dz - 0.62f) * (dz - 0.62f))
                r += 1.75f * lowerBounce
                g += 1.65f * lowerBounce
                b += 1.60f * lowerBounce

                // 5. Pinpoint pure-white overhead specular glint for dramatic spherical depth on steel balls & jewels
                val keySpot = exp(-90f * ((dx - 0.24f) * (dx - 0.24f) + (dy - 0.52f) * (dy - 0.52f) + (dz - 0.82f) * (dz - 0.82f)))
                r += 14.5f * keySpot
                g += 14.2f * keySpot
                b += 13.8f * keySpot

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

        tex.setImage(
            engine,
            0,
            Texture.PixelBufferDescriptor(
                data,
                Texture.Format.RGBA,
                Texture.Type.HALF
            )
        )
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
