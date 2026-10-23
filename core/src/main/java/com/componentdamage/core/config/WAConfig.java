package com.componentdamage.core.config;

import com.componentdamage.core.part.PartType;

/**
 * Gameplay (server/common) settings. The loader modules implement this on top of their config specs and install
 * the instance with {@link #install}. Until then the defaults apply.
 */
public interface WAConfig {

    boolean partEnabled(PartType type);

    /** Global multiplier on every part's max health. */
    double globalHealthMultiplier();

    double typeHealthMultiplier(PartType type);

    /** Fraction of the (post-armor) hit damage dealt to the part. Default 1.0. */
    double partDamageMultiplier();

    /** Multiplier on hull damage when the hit also struck a part. Default 1.0 (= vanilla SBW hull damage). */
    double hullDamageMultiplierOnPartHit();

    /** How far beyond the hull a projectile path is extended to reach internal parts (blocks). */
    double penetrationDepth();

    /** Part-damage radius = explosion radius * this factor. */
    double explosionRadiusFactor();

    /** Fraction of explosion damage dealt to parts at the centre (before falloff). */
    double explosionPartDamageMultiplier();

    /** Multiplier for parts shielded by the hull (line of fire passes through a hull OBB). 1 = no shielding. */
    double explosionShielding();

    /** Melee and other non-projectile, non-explosion damage hits parts too (default false = hull only). */
    boolean meleeDamagesParts();

    double damagedThreshold();

    double criticalThreshold();

    boolean fireEnabled();

    /** Hull damage per second while a part burns. */
    double fireHullDamagePerSecond();

    /** Burn duration in seconds applied to entities next to a burning part (0 = off). */
    int fireEntityIgniteSeconds();

    /** Burning stops when the vehicle is in water (and optionally rain). */
    boolean rainExtinguishes();

    /** Chance (0..1) that a destroyed ammo rack detonates. Default 0. */
    double ammoRackDetonationChance();

    /** Hull damage of an ammo rack detonation as a fraction of the vehicle's max health. */
    double ammoRackDetonationHullFraction();

    /** When true, one destroyed track immobilizes the vehicle; when false it can still pivot weakly. */
    boolean singleTrackImmobilizes();

    boolean repairKitEnabled();

    int repairKitUseTicks();

    /** Seconds of holding right-click to fit a new part of this kind. */
    default double fitSeconds(com.componentdamage.core.part.FitKind kind) {
        return kind.defaultSeconds;
    }

    /** Health fraction restored on each part by one repair kit use. */
    double repairKitRestoreFraction();

    /** Whether destroyed parts can be repaired in the field (repair kit / repair tool). */
    boolean fieldRepairDestroyed();

    /** Part health restored per SBW Repair Tool hit, as a fraction of the part's max health. */
    double repairToolPartFraction();

    /** Destroyed parts come back at this fraction (not full) when repaired from 0. */
    double repairedDestroyedMinFraction();

    /** Airships destroyed in the air blow up, dive and explode on impact (SBW 0.8.9.2 airships). */
    boolean airshipCrashEnabled();

    /** Number of mid-air blasts when an airship is destroyed. */
    int airshipCrashBlasts();

    double airshipCrashBlastRadius();

    double airshipCrashBlastDamage();

    /** Nose-down pitch (degrees) the dive settles at. */
    double airshipCrashDiveAngle();

    /** Remove the airship (dropping its wreckage loot) after the impact instead of leaving a wreck. */
    boolean airshipCrashRemoveOnImpact();

    // -----------------------------------------------------------------------------------------------------------

    final class Holder {
        private static volatile WAConfig instance = Defaults.INSTANCE;

        private Holder() {
        }
    }

    static WAConfig get() {
        return Holder.instance;
    }

    static void install(WAConfig config) {
        Holder.instance = config;
    }

    /** Built-in defaults (also used as the spec defaults by the loader modules). */
    final class Defaults implements WAConfig {
        public static final Defaults INSTANCE = new Defaults();

        public static final double GLOBAL_HEALTH_MULTIPLIER = 1.0;
        public static final double PART_DAMAGE_MULTIPLIER = 1.0;
        public static final double HULL_DAMAGE_MULTIPLIER_ON_PART_HIT = 1.0;
        public static final double PENETRATION_DEPTH = 1.5;
        public static final double EXPLOSION_RADIUS_FACTOR = 1.0;
        public static final double EXPLOSION_PART_DAMAGE_MULTIPLIER = 0.75;
        public static final double EXPLOSION_SHIELDING = 0.5;
        public static final double DAMAGED_THRESHOLD = 0.6;
        public static final double CRITICAL_THRESHOLD = 0.25;
        public static final double FIRE_HULL_DPS = 1.0;
        public static final int FIRE_IGNITE_SECONDS = 3;
        public static final double AMMO_RACK_CHANCE = 0.0;
        public static final double AMMO_RACK_HULL_FRACTION = 0.35;
        public static final int REPAIR_KIT_TICKS = 60;
        public static final double REPAIR_KIT_FRACTION = 0.5;
        public static final double REPAIR_TOOL_FRACTION = 0.05;
        public static final double REPAIRED_MIN_FRACTION = 0.3;
        public static final int AIRSHIP_CRASH_BLASTS = 4;
        public static final double AIRSHIP_CRASH_BLAST_RADIUS = 6.0;
        public static final double AIRSHIP_CRASH_BLAST_DAMAGE = 30.0;
        public static final double AIRSHIP_CRASH_DIVE_ANGLE = 40.0;

        private Defaults() {
        }

        @Override public boolean partEnabled(PartType type) { return type.enabledByDefault(); }
        @Override public double globalHealthMultiplier() { return GLOBAL_HEALTH_MULTIPLIER; }
        @Override public double typeHealthMultiplier(PartType type) { return 1.0; }
        @Override public double partDamageMultiplier() { return PART_DAMAGE_MULTIPLIER; }
        @Override public double hullDamageMultiplierOnPartHit() { return HULL_DAMAGE_MULTIPLIER_ON_PART_HIT; }
        @Override public double penetrationDepth() { return PENETRATION_DEPTH; }
        @Override public double explosionRadiusFactor() { return EXPLOSION_RADIUS_FACTOR; }
        @Override public double explosionPartDamageMultiplier() { return EXPLOSION_PART_DAMAGE_MULTIPLIER; }
        @Override public double explosionShielding() { return EXPLOSION_SHIELDING; }
        @Override public boolean meleeDamagesParts() { return false; }
        @Override public double damagedThreshold() { return DAMAGED_THRESHOLD; }
        @Override public double criticalThreshold() { return CRITICAL_THRESHOLD; }
        @Override public boolean fireEnabled() { return true; }
        @Override public double fireHullDamagePerSecond() { return FIRE_HULL_DPS; }
        @Override public int fireEntityIgniteSeconds() { return FIRE_IGNITE_SECONDS; }
        @Override public boolean rainExtinguishes() { return false; }
        @Override public double ammoRackDetonationChance() { return AMMO_RACK_CHANCE; }
        @Override public double ammoRackDetonationHullFraction() { return AMMO_RACK_HULL_FRACTION; }
        @Override public boolean singleTrackImmobilizes() { return false; }
        @Override public boolean repairKitEnabled() { return true; }
        @Override public int repairKitUseTicks() { return REPAIR_KIT_TICKS; }
        @Override public double repairKitRestoreFraction() { return REPAIR_KIT_FRACTION; }
        @Override public boolean fieldRepairDestroyed() { return true; }
        @Override public double repairToolPartFraction() { return REPAIR_TOOL_FRACTION; }
        @Override public double repairedDestroyedMinFraction() { return REPAIRED_MIN_FRACTION; }
        @Override public boolean airshipCrashEnabled() { return true; }
        @Override public int airshipCrashBlasts() { return AIRSHIP_CRASH_BLASTS; }
        @Override public double airshipCrashBlastRadius() { return AIRSHIP_CRASH_BLAST_RADIUS; }
        @Override public double airshipCrashBlastDamage() { return AIRSHIP_CRASH_BLAST_DAMAGE; }
        @Override public double airshipCrashDiveAngle() { return AIRSHIP_CRASH_DIVE_ANGLE; }
        @Override public boolean airshipCrashRemoveOnImpact() { return true; }
    }
}
