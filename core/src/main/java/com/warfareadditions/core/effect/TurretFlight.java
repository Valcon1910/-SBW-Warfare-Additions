package com.warfareadditions.core.effect;

/**
 * The main turret flying off when its turret ring is destroyed: thrown up and to one side, tumbling over, landing
 * upside down beside the hull, then gone. Offsets are in model space (pixels, 16 per block) relative to the turret's
 * normal pose, so the renderers only add them to the turret bone.
 */
public final class TurretFlight {
    /** Launch speed up (blocks/tick), gravity (blocks/tick²) and how far below its seat the turret lands (blocks). */
    static final double LAUNCH_UP = 0.55, GRAVITY = 0.05, LAND_DROP = 1.2;
    /** Sideways and backwards drift (blocks/tick). */
    static final double SIDE = 0.12, BACK = 0.05;
    /** Ticks until it lands, then how long it lies beside the hull before it is gone. */
    public static final double LAND_TICKS = (LAUNCH_UP + Math.sqrt(LAUNCH_UP * LAUNCH_UP + 2 * GRAVITY * LAND_DROP)) / GRAVITY;
    public static final double REST_TICKS = 60;

    /** A landed turret wreck's health as a share of its ring's max health, and its hitbox limits (blocks). */
    public static final double WRECK_HEALTH = 1.0, WRECK_MIN_WIDTH = 0.8, WRECK_MAX_WIDTH = 4.5;

    private TurretFlight() {
    }

    /** Where the turret lands (offset in model pixels, as {@link #pose} gives at touchdown). */
    public static void landing(int seed, float[] out) {
        pose(LAND_TICKS, seed, out);
    }

    /** Hitbox width of a landed turret wreck from its ring box (full sizes, blocks). */
    public static double wreckWidth(double sizeX, double sizeZ) {
        return Math.max(WRECK_MIN_WIDTH, Math.min(WRECK_MAX_WIDTH, Math.max(sizeX, sizeZ)));
    }

    /** Hitbox height of a landed turret wreck of the given width. */
    public static double wreckHeight(double width) {
        return Math.max(0.6, Math.min(1.6, width * 0.4));
    }

    /**
     * Fills {@code out} with the turret's offset {x, y, z} (pixels), pitch and roll (radians) {@code age} ticks after
     * the ring was destroyed. {@code seed} picks the side it flies to. Returns false once the turret is gone.
     */
    public static boolean pose(double age, int seed, float[] out) {
        if (age >= LAND_TICKS + REST_TICKS) return false;
        double t = Math.max(0, Math.min(age, LAND_TICKS));
        double side = (seed & 1) == 0 ? 1 : -1;
        out[0] = (float) (side * SIDE * t * 16);
        out[1] = (float) ((LAUNCH_UP * t - GRAVITY * 0.5 * t * t) * 16);
        out[2] = (float) (-BACK * t * 16);
        double f = t / LAND_TICKS;
        out[3] = (float) (0.4 * f);
        out[4] = (float) (side * Math.PI * f);
        return true;
    }
}
