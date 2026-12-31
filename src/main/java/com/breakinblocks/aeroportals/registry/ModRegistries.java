package com.breakinblocks.aeroportals.registry;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.compat.computercraft.ComputerCraftCompat;
import com.breakinblocks.aeroportals.compat.create.CreateDriveCompat;
import com.breakinblocks.aeroportals.warp.WarpCoreHolder;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpPart;
import com.breakinblocks.aeroportals.warp.WarpStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Function;

public final class ModRegistries {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AeroPortals.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AeroPortals.MOD_ID);

    private ModRegistries() {}

    public static void register(IEventBus bus) {
        DeferredItem<?> dimensional = ITEMS.registerSimpleBlockItem(ModBlocks.DIMENSIONAL_CORE);
        DeferredItem<?> interdimensional = ITEMS.registerSimpleBlockItem(ModBlocks.INTERDIMENSIONAL_CORE);
        DeferredItem<?> casing = ITEMS.registerSimpleBlockItem(ModBlocks.CASING);
        DeferredItem<?> coil = ITEMS.registerSimpleBlockItem(ModBlocks.FIELD_COIL);
        DeferredItem<?> beacon = ITEMS.registerSimpleBlockItem(ModBlocks.BEACON);
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.aeroportals"))
                .icon(() -> new ItemStack(interdimensional.get()))
                .displayItems((parameters, output) -> {
                    output.accept(dimensional.get());
                    output.accept(interdimensional.get());
                    output.accept(casing.get());
                    output.accept(coil.get());
                    output.accept(beacon.get());
                }).build());

        ModBlocks.BLOCKS.register(bus);
        ITEMS.register(bus);
        if (ModBlocks.hasCreate()) CreateDriveCompat.registerBlockEntities(ModBlockEntities.TYPES);
        ModBlockEntities.TYPES.register(bus);
        ModDataComponents.TYPES.register(bus);
        ModMenus.MENUS.register(bus);
        ModRecipes.TYPES.register(bus);
        ModRecipes.SERIALIZERS.register(bus);
        TABS.register(bus);
        bus.addListener(ModRegistries::registerCapabilities);
        if (ModList.get().isLoaded("computercraft")) bus.addListener(ComputerCraftCompat::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        Block[] blocks = driveBlocks();
        input(event, Capabilities.ItemHandler.BLOCK, blocks, drive -> drive.itemInput);
        input(event, Capabilities.FluidHandler.BLOCK, blocks, drive -> drive.fluidInput);
        input(event, Capabilities.EnergyStorage.BLOCK, blocks, drive -> drive.energyInput);
    }

    public static Block[] driveBlocks() {
        return new Block[] {ModBlocks.DIMENSIONAL_CORE.get(), ModBlocks.INTERDIMENSIONAL_CORE.get(), ModBlocks.CASING.get(), ModBlocks.DRIVE_PART.get()};
    }

    private static <T, C> void input(RegisterCapabilitiesEvent event, BlockCapability<T, C> capability, Block[] blocks,
                                     Function<WarpDrive, T> getter) {
        event.registerBlock(capability, (level, pos, state, be, side) -> {
            WarpDrive drive = driveFor(level, pos, state);
            return drive == null ? null : getter.apply(drive);
        }, blocks);
    }

    public static WarpDrive driveFor(Level level, BlockPos pos, BlockState state) {
        BlockPos core = pos;
        if (state.getBlock() instanceof WarpPart part) {
            if (!part.isFormed(state)) return null;
            core = part.corePos(state, pos);
        }
        if (!WarpStructure.isFormed(level.getBlockState(core))) return null;
        return level.getBlockEntity(core) instanceof WarpCoreHolder holder ? holder.drive() : null;
    }
}
