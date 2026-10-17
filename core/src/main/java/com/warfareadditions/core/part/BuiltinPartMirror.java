package com.warfareadditions.core.part;

/**
 * Maps our parts onto SBW's five built-in part slots, so SBW's own vehicle damage display (the tank outline in its land
 * vehicle HUD) shows our part health. Each slot shows the worst (lowest) health fraction of the parts mapped to it;
 * a slot with no mapped part stays full.
 */
public final class BuiltinPartMirror {
    public static final int TURRET = 0;
    public static final int LEFT_WHEEL = 1;
    public static final int RIGHT_WHEEL = 2;
    public static final int MAIN_ENGINE = 3;
    public static final int SUB_ENGINE = 4;
    public static final int SLOTS = 5;

    private BuiltinPartMirror() {
    }

    /** Fills {@code out} (length {@link #SLOTS}) with health fractions in [0, 1]. */
    public static void compute(VehicleParts parts, float[] out) {
        for (int s = 0; s < SLOTS; s++) out[s] = 1f;
        for (int i = 0; i < parts.size(); i++) {
            int slot = slotOf(parts.part(i).type(), parts.part(i).effectiveSide());
            if (slot >= 0) out[slot] = Math.min(out[slot], Math.max(0f, parts.fraction(i)));
        }
    }

    public static int slotOf(PartType type, PartSide side) {
        return switch (type) {
            // Only the ring: SBW draws a red turret as "can't traverse", which a destroyed gun alone doesn't mean
            case TURRET_RING -> TURRET;
            case TRACK_LEFT -> LEFT_WHEEL;
            case TRACK_RIGHT -> RIGHT_WHEEL;
            case WHEEL -> side == PartSide.LEFT ? LEFT_WHEEL : side == PartSide.RIGHT ? RIGHT_WHEEL : -1;
            case ENGINE, MAIN_ROTOR, PROPELLER, LIFT_FAN -> MAIN_ENGINE;
            case TAIL_ROTOR -> SUB_ENGINE;
            default -> -1;
        };
    }
}
