package com.breakinblocks.aeroportals.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class AeroPortalsClientConfig {
    public enum ViewQuality {
        OFF,
        LOW,
        HIGH
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<ViewQuality> DESTINATION_VIEW;
    public static final ModConfigSpec.BooleanValue REDUCED_MOTION;
    public static final ModConfigSpec.DoubleValue CAMERA_SHAKE;
    public static final ModConfigSpec.DoubleValue FLASH_STRENGTH;
    public static final ModConfigSpec.DoubleValue PARTICLES;
    public static final ModConfigSpec.BooleanValue TUNNEL_SOUND;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("portal_effects");
        DESTINATION_VIEW = builder
                .comment("Quality of the view through portals that show the other side. LOW draws it at half size.")
                .defineEnum("destination_view", ViewQuality.HIGH);
        REDUCED_MOTION = builder
                .comment("Replace the moving tunnel with a still fade, and turn off camera shake.")
                .define("reduced_motion", false);
        CAMERA_SHAKE = builder
                .comment("How much the camera shakes on leaving and arriving. 0 turns it off.")
                .defineInRange("camera_shake", 1.0, 0.0, 2.0);
        FLASH_STRENGTH = builder
                .comment("Brightness of the light at the end of the tunnel. 0 turns it off.")
                .defineInRange("flash_strength", 1.0, 0.0, 1.0);
        PARTICLES = builder
                .comment("How many sparks and glyphs are drawn. 0 turns them off.")
                .defineInRange("particles", 1.0, 0.0, 1.0);
        TUNNEL_SOUND = builder
                .comment("Play a sound inside the tunnel.")
                .define("tunnel_sound", true);
        builder.pop();
        SPEC = builder.build();
    }

    private AeroPortalsClientConfig() {}
}
