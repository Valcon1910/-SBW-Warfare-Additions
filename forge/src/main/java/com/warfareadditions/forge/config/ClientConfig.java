package com.warfareadditions.forge.config;

import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.config.WAClientConfig.Defaults;
import net.minecraftforge.common.ForgeConfigSpec;

/** Client visuals. File: {@code config/sbw_warfare_additions-client.toml}. */
public final class ClientConfig implements WAClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ClientConfig INSTANCE;

    private final ForgeConfigSpec.DoubleValue intensity;
    private final ForgeConfigSpec.DoubleValue distance;
    private final ForgeConfigSpec.IntValue maxParticles;
    private final ForgeConfigSpec.BooleanValue hud;
    private final ForgeConfigSpec.EnumValue<HudAnchor> anchor;
    private final ForgeConfigSpec.IntValue hudX;
    private final ForgeConfigSpec.IntValue hudY;
    private final ForgeConfigSpec.IntValue displaySize;
    private final ForgeConfigSpec.IntValue gunnerDisplaySize;
    private final ForgeConfigSpec.BooleanValue debug;
    private final ForgeConfigSpec.BooleanValue shake;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        INSTANCE = new ClientConfig(b);
        SPEC = b.build();
    }

    private ClientConfig(ForgeConfigSpec.Builder b) {
        b.push("effects");
        intensity = b.comment("Multiplier on part smoke/fire/spark particles (also scaled by the vanilla Particles setting)").defineInRange("effect_intensity", Defaults.EFFECT_INTENSITY, 0.0, 2.0);
        distance = b.comment("Part effects of vehicles farther away than this (blocks) are not spawned").defineInRange("effect_render_distance", Defaults.EFFECT_DISTANCE, 8.0, 512.0);
        maxParticles = b.comment("Maximum particles per vehicle per tick").defineInRange("max_particles_per_vehicle_tick", Defaults.MAX_PARTICLES, 0, 200);
        shake = b.comment("Camera shake for occupants of a vehicle with a damaged rotor or a sputtering engine").define("camera_shake", true);
        b.pop();
        b.push("hud");
        hud = b.comment("Show the part status panel while driving or gunning").define("hud_enabled", true);
        anchor = b.comment("Screen corner the panel is anchored to").defineEnum("hud_anchor", HudAnchor.TOP_RIGHT);
        hudX = b.defineInRange("hud_offset_x", Defaults.HUD_X, -4000, 4000);
        hudY = b.defineInRange("hud_offset_y", Defaults.HUD_Y, -4000, 4000);
        displaySize = b.comment("Height in pixels of the damage display (the vehicle seen from above) in the part panel; 0 hides it")
                .defineInRange("damage_display_size", Defaults.DISPLAY_SIZE, 0, 512);
        gunnerDisplaySize = b.comment("Size in pixels of the damage display in SBW's land vehicle gunner view, where it replaces SBW's tank icon; 0 hides it")
                .defineInRange("gunner_damage_display_size", Defaults.GUNNER_DISPLAY_SIZE, 0, 256);
        b.pop();
        b.push("debug");
        debug = b.comment("Draw every part hitbox in the world, coloured by state (also toggleable with a keybind, unbound by default)").define("debug_render", false);
        b.pop();
    }

    @Override public double effectIntensity() { return intensity.get(); }
    @Override public double effectRenderDistance() { return distance.get(); }
    @Override public int maxParticlesPerVehicleTick() { return maxParticles.get(); }
    @Override public boolean hudEnabled() { return hud.get(); }
    @Override public HudAnchor hudAnchor() { return anchor.get(); }
    @Override public int hudOffsetX() { return hudX.get(); }
    @Override public int hudOffsetY() { return hudY.get(); }
    @Override public int displaySize() { return displaySize.get(); }
    @Override public int gunnerDisplaySize() { return gunnerDisplaySize.get(); }
    @Override public boolean debugRender() { return debug.get(); }
    @Override public boolean cameraShake() { return shake.get(); }

    public void setDebugRender(boolean value) {
        debug.set(value);
    }
}
