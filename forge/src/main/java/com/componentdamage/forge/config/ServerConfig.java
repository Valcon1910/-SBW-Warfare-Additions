package com.componentdamage.forge.config;

import com.componentdamage.core.config.WAConfig;
import com.componentdamage.core.config.WAConfig.Defaults;
import com.componentdamage.core.part.PartType;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.EnumMap;
import java.util.Map;

/**
 * Server config (synced to clients by NeoForge, so both sides simulate movement with the same values).
 * File: {@code <world>/serverconfig/sbw_component_damage-server.toml}.
 */
public final class ServerConfig implements WAConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ServerConfig INSTANCE;

    private final Map<PartType, ForgeConfigSpec.BooleanValue> enabled = new EnumMap<>(PartType.class);
    private final Map<PartType, ForgeConfigSpec.DoubleValue> typeHealth = new EnumMap<>(PartType.class);
    private final Map<com.componentdamage.core.part.FitKind, ForgeConfigSpec.DoubleValue> fitSeconds = new EnumMap<>(com.componentdamage.core.part.FitKind.class);
    private final ForgeConfigSpec.DoubleValue globalHealth;
    private final ForgeConfigSpec.DoubleValue partDamage;
    private final ForgeConfigSpec.DoubleValue hullOnPartHit;
    private final ForgeConfigSpec.DoubleValue penetration;
    private final ForgeConfigSpec.BooleanValue meleeParts;
    private final ForgeConfigSpec.DoubleValue damagedThreshold;
    private final ForgeConfigSpec.DoubleValue criticalThreshold;
    private final ForgeConfigSpec.DoubleValue explosionRadius;
    private final ForgeConfigSpec.DoubleValue explosionDamage;
    private final ForgeConfigSpec.DoubleValue explosionShielding;
    private final ForgeConfigSpec.BooleanValue fire;
    private final ForgeConfigSpec.DoubleValue fireHull;
    private final ForgeConfigSpec.IntValue fireIgnite;
    private final ForgeConfigSpec.BooleanValue rain;
    private final ForgeConfigSpec.DoubleValue ammoChance;
    private final ForgeConfigSpec.DoubleValue ammoHull;
    private final ForgeConfigSpec.BooleanValue singleTrack;
    private final ForgeConfigSpec.BooleanValue kitEnabled;
    private final ForgeConfigSpec.IntValue kitTicks;
    private final ForgeConfigSpec.DoubleValue kitFraction;
    private final ForgeConfigSpec.BooleanValue fieldDestroyed;
    private final ForgeConfigSpec.DoubleValue toolFraction;
    private final ForgeConfigSpec.DoubleValue repairedMin;
    private final ForgeConfigSpec.BooleanValue crashEnabled;
    private final ForgeConfigSpec.IntValue crashBlasts;
    private final ForgeConfigSpec.DoubleValue crashBlastRadius;
    private final ForgeConfigSpec.DoubleValue crashBlastDamage;
    private final ForgeConfigSpec.DoubleValue crashDiveAngle;
    private final ForgeConfigSpec.BooleanValue crashRemove;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        INSTANCE = new ServerConfig(b);
        SPEC = b.build();
    }

    private ServerConfig(ForgeConfigSpec.Builder b) {
        b.comment("Which part types exist. Disabled types take no damage and have no effect.").push("parts");
        for (PartType t : PartType.values()) {
            enabled.put(t, b.define("enable_" + t.key(), t.enabledByDefault()));
        }
        b.pop();

        b.comment("Health").push("health");
        globalHealth = b.comment("Multiplier on every part's max health").defineInRange("global_health_multiplier", Defaults.GLOBAL_HEALTH_MULTIPLIER, 0.05, 100.0);
        for (PartType t : PartType.values()) {
            typeHealth.put(t, b.defineInRange(t.key() + "_health_multiplier", 1.0, 0.05, 100.0));
        }
        damagedThreshold = b.comment("Health fraction at or below which a part is DAMAGED").defineInRange("damaged_threshold", Defaults.DAMAGED_THRESHOLD, 0.01, 1.0);
        criticalThreshold = b.comment("Health fraction at or below which a part is CRITICAL").defineInRange("critical_threshold", Defaults.CRITICAL_THRESHOLD, 0.01, 1.0);
        b.pop();

        b.comment("Damage routing").push("damage");
        partDamage = b.comment("Fraction of a direct hit's damage (after SBW armor) dealt to the part that was hit").defineInRange("part_damage_multiplier", Defaults.PART_DAMAGE_MULTIPLIER, 0.0, 100.0);
        hullOnPartHit = b.comment("Multiplier on hull damage when a hit struck a part. 1.0 = vanilla SBW hull damage, so vehicles never die faster than without this mod").defineInRange("hull_damage_multiplier_on_part_hit", Defaults.HULL_DAMAGE_MULTIPLIER_ON_PART_HIT, 0.0, 10.0);
        penetration = b.comment("How far (blocks) a projectile path is followed past the hull to reach internal parts").defineInRange("penetration_depth", Defaults.PENETRATION_DEPTH, 0.0, 16.0);
        meleeParts = b.comment("Melee and other generic damage also damages parts (default: hull only)").define("melee_damages_parts", false);
        explosionRadius = b.comment("Part-damage radius = explosion radius * this").defineInRange("explosion_radius_factor", Defaults.EXPLOSION_RADIUS_FACTOR, 0.0, 10.0);
        explosionDamage = b.comment("Fraction of explosion damage dealt to parts at the centre (linear falloff to the edge)").defineInRange("explosion_part_damage_multiplier", Defaults.EXPLOSION_PART_DAMAGE_MULTIPLIER, 0.0, 10.0);
        explosionShielding = b.comment("Damage multiplier for parts behind the hull as seen from the explosion (1 = no shielding)").defineInRange("explosion_shielding", Defaults.EXPLOSION_SHIELDING, 0.0, 1.0);
        singleTrack = b.comment("If true, one destroyed track immobilizes the vehicle. If false it can still pivot weakly").define("single_track_immobilizes", false);
        b.pop();

        b.comment("Fire from destroyed engines, fuel tanks and ammo racks").push("fire");
        fire = b.define("fire_enabled", true);
        fireHull = b.comment("Hull damage per second per burning part").defineInRange("fire_hull_damage_per_second", Defaults.FIRE_HULL_DPS, 0.0, 1000.0);
        fireIgnite = b.comment("Seconds of burning applied to entities touching a burning part (0 = off)").defineInRange("fire_entity_ignite_seconds", Defaults.FIRE_IGNITE_SECONDS, 0, 60);
        rain = b.comment("Rain also extinguishes fires (water always does)").define("rain_extinguishes", false);
        ammoChance = b.comment("Chance (0..1) that a destroyed ammo rack detonates. Ammo racks are disabled by default (parts.enable_ammo_rack)").defineInRange("ammo_rack_detonation_chance", Defaults.AMMO_RACK_CHANCE, 0.0, 1.0);
        ammoHull = b.comment("Hull damage of an ammo rack detonation as a fraction of max health").defineInRange("ammo_rack_detonation_hull_fraction", Defaults.AMMO_RACK_HULL_FRACTION, 0.0, 2.0);
        b.pop();

        b.comment("Repair").push("repair");
        kitEnabled = b.comment("Field Repair Kit item works").define("repair_kit_enabled", true);
        kitTicks = b.comment("Channel time of the Field Repair Kit in ticks").defineInRange("repair_kit_use_ticks", Defaults.REPAIR_KIT_TICKS, 1, 1200);
        kitFraction = b.comment("Health fraction restored to each damaged part per kit").defineInRange("repair_kit_restore_fraction", Defaults.REPAIR_KIT_FRACTION, 0.0, 1.0);
        fieldDestroyed = b.comment("Destroyed parts can be repaired in the field (kit / SBW repair tool)").define("field_repair_destroyed", true);
        toolFraction = b.comment("Part health restored per SBW Repair Tool hit (fraction of max)").defineInRange("repair_tool_part_fraction", Defaults.REPAIR_TOOL_FRACTION, 0.0, 1.0);
        repairedMin = b.comment("A destroyed part comes back with at least this health fraction").defineInRange("repaired_destroyed_min_fraction", Defaults.REPAIRED_MIN_FRACTION, 0.01, 1.0);
        b.comment("Seconds of holding right-click with a spare part (Track, Wheel, Propeller, Motor...) to fit it on a destroyed part").push("fit_seconds");
        for (com.componentdamage.core.part.FitKind kind : com.componentdamage.core.part.FitKind.values()) {
            fitSeconds.put(kind, b.defineInRange(kind.key, kind.defaultSeconds, 0.05, 120.0));
        }
        b.pop();
        b.pop();

        b.comment("Airship crash sequence (SBW 0.8.9.2 airships such as the Kirov): destroyed in the air, it blows up, dives nose first and explodes on impact").push("airship_crash");
        crashEnabled = b.define("airship_crash_enabled", true);
        crashBlasts = b.comment("Mid-air blasts along the hull when the airship is destroyed").defineInRange("airship_crash_blasts", Defaults.AIRSHIP_CRASH_BLASTS, 0, 12);
        crashBlastRadius = b.comment("Radius of each mid-air blast and impact fireball (blocks). They never break blocks; SBW's own death explosion on impact still does").defineInRange("airship_crash_blast_radius", Defaults.AIRSHIP_CRASH_BLAST_RADIUS, 0.0, 32.0);
        crashBlastDamage = b.comment("Damage of each mid-air blast and impact fireball").defineInRange("airship_crash_blast_damage", Defaults.AIRSHIP_CRASH_BLAST_DAMAGE, 0.0, 1000.0);
        crashDiveAngle = b.comment("Nose-down angle of the dive (degrees)").defineInRange("airship_crash_dive_angle", Defaults.AIRSHIP_CRASH_DIVE_ANGLE, 5.0, 80.0);
        crashRemove = b.comment("Remove the airship after the impact (dropping its wreckage loot) instead of leaving a wreck").define("airship_crash_remove_on_impact", true);
        b.pop();
    }

    @Override public boolean partEnabled(PartType type) { return enabled.get(type).get(); }
    @Override public double globalHealthMultiplier() { return globalHealth.get(); }
    @Override public double typeHealthMultiplier(PartType type) { return typeHealth.get(type).get(); }
    @Override public double partDamageMultiplier() { return partDamage.get(); }
    @Override public double hullDamageMultiplierOnPartHit() { return hullOnPartHit.get(); }
    @Override public double penetrationDepth() { return penetration.get(); }
    @Override public double explosionRadiusFactor() { return explosionRadius.get(); }
    @Override public double explosionPartDamageMultiplier() { return explosionDamage.get(); }
    @Override public double explosionShielding() { return explosionShielding.get(); }
    @Override public boolean meleeDamagesParts() { return meleeParts.get(); }
    @Override public double damagedThreshold() { return damagedThreshold.get(); }
    @Override public double criticalThreshold() { return Math.min(criticalThreshold.get(), damagedThreshold.get()); }
    @Override public boolean fireEnabled() { return fire.get(); }
    @Override public double fireHullDamagePerSecond() { return fireHull.get(); }
    @Override public int fireEntityIgniteSeconds() { return fireIgnite.get(); }
    @Override public boolean rainExtinguishes() { return rain.get(); }
    @Override public double ammoRackDetonationChance() { return ammoChance.get(); }
    @Override public double ammoRackDetonationHullFraction() { return ammoHull.get(); }
    @Override public boolean singleTrackImmobilizes() { return singleTrack.get(); }
    @Override public boolean repairKitEnabled() { return kitEnabled.get(); }
    @Override public int repairKitUseTicks() { return kitTicks.get(); }
    @Override public double fitSeconds(com.componentdamage.core.part.FitKind kind) { return fitSeconds.get(kind).get(); }
    @Override public double repairKitRestoreFraction() { return kitFraction.get(); }
    @Override public boolean fieldRepairDestroyed() { return fieldDestroyed.get(); }
    @Override public double repairToolPartFraction() { return toolFraction.get(); }
    @Override public double repairedDestroyedMinFraction() { return repairedMin.get(); }
    @Override public boolean airshipCrashEnabled() { return crashEnabled.get(); }
    @Override public int airshipCrashBlasts() { return crashBlasts.get(); }
    @Override public double airshipCrashBlastRadius() { return crashBlastRadius.get(); }
    @Override public double airshipCrashBlastDamage() { return crashBlastDamage.get(); }
    @Override public double airshipCrashDiveAngle() { return crashDiveAngle.get(); }
    @Override public boolean airshipCrashRemoveOnImpact() { return crashRemove.get(); }
}
