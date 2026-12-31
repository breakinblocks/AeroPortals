package com.breakinblocks.aeroportals.prototype;

import com.breakinblocks.aeroportals.AeroPortals;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = AeroPortals.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class PrototypePayloads {
    private PrototypePayloads() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("aeroportals_prototype");
        registrar.playToClient(OpenPortal.TYPE, OpenPortal.CODEC, (payload, context) -> {
            if (FMLEnvironment.dist.isClient()) context.enqueueWork(() -> PrototypeClient.open(payload));
        });
        registrar.playToClient(ViewPart.TYPE, ViewPart.CODEC, (payload, context) -> {
            if (FMLEnvironment.dist.isClient()) context.enqueueWork(() -> PrototypeClient.viewPart(payload));
        });
        registrar.playToClient(ClientAction.TYPE, ClientAction.CODEC, (payload, context) -> {
            if (FMLEnvironment.dist.isClient()) context.enqueueWork(() -> PrototypeClient.action(payload));
        });
    }

    private static void writeVec(RegistryFriendlyByteBuf buffer, Vec3 vec) {
        buffer.writeDouble(vec.x);
        buffer.writeDouble(vec.y);
        buffer.writeDouble(vec.z);
    }

    private static Vec3 readVec(RegistryFriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public record OpenPortal(int id, ResourceKey<Level> dimension, Vec3 centre, Vec3 facing, float height, int life,
                             Vec3 viewShift) implements CustomPacketPayload {
        public static final Type<OpenPortal> TYPE = new Type<>(AeroPortals.id("prototype_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPortal> CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeVarInt(value.id);
            buffer.writeResourceKey(value.dimension);
            writeVec(buffer, value.centre);
            writeVec(buffer, value.facing);
            buffer.writeFloat(value.height);
            buffer.writeVarInt(value.life);
            writeVec(buffer, value.viewShift);
        }, buffer -> new OpenPortal(buffer.readVarInt(), buffer.readResourceKey(Registries.DIMENSION), readVec(buffer),
                readVec(buffer), buffer.readFloat(), buffer.readVarInt(), readVec(buffer)));

        @Override public Type<OpenPortal> type() { return TYPE; }
    }

    public record ViewPart(int id, int part, int parts, byte[] data) implements CustomPacketPayload {
        public static final Type<ViewPart> TYPE = new Type<>(AeroPortals.id("prototype_view"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ViewPart> CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeVarInt(value.id);
            buffer.writeVarInt(value.part);
            buffer.writeVarInt(value.parts);
            buffer.writeByteArray(value.data);
        }, buffer -> new ViewPart(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readByteArray()));

        @Override public Type<ViewPart> type() { return TYPE; }
    }

    public record ClientAction(String action, String text, int ticks) implements CustomPacketPayload {
        public static final Type<ClientAction> TYPE = new Type<>(AeroPortals.id("prototype_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClientAction> CODEC = StreamCodec.of((buffer, value) -> {
            buffer.writeUtf(value.action);
            buffer.writeUtf(value.text);
            buffer.writeVarInt(value.ticks);
        }, buffer -> new ClientAction(buffer.readUtf(), buffer.readUtf(), buffer.readVarInt()));

        @Override public Type<ClientAction> type() { return TYPE; }
    }
}
