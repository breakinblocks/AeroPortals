package com.breakinblocks.aeroportals.registry;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    static final DeferredRegister<DataComponentType<?>> TYPES =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, AeroPortals.MOD_ID);

    public record StoredPower(int fuel, int energy) {
        static final Codec<StoredPower> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("fuel", 0).forGetter(StoredPower::fuel),
                Codec.INT.optionalFieldOf("energy", 0).forGetter(StoredPower::energy)
        ).apply(instance, StoredPower::new));
        static final StreamCodec<ByteBuf, StoredPower> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, StoredPower::fuel, ByteBufCodecs.VAR_INT, StoredPower::energy, StoredPower::new);
    }

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<StoredPower>> STORED_POWER =
            TYPES.register("stored_power", () -> DataComponentType.<StoredPower>builder()
                    .persistent(StoredPower.CODEC).networkSynchronized(StoredPower.STREAM_CODEC).build());

    private ModDataComponents() {}

    public static void write(WarpDrive drive, DataComponentMap.Builder components) {
        if (drive.fuel() > 0 || drive.energy() > 0) components.set(STORED_POWER.get(), new StoredPower(drive.fuel(), drive.energy()));
    }

    public static void read(WarpDrive drive, StoredPower stored) {
        if (stored != null) drive.setStored(stored.fuel(), stored.energy());
    }
}
