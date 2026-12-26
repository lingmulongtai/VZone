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
 * Generates a high-contrast HDR pachinko-parlor studio lighting environment (overhead LED
 * softboxes, warm champagne-gold cabinet rim reflections, subtle cyan/crimson parlor neon
 * streaks) and prefilters it on GPU via Filament's IBLPrefilterContext so chrome steel balls
 * and polished brass nails reflect rich, crisp photoreal highlights.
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

        val cubemapSize = 128
        val rawCube = eqToCube.run(equirect)
        val reflections = specularFilter.run(rawCube)

        // Clean up temporary equirectangular & prefilter passes immediately
        specularFilter.destroy()
        eqToCube.destroy()
        prefilterContext.destroy()
        engine.destroyTexture(equirect)

        // 3-band irradiance spherical harmonics matching a bright Japanese parlor + luxury product studio
        val irradianceSh = floatArrayOf(
            // Band 0 (brighter ambient base so glossy pearl-white GRAPHICA armor & 3D facets read clearly!)
            0.66f, 0.68f, 0.76f,
            // Band 1 (directional L1: y, z, x)
            0.34f, 0.32f, 0.30f,
            0.46f, 0.45f, 0.48f,
            0.10f, 0.08f, 0.02f,
            // Band 2 (quadrupole contrast for realistic metallic & crystal depth)
            0.06f, 0.04f, -0.02f,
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
            .color(0.014f, 0.018f, 0.032f, 1.0f)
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

                // Base ultra-dark parlor shadow band around equator so chrome spheres show bold metallic curvature!
                val darkHorizonMask = 1.0f - 0.88f * exp(-18f * dy * dy)
                var r = (0.04f + 0.06f * max(0f, dy)) * darkHorizonMask
                var g = (0.05f + 0.07f * max(0f, dy)) * darkHorizonMask
                var b = (0.09f + 0.11f * max(0f, dy)) * darkHorizonMask

                // 1. Razor-sharp narrow overhead linear studio LED tube (gives authentic crisp reflection arc on chrome balls)
                val overheadStrip = exp(-55f * (dy - 0.78f) * (dy - 0.78f)) *
                    exp(-5.0f * (dz - 0.48f) * (dz - 0.48f))
                r += 11.0f * overheadStrip
                g += 11.4f * overheadStrip
                b += 12.2f * overheadStrip

                // 2. Front-left crisp champagne-gold vertical rim bar (warm brass contrast on left hemisphere)
                val leftGold = exp(-36f * (dx + 0.74f) * (dx + 0.74f)) *
                    exp(-10f * (dz - 0.56f) * (dz - 0.56f)) *
                    exp(-3.5f * (dy - 0.12f) * (dy - 0.12f))
                r += 6.5f * leftGold
                g += 4.6f * leftGold
                b += 1.6f * leftGold

                // 3. Front-right crisp electric-cyan vertical rim bar (cool metallic separation on right hemisphere)
                val rightCyan = exp(-36f * (dx - 0.74f) * (dx - 0.74f)) *
                    exp(-10f * (dz - 0.56f) * (dz - 0.56f)) *
                    exp(-3.5f * (dy - 0.12f) * (dy - 0.12f))
                r += 1.2f * rightCyan
                g += 5.2f * rightCyan
                b += 7.8f * rightCyan

                // 4. Subtle cool-steel lower bounce (replaces pink cast so balls read as genuine chrome steel)
                val lowerBounce = exp(-28f * (dy + 0.62f) * (dy + 0.62f)) *
                    exp(-7f * (dz - 0.62f) * (dz - 0.62f))
                r += 1.2f * lowerBounce
                g += 1.5f * lowerBounce
                b += 2.4f * lowerBounce

                // 5. Pinpoint overhead specular glint for dramatic spherical depth
                val keySpot = exp(-90f * ((dx - 0.24f) * (dx - 0.24f) + (dy - 0.52f) * (dy - 0.52f) + (dz - 0.82f) * (dz - 0.82f)))
                r += 14.0f * keySpot
                g += 13.8f * keySpot
                b += 13.4f * keySpot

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
