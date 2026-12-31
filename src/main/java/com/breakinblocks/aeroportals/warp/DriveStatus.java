package com.breakinblocks.aeroportals.warp;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record DriveStatus(WarpDrive.State state, float progress, int timer, int fuel, int fuelCapacity, int energy,
                          int energyCapacity, int artifactSlots, Optional<UUID> target, Optional<Component> notice,
                          List<Row> rows, List<WarpBeacons.Beacon> beacons) {
    public record Row(Component text, boolean met) {
        static final StreamCodec<RegistryFriendlyByteBuf, Row> STREAM_CODEC = StreamCodec.composite(
                ComponentSerialization.STREAM_CODEC, Row::text, ByteBufCodecs.BOOL, Row::met, Row::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Row>> ROWS = Row.STREAM_CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<WarpBeacons.Beacon>> BEACONS =
            WarpBeacons.Beacon.STREAM_CODEC.apply(ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, DriveStatus> STREAM_CODEC = StreamCodec.of(DriveStatus::write, DriveStatus::read);

    private static void write(RegistryFriendlyByteBuf buffer, DriveStatus status) {
        buffer.writeEnum(status.state);
        buffer.writeFloat(status.progress);
        buffer.writeVarInt(status.timer);
        buffer.writeVarInt(status.fuel);
        buffer.writeVarInt(status.fuelCapacity);
        buffer.writeVarInt(status.energy);
        buffer.writeVarInt(status.energyCapacity);
        buffer.writeVarInt(status.artifactSlots);
        ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buffer, status.target);
        ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buffer, status.notice);
        ROWS.encode(buffer, status.rows);
        BEACONS.encode(buffer, status.beacons);
    }

    private static DriveStatus read(RegistryFriendlyByteBuf buffer) {
        return new DriveStatus(buffer.readEnum(WarpDrive.State.class), buffer.readFloat(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buffer),
                ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buffer), ROWS.decode(buffer), BEACONS.decode(buffer));
    }
}
