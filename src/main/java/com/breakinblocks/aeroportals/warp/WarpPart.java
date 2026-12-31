package com.breakinblocks.aeroportals.warp;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

public interface WarpPart {
    IntegerProperty DX = IntegerProperty.create("dx", 0, 2);
    IntegerProperty DZ = IntegerProperty.create("dz", 0, 2);

    boolean isFormed(BlockState state);

    int layer();

    default BlockPos corePos(BlockState state, BlockPos pos) {
        return pos.offset(1 - state.getValue(DX), -layer(), 1 - state.getValue(DZ));
    }

    static BlockState withOffset(BlockState state, int dx, int dz) {
        return state.setValue(DX, dx + 1).setValue(DZ, dz + 1);
    }

    static BlockState rotate(BlockState state, Rotation rotation) {
        BlockPos offset = new BlockPos(state.getValue(DX) - 1, 0, state.getValue(DZ) - 1).rotate(rotation);
        return withOffset(state, offset.getX(), offset.getZ());
    }

    static BlockState mirror(BlockState state, Mirror mirror) {
        int dx = state.getValue(DX) - 1;
        int dz = state.getValue(DZ) - 1;
        return switch (mirror) {
            case FRONT_BACK -> withOffset(state, -dx, dz);
            case LEFT_RIGHT -> withOffset(state, dx, -dz);
            default -> state;
        };
    }
}
