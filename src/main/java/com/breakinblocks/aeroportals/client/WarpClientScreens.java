package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.net.WarpPayloads;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

public final class WarpClientScreens {
    private WarpClientScreens() {}

    public static void registerConfigScreen(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    public static void openBeacon(WarpPayloads.OpenBeacon beacon) {
        Minecraft.getInstance().setScreen(new WarpBeaconScreen(beacon));
    }
}
