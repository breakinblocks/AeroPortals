package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class WarpSounds extends SimpleJsonResourceReloadListener {
    private static final ResourceLocation DEFAULT_SET = AeroPortals.id("default");
    private static final float DEFAULT_RANGE = 48;

    public enum Phase implements StringRepresentable {
        CHARGE_LOOP,
        READY,
        COUNTDOWN,
        OPEN,
        PORTAL_LOOP,
        CLOSE,
        TUNNEL,
        ARRIVE,
        FIZZLE;

        static final Codec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Cue(ResourceLocation sound, float volume, float lowPitch, float highPitch, float range) {
        private static final Codec<List<Float>> PITCH = Codec.either(Codec.floatRange(0.1f, 4f), Codec.floatRange(0.1f, 4f).listOf(2, 2))
                .xmap(either -> either.map(one -> List.of(one, one), two -> two),
                        two -> two.get(0).equals(two.get(1)) ? Either.left(two.get(0)) : Either.right(two));
        static final Codec<Cue> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("sound").forGetter(Cue::sound),
                Codec.floatRange(0f, 4f).optionalFieldOf("volume", 1f).forGetter(Cue::volume),
                PITCH.optionalFieldOf("pitch", List.of(1f, 1f)).forGetter(cue -> List.of(cue.lowPitch, cue.highPitch)),
                Codec.floatRange(1f, 512f).optionalFieldOf("range", DEFAULT_RANGE).forGetter(Cue::range)
        ).apply(instance, (sound, volume, pitch, range) -> new Cue(sound, volume, pitch.get(0), pitch.get(1), range)));
        public static final StreamCodec<FriendlyByteBuf, Cue> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Cue::sound, ByteBufCodecs.FLOAT, Cue::volume, ByteBufCodecs.FLOAT, Cue::lowPitch,
                ByteBufCodecs.FLOAT, Cue::highPitch, ByteBufCodecs.FLOAT, Cue::range, Cue::new);
        public static final StreamCodec<FriendlyByteBuf, Optional<Cue>> OPTIONAL_STREAM_CODEC = ByteBufCodecs.optional(STREAM_CODEC);

        static Cue of(ResourceLocation sound) {
            return new Cue(sound, 1, 1, 1, DEFAULT_RANGE);
        }

        public float pitch(float amount) {
            return this.lowPitch + (this.highPitch - this.lowPitch) * amount;
        }
    }

    private static final Codec<Optional<Cue>> ENTRY = Codec.either(Codec.STRING, Cue.CODEC).comapFlatMap(
            either -> either.map(WarpSounds::named, cue -> DataResult.success(Optional.of(cue))),
            cue -> cue.<Either<String, Cue>>map(Either::right).orElseGet(() -> Either.left("none")));
    private static final Codec<Map<Phase, Optional<Cue>>> SET = Codec.unboundedMap(Phase.CODEC, ENTRY);

    private static volatile Map<ResourceLocation, Map<Phase, Optional<Cue>>> sets = Map.of();
    private static final Set<ResourceLocation> UNKNOWN = new HashSet<>();

    private WarpSounds() {
        super(new Gson(), "aeroportals/warp_sounds");
    }

    private static DataResult<Optional<Cue>> named(String text) {
        if (text.equals("none")) return DataResult.success(Optional.empty());
        return ResourceLocation.read(text).map(id -> Optional.of(Cue.of(id)));
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new WarpSounds());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, Map<Phase, Optional<Cue>>> loaded = new HashMap<>();
        files.forEach((id, json) -> SET.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(error -> AeroPortals.LOGGER.error("[AeroPortals] warp sound set {} was skipped: {}", id, error))
                .ifPresent(set -> loaded.put(id, set)));
        sets = Map.copyOf(loaded);
        UNKNOWN.clear();
    }

    public static Optional<Cue> find(ResourceLocation set, Phase phase) {
        Map<Phase, Optional<Cue>> own = sets.get(set);
        if (own == null && UNKNOWN.add(set)) {
            AeroPortals.LOGGER.warn("[AeroPortals] warp sound set {} does not exist, using {}", set, DEFAULT_SET);
        }
        if (own != null && own.containsKey(phase)) return own.get(phase);
        return sets.getOrDefault(DEFAULT_SET, Map.of()).getOrDefault(phase, Optional.empty());
    }
}
