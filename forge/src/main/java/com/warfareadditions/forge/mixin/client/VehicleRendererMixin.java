package com.warfareadditions.forge.mixin.client;

import com.atsuishio.superbwarfare.client.renderer.entity.VehicleRenderer;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.warfareadditions.forge.client.BoneHider;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * SBW 0.8.9-final: every vehicle renders through the GeckoLib {@code VehicleRenderer.renderRecursively(...)}.
 * Skipping the call for a bone hides that bone and its children (e.g. {@code TrackL}) while its part is destroyed.
 * Cosmetic only, so {@code require = 0}: on 0.8.9.2 vehicles use {@code GeoVehicleRenderer} instead.
 */
@Pseudo
@Mixin(value = VehicleRenderer.class, remap = false)
public abstract class VehicleRendererMixin {

    @Inject(method = "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void wa$hideDestroyedBones(PoseStack poseStack, VehicleEntity vehicle, GeoBone bone, RenderType renderType,
                                       MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                       float partialTick, int packedLight, int packedOverlay, float red, float green,
                                       float blue, float alpha, CallbackInfo ci) {
        if (BoneHider.isHidden(vehicle, bone.getName())) ci.cancel();
    }
}
