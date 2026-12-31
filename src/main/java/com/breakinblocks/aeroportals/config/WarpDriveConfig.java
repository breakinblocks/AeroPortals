package com.breakinblocks.aeroportals.config;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class WarpDriveConfig {
    public final ModConfigSpec.BooleanValue enabled;
    public final ModConfigSpec.BooleanValue allowSameDimension;
    public final ModConfigSpec.BooleanValue rotationEnabled;
    public final ModConfigSpec.DoubleValue minRpm;
    public final ModConfigSpec.DoubleValue baseStress;
    public final ModConfigSpec.DoubleValue stressPerThousandMass;
    public final ModConfigSpec.BooleanValue feEnabled;
    public final ModConfigSpec.IntValue feCostPerLoad;
    public final ModConfigSpec.IntValue feCapacity;
    public final ModConfigSpec.IntValue feMaxInput;
    public final ModConfigSpec.BooleanValue fuelEnabled;
    public final ModConfigSpec.IntValue fuelPerLoad;
    public final ModConfigSpec.IntValue fuelCapacity;
    public final ModConfigSpec.DoubleValue distanceReference;
    public final ModConfigSpec.DoubleValue dimensionMultiplier;
    public final ModConfigSpec.IntValue chargeTicks;
    public final ModConfigSpec.IntValue countdownTicks;
    public final ModConfigSpec.IntValue cooldownTicks;
    public final ModConfigSpec.IntValue maxDistance;
    public final ModConfigSpec.IntValue artifactSlots;
    public final ModConfigSpec.ConfigValue<String> defaultDisplayItem;
    public final ModConfigSpec.ConfigValue<List<? extends String>> blockedDimensions;

    WarpDriveConfig(ModConfigSpec.Builder builder, String name, boolean interdimensional) {
        builder.push(name);
        enabled = builder
                .comment("If false, this drive cannot be charged.")
                .define("enabled", true);
        allowSameDimension = interdimensional
                ? builder.comment("If true, this drive can also travel within one dimension, so it replaces the dimensional drive. If false, it only travels between dimensions.")
                        .define("allow_same_dimension", true)
                : null;

        builder.push("rotation");
        rotationEnabled = builder
                .comment("If true, the drive needs Create rotation to charge. Has no effect when Create is not installed.")
                .define("enabled", true);
        minRpm = builder
                .comment("Slowest rotation speed, in RPM, that charges the drive.")
                .defineInRange("min_rpm", 32.0, 1.0, 256.0);
        baseStress = builder
                .comment("Stress units per RPM the drive uses while charging, before ship mass is added.")
                .defineInRange("base_stress", 4.0, 0.0, 100000.0);
        stressPerThousandMass = builder
                .comment("Stress units per RPM added for every 1000 mass of ship.")
                .defineInRange("stress_per_1000_mass", 4.0, 0.0, 100000.0);
        builder.pop();

        builder.push("fe");
        feEnabled = builder
                .comment("If true, each trip costs FE.")
                .define("enabled", false);
        feCostPerLoad = builder
                .comment("FE used for each unit of load. Load is (0.5 + mass / 1000) * (1 + distance / distance_reference), then times dimension_multiplier when changing dimension.")
                .defineInRange("cost_per_load", 100_000, 0, Integer.MAX_VALUE);
        feCapacity = builder
                .comment("FE the drive can hold. A trip that costs more than this can never start.")
                .defineInRange("capacity", 5_000_000, 0, Integer.MAX_VALUE);
        feMaxInput = builder
                .comment("FE the drive accepts in one transfer.")
                .defineInRange("max_input", 50_000, 0, Integer.MAX_VALUE);
        builder.pop();

        builder.push("fuel");
        fuelEnabled = builder
                .comment("If true, each trip costs fuel. Fuel items and fluids are aeroportals:warp_fuel recipes, so datapacks can change them.")
                .define("enabled", true);
        fuelPerLoad = builder
                .comment("Fuel units used for each unit of load.")
                .defineInRange("units_per_load", 100, 0, Integer.MAX_VALUE);
        fuelCapacity = builder
                .comment("Fuel units the drive can hold. A trip that costs more than this can never start.")
                .defineInRange("capacity", 20_000, 0, Integer.MAX_VALUE);
        builder.pop();

        builder.push("cost");
        distanceReference = builder
                .comment("Distance in blocks that doubles the cost of a trip.")
                .defineInRange("distance_reference", 5000.0, 1.0, 1.0e9);
        dimensionMultiplier = builder
                .comment("Cost multiplier for trips to another dimension.")
                .defineInRange("dimension_multiplier", 1.5, 0.0, 1000.0);
        builder.pop();

        chargeTicks = builder
                .comment("Ticks to charge at 64 RPM. Faster rotation charges faster. Without rotation, charging always takes this long.")
                .defineInRange("charge_ticks", 1200, 1, 1_728_000);
        countdownTicks = builder
                .comment("Ticks between starting a jump and leaving.")
                .defineInRange("countdown_ticks", 100, 0, 24000);
        cooldownTicks = builder
                .comment("Ticks after arriving before the drive can charge again.")
                .defineInRange("cooldown_ticks", 1200, 0, 1_728_000);
        maxDistance = builder
                .comment("Longest trip in blocks, measured in the destination dimension. 0 means no limit.")
                .defineInRange("max_distance", 0, 0, Integer.MAX_VALUE);
        artifactSlots = builder
                .comment("How many artifact slots can be filled. Items already in a slot that is switched off can still be taken out.")
                .defineInRange("artifact_slots", 9, 0, 9);
        defaultDisplayItem = builder
                .comment("Item shown above a running drive when the trip uses no artifact. It is only a display and is never used up.")
                .define("default_display_item", "minecraft:ender_pearl",
                        entry -> entry instanceof String s && ResourceLocation.tryParse(s) != null);
        blockedDimensions = builder
                .comment("Dimensions this drive cannot travel to. Example: [\"minecraft:the_end\"]")
                .defineListAllowEmpty("blocked_dimensions", List.<String>of(), () -> "",
                        entry -> entry instanceof String s && ResourceLocation.tryParse(s) != null);
        builder.pop();
    }

    public boolean sameDimensionAllowed() {
        return allowSameDimension == null || allowSameDimension.get();
    }

    public boolean isBlocked(ResourceLocation dimension) {
        return blockedDimensions.get().contains(dimension.toString());
    }

    public Item displayItem() {
        ResourceLocation id = ResourceLocation.tryParse(defaultDisplayItem.get());
        Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR ? Items.ENDER_PEARL : item;
    }
}
