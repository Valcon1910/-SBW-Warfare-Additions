package com.warfareadditions.forge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.effect.HudColors;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.forge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Part status panel for the driver and gunners: one row per part with a coloured health bar
 * (green / yellow / orange / red / black), drawn in SBW's flat, translucent HUD style.
 */
public final class PartHud {
    private static final int ROW = 10;
    private static final int BAR_W = 34;
    private static final int PANEL_W = 128;

    private PartHud() {
    }

    public static void render(net.minecraftforge.client.gui.overlay.ForgeGui gui, GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        WAClientConfig cfg = WAClientConfig.get();
        if (!cfg.hudEnabled() || mc.player == null || mc.options.hideGui) return;
        if (!(mc.player.getRootVehicle() instanceof VehicleEntity vehicle) || vehicle.isWreck()) return;
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts == null) return;

        int rows = 0;
        for (int i = 0; i < parts.size(); i++) if (parts.enabled(i)) rows++;
        if (rows == 0) return;
        int height = 14 + rows * ROW;

        int x = cfg.hudOffsetX();
        int y = cfg.hudOffsetY();
        int sw = g.guiWidth(), sh = g.guiHeight();
        switch (cfg.hudAnchor()) {
            case TOP_RIGHT -> x = sw - PANEL_W - x;
            case BOTTOM_LEFT -> y = sh - height - y;
            case BOTTOM_RIGHT -> {
                x = sw - PANEL_W - x;
                y = sh - height - y;
            }
            default -> {
            }
        }

        Font font = mc.font;
        g.fill(x, y, x + PANEL_W, y + height, 0x88000000);
        g.fill(x, y, x + PANEL_W, y + 1, 0xCC66FF99);
        g.drawString(font, Component.translatable("hud." + WAConstants.MOD_ID + ".title"), x + 4, y + 3, 0xFFE0E0E0, false);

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
            int bx = x + PANEL_W - BAR_W - 4;
            g.fill(bx, ry + 1, bx + BAR_W, ry + 7, 0xFF303030);
            int filled = Math.round(BAR_W * Math.max(0f, Math.min(1f, frac)));
            g.fill(bx, ry + 1, bx + Math.max(filled, state == PartState.DESTROYED ? BAR_W : 0), ry + 7, color);
            // State dot + name
            g.fill(x + 4, ry + 2, x + 8, ry + 6, color);
            String label = label(parts.part(i).id());
            if (parts.burning(i)) {
                // Burning: blinking orange text
                label = label + " !";
                if ((mc.level.getGameTime() / 8) % 2 == 0) textColor = HudColors.ORANGE;
            }
            g.drawString(font, font.plainSubstrByWidth(label, PANEL_W - BAR_W - 18), x + 11, ry, textColor, false);
        }
    }

    /** {@code part.<modid>.id.<id>} if a translation exists, else the id prettified ("wheel_left_0" → "Wheel Left 0"). */
    static String label(String id) {
        String key = "part." + WAConstants.MOD_ID + ".id." + id;
        Component translated = Component.translatableWithFallback(key, prettify(id));
        return translated.getString();
    }

    static String prettify(String id) {
        StringBuilder sb = new StringBuilder();
        for (String piece : id.split("_")) {
            if (piece.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(piece.charAt(0))).append(piece.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }
}
