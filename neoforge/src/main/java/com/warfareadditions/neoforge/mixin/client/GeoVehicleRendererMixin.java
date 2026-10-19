package com.warfareadditions.neoforge.mixin.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.warfareadditions.neoforge.client.BedrockBoneHider;
import com.warfareadditions.neoforge.client.WheelPoseRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SBW 0.8.9.2: vehicles render through {@code GeoVehicleRenderer} (SimpleBedrockModel). After SBW has posed the
 * model in {@code transformCustomModelPart(VehicleEntity, VehicleModelInstance, PoseStack, float, float)} we set
 * {@code BoneState.visible = false} on bones of destroyed parts, which is the same technique the reference addon
 * uses for glass. The class does not exist in 0.8.9-final: {@code @Pseudo}, string target and {@code require = 0}.
 * The model instance is taken as {@code Object} ({@code @Coerce}) so nothing here needs 0.8.9.2 at compile time.
 */
@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.client.renderer.entity.GeoVehicleRenderer", remap = false)
public abstract class GeoVehicleRendererMixin {

    @Inject(method = "transformCustomModelPart(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lcom/atsuishio/superbwarfare/client/model/entity/VehicleModelInstance;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("TAIL"), require = 0)
    private void wa$hideDestroyedBones(VehicleEntity vehicle, @Coerce Object instance, PoseStack poseStack,
                                       float entityYaw, float partialTicks, CallbackInfo ci) {
        BedrockBoneHider.apply(vehicle, instance, partialTicks);
    }

    /** After SBW has posed the hull (position, yaw, pitch, roll): broken wheels drop and lean it. */
    @Inject(method = "rotateVehicleAxis(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("TAIL"), require = 0)
    private void wa$wheelPose(VehicleEntity vehicle, PoseStack poseStack, float entityYaw, float partialTicks, CallbackInfo ci) {
        WheelPoseRender.apply(vehicle, poseStack, partialTicks);
    }
}
