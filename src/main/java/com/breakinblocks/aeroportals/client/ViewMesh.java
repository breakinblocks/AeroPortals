package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.ViewSnapshot;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.annotation.Nullable;

public final class ViewMesh implements AutoCloseable {
    private final ByteBufferBuilder solidBytes = new ByteBufferBuilder(1 << 22);
    private final ByteBufferBuilder clearBytes = new ByteBufferBuilder(1 << 18);
    @Nullable private MeshData solidData;
    @Nullable private MeshData clearData;
    @Nullable public VertexBuffer solid;
    @Nullable public VertexBuffer translucent;
    public final ViewSnapshot view;
    public final BlockPos origin;

    private ViewMesh(ViewSnapshot view) {
        this.view = view;
        origin = new BlockPos(view.chunkX << 4, view.sectionY << 4, view.chunkZ << 4);
    }

    public static ViewMesh build(ViewSnapshot view, LevelLightEngine lights) {
        long started = System.nanoTime();
        ViewMesh mesh = new ViewMesh(view);
        BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
        Getter level = new Getter(view, lights);
        BufferBuilder solid = new BufferBuilder(mesh.solidBytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        BufferBuilder clear = new BufferBuilder(mesh.clearBytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
        RandomSource random = RandomSource.create();
        PoseStack pose = new PoseStack();
        int failed = 0;
        for (int sy = 0; sy < view.height; sy++) {
            for (int sz = 0; sz < view.width; sz++) {
                for (int sx = 0; sx < view.width; sx++) {
                    var section = view.sections[view.index(sx, sy, sz)];
                    if (section.hasOnlyAir()) continue;
                    for (int i = 0; i < 4096; i++) {
                        int x = i & 15, y = i >> 8, z = i >> 4 & 15;
                        BlockState state = section.getBlockState(x, y, z);
                        if (state.isAir()) continue;
                        BlockPos pos = mesh.origin.offset((sx << 4) + x, (sy << 4) + y, (sz << 4) + z);
                        try {
                            FluidState fluid = state.getFluidState();
                            if (!fluid.isEmpty()) {
                                VertexConsumer out = ItemBlockRenderTypes.getRenderLayer(fluid) == RenderType.translucent() ? clear : solid;
                                renderer.renderLiquid(pos, level, new Shifted(out, sx << 4, sy << 4, sz << 4), state, fluid);
                            }
                            if (state.getRenderShape() != RenderShape.MODEL) continue;
                            BakedModel model = renderer.getBlockModel(state);
                            ModelData data = model.getModelData(level, pos, state, ModelData.EMPTY);
                            random.setSeed(state.getSeed(pos));
                            for (RenderType type : model.getRenderTypes(state, random, data)) {
                                pose.pushPose();
                                try {
                                    pose.translate((sx << 4) + x, (sy << 4) + y, (sz << 4) + z);
                                    renderer.renderBatched(state, pos, level, pose, new Shifted(type == RenderType.translucent() ? clear : solid, 0, 0, 0),
                                            true, random, data, type);
                                } finally {
                                    pose.popPose();
                                }
                            }
                        } catch (RuntimeException ex) {
                            if (failed++ == 0) AeroPortals.LOGGER.warn("[AeroPortals] could not draw {} in a portal view", state, ex);
                        }
                    }
                }
            }
        }
        mesh.solidData = solid.build();
        mesh.clearData = clear.build();
        AeroPortals.LOGGER.debug("[AeroPortals] meshed the view in {} ms on {}: {} solid and {} translucent vertices, {} failures",
                (System.nanoTime() - started) / 1_000_000, Thread.currentThread().getName(),
                mesh.solidData == null ? 0 : mesh.solidData.drawState().vertexCount(),
                mesh.clearData == null ? 0 : mesh.clearData.drawState().vertexCount(), failed);
        return mesh;
    }

    public void upload() {
        long started = System.nanoTime();
        solid = upload(solidData);
        translucent = upload(clearData);
        solidData = null;
        clearData = null;
        solidBytes.close();
        clearBytes.close();
        AeroPortals.LOGGER.debug("[AeroPortals] uploaded the view in {} ms", (System.nanoTime() - started) / 1_000_000);
    }

    @Nullable
    private static VertexBuffer upload(@Nullable MeshData data) {
        if (data == null) return null;
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(data);
        VertexBuffer.unbind();
        return buffer;
    }

    @Override
    public void close() {
        if (solid != null) solid.close();
        if (translucent != null) translucent.close();
    }

    private record Shifted(VertexConsumer out, int x, int y, int z) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float vx, float vy, float vz) { out.addVertex(vx + x, vy + y, vz + z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { out.setColor(r, g, b, a); return this; }
        @Override public VertexConsumer setUv(float u, float v) { out.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { out.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float nx, float ny, float nz) { return this; }
    }

    private record Getter(ViewSnapshot view, LevelLightEngine lights) implements BlockAndTintGetter {
        private int section(BlockPos pos) {
            return view.index((pos.getX() >> 4) - view.chunkX, (pos.getY() >> 4) - view.sectionY, (pos.getZ() >> 4) - view.chunkZ);
        }

        @Override public BlockState getBlockState(BlockPos pos) {
            int i = section(pos);
            if (i >= 0) return view.sections[i].getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
            return (pos.getY() >> 4) - view.sectionY >= view.height ? Blocks.AIR.defaultBlockState() : Blocks.BEDROCK.defaultBlockState();
        }

        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override @Nullable public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public int getHeight() { return view.height << 4; }
        @Override public int getMinBuildHeight() { return view.sectionY << 4; }
        @Override public LevelLightEngine getLightEngine() { return lights; }

        @Override public float getShade(Direction direction, boolean shade) {
            if (!shade) return 1f;
            return switch (direction) {
                case DOWN -> 0.5f;
                case UP -> 1f;
                case NORTH, SOUTH -> 0.8f;
                case WEST, EAST -> 0.6f;
            };
        }

        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return resolver.getColor(view.biome(pos).value(), pos.getX(), pos.getZ());
        }

        @Override public int getBrightness(LightLayer layer, BlockPos pos) {
            int i = section(pos);
            if (i < 0) return layer == LightLayer.SKY && view.skyBrightness > 0 ? 15 : 0;
            return (layer == LightLayer.SKY ? view.sky : view.block)[i].get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
        }

        @Override public int getRawBrightness(BlockPos pos, int amount) {
            return Math.max(getBrightness(LightLayer.BLOCK, pos), getBrightness(LightLayer.SKY, pos) - amount);
        }
    }
}
