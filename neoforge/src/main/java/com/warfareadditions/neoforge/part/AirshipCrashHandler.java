package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.client.particle.CustomCloudOption;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.effect.AirshipCrash;
import com.warfareadditions.core.effect.FireScale;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Crash sequence of airships (SBW 0.8.9.2 {@code Type: AirShip}, e.g. the Kirov) destroyed in the air. SBW only marks
 * them as a wreck, lets them sink level and fires its death explosion on touchdown. On top of that: a chain of blasts
 * along the hull, a nose-down dive with a fire and smoke trail, impact fireballs and, by default, the removal of the
 * wreck. Runs from {@code travel()} RETURN for wrecks; the dive runs on both sides (the driving client is
 * authoritative for position), the blasts, particles and removal on the server only.
 */
public final class AirshipCrashHandler {
    /** Persistent data: ticks since the crash began (so a reload does not replay the blasts). */
    private static final String TAG_TICK = "wa_airship_crash";
    /** Persistent data: crash tick of the impact. */
    private static final String TAG_IMPACT = "wa_airship_impact";
    /** Players this far away still see the trail (the Kirov is huge and is watched from afar). */
    private static final double TRAIL_RANGE_SQR = 512.0 * 512.0;
    private static final Obb BOX = new Obb();

    private AirshipCrashHandler() {
    }

    public static boolean isAirship(VehicleEntity vehicle) {
        // VehicleType.AIRSHIP only exists in SBW 0.8.9.2 and we compile against 0.8.9-final
        return "AIRSHIP".equals(vehicle.getVehicleType().name());
    }

    /**
     * True while the sequence must not be cut short: from the first blast until the wreck is removed. SBW discards a
     * wreck whose health reaches -max health, which our own blasts or ground fire could otherwise cause mid-dive.
     */
    public static boolean ignoresDamage(VehicleEntity vehicle) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (rt.crashTick < 0) return false;
        return rt.impactTick < 0 || WAConfig.get().airshipCrashRemoveOnImpact();
    }

    /** Called for wrecks after SBW's travel(). */
    public static void tick(VehicleEntity vehicle) {
        WAConfig cfg = WAConfig.get();
        if (!cfg.airshipCrashEnabled() || !isAirship(vehicle)) return;
        PartRuntime rt = PartManager.runtime(vehicle);
        ServerLevel level = vehicle.level() instanceof ServerLevel s ? s : null;
        if (rt.crashTick < 0 && !start(vehicle, rt, level)) return;

        int t = rt.crashTick;
        if (rt.impactTick < 0) {
            dive(vehicle, t, cfg);
            if (level != null) {
                if (AirshipCrash.isBlastTick(t, cfg.airshipCrashBlasts())) blast(vehicle, t / AirshipCrash.BLAST_INTERVAL, cfg);
                if (t % 2 == 0) trail(vehicle, level, t, true);
                if (vehicle.onGround() || vehicle.isInWater() || vehicle.isInLava() || vehicle.horizontalCollision
                        || t >= AirshipCrash.MAX_FALL_TICKS) {
                    if (cfg.airshipCrashRemoveOnImpact()) {
                        destroyOnImpact(vehicle, level);
                        return;
                    }
                    impact(vehicle);
                    rt.impactTick = t;
                }
            }
        } else if (level != null) {
            int since = t - rt.impactTick;
            if (AirshipCrash.isImpactBlastTick(since)) blast(vehicle, 100 + since, cfg);
            if (since < AirshipCrash.REMOVE_DELAY && since % 3 == 0) trail(vehicle, level, t, false);
            if (cfg.airshipCrashRemoveOnImpact() && since >= AirshipCrash.REMOVE_DELAY) {
                rt.crashRemoved = true;
                vehicle.generateWreckageLoot();
                vehicle.discard();
                return;
            }
        }
        rt.crashTick++;
        if (level != null) {
            CompoundTag data = vehicle.getPersistentData();
            data.putInt(TAG_TICK, rt.crashTick);
            data.putInt(TAG_IMPACT, rt.impactTick);
        }
    }

    /** Ground impact: destroy the airship first, then let the explosions go off where it hit. */
    public static void destroyOnImpact(VehicleEntity vehicle, ServerLevel level) {
        if (vehicle.isRemoved()) return;
        WAConfig cfg = WAConfig.get();
        PartManager.runtime(vehicle).crashRemoved = true;
        vehicle.generateWreckageLoot();
        vehicle.discard();
        impact(vehicle);
        for (int i = 0; i < AirshipCrash.IMPACT_BLASTS; i++) blast(vehicle, 100 + i, cfg);
        trail(vehicle, level, 0, false);
    }

    /** Small puff for airships SBW removes outright on death ({@code NoWreck}, e.g. the Air Sheep). */
    public static void onRemoved(VehicleEntity vehicle) {
        if (!(vehicle.level() instanceof ServerLevel level) || vehicle.getRemovalReason() != Entity.RemovalReason.DISCARDED) return;
        if (!vehicle.isWreck() || !WAConfig.get().airshipCrashEnabled() || !isAirship(vehicle)) return;
        if (PartManager.runtime(vehicle).crashRemoved || !vehicle.computed().getDestroyInfo().getNoWreck()) return;
        Vec3 c = vehicle.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.POOF, c.x, c.y, c.z, 16, 0.6, 0.6, 0.6, 0.08);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), vehicle.getSoundSource(), 0.6f, 1.5f);
    }

    /** Begins the sequence for an airship wrecked in the air; airships destroyed on the ground keep SBW's death. */
    private static boolean start(VehicleEntity vehicle, PartRuntime rt, ServerLevel level) {
        if (level != null) {
            CompoundTag data = vehicle.getPersistentData();
            if (data.contains(TAG_TICK)) {
                rt.crashTick = data.getInt(TAG_TICK);
                rt.impactTick = data.contains(TAG_IMPACT) ? data.getInt(TAG_IMPACT) : -1;
                return true;
            }
        }
        if (vehicle.onGround() || vehicle.getSympatheticDetonated()) return false;
        rt.crashTick = 0;
        rt.impactTick = -1;
        return true;
    }

    private static void dive(VehicleEntity vehicle, int t, WAConfig cfg) {
        if (vehicle.onGround() || vehicle.isInWater()) return;
        // Nobody climbs out of a falling wreck
        vehicle.setUpInputDown(false);
        vehicle.setDownInputDown(false);
        vehicle.setXRot(AirshipCrash.nextPitch(t, vehicle.getXRot(), (float) cfg.airshipCrashDiveAngle()));
        vehicle.setZRot(AirshipCrash.nextRoll(t, vehicle.getRoll(), AirshipCrash.side(vehicle.getUUID().hashCode())));
        Vec3 dm = vehicle.getDeltaMovement()
                .add(vehicle.getViewVector(1f).scale(AirshipCrash.forwardAccel(t)))
                .add(0, -AirshipCrash.downAccel(t), 0);
        if (dm.length() > AirshipCrash.TERMINAL_SPEED) dm = dm.normalize().scale(AirshipCrash.TERMINAL_SPEED);
        vehicle.setDeltaMovement(dm);
    }

    /** Touchdown, a wall or the time limit: make sure SBW's death explosion went off (it only checks for ground and fluids). */
    private static void impact(VehicleEntity vehicle) {
        if (!vehicle.getSympatheticDetonated()) {
            vehicle.setSympatheticDetonated(true);
            vehicle.vehicleExplosion(vehicle.computed().getDestroyInfo());
            vehicle.ejectPassengers();
        }
    }

    private static void blast(VehicleEntity vehicle, int n, WAConfig cfg) {
        float radius = (float) cfg.airshipCrashBlastRadius();
        if (radius <= 0f) return;
        vehicle.createCustomExplosion()
                .position(hullPoint(vehicle, n))
                .radius(radius)
                .damage((float) cfg.airshipCrashBlastDamage())
                .keepBlock()
                .explode();
    }

    /** Fire and smoke from two hull boxes per call, sent with the long-distance flag. */
    private static void trail(VehicleEntity vehicle, ServerLevel level, int t, boolean fire) {
        Vec3 a = hullPoint(vehicle, t);
        Vec3 b = hullPoint(vehicle, t + 1);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(vehicle) > TRAIL_RANGE_SQR) continue;
            emit(level, player, ParticleTypes.LARGE_SMOKE, a, 4, 1.2, 0.03);
            emit(level, player, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, b, 1, 0.8, 0.01);
            if (fire) {
                // SBW's fire clouds, sized to the burning hull box
                float scale = FireScale.of(hullBox(vehicle, t), PartType.BODY);
                emit(level, player, new CustomCloudOption(1.0f, 0.1f, 0.0f, FireScale.lifetime(scale, 240), FireScale.size(scale, 2.5f), -0.07f, true, true),
                        a, 2, 1.0, 0.02);
                emit(level, player, new CustomCloudOption(1.0f, 0.35f, 0.0f, FireScale.lifetime(scale, 80), FireScale.size(scale, 1.5f), -0.07f, false, true),
                        b, 2, 0.8, 0.02);
            }
        }
    }

    private static void emit(ServerLevel level, ServerPlayer player, ParticleOptions type, Vec3 p, int count, double spread, double speed) {
        level.sendParticles(player, type, true, p.x, p.y, p.z, count, spread, spread, spread, speed);
    }

    /** One of SBW's hull boxes (the same one {@link #hullPoint} picks), or an empty box. Server thread scratch. */
    private static Obb hullBox(VehicleEntity vehicle, int n) {
        List<OBB> obbs = vehicle.getOBBs();
        int i = AirshipCrash.spreadIndex(n, obbs == null ? 0 : obbs.size());
        if (i < 0) {
            float half = vehicle.getBbWidth() / 2f;
            return BOX.setAxisAligned(0, 0, 0, half, vehicle.getBbHeight() / 2f, half);
        }
        PartGeometry.toObb(obbs.get(i), BOX);
        return BOX;
    }

    /** Centre of one of SBW's hull boxes (world space), or the bounding box centre for vehicles without any. */
    private static Vec3 hullPoint(VehicleEntity vehicle, int n) {
        List<OBB> obbs = vehicle.getOBBs();
        int i = AirshipCrash.spreadIndex(n, obbs == null ? 0 : obbs.size());
        if (i < 0) return vehicle.getBoundingBox().getCenter();
        var c = obbs.get(i).center;
        return new Vec3(c.x, c.y, c.z);
    }
}
