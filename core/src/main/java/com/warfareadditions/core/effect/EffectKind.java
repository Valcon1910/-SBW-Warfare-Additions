package com.warfareadditions.core.effect;

/** Abstract particle kinds; each loader maps them to concrete (SBW or vanilla) particle types. */
public enum EffectKind {
    /** Light grey smoke (DAMAGED). */
    SMOKE_LIGHT,
    /** Thick dark smoke (CRITICAL / destroyed). */
    SMOKE_HEAVY,
    /** Tall black smoke column above a fire. */
    SMOKE_COLUMN,
    /** Metal sparks. */
    SPARK,
    /** A burning part: SBW's fire clouds, sized to the part (see {@link FireScale}). */
    FIRE,
    /** SBW's low-health fire clouds (red core plus orange flame) on a destroyed part, sized to the part. */
    WRECK_FIRE,
    /** Tiny sparks where the bare road wheels of a destroyed track grind on the ground. */
    WHEEL_SPARK,
    /** Dark oil drips from a leaking fuel tank. */
    OIL_DRIP
}
