package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;

/**
 * How big and how lively SBW's fire clouds are on one box. SBW sizes its own vehicle fire for a whole tank
 * ({@link #SBW_SIZE}); a part's fire is one fixed, smaller size, the same on every box.
 */
public final class FireScale {
    /** Size of the red core cloud SBW uses on a dying vehicle. */
    public static final float SBW_SIZE = 2.5f;
    private FireScale() {
    }

    /** Fire scale on any part: the same whatever the size of its box. */
    public static final float PART = 0.6f;

    /** Fire scale of a box: {@link #PART} for every box (a bigger hitbox does not mean bigger fire). */
    public static float of(Obb box, PartType type) {
        return PART;
    }

    /** Cloud size for a scale, from SBW's core size. */
    public static float size(float scale, float sbwSize) {
        return sbwSize * scale;
    }

    /** Cloud lifetime in ticks: small fires flicker out quickly, large ones linger (SBW's own: 240). */
    public static int lifetime(float scale, int sbwLifetime) {
        return Math.max(20, Math.round(sbwLifetime * (0.25f + 0.25f * scale)));
    }

    /** Upward speed of the clouds, blocks per tick: large fires rise faster. */
    public static double rise(float scale) {
        return 0.01 + 0.02 * scale;
    }
}
