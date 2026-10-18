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

    private TurretFlight() {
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
