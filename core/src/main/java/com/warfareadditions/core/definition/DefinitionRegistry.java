package com.warfareadditions.core.definition;

import java.util.Map;

/**
 * Immutable snapshot of loaded definitions, swapped atomically on reload/sync. There is one instance per logical
 * side so an integrated server and its client never step on each other.
 */
public final class DefinitionRegistry {
    private static final DefinitionRegistry SERVER = new DefinitionRegistry();
    private static final DefinitionRegistry CLIENT = new DefinitionRegistry();

    private volatile Map<String, VehicleDefinition> definitions = Map.of();
    private volatile int generation;

    public static DefinitionRegistry server() {
        return SERVER;
    }

    public static DefinitionRegistry client() {
        return CLIENT;
    }

    public static DefinitionRegistry side(boolean clientSide) {
        return clientSide ? CLIENT : SERVER;
    }

    public VehicleDefinition get(String vehicleId) {
        return definitions.get(vehicleId);
    }

    public Map<String, VehicleDefinition> all() {
        return definitions;
    }

    /** Bumped on every replace; runtime state compares it to re-bind after /reload. */
    public int generation() {
        return generation;
    }

    public void replace(Map<String, VehicleDefinition> newDefinitions) {
        this.definitions = Map.copyOf(newDefinitions);
        this.generation++;
    }

    public void clear() {
        replace(Map.of());
    }
}
