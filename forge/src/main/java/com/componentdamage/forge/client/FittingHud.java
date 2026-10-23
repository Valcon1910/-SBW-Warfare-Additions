package com.componentdamage.forge.client;

import com.componentdamage.core.WAConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Progress bar under the crosshair while the player holds right-click to fit a spare part on a destroyed one. The
 * server sends the progress on each interaction (every 4 ticks); in between the bar runs on smoothly. It fades out
 * when the player lets go, and turns green for a moment once the part is fitted.
 */
public final class FittingHud {
    private static final int W = 150, BAR_H = 5;
    /** Ticks without an update after which the player has let go. */
    private static final int STALE = 9;
    private static final int FADE = 6, DONE_HOLD = 24;
    private static final int ORANGE = 0xE89A2C, GREEN = 0x4CC26A;

    private static String kind = "", partId = "";
    private static int held, total = 1;
    private static long received = Long.MIN_VALUE;

    private FittingHud() {
    }

    public static void update(String kind, String partId, int held, int total) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        FittingHud.kind = kind;
        FittingHud.partId = partId;
        FittingHud.held = held;
        FittingHud.total = Math.max(1, total);
        received = mc.level.getGameTime();
    }

    public static void render(net.minecraftforge.client.gui.overlay.ForgeGui gui, GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui || received == Long.MIN_VALUE) return;
        float since = mc.level.getGameTime() - received + partialTick;
        if (since < 0) since = 0;
        boolean done = held >= total;
        float alpha;
        float progress;
        if (done) {
            progress = 1f;
            alpha = since < DONE_HOLD ? 1f : 1f - (since - DONE_HOLD) / FADE;
        } else {
            progress = Math.min(held + Math.min(since, STALE), total - 1) / (float) total;
            alpha = since < STALE ? 1f : 1f - (since - STALE) / FADE;
        }
        if (alpha <= 0f) {
            received = Long.MIN_VALUE;
            return;
        }
        Font font = mc.font;
        int x = (g.guiWidth() - W) / 2, y = g.guiHeight() / 2 + 22;
        int h = 30;
        // Panel: dark glass with a thin rim and an accent strip on the left
        g.fill(x, y, x + W, y + h, argb(0x0E1116, 0.78f * alpha));
        outline(g, x, y, W, h, argb(0xFFFFFF, 0.12f * alpha));
        int accent = done ? GREEN : lerp(ORANGE, GREEN, progress);
        g.fill(x, y, x + 2, y + h, argb(accent, alpha));

        int ta = Math.max(4, (int) (255 * alpha)) << 24;
        Component title = done
                ? Component.literal("✔ ").append(Component.translatable("message." + WAConstants.MOD_ID + "." + kind + "_replaced"))
                : Component.translatable("hud." + WAConstants.MOD_ID + ".fitting." + kind);
        g.drawString(font, title, x + 7, y + 4, ta | (done ? GREEN : 0xF0F0F0), false);
        String right = done ? "100%" : String.format("%.1fs", Math.max(0f, (total - held - Math.min(since, STALE)) / 20f));
        g.drawString(font, right, x + W - 6 - font.width(right), y + 4, ta | 0xB8BEC8, false);

        // Bar: recessed track, filled part with a lighter top edge, tick marks every quarter
        int bx = x + 7, by = y + 15, bw = W - 13;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + BAR_H + 1, argb(0x000000, 0.6f * alpha));
        g.fill(bx, by, bx + bw, by + BAR_H, argb(0x2A2F38, alpha));
        int fw = Math.round(bw * Mth.clamp(progress, 0f, 1f));
        if (fw > 0) {
            g.fill(bx, by, bx + fw, by + BAR_H, argb(accent, alpha));
            g.fill(bx, by, bx + fw, by + 1, argb(lerp(accent, 0xFFFFFF, 0.45f), alpha));
            if (!done) g.fill(bx + fw - 1, by, bx + fw, by + BAR_H, argb(0xFFFFFF, 0.7f * alpha));
        }
        for (int q = 1; q < 4; q++) {
            int tx = bx + bw * q / 4;
            g.fill(tx, by, tx + 1, by + BAR_H, argb(0x000000, 0.35f * alpha));
        }
        String part = PartHud.label(partId);
        g.pose().pushPose();
        g.pose().translate(bx, by + BAR_H + 3, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.drawString(font, part, 0, 0, ta | 0x9097A3, false);
        g.pose().popPose();
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    private static int argb(int rgb, float alpha) {
        return (Mth.clamp(Math.round(alpha * 255), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private static int lerp(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int gr = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (gr << 8) | bl;
    }
}
