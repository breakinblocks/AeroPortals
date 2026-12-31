package com.breakinblocks.aeroportals.compat.create;

import com.breakinblocks.aeroportals.registry.ModBlockEntities;
import com.breakinblocks.aeroportals.registry.ModDataComponents;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreHolder;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class KineticWarpCoreBlockEntity extends KineticBlockEntity implements WarpCoreHolder, Clearable {
    private final WarpDrive drive;

    public KineticWarpCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CORE.get(), pos, state);
        this.drive = new WarpDrive(this, this, ((WarpCoreBlock) state.getBlock()).tier());
    }

    @Override
    public WarpDrive drive() {
        return this.drive;
    }

    @Override
    public void tickCore() {
        tick();
        if (!isRemoved()) this.drive.tick();
    }

    @Override
    public boolean usesRotation() {
        return true;
    }

    @Override
    public float rotationSpeed() {
        return getSpeed();
    }

    @Override
    public float calculateStressApplied() {
        this.lastStressApplied = (float) this.drive.stressPerRpm();
        return this.lastStressApplied;
    }

    @Override
    public void rotationDemandChanged() {
        if (this.level != null && !this.level.isClientSide && hasNetwork()) {
            getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
        }
    }

    @Override
    public void detachRotation() {
        if (this.level == null || this.level.isClientSide) return;
        if (hasNetwork()) getOrCreateNetwork().remove(this);
        detachKinetics();
        removeSource();
        this.updateSpeed = true;
    }

    @Override
    public void syncDrive() {
        sendData();
    }

    @Override
    public void clearContent() {
        this.drive.clearContents();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        this.drive.save(tag, registries, clientPacket);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        this.drive.load(tag, registries, clientPacket);
    }

    @Override
    protected AABB createRenderBoundingBox() {
        return new AABB(getBlockPos()).inflate(1, 0, 1).expandTowards(0, 2, 0);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        ModDataComponents.write(this.drive, components);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        ModDataComponents.read(this.drive, input.get(ModDataComponents.STORED_POWER.get()));
    }

    @Override
    protected boolean isNoisy() {
        return false;
    }
}
