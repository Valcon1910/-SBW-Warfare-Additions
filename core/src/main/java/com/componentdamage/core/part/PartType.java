package com.componentdamage.core.part;

import java.util.Locale;

/**
 * Functional component types. Each type decides which vehicle function it degrades and which effects it shows.
 */
public enum PartType {
    /** The hull itself: takes every hit that misses the other parts; the vehicle is destroyed with it. */
    BODY(true, false, true),
    ENGINE(true, true, true),
    TRACK_LEFT(false, false, true),
    TRACK_RIGHT(false, false, true),
    WHEEL(false, false, true),
    MAIN_ROTOR(true, false, true),
    TAIL_ROTOR(true, false, true),
    PROPELLER(true, false, true),
    TURRET_RING(true, false, true),
    MAIN_GUN(false, false, true),
    CONTROL_SURFACE(false, false, true),
    FUEL_TANK(true, true, false),
    AMMO_RACK(true, true, false),
    /** An airship's gas cell (envelope section): losing cells costs lift and makes the airship sink. */
    GAS_CELL(false, false, true),
    /** An airship's lift fan: limits how fast it can climb. */
    LIFT_FAN(true, false, true);

    private final boolean smokes;
    private final boolean burnsWhenDestroyed;
    private final boolean enabledByDefault;

    PartType(boolean smokes, boolean burnsWhenDestroyed, boolean enabledByDefault) {
        this.smokes = smokes;
        this.burnsWhenDestroyed = burnsWhenDestroyed;
        this.enabledByDefault = enabledByDefault;
    }

    /** Whether DAMAGED/CRITICAL states emit smoke (engines, rotors, propellers, turret ring, tanks; not tracks or gas cells). */
    public boolean smokes() {
        return smokes;
    }

    /** Whether the DESTROYED state starts a sustained fire. */
    public boolean burnsWhenDestroyed() {
        return burnsWhenDestroyed;
    }

    public boolean enabledByDefault() {
        return enabledByDefault;
    }

    /**
     * Parts whose health makes up the vehicle's health (when the definition has a {@link #BODY}). Fuel tanks, ammo
     * racks, control surfaces, wheels and tracks are extras and don't count: damage to them hurts only that part.
     */
    public boolean essential() {
        return this != FUEL_TANK && this != AMMO_RACK && this != CONTROL_SURFACE && !isLocomotion();
    }

    /**
     * A destroyed part of this type can't be field-repaired (Repair Tool, Field Repair Kit): it needs a replacement
     * item from SBW (Track, Wheel, Propeller or Large Propeller).
     */
    public boolean needsReplacement() {
        return isLocomotion() || this == MAIN_ROTOR || this == TAIL_ROTOR || this == PROPELLER || this == LIFT_FAN;
    }

    public boolean isTrack() {
        return this == TRACK_LEFT || this == TRACK_RIGHT;
    }

    public boolean isLocomotion() {
        return isTrack() || this == WHEEL;
    }

    public boolean isRotorOrPropeller() {
        return this == MAIN_ROTOR || this == TAIL_ROTOR || this == PROPELLER || this == LIFT_FAN;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses a type name. Accepts the enum name in any case plus the aliases {@code WHEEL_LEFT}/{@code WHEEL_RIGHT}
     * (wheel side is then implied), {@code TURRET}/{@code GUN} and {@code GAS}/{@code ENVELOPE}/{@code BALLOON}.
     */
    public static PartType parse(String raw) {
        String s = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (s.startsWith("WHEEL")) return WHEEL;
        return switch (s) {
            case "TURRET" -> TURRET_RING;
            case "GUN", "CANNON" -> MAIN_GUN;
            case "ROTOR" -> MAIN_ROTOR;
            case "FUEL" -> FUEL_TANK;
            case "AMMO" -> AMMO_RACK;
            case "HULL" -> BODY;
            case "GAS", "ENVELOPE", "BALLOON" -> GAS_CELL;
            default -> valueOf(s);
        };
    }
}
