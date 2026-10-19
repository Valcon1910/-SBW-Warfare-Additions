package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.TurretFlight;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.entity.TurretWreckEntity;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.PartRuntime;
import org.joml.Matrix3f;
import org.joml.Matrix4d;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * Render side of {@link TurretFlight}: where the {@code turret} bone of a vehicle with a destroyed turret ring is. Once
 * it has landed it is drawn where its {@link TurretWreckEntity} lies (even if the vehicle drives off), until the wreck
 * is shot to pieces.
 */
public final class TurretFlightRender {
    /** SBW's turret bone (with the gun under it) on every turreted vehicle model. */
    public static final String BONE = "turret";

    private static final float[] LAND = new float[5];
    private static final Quaternionf LAND_TUMBLE = new Quaternionf();
    private static final Matrix3f MODEL = new Matrix3f();
    private static final Vector3d DELTA = new Vector3d();

    private TurretFlightRender() {
    }

    /** True once the turret has flown off and is no longer lying beside the hull. */
    public static boolean gone(VehicleEntity vehicle) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.turretOff()) return false;
        if (wreck(rt) != null) return false;
        if (Double.isNaN(rt.turretLaunch)) return true;
        return age(vehicle, rt, 1f) >= TurretFlight.LAND_TICKS + TurretFlight.REST_TICKS;
    }

    /**
     * While the turret is in the air or lying on the ground, fills {@code pose} (model pixel offset) and {@code rotation}
     * (its tumble) and returns true.
     */
    public static boolean flying(VehicleEntity vehicle, float partialTick, float[] pose, Quaternionf rotation) {
        if (BoneHider.showAll) return false;
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.turretOff()) return false;
        TurretWreckEntity wreck = wreck(rt);
        boolean inAir = !Double.isNaN(rt.turretLaunch) && age(vehicle, rt, partialTick) < TurretFlight.LAND_TICKS;
        if (wreck != null && !inAir && onWreck(vehicle, wreck, partialTick, pose, rotation)) return true;
        if (Double.isNaN(rt.turretLaunch)) return false;
        if (!TurretFlight.pose(age(vehicle, rt, partialTick), vehicle.getUUID().hashCode(), pose)) return false;
        rotation.identity().rotateZ(pose[4]).rotateX(pose[3]);
        return true;
    }

    /**
     * The landed pose, kept still in the world: the offset from the turret seat to the wreck in the hull's current frame,
     * and the touchdown tumble turned back by however the hull has turned since (model z is mirrored from SBW's).
     */
    private static boolean onWreck(VehicleEntity vehicle, TurretWreckEntity wreck, float partialTick, float[] pose, Quaternionf rotation) {
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return false;
        int ring = -1;
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition d = parts.part(i);
            if (d.type() == PartType.TURRET_RING && d.fallsOff()) {
                ring = i;
                break;
            }
        }
        if (ring < 0) return false;
        PartManager.updateObbs(vehicle, parts, partialTick);
        Obb seat = parts.obb(ring);
        var p = wreck.getPosition(partialTick);
        Matrix4d now = TurretWreckEntity.hullRotation(vehicle, partialTick);
        DELTA.set(p.x - seat.cx, p.y + wreck.getBbHeight() * 0.5 - seat.cy, p.z - seat.cz);
        new Matrix4d(now).transpose3x3().transformDirection(DELTA);
        pose[0] = (float) (DELTA.x * 16);
        pose[1] = (float) (DELTA.y * 16);
        pose[2] = (float) (-DELTA.z * 16);
        // Hull turn since touchdown (yaw only): R = S · Hnow⁻¹ · Hland · S, Hland = the yaw the wreck was spawned with
        Matrix4d land = new Matrix4d().rotationY(Math.toRadians(-wreck.getYRot()));
        Matrix4d nowYaw = new Matrix4d().rotationY(Math.toRadians(-vehicle.getViewYRot(partialTick)));
        Matrix4d r = new Matrix4d(nowYaw).transpose3x3().mul(land);
        MODEL.set(new org.joml.Matrix4f(r));
        MODEL.m02 = -MODEL.m02;
        MODEL.m12 = -MODEL.m12;
        MODEL.m20 = -MODEL.m20;
        MODEL.m21 = -MODEL.m21;
        TurretFlight.landing(vehicle.getUUID().hashCode(), LAND);
        LAND_TUMBLE.identity().rotateZ(LAND[4]).rotateX(LAND[3]);
        rotation.setFromNormalized(MODEL).mul(LAND_TUMBLE);
        return true;
    }

    private static TurretWreckEntity wreck(PartRuntime rt) {
        TurretWreckEntity w = rt.turretWreck;
        if (w != null && w.isRemoved()) rt.turretWreck = w = null;
        return w;
    }

    private static double age(VehicleEntity vehicle, PartRuntime rt, float partialTick) {
        return vehicle.level().getGameTime() + partialTick - rt.turretLaunch;
    }
}
