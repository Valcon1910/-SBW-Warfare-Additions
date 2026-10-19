package com.componentdamage.forge.mixin.client;

import com.atsuishio.superbwarfare.client.renderer.entity.VehicleRenderer;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.componentdamage.forge.client.BoneHider;
import com.componentdamage.forge.client.EngineFans;
import com.componentdamage.forge.client.TurretFlightRender;
import com.componentdamage.forge.client.WheelPoseRender;
import com.componentdamage.forge.client.TrackBend;
import com.componentdamage.forge.client.WheelSuspension;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * SBW 0.8.9-final: every vehicle renders through the GeckoLib {@code VehicleRenderer.renderRecursively(...)}.
 * Skipping the call for a bone hides that bone and its children (e.g. {@code TrackL}) while its part is destroyed;
 * wrapping it in an extra transform throws the turret off a destroyed turret ring.
 * Cosmetic only, so {@code require = 0}: on 0.8.9.2 vehicles use {@code GeoVehicleRenderer} instead.
 */
@Pseudo
@Mixin(value = VehicleRenderer.class, remap = false)
public abstract class VehicleRendererMixin {
    @Unique
    private static final float[] WA_POSE = new float[5];
    @Unique
    private static final Quaternionf WA_TUMBLE = new Quaternionf();
    @Unique
    private int wa$pushed;
    /** Wheel bones we shifted for suspension, innermost last (renderRecursively nests). */
    @Unique
    private final java.util.ArrayDeque<GeoBone> wa$sprung = new java.util.ArrayDeque<>();

    /** After SBW has posed the hull (position, yaw, pitch, roll): broken wheels drop and lean it. */
    @Inject(method = "vehicleAxis(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("TAIL"), require = 0)
    private void wa$wheelPose(VehicleEntity vehicle, PoseStack poseStack, float entityYaw, float partialTicks,
                              org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        WheelPoseRender.apply(vehicle, poseStack, partialTicks);
    }

    @Inject(method = "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void wa$hideDestroyedBones(PoseStack poseStack, VehicleEntity vehicle, GeoBone bone, RenderType renderType,
                                       MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                       float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, CallbackInfo ci) {
        if (BoneHider.isHidden(vehicle, bone.getName())) {
            ci.cancel();
            return;
        }
        // Suspension: intact wheels slide up or down to meet the ground
        float spring = WheelSuspension.offset(vehicle, bone.getName(), partialTick);
        // Tracks bend over their sprung road wheels
        if (spring == 0f) spring = TrackBend.offset(vehicle, bone.getName(), partialTick,
                bone.getPivotY() + bone.getPosY(), bone.getPivotZ() + bone.getPosZ());
        if (spring != 0f) {
            poseStack.pushPose();
            poseStack.translate(0f, spring, 0f);
            wa$sprung.push(bone);
        }
        // Engine-driven fans (Prism Tank) coast to a stop with the engine and spin back up after a repair
        if (EngineFans.isFan(bone.getName())) {
            float angle = EngineFans.angle(vehicle, bone.getRotY());
            if (!Float.isNaN(angle)) bone.setRotY(angle);
        }
        // A turret blown off its destroyed ring: move and tumble it (and the gun under it) around its pivot
        if (bone.getName().equals(TurretFlightRender.BONE) && TurretFlightRender.flying(vehicle, partialTick, WA_POSE, WA_TUMBLE)) {
            poseStack.pushPose();
            poseStack.translate(WA_POSE[0] / 16f, WA_POSE[1] / 16f, WA_POSE[2] / 16f);
            poseStack.translate(bone.getPivotX() / 16f, bone.getPivotY() / 16f, bone.getPivotZ() / 16f);
            poseStack.mulPose(WA_TUMBLE);
            poseStack.translate(-bone.getPivotX() / 16f, -bone.getPivotY() / 16f, -bone.getPivotZ() / 16f);
            wa$pushed++;
        }
    }

    @Inject(method = "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V",
            at = @At("RETURN"), require = 0)
    private void wa$landTurret(PoseStack poseStack, VehicleEntity vehicle, GeoBone bone, RenderType renderType,
                               MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                               float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, CallbackInfo ci) {
        if (!wa$sprung.isEmpty() && wa$sprung.peek() == bone) {
            wa$sprung.pop();
            poseStack.popPose();
        }
        if (wa$pushed > 0 && bone.getName().equals(TurretFlightRender.BONE)) {
            poseStack.popPose();
            wa$pushed--;
        }
    }

    /** A destroyed one-piece turret that stays on is drawn charred; GeckoLib passes the colour on to its child bones. */
    @ModifyVariable(method = "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V", at = @At("HEAD"), ordinal = 1, argsOnly = true, require = 0)
    private float wa$charRed(float value, PoseStack poseStack, VehicleEntity vehicle, GeoBone bone) {
        return BoneHider.isCharred(vehicle, bone.getName()) ? value * BoneHider.CHARRED : value;
    }

    @ModifyVariable(method = "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V", at = @At("HEAD"), ordinal = 2, argsOnly = true, require = 0)
    private float wa$charGreen(float value, PoseStack poseStack, VehicleEntity vehicle, GeoBone bone) {
        return BoneHider.isCharred(vehicle, bone.getName()) ? value * BoneHider.CHARRED : value;
    }

    @ModifyVariable(method = "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V", at = @At("HEAD"), ordinal = 3, argsOnly = true, require = 0)
    private float wa$charBlue(float value, PoseStack poseStack, VehicleEntity vehicle, GeoBone bone) {
        return BoneHider.isCharred(vehicle, bone.getName()) ? value * BoneHider.CHARRED : value;
    }
}
