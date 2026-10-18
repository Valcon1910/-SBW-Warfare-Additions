package com.warfareadditions.neoforge.mixin.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.RepairHandler;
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
