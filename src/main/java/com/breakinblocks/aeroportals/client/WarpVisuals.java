package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.client.PortalStyles.Style;
import com.breakinblocks.aeroportals.config.AeroPortalsClientConfig;
import com.breakinblocks.aeroportals.config.AeroPortalsClientConfig.ViewQuality;
import com.breakinblocks.aeroportals.net.EffectPayloads;
import com.breakinblocks.aeroportals.net.EffectPayloads.Stage;
import com.breakinblocks.aeroportals.net.EffectPayloads.TunnelAction;
import com.breakinblocks.aeroportals.warp.ViewSnapshot;
import com.breakinblocks.aeroportals.warp.WarpSounds.Cue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(modid = AeroPortals.MOD_ID, value = Dist.CLIENT)
public final class WarpVisuals {
    private static final float MARGIN = 2.0f;
    private static final double DRAW_DISTANCE = 256.0;
    private static final long OPEN_MS = 1500;
    private static final long CLOSE_MS = 800;
    private static final long SETTLE_MS = 1200;
    private static final long SWEEP_MS = 3500;
    private static final long WAVE_MS = 1600;
    private static final long VIEW_FADE_MS = 500;
    private static final long FORGET_MS = 30_000;
    private static final long TUNNEL_IN = 350;
    private static final long TUNNEL_OUT = 700;
    private static final long TUNNEL_MARGIN = 300;
    private static final long TUNNEL_HOLD = 1800;
    private static final long TUNNEL_LIMIT = 15_000;
    private static final long SHAKE_MS = 900;

    private static ShaderInstance viewShader;
    private static ShaderInstance tunnelShader;
    private static ShaderInstance waveShader;
    private static VertexBuffer quad;
    private static RenderTarget viewTarget;
    private static RenderTarget worldCopy;

    private static final List<Portal> PORTALS = new ArrayList<>();
    private static Style tunnelStyle;
    private static long tunnelStart = -1;
    private static long tunnelEnd = -1;
    private static long tunnelWaited;
    private static boolean tunnelArrived;
    private static Cue tunnelCue;
    private static WarpSoundPlayer.CueSound tunnelSound;
    private static long shakeStart = -SHAKE_MS;

    private WarpVisuals() {}

    private static final class Portal {
        final EffectPayloads.OpenPortal data;
        final Style style;
        final float radius;
        final long opened = Util.getMillis();
        Vec3 centre;
        Vec3 facing;
        Vec3 shift;
        Vector3d localFacing;
        Stage stage;
        long stageAt;
        byte[] bytes;
        int received;
        ViewMesh mesh;
        long meshAt;
        boolean gone;
        boolean heardOpen;
        boolean heardClose;
        boolean heardArrival;
        WarpSoundPlayer.CueSound hum;

        Portal(EffectPayloads.OpenPortal data, PortalStyles.Style style) {
            this.data = data;
            this.style = style;
            radius = style.radiusFor(data.halfWidth(), data.halfHeight());
            centre = data.centre();
            facing = data.facing();
            shift = data.shift();
        }

        float open(long now) {
            float in = (now - opened) / (float) Math.min(OPEN_MS, Math.max(50L, data.ticks() * 25L));
            if (stage == null) return Math.clamp(in, 0f, 1f);
            long since = now - stageAt - (stage == Stage.ARRIVE ? SETTLE_MS + SWEEP_MS : 0);
            return Math.clamp(Math.min(in, 1f - since / (float) CLOSE_MS), 0f, 1f);
        }

        boolean closing(long now) {
            return stage != null && now - stageAt >= (stage == Stage.ARRIVE ? SETTLE_MS + SWEEP_MS : 0);
        }

        void tickSounds(long now) {
            var sounds = data.sounds();
            if (!heardOpen && stage == null) sounds.open().ifPresent(cue -> WarpSoundPlayer.once(cue, position(now)));
            heardOpen = true;
            if (stage == Stage.ARRIVE && !heardArrival) {
                heardArrival = true;
                sounds.arrive().ifPresent(cue -> WarpSoundPlayer.once(cue, centre));
            }
            if (closing(now)) {
                if (!heardClose) sounds.close().ifPresent(cue -> WarpSoundPlayer.once(cue, position(now)));
                heardClose = true;
            } else if (sounds.loop().isPresent() && !WarpSoundPlayer.isPlaying(hum)) {
                hum = WarpSoundPlayer.loop(sounds.loop().get(), () -> position(Util.getMillis()), () -> 0f,
                        () -> !gone && !closing(Util.getMillis()));
            }
        }

        boolean done(long now) {
            if (stage == null) return now - opened > data.ticks() * 50L + FORGET_MS;
            return now - stageAt > (stage == Stage.ARRIVE ? SETTLE_MS + SWEEP_MS : 0) + Math.max(CLOSE_MS, WAVE_MS);
        }

        Vec3 position(long now) {
            if (data.exit()) {
                if (stage != Stage.ARRIVE) return centre;
                float swept = Math.clamp((now - stageAt - SETTLE_MS) / (float) SWEEP_MS, 0f, 1f);
                return centre.subtract(facing.scale(data.travel() * swept));
            }
            if (stage != null) return centre;
            long still = Math.min(OPEN_MS, data.ticks() * 25L);
            float left = 1f - Math.clamp((now - opened - still) / (float) Math.max(1, data.ticks() * 50L - still), 0f, 1f);
            return centre.add(facing.scale(data.travel() * left));
        }

        void follow(float partialTick) {
            if (data.exit() || stage != null) return;
            var container = SubLevelContainer.getContainer(Minecraft.getInstance().level);
            if (container == null || !(container.getSubLevel(data.ship()) instanceof ClientSubLevel ship)) return;
            var pose = ship.renderPose(partialTick);
            if (localFacing == null) {
                localFacing = new Quaterniond(pose.orientation()).conjugate().transform(new Vector3d(facing.x, facing.y, facing.z));
            }
            Vec3 moved = new Vec3(pose.position().x(), pose.position().y(), pose.position().z()).subtract(data.anchor());
            centre = data.centre().add(moved);
            shift = data.shift().subtract(moved);
            Vector3d ahead = new Quaterniond(pose.orientation()).transform(new Vector3d(localFacing));
            double length = Math.hypot(ahead.x, ahead.z);
            if (length > 0.1) facing = new Vec3(ahead.x / length, 0, ahead.z / length);
        }

        void close() {
            gone = true;
            if (mesh != null) mesh.close();
            mesh = null;
            bytes = null;
        }
    }

    public static void open(EffectPayloads.OpenPortal payload) {
        var style = PortalStyles.get(payload.style());
        if (style == null) return;
        Portal portal = new Portal(payload, style);
        PORTALS.add(portal);
        if (portal.style.destinationView() && AeroPortalsClientConfig.DESTINATION_VIEW.get() != ViewQuality.OFF) {
            PacketDistributor.sendToServer(new EffectPayloads.RequestView(payload.id()));
        }
    }

    public static void stage(EffectPayloads.PortalStage payload) {
        for (Portal portal : PORTALS) {
            if (portal.data.id() != payload.id()) continue;
            if (portal.data.exit()) {
                portal.shift = portal.shift.add(portal.centre.subtract(payload.centre()));
                portal.centre = payload.centre();
            }
            portal.stage = payload.stage();
            portal.stageAt = Util.getMillis();
            if (portal.data.aboard()) tunnelArrived = true;
        }
    }

    public static void tunnel(EffectPayloads.Tunnel payload) {
        if (payload.action() == TunnelAction.ENTER) tunnelCue = payload.sound().orElse(null);
        if (payload.action() == TunnelAction.ENTER) enterTunnel(PortalStyles.get(payload.style()));
        else tunnelArrived = true;
    }

    static boolean inTunnel() {
        return tunnelStart >= 0 && tunnelEnd < 0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        WarpSoundPlayer.forgetFinished();
        if (mc.level == null) return;
        long now = Util.getMillis();
        for (Portal portal : PORTALS) {
            if (portal.data.dimension() == mc.level.dimension()) portal.tickSounds(now);
        }
        if (inTunnel() && tunnelCue != null && AeroPortalsClientConfig.TUNNEL_SOUND.get() && !WarpSoundPlayer.isPlaying(tunnelSound)) {
            tunnelSound = WarpSoundPlayer.loop(tunnelCue, null, () -> 0f, WarpVisuals::inTunnel);
        }
    }

    private static void enterTunnel(Style style) {
        if (tunnelStart >= 0 || style == null) return;
        tunnelStyle = style;
        tunnelStart = Util.getMillis();
        tunnelWaited = tunnelStart;
        tunnelEnd = -1;
        tunnelArrived = false;
        shakeStart = tunnelStart;
    }

    public static void viewPart(EffectPayloads.ViewPart payload) {
        for (Portal portal : PORTALS) {
            if (portal.data.id() != payload.id()) continue;
            if (portal.bytes == null) portal.bytes = new byte[Math.clamp(payload.total(), 0, 1 << 26)];
            if (payload.offset() < 0 || payload.offset() + payload.data().length > portal.bytes.length) return;
            System.arraycopy(payload.data(), 0, portal.bytes, payload.offset(), payload.data().length);
            portal.received += payload.data().length;
            if (portal.received >= portal.bytes.length) buildView(portal);
            return;
        }
    }

    private static void buildView(Portal portal) {
        Minecraft mc = Minecraft.getInstance();
        byte[] whole = portal.bytes;
        portal.bytes = null;
        var biomes = ViewSnapshot.biomes(mc.level.registryAccess());
        var lights = mc.level.getLightEngine();
        CompletableFuture.supplyAsync(() -> ViewMesh.build(ViewSnapshot.read(whole, biomes), lights), Util.backgroundExecutor())
                .whenCompleteAsync((mesh, error) -> {
                    if (error != null) {
                        AeroPortals.LOGGER.error("[AeroPortals] a portal view could not be built, showing haze instead", error);
                        return;
                    }
                    mesh.upload();
                    if (portal.gone) {
                        mesh.close();
                    } else {
                        portal.mesh = mesh;
                        portal.meshAt = Util.getMillis();
                    }
                }, mc);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RiderHold.clear();
        PORTALS.forEach(Portal::close);
        PORTALS.clear();
        tunnelStart = -1;
    }

    @SubscribeEvent
    public static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || PORTALS.isEmpty()) return;
        long now = Util.getMillis();
        PORTALS.removeIf(portal -> {
            if (!portal.done(now)) return false;
            portal.close();
            return true;
        });
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || viewShader == null || waveShader == null) return;
        Vec3 eye = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        List<Portal> here = new ArrayList<>();
        for (Portal portal : PORTALS) {
            if (portal.data.dimension() != mc.level.dimension() || portal.centre.distanceTo(eye) > DRAW_DISTANCE) continue;
            portal.follow(partialTick);
            here.add(portal);
        }
        here.sort((a, b) -> Double.compare(b.position(now).distanceTo(eye), a.position(now).distanceTo(eye)));
        for (Portal portal : here) {
            Vec3 at = portal.position(now);
            double ahead = at.subtract(eye).dot(portal.facing);
            double aside = at.subtract(eye).subtract(portal.facing.scale(ahead)).length();
            if (portal.data.aboard() && !portal.data.exit() && portal.stage == null && ahead < 1.5 && aside < portal.radius * MARGIN
                    && now - portal.opened > OPEN_MS) enterTunnel(portal.style);
            boolean rightSide = portal.data.exit() ? ahead < 0 : ahead > 0;
            if (rightSide || !portal.data.aboard()) {
                draw(portal, at, eye, ahead < 0 ? portal.facing.reverse() : portal.facing, now, event.getModelViewMatrix(), event.getProjectionMatrix());
            }
            if (portal.stage != null && portal.stage != Stage.CANCEL) {
                wave(portal, eye, now, event.getModelViewMatrix(), event.getProjectionMatrix());
            }
        }
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    private static void draw(Portal portal, Vec3 at, Vec3 eye, Vec3 away, long now, Matrix4f modelView, Matrix4f projection) {
        float open = portal.open(now);
        ShaderInstance shader = PortalStyles.shader(portal.style);
        if (open <= 0f || shader == null) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        boolean low = AeroPortalsClientConfig.DESTINATION_VIEW.get() == ViewQuality.LOW;
        viewTarget = sized(viewTarget, low ? Math.max(1, main.width / 2) : main.width, low ? Math.max(1, main.height / 2) : main.height, true);
        worldCopy = sized(worldCopy, main.width, main.height, false);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, worldCopy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

        ViewMesh mesh = portal.mesh;
        Vector3f fog = new Vector3f(0.6f, 0.7f, 0.8f);
        Vector3f sky = fog;
        if (mesh != null) {
            float day = mesh.view.skyBrightness > 0 ? mesh.view.skyBrightness : 1f;
            fog = colour(mesh.view.fogColour, day);
            sky = mesh.view.skyBrightness > 0 ? colour(mesh.view.skyColour, day) : fog;
            drawView(portal, mesh, at, eye, away, fog, modelView, projection);
        }

        main.bindWrite(true);
        Matrix4f place = new Matrix4f(modelView)
                .translate((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z))
                .rotateY((float) Math.atan2(-away.x, -away.z));
        Matrix4f disc = new Matrix4f(place).scale(portal.radius * MARGIN, portal.radius * MARGIN, 1f);
        Matrix4f inverse = new Matrix4f(projection).mul(modelView).invert();
        float middle = up(inverse, 0, 0);
        float time = seconds() * portal.style.speed();
        shader.setSampler("World", worldCopy.getColorTextureId());
        shader.setSampler("View", viewTarget.getColorTextureId());
        shader.setSampler("Detail", Minecraft.getInstance().getTextureManager()
                .getTexture(portal.style.texture().orElse(MissingTextureAtlasSprite.getLocation())).getId());
        shader.safeGetUniform("Time").set(time);
        shader.safeGetUniform("Open").set(open);
        shader.safeGetUniform("HasView").set(mesh == null ? 0f : Math.clamp((now - portal.meshAt) / (float) VIEW_FADE_MS, 0f, 1f));
        shader.safeGetUniform("Margin").set(MARGIN);
        shader.safeGetUniform("Glow").set(portal.style.glowStrength());
        set(shader, "Tint", portal.style.tint());
        set(shader, "GlowTint", portal.style.glow());
        set(shader, "FogTint", fog);
        set(shader, "SkyTint", sky);
        shader.safeGetUniform("Slope").set(up(inverse, 1, 0) - middle, up(inverse, 0, 1) - middle, middle, 1f);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        VertexBuffer square = quad();
        square.bind();
        square.drawWithShader(disc, projection, shader);
        VertexBuffer.unbind();

        float grown = portal.radius * smooth(0f, 0.55f, open);
        Matrix4f decor = new Matrix4f(place).scale(grown, portal.radius * (smooth(0.15f, 1f, open) * 0.98f + 0.02f), portal.radius);
        if (portal.style.frame().equals("gear")) PortalDecor.gear(decor, projection, time);
        if (portal.style.glyphs()) PortalDecor.glyphs(decor, projection, time);
    }

    private static void drawView(Portal portal, ViewMesh mesh, Vec3 at, Vec3 eye, Vec3 away, Vector3f fog, Matrix4f modelView, Matrix4f projection) {
        viewTarget.setClearColor(0, 0, 0, 0);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        viewTarget.clear(Minecraft.ON_OSX);
        viewTarget.bindWrite(true);
        Vec3 origin = Vec3.atLowerCornerOf(mesh.origin);
        Vec3 local = eye.add(portal.shift).subtract(origin);
        Vec3 plane = at.add(portal.shift).subtract(origin);
        Matrix4f matrix = new Matrix4f(modelView).translate((float) -local.x, (float) -local.y, (float) -local.z);
        float reach = mesh.view.width * 8f;
        viewShader.setSampler("Atlas", Minecraft.getInstance().getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS).getId());
        viewShader.safeGetUniform("Eye").set((float) plane.x, (float) plane.y, (float) plane.z);
        viewShader.safeGetUniform("ClipPoint").set((float) plane.x, (float) plane.y, (float) plane.z);
        viewShader.safeGetUniform("ClipNormal").set((float) away.x, (float) away.y, (float) away.z);
        set(viewShader, "FogTint", fog);
        viewShader.safeGetUniform("Lighting").set(mesh.view.skyBrightness, mesh.view.ambient);
        viewShader.safeGetUniform("FogRange").set(reach * 0.53f, reach);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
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

    private static void wave(Portal portal, Vec3 eye, long now, Matrix4f modelView, Matrix4f projection) {
        float age = (now - portal.stageAt - (portal.stage == Stage.ARRIVE ? 500 : 0)) / (float) WAVE_MS;
        if (age <= 0f || age >= 1f) return;
        float size = portal.radius * 3.5f;
        Matrix4f place = new Matrix4f(modelView)
                .translate((float) (portal.centre.x - eye.x), (float) (portal.centre.y - eye.y), (float) (portal.centre.z - eye.z))
                .rotateX((float) Math.PI / 2).scale(size, size, 1f);
        waveShader.safeGetUniform("Open").set(1f - (1f - age) * (1f - age));
        waveShader.safeGetUniform("Margin").set(1f);
        set(waveShader, "GlowTint", portal.style.glow());
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        VertexBuffer square = quad();
        square.bind();
        square.drawWithShader(place, projection, waveShader);
        VertexBuffer.unbind();
        RenderSystem.defaultBlendFunc();
    }

    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        if (tunnelStart < 0 || tunnelShader == null) return;
        long now = Util.getMillis();
        long age = now - tunnelStart;
        Minecraft mc = Minecraft.getInstance();
        boolean waiting = age < TUNNEL_LIMIT && (!tunnelArrived || mc.screen instanceof ReceivingLevelScreen
                || RiderHold.isActive() || mc.player instanceof PlayerFreezeExtension rider && rider.sable$getFrozenToSubLevel() != null);
        if (waiting) tunnelWaited = now;
        if (tunnelEnd < 0 && age > TUNNEL_HOLD && now - tunnelWaited > TUNNEL_MARGIN) {
            tunnelEnd = now;
            shakeStart = now;
        }
        float amount = Math.min(1f, age / (float) TUNNEL_IN);
        if (tunnelEnd >= 0) amount = Math.min(amount, 1f - (now - tunnelEnd) / (float) TUNNEL_OUT);
        if (amount <= 0f && tunnelEnd >= 0) {
            tunnelStart = -1;
            return;
        }
        mc.getMainRenderTarget().bindWrite(true);
        float flash = AeroPortalsClientConfig.FLASH_STRENGTH.get().floatValue();
        tunnelShader.safeGetUniform("Time").set(AeroPortalsClientConfig.REDUCED_MOTION.get() ? 1f : seconds());
        tunnelShader.safeGetUniform("Open").set(amount);
        tunnelShader.safeGetUniform("Margin").set(1f);
        set(tunnelShader, "Dark", tunnelStyle.tunnel().dark());
        set(tunnelShader, "Light", tunnelStyle.tunnel().light());
        set(tunnelShader, "Streak", tunnelStyle.tunnel().streak());
        set(tunnelShader, "Core", new Vector3f(tunnelStyle.tunnel().dark()).lerp(tunnelStyle.tunnel().core(), flash));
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
        RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void shake(ViewportEvent.ComputeCameraAngles event) {
        long age = Util.getMillis() - shakeStart;
        if (age >= SHAKE_MS || AeroPortalsClientConfig.REDUCED_MOTION.get()) return;
        double strength = AeroPortalsClientConfig.CAMERA_SHAKE.get() * (1.0 - age / (double) SHAKE_MS) * 1.6;
        event.setRoll((float) (event.getRoll() + Math.sin(age * 0.045) * strength));
        event.setPitch((float) (event.getPitch() + Math.sin(age * 0.061) * strength * 0.6));
    }

    private static void set(ShaderInstance shader, String name, Vector3f value) {
        shader.safeGetUniform(name).set(value.x, value.y, value.z);
    }

    private static float smooth(float from, float to, float value) {
        float t = Math.clamp((value - from) / (to - from), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float up(Matrix4f inverse, float x, float y) {
        Vector3f near = inverse.transformProject(x, y, -1f, new Vector3f());
        return inverse.transformProject(x, y, 0.9f, new Vector3f()).sub(near).normalize().y;
    }

    private static Vector3f colour(int rgb, float brightness) {
        return new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f).mul(brightness);
    }

    private static float seconds() {
        return Util.getMillis() % 3_600_000L / 1000f;
    }

    private static RenderTarget sized(RenderTarget target, int width, int height, boolean depth) {
        if (target == null) return new TextureTarget(width, height, depth, Minecraft.ON_OSX);
        if (target.width != width || target.height != height) target.resize(width, height, Minecraft.ON_OSX);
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

    @EventBusSubscriber(modid = AeroPortals.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) throws IOException {
            var resources = event.getResourceProvider();
            event.registerShader(new ShaderInstance(resources, AeroPortals.id("warp_view"), DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP),
                    shader -> viewShader = shader);
            event.registerShader(new ShaderInstance(resources, AeroPortals.id("warp_tunnel"), DefaultVertexFormat.POSITION),
                    shader -> tunnelShader = shader);
            event.registerShader(new ShaderInstance(resources, AeroPortals.id("warp_wave"), DefaultVertexFormat.POSITION),
                    shader -> waveShader = shader);
            PortalStyles.load(event);
        }
    }
}
