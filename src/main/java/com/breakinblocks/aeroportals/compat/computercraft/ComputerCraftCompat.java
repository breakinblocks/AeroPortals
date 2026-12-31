package com.breakinblocks.aeroportals.compat.computercraft;

import com.breakinblocks.aeroportals.registry.ModBlockEntities;
import com.breakinblocks.aeroportals.registry.ModRegistries;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

public final class ComputerCraftCompat {
    private ComputerCraftCompat() {}

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(PeripheralCapability.get(), (level, pos, state, be, side) -> {
            WarpDrive drive = ModRegistries.driveFor(level, pos, state);
            return drive == null ? null : new ControllerPeripheral(drive);
        }, ModRegistries.driveBlocks());
        event.registerBlockEntity(PeripheralCapability.get(), ModBlockEntities.BEACON.get(), (beacon, side) -> new BeaconPeripheral(beacon));
    }
}
