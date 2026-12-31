package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;

public enum WarpTier {
    DIMENSIONAL("dimensional"),
    INTERDIMENSIONAL("interdimensional");

    private final String id;

    WarpTier(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    public WarpDriveConfig config() {
        return this == DIMENSIONAL ? AeroPortalsConfig.DIMENSIONAL_DRIVE : AeroPortalsConfig.INTERDIMENSIONAL_DRIVE;
    }
}
