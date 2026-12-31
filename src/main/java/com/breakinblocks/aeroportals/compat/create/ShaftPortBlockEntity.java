package com.breakinblocks.aeroportals.compat.create;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public final class ShaftPortBlockEntity extends KineticBlockEntity {
    public ShaftPortBlockEntity(BlockPos pos, BlockState state) {
        super(CreateDriveCompat.shaftPort.get(), pos, state);
    }

    @Override
    public float calculateStressApplied() {
        this.lastStressApplied = 0;
        return 0;
    }

    @Override
    protected boolean isNoisy() {
        return false;
    }
}
