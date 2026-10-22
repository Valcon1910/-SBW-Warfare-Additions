package com.componentdamage.forge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.config.WAClientConfig;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.effect.HudColors;
import com.componentdamage.core.part.PartLabels;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.forge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;


/**
 * Damage display for the driver and gunners: the vehicle seen from above with its damaged parts tinted on it, in
 * SBW's land gunner view in place of its tank icon, otherwise in a small box at the configured corner. Holding the
 * expanded view key (Tab) shows the full panel at the top of the screen, with one health bar row per part.
 */
public final class PartHud {
    private static final int ROW = 10;
    private static final int BAR_W = 34;
    private static final int MIN_PANEL_W = 128;
    /** Smallest the expanded panel's display gets, and the smallest its rows and names are scaled to fit. */
    private static final int MIN_PLAN = 48;
    private static final float MIN_SCALE = 0.5f;
    /** Below this health an essential part's "!" pulses. */
    private static final float WARN_FRACTION = 0.3f;
    /** Centre of the gunner view display, from the bottom middle of the screen: left of SBW's loadout box. */
    private static final int GUNNER_ICON_X = 85, GUNNER_ICON_Y = 56;

    private static final String WARFARE_VEHICLES = "warfare_vehicles";

    private PartHud() {
    }

    public static void render(net.minecraftforge.client.gui.overlay.ForgeGui gui, GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        WAClientConfig cfg = WAClientConfig.get();
        if (!cfg.hudEnabled() || mc.player == null || mc.options.hideGui) return;
        if (!(mc.player.getRootVehicle() instanceof VehicleEntity vehicle) || vehicle.isWreck()) return;
        VehicleParts parts = PartManager.peek(vehicle);
        int sw = g.guiWidth(), sh = g.guiHeight();

        // SBW's land vehicle gunner view: our plan replaces its generic tank icon, in the same place, turret up
        boolean gunnerView = mc.options.getCameraType().isFirstPerson() && "@Land".equals(vehicle.computed().getHudType())
                && vehicle.getSeatIndex(mc.player) == vehicle.computed().getTurretControllerIndex();
        // Held Tab: only the expanded panel, the small displays step aside until it is let go
        if (WAClient.EXPANDED.isDown()) {
            expanded(g, mc, cfg, vehicle, partialTick, sw, sh);
            return;
        }
        int gs = cfg.gunnerDisplaySize();
        if (gunnerView && gs > 0) {
            int gx = sw / 2 + GUNNER_ICON_X - gs / 2, gy = sh - GUNNER_ICON_Y - gs / 2;
            PlanRenderer.render(g, vehicle, gx, gy, gs, gs, true, partialTick);
        }
        if (gunnerView) return;
        // Warfare Vehicles: the gunner view's display in every seat and view, hull up (their guns aim on their own mounts)
        if (WARFARE_VEHICLES.equals(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).getNamespace())) {
            if (gs > 0) PlanRenderer.render(g, vehicle, sw / 2 + GUNNER_ICON_X - gs / 2, sh - GUNNER_ICON_Y - gs / 2, gs, gs, false, partialTick);
            return;
        }
        // Every other seat and vehicle: the same minimal display, just the vehicle with its parts on it
        int size = cfg.displaySize();
        if (size <= 0) return;
        int x = cfg.hudOffsetX();
        int y = cfg.hudOffsetY();
        switch (cfg.hudAnchor()) {
            case TOP_RIGHT -> x = sw - size - x;
            case BOTTOM_LEFT -> y = sh - size - y;
            case BOTTOM_RIGHT -> {
                x = sw - size - x;
                y = sh - size - y;
            }
            default -> {
            }
        }
        g.fill(x, y, x + size, y + size, 0x88000000);
        PlanRenderer.render(g, vehicle, x, y, size, size, false, partialTick);
    }

    /** The full panel: the display and one row per part with a coloured health bar. */
    private static void expanded(GuiGraphics g, Minecraft mc, WAClientConfig cfg, VehicleEntity vehicle, float partialTick, int sw, int sh) {
        VehicleParts parts = PartManager.peek(vehicle);
        int rows = 0;
        if (parts != null) for (int i = 0; i < parts.size(); i++) if (parts.enabled(i)) rows++;
        // Fit the screen: the display gives up height first (down to MIN_PLAN), then the rows shrink
        int room = sh - 2 * Math.max(cfg.hudOffsetY(), 0) - 16;
        int planH = Math.max(cfg.displaySize(), 0);
        if (planH > 0) planH = Math.max(Math.min(planH, room - 4 - rows * ROW), Math.min(planH, MIN_PLAN));
        float rowScale = rows == 0 ? 1f : Math.min(1f, Math.max(MIN_SCALE, (room - (planH > 0 ? planH + 4 : 0)) / (float) (rows * ROW)));
        int panelW = Math.max(MIN_PANEL_W, planH + 12);
        if (planH == 0 && rows == 0) return;
        int height = 14 + (planH > 0 ? planH + 4 : 0) + (int) Math.ceil(rows * ROW * rowScale) + 2;

        // Starts at the top of the screen, on the configured side
        int x = cfg.hudOffsetX();
        int y = cfg.hudOffsetY();
        if (cfg.hudAnchor() == WAClientConfig.HudAnchor.TOP_RIGHT || cfg.hudAnchor() == WAClientConfig.HudAnchor.BOTTOM_RIGHT) x = sw - panelW - x;

        Font font = mc.font;
        g.fill(x, y, x + panelW, y + height, 0x88000000);
        g.fill(x, y, x + panelW, y + 1, 0xCC66FF99);
        g.drawString(font, Component.translatable("hud." + WAConstants.MOD_ID + ".title"), x + 4, y + 3, 0xFFE0E0E0, false);
        // Damage display: the vehicle's own model seen from above, forward up
        if (planH > 0) {
            PlanRenderer.render(g, vehicle, x + 6, y + 15, panelW - 12, planH, false, partialTick);
            y += planH + 4;
        }
        if (parts == null) return;

        g.pose().pushPose();
        g.pose().translate(x, y + 14, 0f);
        g.pose().scale(rowScale, rowScale, 1f);
        int w = Math.round(panelW / rowScale);
        x = 0;
        y = -14;
        int row = 0;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i)) continue;
            int ry = y + 14 + row * ROW;
            row++;
            PartState state = parts.state(i);
            float frac = parts.fraction(i);
            int color = HudColors.forFraction(frac, state);
            int textColor = state == PartState.DESTROYED ? HudColors.DESTROYED_TEXT : 0xFFFFFFFF;

            // Health bar
            int bx = x + w - BAR_W - 4;
            g.fill(bx, ry + 1, bx + BAR_W, ry + 7, 0xFF303030);
            int filled = Math.round(BAR_W * Math.max(0f, Math.min(1f, frac)));
            g.fill(bx, ry + 1, bx + Math.max(filled, state == PartState.DESTROYED ? BAR_W : 0), ry + 7, color);
            // State dot + name
            g.fill(x + 4, ry + 2, x + 8, ry + 6, color);
            String label = label(parts.part(i).id());
            if (parts.burning(i)) {
                // Burning: blinking orange text
                if ((mc.level.getGameTime() / 8) % 2 == 0) textColor = HudColors.ORANGE;
            }
            // Long names shrink to fit their space instead of being cut off
            // Essential parts warn with a red "!" after the name: solid once broken, pulsing black to red under 30%
            PartDefinition def = parts.part(i);
            int warn = 0;
            if (def.essential() && !def.type().isLocomotion()) {
                if (state == PartState.DESTROYED) warn = HudColors.RED;
                else if (frac < WARN_FRACTION) warn = pulse(HudColors.RED);
            }
            int bang = warn != 0 ? font.width("!") + 3 : 0;
            int space = w - BAR_W - 18 - bang, lw = font.width(label);
            int drawn;
            if (lw <= space) {
                g.drawString(font, label, x + 11, ry, textColor, false);
                drawn = lw;
            } else {
                drawn = space;
                float k = Math.max(MIN_SCALE, space / (float) lw);
                g.pose().pushPose();
                g.pose().translate(x + 11, ry + font.lineHeight * (1f - k) / 2f, 0f);
                g.pose().scale(k, k, 1f);
                g.drawString(font, font.plainSubstrByWidth(label, Math.round(space / k)), 0, 0, textColor, false);
                g.pose().popPose();
                drawn = Math.min(space, Math.round(lw * k));
            }
            if (warn != 0) g.drawString(font, "!", x + 11 + drawn + 3, ry, warn, false);
        }
        g.pose().popPose();
    }

    /** Mixes black into {@code rgb} and back about once a second (the "about to break" warning). */
    private static int pulse(int rgb) {
        float t = 0.5f + 0.5f * (float) Math.sin((System.currentTimeMillis() % 1000L) / 1000.0 * Math.PI * 2);
        int r = Math.round(((rgb >> 16) & 0xFF) * t), gr = Math.round(((rgb >> 8) & 0xFF) * t), b = Math.round((rgb & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
    }

    /** {@code part.<modid>.id.<id>} if a translation exists, else the id prettified ("wheel_left_0" → "Wheel Left 0"). */
    static String label(String id) {
        Component translated = Component.translatableWithFallback(PartLabels.key(WAConstants.MOD_ID, id), PartLabels.prettify(id));
        return translated.getString();
    }
}
