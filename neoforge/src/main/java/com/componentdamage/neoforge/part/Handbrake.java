package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.damage.Modifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Space toggles a handbrake on wheeled and tracked vehicles, like hover mode on helicopters. It reuses SBW's synced
 * hover-mode flag (unused by ground vehicles) so the driving client, which moves the vehicle, sees the same state.
 * Released and with no throttle input, the vehicle rolls down slopes instead of standing still.
 */
public final class Handbrake {
    /** Downhill pull per tick at a 90° slope; scaled by sin(pitch). */
    private static final double ROLL_PULL = 0.06;
    /** Tracks roll far less freely than wheels. */
    private static final double TRACK_ROLL = 0.4;
    /** Slopes gentler than this hold the vehicle by rolling resistance alone. */
    private static final float MIN_SLOPE = 4f;

    private Handbrake() {
    }

    public static boolean engaged(VehicleEntity vehicle) {
        try {
            return vehicle.getHoverMode();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void tick(VehicleEntity vehicle, Modifiers m, PartRuntime rt) {
        if (!(m.hasWheels || m.hasTracks) || m.hasMainRotor) return;
        try {
            if (!vehicle.level().isClientSide && vehicle.upInputDown()) {
                vehicle.setUpInputDown(false);
                boolean on = !vehicle.getHoverMode();
                vehicle.setHoverMode(on);
                if (vehicle.getFirstPassenger() instanceof Player p) {
                    p.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".handbrake_" + (on ? "on" : "off")), true);
                }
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
