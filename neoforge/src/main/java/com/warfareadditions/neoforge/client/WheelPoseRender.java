package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.warfareadditions.neoforge.part.MovementHandler;

/** Puts the broken-wheel drop and lean on the model, in the same hull frame as {@link MovementHandler#wheelPose}. */
public final class WheelPoseRender {
    private WheelPoseRender() {
    }

    public static void apply(VehicleEntity vehicle, PoseStack pose, float partialTick) {
        if (!MovementHandler.hasWheelPose(vehicle)) return;
        float[] p = MovementHandler.wheelPose(vehicle, partialTick);
        pose.translate(0f, -p[0], 0f);
        pose.mulPose(Axis.XP.rotationDegrees(p[1]));
        pose.mulPose(Axis.ZP.rotationDegrees(p[2]));
    }
}
