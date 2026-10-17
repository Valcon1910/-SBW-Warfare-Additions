package com.warfareadditions.core.effect;

import com.warfareadditions.core.part.PartState;

/**
 * Pixel image of the damage display: the vehicle drawn in thin green lines, its outline traced from every hitbox seen
 * from above (so it follows the vehicle's shape), each part outlined inside it and filled by its state (yellow,
 * orange, red, blinking orange while burning, always fully black when destroyed). Footprints come from {@link PlanView} in the hull
 * frame; this class maps them to pixels, rasterizes them and composes the colours. The loader draws the result in
 * horizontal runs. Reused between frames.
 */
public final class PlanRaster {
    /** The vehicle's outline. */
    public static final int HULL_LINE = HudColors.GREEN;
    /** Part outlines, a darker green so the vehicle's outline stays the main shape. */
    public static final int PART_LINE = 0xFF2E9E46;
    /** Fill of a destroyed part. */
    public static final int DESTROYED_FILL = 0xFF000000;
    private static final int TINT_ALPHA = 0x90;
    private static final int MAX_PARTS = 256;

    private int w, h;
    private boolean[] hull = new boolean[0];
    /** The turret and barrel, outlined over the hull. */
    private boolean[] top = new boolean[0];
    /** Hitbox mode outlines every part; model mode only fills them inside the vehicle's lines. */
    private boolean outlineParts = true;
    private short[] ids = new short[0];
    private final int[] fills = new int[MAX_PARTS];
    private int parts;
    private int[] out = new int[0];
    private final float[] sx = new float[PlanView.MAX_POINTS], sy = new float[PlanView.MAX_POINTS];

    // Hull frame → pixels
    private float originX, originY, scale, centerX, centerZ, cos = 1, sin;

    /**
     * Starts a new image.
     *
     * @param scale   pixels per block
     * @param centerX hull-frame point drawn in the middle of the image
     * @param angle   extra rotation of the hull frame in radians (the turret-up view), 0 for hull forward up
     */
    public void begin(int w, int h, float scale, float centerX, float centerZ, double angle) {
        this.w = Math.max(0, w);
        this.h = Math.max(0, h);
        int n = this.w * this.h;
        if (hull.length < n) {
            hull = new boolean[n];
            top = new boolean[n];
            ids = new short[n];
            out = new int[n];
        }
        java.util.Arrays.fill(hull, 0, n, false);
        java.util.Arrays.fill(top, 0, n, false);
        outlineParts = true;
        java.util.Arrays.fill(ids, 0, n, (short) -1);
        parts = 0;
        this.originX = this.w / 2f;
        this.originY = this.h / 2f;
        this.scale = scale;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.cos = (float) Math.cos(angle);
        this.sin = (float) Math.sin(angle);
    }

    public int width() {
        return w;
    }

    public int height() {
        return h;
    }

    /** Adds the plan's current footprint to the vehicle's shape. */
    public void addHull(PlanView plan) {
        int n = project(plan);
        if (n == 0) return;
        fill(n, -1);
    }

    /** Adds the plan's current footprint to the turret and barrel, which get their own outline over the hull. */
    public void addTop(PlanView plan) {
        int n = project(plan);
        if (n == 0) return;
        fill(n, -2);
    }

    /** Model mode: the shape comes from the vehicle's model, parts are only filled inside it (no box outlines). */
    public void modelMode() {
        outlineParts = false;
    }

    /**
     * Adds the plan's current footprint as a part, drawn over parts added before it.
     *
     * @param fill ARGB fill, 0 for none
     */
    public void addPart(PlanView plan, int fill) {
        if (parts == MAX_PARTS) return;
        int n = project(plan);
        if (n == 0) return;
        fills[parts] = fill;
        fill(n, parts);
        parts++;
    }

    /** Composes the image; read it with {@link #color}. */
    public void compose() {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                int color = 0;
                int id = ids[i];
                if (top[i] && isEdge(x, y, 2)) {
                    color = HULL_LINE;
                } else if (hull[i] && !top[i] && isEdge(x, y, 1)) {
                    color = HULL_LINE;
                } else if (id >= 0) {
                    if (outlineParts) color = isEdge(x, y, 0) ? PART_LINE : fills[id];
                    else if (hull[i] || top[i] || fills[id] == DESTROYED_FILL) color = fills[id];
                }
                out[i] = color;
            }
        }
    }

    /** ARGB of one pixel after {@link #compose}, 0 for nothing. */
    public int color(int x, int y) {
        return out[y * w + x];
    }

    /**
     * Fill colour of a part: nothing while healthy, then yellow, orange, red as it is damaged, blinking orange while
     * burning, solid black once destroyed (even while it burns).
     */
    public static int fill(float fraction, PartState state, boolean burning, boolean blinkOn) {
        if (state == PartState.DESTROYED || fraction <= 0f) return DESTROYED_FILL;
        if (burning && blinkOn) return (TINT_ALPHA << 24) | (HudColors.ORANGE & 0xFFFFFF);
        if (state == PartState.HEALTHY) return 0;
        return (TINT_ALPHA << 24) | (HudColors.forFraction(fraction, state) & 0xFFFFFF);
    }

    /** layer 0 = part ids, 1 = hull, 2 = turret. */
    private boolean isEdge(int x, int y, int layer) {
        int i = y * w + x;
        return differs(i, x - 1, y, layer) || differs(i, x + 1, y, layer) || differs(i, x, y - 1, layer) || differs(i, x, y + 1, layer);
    }

    private boolean differs(int i, int x, int y, int layer) {
        if (x < 0 || y < 0 || x >= w || y >= h) return true;
        int j = y * w + x;
        return switch (layer) {
            case 1 -> !hull[j] && !top[j];
            case 2 -> !top[j];
            default -> ids[j] != ids[i];
        };
    }

    /** The footprint in pixels (sx/sy). */
    private int project(PlanView plan) {
        int n = plan.count();
        for (int k = 0; k < n; k++) {
            float x = plan.x(k) - centerX, z = plan.z(k) - centerZ;
            float rx = cos * x + sin * z;
            float rz = -sin * x + cos * z;
            // Hull frame +x is the vehicle's left: left on screen; +z (forward) up
            sx[k] = originX - rx * scale;
            sy[k] = originY - rz * scale;
        }
        return n;
    }

    /** Scanline fill of the convex polygon in sx/sy: into the hull mask (id -1), the turret (-2) or the part ids. */
    private void fill(int n, int id) {
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE, sumX = 0, sumY = 0;
        for (int k = 0; k < n; k++) {
            minY = Math.min(minY, sy[k]);
            maxY = Math.max(maxY, sy[k]);
            sumX += sx[k];
            sumY += sy[k];
        }
        boolean any = false;
        int y0 = Math.max(0, (int) Math.ceil(minY - 0.5f)), y1 = Math.min(h - 1, (int) Math.floor(maxY - 0.5f));
        for (int y = y0; y <= y1; y++) {
            float yc = y + 0.5f;
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int k = 0; k < n; k++) {
                int m = (k + 1) % n;
                float ya = sy[k], yb = sy[m];
                if ((ya <= yc && yb > yc) || (yb <= yc && ya > yc)) {
                    float x = sx[k] + (yc - ya) * (sx[m] - sx[k]) / (yb - ya);
                    lo = Math.min(lo, x);
                    hi = Math.max(hi, x);
                }
            }
            if (lo > hi) continue;
            int x0 = Math.max(0, (int) Math.ceil(lo - 0.5f)), x1 = Math.min(w - 1, (int) Math.floor(hi - 0.5f));
            for (int x = x0; x <= x1; x++) {
                set(y * w + x, id);
                any = true;
            }
        }
        if (!any) {
            // Thinner than a pixel: still show it as one
            int x = (int) (sumX / n), y = (int) (sumY / n);
            if (x >= 0 && y >= 0 && x < w && y < h) set(y * w + x, id);
        }
    }

    private void set(int i, int id) {
        if (id == -1) hull[i] = true;
        else if (id == -2) top[i] = true;
        else ids[i] = (short) id;
    }
}
