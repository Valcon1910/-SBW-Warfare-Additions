package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;

/**
 * How big and how lively SBW's fire clouds are on one box. SBW sizes its own vehicle fire for a whole tank
 * ({@link #SBW_SIZE}); a part's fire follows the part's footprint instead, so a burning gun mount gets a small flame
 * and a burning engine deck a large one. Fuel and ammunition burn hotter.
 */
public final class FireScale {
    /** Size of the red core cloud SBW uses on a dying vehicle. */
    public static final float SBW_SIZE = 2.5f;
    /** Footprint (blocks across) that gets SBW's own size. */
    private static final double REFERENCE = 3.0;

    private FireScale() {
    }

    /** Fire scale of a box: 1 = SBW's whole-vehicle fire, clamped to [0.3, 2.5]. */
    public static float of(Obb box, PartType type) {
        // Footprint seen from above, whatever way the box is turned
        double across = 0;
        for (int k = 0; k < 3; k++) {
            double horizontal = Math.sqrt(box.ax[k * 3] * box.ax[k * 3] + box.ax[k * 3 + 2] * box.ax[k * 3 + 2]);
            across += box.half(k) * horizontal;
        }
        double s = across / REFERENCE;
        if (type == PartType.FUEL_TANK || type == PartType.AMMO_RACK || type == PartType.ENGINE) s *= 1.25;
        return (float) Math.max(0.3, Math.min(2.5, s));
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
