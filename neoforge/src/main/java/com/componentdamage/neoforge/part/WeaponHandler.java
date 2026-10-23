package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.damage.Modifiers;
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
        if (!disabled(vehicle, weapon) && !Barrels.allBroken(vehicle, weapon)) return false;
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

    /**
     * A broken turret or gun drops out of the seat's weapon loadout: after SBW switches weapons (scroll or number key),
     * a destroyed weapon is skipped in the same direction. A seat with nothing left keeps its weapon (it can't fire).
     */
    public static void afterWeaponChange(VehicleEntity vehicle, int seat, int value, boolean scroll) {
        if (PartManager.peek(vehicle) == null) return;
        int step = scroll && value < 0 ? -1 : 1;
        skipBroken(vehicle, seat, step);
    }

    /** Server, after part changes: any seat whose selected weapon just broke switches to its next working weapon. */
    public static void dropBrokenWeapons(VehicleEntity vehicle) {
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null || (m.disabledWeapons.isEmpty() && !m.allWeaponsDisabled)) return;
        for (int seat = 0; seat < vehicle.getMaxPassengers(); seat++) skipBroken(vehicle, seat, 1);
    }

    private static void skipBroken(VehicleEntity vehicle, int seat, int step) {
        String current = vehicle.getGunName(seat);
        if (current == null || !disabled(vehicle, current)) return;
        int n = 0;
        while (n < 64 && vehicle.getGunName(seat, n) != null) n++;
        if (n < 2) return;
        int index = vehicle.getWeaponIndex(seat);
        for (int k = 1; k < n; k++) {
            int i = Math.floorMod(index + k * step, n);
            if (!disabled(vehicle, vehicle.getGunName(seat, i))) {
                vehicle.setWeaponIndex(seat, i);
                return;
            }
        }
    }

    /** HUD: the seat's weapon list without destroyed weapons, so they vanish from SBW's weapon slots. */
    public static java.util.List<String> visibleWeapons(VehicleEntity vehicle, java.util.List<String> weapons) {
        if (weapons == null || PartManager.peek(vehicle) == null) return weapons;
        java.util.List<String> out = new java.util.ArrayList<>(weapons.size());
        for (String w : weapons) if (!disabled(vehicle, w)) out.add(w);
        return out;
    }

    /** HUD: position of loadout index {@code real} in the list from {@link #visibleWeapons}. */
    public static int visibleIndex(VehicleEntity vehicle, int seat, int real) {
        if (PartManager.peek(vehicle) == null) return real;
        int v = 0;
        for (int i = 0; i < real; i++) if (!disabled(vehicle, vehicle.getGunName(seat, i))) v++;
        return v;
    }

    /** HUD: loadout index of the {@code visible}-th working weapon of the seat. */
    public static int realIndex(VehicleEntity vehicle, int seat, int visible) {
        if (PartManager.peek(vehicle) == null) return visible;
        int v = 0;
        for (int i = 0; i < 64; i++) {
            String w = vehicle.getGunName(seat, i);
            if (w == null) break;
            if (!disabled(vehicle, w) && v++ == visible) return i;
        }
        return visible;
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

    /**
     * Destroyed barrels of a multi-barrel weapon (part weapon entries {@code "Name#i"}): SBW fires from shoot position
     * {@code fireIndex % positions}, so the index is moved past broken barrels before the shot and the other barrels
     * keep firing. Reflection because only SBW 0.8.9.2 has these fields; anything missing turns it off.
     */
    private static final class Barrels {
        private static boolean ready, broken;
        private static java.lang.reflect.Method getGunData, get, getPositions, getBound, intGet, intAdd;
        private static java.lang.reflect.Field fireIndex;
        private static Object shootPosProp;

        static boolean allBroken(VehicleEntity vehicle, String weapon) {
            if (weapon == null || PartManager.peek(vehicle) == null) return false;
            Modifiers m = PartManager.modifiers(vehicle);
            if (m == null || m.disabledBarrels.isEmpty()) return false;
            if (!init()) return false;
            try {
                Object data = getGunData.invoke(vehicle, weapon);
                if (data == null) return false;
                Object pos = get.invoke(data, shootPosProp);
                if (pos == null || (Boolean) getBound.invoke(pos)) return false;
                int n = ((java.util.List<?>) getPositions.invoke(pos)).size();
                if (n < 2) return m.barrelDisabled(weapon, 0);
                Object index = fireIndex.get(data);
                for (int k = 0; k < n; k++) {
                    int i = Math.floorMod((Integer) intGet.invoke(index), n);
                    if (!m.barrelDisabled(weapon, i)) return false;
                    intAdd.invoke(index, 1);
                }
                return true;
            } catch (ReflectiveOperationException | RuntimeException e) {
                broken = true;
                return false;
            }
        }

        private static boolean init() {
            if (ready || broken) return ready;
            try {
                getGunData = VehicleEntity.class.getMethod("getGunData", String.class);
                Class<?> data = Class.forName("com.atsuishio.superbwarfare.data.gun.GunData");
                Class<?> prop = Class.forName("com.atsuishio.superbwarfare.data.gun.GunProp");
                Class<?> pos = Class.forName("com.atsuishio.superbwarfare.data.gun.ShootPos");
                shootPosProp = prop.getField("SHOOT_POS").get(null);
                get = data.getMethod("get", prop);
                getPositions = pos.getMethod("getPositions");
                getBound = pos.getMethod("getBoundUpWithAmmoAmount");
                fireIndex = data.getField("fireIndex");
                intGet = fireIndex.getType().getMethod("get");
                intAdd = fireIndex.getType().getMethod("add", int.class);
                ready = true;
            } catch (ReflectiveOperationException | RuntimeException e) {
                broken = true;
            }
            return ready;
        }
    }
}
