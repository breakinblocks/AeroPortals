package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.FieldCoilBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreHolder;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

public final class WarpCoreRenderer implements BlockEntityRenderer<BlockEntity> {
    private static final float REST_HEIGHT = 2.0f;
    private static final float RAISED_HEIGHT = 2.5f;

    private static final ModelResourceLocation COIL_GLOW = ModelResourceLocation.standalone(AeroPortals.id("block/field_coil_glow"));
    private static final int ARC_POINTS = 7;
    private static final int ARC_TICKS = 3;

    private final BlockRenderDispatcher blocks;
    private final ItemRenderer items;

    public WarpCoreRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
        this.items = context.getItemRenderer();
    }

    static List<ModelResourceLocation> models() {
        List<ModelResourceLocation> models = new ArrayList<>();
        models.add(COIL_GLOW);
        for (boolean active : new boolean[]{false, true}) {
            for (WarpTier tier : WarpTier.values()) models.add(model(tier, "flywheel", active));
            models.add(model(WarpTier.INTERDIMENSIONAL, "counter_ring", active));
        }
        return models;
    }

    private static ModelResourceLocation model(WarpTier tier, String part, boolean active) {
        return ModelResourceLocation.standalone(AeroPortals.id("block/warp_drive/" + tier.id() + "/" + part + (active ? "_active" : "")));
    }

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(be instanceof WarpCoreHolder holder) || be.getLevel() == null || !state.getValue(WarpCoreBlock.FORMED)) return;
        WarpDrive drive = holder.drive();
        BlockPos above = be.getBlockPos().above();
        int partLight = LevelRenderer.getLightColor(be.getLevel(), above);
        boolean active = state.getValue(WarpCoreBlock.ACTIVE);
        float spin = drive.spin(partialTick);
        float facing = -state.getValue(WarpCoreBlock.FACING).toYRot() + 180;
        spinning(pose, buffers, state, model(drive.tier(), "flywheel", active), facing + spin, partLight);
        if (drive.tier() == WarpTier.INTERDIMENSIONAL) {
            spinning(pose, buffers, state, model(drive.tier(), "counter_ring", active), facing - spin * 2, partLight);
        }

        coils(be, drive, partialTick, pose, buffers);

        float lift = drive.lift(partialTick);
        if (drive.display().isEmpty() || lift < 0.01f) return;
        pose.pushPose();
        pose.translate(0.5, REST_HEIGHT + (RAISED_HEIGHT - REST_HEIGHT) * lift, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees((be.getLevel().getGameTime() % 180 + partialTick) * 2));
        pose.scale(0.75f * lift, 0.75f * lift, 0.75f * lift);
        this.items.renderStatic(drive.display(), ItemDisplayContext.FIXED, LevelRenderer.getLightColor(be.getLevel(), above.above()),
                OverlayTexture.NO_OVERLAY, pose, buffers, be.getLevel(), 0);
        pose.popPose();
    }

    private void coils(BlockEntity be, WarpDrive drive, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        float heat = drive.heat(partialTick);
        List<BlockPos> coils = drive.coils();
        if (heat <= 0 || coils.isEmpty()) return;
        boolean charging = drive.state() == WarpDrive.State.CHARGING;
        float reached = charging ? (float) drive.progress() * (coils.size() + 1) : coils.size() + 1;
        long beat = be.getLevel().getGameTime() / ARC_TICKS;
        BakedModel glow = Minecraft.getInstance().getModelManager().getModel(COIL_GLOW);
        for (int i = 0; i < coils.size(); i++) {
            BlockPos offset = coils.get(i);
            BlockState coil = be.getLevel().getBlockState(be.getBlockPos().offset(offset));
            if (!(coil.getBlock() instanceof FieldCoilBlock)) continue;
            float lit = heat * Math.clamp(reached - i, 0f, 1f);
            if (lit < 0.02f) continue;
            Direction facing = coil.getValue(FieldCoilBlock.FACING);
            pose.pushPose();
            pose.translate(offset.getX() + 0.5, offset.getY() + 0.5, offset.getZ() + 0.5);
            pose.mulPose(facing.getRotation());
            pose.translate(-0.5, -0.5, -0.5);
            this.blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.translucentCullBlockSheet()), coil, glow, lit, lit, lit,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
            RandomSource random = RandomSource.create(beat * 31 + i * 7919L + be.getBlockPos().asLong());
            if (drive.state().active() && lit > 0.5f && random.nextFloat() < 0.12f + 0.2f * drive.progress()) {
                Vec3 from = Vec3.atCenterOf(offset).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.55));
                arc(pose.last().pose(), buffers.getBuffer(RenderType.lightning()), from, new Vec3(0.5, 1.6, 0.5), random);
            }
        }
    }

    private static void arc(Matrix4f pose, VertexConsumer buffer, Vec3 from, Vec3 to, RandomSource random) {
        double spread = Math.min(1.2, from.distanceTo(to) * 0.12);
        Vec3 last = from;
        for (int i = 1; i < ARC_POINTS; i++) {
            Vec3 next = from.lerp(to, i / (ARC_POINTS - 1.0));
            if (i < ARC_POINTS - 1) {
                next = next.add((random.nextDouble() - 0.5) * spread, random.nextDouble() * spread, (random.nextDouble() - 0.5) * spread);
            }
            Vec3 along = next.subtract(last).normalize();
            Vec3 side = Math.abs(along.y) > 0.9 ? new Vec3(1, 0, 0) : along.cross(new Vec3(0, 1, 0)).normalize();
            Vec3 other = along.cross(side);
            for (double width : new double[]{0.09, 0.03}) {
                float alpha = width > 0.05 ? 0.25f : 0.9f;
                strip(pose, buffer, last, next, side.scale(width), alpha);
                strip(pose, buffer, last, next, other.scale(width), alpha);
            }
            last = next;
        }
    }

    private static void strip(Matrix4f pose, VertexConsumer buffer, Vec3 from, Vec3 to, Vec3 side, float alpha) {
        Vec3[] corners = {from.subtract(side), from.add(side), to.add(side), to.subtract(side)};
        for (int turn = 0; turn < 2; turn++) {
            for (int i = 0; i < 4; i++) {
                Vec3 corner = corners[turn == 0 ? i : 3 - i];
                buffer.addVertex(pose, (float) corner.x, (float) corner.y, (float) corner.z).setColor(0.55f, 0.9f, 1f, alpha);
            }
        }
    }

    private void spinning(PoseStack pose, MultiBufferSource buffers, BlockState state, ModelResourceLocation location, float degrees, int light) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(location);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
        pose.translate(-0.5, 0, -0.5);
        this.blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), state, model, 1, 1, 1,
                light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(BlockEntity be) {
        AABB box = new AABB(be.getBlockPos()).inflate(1, 0, 1).expandTowards(0, 2, 0);
        if (be instanceof WarpCoreHolder holder) {
            for (BlockPos coil : holder.drive().coils()) box = box.minmax(new AABB(be.getBlockPos().offset(coil)));
        }
        return box;
    }
}
