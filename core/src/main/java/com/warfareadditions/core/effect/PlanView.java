package com.warfareadditions.core.effect;

import com.warfareadditions.core.math.Obb;

/**
 * Geometry for the HUD damage display, which draws the vehicle from straight above with the hull fixed "forward up"
 * ({@link PlanRaster}). Works in the <b>hull frame</b>: the ground plane relative to the vehicle's origin, rotated so the hull
 * faces +z (its left is +x), the same frame SBW renders the model in before applying the vehicle's yaw.
 * <p>
 * Boxes are turned into ground footprints (convex polygons) in that frame, and every footprint grows the vehicle
 * type's {@link Extents}. The display's zoom comes from those extents, which only ever grow, so the drawing never
 * pulses while the vehicle or its turret turns. Reused between frames; nothing is allocated while drawing.
 */
public final class PlanView {
    /** Most points a box footprint can have (the outline of 8 corners seen from above). */
    public static final int MAX_POINTS = 8;
    /** Breathing room around the vehicle, as a fraction of its size (the model sticks out of its boxes a little). */
    public static final float MARGIN = 0.08f;

    private final float[] px = new float[MAX_POINTS], pz = new float[MAX_POINTS];
    private final float[] hx = new float[8], hz = new float[8];
    private final float[] bx = new float[17], bz = new float[17];
    private double originX, originZ, sin, cos;
    private int count;

    /** Ground extents of one vehicle type in the hull frame, grown from every box seen. */
    public static final class Extents {
        public float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        /** Largest distance of any point from the vehicle's origin: the reach of a full turn. */
        public float radius;

        public boolean isEmpty() {
            return minX > maxX;
        }

        public void include(float x, float z) {
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
            radius = Math.max(radius, (float) Math.sqrt(x * x + z * z));
        }

        /** Pixels per block so the whole vehicle fits a w × h area with the hull forward up. */
        public float hullScale(float w, float h) {
            float spanX = Math.max(maxX - minX, 0.5f) * (1f + 2f * MARGIN);
            float spanZ = Math.max(maxZ - minZ, 0.5f) * (1f + 2f * MARGIN);
            return Math.min(w / spanX, h / spanZ);
        }

        /** Pixels per block so the vehicle fits a w × h area in any rotation around its origin (turret-up view). */
        public float turnScale(float w, float h) {
            return Math.min(w, h) / (2f * Math.max(radius, 0.25f) * (1f + MARGIN));
        }

        public float centerX() {
            return (minX + maxX) / 2f;
        }

        public float centerZ() {
            return (minZ + maxZ) / 2f;
        }
    }

    /**
     * Sets the hull frame for the following {@link #footprint} calls.
     *
     * @param yawDeg Minecraft yaw of the hull (the yaw SBW renders the model with)
     */
    public void begin(double originX, double originZ, double yawDeg) {
        this.originX = originX;
        this.originZ = originZ;
        double r = Math.toRadians(yawDeg);
        sin = Math.sin(r);
        cos = Math.cos(r);
    }

    /**
     * Computes a box's footprint in the hull frame (read with {@link #x}/{@link #z}, {@link #count} points, counter-
     * clockwise seen from above) and grows {@code extents} with it.
     *
     * @return the number of points, 0 for a box with no area seen from above
     */
    public int footprint(Obb box, Extents extents) {
        int n = 0;
        for (int i = 0; i < 8; i++) {
            double sx = (i & 1) == 0 ? -1 : 1, sy = (i & 2) == 0 ? -1 : 1, sz = (i & 4) == 0 ? -1 : 1;
            double wx = box.cx + sx * box.hx * box.ax[0] + sy * box.hy * box.ax[3] + sz * box.hz * box.ax[6] - originX;
            double wz = box.cz + sx * box.hx * box.ax[2] + sy * box.hy * box.ax[5] + sz * box.hz * box.ax[8] - originZ;
            // World → hull frame: undo the yaw rotation (YP(-yaw)) SBW applies to the model
            hx[n] = (float) (wx * cos + wz * sin);
            hz[n] = (float) (-wx * sin + wz * cos);
            n++;
        }
        count = convexHull(n);
        if (extents != null) {
            for (int i = 0; i < count; i++) extents.include(px[i], pz[i]);
        }
        return count;
    }

    /**
     * Footprint of points given in the hull frame itself (a model cube or polygon), optionally turned by an angle
     * around a pivot (the turret). Same output as {@link #footprint}.
     *
     * @param cos cosine of the turn (1 for none)
     * @param sin sine of the turn (0 for none)
     */
    public int footprintLocal(double[] xs, double[] zs, double pivotX, double pivotZ, double cos, double sin, Extents extents) {
        int n = Math.min(xs.length, 8);
        for (int i = 0; i < n; i++) {
            double x = xs[i] - pivotX, z = zs[i] - pivotZ;
            hx[i] = (float) (x * cos + z * sin + pivotX);
            hz[i] = (float) (-x * sin + z * cos + pivotZ);
        }
        count = convexHull(n);
        if (extents != null) {
            for (int i = 0; i < count; i++) extents.include(px[i], pz[i]);
        }
        return count;
    }

    public int count() {
        return count;
    }

    public float x(int i) {
        return px[i];
    }

    public float z(int i) {
        return pz[i];
    }

    /** Monotone chain over hx/hz into px/pz; returns the hull size (0 when degenerate). */
    private int convexHull(int n) {
        // Insertion sort by x then z: 8 points
        for (int i = 1; i < n; i++) {
            float x = hx[i], z = hz[i];
            int j = i - 1;
            while (j >= 0 && (hx[j] > x || (hx[j] == x && hz[j] > z))) {
                hx[j + 1] = hx[j];
                hz[j + 1] = hz[j];
                j--;
            }
            hx[j + 1] = x;
            hz[j + 1] = z;
        }
        int k = 0;
        // Lower hull then upper hull (the first point is repeated at the end and dropped)
        for (int i = 0; i < n; i++) {
            while (k >= 2 && cross(bx[k - 2], bz[k - 2], bx[k - 1], bz[k - 1], hx[i], hz[i]) <= 1e-6f) k--;
            bx[k] = hx[i];
            bz[k] = hz[i];
            k++;
        }
        for (int i = n - 2, lower = k + 1; i >= 0; i--) {
            while (k >= lower && cross(bx[k - 2], bz[k - 2], bx[k - 1], bz[k - 1], hx[i], hz[i]) <= 1e-6f) k--;
            bx[k] = hx[i];
            bz[k] = hz[i];
            k++;
        }
        int size = Math.min(k - 1, MAX_POINTS);
        if (size < 3) return 0;
        System.arraycopy(bx, 0, px, 0, size);
        System.arraycopy(bz, 0, pz, 0, size);
        return size;
    }

    private static float cross(float ax, float az, float bx, float bz, float cx, float cz) {
        return (bx - ax) * (cz - az) - (bz - az) * (cx - ax);
    }
}
