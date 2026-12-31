package com.breakinblocks.aeroportals.net;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.client.WarpClientScreens;
import com.breakinblocks.aeroportals.warp.DimensionArtifacts;
import com.breakinblocks.aeroportals.warp.DriveStatus;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import com.breakinblocks.aeroportals.warp.WarpDriveMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

@EventBusSubscriber(modid = AeroPortals.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class WarpPayloads {
    public static final UUID NO_BEACON = new UUID(0, 0);

    private WarpPayloads() {}

    public enum Action {
        SELECT,
        CHARGE,
        JUMP,
        CANCEL;

        static final StreamCodec<RegistryFriendlyByteBuf, Action> STREAM_CODEC =
                StreamCodec.of(RegistryFriendlyByteBuf::writeEnum, buffer -> buffer.readEnum(Action.class));
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(Status.TYPE, Status.STREAM_CODEC, Status::handle);
        registrar.playToClient(OpenBeacon.TYPE, OpenBeacon.STREAM_CODEC, OpenBeacon::handle);
        registrar.playToClient(DimensionArtifacts.Sync.TYPE, DimensionArtifacts.Sync.STREAM_CODEC, DimensionArtifacts.Sync::handle);
        registrar.playToServer(DriveAction.TYPE, DriveAction.STREAM_CODEC, DriveAction::handle);
        registrar.playToServer(EditBeacon.TYPE, EditBeacon.STREAM_CODEC, EditBeacon::handle);
    }

    public record Status(int containerId, DriveStatus status) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(AeroPortals.id("drive_status"));
        static final StreamCodec<RegistryFriendlyByteBuf, Status> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Status::containerId, DriveStatus.STREAM_CODEC, Status::status, Status::new);

        @Override
        public Type<Status> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            if (context.player().containerMenu instanceof WarpDriveMenu menu && menu.containerId == this.containerId) menu.receive(this.status);
        }
    }

    public record DriveAction(int containerId, Action action, UUID beacon) implements CustomPacketPayload {
        public static final Type<DriveAction> TYPE = new Type<>(AeroPortals.id("drive_action"));
        static final StreamCodec<RegistryFriendlyByteBuf, DriveAction> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, DriveAction::containerId, Action.STREAM_CODEC, DriveAction::action,
                UUIDUtil.STREAM_CODEC, DriveAction::beacon, DriveAction::new);

        @Override
        public Type<DriveAction> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof WarpDriveMenu menu
                    && menu.containerId == this.containerId) {
                menu.act(player, this.action, this.beacon);
            }
        }
    }

    public record OpenBeacon(BlockPos pos, String name, boolean open, boolean editable) implements CustomPacketPayload {
        public static final Type<OpenBeacon> TYPE = new Type<>(AeroPortals.id("open_beacon"));
        static final StreamCodec<RegistryFriendlyByteBuf, OpenBeacon> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenBeacon::pos, ByteBufCodecs.STRING_UTF8, OpenBeacon::name,
                ByteBufCodecs.BOOL, OpenBeacon::open, ByteBufCodecs.BOOL, OpenBeacon::editable, OpenBeacon::new);

        @Override
        public Type<OpenBeacon> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            WarpClientScreens.openBeacon(this);
        }
    }

    public record EditBeacon(BlockPos pos, String name, boolean open) implements CustomPacketPayload {
        public static final Type<EditBeacon> TYPE = new Type<>(AeroPortals.id("edit_beacon"));
        static final StreamCodec<RegistryFriendlyByteBuf, EditBeacon> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, EditBeacon::pos, ByteBufCodecs.stringUtf8(WarpBeaconBlockEntity.MAX_NAME), EditBeacon::name,
                ByteBufCodecs.BOOL, EditBeacon::open, EditBeacon::new);

        @Override
        public Type<EditBeacon> type() {
            return TYPE;
        }

        private void handle(IPayloadContext context) {
            if (context.player() instanceof ServerPlayer player && player.canInteractWithBlock(this.pos, 4.0)
                    && player.serverLevel().getBlockEntity(this.pos) instanceof WarpBeaconBlockEntity beacon) {
                beacon.edit(player, this.name, this.open);
            }
        }
    }
}
