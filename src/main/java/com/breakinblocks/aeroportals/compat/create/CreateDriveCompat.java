package com.breakinblocks.aeroportals.compat.create;

import com.breakinblocks.aeroportals.registry.ModBlocks;
import com.breakinblocks.aeroportals.warp.WarpCasingBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpPart;
import com.breakinblocks.aeroportals.warp.WarpStructure;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class CreateDriveCompat {
    static DeferredHolder<BlockEntityType<?>, BlockEntityType<ShaftPortBlockEntity>> shaftPort;

    private CreateDriveCompat() {}

    public static WarpCoreBlock core(WarpTier tier, BlockBehaviour.Properties properties) {
        return new KineticWarpCoreBlock(tier, properties);
    }

    public static WarpCasingBlock casing(BlockBehaviour.Properties properties) {
        return new KineticWarpCasingBlock(properties);
    }

    public static BlockEntity coreEntity(BlockPos pos, BlockState state) {
        return new KineticWarpCoreBlockEntity(pos, state);
    }

    public static void registerBlockEntities(DeferredRegister<BlockEntityType<?>> types) {
        shaftPort = types.register("portal_shaft_port",
                () -> BlockEntityType.Builder.of(ShaftPortBlockEntity::new, ModBlocks.CASING.get()).build(null));
    }

    public static void registerMovementChecks() {
        BlockMovementChecks.registerAttachedCheck((state, level, pos, direction) -> {
            BlockPos core = formedCore(state, pos);
            if (core == null) return BlockMovementChecks.CheckResult.PASS;
            BlockPos beside = pos.relative(direction);
            return core.equals(formedCore(level.getBlockState(beside), beside))
                    ? BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS;
        });
    }

    private static BlockPos formedCore(BlockState state, BlockPos pos) {
        if (WarpStructure.isFormed(state)) return pos;
        return state.getBlock() instanceof WarpPart part && part.isFormed(state) ? part.corePos(state, pos) : null;
    }
}
