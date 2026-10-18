package com.warfareadditions.core.damage;

import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.BalloonSplit;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;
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
     * Finds the closest enabled part intersected by the segment start→end. The {@link PartType#BODY} is skipped: its
     * box wraps the whole vehicle, so it only takes what misses every other part (see {@link #bodyIndex}). Destroyed wheels are skipped too.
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
            if (!parts.enabled(i) || parts.part(i).type() == PartType.BODY || parts.hitboxGone(i)) continue;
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

    /** Index of the enabled body part, or -1 if the definition has none (then the vehicle keeps SBW's hull health). */
    public static int bodyIndex(VehicleParts parts) {
        for (int i = 0; i < parts.size(); i++) {
            if (parts.enabled(i) && parts.part(i).type() == PartType.BODY) return i;
        }
        return -1;
    }

    /**
     * The vehicle's health as a fraction of its max health: total health of the essential parts over their total max
     * health, or 0 once the body is destroyed. NaN if the definition has no body part. A balloon vehicle
     * ({@link BalloonSplit}) lives on while either its basket or its balloon is left.
     */
    public static float vehicleHealthFraction(VehicleParts parts) {
        int body = bodyIndex(parts);
        if (body < 0) return Float.NaN;
        BalloonSplit.State split = BalloonSplit.state(parts);
        if (split == BalloonSplit.State.GONE) return 0f;
        if (split == BalloonSplit.State.NONE && parts.health(body) <= 0f) return 0f;
        double sum = 0, max = 0;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i) || !parts.part(i).essential()) continue;
            sum += Math.max(0f, parts.health(i));
            max += parts.maxHealth(i);
        }
        float f = max <= 0 ? 1f : (float) (sum / max);
        return split == BalloonSplit.State.NONE ? f : Math.max(f, BalloonSplit.MIN_HEALTH_FRACTION);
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
