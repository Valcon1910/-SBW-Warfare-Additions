package com.componentdamage.api;

import com.componentdamage.core.part.PartState;

/**
 * Called on the server whenever a part's state changes (for example HEALTHY to DAMAGED, or DESTROYED back to
 * DAMAGED after a repair). Register it with {@code ComponentDamageAPI.registerListener}.
 *
 * <p>{@code vehicle} is the SBW {@code VehicleEntity}. It is typed as {@code Object} so the same interface works on
 * both Forge and NeoForge; cast it in your listener.
 */
@FunctionalInterface
public interface PartChangeListener {
    void onPartStateChanged(Object vehicle, PartInfo part, PartState before, PartState after);
}
