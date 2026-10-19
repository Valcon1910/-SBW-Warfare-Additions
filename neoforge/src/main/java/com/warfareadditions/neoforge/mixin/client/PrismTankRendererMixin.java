package com.warfareadditions.neoforge.mixin.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.warfareadditions.neoforge.client.EngineFans;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SBW 0.8.9.2: {@code PrismTankRenderer.transformCustomModelPart} spins the fans after {@code GeoVehicleRenderer}'s
 * pass, so they are stopped here once the engine is destroyed. Matches the override and its bridge method by name;
 * on 0.8.9-final the method does not exist ({@code require = 0}, see {@link VehicleRendererMixin} instead).
 */
@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.client.renderer.entity.PrismTankRenderer", remap = false)
public abstract class PrismTankRendererMixin {

    @Inject(method = "transformCustomModelPart", at = @At("TAIL"), require = 0)
    private void wa$stopFans(@Coerce VehicleEntity vehicle, @Coerce Object instance, PoseStack poseStack,
                             float entityYaw, float partialTicks, CallbackInfo ci) {
        EngineFans.stopBedrock(vehicle, instance);
    }
}
