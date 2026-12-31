package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreHolder;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.List;

public final class WarpCoreRenderer implements BlockEntityRenderer<BlockEntity> {
    private static final float REST_HEIGHT = 2.0f;
    private static final float RAISED_HEIGHT = 2.5f;

    private final BlockRenderDispatcher blocks;
    private final ItemRenderer items;

    public WarpCoreRenderer(BlockEntityRendererProvider.Context context) {
        this.blocks = context.getBlockRenderDispatcher();
        this.items = context.getItemRenderer();
    }

    static List<ModelResourceLocation> models() {
        List<ModelResourceLocation> models = new ArrayList<>();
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
        return new AABB(be.getBlockPos()).inflate(1, 0, 1).expandTowards(0, 2, 0);
    }
}
