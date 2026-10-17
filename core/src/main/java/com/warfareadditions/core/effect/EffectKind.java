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
    /** Flames of a burning part. */
    FLAME,
    /** SBW's low-health fire clouds (red core plus orange flame) on a destroyed part. */
    WRECK_FIRE,
    /** Lava-style embers thrown up by a fire. */
    EMBER,
    /** Dark oil drips from a leaking fuel tank. */
    OIL_DRIP
}
