package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.registry.WARegistry;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Part repair for the SBW Repair Tool, the Field Repair Kit and commands. */
public final class RepairHandler {
    private RepairHandler() {
    }

    /** Reach of the Repair Tool's part pick, in blocks. */
    public static final double TOOL_REACH = 16;

    /**
     * The part the player looks at (see {@link VehicleParts#pick}), or -1. Works on both sides from the parts the
     * side has.
     */
    public static int lookedAtPart(VehicleEntity vehicle, VehicleParts parts, Vec3 eye, Vec3 look) {
        if (parts == null) return -1;
        PartManager.updateObbs(vehicle, parts, 1f);
        Vec3 end = eye.add(look.scale(TOOL_REACH));
        return parts.pick(eye.x, eye.y, eye.z, end.x, end.y, end.z);
    }

    /**
     * One SBW Repair Tool hit: repairs the part under the crosshair (the one the shooter looks at, else the one
     * nearest the hit point). Nothing else is repaired.
     *
     * @return true if a part was repaired
     */
    public static boolean repairToolHit(VehicleEntity vehicle, Vec3 hitPos, Vec3 eye, Vec3 look) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null || vehicle.isWreck()) return false;
        WAConfig cfg = WAConfig.get();
        boolean allowDestroyed = cfg.fieldRepairDestroyed();
        int target = eye != null && look != null ? lookedAtPart(vehicle, parts, eye, look) : -1;
        if (target >= 0 && !parts.fieldRepairable(target, allowDestroyed)) return false;
        if (target < 0 && hitPos != null) {
            PartManager.updateObbs(vehicle, parts, 1f);
            double best = 1.5 * 1.5;
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.fieldRepairable(i, allowDestroyed)) continue;
                double d = parts.obb(i).distanceSq(hitPos.x, hitPos.y, hitPos.z);
                if (d < best) {
                    best = d;
                    target = i;
                }
            }
        }
        if (target < 0) return false;
        boolean wasDestroyed = parts.health(target) <= 0;
        parts.repair(target, (float) (parts.maxHealth(target) * cfg.repairToolPartFraction()));
        if (wasDestroyed) playRepaired(vehicle, parts, target);
        PartManager.commit(vehicle, parts);
        return true;
    }

    /**
     * One Field Repair Kit: every damaged part gets {@link WAConfig#repairKitRestoreFraction()} of its max health back,
     * destroyed parts only if field repair of destroyed parts is allowed.
     *
     * @return number of parts repaired
     */
    public static int repairKit(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null || vehicle.isWreck()) return 0;
        WAConfig cfg = WAConfig.get();
        int repaired = 0;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.fieldRepairable(i, cfg.fieldRepairDestroyed())) continue;
            boolean destroyed = parts.health(i) <= 0;
            if (parts.repair(i, (float) (parts.maxHealth(i) * cfg.repairKitRestoreFraction()))) {
                repaired++;
                if (destroyed) playRepaired(vehicle, parts, i);
            }
        }
        PartManager.commit(vehicle, parts);
        return repaired;
    }

    /**
     * The destroyed track SBW's Track item would replace: the one closest to where the player looks, or -1.
     */
    public static int destroyedTrack(VehicleEntity vehicle, Vec3 eye, Vec3 look) {
        return destroyedPart(vehicle, eye, look, com.warfareadditions.core.part.PartType::isTrack);
    }

    /** The destroyed part of a type accepted by {@code types} closest to the look ray, or -1. */
    public static int destroyedPart(VehicleEntity vehicle, Vec3 eye, Vec3 look,
                                    java.util.function.Predicate<com.warfareadditions.core.part.PartType> types) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null || vehicle.isWreck()) return -1;
        PartManager.updateObbs(vehicle, parts, 1f);
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i) || !types.test(parts.part(i).type()) || parts.health(i) > 0) continue;
            Obb box = parts.obb(i);
            // Distance from the box centre to the look ray
            double dx = box.cx - eye.x, dy = box.cy - eye.y, dz = box.cz - eye.z;
            double t = Math.max(0, dx * look.x + dy * look.y + dz * look.z);
            double ex = dx - look.x * t, ey = dy - look.y * t, ez = dz - look.z * t;
            double d = ex * ex + ey * ey + ez * ez;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** SBW Track item (see {@link TrackFittingHandler}): fits a new track in place of destroyed track {@code index}. */
    public static void fitTrack(VehicleEntity vehicle, int index) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null || index < 0 || index >= parts.size()) return;
        parts.repairFully(index);
        playRepaired(vehicle, parts, index);
        PartManager.commit(vehicle, parts);
    }

    /** Command repair: one part (index >= 0) or all parts, always to full. */
    public static void repairFully(VehicleEntity vehicle, VehicleParts parts, int index) {
        for (int i = 0; i < parts.size(); i++) {
            if (index < 0 || index == i) parts.repairFully(i);
        }
        PartManager.commit(vehicle, parts);
    }

    private static void playRepaired(VehicleEntity vehicle, VehicleParts parts, int index) {
        PartManager.updateObbs(vehicle, parts, 1f);
        Obb box = parts.obb(index);
        vehicle.level().playSound(null, box.cx, box.cy, box.cz, WARegistry.REPAIR.get(), SoundSource.NEUTRAL, 1f, 1f);
    }
}
