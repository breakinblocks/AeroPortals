package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.net.WarpPayloads;
import com.breakinblocks.aeroportals.registry.ModBlockEntities;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public final class WarpBeaconBlockEntity extends BlockEntity {
    public enum Traffic {
        INCOMING,
        ARRIVED,
        CANCELLED
    }

    @FunctionalInterface
    public interface TrafficListener {
        void report(Traffic traffic, UUID ship, String shipName, double seconds);
    }

    public static final int MAX_NAME = 32;
    private static final int REFRESH_TICKS = 40;
    private static final UUID NOBODY = new UUID(0, 0);

    private UUID id = UUID.randomUUID();
    private UUID owner = NOBODY;
    private String name = "";
    private boolean open = true;
    private int age;
    private final List<TrafficListener> trafficListeners = new CopyOnWriteArrayList<>();

    public WarpBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BEACON.get(), pos, state);
    }

    public UUID id() {
        return this.id;
    }

    public void placedBy(LivingEntity placer, Component customName) {
        this.owner = placer == null ? NOBODY : placer.getUUID();
        if (customName != null) this.name = clean(customName.getString());
        setChanged();
        register();
    }

    public String publicName() {
        return this.open ? displayName() : null;
    }

    public boolean open() {
        return this.open;
    }

    public void addTrafficListener(TrafficListener listener) {
        this.trafficListeners.add(listener);
    }

    public void removeTrafficListener(TrafficListener listener) {
        this.trafficListeners.remove(listener);
    }

    void report(Traffic traffic, UUID ship, String shipName, double seconds) {
        this.trafficListeners.forEach(listener -> listener.report(traffic, ship, shipName, seconds));
    }

    void tick() {
        if (this.age++ % REFRESH_TICKS == 0) register();
    }

    private void register() {
        if (!(getLevel() instanceof ServerLevel level)) return;
        WarpBeacons beacons = WarpBeacons.get(level.getServer());
        if (Sable.HELPER.getContaining(level, getBlockPos()) != null) {
            beacons.remove(this.id, level.dimension(), getBlockPos());
            return;
        }
        WarpBeacons.Beacon known = beacons.find(this.id);
        if (known != null && (!known.pos().equals(getBlockPos()) || !known.dimension().equals(level.dimension()))) {
            this.id = UUID.randomUUID();
            setChanged();
        }
        beacons.put(new WarpBeacons.Beacon(this.id, displayName(), this.owner, this.open, level.dimension(), getBlockPos().immutable()));
    }

    void unregister() {
        if (getLevel() instanceof ServerLevel level) WarpBeacons.get(level.getServer()).remove(this.id, level.dimension(), getBlockPos());
    }

    private String displayName() {
        return this.name.isBlank() ? "Beacon " + getBlockPos().getX() + ", " + getBlockPos().getZ() : this.name;
    }

    private boolean canEdit(ServerPlayer player) {
        return this.owner.equals(player.getUUID()) || player.hasPermissions(2);
    }

    void show(ServerPlayer player) {
        if (!this.open && !canEdit(player)) {
            player.displayClientMessage(Component.translatable("message.aeroportals.beacon.private"), true);
            return;
        }
        PacketDistributor.sendToPlayer(player, new WarpPayloads.OpenBeacon(getBlockPos(), displayName(), this.open, canEdit(player)));
    }

    public void edit(ServerPlayer player, String newName, boolean nowOpen) {
        if (!canEdit(player)) return;
        this.name = clean(newName);
        this.open = nowOpen;
        setChanged();
        register();
    }

    private static String clean(String raw) {
        String filtered = StringUtil.filterText(raw).trim();
        return filtered.length() > MAX_NAME ? filtered.substring(0, MAX_NAME) : filtered;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putUUID("beacon_id", this.id);
        tag.putUUID("owner", this.owner);
        tag.putString("name", this.name);
        tag.putBoolean("open", this.open);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.hasUUID("beacon_id")) this.id = tag.getUUID("beacon_id");
        if (tag.hasUUID("owner")) this.owner = tag.getUUID("owner");
        this.name = tag.getString("name");
        this.open = !tag.contains("open") || tag.getBoolean("open");
    }
}
