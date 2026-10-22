package com.componentdamage.neoforge.part;

import com.componentdamage.core.damage.Modifiers;
import com.componentdamage.core.part.VehicleParts;

import java.util.HashMap;
import java.util.Map;

/**
 * Everything this mod keeps per vehicle instance. One object per vehicle, created lazily by the mixin.
 */
public final class PartRuntime {
    /** Bound part state, or null if the vehicle has no definition. */
    public VehicleParts parts;
    /** Definition registry generation {@link #parts} was bound against (-1 = never). */
    public int generation = -1;

    public final Modifiers modifiers = new Modifiers();
    public long modifiersTime = Long.MIN_VALUE;

    /** Snapshot taken at travel() HEAD. */
    public float preXRot, preYRot, preRoll;
    public double preX, preZ;
    /** Throttle envelope after propulsion died (spin-down / coast), NaN while propulsion works. */
    public float deadPower = Float.NaN;
    /** Set when we killed the vehicle ourselves (every lift fan gone): health no longer follows the parts. */
    public boolean forcedDeath;

    /** Airship crash sequence: ticks since it began (-1 = none), crash tick of the impact (-1 = still falling). */
    public int crashTick = -1, impactTick = -1;
    /** The crash sequence removed the wreck (no extra death puff). */
    public boolean crashRemoved;
    /** Ticks an airship with a lost lift fan has been diving (0 while climbing or landed). */
    public int fanDiveTicks;
    /** Server: position on the previous tick and descent speed (blocks/tick) of a lost-fan airship, for the impact check. */
    public net.minecraft.world.phys.Vec3 fanLastPos;
    public double fanFallSpeed;

    /** Server: a destroyed turret ring threw the turret off as SBW's turret wreck (SbwTurretWreck). */
    public boolean ringThrewTurret;

    /** Re-entrancy guard for onHurt when we re-invoke it with an adjusted hull amount. */
    public boolean reentrant;

    /** Submerged depth of this boat while healthy (NaN = not seen yet), the reference for sinking lower when damaged. */
    public double boatBaseDepth = Double.NaN;
    /** Boat height and submerged depth at travel() HEAD (depth -1 = not in water). */
    public double boatPreY = Double.NaN, boatPreDepth = -1;
    /** A sinking boat wreck has touched the bottom or an obstacle and no longer rises. */
    public boolean boatWreckLanded;
    /** Water surface height a damaged boat settles under (NaN = not measured yet). */
    public double boatSurfaceY = Double.NaN;

    /** Current spin-out yaw speed (degrees/tick) of a helicopter without its tail rotor. */
    public float tailSpin;
    /**
     * Hull body pose (see Suspension): pitch (degrees about X), roll (degrees about Z) and drop (blocks) on top of
     * SBW's own pose, applied to the vehicle transform and the model. {@code prev*} are last tick's values.
     */
    public float wheelRoll, wheelPitch, wheelSink, prevWheelRoll, prevWheelPitch, prevWheelSink;
    /** Hull body velocities: heave (blocks/tick, + = down), pitch and roll (radians/tick). */
    public final double[] hullVel = new double[3];
    /** How far the pose lifts the hull back up after the collision box floor rose to keep its tilted corners out of the ground. */
    public float poseLift, prevPoseLift;
    /** How far the floor of SBW's collision box is raised (drop + poseLift), this tick and last. */
    public float floorLift, prevFloorLift;
    /** Half extents (x, z) of SBW's COLLISION box, seen in the getOBBs hook. */
    public double boxHalfX, boxHalfZ;
    /** Weight (blocks/tick²) the hull's underside carries on the ground, and where along its x axis (hull frame). */
    public float hullLoad, hullContactX;
    /** Push (blocks/tick², world x/z) of a hull sliding off an edge it hangs over. */
    public double slideX, slideZ;

    /** Suspension per part: {position, velocity, last tick's position, learned rest gap} (blocks, + = compressed); see Suspension. */
    public double[] suspension;
    /** While set, the vehicle transforms leave out the hull pose (Suspension probes the ground on SBW's own pose). */
    public boolean suppressWheelPose;
    /** Same four values per track road wheel, tracks in part order, front to rear. */
    public double[] trackSuspension;
    /** Whether each track road wheel touched the ground last tick. */
    public boolean[] trackContact;
    /** Share of wheels with grip. */
    public float suspensionGrip = 1f;

    /** Game time of the last "weapon disabled" message sent to a shooter (throttling). */
    public long lastWeaponMessage = Long.MIN_VALUE;

    /** Client: model bones hidden because their part is destroyed (empty = none). */
    public java.util.Set<String> hiddenBones = java.util.Set.of();
    /** Client: bone name prefixes hidden (from {@code hide_bones} entries ending in {@code *}). */
    public String[] hiddenPrefixes = new String[0];

    /** Client: a turret ring is destroyed, so the turret has flown off (see TurretFlight). */
    public boolean turretRingDestroyed;
    /** Client: a one-piece turret that stays on when destroyed (falls_off false) is destroyed, so it is drawn charred. */
    public boolean turretCharred;
    /** Client: game time the turret was thrown off, NaN if it was already gone when this vehicle was first seen. */
    public double turretLaunch = Double.NaN;
    /** Client: the hull was destroyed with the turret still on, so the turret popped off too. */
    public boolean wreckTurretOff;
    /** Client: this vehicle was seen before it became a wreck (so its turret pops off on screen). */
    public boolean seenIntact;

    /** Client: the turret is off its seat (flying, lying beside the hull, or gone). */
    public boolean turretOff() {
        return turretRingDestroyed || wreckTurretOff;
    }

    /** Client: game time of the last fire crackle sound. */
    public long lastFireSound = Long.MIN_VALUE;

    /** Reused buffer for SBW's built-in part slots (see BuiltinPartMirror). */
    public final float[] builtinFractions = new float[com.componentdamage.core.part.BuiltinPartMirror.SLOTS];

    /** Reused transform matrices (column-major) keyed by SBW transform name. */
    public final Map<String, double[]> matrices = new HashMap<>(4);
}
