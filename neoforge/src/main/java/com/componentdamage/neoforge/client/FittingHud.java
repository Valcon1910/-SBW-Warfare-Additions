package com.componentdamage.neoforge.client;

import net.minecraft.client.DeltaTracker;
import com.atsuishio.superbwarfare.client.RenderHelper;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.neoforge.part.RepairHandler;
import com.componentdamage.neoforge.part.TrackFittingHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Crosshair while holding a spare part (Track, Wheel, Propeller, Motor...), drawn like SBW's Repair Tool: aiming at a
 * destroyed part it fits shows SBW's dot with an empty ring, and holding right-click fills the ring as the server
 * reports the fitting progress (smoothly in between its updates, every 4 ticks). The ring turns green once fitted.
 */
public final class FittingHud {
    private static final ResourceLocation POINT = ResourceLocation.fromNamespaceAndPath("superbwarfare", "textures/overlay/crosshair/point.png");
    /** Ticks without an update after which the player has let go. */
    private static final int STALE = 9;
    /** Ticks the full green ring stays after a part was fitted. */
    private static final int DONE_HOLD = 12;
    private static final float[] BACKGROUND = {0f, 0f, 0f, 0.4f};
    private static final float[] FILL = {1f, 1f, 1f, 1f};
    private static final float[] DONE = {0.3f, 0.85f, 0.42f, 1f};

    private static int held, total = 1;
    private static long received = Long.MIN_VALUE;

    private FittingHud() {
    }

    public static void update(String kind, String partId, int held, int total) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        FittingHud.held = held;
        FittingHud.total = Math.max(1, total);
        received = mc.level.getGameTime();
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
        float since = received == Long.MIN_VALUE ? Float.MAX_VALUE : Math.max(0f, mc.level.getGameTime() - received + delta.getGameTimeDeltaPartialTick(false));
        boolean done = held >= total && since < DONE_HOLD;
        float progress = 0f;
        if (done) {
            progress = 1f;
        } else if (held < total && since < STALE) {
            progress = Mth.clamp((held + since) / total, 0f, 1f);
        } else if (!aimingAtFittablePart(mc)) {
            return;
        }
        float cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f;
        RenderHelper.preciseBlit(g, POINT, cx - 7.5f, cy - 7.5f, 0f, 0f, 16f, 16f, 16f, 16f);
        RenderHelper.renderCircularRing(g, cx, cy, 0.035f, 0.028f, BACKGROUND, done ? DONE : FILL, progress, true);
    }

    /** Whether the ring replaces the vanilla crosshair this frame. */
    public static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.options.getCameraType().isFirstPerson()) return false;
        long since = received == Long.MIN_VALUE ? Long.MAX_VALUE : mc.level.getGameTime() - received;
        return since < (held >= total ? DONE_HOLD : STALE) || aimingAtFittablePart(mc);
    }

    /** The held item fits a destroyed part of the vehicle under the crosshair (same test as the server's). */
    private static boolean aimingAtFittablePart(Minecraft mc) {
        if (!(mc.crosshairPickEntity instanceof VehicleEntity vehicle) || vehicle.isWreck() || mc.player.getRootVehicle() == vehicle) return false;
        var types = TrackFittingHandler.fits(mc.player.getMainHandItem());
        if (types == null) types = TrackFittingHandler.fits(mc.player.getOffhandItem());
        return types != null && RepairHandler.destroyedPart(vehicle, mc.player.getEyePosition(), mc.player.getLookAngle(), types) >= 0;
    }
}
