package com.breakinblocks.aeroportals.net;

import com.breakinblocks.aeroportals.client.RiderHold;
import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.client.WarpSoundPlayer;
import com.breakinblocks.aeroportals.client.WarpVisuals;
import com.breakinblocks.aeroportals.warp.WarpEffects;
import com.breakinblocks.aeroportals.warp.WarpSounds.Cue;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Optional;
import java.util.UUID;

@EventBusSubscriber(modid = AeroPortals.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class EffectPayloads {
    public static final int MAX_PART = 1 << 19;

    private EffectPayloads() {}

    public enum Stage {
        DEPART,
        ARRIVE,
        CANCEL
    }

    public enum TunnelAction {
        ENTER,
        ARRIVED
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(OpenPortal.TYPE, OpenPortal.STREAM_CODEC, OpenPortal::handle);
        registrar.playToClient(PortalStage.TYPE, PortalStage.STREAM_CODEC, PortalStage::handle);
        registrar.playToClient(Tunnel.TYPE, Tunnel.STREAM_CODEC, Tunnel::handle);
        registrar.playToClient(ViewPart.TYPE, ViewPart.STREAM_CODEC, ViewPart::handle);
        registrar.playToClient(PlayCue.TYPE, PlayCue.STREAM_CODEC, PlayCue::handle);
        registrar.playToClient(HoldRider.TYPE, HoldRider.STREAM_CODEC, HoldRider::handle);
        registrar.playToServer(RequestView.TYPE, RequestView.STREAM_CODEC, RequestView::handle);
    }

    private static void writeVec(RegistryFriendlyByteBuf buffer, Vec3 vec) {
        buffer.writeDouble(vec.x);
        buffer.writeDouble(vec.y);
        buffer.writeDouble(vec.z);
    }

    private static Vec3 readVec(RegistryFriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public record PortalSounds(Optional<Cue> open, Optional<Cue> loop, Optional<Cue> close, Optional<Cue> arrive) {
        static final StreamCodec<FriendlyByteBuf, PortalSounds> STREAM_CODEC = StreamCodec.composite(
                Cue.OPTIONAL_STREAM_CODEC, PortalSounds::open, Cue.OPTIONAL_STREAM_CODEC, PortalSounds::loop,
                Cue.OPTIONAL_STREAM_CODEC, PortalSounds::close, Cue.OPTIONAL_STREAM_CODEC, PortalSounds::arrive, PortalSounds::new);
    }

    public record PlayCue(Cue cue, Vec3 at) implements CustomPacketPayload {
        public static final Type<PlayCue> TYPE = new Type<>(AeroPortals.id("play_cue"));
        static final StreamCodec<RegistryFriendlyByteBuf, PlayCue> STREAM_CODEC = StreamCodec.of((buffer, value) -> {
            Cue.STREAM_CODEC.encode(buffer, value.cue);
            writeVec(buffer, value.at);
        }, buffer -> new PlayCue(Cue.STREAM_CODEC.decode(buffer), readVec(buffer)));

        @Override
        public Type<PlayCue> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            WarpSoundPlayer.once(this.cue, this.at);
        }
    }

    public record OpenPortal(int id, boolean exit, boolean aboard, ResourceKey<Level> dimension, UUID ship, Vec3 anchor, Vec3 centre,
                             Vec3 facing, float halfWidth, float halfHeight, float travel, int ticks, Vec3 shift,
                             ResourceLocation style, PortalSounds sounds) implements CustomPacketPayload {
        public static final Type<OpenPortal> TYPE = new Type<>(AeroPortals.id("open_portal"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenPortal> STREAM_CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeVarInt(value.id);
            buffer.writeBoolean(value.exit);
            buffer.writeBoolean(value.aboard);
            buffer.writeResourceKey(value.dimension);
            buffer.writeUUID(value.ship);
            writeVec(buffer, value.anchor);
            writeVec(buffer, value.centre);
            writeVec(buffer, value.facing);
            buffer.writeFloat(value.halfWidth);
            buffer.writeFloat(value.halfHeight);
            buffer.writeFloat(value.travel);
            buffer.writeVarInt(value.ticks);
            writeVec(buffer, value.shift);
            buffer.writeResourceLocation(value.style);
            PortalSounds.STREAM_CODEC.encode(buffer, value.sounds);
        }, buffer -> new OpenPortal(buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readResourceKey(Registries.DIMENSION), buffer.readUUID(), readVec(buffer), readVec(buffer), readVec(buffer),
                buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt(), readVec(buffer),
                buffer.readResourceLocation(), PortalSounds.STREAM_CODEC.decode(buffer)));

        @Override
        public Type<OpenPortal> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            WarpVisuals.open(this);
        }
    }

    public record PortalStage(int id, Stage stage, Vec3 centre) implements CustomPacketPayload {
        public static final Type<PortalStage> TYPE = new Type<>(AeroPortals.id("portal_stage"));
        static final StreamCodec<RegistryFriendlyByteBuf, PortalStage> STREAM_CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeVarInt(value.id);
            buffer.writeEnum(value.stage);
            writeVec(buffer, value.centre);
        }, buffer -> new PortalStage(buffer.readVarInt(), buffer.readEnum(Stage.class), readVec(buffer)));

        @Override
        public Type<PortalStage> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            WarpVisuals.stage(this);
        }
    }

    public record Tunnel(TunnelAction action, ResourceLocation style, Optional<Cue> sound) implements CustomPacketPayload {
        public static final Type<Tunnel> TYPE = new Type<>(AeroPortals.id("tunnel"));
        static final StreamCodec<RegistryFriendlyByteBuf, Tunnel> STREAM_CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeEnum(value.action);
            buffer.writeResourceLocation(value.style);
            Cue.OPTIONAL_STREAM_CODEC.encode(buffer, value.sound);
        }, buffer -> new Tunnel(buffer.readEnum(TunnelAction.class), buffer.readResourceLocation(), Cue.OPTIONAL_STREAM_CODEC.decode(buffer)));

        @Override
        public Type<Tunnel> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            WarpVisuals.tunnel(this);
        }
    }

    public record ViewPart(int id, int offset, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<ViewPart> TYPE = new Type<>(AeroPortals.id("portal_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, ViewPart> STREAM_CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeVarInt(value.id);
            buffer.writeVarInt(value.offset);
            buffer.writeVarInt(value.total);
            buffer.writeByteArray(value.data);
        }, buffer -> new ViewPart(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readByteArray(MAX_PART)));

        @Override
        public Type<ViewPart> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            WarpVisuals.viewPart(this);
        }
    }

    public record HoldRider(UUID ship, Vec3 spot) implements CustomPacketPayload {
        public static final Type<HoldRider> TYPE = new Type<>(AeroPortals.id("hold_rider"));
        static final StreamCodec<RegistryFriendlyByteBuf, HoldRider> STREAM_CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeUUID(value.ship);
            writeVec(buffer, value.spot);
        }, buffer -> new HoldRider(buffer.readUUID(), readVec(buffer)));

        @Override
        public Type<HoldRider> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            RiderHold.start(this.ship, this.spot);
        }
    }

    public record RequestView(int id) implements CustomPacketPayload {
        public static final Type<RequestView> TYPE = new Type<>(AeroPortals.id("request_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, RequestView> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, RequestView::id, RequestView::new);

        @Override
        public Type<RequestView> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player) WarpEffects.requestView(player, this.id);
        }
    }
}
