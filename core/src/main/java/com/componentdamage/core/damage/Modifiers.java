package com.componentdamage.core.damage;

import java.util.ArrayList;
import java.util.List;

/**
 * Function modifiers derived from part states, recomputed each tick into a reused instance.
 * 1.0 always means "unaffected".
 */
public final class Modifiers {
    // --- propulsion
    public boolean hasEngine;
    /** Mean engine output (0 = all engines dead). */
    public float engineOutput = 1f;
    /** Per-tick multiplicative damping on throttle (1 = none). */
    public float powerDamping = 1f;
    /** All propulsion (engines and propellers) destroyed: throttle decays to zero. */
    public boolean propulsionDead;
    /** Deterministic misfire this tick (critical engine). */
    public boolean sputter;

    // --- ground locomotion
    public boolean hasTracks;
    public boolean hasWheels;
    public float tractionLeft = 1f;
    public float tractionRight = 1f;
    public boolean immobilized;
    /** Cap on |power| (1 = no cap) from damaged locomotion. */
    public float powerCap = 1f;
    /** Steering (deltaRot) multiplier. */
    public float steering = 1f;
    /** Yaw pull per block/tick of forward speed, degrees, positive = toward the right. */
    public float yawPull;
    /** Target lean (degrees) from broken wheels; positive when more right-side wheels are gone. */
    public float wheelRoll;
    /** Target pitch (degrees, about the hull's X axis) from broken wheels; positive when the front wheels are gone. */
    public float wheelPitch;
    /** Target drop (blocks) of the hull from broken wheels: all wheels gone puts it on its belly. */
    public float wheelSink;

    // --- rotorcraft
    public boolean hasMainRotor;
    public float lift = 1f;
    public boolean hasTailRotor;
    /** Multiplier on the pilot's yaw input (tail rotor damage): 0 = no yaw control at all. */
    public float tailYawControl = 1f;
    public boolean tailRotorDestroyed;
    public boolean mainRotorDestroyed;
    /** A propeller is destroyed: the vehicle's propeller spin is frozen. */
    public boolean propellerDestroyed;

    // --- aircraft / boats
    public float controlAuthority = 1f;
    /** Yaw pull in the air from uneven sided propellers, degrees per block/tick of forward speed (+ = right). */
    public float airYawPull;

    // --- airships
    /** The vehicle has gas cells or lift fans: airship lift rules apply. */
    public boolean airship;
    /** Mean gas cell condition (0 = every cell destroyed). Below 1 the airship sinks. */
    public float buoyancy = 1f;
    /** Mean lift fan condition: caps the climb rate together with {@link #buoyancy}. */
    public float fanLift = 1f;
    /** Every lift fan destroyed: the airship falls (with {@link #fanSinking}) and cannot climb. */
    public boolean fansDestroyed;
    /** Any lift fan destroyed: the airship sinks unless climbing on the remaining ones. */
    public boolean fanSinking;
    /** Target roll (degrees) from uneven left/right lift fans; positive when the right side is weaker. */
    public float fanRoll;
    /** Yaw turn (degrees per tick) from uneven left/right lift fans. */
    public float fanYaw;

    // --- turret / weapons
    public float turretTraverse = 1f;
    public boolean turretJammed;
    /** Extra spread in degrees for weapons of damaged main guns. */
    public float gunSpread;
    /** Weapon names that cannot fire. */
    public final List<String> disabledWeapons = new ArrayList<>();
    /** A destroyed main gun without a weapon list disables every weapon. */
    public boolean allWeaponsDisabled;
    /** Weapons that get {@link #gunSpread}. Empty + spread > 0 = all weapons. */
    public final List<String> spreadWeapons = new ArrayList<>();
    /**
     * One barrel of a multi-barrel weapon that cannot fire, from a weapon entry {@code "Name#i"} (i = SBW shoot
     * position index): the weapon keeps firing from its other barrels.
     */
    public final List<String> disabledBarrels = new ArrayList<>();

    /** Weapon name without a {@code #barrel} suffix. */
    public static String weaponName(String entry) {
        int i = entry.indexOf('#');
        return i < 0 ? entry : entry.substring(0, i);
    }

    /** Whether barrel (shoot position) {@code index} of {@code weapon} is destroyed. */
    public boolean barrelDisabled(String weapon, int index) {
        return weapon != null && disabledBarrels.contains(weapon + "#" + index);
    }

    public boolean anyEffect() {
        return powerDamping < 1f || propulsionDead || sputter || immobilized || powerCap < 1f || steering < 1f
                || yawPull != 0f || wheelRoll != 0f || wheelPitch != 0f || wheelSink != 0f || lift < 1f || tailYawControl < 1f || tailRotorDestroyed || controlAuthority < 1f || airYawPull != 0f
                || buoyancy < 1f || fanLift < 1f || fansDestroyed || fanSinking || fanRoll != 0f
                || turretTraverse < 1f || gunSpread > 0f || !disabledWeapons.isEmpty() || allWeaponsDisabled
                || !disabledBarrels.isEmpty();
    }

    public boolean weaponDisabled(String weapon) {
        if (allWeaponsDisabled) return true;
        return weapon != null && disabledWeapons.contains(weapon);
    }

    public float spreadFor(String weapon) {
        if (gunSpread <= 0f) return 0f;
        if (spreadWeapons.isEmpty()) return gunSpread;
        return weapon != null && spreadWeapons.contains(weapon) ? gunSpread : 0f;
    }

    void reset() {
        hasEngine = false;
        engineOutput = 1f;
        powerDamping = 1f;
        propulsionDead = false;
        sputter = false;
        hasTracks = false;
        hasWheels = false;
        tractionLeft = 1f;
        tractionRight = 1f;
        immobilized = false;
        powerCap = 1f;
        steering = 1f;
        yawPull = 0f;
        wheelRoll = 0f;
        wheelPitch = 0f;
        wheelSink = 0f;
        hasMainRotor = false;
        lift = 1f;
        hasTailRotor = false;
        tailYawControl = 1f;
        tailRotorDestroyed = false;
        mainRotorDestroyed = false;
        propellerDestroyed = false;
        controlAuthority = 1f;
        airYawPull = 0f;
        airship = false;
        buoyancy = 1f;
        fanLift = 1f;
        fansDestroyed = false;
        fanSinking = false;
        fanRoll = 0f;
        fanYaw = 0f;
        turretTraverse = 1f;
        turretJammed = false;
        gunSpread = 0f;
        disabledWeapons.clear();
        allWeaponsDisabled = false;
        spreadWeapons.clear();
        disabledBarrels.clear();
    }
}
