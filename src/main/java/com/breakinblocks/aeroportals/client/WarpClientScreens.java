package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.net.WarpPayloads;
import net.minecraft.client.Minecraft;

public final class WarpClientScreens {
    private WarpClientScreens() {}

    public static void openBeacon(WarpPayloads.OpenBeacon beacon) {
        Minecraft.getInstance().setScreen(new WarpBeaconScreen(beacon));
    }
}
