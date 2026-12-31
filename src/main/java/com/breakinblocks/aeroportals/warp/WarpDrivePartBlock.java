package com.breakinblocks.aeroportals.warp;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class WarpDrivePartBlock extends Block implements WarpPart, BlockSubLevelAssemblyListener {
    private static final VoxelShape EDGE = box(0, 0, 0, 16, 12, 16);
    private static final VoxelShape CENTRE = box(0, 0, 0, 16, 15, 16);

    public WarpDrivePartBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(DX, 1).setValue(DZ, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ);
    }

    @Override
    public boolean isFormed(BlockState state) {
        return true;
    }

    @Override
    public int layer() {
        return 1;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(DX) == 1 && state.getValue(DZ) == 1 ? CENTRE : EDGE;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel server) WarpStructure.checkPartSoon(server, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (level instanceof ServerLevel server && !newState.is(this) && WarpStructure.isFormed(level.getBlockState(corePos(state, pos)))) {
            WarpStructure.checkCoreSoon(server, corePos(state, pos));
        }
    }

    @Override
    public void afterMove(ServerLevel origin, ServerLevel result, BlockState state, BlockPos oldPos, BlockPos newPos) {
        WarpStructure.checkPartSoon(result, newPos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        WarpStructure.releaseIfOrphaned(level, pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return WarpCoreBlock.open(level, corePos(state, pos), player);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(level.getBlockState(corePos(state, pos)).getBlock());
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos from, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, from, movedByPiston);
        WarpStructure.neighbourChanged(level, pos, state);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return WarpStructure.comparatorSignal(level, pos, state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return WarpPart.rotate(state, rotation);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return WarpPart.mirror(state, mirror);
    }
}
