package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;

/**
 * The small explosion a part makes when it is destroyed. Size follows the type (fuel and ammunition blow harder) and
 * grows one step for large parts. Tracks and wheels just come off, a hull's own death is SBW's, gas cells tear, and
 * control surfaces snap, turrets and guns are knocked off: those make none.
 */
public final class PartExplosion {
    public static final int NONE = 0, MINI = 1, SMALL = 2, MEDIUM = 3;
    /** Box volume (blocks³) above which a part's explosion is one step bigger. */
    private static final double LARGE_VOLUME = 12.0;

    private PartExplosion() {
    }

    public static int tier(PartType type, Obb box) {
        int base = switch (type) {
            // A turret or gun is knocked off rather than blown up: SBW's explosion helpers add vanilla explosion puffs
            case TRACK_LEFT, TRACK_RIGHT, WHEEL, BODY, GAS_CELL, CONTROL_SURFACE, TURRET_RING, MAIN_GUN -> NONE;
            case ENGINE, FUEL_TANK -> SMALL;
            case AMMO_RACK -> MEDIUM;
            default -> MINI;
        };
        if (base == NONE) return NONE;
        double volume = 8 * box.hx * box.hy * box.hz;
        return Math.min(MEDIUM, volume > LARGE_VOLUME ? base + 1 : base);
    }
}
