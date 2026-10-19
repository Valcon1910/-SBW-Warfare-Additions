package com.warfareadditions.core.effect;

import com.warfareadditions.core.damage.DamageModel;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;

/**
 * Balloon vehicles ({@code "balloon_detach": true}, the Air Sheep): the basket (body) hangs under one balloon (gas
 * cell). A destroyed balloon drops the basket, which blows up on the ground; a destroyed basket sets the balloon free,
 * which climbs {@link #RISE_HEIGHT} blocks and bursts, or bursts earlier on whatever it hits.
 */
public final class BalloonSplit {
    public enum State {
        /** Not a balloon vehicle, or both halves still attached. */
        NONE,
        /** Balloon gone: the basket falls. */
        FALLING,
        /** Basket gone: the balloon rises. */
        RISING,
        /** Both gone: the vehicle is destroyed. */
        GONE
    }

    /** Blocks the freed balloon climbs before it bursts. */
    public static final double RISE_HEIGHT = 500.0;
    /** Climb speed of the freed balloon (blocks/tick): it starts slow and keeps speeding up to the top speed. */
    public static final double RISE_START = 0.2;
    public static final double RISE_ACCEL = 0.025;
    public static final double RISE_SPEED = 4.0;
    /** Gravity on the falling basket (blocks/tick²) and its terminal speed. */
    public static final double FALL_ACCEL = 0.06;
    public static final double FALL_TERMINAL = -2.0;
    /** Ticks after the split before touching something counts as an impact (it may start on the ground). */
    public static final int GRACE_TICKS = 5;
    /** Explosion of the basket on the ground and of the bursting balloon. */
    public static final float EXPLOSION_RADIUS = 2.5f;
    public static final float EXPLOSION_DAMAGE = 6f;
    /** Lowest health fraction while one half is left, so SBW doesn't destroy the vehicle mid-split. */
    public static final float MIN_HEALTH_FRACTION = 0.05f;

    private BalloonSplit() {
    }

    public static State state(VehicleParts parts) {
        if (parts == null || !parts.definition().balloonDetach()) return State.NONE;
        int basket = DamageModel.bodyIndex(parts);
        int balloon = balloonIndex(parts);
        if (basket < 0 || balloon < 0) return State.NONE;
        boolean basketGone = parts.health(basket) <= 0f;
        boolean balloonGone = parts.health(balloon) <= 0f;
        if (basketGone && balloonGone) return State.GONE;
        if (balloonGone) return State.FALLING;
        if (basketGone) return State.RISING;
        return State.NONE;
    }

    /** The first enabled gas cell, -1 if none. */
    public static int balloonIndex(VehicleParts parts) {
        for (int i = 0; i < parts.size(); i++) {
            if (parts.enabled(i) && parts.part(i).type() == PartType.GAS_CELL) return i;
        }
        return -1;
    }

    /** Vertical speed of the freed balloon {@code ticks} after the split: faster the higher it gets. */
    public static double riseSpeed(int ticks) {
        return Math.min(RISE_START + RISE_ACCEL * Math.max(ticks, 0), RISE_SPEED);
    }

    /** Next vertical speed of the falling basket. */
    public static double fallSpeed(double dy) {
        return Math.max(dy - FALL_ACCEL, FALL_TERMINAL);
    }
}
