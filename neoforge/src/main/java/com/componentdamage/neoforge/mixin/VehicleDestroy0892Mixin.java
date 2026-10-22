package com.componentdamage.neoforge.mixin;

import com.componentdamage.neoforge.part.SbwTurretWreck;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * SBW 0.8.9.2 moved the hull explosion into {@code VehicleDestroyUtils.destroy(VehicleEntity)}: a hull that explodes
 * throws its turret off only when the turret ring and main gun are both at or below 30%. The class is missing on 0.8.9-final, so
 * {@code @Pseudo} with a string target and {@code require = 0}.
 */
@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.entity.vehicle.utils.VehicleDestroyUtils", remap = false)
public abstract class VehicleDestroy0892Mixin {
    @Redirect(method = "destroy(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;)V", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;hasTurret()Z"), require = 0)
    private static boolean wa$oneTurretWreck(VehicleEntity vehicle) {
        return vehicle.hasTurret() && SbwTurretWreck.hullMayThrow(vehicle);
    }
}
