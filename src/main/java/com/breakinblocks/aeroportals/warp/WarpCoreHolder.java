package com.breakinblocks.aeroportals.warp;

public interface WarpCoreHolder {
    WarpDrive drive();

    boolean usesRotation();

    float rotationSpeed();

    void rotationDemandChanged();

    void detachRotation();

    void syncDrive();

    default void tickCore() {
        drive().tick();
    }
}
