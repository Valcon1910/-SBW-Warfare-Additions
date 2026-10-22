package com.componentdamage.core.part;

import com.componentdamage.core.config.WAConfig;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.definition.VehicleDefinition;
import com.componentdamage.core.math.Obb;

/**
 * Runtime part state of one vehicle instance (one per side). Health is server-authoritative; the client copy is
 * overwritten by sync packets.
 */
public final class VehicleParts {
    /** Maximum hit events carried by one sync packet. */
    public static final int MAX_PENDING_HITS = 4;

    private final VehicleDefinition definition;
    private final int generation;
    private final float[] health;
    private final float[] maxHealth;
    private final boolean[] enabled;
    private final boolean[] burning;
    private final Obb[] worldObbs;
    private final double[] matrixScratch = new double[16];

    /** Game time the world OBBs were last computed (and the partial tick used), to reuse them within a tick. */
    private long obbTime = Long.MIN_VALUE;
    private float obbPartial = Float.NaN;

    private boolean dirty;
    private final int[] pendingHitPart = new int[MAX_PENDING_HITS];
    private final float[] pendingHitPos = new float[MAX_PENDING_HITS * 3];
    private int pendingHits;

    /** Client side: last state per part seen, to detect transitions for one-shot effects. */
    private final byte[] lastSeenState;

    /** Server side: ticks since the last fire damage pulse. */
    public int fireTicker;

    public VehicleParts(VehicleDefinition definition, int generation, WAConfig config) {
        this.definition = definition;
        this.generation = generation;
        int n = definition.size();
        this.health = new float[n];
        this.maxHealth = new float[n];
        this.enabled = new boolean[n];
        this.burning = new boolean[n];
        this.worldObbs = new Obb[n];
        this.lastSeenState = new byte[n];
        for (int i = 0; i < n; i++) {
            PartDefinition p = definition.part(i);
            enabled[i] = config.partEnabled(p.type());
            maxHealth[i] = (float) Math.max(1.0, p.maxHealth() * definition.healthMultiplier()
                    * config.globalHealthMultiplier() * config.typeHealthMultiplier(p.type()));
            health[i] = maxHealth[i];
            worldObbs[i] = new Obb();
        }
    }

    public VehicleDefinition definition() {
        return definition;
    }

    public int generation() {
        return generation;
    }

    public int size() {
        return health.length;
    }

    public PartDefinition part(int i) {
        return definition.part(i);
    }

    public boolean enabled(int i) {
        return enabled[i];
    }

    public float health(int i) {
        return health[i];
    }

    public float maxHealth(int i) {
        return maxHealth[i];
    }

    public float fraction(int i) {
        return enabled[i] ? health[i] / maxHealth[i] : 1f;
    }

    /** Whether a turret ring is destroyed, so the turret (and everything on it) has been thrown off. */
    public boolean turretOff() {
        for (int i = 0; i < size(); i++) {
            if (enabled[i] && health[i] <= 0 && part(i).type() == PartType.TURRET_RING && part(i).fallsOff()) return true;
        }
        return false;
    }

    /** Whether a turret ring that can throw the turret off is still on, and it and the main gun are both at or below 30%. */
    public boolean turretRingWeak() {
        boolean ring = false;
        for (int i = 0; i < size(); i++) {
            if (!enabled[i] || !turretPart(i)) continue;
            if (fraction(i) > 0.3f) return false;
            if (part(i).type() == PartType.TURRET_RING && health[i] > 0) ring = true;
        }
        return ring;
    }

    /** How damaged the turret ring and main gun are together, 0 (full health) to 1 (destroyed); scales the turret's launch. */
    public float turretDamage() {
        float missing = 0;
        int n = 0;
        for (int i = 0; i < size(); i++) {
            if (!enabled[i] || !turretPart(i)) continue;
            missing += 1 - Math.max(0, fraction(i));
            n++;
        }
        return n == 0 ? 0 : missing / n;
    }

    private boolean turretPart(int i) {
        PartType t = part(i).type();
        return (t == PartType.TURRET_RING && part(i).fallsOff()) || t == PartType.MAIN_GUN;
    }

    /**
     * Whether part {@code i} takes no more hits: any destroyed part except the hull body (shots pass through to what
     * is behind it), or anything mounted on a turret that has been thrown off. Its box is still used to aim repairs.
     */
    public boolean hitboxGone(int i) {
        if (!enabled[i]) return false;
        PartDefinition def = part(i);
        if (health[i] <= 0 && def.type() != PartType.BODY) return true;
        return def.attachment() != Attachment.HULL && def.type() != PartType.TURRET_RING && turretOff();
    }

    /** Whether any part's hitbox is gone (see {@link #hitboxGone}). */
    public boolean anyHitboxGone() {
        for (int i = 0; i < size(); i++) {
            if (hitboxGone(i)) return true;
        }
        return false;
    }

    /**
     * Whether a wheel box of SBW's own hitbox centred at (x, y, z) belongs to a destroyed wheel or track: the
     * wheel or track part whose centre is closest is destroyed. Boxes must be up to date.
     */
    public boolean nearestWheelGone(double x, double y, double z) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < size(); i++) {
            if (!enabled[i] || !part(i).type().isLocomotion()) continue;
            Obb b = obb(i);
            double dx = b.cx - x, dy = b.cy - y, dz = b.cz - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best >= 0 && health[best] <= 0;
    }

    public PartState state(int i) {
        if (!enabled[i]) return PartState.HEALTHY;
        WAConfig c = WAConfig.get();
        return PartState.of(fraction(i), c.damagedThreshold(), c.criticalThreshold());
    }

    public boolean burning(int i) {
        return burning[i];
    }

    public boolean anyBurning() {
        for (boolean b : burning) if (b) return true;
        return false;
    }

    public boolean anyDamaged() {
        for (int i = 0; i < health.length; i++) if (enabled[i] && health[i] < maxHealth[i]) return true;
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------
    // Mutation (server)
    // ---------------------------------------------------------------------------------------------------------

    /** Result of {@link #damage}: the state before/after. */
    public record Change(int index, PartState before, PartState after, boolean ignited) {
        public boolean becameDestroyed() {
            return before != PartState.DESTROYED && after == PartState.DESTROYED;
        }
    }

    /**
     * Applies damage (already reduced by armor/multipliers) to a part.
     *
     * @return the change, or null if nothing changed
     */
    public Change damage(int i, float amount) {
        if (!enabled[i] || amount <= 0 || health[i] <= 0) return null;
        PartState before = state(i);
        health[i] = Math.max(0f, health[i] - amount);
        PartState after = state(i);
        boolean ignited = false;
        if (after == PartState.DESTROYED && !burning[i] && WAConfig.get().fireEnabled()
                && part(i).effects().burns(part(i).type())) {
            burning[i] = true;
            ignited = true;
        }
        dirty = true;
        return new Change(i, before, after, ignited);
    }

    /**
     * Repairs a part. A destroyed part comes back at least to {@link WAConfig#repairedDestroyedMinFraction()} and its
     * fire is put out.
     *
     * @return true if anything changed
     */
    public boolean repair(int i, float amount) {
        if (!enabled[i] || health[i] >= maxHealth[i]) return false;
        boolean wasDestroyed = health[i] <= 0;
        float target = health[i] + amount;
        if (wasDestroyed) {
            target = Math.max(target, (float) (maxHealth[i] * WAConfig.get().repairedDestroyedMinFraction()));
        }
        health[i] = Math.min(maxHealth[i], target);
        if (health[i] > 0) burning[i] = false;
        dirty = true;
        return true;
    }

    public void setHealth(int i, float value) {
        float v = Math.max(0f, Math.min(maxHealth[i], value));
        if (v != health[i]) {
            health[i] = v;
            if (v > 0) burning[i] = false;
            dirty = true;
        }
    }

    public void repairFully(int i) {
        if (health[i] != maxHealth[i] || burning[i]) {
            health[i] = maxHealth[i];
            burning[i] = false;
            dirty = true;
        }
    }

    public void setBurning(int i, boolean value) {
        if (burning[i] != value) {
            burning[i] = value;
            dirty = true;
        }
    }

    public void extinguishAll() {
        for (int i = 0; i < burning.length; i++) setBurning(i, false);
    }

    /** Picks the part a repair should work on: destroyed first, then the lowest health fraction. -1 if none. */
    /**
     * Whether a repair tool or kit may work on part {@code i}: it is damaged, and if destroyed, destroyed parts may be
     * field-repaired and the part isn't one that needs a replacement (tracks, wheels, rotors, propellers).
     */
    public boolean fieldRepairable(int i, boolean allowDestroyed) {
        if (!enabled[i] || health[i] >= maxHealth[i]) return false;
        return health[i] > 0 || (allowDestroyed && !definition.part(i).type().needsReplacement());
    }

    public int mostUrgentRepair(boolean allowDestroyed) {
        int best = -1;
        float bestFrac = 2f;
        for (int i = 0; i < health.length; i++) {
            if (!fieldRepairable(i, allowDestroyed)) continue;
            float f = health[i] <= 0 ? -1f : fraction(i);
            if (f < bestFrac) {
                bestFrac = f;
                best = i;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------------------------------------------------
    // Sync bookkeeping
    // ---------------------------------------------------------------------------------------------------------

    public boolean dirty() {
        return dirty;
    }

    public void markDirty() {
        dirty = true;
    }

    public void clearDirty() {
        dirty = false;
        pendingHits = 0;
    }

    public void recordHit(int part, double x, double y, double z) {
        int slot = pendingHits < MAX_PENDING_HITS ? pendingHits++ : MAX_PENDING_HITS - 1;
        pendingHitPart[slot] = part;
        pendingHitPos[slot * 3] = (float) x;
        pendingHitPos[slot * 3 + 1] = (float) y;
        pendingHitPos[slot * 3 + 2] = (float) z;
        dirty = true;
    }

    public int pendingHits() {
        return pendingHits;
    }

    public int pendingHitPart(int k) {
        return pendingHitPart[k];
    }

    public float pendingHitPos(int k, int axis) {
        return pendingHitPos[k * 3 + axis];
    }

    /** Client: applies a received snapshot. */
    public void applySnapshot(float[] newHealth, long burningMask) {
        int n = Math.min(newHealth.length, health.length);
        for (int i = 0; i < n; i++) {
            health[i] = Math.max(0f, Math.min(maxHealth[i], newHealth[i]));
            burning[i] = (burningMask & (1L << i)) != 0;
        }
    }

    public long burningMask() {
        long m = 0;
        for (int i = 0; i < burning.length && i < 64; i++) if (burning[i]) m |= 1L << i;
        return m;
    }

    /**
     * Client: compares the current state with the last one seen and returns the previous state of part {@code i},
     * updating the stored value. Used to fire one-shot effects (track snap, rotor spin-down, ...).
     */
    public PartState swapSeenState(int i) {
        PartState now = state(i);
        PartState before = PartState.byOrdinal(lastSeenState[i]);
        lastSeenState[i] = (byte) now.ordinal();
        return before;
    }

    /** Client: initialises the seen-state table without producing transitions (first snapshot). */
    public void primeSeenStates() {
        for (int i = 0; i < health.length; i++) lastSeenState[i] = (byte) state(i).ordinal();
    }

    // ---------------------------------------------------------------------------------------------------------
    // World-space boxes
    // ---------------------------------------------------------------------------------------------------------

    /**
     * The part the segment start→end enters first, preferring any part over the hull body (whose box holds the
     * others); -1 if it hits none. Boxes must be up to date.
     */
    public int pick(double sx, double sy, double sz, double ex, double ey, double ez) {
        int best = -1, body = -1;
        double bestT = 2, bodyT = 2;
        for (int i = 0; i < size(); i++) {
            if (!enabled(i)) continue;
            double t = obb(i).clip(sx, sy, sz, ex, ey, ez);
            if (t < 0) continue;
            if (part(i).type() == PartType.BODY) {
                if (t < bodyT) {
                    bodyT = t;
                    body = i;
                }
            } else if (t < bestT) {
                bestT = t;
                best = i;
            }
        }
        return best >= 0 ? best : body;
    }

    public Obb obb(int i) {
        return worldObbs[i];
    }

    public double[] matrixScratch() {
        return matrixScratch;
    }

    public boolean obbsValid(long gameTime, float partialTick) {
        return obbTime == gameTime && obbPartial == partialTick;
    }

    public void markObbsComputed(long gameTime, float partialTick) {
        obbTime = gameTime;
        obbPartial = partialTick;
    }

    public void invalidateObbs() {
        obbTime = Long.MIN_VALUE;
    }
}
