package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.neoforge.part.PartManager;

import java.util.Set;

/** Model bones to hide for a vehicle (destroyed tracks/wheels), maintained from sync packets. */
public final class BoneHider {
    private BoneHider() {
    }

    public static Set<String> hidden(VehicleEntity vehicle) {
        return PartManager.runtime(vehicle).hiddenBones;
    }

    public static boolean isHidden(VehicleEntity vehicle, String bone) {
        Set<String> hidden = PartManager.runtime(vehicle).hiddenBones;
        return !hidden.isEmpty() && hidden.contains(bone);
    }
}
