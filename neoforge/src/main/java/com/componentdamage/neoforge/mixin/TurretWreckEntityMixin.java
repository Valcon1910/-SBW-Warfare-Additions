package com.componentdamage.neoforge.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.TurretWreckEntity;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * SBW tumbles a turret wreck forward every tick it is in the air, so it often lands on its back. Skip that tumble:
 * the wreck keeps the turret's orientation and only levels itself on the ground.
 */
@Mixin(value = TurretWreckEntity.class, remap = false)
public abstract class TurretWreckEntityMixin {
    @Redirect(method = "baseTick()V", at = @At(value = "INVOKE", target = "Lorg/joml/Quaternionf;rotateX(F)Lorg/joml/Quaternionf;", ordinal = 1), require = 0)
    private Quaternionf wa$noAirTumble(Quaternionf q, float angle) {
        return q;
    }
}
