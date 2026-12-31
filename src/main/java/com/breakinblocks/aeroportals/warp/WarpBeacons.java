package com.breakinblocks.aeroportals.warp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WarpBeacons extends SavedData {
    private static final String FILE = "aeroportals_beacons";
    private static final Factory<WarpBeacons> FACTORY = new Factory<>(WarpBeacons::new, WarpBeacons::load);

    public record Beacon(UUID id, String name, UUID owner, boolean open, ResourceKey<Level> dimension, BlockPos pos) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Beacon> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Beacon::id,
                ByteBufCodecs.STRING_UTF8, Beacon::name,
                UUIDUtil.STREAM_CODEC, Beacon::owner,
                ByteBufCodecs.BOOL, Beacon::open,
                ResourceKey.streamCodec(Registries.DIMENSION), Beacon::dimension,
                BlockPos.STREAM_CODEC, Beacon::pos,
                Beacon::new);

        public boolean usableBy(UUID player) {
            return this.open || this.owner.equals(player);
        }
    }

    private final Map<UUID, Beacon> beacons = new LinkedHashMap<>();

    public static WarpBeacons get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    public Beacon find(UUID id) {
        return id == null ? null : this.beacons.get(id);
    }

    public void put(Beacon beacon) {
        if (!beacon.equals(this.beacons.put(beacon.id(), beacon))) setDirty();
    }

    public void remove(UUID id, ResourceKey<Level> dimension, BlockPos pos) {
        Beacon known = this.beacons.get(id);
        if (known == null || !known.dimension().equals(dimension) || !known.pos().equals(pos)) return;
        this.beacons.remove(id);
        setDirty();
    }

    public List<Beacon> usableBy(UUID player) {
        return this.beacons.values().stream()
                .filter(beacon -> beacon.usableBy(player))
                .sorted(Comparator.comparing(Beacon::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Beacon::id))
                .toList();
    }

    private static WarpBeacons load(CompoundTag tag, HolderLookup.Provider registries) {
        WarpBeacons data = new WarpBeacons();
        for (Tag entry : tag.getList("beacons", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) entry;
            ResourceLocation dimension = ResourceLocation.tryParse(saved.getString("dimension"));
            if (dimension == null || !saved.hasUUID("id") || !saved.hasUUID("owner")) continue;
            UUID id = saved.getUUID("id");
            data.beacons.put(id, new Beacon(id, saved.getString("name"), saved.getUUID("owner"), saved.getBoolean("open"),
                    ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(saved.getLong("pos"))));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Beacon beacon : this.beacons.values()) {
            CompoundTag saved = new CompoundTag();
            saved.putUUID("id", beacon.id());
            saved.putString("name", beacon.name());
            saved.putUUID("owner", beacon.owner());
            saved.putBoolean("open", beacon.open());
            saved.putString("dimension", beacon.dimension().location().toString());
            saved.putLong("pos", beacon.pos().asLong());
            list.add(saved);
        }
        tag.put("beacons", list);
        return tag;
    }
}
