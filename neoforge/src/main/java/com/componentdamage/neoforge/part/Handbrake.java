package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.damage.Modifiers;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Space toggles a handbrake on wheeled and tracked vehicles, like hover mode on helicopters. It reuses SBW's synced
 * hover-mode flag (unused by ground vehicles) so the driving client, which moves the vehicle, sees the same state.
 * Released and with no throttle input, the vehicle rolls down slopes instead of standing still. Both only run with
 * the game rule {@code vehicleSlopeSliding} (off by default).
 */
public final class Handbrake {
    /** Downhill pull per tick at a 90° slope; scaled by sin(pitch). */
    private static final double ROLL_PULL = 0.06;
    /** Tracks roll far less freely than wheels. */
    private static final double TRACK_ROLL = 0.4;
    /** Slopes gentler than this hold the vehicle by rolling resistance alone. */
    private static final float MIN_SLOPE = 4f;

    /** The server's {@code vehicleSlopeSliding} game rule as last synced to this client. */
    public static boolean clientEnabled;

    private Handbrake() {
    }

    /** Whether slope sliding and the handbrake run (game rule {@code vehicleSlopeSliding}, off by default). */
    public static boolean enabled(net.minecraft.world.level.Level level) {
        return level.isClientSide() ? clientEnabled : level.getGameRules().getBoolean(com.componentdamage.neoforge.registry.WARegistry.SLOPE_SLIDING);
    }

    public static boolean engaged(VehicleEntity vehicle) {
        try {
            return vehicle.getHoverMode();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Whether this vehicle has a handbrake: wheeled or tracked, and not a rotorcraft. */
    public static boolean applies(VehicleEntity vehicle) {
        Modifiers m = PartManager.modifiers(vehicle);
        return m != null && enabled(vehicle.level()) && (m.hasWheels || m.hasTracks) && !m.hasMainRotor;
    }

    public static void tick(VehicleEntity vehicle, Modifiers m, PartRuntime rt) {
        if (!(m.hasWheels || m.hasTracks) || m.hasMainRotor) return;
        if (!enabled(vehicle.level())) {
            try {
                if (!vehicle.level().isClientSide && vehicle.getHoverMode()) vehicle.setHoverMode(false); // rule turned off: release
            } catch (Throwable ignored) {
            }
            return;
        }
        try {
            if (!vehicle.level().isClientSide && vehicle.upInputDown()) {
                vehicle.setUpInputDown(false);
                vehicle.setHoverMode(!vehicle.getHoverMode());
            }
        } catch (Throwable ignored) {
            return; // SBW without hover mode: no handbrake
        }
        if (!vehicle.onGround()) return;
        Vec3 dm = vehicle.getDeltaMovement();
        if (engaged(vehicle)) {
            vehicle.setPower(0f);
            vehicle.setDeltaRot(0f);
            vehicle.setYRot(rt.preYRot);
            vehicle.setDeltaMovement(0, dm.y, 0);
            return;
        }
        if (vehicle.forwardInputDown() || vehicle.backInputDown() || Math.abs(vehicle.getPower()) > 0.01f) return;
        float pitch = vehicle.getXRot();
        if (Math.abs(pitch) < MIN_SLOPE) return;
        // Wheels only roll along the hull's axis: positive pitch is nose down, so it rolls forward
        float yaw = vehicle.getYRot() * Mth.DEG_TO_RAD;
        double pull = ROLL_PULL * Mth.sin(pitch * Mth.DEG_TO_RAD) * (m.hasWheels ? 1.0 : TRACK_ROLL);
        vehicle.setDeltaMovement(dm.x - Mth.sin(yaw) * pull, dm.y, dm.z + Mth.cos(yaw) * pull);
    }
}
