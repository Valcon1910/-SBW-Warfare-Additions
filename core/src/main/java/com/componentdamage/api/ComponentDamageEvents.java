package com.componentdamage.api;

import com.componentdamage.core.part.PartState;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Listener registry behind the developer API. Mods should use {@code ComponentDamageAPI} instead of this class. */
public final class ComponentDamageEvents {
    private static final List<PartChangeListener> LISTENERS = new CopyOnWriteArrayList<>();

    private ComponentDamageEvents() {
    }

    public static void register(PartChangeListener listener) {
        if (listener != null) LISTENERS.add(listener);
    }

    public static void unregister(PartChangeListener listener) {
        LISTENERS.remove(listener);
    }

    public static boolean hasListeners() {
        return !LISTENERS.isEmpty();
    }

    /** Notifies every listener; one failing listener never breaks the others or the mod. */
    public static void fire(Object vehicle, PartInfo part, PartState before, PartState after) {
        for (PartChangeListener l : LISTENERS) {
            try {
                l.onPartStateChanged(vehicle, part, before, after);
            } catch (RuntimeException e) {
                System.err.println("[sbw-component-damage] API listener failed: " + e);
            }
        }
    }
}
