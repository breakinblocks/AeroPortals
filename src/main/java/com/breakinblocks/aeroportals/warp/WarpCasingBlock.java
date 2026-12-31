package com.breakinblocks.aeroportals.warp;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class WarpCasingBlock extends Block implements WarpPart, BlockSubLevelAssemblyListener {
    public static final BooleanProperty PORT = BooleanProperty.create("port");

    public WarpCasingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(DX, 1).setValue(DZ, 1).setValue(PORT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ, PORT);
    }

    @Override
    public boolean isFormed(BlockState state) {
        return state.getValue(DX) != 1 || state.getValue(DZ) != 1;
    }

    @Override
    public int layer() {
        return 0;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return isFormed(state) ? Shapes.empty() : super.getOcclusionShape(state, level, pos);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return isFormed(state);
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return isFormed(state) ? 0 : level.getMaxLightLevel();
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return isFormed(state) ? 1.0f : super.getShadeBrightness(state, level, pos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!(level instanceof ServerLevel server) || oldState.is(this)) return;
        if (isFormed(state)) WarpStructure.checkPartSoon(server, pos);
        else WarpStructure.checkCoresAround(server, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (level instanceof ServerLevel server && !newState.is(this) && isFormed(state)) {
            WarpStructure.checkCoreSoon(server, corePos(state, pos));
        }
    }

    @Override
    public void afterMove(ServerLevel origin, ServerLevel result, BlockState state, BlockPos oldPos, BlockPos newPos) {
        if (isFormed(state)) WarpStructure.checkPartSoon(result, newPos);
        else WarpStructure.checkCoresAround(result, newPos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        WarpStructure.releaseIfOrphaned(level, pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return isFormed(state) ? WarpCoreBlock.open(level, corePos(state, pos), player) : InteractionResult.PASS;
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
