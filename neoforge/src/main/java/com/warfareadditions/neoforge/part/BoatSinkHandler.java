package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.effect.BoatSink;
import net.neoforged.neoforge.common.NeoForgeMod;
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

    /** Called at travel() HEAD: remember where the hull and the water surface were before SBW moves it. */
    public static void beforeTravel(VehicleEntity vehicle) {
        if (!isBoat(vehicle)) return;
        PartRuntime rt = PartManager.runtime(vehicle);
        rt.boatPreY = vehicle.getY();
        rt.boatPreDepth = vehicle.isInWater() ? vehicle.getFluidTypeHeight(NeoForgeMod.WATER_TYPE.value()) : -1;
    }

    /**
     * Called at travel() RETURN. SBW's buoyancy runs inside travel(), so instead of pushing against it (which made the
     * hull bob) the height is set directly: a damaged boat eases toward its lower float line, a wreck goes down at a
     * steady pace until it rests on the bottom.
     */
    public static void tick(VehicleEntity vehicle) {
        if (!isBoat(vehicle)) return;
        PartRuntime rt = PartManager.runtime(vehicle);
        double depth = rt.boatPreDepth;
        if (depth < 0 || Double.isNaN(rt.boatPreY)) return;
        Vec3 dm = vehicle.getDeltaMovement();
        if (vehicle.isWreck()) {
            // Once it touches something it stays down: SBW's buoyancy would otherwise lift it off again
            if (vehicle.onGround() || vehicle.verticalCollision) rt.boatWreckLanded = true;
            if (rt.boatWreckLanded) {
                vehicle.setPos(vehicle.getX(), Math.min(vehicle.getY(), rt.boatPreY), vehicle.getZ());
                vehicle.setDeltaMovement(dm.x * BoatSink.WRECK_DRAG, Math.min(dm.y, 0), dm.z * BoatSink.WRECK_DRAG);
                return;
            }
            double y = Math.min(vehicle.getY(), rt.boatPreY - BoatSink.WRECK_SINK_SPEED);
            vehicle.setPos(vehicle.getX(), y, vehicle.getZ());
            vehicle.setDeltaMovement(dm.x * BoatSink.WRECK_DRAG, -BoatSink.WRECK_SINK_SPEED, dm.z * BoatSink.WRECK_DRAG);
            return;
        }
        float severity = BoatSink.severity(vehicle.getHealth(), vehicle.getMaxHealth());
        if (severity <= 0f) {
            // Remember how deep the healthy hull rides once it has settled
            if (Math.abs(dm.y) < 0.02) rt.boatBaseDepth = depth;
            rt.boatSurfaceY = Double.NaN;
            return;
        }
        double height = vehicle.getBbHeight();
        if (Double.isNaN(rt.boatBaseDepth)) rt.boatBaseDepth = Math.min(depth, height * 0.5);
        // The water height only reads true while the hull pokes out of the water; once it is nearly under, the
        // reading stops growing and the boat would keep sinking. Keep the last good surface level instead.
        if (depth < height * 0.9 || Double.isNaN(rt.boatSurfaceY)) rt.boatSurfaceY = rt.boatPreY + depth;
        double surface = rt.boatSurfaceY;
        double wanted = surface - BoatSink.targetDepth(rt.boatBaseDepth, height, severity);
        double y = BoatSink.ease(rt.boatPreY, wanted);
        vehicle.setPos(vehicle.getX(), y, vehicle.getZ());
        vehicle.setDeltaMovement(dm.x, 0, dm.z);
    }
}
