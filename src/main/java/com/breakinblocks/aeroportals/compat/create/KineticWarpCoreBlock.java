package com.breakinblocks.aeroportals.compat.create;

import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.simibubi.create.content.kinetics.base.IRotate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

public final class KineticWarpCoreBlock extends WarpCoreBlock implements IRotate {
    public KineticWarpCoreBlock(WarpTier tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return state.getValue(FORMED) && face.getAxis() == getRotationAxis(state);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getClockWise().getAxis();
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return state.getValue(FORMED) ? InteractionResult.PASS : IRotate.super.onWrenched(state, context);
    }
}
