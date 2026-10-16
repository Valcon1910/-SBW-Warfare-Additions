package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.damage.Modifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Turret ring and main gun effects, called from {@code VehicleEntityMixin}. */
public final class WeaponHandler {
    private WeaponHandler() {
    }

    /** Scales (or freezes) a turret rotation change written through SBW's turret setters. */
    public static float turretRotation(VehicleEntity vehicle, float oldValue, float newValue) {
        if (PartManager.peek(vehicle) == null) return newValue;
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null || m.turretTraverse >= 1f) return newValue;
        float delta = newValue - oldValue;
        // SBW re-wraps the angle into (-180, 180] through the same setter: let those jumps through untouched
        if (Math.abs(delta) > 90f) return newValue;
        return oldValue + delta * m.turretTraverse;
    }

    /** SBW's turret "lock" offset follows the hull turn when the turret is not moving; zero it when jammed. */
    public static float turretLock(VehicleEntity vehicle, float value) {
        if (PartManager.peek(vehicle) == null) return value;
        Modifiers m = PartManager.modifiers(vehicle);
        return m != null && m.turretJammed ? 0f : value;
    }

    public static String weaponOf(VehicleEntity vehicle, LivingEntity living) {
        int seat = vehicle.getSeatIndex(living);
        return seat < 0 ? null : vehicle.getGunName(seat);
    }

    public static boolean disabled(VehicleEntity vehicle, String weapon) {
        if (PartManager.peek(vehicle) == null) return false;
        Modifiers m = PartManager.modifiers(vehicle);
        return m != null && m.weaponDisabled(weapon);
    }

    /**
     * @return true if the shot must be cancelled; the shooter is told why (at most once a second)
     */
    public static boolean blockShot(VehicleEntity vehicle, LivingEntity living, String weapon) {
        if (!disabled(vehicle, weapon)) return false;
        if (living instanceof Player player && !vehicle.level().isClientSide()) {
            PartRuntime rt = PartManager.runtime(vehicle);
            long now = vehicle.level().getGameTime();
            if (now - rt.lastWeaponMessage >= 20) {
                rt.lastWeaponMessage = now;
                player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID + ".weapon_destroyed"), true);
            }
        }
        return true;
    }

    /** Server-side random spread for weapons of a damaged main gun. */
    public static Vec3 spread(VehicleEntity vehicle, Vec3 direction, String weapon) {
        if (direction == null || PartManager.peek(vehicle) == null) return direction;
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null) return direction;
        float deg = m.spreadFor(weapon);
        if (deg <= 0f) return direction;
        var random = vehicle.getRandom();
        double len = direction.length();
        if (len < 1.0e-6) return direction;
        // Random offset inside a cone of half-angle `deg` around the original direction
        double spread = Math.tan(deg * Mth.DEG_TO_RAD) * Math.sqrt(random.nextDouble());
        Vec3 offset = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        Vec3 unit = direction.scale(1.0 / len);
        Vec3 perpendicular = offset.subtract(unit.scale(offset.dot(unit)));
        if (perpendicular.lengthSqr() < 1.0e-9) return direction;
        return unit.add(perpendicular.normalize().scale(spread)).normalize().scale(len);
    }
}
