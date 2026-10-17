package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;

import java.util.random.RandomGenerator;

/**
 * Fire on every hitbox of a wreck. SBW burns a wreck from one point above its centre; this adds a fire on the upper
 * face of each box, at points that are not inside another box, so flames sit on the outside of the vehicle.
 */
public final class WreckFire {
    /** Most fires one wreck starts per tick. */
    public static final int MAX_PER_TICK = 6;
    /** Scratch (client render/tick thread only). */
    private static final double[] U = new double[3];

    private WreckFire() {
    }

    /** Expected fires per tick on one box: grows with its upper face, small boxes still flicker. */
    public static double rate(Obb box) {
        int up = upAxis(box);
        double area = 4 * box.half((up + 1) % 3) * box.half((up + 2) % 3);
        return Math.max(0.04, Math.min(0.35, area * 0.02));
    }

    /**
     * Picks a point on the face of {@code boxes[index]} that looks most upward, slightly above it.
     *
     * @return false if a few tries all landed inside another box
     */
    public static boolean topPoint(Obb[] boxes, int count, int index, RandomGenerator random, double[] out) {
        Obb box = boxes[index];
        int up = upAxis(box);
        double sign = box.ax[up * 3 + 1] >= 0 ? 1 : -1;
        for (int attempt = 0; attempt < 4; attempt++) {
            U[up] = sign;
            U[(up + 1) % 3] = (random.nextDouble() * 2 - 1) * 0.85;
            U[(up + 2) % 3] = (random.nextDouble() * 2 - 1) * 0.85;
            box.localPoint(U[0], U[1], U[2], out);
            out[1] += 0.1;
            if (!insideOther(boxes, count, index, out)) return true;
        }
        return false;
    }

    /** The box axis closest to straight up. */
    static int upAxis(Obb box) {
        int best = 1;
        for (int k = 0; k < 3; k++) {
            if (Math.abs(box.ax[k * 3 + 1]) > Math.abs(box.ax[best * 3 + 1])) best = k;
        }
        return best;
    }

    private static boolean insideOther(Obb[] boxes, int count, int self, double[] p) {
        for (int j = 0; j < count; j++) {
            if (j != self && boxes[j].contains(p[0], p[1], p[2])) return true;
        }
        return false;
    }
}
