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

    /**
     * One SBW Repair Tool hit: repairs the damaged part under the crosshair, otherwise the most urgent one
     * (destroyed parts first).
     *
     * @return true if a part was repaired
     */
    public static boolean repairToolHit(VehicleEntity vehicle, Vec3 hitPos) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null || vehicle.isWreck()) return false;
        WAConfig cfg = WAConfig.get();
        boolean allowDestroyed = cfg.fieldRepairDestroyed();
        int target = -1;
        if (hitPos != null) {
            PartManager.updateObbs(vehicle, parts, 1f);
            double best = 1.5 * 1.5;
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.enabled(i) || parts.health(i) >= parts.maxHealth(i)) continue;
                if (parts.health(i) <= 0 && !allowDestroyed) continue;
                double d = parts.obb(i).distanceSq(hitPos.x, hitPos.y, hitPos.z);
                if (d < best) {
                    best = d;
                    target = i;
                }
            }
        }
        if (target < 0) target = parts.mostUrgentRepair(allowDestroyed);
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
            if (!parts.enabled(i) || parts.health(i) >= parts.maxHealth(i)) continue;
            boolean destroyed = parts.health(i) <= 0;
            if (destroyed && !cfg.fieldRepairDestroyed()) continue;
            if (parts.repair(i, (float) (parts.maxHealth(i) * cfg.repairKitRestoreFraction()))) {
                repaired++;
                if (destroyed) playRepaired(vehicle, parts, i);
            }
        }
        PartManager.commit(vehicle, parts);
        return repaired;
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
