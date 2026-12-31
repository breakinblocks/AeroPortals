package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.WithConditions;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class DimensionArtifacts extends SimpleJsonResourceReloadListener {
    public enum Use implements StringRepresentable {
        KEEP,
        DAMAGE,
        CONSUME;

        static final Codec<Use> CODEC = StringRepresentable.fromEnum(Use::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Rule(List<ResourceLocation> to, Optional<ResourceLocation> from, Ingredient artifact, Use use, int amount) {
        private static final Codec<List<ResourceLocation>> DIMENSIONS = Codec.either(ResourceLocation.CODEC, ExtraCodecs.nonEmptyList(ResourceLocation.CODEC.listOf()))
                .xmap(either -> either.map(List::of, list -> list), list -> list.size() == 1 ? Either.left(list.getFirst()) : Either.right(list));
        public static final Codec<Rule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                DIMENSIONS.fieldOf("to").forGetter(Rule::to),
                ResourceLocation.CODEC.optionalFieldOf("from").forGetter(Rule::from),
                Ingredient.CODEC_NONEMPTY.fieldOf("artifact").forGetter(Rule::artifact),
                Use.CODEC.optionalFieldOf("use", Use.KEEP).forGetter(Rule::use),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("amount", 1).forGetter(Rule::amount)
        ).apply(instance, Rule::new));
        private static final Codec<Optional<WithConditions<Rule>>> CONDITIONAL = ConditionalOps.createConditionalCodecWithConditions(CODEC);
        static final StreamCodec<RegistryFriendlyByteBuf, Rule> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), Rule::to,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Rule::from,
                Ingredient.CONTENTS_STREAM_CODEC, Rule::artifact,
                ByteBufCodecs.idMapper(id -> Use.values()[id], Use::ordinal), Rule::use,
                ByteBufCodecs.VAR_INT, Rule::amount,
                Rule::new);

        public boolean covers(ResourceLocation source, ResourceLocation destination) {
            return this.to.contains(destination) && (this.from.isEmpty() || this.from.get().equals(source));
        }
    }

    public record Choice(int slot, Rule rule) {}

    private static volatile List<Rule> rules = List.of();
    private static volatile List<Rule> received = List.of();

    private DimensionArtifacts() {
        super(new Gson(), "aeroportals/dimension_artifacts");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        DynamicOps<JsonElement> ops = makeConditionalOps();
        List<Rule> loaded = new ArrayList<>();
        files.entrySet().stream().sorted(Comparator.comparing(Map.Entry::getKey)).forEach(file -> Rule.CONDITIONAL.parse(ops, file.getValue())
                .resultOrPartial(error -> AeroPortals.LOGGER.error("[AeroPortals] dimension artifact {} was skipped: {}", file.getKey(), error))
                .flatMap(found -> found)
                .ifPresent(found -> loaded.add(found.carrier())));
        rules = List.copyOf(loaded);
    }

    public static List<Rule> rules() {
        return rules;
    }

    public static List<Rule> receivedRules() {
        return received;
    }

    public static void replace(List<Rule> replacement) {
        rules = List.copyOf(replacement);
    }

    public static List<Rule> matching(ResourceLocation from, ResourceLocation to) {
        return rules.stream().filter(rule -> rule.covers(from, to)).toList();
    }

    public static Optional<Choice> choose(List<Rule> matching, IItemHandler held, int slots) {
        for (int slot = 0; slot < Math.min(slots, held.getSlots()); slot++) {
            ItemStack stack = held.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            for (Rule rule : matching) {
                if (rule.artifact().test(stack)) return Optional.of(new Choice(slot, rule));
            }
        }
        return Optional.empty();
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new DimensionArtifacts());
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        Sync sync = new Sync(rules);
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, sync));
    }

    public record Sync(List<Rule> rules) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(AeroPortals.id("dimension_artifacts"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> STREAM_CODEC =
                Rule.STREAM_CODEC.apply(ByteBufCodecs.list()).map(Sync::new, Sync::rules);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }

        public void handle(IPayloadContext context) {
            received = List.copyOf(this.rules);
        }
    }
}
