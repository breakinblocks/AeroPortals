package com.breakinblocks.aeroportals.registry;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.compat.create.CreateDriveCompat;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import com.breakinblocks.aeroportals.warp.WarpCoreBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AeroPortals.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BlockEntity>> CORE = TYPES.register("portal_controller",
            () -> BlockEntityType.Builder.<BlockEntity>of(
                    (pos, state) -> ModBlocks.hasCreate() ? CreateDriveCompat.coreEntity(pos, state) : new WarpCoreBlockEntity(pos, state),
                    ModBlocks.DIMENSIONAL_CORE.get(), ModBlocks.INTERDIMENSIONAL_CORE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WarpBeaconBlockEntity>> BEACON = TYPES.register("portal_beacon",
            () -> BlockEntityType.Builder.of(WarpBeaconBlockEntity::new, ModBlocks.BEACON.get()).build(null));

    private ModBlockEntities() {}
}
