package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.damage.Modifiers;
import com.componentdamage.core.part.VehicleParts;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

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
    /** Spin-out without a tail rotor: yaw speed (degrees/tick) builds up by this much per airborne tick, to the max. */
    private static final float TAIL_SPIN_RAMP = 0.15f;
    private static final float TAIL_SPIN_MAX = 8f;
    /** Without a tail rotor: climb speed (blocks/tick) still possible while the spin is slow, and fall speed at full spin. */
    private static final double TAIL_CLIMB = 0.25;
    private static final double TAIL_FALL = 0.4;
    /** Extra sink per tick of an airship with every gas cell gone (SBW's airship drag settles it near 10x this). */
    private static final double AIRSHIP_SINK = 0.02;
    /** Fastest sink our gas cell damage can cause (blocks/tick). */
    private static final double AIRSHIP_SINK_TERMINAL = -0.5;
    /** Extra sink per tick, and its speed cap, of an airship with a lost lift fan that is not climbing. */
    private static final double FAN_SINK = 0.03;
    private static final double FAN_SINK_TERMINAL = -1.4;
    /** Nose-down angle (degrees) of the lost-fan dive and ticks until it is at full strength. */
    private static final float FAN_DIVE_PITCH = 25f;
    private static final int FAN_DIVE_RAMP = 100;
    /** Dive speeds (blocks/tick) at ground impact: from FAN_CRASH_SPEED the airship is destroyed, below it it takes
     *  up to FAN_IMPACT_DAMAGE of its max health (scaled by speed), and below FAN_IMPACT_MIN_SPEED nothing. */
    private static final double FAN_CRASH_SPEED = 0.8;
    private static final double FAN_IMPACT_MIN_SPEED = 0.2;
    private static final float FAN_IMPACT_DAMAGE = 0.3f;
    /** Blocks below the hitbox that count as touching the ground for the lost-fan impact. */
    private static final double FAN_GROUND_RANGE = 3.0;
    /**
     * Airship climb input, {@code VehicleEntity.liftSpeed} (SBW 0.8.9.2+, the only versions with airships). Looked up
     * once by name; null on older SBW, where the climb cap is simply skipped.
     */
    private static final MethodHandle GET_LIFT = liftAccessor("getLiftSpeed", MethodType.methodType(float.class));
    private static final MethodHandle SET_LIFT = liftAccessor("setLiftSpeed", MethodType.methodType(void.class, float.class));

    private MovementHandler() {
    }

    /** Propeller/rotor spin written through SBW's propellerRot setter: frozen once a propeller or main rotor is destroyed. */
    public static float propellerRotation(VehicleEntity vehicle, float oldValue, float newValue) {
        Modifiers m = PartManager.modifiers(vehicle);
        return m != null && (m.propellerDestroyed || m.mainRotorDestroyed) ? oldValue : newValue;
    }

    private static MethodHandle liftAccessor(String name, MethodType type) {
        try {
            return MethodHandles.lookup().findVirtual(VehicleEntity.class, name, type);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Ground impact of an airship with a lost lift fan, judged on the server from its position (the driving client
     * moves it, so server-side motion and onGround are unreliable). An impact is a fast descent that stops near the
     * ground, which also catches SBW pulling the airship up just before touchdown: fast destroys it like the crash
     * sequence, slow only deals impact damage.
     */
    private static void fanImpact(VehicleEntity vehicle, PartRuntime rt, ServerLevel level) {
        Vec3 pos = vehicle.position();
        Vec3 last = rt.fanLastPos;
        rt.fanLastPos = pos;
        if (last == null) return;
        Vec3 d = pos.subtract(last);
        double fall = rt.fanFallSpeed;
        boolean stopped = d.y > -fall * 0.5;
        if (fall > FAN_IMPACT_MIN_SPEED && stopped && (vehicle.onGround() || vehicle.horizontalCollision
                || !level.noCollision(vehicle, vehicle.getBoundingBox().expandTowards(0, -FAN_GROUND_RANGE, 0)))) {
            rt.fanFallSpeed = 0;
            rt.fanDiveTicks = 0;
            if (fall >= FAN_CRASH_SPEED) {
                AirshipCrashHandler.destroyOnImpact(vehicle, level);
            } else {
                vehicle.hurt(level.damageSources().fall(), (float) (vehicle.getMaxHealth() * FAN_IMPACT_DAMAGE * fall / FAN_CRASH_SPEED));
            }
            return;
        }
        // Speed of a descent (whole movement, so a steep dive counts its forward speed too); 0 while level or climbing
        rt.fanFallSpeed = d.y < -0.05 && d.length() < 10 ? d.length() : 0;
    }

    /** The airship's climb input (positive = up), 0 when unavailable. */
    private static float climbInput(VehicleEntity vehicle) {
        if (GET_LIFT == null) return 0f;
        try {
            return (float) GET_LIFT.invoke(vehicle);
        } catch (Throwable ignored) {
            return 0f;
        }
    }

    /** Caps an airship's climb input at what its gas cells and lift fans can still give. */
    private static void capLift(VehicleEntity vehicle, Modifiers m) {
        float climb = m.buoyancy * m.fanLift;
        if (climb >= 1f || GET_LIFT == null || SET_LIFT == null) return;
        try {
            float lift = (float) GET_LIFT.invoke(vehicle);
            if (lift > climb) SET_LIFT.invoke(vehicle, climb);
        } catch (Throwable ignored) {
            // Fail soft: the airship keeps SBW's climb
        }
    }

    /**
     * The drop is real: SBW's collision box loses its bottom (floorLift) and the vehicle falls onto what holds it.
     * When it grows back (wheels repaired, hull levelling) it would reach into the ground, so the vehicle is lifted by
     * the same amount first.
     */
    private static void updateBox(VehicleEntity vehicle, PartRuntime rt) {
        float before = Math.max(0f, rt.prevFloorLift), after = Math.max(0f, rt.floorLift);
        if (after < before && !vehicle.level().isClientSide) {
            vehicle.setPos(vehicle.getX(), vehicle.getY() + (before - after), vehicle.getZ());
        }
        // A hull hanging over an edge slides off it
        if ((rt.slideX != 0 || rt.slideZ != 0) && !vehicle.level().isClientSide) {
            Vec3 dm = vehicle.getDeltaMovement();
            vehicle.setDeltaMovement(dm.x + rt.slideX, dm.y, dm.z + rt.slideZ);
        }
    }

    /** How far the floor of SBW's collision box is raised (see the getOBBs hook). */
    public static double floorLift(VehicleEntity vehicle) {
        return Math.max(0f, PartManager.runtime(vehicle).floorLift);
    }

    /** Hull share lost per tick while scraping along at {@link #SCRAPE_FULL_SPEED} with its whole weight on the hull. */
    private static final float SCRAPE_DAMAGE = 0.0015f;
    private static final double SCRAPE_FULL_SPEED = 0.3;

    /**
     * A hull whose underside touches the ground and is still driven along grinds on it: it loses health with speed
     * and the share of its weight on the hull, and throws sparks where it drags.
     */
    private static void scrapeHull(VehicleEntity vehicle, PartRuntime rt) {
        if (!(vehicle.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        if (rt.hullLoad < 0.008f || !vehicle.onGround()) return;
        double speed = vehicle.getDeltaMovement().horizontalDistance();
        if (speed < 0.05) return;
        float depth = Mth.clamp(rt.hullLoad / 0.08f, 0.2f, 1f);
        float damage = (float) (vehicle.getMaxHealth() * SCRAPE_DAMAGE * depth * Math.min(speed / SCRAPE_FULL_SPEED, 1.5));
        com.componentdamage.core.part.VehicleParts parts = PartManager.peek(vehicle);
        int body = parts == null ? -1 : com.componentdamage.core.damage.DamageModel.bodyIndex(parts);
        if (body >= 0) {
            parts.damage(body, damage);
            PartManager.commit(vehicle, parts);
        } else {
            rt.reentrant = true;
            try {
                vehicle.onHurt(damage, null, false);
            } finally {
                rt.reentrant = false;
            }
        }
        // Sparks where the hull drags (its contact point across the hull)
        double side = Mth.clamp(rt.hullContactX, -vehicle.getBbWidth() * 0.45, vehicle.getBbWidth() * 0.45);
        float yaw = vehicle.getYRot() * Mth.DEG_TO_RAD;
        double x = vehicle.getX() + side * Mth.cos(yaw), z = vehicle.getZ() + side * Mth.sin(yaw);
        double along = vehicle.getBbWidth() * 0.4;
        level.sendParticles(SbwParticles.spark(), x, vehicle.getY() + 0.1, z, 2 + (int) (depth * 4),
                Math.abs(Mth.sin(yaw)) * along + 0.2, 0.05, Math.abs(Mth.cos(yaw)) * along + 0.2, 0.15);
    }

    /** Whether the hull body is posed (cheap check for the transform and render hooks). */
    public static boolean hasWheelPose(VehicleEntity vehicle) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (rt.suppressWheelPose) return false;
        return rt.wheelRoll != 0f || rt.prevWheelRoll != 0f || rt.wheelPitch != 0f || rt.prevWheelPitch != 0f
                || rt.poseLift != 0f || rt.prevPoseLift != 0f;
    }

    /**
     * Applies the hull pose in the hull's own frame, after SBW's position, yaw, pitch and roll: the lift that keeps
     * the collision box's tilted corners out of the ground, then pitch and roll about the hull origin (ground level,
     * centre). Used for the vehicle transform (hitboxes, turret, seats); {@code WheelPoseRender} does the same to the
     * model, so they stay together. The drop itself is real (the collision box floor rises, see floorLift).
     */
    public static void wheelPose(VehicleEntity vehicle, float partialTick, org.joml.Matrix4d mat) {
        float[] p = wheelPose(vehicle, partialTick);
        // These transforms sit at SBW's rotation pivot, getRotateOffsetHeight() above the hull origin
        double h = vehicle.getRotateOffsetHeight();
        mat.translate(0, -h + p[3], 0);
        mat.rotateX(Math.toRadians(p[1]));
        mat.rotateZ(Math.toRadians(p[2]));
        mat.translate(0, h, 0);
    }

    /** The hull pose at {@code partialTick}: {drop (blocks), pitch (degrees), roll (degrees), lift (blocks)}. */
    public static float[] wheelPose(VehicleEntity vehicle, float partialTick) {
        PartRuntime rt = PartManager.runtime(vehicle);
        return new float[] {Mth.lerp(partialTick, rt.prevWheelSink, rt.wheelSink),
                Mth.lerp(partialTick, rt.prevWheelPitch, rt.wheelPitch), Mth.lerp(partialTick, rt.prevWheelRoll, rt.wheelRoll),
                Mth.lerp(partialTick, rt.prevPoseLift, rt.poseLift)};
    }

    public static void beforeTravel(VehicleEntity vehicle) {
        BoatSinkHandler.beforeTravel(vehicle);
        PartRuntime rt = PartManager.runtime(vehicle);
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null) return;
        rt.preXRot = vehicle.getXRot();
        rt.preYRot = vehicle.getYRot();
        rt.preRoll = vehicle.getRoll();
        rt.preX = vehicle.getX();
        rt.preZ = vehicle.getZ();
        if (vehicle.isWreck()) return;
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null || !m.anyEffect()) return;
        if (m.airship) capLift(vehicle, m);
        if (!(m.hasTracks || m.hasWheels)) return;
        // SBW raises the throttle and applies thrust inside the same travel() call, so a clamp applied only at
        // RETURN lags one tick behind and lets the vehicle creep. Clamp the carried-over power here as well.
        float power = vehicle.getPower();
        float limit = m.immobilized ? 0f : m.powerCap;
        if (m.propulsionDead && !Float.isNaN(rt.deadPower)) limit = Math.min(limit, rt.deadPower);
        if (Math.abs(power) > limit) vehicle.setPower(Mth.clamp(power, -limit, limit));
    }

    private static boolean driveInput(VehicleEntity vehicle) {
        return vehicle.forwardInputDown() || vehicle.backInputDown() || vehicle.leftInputDown() || vehicle.rightInputDown();
    }

    public static void afterTravel(VehicleEntity vehicle) {
        BoatSinkHandler.tick(vehicle);
        if (vehicle.isWreck()) {
            AirshipCrashHandler.tick(vehicle);
            return;
        }
        if (BalloonHandler.tick(vehicle)) return;
        Modifiers m = PartManager.modifiers(vehicle);
        if (m != null) Handbrake.tick(vehicle, m, PartManager.runtime(vehicle));
        if (m == null || !m.anyEffect()) {
            PartRuntime idle = PartManager.runtime(vehicle);
            idle.deadPower = Float.NaN;
            Suspension.tick(vehicle, idle);
            updateBox(vehicle, idle);
            return;
        }
        PartRuntime rt = PartManager.runtime(vehicle);
        boolean ground = m.hasTracks || m.hasWheels;
        // The hull body: carried by its springs, onto its underside where wheels are gone (see Suspension)
        Suspension.tick(vehicle, rt);
        updateBox(vehicle, rt);
        scrapeHull(vehicle, rt);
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
                    if (driveInput(vehicle)) {
                        // SBW applies this tick's throttle step inside travel(), after our clamp: undo that move too
                        vehicle.setPos(rt.preX, vehicle.getY(), rt.preZ);
                        vehicle.setDeltaMovement(0, dm.y, 0);
                    } else {
                        vehicle.setDeltaMovement(dm.x * 0.5, dm.y, dm.z * 0.5);
                    }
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
            if (m.hasTailRotor && m.tailYawControl < 1f) {
                // Damaged tail rotor: the pilot's yaw input loses authority (none once destroyed). No spin.
                vehicle.setDeltaRot(vehicle.getDeltaRot() * m.tailYawControl);
                vehicle.setYRot(rt.preYRot + Mth.wrapDegrees(vehicle.getYRot() - rt.preYRot) * m.tailYawControl);
            }
            if (m.tailRotorDestroyed && !vehicle.onGround()) {
                // Destroyed tail rotor: a slow, building spin-out and no more climbing, so it spirals down
                rt.tailSpin = Math.min(TAIL_SPIN_MAX, rt.tailSpin + TAIL_SPIN_RAMP * Math.min(rotor, 1f));
                vehicle.setYRot(vehicle.getYRot() + rt.tailSpin);
                Vec3 dm = vehicle.getDeltaMovement();
                // Lift fades as the spin builds: it can still take off and climb while slow, then drops faster and faster
                double f = rt.tailSpin / TAIL_SPIN_MAX;
                double maxY = TAIL_CLIMB * (1 - f) - TAIL_FALL * f;
                vehicle.setDeltaMovement(dm.x * 0.95, Math.min(dm.y, maxY), dm.z * 0.95);
                // Stay level: no tilting (SBW would otherwise turn the lean into a sideways slide)
                vehicle.setXRot(vehicle.getXRot() * 0.8f);
                vehicle.setZRot(vehicle.getRoll() * 0.8f);
            } else {
                rt.tailSpin = 0f;
            }
        }

        // --- control surfaces (aircraft): scale this tick's pitch/roll change; on airships (fins) also the turn
        if (m.controlAuthority < 1f) {
            float a = m.controlAuthority;
            vehicle.setXRot(rt.preXRot + Mth.wrapDegrees(vehicle.getXRot() - rt.preXRot) * a);
            vehicle.setZRot(rt.preRoll + Mth.wrapDegrees(vehicle.getRoll() - rt.preRoll) * a);
            if (m.airship && !ground) {
                vehicle.setDeltaRot(vehicle.getDeltaRot() * a);
                vehicle.setYRot(rt.preYRot + Mth.wrapDegrees(vehicle.getYRot() - rt.preYRot) * a);
            }
        }

        // --- uneven sided propellers: thrust from one side turns the vehicle
        if (m.airYawPull != 0f && !vehicle.onGround()) {
            double forward = vehicle.getDeltaMovement().dot(vehicle.getViewVector(1f));
            vehicle.setYRot(vehicle.getYRot() + m.airYawPull * (float) forward);
        }

        // --- airships: SBW's airship engine has no gravity, lift comes from liftSpeed (capped in beforeTravel).
        // Lost gas cells add a steady sink, settling into a hard but survivable descent with every cell gone.
        if (m.airship && m.buoyancy < 1f && !vehicle.onGround()) {
            Vec3 dm = vehicle.getDeltaMovement();
            double y = dm.y - (1f - m.buoyancy) * AIRSHIP_SINK;
            y = Math.max(y, Math.min(dm.y, AIRSHIP_SINK_TERMINAL));
            vehicle.setDeltaMovement(dm.x, y, dm.z);
        }
        if (m.airship) capLift(vehicle, m);

        // --- airships: a lost lift fan makes the airship sink fairly fast; climbing on the remaining fan holds it
        // up but tilts it harder. One side's fans gone tilts the hull toward that side and turns it.
        boolean climbing = m.fanSinking && climbInput(vehicle) > 0f;
        if (m.fanSinking && !climbing && !vehicle.onGround()) {
            // Nose dive that gets steeper and faster the longer it lasts
            rt.fanDiveTicks++;
            float ramp = Math.min(rt.fanDiveTicks / (float) FAN_DIVE_RAMP, 1f);
            if (vehicle.isControlledByLocalInstance()) {
                vehicle.setXRot(vehicle.getXRot() + Mth.clamp(FAN_DIVE_PITCH * ramp - vehicle.getXRot(), -0.5f, 0.5f));
            }
            Vec3 dm = vehicle.getDeltaMovement().add(vehicle.getViewVector(1f).scale(0.02 * ramp));
            double y = Math.max(dm.y - FAN_SINK * (1 + 2 * ramp), Math.min(dm.y, FAN_SINK_TERMINAL));
            vehicle.setDeltaMovement(dm.x, y, dm.z);
        } else {
            rt.fanDiveTicks = climbing ? Math.max(0, rt.fanDiveTicks - 2) : 0;
        }
        if (m.fanSinking && vehicle.level() instanceof ServerLevel level) fanImpact(vehicle, rt, level);
        // Only the side that moves the airship (the driver's client, or the server when nobody drives) tilts and
        // turns it: the server doing it as well fights the driver's own rotation and makes turning jitter
        if (m.fanRoll != 0f && !vehicle.onGround() && vehicle.isControlledByLocalInstance()) {
            float roll = vehicle.getRoll();
            float target = climbing ? m.fanRoll * 1.5f : m.fanRoll;
            vehicle.setZRot(roll + Mth.clamp(target - roll, -1.5f, 1.5f));
            vehicle.setYRot(vehicle.getYRot() + m.fanYaw);
        }
        // Every lift fan gone: destroy the airship, which starts the crash sequence
        if (m.fansDestroyed && !vehicle.onGround() && !vehicle.level().isClientSide()) {
            // Keep the part-health sync from undoing this before SBW turns it into a wreck (it would just hover)
            rt.forcedDeath = true;
            vehicle.setHealth(0f);
        }

        vehicle.setPower(power);
    }
}
