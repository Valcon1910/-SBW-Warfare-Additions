package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.effect.TurretFlight;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.PartRuntime;
import org.joml.Quaternionf;

/** Render side of {@link TurretFlight}: where the {@code turret} bone of a vehicle with a destroyed turret ring is. */
public final class TurretFlightRender {
    /** SBW's turret bone (with the gun under it) on every turreted vehicle model. */
    public static final String BONE = "turret";

    private TurretFlightRender() {
    }

    /** True once the turret has flown off and landed (or the ring was already destroyed when the vehicle was seen). */
    public static boolean gone(VehicleEntity vehicle) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.turretRingDestroyed) return false;
        if (Double.isNaN(rt.turretLaunch)) return true;
        return age(vehicle, rt, 1f) >= TurretFlight.LAND_TICKS + TurretFlight.REST_TICKS;
    }

    /**
     * While the turret is in the air (or lying beside the hull), fills {@code pose} as {@link TurretFlight#pose} does and
     * {@code rotation} with its tumble, and returns true.
     */
    public static boolean flying(VehicleEntity vehicle, float partialTick, float[] pose, Quaternionf rotation) {
        if (BoneHider.showAll) return false;
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.turretRingDestroyed || Double.isNaN(rt.turretLaunch)) return false;
        if (!TurretFlight.pose(age(vehicle, rt, partialTick), vehicle.getUUID().hashCode(), pose)) return false;
        rotation.identity().rotateZ(pose[4]).rotateX(pose[3]);
        return true;
    }

    private static double age(VehicleEntity vehicle, PartRuntime rt, float partialTick) {
        return vehicle.level().getGameTime() + partialTick - rt.turretLaunch;
    }
}
