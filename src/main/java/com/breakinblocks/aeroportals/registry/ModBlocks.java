package com.breakinblocks.aeroportals.registry;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.compat.create.CreateDriveCompat;
import com.breakinblocks.aeroportals.warp.FieldCoilBlock;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlock;
import com.breakinblocks.aeroportals.warp.WarpCasingBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpDrivePartBlock;
import com.breakinblocks.aeroportals.warp.WarpTier;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AeroPortals.MOD_ID);

    public static final DeferredBlock<WarpCoreBlock> DIMENSIONAL_CORE = core(WarpTier.DIMENSIONAL);
    public static final DeferredBlock<WarpCoreBlock> INTERDIMENSIONAL_CORE = core(WarpTier.INTERDIMENSIONAL);
    public static final DeferredBlock<WarpCasingBlock> CASING = BLOCKS.register("portal_casing",
            () -> hasCreate() ? CreateDriveCompat.casing(metal(4.0f)) : new WarpCasingBlock(metal(4.0f)));
    public static final DeferredBlock<WarpDrivePartBlock> DRIVE_PART = BLOCKS.register("portal_drive_part",
            () -> new WarpDrivePartBlock(metal(4.0f).noLootTable().noOcclusion()));
    public static final DeferredBlock<WarpBeaconBlock> BEACON = BLOCKS.register("portal_beacon",
            () -> new WarpBeaconBlock(metal(4.0f).noOcclusion().lightLevel(state -> 9)));

    public static final DeferredBlock<FieldCoilBlock> FIELD_COIL = BLOCKS.register("field_coil",
            () -> new FieldCoilBlock(metal(4.0f).noOcclusion()));

    private ModBlocks() {}

    public static boolean hasCreate() {
        return ModList.get().isLoaded("create");
    }

    private static DeferredBlock<WarpCoreBlock> core(WarpTier tier) {
        return BLOCKS.register(tier.id() + "_portal_controller",
                () -> hasCreate() ? CreateDriveCompat.core(tier, coreProperties()) : new WarpCoreBlock(tier, coreProperties()));
    }

    private static BlockBehaviour.Properties coreProperties() {
        return metal(8.0f).lightLevel(state -> state.getValue(WarpCoreBlock.ACTIVE) ? 12 : 0);
    }

    private static BlockBehaviour.Properties metal(float hardness) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(hardness, 12.0f)
                .requiresCorrectToolForDrops().sound(SoundType.COPPER).pushReaction(PushReaction.BLOCK);
    }
}
