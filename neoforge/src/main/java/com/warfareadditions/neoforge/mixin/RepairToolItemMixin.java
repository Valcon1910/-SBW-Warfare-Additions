package com.warfareadditions.neoforge.mixin;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.item.gun.special.RepairToolItem;
import com.atsuishio.superbwarfare.world.phys.EntityResult;
import com.warfareadditions.neoforge.part.RepairHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Extends SBW's Repair Tool ({@code RepairToolItem.onRayHitEntity}): besides SBW's hull heal, each hit repairs the part
 * under the crosshair. Optional feature: {@code require = 0}.
 */
@Mixin(value = RepairToolItem.class, remap = false)
public abstract class RepairToolItemMixin {

    @Inject(method = "onRayHitEntity", at = @At("HEAD"), require = 0)
    private void wa$repairParts(Entity shooter, ServerLevel level, GunData data, EntityResult result,
                                Vec3 shootPosition, Vec3 shootDirection, CallbackInfo ci) {
        if (!(result.getEntity() instanceof VehicleEntity vehicle) || vehicle.isWreck() || shooter.isShiftKeyDown()) return;
        // Mirror SBW's rule: an enemy team's vehicle is damaged by the tool, not repaired
        Entity driver = vehicle.getLastDriver();
        if (driver != null && driver.getTeam() != null && !driver.isAlliedTo(shooter)) return;
        RepairHandler.repairToolHit(vehicle, result.getHitPos(), shooter.getEyePosition(), shooter.getLookAngle());
    }
}
