package com.warfareadditions.core.math;

import com.warfareadditions.core.definition.PartDefinition;

/**
 * Mutable world-space oriented bounding box. Instances are reused: {@link #set} overwrites everything and none of
 * the query methods allocate.
 */
public final class Obb {
    /** World centre. */
    public double cx, cy, cz;
    /** Orthonormal world axes: axis k = (ax[3k], ax[3k+1], ax[3k+2]). */
    public final double[] ax = new double[9];
    /** Half extents along the three axes. */
    public double hx, hy, hz;

    /**
     * Places the part's local box with a local-to-world transform.
     *
     * @param m   4x4 transform in column-major order (as written by JOML's {@code Matrix4d.get(double[])})
     * @param def part definition (centre, size and local rotation in the transform's space)
     */
    public Obb set(double[] m, PartDefinition def) {
        double[] c = def.center();
        cx = m[0] * c[0] + m[4] * c[1] + m[8] * c[2] + m[12];
        cy = m[1] * c[0] + m[5] * c[1] + m[9] * c[2] + m[13];
        cz = m[2] * c[0] + m[6] * c[1] + m[10] * c[2] + m[14];
        Mat3 r = def.localRotation();
        for (int k = 0; k < 3; k++) {
            // local axis k after the part's own rotation = column k of r
            double lx = r.get(0, k), ly = r.get(1, k), lz = r.get(2, k);
            double wx = m[0] * lx + m[4] * ly + m[8] * lz;
            double wy = m[1] * lx + m[5] * ly + m[9] * lz;
            double wz = m[2] * lx + m[6] * ly + m[10] * lz;
            // Normalise so a transform with scale does not distort the box
            double len = Math.sqrt(wx * wx + wy * wy + wz * wz);
            if (len < 1e-9) {
                wx = k == 0 ? 1 : 0;
                wy = k == 1 ? 1 : 0;
                wz = k == 2 ? 1 : 0;
                len = 1;
            }
            ax[k * 3] = wx / len;
            ax[k * 3 + 1] = wy / len;
            ax[k * 3 + 2] = wz / len;
        }
        hx = def.halfX();
        hy = def.halfY();
        hz = def.halfZ();
        return this;
    }

    /** Sets an axis-aligned box (used by tests and fallbacks). */
    public Obb setAxisAligned(double cx, double cy, double cz, double hx, double hy, double hz) {
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.hx = hx;
        this.hy = hy;
        this.hz = hz;
        ax[0] = 1; ax[1] = 0; ax[2] = 0;
        ax[3] = 0; ax[4] = 1; ax[5] = 0;
        ax[6] = 0; ax[7] = 0; ax[8] = 1;
        return this;
    }

    /** Makes this box a copy of {@code other}. */
    public Obb copy(Obb other) {
        cx = other.cx;
        cy = other.cy;
        cz = other.cz;
        hx = other.hx;
        hy = other.hy;
        hz = other.hz;
        System.arraycopy(other.ax, 0, ax, 0, 9);
        return this;
    }

    public double half(int k) {
        return k == 0 ? hx : (k == 1 ? hy : hz);
    }

    /**
     * Slab test of the segment start→end against this box.
     *
     * @return the entry parameter t in [0, 1] (0 if the start is inside), or -1 if the segment misses
     */
    public double clip(double sx, double sy, double sz, double ex, double ey, double ez) {
        double rx = sx - cx, ry = sy - cy, rz = sz - cz;
        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        double tEnter = 0.0, tExit = 1.0;
        for (int k = 0; k < 3; k++) {
            double axx = ax[k * 3], axy = ax[k * 3 + 1], axz = ax[k * 3 + 2];
            double origin = rx * axx + ry * axy + rz * axz;
            double dir = dx * axx + dy * axy + dz * axz;
            double h = half(k);
            if (Math.abs(dir) < 1e-9) {
                if (origin < -h || origin > h) return -1;
                continue;
            }
            double inv = 1.0 / dir;
            double t1 = (-h - origin) * inv;
            double t2 = (h - origin) * inv;
            if (t1 > t2) {
                double tmp = t1;
                t1 = t2;
                t2 = tmp;
            }
            if (t1 > tEnter) tEnter = t1;
            if (t2 < tExit) tExit = t2;
            if (tEnter > tExit) return -1;
        }
        return tEnter;
    }

    public boolean contains(double px, double py, double pz) {
        double rx = px - cx, ry = py - cy, rz = pz - cz;
        for (int k = 0; k < 3; k++) {
            double p = rx * ax[k * 3] + ry * ax[k * 3 + 1] + rz * ax[k * 3 + 2];
            if (Math.abs(p) > half(k)) return false;
        }
        return true;
    }

    /** Squared distance from a point to the closest point of the box (0 inside). */
    public double distanceSq(double px, double py, double pz) {
        double rx = px - cx, ry = py - cy, rz = pz - cz;
        double sum = 0;
        for (int k = 0; k < 3; k++) {
            double p = rx * ax[k * 3] + ry * ax[k * 3 + 1] + rz * ax[k * 3 + 2];
            double h = half(k);
            double excess = Math.abs(p) - h;
            if (excess > 0) sum += excess * excess;
        }
        return sum;
    }

    /** Writes the closest point of the box to (px, py, pz) into {@code out[0..2]}. */
    public void closestPoint(double px, double py, double pz, double[] out) {
        double rx = px - cx, ry = py - cy, rz = pz - cz;
        double ox = cx, oy = cy, oz = cz;
        for (int k = 0; k < 3; k++) {
            double axx = ax[k * 3], axy = ax[k * 3 + 1], axz = ax[k * 3 + 2];
            double p = rx * axx + ry * axy + rz * axz;
            double h = half(k);
            if (p > h) p = h;
            if (p < -h) p = -h;
            ox += p * axx;
            oy += p * axy;
            oz += p * axz;
        }
        out[0] = ox;
        out[1] = oy;
        out[2] = oz;
    }

    /** Writes a world point given in box-local unit coordinates (-1..1 per axis) into {@code out}. */
    public void localPoint(double ux, double uy, double uz, double[] out) {
        double lx = ux * hx, ly = uy * hy, lz = uz * hz;
        out[0] = cx + lx * ax[0] + ly * ax[3] + lz * ax[6];
        out[1] = cy + lx * ax[1] + ly * ax[4] + lz * ax[7];
        out[2] = cz + lx * ax[2] + ly * ax[5] + lz * ax[8];
    }

    /** Writes the 8 corners (24 doubles) for debug rendering. */
    public void corners(double[] out24) {
        int i = 0;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    double lx = sx * hx, ly = sy * hy, lz = sz * hz;
                    out24[i++] = cx + lx * ax[0] + ly * ax[3] + lz * ax[6];
                    out24[i++] = cy + lx * ax[1] + ly * ax[4] + lz * ax[7];
                    out24[i++] = cz + lx * ax[2] + ly * ax[5] + lz * ax[8];
                }
            }
        }
    }
}
