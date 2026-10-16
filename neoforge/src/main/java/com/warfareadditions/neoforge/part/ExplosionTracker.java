package com.warfareadditions.neoforge.part;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Remembers explosions detonated this tick (from {@code ExplosionEvent.Detonate}, fired by both vanilla and SBW's
 * {@code CustomExplosion} right before damage is applied), so part damage can use the real centre and radius.
 */
public final class ExplosionTracker {
    private static final int SIZE = 16;
    private static final Level[] LEVELS = new Level[SIZE];
    private static final double[] DATA = new double[SIZE * 4];
    private static final long[] TIMES = new long[SIZE];
    private static int next;

    private ExplosionTracker() {
    }

    public static synchronized void record(Level level, Vec3 center, float radius) {
        int i = next;
        next = (next + 1) % SIZE;
        LEVELS[i] = level;
        TIMES[i] = level.getGameTime();
        DATA[i * 4] = center.x;
        DATA[i * 4 + 1] = center.y;
        DATA[i * 4 + 2] = center.z;
        DATA[i * 4 + 3] = radius;
    }

    /**
     * Finds the most recent explosion of this tick that can reach a vehicle at {@code pos} with the given size.
     *
     * @param out receives x, y, z, radius
     */
    public static synchronized boolean find(Level level, Vec3 pos, double vehicleSize, double[] out) {
        long now = level.getGameTime();
        for (int k = 1; k <= SIZE; k++) {
            int i = Math.floorMod(next - k, SIZE);
            if (LEVELS[i] != level || TIMES[i] != now) continue;
            double dx = DATA[i * 4] - pos.x, dy = DATA[i * 4 + 1] - pos.y, dz = DATA[i * 4 + 2] - pos.z;
            double reach = DATA[i * 4 + 3] * 2.0 + vehicleSize;
            if (dx * dx + dy * dy + dz * dz <= reach * reach) {
                System.arraycopy(DATA, i * 4, out, 0, 4);
                return true;
            }
        }
        return false;
    }

    public static synchronized void clear() {
        for (int i = 0; i < SIZE; i++) LEVELS[i] = null;
    }
}
