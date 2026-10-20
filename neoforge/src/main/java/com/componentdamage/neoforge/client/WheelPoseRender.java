package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.componentdamage.neoforge.part.MovementHandler;

/** Puts the hull body's lift, pitch and roll on the model, in the same hull frame as {@link MovementHandler#wheelPose}. */
public final class WheelPoseRender {
    private WheelPoseRender() {
    }

    public static void apply(VehicleEntity vehicle, PoseStack pose, float partialTick) {
        if (!MovementHandler.hasWheelPose(vehicle)) return;
        float[] p = MovementHandler.wheelPose(vehicle, partialTick);
        // The model is drawn turned half a turn about Y from the part/hitbox frame the pose is fitted in (GeckoLib's
        // own 180° yaw), so its pitch and roll axes point the other way: negate both, or the hull leans away from
        // the broken wheels
        pose.translate(0, p[3], 0);
        pose.mulPose(Axis.XP.rotationDegrees(-p[1]));
        pose.mulPose(Axis.ZP.rotationDegrees(-p[2]));
    }
}
