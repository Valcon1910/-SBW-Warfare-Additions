package com.warfareadditions.core.config;

/**
 * Client-only visual settings.
 */
public interface WAClientConfig {

    enum HudAnchor { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    /** 0..2 multiplier on particle counts (on top of the vanilla Particles setting). */
    double effectIntensity();

    /** Effects of vehicles farther than this (blocks) are not spawned. */
    double effectRenderDistance();

    /** Hard cap on particles spawned per vehicle per tick. */
    int maxParticlesPerVehicleTick();

    boolean hudEnabled();

    HudAnchor hudAnchor();

    int hudOffsetX();

    int hudOffsetY();

    /** Height in GUI pixels of the damage display in the part panel. */
    int displaySize();

    /** Size in GUI pixels of the damage display in SBW's land vehicle gunner view (where SBW's tank icon was). */
    int gunnerDisplaySize();

    boolean debugRender();

    boolean cameraShake();

    final class Holder {
        private static volatile WAClientConfig instance = Defaults.INSTANCE;

        private Holder() {
        }
    }

    static WAClientConfig get() {
        return Holder.instance;
    }

    static void install(WAClientConfig config) {
        Holder.instance = config;
    }

    final class Defaults implements WAClientConfig {
        public static final Defaults INSTANCE = new Defaults();
        public static final double EFFECT_INTENSITY = 1.0;
        public static final double EFFECT_DISTANCE = 96.0;
        public static final int MAX_PARTICLES = 12;
        public static final int HUD_X = 6;
        public static final int HUD_Y = 80;
        public static final int DISPLAY_SIZE = 144;
        public static final int GUNNER_DISPLAY_SIZE = 64;

        private Defaults() {
        }

        @Override public double effectIntensity() { return EFFECT_INTENSITY; }
        @Override public double effectRenderDistance() { return EFFECT_DISTANCE; }
        @Override public int maxParticlesPerVehicleTick() { return MAX_PARTICLES; }
        @Override public boolean hudEnabled() { return true; }
        @Override public HudAnchor hudAnchor() { return HudAnchor.TOP_RIGHT; }
        @Override public int hudOffsetX() { return HUD_X; }
        @Override public int hudOffsetY() { return HUD_Y; }
        @Override public int displaySize() { return DISPLAY_SIZE; }
        @Override public int gunnerDisplaySize() { return GUNNER_DISPLAY_SIZE; }
        @Override public boolean debugRender() { return false; }
        @Override public boolean cameraShake() { return true; }
    }
}
