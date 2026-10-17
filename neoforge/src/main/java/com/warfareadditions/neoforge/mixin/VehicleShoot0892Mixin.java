package com.warfareadditions.neoforge.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.neoforge.part.WeaponHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * SBW 0.8.9.2 only: {@code vehicleShoot(LivingEntity, String, Vec3)} and
 * {@code vehicleShoot(LivingEntity, String, UUID, Vec3)} (fire a weapon by name). Applied by {@link WAMixinPlugin}
 * only when those exact methods exist.
 */
@Mixin(value = VehicleEntity.class, remap = false)
public abstract class VehicleShoot0892Mixin {

    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$shootNamedAt(LivingEntity living, String weapon, Vec3 target, CallbackInfo ci) {
        if (WeaponHandler.blockShot((VehicleEntity) (Object) this, living, weapon)) ci.cancel();
    }

    @Inject(method = "vehicleShoot(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;Ljava/util/UUID;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void wa$shootNamedTarget(LivingEntity living, String weapon, UUID uuid, Vec3 target, CallbackInfo ci) {
        if (WeaponHandler.blockShot((VehicleEntity) (Object) this, living, weapon)) ci.cancel();
    }
}
