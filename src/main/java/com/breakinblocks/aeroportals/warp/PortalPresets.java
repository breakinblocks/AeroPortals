package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class PortalPresets extends SimpleJsonResourceReloadListener {
    public static final ResourceLocation DEFAULT_STYLE = AeroPortals.id("clockwork_iris");
    public static final Look DEFAULT = new Look(DEFAULT_STYLE, DEFAULT_STYLE);

    public record Look(ResourceLocation style, ResourceLocation sounds) {}

    public record Preset(ResourceLocation to, Optional<ResourceLocation> from, ResourceLocation style,
                         Optional<ResourceLocation> sounds, int priority) {
        public static final Codec<Preset> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("to").forGetter(Preset::to),
                ResourceLocation.CODEC.optionalFieldOf("from").forGetter(Preset::from),
                ResourceLocation.CODEC.fieldOf("style").forGetter(Preset::style),
                ResourceLocation.CODEC.optionalFieldOf("sounds").forGetter(Preset::sounds),
                Codec.INT.optionalFieldOf("priority", 0).forGetter(Preset::priority)
        ).apply(instance, Preset::new));

        Look look() {
            return new Look(this.style, this.sounds.orElse(this.style));
        }
    }

    private record Entry(ResourceLocation id, Preset preset) {}

    private static volatile List<Entry> entries = List.of();

    private PortalPresets() {
        super(new Gson(), "aeroportals/portal_presets");
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new PortalPresets());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        List<Entry> loaded = new ArrayList<>();
        files.forEach((id, json) -> Preset.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(error -> AeroPortals.LOGGER.error("[AeroPortals] portal preset {} was skipped: {}", id, error))
                .ifPresent(preset -> loaded.add(new Entry(id, preset))));
        entries = sort(loaded);
    }

    private static List<Entry> sort(List<Entry> loaded) {
        loaded.sort(Comparator.<Entry>comparingInt(entry -> entry.preset().from().isPresent() ? 0 : 1)
                .thenComparing(entry -> entry.preset().priority(), Comparator.reverseOrder())
                .thenComparing(Entry::id));
        for (int i = 0; i < loaded.size(); i++) {
            Preset a = loaded.get(i).preset();
            for (int j = i + 1; j < loaded.size(); j++) {
                Preset b = loaded.get(j).preset();
                if (a.to().equals(b.to()) && a.from().equals(b.from()) && a.priority() == b.priority()) {
                    AeroPortals.LOGGER.warn("[AeroPortals] portal presets {} and {} match the same trip, using {}. Set priority to choose.",
                            loaded.get(i).id(), loaded.get(j).id(), loaded.get(i).id());
                }
            }
        }
        return List.copyOf(loaded);
    }

    public static Look find(ResourceLocation from, ResourceLocation to) {
        return find(entries, from, to);
    }

    public static Look choose(Map<ResourceLocation, Preset> presets, ResourceLocation from, ResourceLocation to) {
        List<Entry> list = new ArrayList<>();
        presets.forEach((id, preset) -> list.add(new Entry(id, preset)));
        return find(sort(list), from, to);
    }

    private static Look find(List<Entry> list, ResourceLocation from, ResourceLocation to) {
        for (Entry entry : list) {
            Preset preset = entry.preset();
            if (preset.to().equals(to) && (preset.from().isEmpty() || preset.from().get().equals(from))) return preset.look();
        }
        return DEFAULT;
    }
}
