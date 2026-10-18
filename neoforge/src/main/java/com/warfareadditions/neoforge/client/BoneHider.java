package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.PartRuntime;

/**
 * Model bones to hide for a vehicle (destroyed tracks/wheels), maintained from sync packets. Entries are exact bone
 * names or prefixes ({@code trackMovL*}), plus the turret once it has flown off its destroyed ring.
 */
public final class BoneHider {
    /** Render thread: while set, nothing is hidden (the damage display draws the whole model to fit removed parts). */
    public static boolean showAll;

    private BoneHider() {
    }

    public static boolean any(VehicleEntity vehicle) {
        if (showAll) return false;
        PartRuntime rt = PartManager.runtime(vehicle);
        return !rt.hiddenBones.isEmpty() || rt.hiddenPrefixes.length > 0 || rt.turretRingDestroyed;
    }

    public static boolean isHidden(VehicleEntity vehicle, String bone) {
        if (showAll) return false;
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.hiddenBones.isEmpty() && rt.hiddenBones.contains(bone)) return true;
        if (rt.turretRingDestroyed && bone.equals(TurretFlightRender.BONE) && TurretFlightRender.gone(vehicle)) return true;
        for (String prefix : rt.hiddenPrefixes) {
            if (bone.startsWith(prefix)) return true;
        }
        return false;
    }
}
