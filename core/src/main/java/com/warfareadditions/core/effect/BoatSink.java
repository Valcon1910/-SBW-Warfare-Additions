package com.warfareadditions.core.effect;

/**
 * How deep a damaged boat rides. Above {@link #START} health it floats as SBW made it; from {@link #START} down to 1%
 * it settles lower, up to {@link #MAX_EXTRA_DRAFT} of its height; a wreck goes to the bottom.
 */
public final class BoatSink {
    /** Health fraction at which a boat starts to settle. */
    public static final float START = 0.30f;
    /** Extra submerged share of the hull height at 1% health. */
    public static final float MAX_EXTRA_DRAFT = 0.45f;
    /** Never let a living boat go deeper than this share of its height (it must not go under). */
    public static final float MAX_DRAFT = 0.85f;
    /** Downward push (blocks/tick) while the hull rides above its target depth. */
    public static final double SETTLE_SPEED = 0.03;
    /** A wreck's sinking speed (blocks/tick) and the horizontal drag on it. */
    public static final double WRECK_SINK_SPEED = 0.08;
    public static final double WRECK_DRAG = 0.85;

    private BoatSink() {
    }

    /** 0 at or above {@link #START}, rising to 1 at 1% health (and beyond, down to 0 health). */
    public static float severity(float health, float maxHealth) {
        if (maxHealth <= 0f) return 0f;
        float f = health / maxHealth;
        if (f >= START) return 0f;
        return Math.min(1f, (START - f) / (START - 0.01f));
    }

    /** Target submerged depth (blocks) for a hull that floats at {@code baseDepth} when healthy. */
    public static double targetDepth(double baseDepth, double height, float severity) {
        return Math.min(height * MAX_DRAFT, baseDepth + height * MAX_EXTRA_DRAFT * severity);
    }
}
