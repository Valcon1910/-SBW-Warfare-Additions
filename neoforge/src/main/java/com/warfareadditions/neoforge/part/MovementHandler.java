package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.damage.Modifiers;
import com.warfareadditions.core.part.VehicleParts;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Applies part modifiers around SBW's {@code VehicleEntity.travel()} (engine/track/wheel/rotor code). Runs on both
 * sides with synced state, because the driving client is authoritative for the vehicle's position.
 */
public final class MovementHandler {
    /** Throttle envelope decay per tick after propulsion died: ground vehicles coast, rotors spin down. */
    private static final float GROUND_DEAD_DECAY = 0.85f;
    private static final float AIR_DEAD_DECAY = 0.97f;
    /** Helicopter rotor speed considered "full" (SBW's helicopter throttle tops out around 0.12). */
    private static final float HELI_FULL_ROTOR = 0.12f;
    /** Terminal sink speed (blocks/tick) of a helicopter with a destroyed main rotor: a hard but survivable crash. */
    private static final double ROTOR_CRASH_TERMINAL = -0.55;

    private MovementHandler() {
    }

    /** Propeller/rotor spin written through SBW's propellerRot setter: frozen once a propeller or main rotor is destroyed. */
    public static float propellerRotation(VehicleEntity vehicle, float oldValue, float newValue) {
        Modifiers m = PartManager.modifiers(vehicle);
        return m != null && (m.propellerDestroyed || m.mainRotorDestroyed) ? oldValue : newValue;
    }

    public static void beforeTravel(VehicleEntity vehicle) {
        PartRuntime rt = PartManager.runtime(vehicle);
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null) return;
        rt.preXRot = vehicle.getXRot();
        rt.preYRot = vehicle.getYRot();
        rt.preRoll = vehicle.getRoll();
        if (vehicle.isWreck()) return;
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null || !m.anyEffect() || !(m.hasTracks || m.hasWheels)) return;
        // SBW raises the throttle and applies thrust inside the same travel() call, so a clamp applied only at
        // RETURN lags one tick behind and lets the vehicle creep. Clamp the carried-over power here as well.
        float power = vehicle.getPower();
        float limit = m.immobilized ? 0f : m.powerCap;
        if (m.propulsionDead && !Float.isNaN(rt.deadPower)) limit = Math.min(limit, rt.deadPower);
        if (Math.abs(power) > limit) vehicle.setPower(Mth.clamp(power, -limit, limit));
    }

    public static void afterTravel(VehicleEntity vehicle) {
        if (vehicle.isWreck()) {
            AirshipCrashHandler.tick(vehicle);
            return;
        }
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null || !m.anyEffect()) {
            PartManager.runtime(vehicle).deadPower = Float.NaN;
            return;
        }
        PartRuntime rt = PartManager.runtime(vehicle);
        boolean ground = m.hasTracks || m.hasWheels;
        float power = vehicle.getPower();

        // --- propulsion
        if (m.propulsionDead || m.mainRotorDestroyed) {
            float decay = m.hasMainRotor || !ground ? AIR_DEAD_DECAY : GROUND_DEAD_DECAY;
            float envelope = Float.isNaN(rt.deadPower) ? Math.abs(power) : rt.deadPower * decay;
            rt.deadPower = envelope < 1.0e-4f ? 0f : envelope;
            power = Mth.clamp(power, -rt.deadPower, rt.deadPower);
        } else {
            rt.deadPower = Float.NaN;
            if (m.powerDamping < 1f) power *= m.powerDamping;
            if (m.sputter) power *= 0.7f;
        }

        // --- ground locomotion
        if (ground) {
            if (m.immobilized) {
                power = 0f;
                vehicle.setDeltaRot(0f);
                // SBW already integrated this tick's steering into the yaw: undo it
                vehicle.setYRot(rt.preYRot);
                if (vehicle.onGround()) {
                    Vec3 dm = vehicle.getDeltaMovement();
                    vehicle.setDeltaMovement(dm.x * 0.5, dm.y, dm.z * 0.5);
                }
            } else {
                if (m.powerCap < 1f) power = Mth.clamp(power, -m.powerCap, m.powerCap);
                if (m.steering < 1f) {
                    vehicle.setDeltaRot(vehicle.getDeltaRot() * m.steering);
                    vehicle.setYRot(rt.preYRot + Mth.wrapDegrees(vehicle.getYRot() - rt.preYRot) * m.steering);
                }
                if (m.yawPull != 0f && vehicle.onGround()) {
                    double forward = vehicle.getDeltaMovement().dot(vehicle.getViewVector(1f));
                    vehicle.setYRot(vehicle.getYRot() + m.yawPull * (float) forward);
                }
            }
        }

        // --- rotorcraft
        if (m.hasMainRotor || m.hasTailRotor) {
            float rotor = Mth.clamp(vehicle.getSynchedPropellerRot() / HELI_FULL_ROTOR, 0f, 1.25f);
            if (m.hasMainRotor && m.lift < 1f && !vehicle.onGround()) {
                Vec3 dm = vehicle.getDeltaMovement();
                double sink = (1f - m.lift) * 0.04 * rotor;
                double y = dm.y - sink;
                if (m.mainRotorDestroyed) {
                    // Rotor spin-down (throttle envelope above) plus a terminal velocity: a hard but not
                    // instantly fatal descent
                    y = Math.max(y, ROTOR_CRASH_TERMINAL);
                }
                vehicle.setDeltaMovement(dm.x, y, dm.z);
            }
            if (m.hasTailRotor && m.tailYawDrift > 0f && !vehicle.onGround()) {
                vehicle.setYRot(vehicle.getYRot() + m.tailYawDrift * rotor);
            }
        }

        // --- control surfaces (aircraft): scale this tick's pitch/roll change
        if (m.controlAuthority < 1f) {
            float a = m.controlAuthority;
            vehicle.setXRot(rt.preXRot + Mth.wrapDegrees(vehicle.getXRot() - rt.preXRot) * a);
            vehicle.setZRot(rt.preRoll + Mth.wrapDegrees(vehicle.getRoll() - rt.preRoll) * a);
        }

        vehicle.setPower(power);
    }
}
