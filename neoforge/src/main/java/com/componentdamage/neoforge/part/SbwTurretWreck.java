package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.entity.vehicle.utils.VehicleVecUtils;
import com.atsuishio.superbwarfare.tools.VectorTool;
import com.componentdamage.core.part.VehicleParts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * A turret thrown off its destroyed ring becomes SBW's own {@code superbwarfare:turret_wreck}, the same wreck SBW throws
 * off a hull that explodes: its own health, hitbox and model. Spawned the way SBW's destroy code spawns it, and SBW's
 * sympathetic-detonation flag hides the turret on the hull. Only one per vehicle (see {@link #alreadyThrown}).
 */
public final class SbwTurretWreck {
    /** Launch force at full ring and gun health; doubles when both are destroyed (SBW uses the vehicle's SympatheticDetonationForce, 1.8 by default, for an exploding hull). */
    private static final double FORCE = 1.0;

    private SbwTurretWreck() {
    }

    public static void spawn(VehicleEntity vehicle) {
        if (!(vehicle.level() instanceof ServerLevel level) || vehicle.getSympatheticDetonated()) return;
        if (!(EntityType.byString("superbwarfare:turret_wreck").map(t -> t.create(level)).orElse(null) instanceof TurretWreckEntity wreck)) return;
        Vec3 turret = vehicle.getTurretPos();
        Vec3 pos = turret != null ? vehicle.position().add(turret) : new Vec3(vehicle.getX(), vehicle.getEyeY(), vehicle.getZ());
        wreck.setPos(pos.x, pos.y, pos.z);
        var random = vehicle.getRandom();
        Vec3 up = vehicle.getUpVec(1f).add(vehicle.getDeltaMovement()).normalize()
                .add(random.triangle(0, 0.20673), random.triangle(0, 0.20673), random.triangle(0, 0.20673));
        VehicleParts parts = PartManager.peek(vehicle);
        double force = FORCE * (1 + (parts != null ? parts.turretDamage() : 1));
        wreck.setDeltaMovement(up.scale(force * (1 + (Math.random() - 0.5) * 0.4)));
        Quaterniond rotation = VectorTool.combineRotationsTurret(1f, vehicle);
        wreck.setVehicleName(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString());
        wreck.setXRot(vehicle.getTurretPitch(1f));
        wreck.setYRot((float) -VehicleVecUtils.getYRotFromVector(vehicle.getBarrelVector(1f)));
        wreck.setQuaternion0(rotation);
        wreck.setQuaternion(rotation);
        vehicle.setSympatheticDetonated(true);
        PartManager.runtime(vehicle).ringThrewTurret = true;
        level.addFreshEntity(wreck);
    }

    /**
     * Server, after a hit: throws the turret off a ring the hit destroyed, unless the same hit also destroyed the body
     * (the dying hull then decides, see {@link #hullMayThrow}).
     */
    public static void afterHit(VehicleEntity vehicle, VehicleParts parts) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.ringThrowPending) return;
        rt.ringThrowPending = false;
        int body = com.componentdamage.core.damage.DamageModel.bodyIndex(parts);
        if (vehicle.isWreck() || vehicle.getHealth() <= 0 || (body >= 0 && parts.health(body) <= 0)) return;
        spawn(vehicle);
    }

    /** Server: the ring was repaired, so the hull gets its turret back (the wreck on the ground stays). */
    public static void afterCommit(VehicleEntity vehicle, VehicleParts parts) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (rt.ringThrewTurret && !parts.turretOff() && !vehicle.isWreck()) {
            rt.ringThrewTurret = false;
            vehicle.setSympatheticDetonated(false);
        }
    }

    /** Server: the turret already left on a wreck (its ring was destroyed), so a dying hull must not throw another. */
    public static boolean alreadyThrown(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.peek(vehicle);
        return parts != null && parts.turretOff();
    }

    /**
     * Server, from a dying hull: returns whether SBW may throw its own turret wreck. With parts, SBW never does: the
     * turret stays on unless the ring and main gun are both at or below 30%, and then this throws it, harder the more
     * damaged they are.
     */
    public static boolean hullMayThrow(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return true;
        if (!parts.turretOff() && parts.turretRingWeak() && vehicle.hasTurret()) spawn(vehicle);
        return false;
    }
}
