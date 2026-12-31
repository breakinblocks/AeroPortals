package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.config.AeroPortalsClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

final class PortalDecor {
    private static final int TEETH = 30;
    private static final float GEAR_DEPTH = 0.075f;
    private static final int GLYPHS = 72;
    private static VertexBuffer buffer;

    private PortalDecor() {}

    private static void draw(MeshData mesh, Matrix4f place, Matrix4f projection, ShaderInstance shader) {
        if (mesh == null || shader == null) return;
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        buffer.bind();
        buffer.upload(mesh);
        buffer.drawWithShader(place, projection, shader);
        VertexBuffer.unbind();
    }

    static void gear(Matrix4f place, Matrix4f projection, float time) {
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int steps = TEETH * 4;
        float turn = time * 0.06f;
        for (int i = 0; i < steps; i++) {
            float a = Mth.TWO_PI * i / steps + turn;
            float b = Mth.TWO_PI * (i + 1) / steps + turn;
            boolean tooth = i % 4 < 2;
            float outer = tooth ? 1.075f : 1.0f;
            float light = 0.5f + 0.5f * (Mth.cos((a + b) / 2) * -0.5f + Mth.sin((a + b) / 2) * 0.85f);
            face(out, a, b, 0.86f, 0.885f, light * 0.45f);
            face(out, a, b, 0.885f, 0.985f, light);
            face(out, a, b, 0.985f, outer, light * 0.82f);
            wall(out, a, b, 0.86f, (1 - light) * 0.8f);
            wall(out, a, b, outer, light * 0.75f);
            if (i % 4 == 0 || i % 4 == 2) {
                float x = Mth.cos(a), y = Mth.sin(a);
                out.addVertex(x, y, -GEAR_DEPTH).setColor(colour(light * 0.5f));
                out.addVertex(x, y, GEAR_DEPTH).setColor(colour(light * 0.5f));
                out.addVertex(x * 1.075f, y * 1.075f, GEAR_DEPTH).setColor(colour(light * 0.6f));
                out.addVertex(x * 1.075f, y * 1.075f, -GEAR_DEPTH).setColor(colour(light * 0.6f));
            }
        }
        for (int i = 0; i < 18; i++) rivet(out, Mth.TWO_PI * i / 18 + turn, 0.935f, 0.018f);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        draw(out.build(), place, projection, GameRenderer.getPositionColorShader());
    }

    private static int colour(float light) {
        float amount = Mth.clamp(light, 0f, 1f);
        int r = (int) (255 * Mth.lerp(amount, 0.24f, 0.88f));
        int g = (int) (255 * Mth.lerp(amount, 0.14f, 0.58f));
        int b = (int) (255 * Mth.lerp(amount, 0.08f, 0.30f));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static void face(BufferBuilder out, float a, float b, float inner, float outer, float light) {
        int colour = colour(light);
        for (float z : new float[]{-GEAR_DEPTH, GEAR_DEPTH}) {
            out.addVertex(Mth.cos(a) * inner, Mth.sin(a) * inner, z).setColor(colour);
            out.addVertex(Mth.cos(a) * outer, Mth.sin(a) * outer, z).setColor(colour);
            out.addVertex(Mth.cos(b) * outer, Mth.sin(b) * outer, z).setColor(colour);
            out.addVertex(Mth.cos(b) * inner, Mth.sin(b) * inner, z).setColor(colour);
        }
    }

    private static void wall(BufferBuilder out, float a, float b, float radius, float light) {
        int colour = colour(light);
        out.addVertex(Mth.cos(a) * radius, Mth.sin(a) * radius, -GEAR_DEPTH).setColor(colour);
        out.addVertex(Mth.cos(a) * radius, Mth.sin(a) * radius, GEAR_DEPTH).setColor(colour);
        out.addVertex(Mth.cos(b) * radius, Mth.sin(b) * radius, GEAR_DEPTH).setColor(colour);
        out.addVertex(Mth.cos(b) * radius, Mth.sin(b) * radius, -GEAR_DEPTH).setColor(colour);
    }

    private static void rivet(BufferBuilder out, float angle, float radius, float size) {
        float x = Mth.cos(angle) * radius, y = Mth.sin(angle) * radius;
        for (float z : new float[]{-GEAR_DEPTH - 0.01f, GEAR_DEPTH + 0.01f}) {
            out.addVertex(x - size, y - size, z).setColor(0xFFB98A4C);
            out.addVertex(x + size, y - size, z).setColor(0xFFB98A4C);
            out.addVertex(x + size, y + size, z).setColor(0xFFFAD185);
            out.addVertex(x - size, y + size, z).setColor(0xFFFAD185);
        }
    }

    private static float hash(float n) {
        return Mth.frac(Mth.sin((n * 127.1f) % Mth.TWO_PI) * 43758.547f);
    }

    private static float riftCentre(float y) {
        return 0.055f * Mth.sin(y * 2.3f + 0.6f);
    }

    private static float riftWidth(float y) {
        return Math.max(1 - (float) Math.pow(Math.abs(y) / 1.28f, 1.7), 0) * 0.42f;
    }

    static void glyphs(Matrix4f place, Matrix4f projection, float time) {
        int count = (int) (GLYPHS * AeroPortalsClientConfig.PARTICLES.get());
        if (count == 0) return;
        if (!(Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas)) return;
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < count; i++) {
            float life = time * (0.085f + 0.06f * hash(i + 3)) + hash(i + 0.5f);
            float turn = Mth.floor(life);
            float l = life - turn;
            float y0 = ((i + hash(i * 1.37f + turn * 2.11f)) / count * 2 - 1) * 1.14f;
            float side = i % 2 == 0 ? -1 : 1;
            float reach = 0.22f + 0.72f * hash(i * 2.7f + turn * 1.3f + 9);
            float x = riftCentre(y0) + side * (riftWidth(y0) - 0.04f + reach * (1 - (1 - l) * (1 - l)));
            float y = y0 + 0.10f * l - 0.34f * l * l + 0.03f * Mth.sin(l * 9 + i);
            float size = (0.95f + 0.85f * hash(i * 7.7f)) * 0.031f;
            float alpha = Mth.clamp(l / 0.1f, 0, 1) * Mth.clamp((1 - l) / 0.45f, 0, 1);
            float shade = hash(i * 5.1f) * 0.8f;
            char letter = (char) ('a' + (int) (hash(i * 3.3f + turn) * 25.99f));
            TextureAtlasSprite sprite = atlas.getSprite(ResourceLocation.withDefaultNamespace("sga_" + letter));
            glyph(out, sprite, x + 0.012f, y - 0.012f, size, 0.02f, 0.16f, 0.03f, 0.32f, alpha * 0.75f);
            glyph(out, sprite, x, y, size, 0.03f, Mth.lerp(shade, 0.94f, 0.70f), Mth.lerp(shade, 0.84f, 0.36f), 1f, alpha);
        }
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        draw(out.build(), place, projection, GameRenderer.getPositionTexColorShader());
    }

    private static void glyph(BufferBuilder out, TextureAtlasSprite sprite, float x, float y, float size, float z,
                              float r, float g, float b, float a) {
        out.addVertex(x - size, y - size, z).setUv(sprite.getU0(), sprite.getV1()).setColor(r, g, b, a);
        out.addVertex(x + size, y - size, z).setUv(sprite.getU1(), sprite.getV1()).setColor(r, g, b, a);
        out.addVertex(x + size, y + size, z).setUv(sprite.getU1(), sprite.getV0()).setColor(r, g, b, a);
        out.addVertex(x - size, y + size, z).setUv(sprite.getU0(), sprite.getV0()).setColor(r, g, b, a);
    }
}
