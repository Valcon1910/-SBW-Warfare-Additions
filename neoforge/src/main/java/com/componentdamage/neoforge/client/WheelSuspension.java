package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.Suspension;

/** Model side of {@link Suspension}: shifts each wheel's bones by its spring position. Render thread only. */
public final class WheelSuspension {
    private WheelSuspension() {
    }

    /** Vertical offset (blocks, + = up) for {@code bone} this frame, 0 when it is not a sprung wheel bone. */
    public static float offset(VehicleEntity vehicle, String bone, float partialTick) {
        if (BoneHider.showAll) return 0f;
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null || PartManager.runtime(vehicle).suspension == null) return 0f;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).hideBones().contains(bone)) {
                return Suspension.wheelOffset(PartManager.runtime(vehicle), i, partialTick);
            }
        }
        return 0f;
    }
}
