package com.warfareadditions.neoforge.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.neoforge.part.WeaponHandler;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SBW 0.8.9-final only: {@code VehicleEntity.vehicleShoot(LivingEntity, String)} (fires a weapon by name, used by
 * artillery). Applied by {@link WAMixinPlugin} only when that exact method exists.
 */
@Mixin(value = VehicleEntity.class, remap = false)
public abstract class VehicleShootFinalMixin {

    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$shootNamed(LivingEntity living, String weapon, CallbackInfo ci) {
        if (WeaponHandler.blockShot((VehicleEntity) (Object) this, living, weapon)) ci.cancel();
    }
}
