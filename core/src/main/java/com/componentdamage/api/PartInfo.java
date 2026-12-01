package com.componentdamage.api;

import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;

/**
 * Read-only snapshot of one vehicle part, as returned by the developer API.
 *
 * @param id        part id from the vehicle definition (for example {@code "engine"} or {@code "track_left"})
 * @param type      what kind of part it is
 * @param health    current health
 * @param maxHealth maximum health
 * @param state     HEALTHY, DAMAGED, CRITICAL or DESTROYED
 * @param burning   whether the part is on fire
 */
public record PartInfo(String id, PartType type, float health, float maxHealth, PartState state, boolean burning) {
    /** Health as a fraction from 0 (destroyed) to 1 (full). */
    public float fraction() {
        return maxHealth <= 0 ? 1f : health / maxHealth;
    }
}
