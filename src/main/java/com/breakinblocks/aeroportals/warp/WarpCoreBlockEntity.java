package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.registry.ModBlockEntities;
import com.breakinblocks.aeroportals.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class WarpCoreBlockEntity extends BlockEntity implements WarpCoreHolder, Clearable {
    private final WarpDrive drive;

    public WarpCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CORE.get(), pos, state);
        this.drive = new WarpDrive(this, this, ((WarpCoreBlock) state.getBlock()).tier());
    }

    @Override
    public WarpDrive drive() {
        return this.drive;
    }

    @Override
    public boolean usesRotation() {
        return false;
    }

    @Override
    public float rotationSpeed() {
        return 0;
    }

    @Override
    public void rotationDemandChanged() {}

    @Override
    public void detachRotation() {}

    @Override
    public void syncDrive() {
        if (this.level != null) this.level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 2);
    }

    @Override
    public void clearContent() {
        this.drive.clearContents();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        this.drive.save(tag, registries, false);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.drive.load(tag, registries, this.level != null && this.level.isClientSide);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        this.drive.save(tag, registries, true);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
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
}
