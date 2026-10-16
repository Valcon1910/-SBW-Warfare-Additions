package com.warfareadditions.core.math;

/**
 * Immutable 3x3 rotation matrix stored row-major ({@code m[row * 3 + col]}).
 */
public final class Mat3 {
    public static final Mat3 IDENTITY = new Mat3(new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1});

    private final double[] m;

    private Mat3(double[] m) {
        this.m = m;
    }

    public double get(int row, int col) {
        return m[row * 3 + col];
    }

    /**
     * Builds {@code Ry(yaw) * Rx(pitch) * Rz(roll)} from degrees. Returns {@link #IDENTITY} for all-zero input.
     */
    public static Mat3 fromEulerDegrees(double pitchX, double yawY, double rollZ) {
        if (pitchX == 0 && yawY == 0 && rollZ == 0) return IDENTITY;
        double x = Math.toRadians(pitchX), y = Math.toRadians(yawY), z = Math.toRadians(rollZ);
        double cx = Math.cos(x), sx = Math.sin(x);
        double cy = Math.cos(y), sy = Math.sin(y);
        double cz = Math.cos(z), sz = Math.sin(z);
        double[] ry = {cy, 0, sy, 0, 1, 0, -sy, 0, cy};
        double[] rx = {1, 0, 0, 0, cx, -sx, 0, sx, cx};
        double[] rz = {cz, -sz, 0, sz, cz, 0, 0, 0, 1};
        return new Mat3(mul(mul(ry, rx), rz));
    }

    private static double[] mul(double[] a, double[] b) {
        double[] r = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                r[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
        return r;
    }
}
