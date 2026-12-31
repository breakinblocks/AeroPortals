package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.PortalPresets;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ExtraCodecs;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class PortalStyles {
    private static final FileToIdConverter FILES = FileToIdConverter.json("portal_styles");
    private static final Map<ResourceLocation, Style> STYLES = new HashMap<>();
    private static final Map<ResourceLocation, ShaderInstance> SHADERS = new HashMap<>();
    private static final Set<ResourceLocation> UNKNOWN = new HashSet<>();

    public record TunnelColours(Vector3f dark, Vector3f light, Vector3f streak, Vector3f core) {
        static final TunnelColours DEFAULT = new TunnelColours(new Vector3f(0.05f, 0.09f, 0.22f), new Vector3f(0.2f, 0.42f, 0.72f),
                new Vector3f(0.3f, 0.55f, 0.85f), new Vector3f(0.88f, 0.96f, 1f));
        static final Codec<TunnelColours> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ExtraCodecs.VECTOR3F.optionalFieldOf("dark", DEFAULT.dark).forGetter(TunnelColours::dark),
                ExtraCodecs.VECTOR3F.optionalFieldOf("light", DEFAULT.light).forGetter(TunnelColours::light),
                ExtraCodecs.VECTOR3F.optionalFieldOf("streak", DEFAULT.streak).forGetter(TunnelColours::streak),
                ExtraCodecs.VECTOR3F.optionalFieldOf("core", DEFAULT.core).forGetter(TunnelColours::core)
        ).apply(instance, TunnelColours::new));
    }

    public record Style(ResourceLocation shader, Optional<ResourceLocation> texture, boolean destinationView, Vector3f tint,
                        Vector3f glow, float glowStrength, float speed, List<Float> opening, String frame, boolean glyphs,
                        TunnelColours tunnel) {
        static final Codec<Style> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("shader").forGetter(Style::shader),
                ResourceLocation.CODEC.optionalFieldOf("texture").forGetter(Style::texture),
                Codec.BOOL.optionalFieldOf("destination_view", false).forGetter(Style::destinationView),
                ExtraCodecs.VECTOR3F.optionalFieldOf("tint", new Vector3f(1, 1, 1)).forGetter(Style::tint),
                ExtraCodecs.VECTOR3F.optionalFieldOf("glow", new Vector3f(1, 1, 1)).forGetter(Style::glow),
                Codec.floatRange(0f, 4f).optionalFieldOf("glow_strength", 1f).forGetter(Style::glowStrength),
                Codec.floatRange(0f, 10f).optionalFieldOf("speed", 1f).forGetter(Style::speed),
                Codec.floatRange(0.1f, 2f).listOf(2, 2).optionalFieldOf("opening", List.of(1f, 1f)).forGetter(Style::opening),
                Codec.STRING.optionalFieldOf("frame", "none").forGetter(Style::frame),
                Codec.BOOL.optionalFieldOf("glyphs", false).forGetter(Style::glyphs),
                TunnelColours.CODEC.optionalFieldOf("tunnel", TunnelColours.DEFAULT).forGetter(Style::tunnel)
        ).apply(instance, Style::new));

        float radiusFor(float halfWidth, float halfHeight) {
            double radius = Math.hypot(halfWidth / this.opening.get(0), halfHeight / this.opening.get(1)) * 1.15;
            return (float) Math.clamp(radius, 4.0, 96.0);
        }
    }

    private PortalStyles() {}

    static void load(RegisterShadersEvent event) {
        STYLES.clear();
        SHADERS.clear();
        UNKNOWN.clear();
        for (Map.Entry<ResourceLocation, Resource> file : FILES.listMatchingResources(Minecraft.getInstance().getResourceManager()).entrySet()) {
            ResourceLocation id = FILES.fileToId(file.getKey());
            try (BufferedReader reader = file.getValue().openAsReader()) {
                Style.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                        .resultOrPartial(error -> AeroPortals.LOGGER.error("[AeroPortals] portal style {} was skipped: {}", id, error))
                        .ifPresent(style -> STYLES.put(id, style));
            } catch (IOException | RuntimeException ex) {
                AeroPortals.LOGGER.error("[AeroPortals] portal style {} could not be read", id, ex);
            }
        }
        Set<ResourceLocation> wanted = new HashSet<>();
        STYLES.values().forEach(style -> wanted.add(style.shader()));
        for (ResourceLocation shader : wanted) {
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), shader, DefaultVertexFormat.POSITION),
                        loaded -> SHADERS.put(shader, loaded));
            } catch (IOException | RuntimeException ex) {
                AeroPortals.LOGGER.error("[AeroPortals] portal shader {} did not load, styles using it will use the default look", shader, ex);
            }
        }
    }

    static Style get(ResourceLocation id) {
        Style style = STYLES.get(id);
        if (style != null && SHADERS.containsKey(style.shader())) return style;
        if (UNKNOWN.add(id)) AeroPortals.LOGGER.warn("[AeroPortals] portal style {} is not available, using {}", id, PortalPresets.DEFAULT_STYLE);
        return STYLES.get(PortalPresets.DEFAULT_STYLE);
    }

    static ShaderInstance shader(Style style) {
        return SHADERS.get(style.shader());
    }
}
