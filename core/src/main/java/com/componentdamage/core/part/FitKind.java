package com.componentdamage.core.part;

import com.componentdamage.core.definition.PartDefinition;

/**
 * What a fitting replaces, which decides how long the player holds right-click: light parts go on quickly, heavy ones
 * take longer. Default times are in seconds and can be changed in the server config ({@code repair.fit_seconds}).
 */
public enum FitKind {
    SMALL_PROPELLER("small_propeller", "propeller", 3.0),
    WHEEL("wheel", "wheel", 4.0),
    SMALL_ENGINE("small_engine", "engine", 5.0),
    LARGE_PROPELLER("large_propeller", "propeller", 6.0),
    TRACK("track", "track", 7.0),
    ENGINE("engine", "engine", 8.0);

    /** Config key. */
    public final String key;
    /** Message key part ({@code message.<mod>.<label>_fitting}). */
    public final String label;
    public final double defaultSeconds;

    FitKind(String key, String label, double defaultSeconds) {
        this.key = key;
        this.label = label;
        this.defaultSeconds = defaultSeconds;
    }

    public static FitKind of(PartDefinition d) {
        PartType t = d.type();
        if (t.isTrack()) return TRACK;
        if (t == PartType.WHEEL) return WHEEL;
        if (t == PartType.ENGINE) return d.isSmallEngine() ? SMALL_ENGINE : ENGINE;
        if (t == PartType.MAIN_ROTOR || t == PartType.LIFT_FAN || d.isLargePropeller()) return LARGE_PROPELLER;
        return SMALL_PROPELLER;
    }

    /** Hold time in ticks for {@code seconds}, at least one tick. */
    public static int ticks(double seconds) {
        return Math.max(1, (int) Math.round(seconds * 20));
    }
}
