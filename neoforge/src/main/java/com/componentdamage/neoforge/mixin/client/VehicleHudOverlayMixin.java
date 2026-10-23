package com.componentdamage.neoforge.mixin.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.neoforge.part.Handbrake;
import com.componentdamage.neoforge.part.WeaponHandler;
import com.atsuishio.superbwarfare.init.ModKeyMappings;
import com.componentdamage.core.WAConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows the handbrake state on wheeled and tracked vehicles where SBW shows helicopter hover mode (bottom left).
 * Optional: {@code require = 0}.
 */
@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.client.overlay.VehicleHudOverlay", remap = false)
public abstract class VehicleHudOverlayMixin {

    @Inject(method = "renderHoverInfo", at = @At("HEAD"), require = 0)
    private void wa$handbrake(GuiGraphics gui, VehicleEntity vehicle, int width, int height, float partialTick, int offset,
            CallbackInfo ci) {
        wa$render(gui, vehicle, height, offset);
    }

    /** "HANDBRAKE ON/OFF [key]" for the driver, at the spot SBW uses for "HOVER ON/OFF". */
    private static void wa$render(GuiGraphics gui, VehicleEntity vehicle, int height, int offset) {
        Minecraft mc = Minecraft.getInstance();
        if (vehicle.getFirstPassenger() != mc.player || !Handbrake.applies(vehicle)) return;
        String key;
        try {
            key = ModKeyMappings.MOVE_SPACE.getKey().getDisplayName().getString();
        } catch (Throwable t) {
            key = "Space";
        }
        Component text = Component.translatable("tips." + WAConstants.MOD_ID + ".handbrake_" + (Handbrake.engaged(vehicle) ? "on" : "off"))
                .append(Component.literal(" [" + key + "]"));
        gui.drawString(mc.font, text, 85, height - 13 - offset, 0xFFFFFFFF, false);
    }

    // Destroyed weapons leave the weapon slot list: SBW lists SeatInfo.weapons(), highlights getWeaponIndex(seat) and
    // reads each slot through getGunData(seat, slot), so all three are mapped to the list of working weapons.
    @Redirect(method = "renderWeaponInfo", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/data/vehicle/subdata/SeatInfo;weapons()Ljava/util/List;"), require = 0)
    private java.util.List<String> wa$hudWeapons(com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo seat, GuiGraphics gui,
            VehicleEntity vehicle, int width, int height) {
        return WeaponHandler.visibleWeapons(vehicle, seat.weapons());
    }

    @Redirect(method = "renderWeaponInfo", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;getWeaponIndex(I)I"), require = 0)
    private int wa$hudIndex(VehicleEntity vehicle, int seat) {
        return WeaponHandler.visibleIndex(vehicle, seat, vehicle.getWeaponIndex(seat));
    }

    @Redirect(method = "renderWeaponInfo", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;getGunData(II)Lcom/atsuishio/superbwarfare/data/gun/GunData;"),
            require = 0)
    private com.atsuishio.superbwarfare.data.gun.GunData wa$hudSlot(VehicleEntity vehicle, int seat, int slot) {
        return vehicle.getGunData(seat, WeaponHandler.realIndex(vehicle, seat, slot));
    }
}
