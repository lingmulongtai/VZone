package com.vzone.pachinko.render

import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.filamat.MaterialBuilder
import com.google.android.filament.filamat.MaterialPackage

/**
 * Compiles and manages runtime PBR materials via filamat-android for the flagship VZone machine:
 * - Standard metallic/clearcoat PBR (chrome steel balls, polished brass pins, brushed steel rails,
 *   gold yakumono crown, faceted windmills, obsidian cabinet bezel)
 * - Textured clearcoat dark acrylic board plate
 * - Physical transparent tempered front glass with subtle Fresnel reflections
 * - HDR emissive LED strip & V-Zone / Heso ring glow feeding Filament Bloom
 */
class PbrMaterialLibrary(private val engine: Engine) {

    private val pbrMaterial: Material
    private val boardTexturedMaterial: Material
    private val glassMaterial: Material
    private val ledEmissiveMaterial: Material

    val chromeBall: MaterialInstance
    val brassPin: MaterialInstance
    val brassInochiPin: MaterialInstance
    val steelRail: MaterialInstance
    val innerRail: MaterialInstance
    val yakumonoAcrylic: MaterialInstance
    val yakumonoGold: MaterialInstance
    val windmillBlade: MaterialInstance
    val vGateBlade: MaterialInstance
    val pocketHeso: MaterialInstance
    val pocketVZone: MaterialInstance
    val pocketSide: MaterialInstance
    val pocketOut: MaterialInstance
    val cabinetBezel: MaterialInstance
    val boardPlate: MaterialInstance
    val frontGlass: MaterialInstance
    val ledStrips: MaterialInstance

    init {
        MaterialBuilder.init()
        try {
            pbrMaterial = buildStandardPbrMaterial()
            boardTexturedMaterial = buildTexturedBoardMaterial()
            glassMaterial = buildFrontGlassMaterial()
            ledEmissiveMaterial = buildLedEmissiveMaterial()
        } finally {
            MaterialBuilder.shutdown()
        }

        // 1. Mirror-polished hardened chrome steel pachinko ball (pure PBR metallic, zero fake emissive!)
        chromeBall = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.90f, 0.93f, 0.97f)
            setParameter("metallic", 1.0f)
            setParameter("roughness", 0.088f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.25f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 2. Machined brass nail (warm golden metallic sheen)
        brassPin = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.91f, 0.71f, 0.28f)
            setParameter("metallic", 0.97f)
            setParameter("roughness", 0.17f)
            setParameter("reflectance", 0.9f)
            setParameter("clearCoat", 0.20f)
            setParameter("clearCoatRoughness", 0.12f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 3. Special bright gold-brass for 命釘 (Inochi-kugi) so the start-gate nails pop visually
        brassInochiPin = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 1.0f, 0.80f, 0.34f)
            setParameter("metallic", 0.98f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.35f)
            setParameter("clearCoatRoughness", 0.08f)
            setParameter("emissiveColor", 0.14f, 0.08f, 0.01f, 0.25f)
        }

        // 4. Outer chrome-steel guide rail
        steelRail = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.80f, 0.84f, 0.90f)
            setParameter("metallic", 0.96f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.9f)
            setParameter("clearCoat", 0.30f)
            setParameter("clearCoatRoughness", 0.10f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 5. Inner gunmetal-chrome rail
        innerRail = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.58f, 0.64f, 0.74f)
            setParameter("metallic", 0.92f)
            setParameter("roughness", 0.22f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.25f)
            setParameter("clearCoatRoughness", 0.12f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 6. Central Yakumono dark smoked acrylic + ruby tint
        yakumonoAcrylic = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.18f, 0.06f, 0.12f)
            setParameter("metallic", 0.25f)
            setParameter("roughness", 0.12f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.25f, 0.03f, 0.09f, 0.25f)
        }

        // 7. Ornate V-Crown brushed champagne gold
        yakumonoGold = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.95f, 0.74f, 0.26f)
            setParameter("metallic", 0.98f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.45f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.35f, 0.22f, 0.03f, 0.25f)
        }

        // 8. Faceted sapphire-cyan acrylic windmill (風車)
        windmillBlade = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.16f, 0.78f, 0.96f)
            setParameter("metallic", 0.35f)
            setParameter("roughness", 0.10f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 1.0f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 0.04f, 0.32f, 0.55f, 0.35f)
        }

        // 9. Oscillating V-Gate jewel crimson/gold blade
        vGateBlade = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.98f, 0.24f, 0.38f)
            setParameter("metallic", 0.65f)
            setParameter("roughness", 0.14f)
            setParameter("reflectance", 0.95f)
            setParameter("clearCoat", 0.85f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.85f, 0.12f, 0.24f, 0.55f)
        }

        // 10. Pocket cups (Heso ruby, V-Zone radiant gold, Side cyan, Out dark steel)
        pocketHeso = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.88f, 0.12f, 0.28f)
            setParameter("metallic", 0.72f)
            setParameter("roughness", 0.16f)
            setParameter("reflectance", 0.9f)
            setParameter("clearCoat", 0.8f)
            setParameter("clearCoatRoughness", 0.05f)
            setParameter("emissiveColor", 0.95f, 0.14f, 0.30f, 0.55f)
        }
        pocketVZone = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 1.0f, 0.78f, 0.22f)
            setParameter("metallic", 0.95f)
            setParameter("roughness", 0.10f)
            setParameter("reflectance", 1.0f)
            setParameter("clearCoat", 0.9f)
            setParameter("clearCoatRoughness", 0.04f)
            setParameter("emissiveColor", 1.0f, 0.68f, 0.12f, 1.35f)
        }
        pocketSide = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.14f, 0.62f, 0.86f)
            setParameter("metallic", 0.75f)
            setParameter("roughness", 0.18f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.7f)
            setParameter("clearCoatRoughness", 0.06f)
            setParameter("emissiveColor", 0.08f, 0.45f, 0.75f, 0.40f)
        }
        pocketOut = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.12f, 0.14f, 0.19f)
            setParameter("metallic", 0.65f)
            setParameter("roughness", 0.38f)
            setParameter("reflectance", 0.5f)
            setParameter("clearCoat", 0.15f)
            setParameter("clearCoatRoughness", 0.25f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 11. Luxury obsidian-anodized cabinet frame bezel
        cabinetBezel = pbrMaterial.createInstance().apply {
            setParameter("baseColor", 0.055f, 0.065f, 0.095f)
            setParameter("metallic", 0.85f)
            setParameter("roughness", 0.26f)
            setParameter("reflectance", 0.85f)
            setParameter("clearCoat", 0.65f)
            setParameter("clearCoatRoughness", 0.10f)
            setParameter("emissiveColor", 0f, 0f, 0f, 0f)
        }

        // 12. Textured dark acrylic playfield backplate (deep velvet-obsidian so chrome & brass pop)
        boardPlate = boardTexturedMaterial.createInstance().apply {
            setParameter("roughness", 0.48f)
            setParameter("metallic", 0.08f)
            setParameter("clearCoat", 0.28f)
            setParameter("clearCoatRoughness", 0.18f)
        }

        // 13. Front tempered glass pane (crisp subtle specular reflection streaks, zero milky haze)
        frontGlass = glassMaterial.createInstance().apply {
            setParameter("glassTint", 0.82f, 0.92f, 1.0f)
            setParameter("baseOpacity", 0.014f)
        }

        // 14. Dynamic HDR emissive LED light bars
        ledStrips = ledEmissiveMaterial.createInstance().apply {
            setParameter("ledColorA", 0.12f, 0.74f, 1.0f)
            setParameter("ledColorB", 0.96f, 0.24f, 0.46f)
            setParameter("ledIntensity", 2.4f)
            setParameter("ledPhase", 0.0f)
        }
    }

    fun bindBoardTexture(texture: Texture) {
        val sampler = TextureSampler(
            TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE
        )
        boardPlate.setParameter("albedoMap", texture, sampler)
    }

    fun updateDynamicLights(
        timeSec: Float,
        hesoGlow: Float,
        vZoneGlow: Float,
        feverActive: Boolean,
        sakiBareFlash: Float
    ) {
        // Animate cabinet LED light bars smoothly (idle cyan/gold breathing -> crimson saki-bare -> rainbow/gold FEVER!)
        when {
            feverActive -> {
                val pulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 14f)
                ledStrips.setParameter("ledColorA", 1.0f, 0.72f + 0.25f * pulse, 0.14f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.14f, 0.62f)
                ledStrips.setParameter("ledIntensity", 5.8f + 3.2f * pulse)
                ledStrips.setParameter("ledPhase", timeSec * 5.2f)
            }
            sakiBareFlash > 0.05f -> {
                ledStrips.setParameter("ledColorA", 1.0f, 0.06f, 0.12f)
                ledStrips.setParameter("ledColorB", 1.0f, 0.42f, 0.06f)
                ledStrips.setParameter("ledIntensity", 3.5f + 6.5f * sakiBareFlash)
                ledStrips.setParameter("ledPhase", timeSec * 8.0f)
            }
            else -> {
                val breathe = 0.5f + 0.5f * kotlin.math.sin(timeSec * 1.8f)
                ledStrips.setParameter("ledColorA", 0.10f, 0.72f, 1.0f)
                ledStrips.setParameter("ledColorB", 0.95f, 0.66f, 0.18f)
                ledStrips.setParameter("ledIntensity", 2.1f + 0.9f * breathe + hesoGlow * 3.0f)
                ledStrips.setParameter("ledPhase", timeSec * 0.9f)
            }
        }

        // Dynamic V-Zone cup & Yakumono crown pulse (additive vZoneGlow even during FEVER for repeat-hit rush!)
        val feverBaseV = if (feverActive) 3.4f else 1.25f
        val vBoost = feverBaseV + vZoneGlow * 5.2f
        pocketVZone.setParameter("emissiveColor", 1.0f, 0.74f, 0.16f, vBoost)
        val crownBase = if (feverActive) 1.15f else 0.18f
        yakumonoGold.setParameter("emissiveColor", 0.98f, 0.68f, 0.12f, crownBase + vZoneGlow * 2.4f)

        // Dynamic Heso cup ruby glow
        val hBoost = 0.55f + hesoGlow * 4.2f + sakiBareFlash * 4.8f
        pocketHeso.setParameter("emissiveColor", 1.0f, 0.12f, 0.28f, hBoost)
    }

    fun destroy() {
        val instances = listOf(
            chromeBall, brassPin, brassInochiPin, steelRail, innerRail,
            yakumonoAcrylic, yakumonoGold, windmillBlade, vGateBlade,
            pocketHeso, pocketVZone, pocketSide, pocketOut,
            cabinetBezel, boardPlate, frontGlass, ledStrips
        )
        instances.forEach { engine.destroyMaterialInstance(it) }
        engine.destroyMaterial(pbrMaterial)
        engine.destroyMaterial(boardTexturedMaterial)
        engine.destroyMaterial(glassMaterial)
        engine.destroyMaterial(ledEmissiveMaterial)
    }

    private fun buildStandardPbrMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneStandardPBR")
            .shading(MaterialBuilder.Shading.LIT)
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "baseColor")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallic")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "reflectance")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoat")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoatRoughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT4, "emissiveColor")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    material.baseColor.rgb = materialParams.baseColor;
                    material.metallic = materialParams.metallic;
                    material.roughness = materialParams.roughness;
                    material.reflectance = materialParams.reflectance;
                    material.clearCoat = materialParams.clearCoat;
                    material.clearCoatRoughness = materialParams.clearCoatRoughness;
                    material.emissive = float4(
                        materialParams.emissiveColor.rgb * materialParams.emissiveColor.a,
                        0.0
                    );
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneStandardPBR")
    }

    private fun buildTexturedBoardMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneBoardPlate")
            .shading(MaterialBuilder.Shading.LIT)
            .require(VertexAttributeUv0())
            .samplerParameter(
                MaterialBuilder.SamplerType.SAMPLER_2D,
                MaterialBuilder.SamplerFormat.FLOAT,
                MaterialBuilder.ParameterPrecision.DEFAULT,
                "albedoMap"
            )
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughness")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallic")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoat")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "clearCoatRoughness")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float4 tex = texture(materialParams_albedoMap, getUV0());
                    material.baseColor.rgb = tex.rgb;
                    material.metallic = materialParams.metallic;
                    material.roughness = materialParams.roughness;
                    material.clearCoat = materialParams.clearCoat;
                    material.clearCoatRoughness = materialParams.clearCoatRoughness;
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneBoardPlate")
    }

    private fun buildFrontGlassMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneFrontGlass")
            .shading(MaterialBuilder.Shading.UNLIT)
            .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "glassTint")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "baseOpacity")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    // Subtle anti-reflective tempered glass specular streaks (valid GLSL ES 3.0 smoothstep edge ordering)
                    float d1 = abs((uv.x * 0.78 + uv.y * 0.56) - 0.96);
                    float streak1 = (1.0 - smoothstep(0.0, 0.065, d1)) * 0.036;
                    float d2 = abs((uv.x * 0.78 + uv.y * 0.56) - 0.83);
                    float streak2 = (1.0 - smoothstep(0.0, 0.018, d2)) * 0.026;
                    // Subtle beveled glass perimeter edge glint
                    float edgeX = smoothstep(0.472, 0.50, abs(uv.x - 0.5));
                    float edgeY = smoothstep(0.476, 0.50, abs(uv.y - 0.5));
                    float edgeRim = max(edgeX, edgeY) * 0.08;
                    float alpha = clamp(materialParams.baseOpacity + streak1 + streak2 + edgeRim, 0.0, 0.12);
                    material.baseColor = float4(materialParams.glassTint * alpha, alpha);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneFrontGlass")
    }

    private fun buildLedEmissiveMaterial(): Material {
        val pkg = MaterialBuilder()
            .platform(MaterialBuilder.Platform.MOBILE)
            .name("VZoneLedEmissive")
            .shading(MaterialBuilder.Shading.UNLIT)
            .require(VertexAttributeUv0())
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "ledColorA")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "ledColorB")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "ledIntensity")
            .uniformParameter(MaterialBuilder.UniformType.FLOAT, "ledPhase")
            .material(
                """
                void material(inout MaterialInputs material) {
                    prepareMaterial(material);
                    float2 uv = getUV0();
                    float wave = 0.5 + 0.5 * sin(uv.x * 18.84955 + materialParams.ledPhase);
                    float3 col = mix(materialParams.ledColorA, materialParams.ledColorB, wave);
                    float core = 0.72 + 0.28 * sin(uv.y * 3.14159);
                    material.baseColor = float4(col * core, 1.0);
                    material.emissive = float4(col * core * materialParams.ledIntensity, 0.0);
                }
                """.trimIndent()
            )
            .build()
        return createFromPackage(pkg, "VZoneLedEmissive")
    }

    private fun VertexAttributeUv0() = MaterialBuilder.VertexAttribute.UV0

    private fun createFromPackage(pkg: MaterialPackage, label: String): Material {
        check(pkg.isValid) { "Failed to compile Filament runtime material: $label" }
        val buf = pkg.buffer
        return Material.Builder()
            .payload(buf, buf.remaining())
            .build(engine)
    }
}
