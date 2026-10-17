package com.warfareadditions.core.effect;

/**
 * Timeline and attitude math of the airship crash sequence: a chain of mid-air blasts, a short shudder, a nose-down
 * dive, then the impact. Pure functions of the crash tick so the driving client and the server compute the same
 * motion (the driving client is authoritative for the vehicle's position).
 */
public final class AirshipCrash {
    /** Ticks between the mid-air blasts. */
    public static final int BLAST_INTERVAL = 6;
    /** Shudder after the first blast before the nose drops. */
    public static final int HANG_TICKS = 30;
    /** Ticks from the end of the hang until the dive is at full strength. */
    public static final int DIVE_RAMP_TICKS = 60;
    /** Safety: the crash counts as an impact after this long even if nothing was hit (e.g. falling into the void). */
    public static final int MAX_FALL_TICKS = 1200;
    /** Fireballs at the impact site, one every {@link #IMPACT_BLAST_INTERVAL} ticks. */
    public static final int IMPACT_BLASTS = 3;
    public static final int IMPACT_BLAST_INTERVAL = 5;
    /** Ticks between the impact and the removal of the wreck (lets SBW's own death blast go off first). */
    public static final int REMOVE_DELAY = 30;

    /** Degrees per tick the nose drops toward the dive angle. */
    public static final float PITCH_RATE = 0.6f;
    /** Degrees per tick the roll moves toward its target. */
    public static final float ROLL_RATE = 1.0f;
    public static final float MAX_ROLL = 12f;
    public static final float SHUDDER_ROLL = 2.5f;
    /** Speed cap (blocks/tick) of the dive. */
    public static final double TERMINAL_SPEED = 1.6;

    private AirshipCrash() {
    }

    /** 0 during the hang, rising linearly to 1 over {@link #DIVE_RAMP_TICKS}. */
    public static float diveProgress(int tick) {
        return clamp((tick - HANG_TICKS) / (float) DIVE_RAMP_TICKS, 0f, 1f);
    }

    /** Whether a mid-air blast goes off this tick, for a sequence of {@code blasts} blasts. */
    public static boolean isBlastTick(int tick, int blasts) {
        return tick >= 0 && tick % BLAST_INTERVAL == 0 && tick / BLAST_INTERVAL < blasts;
    }

    /** Whether an impact fireball goes off {@code sinceImpact} ticks after the impact. */
    public static boolean isImpactBlastTick(int sinceImpact) {
        return sinceImpact >= 0 && sinceImpact % IMPACT_BLAST_INTERVAL == 0 && sinceImpact / IMPACT_BLAST_INTERVAL < IMPACT_BLASTS;
    }

    /** Pitch (positive = nose down) after this tick: held during the hang, then dropping toward the dive angle. */
    public static float nextPitch(int tick, float pitch, float diveAngle) {
        if (tick < HANG_TICKS) return pitch;
        return approach(pitch, diveAngle, PITCH_RATE);
    }

    /** Roll after this tick: a fading shudder during the hang, then a slow roll toward {@code side}. */
    public static float nextRoll(int tick, float roll, int side) {
        float target;
        if (tick < HANG_TICKS) {
            target = (float) Math.sin(tick * 1.3) * SHUDDER_ROLL * (1f - tick / (float) HANG_TICKS);
        } else {
            target = side * MAX_ROLL * diveProgress(tick);
        }
        return approach(roll, target, ROLL_RATE);
    }

    /** Extra downward acceleration (blocks/tick²) on top of SBW's own sinking wreck. */
    public static double downAccel(int tick) {
        return 0.01 + 0.07 * diveProgress(tick);
    }

    /** Acceleration (blocks/tick²) along the nose, so the dive carries the airship forward. */
    public static double forwardAccel(int tick) {
        return 0.03 * diveProgress(tick);
    }

    /** Which way the airship rolls, stable for one vehicle on both sides (from a hash of its UUID). */
    public static int side(int uuidHash) {
        return (uuidHash & 1) == 0 ? 1 : -1;
    }

    /** Spreads blast {@code n} over {@code count} hull boxes so consecutive blasts land on different parts. */
    public static int spreadIndex(int n, int count) {
        if (count <= 0) return -1;
        return Math.floorMod(n * 7 + 3, count);
    }

    private static float approach(float value, float target, float rate) {
        float d = target - value;
        if (Math.abs(d) <= rate) return target;
        return value + Math.copySign(rate, d);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
