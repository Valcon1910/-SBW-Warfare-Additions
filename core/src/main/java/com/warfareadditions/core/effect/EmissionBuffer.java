package com.warfareadditions.core.effect;

/**
 * Reusable list of planned particle emissions. Positions are box-local unit coordinates (-1..1 per axis) of a part,
 * converted to world space by the loader with {@code Obb.localPoint}.
 */
public final class EmissionBuffer {
    private final int capacity;
    private final EffectKind[] kinds;
    private final int[] parts;
    private final float[] local;
    private int size;
    private int particles;

    public EmissionBuffer(int capacity) {
        this.capacity = capacity;
        this.kinds = new EffectKind[capacity];
        this.parts = new int[capacity];
        this.local = new float[capacity * 3];
    }

    public void clear() {
        size = 0;
        particles = 0;
    }

    public int size() {
        return size;
    }

    public int particles() {
        return particles;
    }

    public boolean add(EffectKind kind, int part, float ux, float uy, float uz) {
        if (size >= capacity) return false;
        kinds[size] = kind;
        parts[size] = part;
        local[size * 3] = ux;
        local[size * 3 + 1] = uy;
        local[size * 3 + 2] = uz;
        size++;
        particles++;
        return true;
    }

    public EffectKind kind(int i) {
        return kinds[i];
    }

    public int part(int i) {
        return parts[i];
    }

    public float localX(int i) {
        return local[i * 3];
    }

    public float localY(int i) {
        return local[i * 3 + 1];
    }

    public float localZ(int i) {
        return local[i * 3 + 2];
    }
}
