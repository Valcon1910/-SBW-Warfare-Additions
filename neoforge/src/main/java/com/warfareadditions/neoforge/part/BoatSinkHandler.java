package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.effect.BoatSink;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

/**
 * Boats ({@code Type: Boat}) settle lower in the water below 30% health and go to the bottom once wrecked. Runs from
 * {@code travel()} RETURN on both sides (the driving client is authoritative for position).
 */
public final class BoatSinkHandler {
    private BoatSinkHandler() {
    }

    public static boolean isBoat(VehicleEntity vehicle) {
        return "BOAT".equals(vehicle.getVehicleType().name());
    }

    public static void tick(VehicleEntity vehicle) {
        if (!isBoat(vehicle) || !vehicle.isInWater()) return;
        Vec3 dm = vehicle.getDeltaMovement();
        if (vehicle.isWreck()) {
            vehicle.setDeltaMovement(dm.x * BoatSink.WRECK_DRAG, Math.min(dm.y, -BoatSink.WRECK_SINK_SPEED), dm.z * BoatSink.WRECK_DRAG);
            return;
        }
        PartRuntime rt = PartManager.runtime(vehicle);
        double depth = vehicle.getFluidHeight(FluidTags.WATER);
        float severity = BoatSink.severity(vehicle.getHealth(), vehicle.getMaxHealth());
        if (severity <= 0f) {
            // Remember how deep the healthy hull rides once it has settled
            if (Math.abs(dm.y) < 0.02) rt.boatBaseDepth = depth;
            return;
        }
        if (Double.isNaN(rt.boatBaseDepth)) rt.boatBaseDepth = depth;
        double target = BoatSink.targetDepth(rt.boatBaseDepth, vehicle.getBbHeight(), severity);
        if (depth < target) vehicle.setDeltaMovement(dm.x, Math.min(dm.y, -BoatSink.SETTLE_SPEED), dm.z);
    }
}
