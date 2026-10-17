package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;

import java.util.random.RandomGenerator;

/**
 * Fire on every hitbox of a wreck. SBW burns a wreck from one point above its centre; this adds fire and smoke at
 * random points all over each box.
 */
public final class WreckFire {
    /** Most fires one wreck starts per tick. */
    public static final int MAX_PER_TICK = 6;

    private WreckFire() {
    }

    /** Expected fires per tick on one box: grows with its upper face, small boxes still flicker. */
    public static double rate(Obb box) {
        int up = upAxis(box);
        double area = 4 * box.half((up + 1) % 3) * box.half((up + 2) % 3);
        return Math.max(0.04, Math.min(0.35, area * 0.02));
    }

    /** Picks a random point anywhere in {@code box}. */
    public static void point(Obb box, RandomGenerator random, double[] out) {
        box.localPoint(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, out);
    }

    /** The box axis closest to straight up. */
    static int upAxis(Obb box) {
        int best = 1;
        for (int k = 0; k < 3; k++) {
            if (Math.abs(box.ax[k * 3 + 1]) > Math.abs(box.ax[best * 3 + 1])) best = k;
        }
        return best;
    }
}
