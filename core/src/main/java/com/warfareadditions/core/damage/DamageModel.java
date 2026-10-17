package com.warfareadditions.core.damage;

import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.VehicleParts;

/**
 * Hit resolution and damage math. World OBBs must already be up to date in the {@link VehicleParts}.
 */
public final class DamageModel {
    private DamageModel() {
    }

    /** Result holder for {@link #closestPartOnSegment}, reused by the caller. */
    public static final class SegmentHit {
        public int part = -1;
        public double t;
        public final double[] point = new double[3];
    }

    /**
     * Finds the closest enabled part intersected by the segment start→end.
     *
     * @return true if a part was hit; details in {@code out}
     */
    public static boolean closestPartOnSegment(VehicleParts parts,
                                               double sx, double sy, double sz,
                                               double ex, double ey, double ez,
                                               SegmentHit out) {
        out.part = -1;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i)) continue;
            double t = parts.obb(i).clip(sx, sy, sz, ex, ey, ez);
            if (t >= 0 && t < best) {
                best = t;
                out.part = i;
            }
        }
        if (out.part < 0) return false;
        out.t = best;
        out.point[0] = sx + (ex - sx) * best;
        out.point[1] = sy + (ey - sy) * best;
        out.point[2] = sz + (ez - sz) * best;
        return true;
    }

    /** Damage dealt to a part by a direct hit of {@code amount} (vehicle damage after SBW's modifiers). */
    public static float directPartDamage(PartDefinition part, float amount, WAConfig config) {
        return (float) Math.max(0.0, amount * config.partDamageMultiplier() - part.armor());
    }

    /**
     * Damage dealt to a part by an explosion.
     *
     * @param distance distance from the explosion centre to the part's box surface
     * @param radius   part-damage radius (explosion radius * {@link WAConfig#explosionRadiusFactor()})
     * @param shielded whether the hull shields the part from the centre
     */
    public static float explosionPartDamage(PartDefinition part, float amount, double distance, double radius,
                                            boolean shielded, WAConfig config) {
        if (radius <= 0 || distance >= radius) return 0f;
        double falloff = 1.0 - distance / radius;
        double dmg = amount * config.explosionPartDamageMultiplier() * falloff;
        if (shielded) dmg *= config.explosionShielding();
        return (float) Math.max(0.0, dmg - part.armor());
    }

    /** Fallback explosion radius when the explosion itself was not observed: grows with the damage dealt. */
    public static double estimateExplosionRadius(float amount) {
        return Math.max(2.0, Math.min(10.0, 1.5 + Math.sqrt(Math.max(0f, amount)) * 0.6));
    }

    /** Distance from a point to a box surface (0 inside). */
    public static double distanceTo(Obb obb, double x, double y, double z) {
        return Math.sqrt(obb.distanceSq(x, y, z));
    }
}
