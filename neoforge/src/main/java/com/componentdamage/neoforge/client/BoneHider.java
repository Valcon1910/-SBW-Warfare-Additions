package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.PartRuntime;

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
        return !rt.hiddenBones.isEmpty() || rt.hiddenPrefixes.length > 0 || rt.turretOff() || TrackBend.anyBent(vehicle);
    }

    /** Brightness a charred bone (and the bones under it) is drawn with. */
    public static final float CHARRED = 0.16f;

    /** Whether {@code bone} is a destroyed one-piece turret that stays on, drawn blackened. */
    public static boolean isCharred(VehicleEntity vehicle, String bone) {
        return !showAll && PartManager.runtime(vehicle).turretCharred && bone.equals(TurretFlightRender.BONE);
    }

    public static boolean isHidden(VehicleEntity vehicle, String bone) {
        if (showAll) return false;
        PartRuntime rt = PartManager.runtime(vehicle);
        if (!rt.hiddenBones.isEmpty() && rt.hiddenBones.contains(bone)) return true;
        // A bent track's inner strip cannot bend with it
        if (TrackBend.beltHidden(vehicle, bone)) return true;
        if (rt.turretOff() && bone.equals(TurretFlightRender.BONE) && TurretFlightRender.gone(vehicle)) return true;
        for (String prefix : rt.hiddenPrefixes) {
            if (bone.startsWith(prefix)) return true;
        }
        return false;
    }
}
