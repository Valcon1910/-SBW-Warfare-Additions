package com.componentdamage.neoforge.mixin.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.RepairHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * SBW's Repair Tool crosshair ring ({@code CrossHairOverlay.renderRepairToolCrosshair}) shows the looked-at vehicle's
 * health; while the crosshair is on one of its parts it shows that part's health instead. Optional: {@code require = 0}.
 */
@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.client.overlay.CrossHairOverlay", remap = false)
public abstract class CrossHairOverlayMixin {

    /**
     * SBW finds the looked-at entity by its bounding box, which on a Warfare Vehicles warship does not cover the whole
     * deck. When that misses, the nearest vehicle whose part boxes the look ray crosses (within tool reach) counts.
     */
    @Redirect(method = "renderRepairToolCrosshair", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/tools/TraceTool;findLookingEntity(Lnet/minecraft/world/entity/Entity;D)Lnet/minecraft/world/entity/Entity;"),
            require = 0)
    private net.minecraft.world.entity.Entity wa$lookingAt(net.minecraft.world.entity.Entity looker, double range) {
        net.minecraft.world.entity.Entity found = com.atsuishio.superbwarfare.tools.TraceTool.findLookingEntity(looker, range);
        if (found instanceof VehicleEntity) return found;
        net.minecraft.world.phys.Vec3 eye = looker.getEyePosition(), look = looker.getLookAngle();
        net.minecraft.world.phys.AABB area = looker.getBoundingBox().inflate(RepairHandler.TOOL_REACH + 160);
        VehicleEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (VehicleEntity v : looker.level().getEntitiesOfClass(VehicleEntity.class, area)) {
            VehicleParts parts = PartManager.peek(v);
            if (parts == null) continue;
            int part = RepairHandler.lookedAtPart(v, parts, eye, look);
            if (part < 0) continue;
            double d = v.distanceToSqr(looker);
            if (d < bestD) {
                bestD = d;
                best = v;
            }
        }
        return best != null ? best : found;
    }

    @Redirect(method = "renderRepairToolCrosshair", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;getHealth()F"), require = 0)
    private float wa$partHealth(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.peek(vehicle);
        int part = hovered(vehicle, parts);
        return part >= 0 ? parts.health(part) : vehicle.getHealth();
    }

    @Redirect(method = "renderRepairToolCrosshair", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;getMaxHealth()F"), require = 0)
    private float wa$partMaxHealth(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.peek(vehicle);
        int part = hovered(vehicle, parts);
        return part >= 0 ? parts.maxHealth(part) : vehicle.getMaxHealth();
    }

    private static int hovered(VehicleEntity vehicle, VehicleParts parts) {
        Player player = Minecraft.getInstance().player;
        if (parts == null || player == null) return -1;
        return RepairHandler.lookedAtPart(vehicle, parts, player.getEyePosition(), player.getLookAngle());
    }
}
