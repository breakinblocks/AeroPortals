package com.breakinblocks.aeroportals.prototype;

import com.breakinblocks.aeroportals.AeroPortals;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(modid = AeroPortals.MOD_ID, value = Dist.CLIENT)
public final class PrototypeClient {
    private static final float MARGIN = 1.35f;
    private static final int FRAME_MS = 100;
    private static final long TUNNEL_IN = 350;
    private static final long TUNNEL_OUT = 700;
    private static final long TUNNEL_MARGIN = 300;

    @Nullable private static ShaderInstance viewShader;
    @Nullable private static ShaderInstance portalShader;
    @Nullable private static ShaderInstance tunnelShader;
    @Nullable private static VertexBuffer quad;
    @Nullable private static RenderTarget viewTarget;
    @Nullable private static RenderTarget worldCopy;

    private static final List<Portal> PORTALS = new ArrayList<>();
    private static long tunnelStart = -1;
    private static long tunnelHold;
    private static long tunnelEnd = -1;
    private static long tunnelWaited;
    private static boolean tunnelArrived;

    @Nullable private static String recordName;
    private static long recordStart;
    private static long recordLength;
    private static long recordNext;
    private static int recordFrames;

    private PrototypeClient() {}

    private static final class Portal {
        final PrototypePayloads.OpenPortal data;
        final long opened = Util.getMillis();
        byte[][] parts;
        int received;
        @Nullable ViewMesh mesh;
        boolean closed;

        Portal(PrototypePayloads.OpenPortal data) {
            this.data = data;
        }

        float open() {
            float age = (Util.getMillis() - opened) / 50f;
            return Math.clamp(Math.min(age / 30f, (data.life() - age) / 16f), 0f, 1f);
        }

        void close() {
            closed = true;
            if (mesh != null) mesh.close();
            mesh = null;
        }
    }

    static void open(PrototypePayloads.OpenPortal payload) {
        PORTALS.add(new Portal(payload));
    }

    static void viewPart(PrototypePayloads.ViewPart payload) {
        for (Portal portal : PORTALS) {
            if (portal.data.id() != payload.id()) continue;
            if (portal.parts == null) portal.parts = new byte[payload.parts()][];
            portal.parts[payload.part()] = payload.data();
            if (++portal.received < payload.parts()) return;
            int size = 0;
            for (byte[] part : portal.parts) size += part.length;
            byte[] whole = new byte[size];
            int at = 0;
            for (byte[] part : portal.parts) {
                System.arraycopy(part, 0, whole, at, part.length);
                at += part.length;
            }
            Minecraft mc = Minecraft.getInstance();
            var biomes = ViewSnapshot.biomes(mc.level.registryAccess());
            var lights = mc.level.getLightEngine();
            CompletableFuture.supplyAsync(() -> ViewMesh.build(ViewSnapshot.read(whole, biomes), lights), Util.backgroundExecutor())
                    .whenCompleteAsync((mesh, error) -> {
                        if (error != null) {
                            AeroPortals.LOGGER.error("[AeroPortals/prototype] destination view failed", error);
                            return;
                        }
                        mesh.upload();
                        if (portal.closed) mesh.close();
                        else portal.mesh = mesh;
                    }, mc);
            return;
        }
    }

    static void action(PrototypePayloads.ClientAction payload) {
        switch (payload.action()) {
            case "clear" -> {
                PORTALS.forEach(Portal::close);
                PORTALS.clear();
            }
            case "tunnel" -> {
                tunnelStart = Util.getMillis();
                tunnelHold = payload.ticks() * 50L;
                tunnelEnd = -1;
                tunnelArrived = false;
            }
            case "arrived" -> tunnelArrived = true;
            case "record" -> {
                recordName = payload.text();
                recordStart = Util.getMillis();
                recordLength = payload.ticks() * 50L;
                recordNext = 0;
                recordFrames = 0;
            }
            default -> AeroPortals.LOGGER.warn("[AeroPortals/prototype] unknown action {}", payload.action());
        }
    }

    @SubscribeEvent
    public static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        PORTALS.removeIf(portal -> {
            boolean done = Util.getMillis() - portal.opened > portal.data.life() * 50L;
            if (done) portal.close();
            return done;
        });
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || portalShader == null || viewShader == null) return;
        Vec3 eye = event.getCamera().getPosition();
        List<Portal> here = new ArrayList<>(PORTALS.stream()
                .filter(portal -> portal.data.dimension() == mc.level.dimension() && portal.data.centre().distanceTo(eye) < 192).toList());
        here.sort((a, b) -> Double.compare(b.data.centre().distanceTo(eye), a.data.centre().distanceTo(eye)));
        for (Portal portal : here) draw(portal, eye, event.getModelViewMatrix(), event.getProjectionMatrix());
    }

    private static void draw(Portal portal, Vec3 eye, Matrix4f modelView, Matrix4f projection) {
        if (portal.data.centre().subtract(eye).dot(portal.data.facing()) <= 0) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        viewTarget = sized(viewTarget, main, true);
        worldCopy = sized(worldCopy, main, false);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, worldCopy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

        ViewMesh mesh = portal.mesh;
        Vec3 centre = portal.data.centre();
        Vec3 facing = portal.data.facing();
        float[] fog = {0.6f, 0.7f, 0.8f};
        float[] sky = {0.6f, 0.7f, 0.8f};
        if (mesh != null) {
            float day = mesh.view.skyBrightness > 0 ? mesh.view.skyBrightness : 1f;
            fog = colour(mesh.view.fogColour, day);
            sky = mesh.view.skyBrightness > 0 ? colour(mesh.view.skyColour, day) : fog;
            viewTarget.setClearColor(0, 0, 0, 0);
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            viewTarget.clear(Minecraft.ON_OSX);
            viewTarget.bindWrite(true);
            Vec3 there = eye.add(portal.data.viewShift());
            Vec3 local = there.subtract(Vec3.atLowerCornerOf(mesh.origin));
            Vec3 plane = centre.add(portal.data.viewShift()).subtract(Vec3.atLowerCornerOf(mesh.origin));
            double side = Math.signum(centre.subtract(eye).dot(facing));
            Matrix4f matrix = new Matrix4f(modelView).translate((float) -local.x, (float) -local.y, (float) -local.z);
            viewShader.setSampler("Atlas", Minecraft.getInstance().getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS).getId());
            viewShader.safeGetUniform("Eye").set((float) plane.x, (float) plane.y, (float) plane.z);
            viewShader.safeGetUniform("ClipPoint").set((float) plane.x, (float) plane.y, (float) plane.z);
            viewShader.safeGetUniform("ClipNormal").set((float) (facing.x * side), (float) (facing.y * side), (float) (facing.z * side));
            viewShader.safeGetUniform("FogTint").set(fog[0], fog[1], fog[2]);
            viewShader.safeGetUniform("Lighting").set(mesh.view.skyBrightness, mesh.view.ambient);
            viewShader.safeGetUniform("FogRange").set(38f, 72f);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            if (mesh.solid != null) {
                viewShader.safeGetUniform("Cutoff").set(0.3f);
                mesh.solid.bind();
                mesh.solid.drawWithShader(matrix, projection, viewShader);
            }
            if (mesh.translucent != null) {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                viewShader.safeGetUniform("Cutoff").set(0.02f);
                mesh.translucent.bind();
                mesh.translucent.drawWithShader(matrix, projection, viewShader);
            }
            VertexBuffer.unbind();
        }

        main.bindWrite(true);
        float radius = portal.data.height() / 2f;
        Matrix4f place = new Matrix4f(modelView)
                .translate((float) (centre.x - eye.x), (float) (centre.y - eye.y), (float) (centre.z - eye.z))
                .rotateY((float) Math.atan2(-facing.x, -facing.z))
                .scale(radius * 0.95f * MARGIN, radius * MARGIN, 1f);
        Matrix4f inverse = new Matrix4f(projection).mul(modelView).invert();
        float middle = up(inverse, 0, 0);
        portalShader.setSampler("World", worldCopy.getColorTextureId());
        portalShader.setSampler("View", viewTarget.getColorTextureId());
        portalShader.safeGetUniform("Time").set(seconds());
        portalShader.safeGetUniform("Open").set(portal.open());
        portalShader.safeGetUniform("HasView").set(mesh != null ? 1f : 0f);
        portalShader.safeGetUniform("Margin").set(MARGIN);
        portalShader.safeGetUniform("FogTint").set(fog[0], fog[1], fog[2]);
        portalShader.safeGetUniform("SkyTint").set(sky[0], sky[1], sky[2]);
        portalShader.safeGetUniform("Slope").set(up(inverse, 1, 0) - middle, up(inverse, 0, 1) - middle, middle, 1f);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        VertexBuffer square = quad();
        square.bind();
        square.drawWithShader(place, projection, portalShader);
        VertexBuffer.unbind();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static float up(Matrix4f inverse, float x, float y) {
        Vector3f near = inverse.transformProject(x, y, -1f, new Vector3f());
        return inverse.transformProject(x, y, 0.9f, new Vector3f()).sub(near).normalize().y;
    }

    private static float[] colour(int rgb, float brightness) {
        return new float[]{(rgb >> 16 & 255) / 255f * brightness, (rgb >> 8 & 255) / 255f * brightness, (rgb & 255) / 255f * brightness};
    }

    private static float seconds() {
        return Util.getMillis() % 3_600_000L / 1000f;
    }

    private static RenderTarget sized(@Nullable RenderTarget target, RenderTarget main, boolean depth) {
        if (target == null) return new TextureTarget(main.width, main.height, depth, Minecraft.ON_OSX);
        if (target.width != main.width || target.height != main.height) target.resize(main.width, main.height, Minecraft.ON_OSX);
        return target;
    }

    private static VertexBuffer quad() {
        if (quad == null) {
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            builder.addVertex(-1, -1, 0);
            builder.addVertex(1, -1, 0);
            builder.addVertex(1, 1, 0);
            builder.addVertex(-1, 1, 0);
            quad = new VertexBuffer(VertexBuffer.Usage.STATIC);
            quad.bind();
            quad.upload(builder.buildOrThrow());
        }
        return quad;
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        tunnel();
        record();
    }

    private static void tunnel() {
        if (tunnelStart < 0 || tunnelShader == null) return;
        long now = Util.getMillis();
        long age = now - tunnelStart;
        boolean waiting = age < 15_000 && (!tunnelArrived || Minecraft.getInstance().screen instanceof ReceivingLevelScreen
                || Minecraft.getInstance().player instanceof PlayerFreezeExtension rider && rider.sable$getFrozenToSubLevel() != null);
        if (waiting) tunnelWaited = now;
        if (tunnelEnd < 0 && age > tunnelHold - TUNNEL_OUT && now - tunnelWaited > TUNNEL_MARGIN) tunnelEnd = now;
        float amount = Math.min(1f, age / (float) TUNNEL_IN);
        if (tunnelEnd >= 0) amount = Math.min(amount, 1f - (now - tunnelEnd) / (float) TUNNEL_OUT);
        if (amount <= 0 && tunnelEnd >= 0) {
            tunnelStart = -1;
            return;
        }
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        tunnelShader.safeGetUniform("Time").set(seconds());
        tunnelShader.safeGetUniform("Open").set(amount);
        tunnelShader.safeGetUniform("Margin").set(1f);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        VertexBuffer square = quad();
        square.bind();
        square.drawWithShader(new Matrix4f(), new Matrix4f(), tunnelShader);
        VertexBuffer.unbind();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
    }

    private static void record() {
        if (recordName == null) return;
        long age = Util.getMillis() - recordStart;
        if (age > recordLength) {
            AeroPortals.LOGGER.info("[AeroPortals/prototype] recorded {} frames of {}", recordFrames, recordName);
            recordName = null;
            return;
        }
        if (age < recordNext) return;
        recordNext = age - age % FRAME_MS + FRAME_MS;
        recordFrames++;
        NativeImage full = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots/warpproto").resolve(recordName)
                .resolve(String.format("%06d.png", age));
        Util.ioPool().execute(() -> {
            try (full) {
                Files.createDirectories(file.getParent());
                full.writeToFile(file);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
    }

    @EventBusSubscriber(modid = AeroPortals.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            var resources = event.getResourceProvider();
            event.registerShader(new ShaderInstance(resources, AeroPortals.id("proto_view"), DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP),
                    shader -> viewShader = shader);
            event.registerShader(new ShaderInstance(resources, AeroPortals.id("proto_portal"), DefaultVertexFormat.POSITION),
                    shader -> portalShader = shader);
            event.registerShader(new ShaderInstance(resources, AeroPortals.id("proto_tunnel"), DefaultVertexFormat.POSITION),
                    shader -> tunnelShader = shader);
        }
    }
}
