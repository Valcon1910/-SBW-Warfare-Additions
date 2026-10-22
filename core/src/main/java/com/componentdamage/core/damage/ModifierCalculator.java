package com.componentdamage.core.damage;

import com.componentdamage.core.config.WAConfig;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.PartSide;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.VehicleParts;

/**
 * Maps part states to {@link Modifiers}. Deterministic (same input → same output on client and server), so the
 * driving client and the server simulate the same movement.
 */
public final class ModifierCalculator {
    // Output tables indexed by PartState ordinal: HEALTHY, DAMAGED, CRITICAL, DESTROYED
    private static final float[] ENGINE = {1f, 0.8f, 0.55f, 0f};
    private static final float[] PROPELLER = {1f, 0.75f, 0.5f, 0f};
    private static final float[] TRACK = {1f, 0.8f, 0.6f, 0f};
    private static final float[] WHEEL = {1f, 0.85f, 0.7f, 0.35f};
    /** Largest lean or pitch (degrees) broken wheels can give the hull. */
    private static final float WHEEL_MAX_TILT = 45f;
    /** Extra speed and steering lost with every wheel gone (scaled by the share of wheels missing). */
    private static final float MISSING_WHEEL_SPEED = 0.6f;
    private static final float MISSING_WHEEL_STEERING = 0.8f;
    private static final float[] ROTOR_LIFT = {1f, 0.85f, 0.65f, 0f};
    private static final float[] TAIL_YAW_CONTROL = {1f, 0.75f, 0.45f, 0f};
    private static final float[] CONTROL = {1f, 0.8f, 0.6f, 0.3f};
    private static final float[] TURRET = {1f, 0.6f, 0.35f, 0f};
    private static final float[] SPREAD = {0f, 1.5f, 4f, 0f};
    private static final float[] GAS_CELL = {1f, 0.85f, 0.6f, 0f};
    /** Lift fans work at full strength until destroyed (damaged fans have no drawbacks). */
    private static final float[] FAN_LIFT = {1f, 1f, 1f, 0f};
    /** Roll (degrees) toward the weaker side with one of two lift fans gone (1.5x while climbing). */
    public static final float FAN_MAX_ROLL = 4f;
    /** Yaw (degrees per tick) the airship turns with one of two lift fans gone. */
    public static final float FAN_YAW_SPIN = 0.2f;

    /** Strength of the steering pull from uneven traction, degrees per (block/tick) of forward speed. */
    public static final float PULL_STRENGTH = 6f;
    /** Throttle damping per unit of missing engine output (0.08 → one dead engine of two ≈ SBW's 0.96). */
    public static final float DAMPING_PER_LOSS = 0.08f;
    /** Traction kept on a vehicle with exactly one dead track (weak pivot), when not immobilizing. */
    public static final float SINGLE_TRACK_PIVOT = 0.15f;
    /** Yaw pull from uneven left/right propellers, degrees per (block/tick) of forward speed. */
    public static final float PROP_PULL_STRENGTH = 4f;

    private ModifierCalculator() {
    }

    public static void compute(VehicleParts parts, long gameTime, int seed, WAConfig cfg, Modifiers out) {
        out.reset();

        float engineSum = 0f;
        int engines = 0;
        boolean engineCritical = false;
        float propSum = 0f;
        int props = 0;
        float propLeftSum = 0f, propRightSum = 0f;
        int propsLeft = 0, propsRight = 0;

        float trackLeft = 1f, trackRight = 1f;
        boolean anyTrackLeft = false, anyTrackRight = false;

        float wheelLeftSum = 0f, wheelRightSum = 0f;
        // Ground contact of every wheel: x, z and how far the hull drops there (its radius when destroyed, else 0)
        double[] wheelX = new double[parts.size()], wheelZ = new double[parts.size()], wheelDrop = new double[parts.size()];
        int wheelCount = 0;
        // How far the hull's underside sits above the ground: where it comes to rest with its wheels gone
        double belly = Double.MAX_VALUE;
        // Only hull-mounted parts count: turret and gun boxes are placed in the turret's own frame
        String hullFrame = null;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).type() == PartType.BODY) hullFrame = parts.part(i).transform();
        }
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition d = parts.part(i);
            if (d.type() == PartType.WHEEL || d.type().isTrack() || !parts.enabled(i)) continue;
            if (!java.util.Objects.equals(d.transform(), hullFrame)) continue;
            belly = Math.min(belly, d.center()[1] - d.size()[1] * 0.5);
        }
        int wheelsLeft = 0, wheelsRight = 0, deadLeft = 0, deadRight = 0;

        float controlSum = 0f;
        int controls = 0;

        float gasSum = 0f, fanSum = 0f;
        int gasCells = 0, fans = 0, deadFans = 0;
        float fanLeftSum = 0f, fanRightSum = 0f;
        int fansLeft = 0, fansRight = 0;

        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i)) continue;
            PartDefinition def = parts.part(i);
            PartState st = parts.state(i);
            int s = st.ordinal();
            switch (def.type()) {
                case ENGINE -> {
                    engineSum += ENGINE[s];
                    engines++;
                    if (st == PartState.CRITICAL) engineCritical = true;
                }
                case PROPELLER -> {
                    propSum += PROPELLER[s];
                    props++;
                    if (st == PartState.DESTROYED) out.propellerDestroyed = true;
                    PartSide side = def.effectiveSide();
                    if (side == PartSide.LEFT) {
                        propLeftSum += PROPELLER[s];
                        propsLeft++;
                    } else if (side == PartSide.RIGHT) {
                        propRightSum += PROPELLER[s];
                        propsRight++;
                    }
                }
                case TRACK_LEFT -> {
                    anyTrackLeft = true;
                    trackLeft = Math.min(trackLeft, TRACK[s]);
                }
                case TRACK_RIGHT -> {
                    anyTrackRight = true;
                    trackRight = Math.min(trackRight, TRACK[s]);
                }
                case WHEEL -> {
                    wheelX[wheelCount] = def.center()[0];
                    wheelZ[wheelCount] = def.center()[2];
                    wheelDrop[wheelCount++] = st == PartState.DESTROYED
                            ? belly > 0.05 && belly < 4 ? belly : def.size()[1] * 0.5 : 0.0;
                    PartSide side = def.effectiveSide();
                    if (side == PartSide.RIGHT) {
                        wheelRightSum += WHEEL[s];
                        wheelsRight++;
                        if (st == PartState.DESTROYED) deadRight++;
                    } else {
                        // Unsided wheels count as left so they still affect speed
                        wheelLeftSum += WHEEL[s];
                        wheelsLeft++;
                        if (st == PartState.DESTROYED) deadLeft++;
                    }
                }
                case MAIN_ROTOR -> {
                    out.hasMainRotor = true;
                    out.lift = Math.min(out.lift, ROTOR_LIFT[s]);
                    if (st == PartState.DESTROYED) out.mainRotorDestroyed = true;
                }
                case TAIL_ROTOR -> {
                    out.hasTailRotor = true;
                    out.tailYawControl = Math.min(out.tailYawControl, TAIL_YAW_CONTROL[s]);
                    if (st == PartState.DESTROYED) out.tailRotorDestroyed = true;
                }
                case CONTROL_SURFACE -> {
                    controlSum += CONTROL[s];
                    controls++;
                }
                case TURRET_RING -> {
                    out.turretTraverse = Math.min(out.turretTraverse, TURRET[s]);
                    if (st == PartState.DESTROYED) {
                        out.turretJammed = true;
                        // A one-piece turret (e.g. the speedboat's) also lists the weapons it carries
                        for (String w : def.weapons()) {
                            if (w.indexOf('#') >= 0) out.disabledBarrels.add(w);
                            else out.disabledWeapons.add(w);
                        }
                    }
                }
                case MAIN_GUN -> {
                    // A warship mount (freeze_bones) stops on its own; the ship's other guns keep firing
                    if (!def.freezeBones().isEmpty() && def.weapons().isEmpty()) continue;
                    if (st == PartState.DESTROYED) {
                        if (def.weapons().isEmpty()) out.allWeaponsDisabled = true;
                        else for (String w : def.weapons()) {
                            if (w.indexOf('#') >= 0) out.disabledBarrels.add(w);
                            else out.disabledWeapons.add(w);
                        }
                    } else if (SPREAD[s] > 0f) {
                        out.gunSpread = Math.max(out.gunSpread, SPREAD[s]);
                        for (String w : def.weapons()) out.spreadWeapons.add(Modifiers.weaponName(w));
                    }
                }
                case GAS_CELL -> {
                    gasSum += GAS_CELL[s];
                    gasCells++;
                }
                case LIFT_FAN -> {
                    fanSum += FAN_LIFT[s];
                    fans++;
                    if (st == PartState.DESTROYED) deadFans++;
                    if (def.side() == PartSide.LEFT) {
                        fanLeftSum += FAN_LIFT[s];
                        fansLeft++;
                    } else if (def.side() == PartSide.RIGHT) {
                        fanRightSum += FAN_LIFT[s];
                        fansRight++;
                    }
                }
                case FUEL_TANK, AMMO_RACK -> {
                    // No function loss of their own; fire/detonation is handled by the fire logic.
                }
            }
        }

        // --- propulsion
        if (engines > 0 || props > 0) {
            out.hasEngine = engines > 0;
            float e = engines > 0 ? engineSum / engines : 1f;
            float p = props > 0 ? propSum / props : 1f;
            float total = e * p;
            out.engineOutput = total;
            if (total <= 0f) {
                out.propulsionDead = true;
            } else if (total < 1f) {
                out.powerDamping = 1f - (1f - total) * DAMPING_PER_LOSS;
            }
            if (engineCritical && !out.propulsionDead) {
                out.sputter = sputterTick(gameTime, seed);
            }
        }

        // --- sided propellers: the stronger side pushes the nose toward the weaker one
        if (propsLeft > 0 || propsRight > 0) {
            float l = propsLeft > 0 ? propLeftSum / propsLeft : 1f;
            float r = propsRight > 0 ? propRightSum / propsRight : 1f;
            out.airYawPull = (r - l) * -PROP_PULL_STRENGTH;
        }

        // --- airships
        if (gasCells > 0 || fans > 0) {
            out.airship = true;
            if (gasCells > 0) out.buoyancy = gasSum / gasCells;
            if (fans > 0) {
                out.fanLift = fanSum / fans;
                out.fansDestroyed = deadFans == fans;
                // Every fan gone falls the same way, just without the remaining fan to climb on
                out.fanSinking = deadFans > 0;
            }
            // One side's fans gone: the airship tilts toward the dead side and turns
            if (fansLeft > 0 && fansRight > 0 && !out.fansDestroyed) {
                float l = fanLeftSum / fansLeft, r = fanRightSum / fansRight;
                out.fanRoll = (l - r) * FAN_MAX_ROLL;
                out.fanYaw = (r - l) * FAN_YAW_SPIN;
            }
        }

        // --- tracks
        if (anyTrackLeft || anyTrackRight) {
            out.hasTracks = true;
            float l = anyTrackLeft ? trackLeft : 1f;
            float r = anyTrackRight ? trackRight : 1f;
            out.tractionLeft = l;
            out.tractionRight = r;
            if (l <= 0f && r <= 0f) {
                out.immobilized = true;
            } else if (l <= 0f || r <= 0f) {
                if (cfg.singleTrackImmobilizes()) {
                    out.immobilized = true;
                } else {
                    out.powerCap = SINGLE_TRACK_PIVOT;
                    out.steering = 0.3f;
                    out.yawPull = (r - l) * -PULL_STRENGTH;
                }
            } else {
                float mean = (l + r) * 0.5f;
                out.powerCap = Math.min(out.powerCap, mean);
                out.yawPull = (r - l) * -PULL_STRENGTH;
                out.steering = Math.min(l, r) < 1f ? 0.5f + 0.5f * Math.min(l, r) : 1f;
            }
        }

        // --- wheels
        if (wheelsLeft + wheelsRight > 0) {
            out.hasWheels = true;
            boolean leftAllDead = wheelsLeft > 0 && deadLeft == wheelsLeft;
            boolean rightAllDead = wheelsRight > 0 && deadRight == wheelsRight;
            float l = wheelsLeft > 0 ? wheelLeftSum / wheelsLeft : 1f;
            float r = wheelsRight > 0 ? wheelRightSum / wheelsRight : 1f;
            out.tractionLeft = Math.min(out.tractionLeft, l);
            out.tractionRight = Math.min(out.tractionRight, r);
            fitWheelPose(wheelX, wheelZ, wheelDrop, wheelCount, out);
            if (leftAllDead || rightAllDead) {
                out.immobilized = true;
            } else {
                // Missing wheels drag on top of the worn ones: speed and steering drop with the share of wheels gone
                float gone = (deadLeft + deadRight) / (float) (wheelsLeft + wheelsRight);
                out.powerCap = Math.min(out.powerCap, (l + r) * 0.5f * (1f - MISSING_WHEEL_SPEED * gone));
                out.steering = Math.min(out.steering, 1f - MISSING_WHEEL_STEERING * gone);
                out.yawPull += (r - l) * -PULL_STRENGTH;
            }
        }

        if (out.immobilized) {
            out.powerCap = 0f;
            out.steering = 0f;
            out.yawPull = 0f;
        }

        if (controls > 0) out.controlAuthority = controlSum / controls;
        if (out.turretJammed) out.turretTraverse = 0f;
    }

    /** Short deterministic misfire bursts: 3 ticks out of every 40, phase-shifted per vehicle. */
    public static boolean sputterTick(long gameTime, int seed) {
        long phase = Math.floorMod(gameTime + (long) seed * 7919L, 40L);
        return phase < 3;
    }

    /**
     * Broken wheels drop the hull at their corner by their radius. Fits a plane through the drop at every wheel
     * (least squares) and turns it into the hull's sink at the wheel centroid plus a roll (x slope) and pitch
     * (z slope). Two broken wheels on one side lean the hull that way; every wheel gone sets it down level.
     */
    static void fitWheelPose(double[] x, double[] z, double[] drop, int n, Modifiers out) {
        float[] pose = fitPlane(x, z, drop, n);
        if (pose[0] <= 0) return;
        out.wheelSink = pose[0];
        out.wheelPitch = clampTilt(pose[1]);
        out.wheelRoll = clampTilt(pose[2]);
    }

    /**
     * Least-squares plane through a downward displacement {@code drop} at each wheel ({@code x}, {@code z} in the
     * hull frame). Returns {mean drop, pitch, roll} with the angles in degrees as hull-local rotations: about Z,
     * y' = x sin(a), so dropping the +x side needs a = atan(-slopeX); about X, y' = -z sin(a), so a = atan(slopeZ).
     */
    public static float[] fitPlane(double[] x, double[] z, double[] drop, int n) {
        if (n == 0) return new float[3];
        double mx = 0, mz = 0, md = 0;
        for (int i = 0; i < n; i++) {
            mx += x[i];
            mz += z[i];
            md += drop[i];
        }
        mx /= n;
        mz /= n;
        md /= n;
        double sxx = 0, szz = 0, sxz = 0, sxd = 0, szd = 0;
        for (int i = 0; i < n; i++) {
            double dx = x[i] - mx, dz = z[i] - mz, dd = drop[i] - md;
            sxx += dx * dx;
            szz += dz * dz;
            sxz += dx * dz;
            sxd += dx * dd;
            szd += dz * dd;
        }
        double slopeX = 0, slopeZ = 0;
        double det = sxx * szz - sxz * sxz;
        if (det > 1e-6) {
            slopeX = (sxd * szz - szd * sxz) / det;
            slopeZ = (szd * sxx - sxd * sxz) / det;
        } else if (sxx > 1e-6) {
            slopeX = sxd / sxx; // wheels on one axle: lean only
        } else if (szz > 1e-6) {
            slopeZ = szd / szz;
        }
        return new float[] {(float) md, (float) Math.toDegrees(Math.atan(slopeZ)), (float) Math.toDegrees(Math.atan(-slopeX))};
    }

    private static float clampTilt(float deg) {
        return Math.max(-WHEEL_MAX_TILT, Math.min(WHEEL_MAX_TILT, deg));
    }
}
