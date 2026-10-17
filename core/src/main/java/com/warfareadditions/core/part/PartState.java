package com.warfareadditions.core.part;

import java.util.Locale;

public enum PartState {
    HEALTHY,
    DAMAGED,
    CRITICAL,
    DESTROYED;

    private static final PartState[] VALUES = values();

    /**
     * @param fraction          current / max health
     * @param damagedThreshold  at or below this fraction a part is DAMAGED (default 0.6)
     * @param criticalThreshold at or below this fraction a part is CRITICAL (default 0.25)
     */
    public static PartState of(float fraction, double damagedThreshold, double criticalThreshold) {
        if (fraction <= 0f) return DESTROYED;
        if (fraction <= criticalThreshold) return CRITICAL;
        if (fraction <= damagedThreshold) return DAMAGED;
        return HEALTHY;
    }

    public static PartState byOrdinal(int ordinal) {
        return VALUES[Math.max(0, Math.min(VALUES.length - 1, ordinal))];
    }

    public boolean atLeast(PartState other) {
        return ordinal() >= other.ordinal();
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
