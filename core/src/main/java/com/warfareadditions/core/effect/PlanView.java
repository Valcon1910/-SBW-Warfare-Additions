package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;

/**
 * Top-down plan of a vehicle for the HUD damage display: every box (SBW's hull boxes, our part boxes) is projected onto
 * the ground plane in a frame where "forward" points up the screen, as an upright rectangle, then the whole drawing is
 * fitted into a screen rectangle on whole pixels. Reused between frames; nothing is allocated while drawing.
 */
public final class PlanView {
    public static final int MAX_POLYS = 128;
    private static final int MAX_PTS = 4;

    private final float[] xs = new float[MAX_POLYS * MAX_PTS];
    private final float[] ys = new float[MAX_POLYS * MAX_PTS];
    private final int[] counts = new int[MAX_POLYS];
    private final int[] colors = new int[MAX_POLYS];
    private int size;

    private double originX, originZ, sin, cos;
    private float minX, maxX, minY, maxY;


    /**
     * Starts a new plan.
     *
     * @param yawDeg Minecraft yaw of the direction drawn as "up" (the hull, or the turret for a gunner's view)
     */
    public void begin(double originX, double originZ, double yawDeg) {
        this.originX = originX;
        this.originZ = originZ;
        double r = Math.toRadians(yawDeg);
        sin = Math.sin(r);
        cos = Math.cos(r);
        size = 0;
        minX = minY = Float.MAX_VALUE;
        maxX = maxY = -Float.MAX_VALUE;
    }

    /**
     * Adds a box's footprint in colour {@code argb} as an upright rectangle: every edge on screen is horizontal or
     * vertical. Each box axis lying in the ground plane is snapped to the nearer screen axis (keeping its length), so a
     * turned turret or gun shows at its real position and size without slanted edges.
     */
    public void addBox(Obb box, int argb) {
        if (size >= MAX_POLYS) return;
        double dx = box.cx - originX, dz = box.cz - originZ;
        float cxs = (float) -(dx * cos + dz * sin);
        float cys = (float) -(-dx * sin + dz * cos);
        float halfW = 0f, halfH = 0f;
        for (int k = 0; k < 3; k++) {
            double ax = box.ax[k * 3], az = box.ax[k * 3 + 2];
            double sx = -(ax * cos + az * sin), sy = -(-ax * sin + az * cos);
            double len = Math.sqrt(sx * sx + sy * sy);
            if (len < 0.3) continue; // (near) vertical axis: no footprint
            float extent = (float) (box.half(k) * len);
            if (Math.abs(sx) >= Math.abs(sy)) halfW += extent;
            else halfH += extent;
        }
        if (halfW <= 0f || halfH <= 0f) return;
        int base = size * MAX_PTS;
        // Wound like GuiGraphics.fill: top-left, bottom-left, bottom-right, top-right
        xs[base] = cxs - halfW;
        ys[base] = cys - halfH;
        xs[base + 1] = cxs - halfW;
        ys[base + 1] = cys + halfH;
        xs[base + 2] = cxs + halfW;
        ys[base + 2] = cys + halfH;
        xs[base + 3] = cxs + halfW;
        ys[base + 3] = cys - halfH;
        minX = Math.min(minX, cxs - halfW);
        maxX = Math.max(maxX, cxs + halfW);
        minY = Math.min(minY, cys - halfH);
        maxY = Math.max(maxY, cys + halfH);
        counts[size] = 4;
        colors[size] = argb;
        size++;
    }

    /** Maps the plan into the rectangle (uniform scale, centred). Call once after all boxes are added. */
    public void fit(float x, float y, float w, float h) {
        if (size == 0) return;
        float spanX = Math.max(maxX - minX, 0.5f), spanY = Math.max(maxY - minY, 0.5f);
        float s = Math.min(w / spanX, h / spanY);
        float ox = x + w / 2f - (minX + maxX) / 2f * s;
        float oy = y + h / 2f - (minY + maxY) / 2f * s;
        for (int p = 0; p < size; p++) {
            int base = p * MAX_PTS;
            for (int k = 0; k < counts[p]; k++) {
                // Whole pixels: crisp, straight edges
                xs[base + k] = Math.round(ox + xs[base + k] * s);
                ys[base + k] = Math.round(oy + ys[base + k] * s);
            }
        }
    }

    public int size() {
        return size;
    }

    public int count(int poly) {
        return counts[poly];
    }

    public int color(int poly) {
        return colors[poly];
    }

    public float x(int poly, int k) {
        return xs[poly * MAX_PTS + k];
    }

    public float y(int poly, int k) {
        return ys[poly * MAX_PTS + k];
    }

    /** SBW-style damage colour: the HUD colour fading to red as health drops; destroyed parts are dark. */
    public static int damageColor(int hudRgb, float fraction, boolean destroyed, int alpha) {
        if (destroyed) return (alpha << 24) | 0x3A1010;
        float t = 1f - Math.max(0f, Math.min(1f, fraction));
        int r = (hudRgb >> 16) & 0xFF, g = (hudRgb >> 8) & 0xFF, b = hudRgb & 0xFF;
        r = Math.round(r + (0xFF - r) * t);
        g = Math.round(g * (1f - t));
        b = Math.round(b * (1f - t));
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }
}
