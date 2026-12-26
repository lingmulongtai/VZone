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

        // 3-band irradiance spherical harmonics matching our cool-key + warm-gold parlor studio
        val irradianceSh = floatArrayOf(
            // Band 0 (ambient base)
            0.42f, 0.44f, 0.52f,
            // Band 1 (directional L1: y, z, x)
            0.26f, 0.24f, 0.22f,
            0.34f, 0.33f, 0.36f,
            0.06f, 0.04f, -0.04f,
            // Band 2 (quadrupole contrast for realistic metallic depth)
            0.04f, 0.02f, -0.02f,
            0.08f, 0.07f, 0.06f,
            0.10f, 0.09f, 0.08f,
            0.05f, 0.04f, 0.02f,
            0.08f, 0.06f, 0.05f
        )

        val indirectLight = IndirectLight.Builder()
            .reflections(reflections)
            .irradiance(3, irradianceSh)
            .intensity(24_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .color(0.008f, 0.011f, 0.020f, 1.0f)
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

                // Base dark parlor ambience
                var r = 0.06f + 0.08f * max(0f, dy)
                var g = 0.08f + 0.09f * max(0f, dy)
                var b = 0.14f + 0.13f * max(0f, dy)

                // 1. Overhead studio LED strip angled high (highlights curved balls & brass pins, avoids washing out flat board)
                val overheadStrip = exp(-20f * (dy - 0.84f) * (dy - 0.84f)) *
                    exp(-4.5f * (dz - 0.35f) * (dz - 0.35f))
                r += 8.5f * overheadStrip
                g += 8.8f * overheadStrip
                b += 9.5f * overheadStrip

                // 2. Front-left warm champagne-gold cabinet strip light (makes brass pins gleam!)
                val leftGold = exp(-22f * (dx + 0.72f) * (dx + 0.72f)) *
                    exp(-8f * (dz - 0.58f) * (dz - 0.58f)) *
                    exp(-2.8f * dy * dy)
                r += 7.0f * leftGold
                g += 5.0f * leftGold
                b += 2.0f * leftGold

                // 3. Front-right electric cyan accent strip (luxury contrast on opposite side of chrome spheres)
                val rightCyan = exp(-22f * (dx - 0.72f) * (dx - 0.72f)) *
                    exp(-8f * (dz - 0.58f) * (dz - 0.58f)) *
                    exp(-2.8f * dy * dy)
                r += 1.4f * rightCyan
                g += 5.4f * rightCyan
                b += 7.8f * rightCyan

                // 4. Lower-front ruby/magenta parlor neon bounce (warm-crimson lower reflection rim)
                val lowerNeon = exp(-18f * (dy + 0.58f) * (dy + 0.58f)) *
                    exp(-6f * (dz - 0.65f) * (dz - 0.65f))
                r += 3.8f * lowerNeon
                g += 0.55f * lowerNeon
                b += 1.40f * lowerNeon

                // 5. Crisp angled key specular dot (catches curved ball tops & nail domes cleanly)
                val keySpot = exp(-42f * ((dx - 0.32f) * (dx - 0.32f) + (dy - 0.58f) * (dy - 0.58f) + (dz - 0.74f) * (dz - 0.74f)))
                r += 12.0f * keySpot
                g += 11.6f * keySpot
                b += 11.0f * keySpot

                // Subtle horizon grid bands so spherical reflections show dramatic depth
                val horizonGlow = exp(-35f * abs(dy)) * max(0f, dz)
                r += 0.35f * horizonGlow
                g += 0.42f * horizonGlow
                b += 0.58f * horizonGlow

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
