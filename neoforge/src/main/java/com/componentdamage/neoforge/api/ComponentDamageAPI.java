package com.componentdamage.neoforge.api;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.api.ComponentDamageEvents;
import com.componentdamage.api.PartChangeListener;
import com.componentdamage.api.PartInfo;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Public developer API for SBW Warfare Additions (component damage).
 *
 * <p>Use it from other mods to read part health, damage or repair parts, and get told when a part changes state.
 * Methods that change parts only work on the server; on the client they do nothing and return false.
 * Everything here is safe to call for vehicles that have no part definition.
 */
public final class ComponentDamageAPI {
    /** Bumped when the API changes in a way that may break callers. */
    public static final int API_VERSION = 1;

    private ComponentDamageAPI() {
    }

    /** True if this vehicle has component damage (a part definition). */
    public static boolean hasParts(VehicleEntity vehicle) {
        return PartManager.get(vehicle) != null;
    }

    /** Snapshot of every part on the vehicle, or an empty list. */
    public static List<PartInfo> getParts(VehicleEntity vehicle) {
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null) return Collections.emptyList();
        List<PartInfo> out = new ArrayList<>(parts.size());
        for (int i = 0; i < parts.size(); i++) out.add(info(parts, i));
        return out;
    }

    /** Snapshot of one part by id. */
    public static Optional<PartInfo> getPart(VehicleEntity vehicle, String partId) {
        VehicleParts parts = PartManager.get(vehicle);
        int i = index(parts, partId);
        return i < 0 ? Optional.empty() : Optional.of(info(parts, i));
    }

    /** Deals damage straight to a part (no armor applied). Returns true if anything changed. Server only. */
    public static boolean damagePart(VehicleEntity vehicle, String partId, float amount) {
        if (vehicle.level().isClientSide()) return false;
        VehicleParts parts = PartManager.get(vehicle);
        int i = index(parts, partId);
        if (i < 0 || parts.damage(i, amount) == null) return false;
        PartManager.commit(vehicle, parts);
        return true;
    }

    /** Repairs a part by an amount of health. Returns true if anything changed. Server only. */
    public static boolean repairPart(VehicleEntity vehicle, String partId, float amount) {
        if (vehicle.level().isClientSide()) return false;
        VehicleParts parts = PartManager.get(vehicle);
        int i = index(parts, partId);
        if (i < 0 || !parts.repair(i, amount)) return false;
        PartManager.commit(vehicle, parts);
        return true;
    }

    /** Sets a part's health directly (clamped to 0..max). Returns true if the part exists. Server only. */
    public static boolean setPartHealth(VehicleEntity vehicle, String partId, float health) {
        if (vehicle.level().isClientSide()) return false;
        VehicleParts parts = PartManager.get(vehicle);
        int i = index(parts, partId);
        if (i < 0) return false;
        parts.setHealth(i, health);
        PartManager.commit(vehicle, parts);
        return true;
    }

    /** Fully repairs every part and puts out fires. Returns true if the vehicle has parts. Server only. */
    public static boolean repairAll(VehicleEntity vehicle) {
        if (vehicle.level().isClientSide()) return false;
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null) return false;
        for (int i = 0; i < parts.size(); i++) parts.repairFully(i);
        PartManager.commit(vehicle, parts);
        return true;
    }

    /** Get told (on the server) whenever any part on any vehicle changes state. */
    public static void registerListener(PartChangeListener listener) {
        ComponentDamageEvents.register(listener);
    }

    public static void unregisterListener(PartChangeListener listener) {
        ComponentDamageEvents.unregister(listener);
    }

    /** Internal: builds a snapshot. */
    public static PartInfo info(VehicleParts parts, int i) {
        return new PartInfo(parts.part(i).id(), parts.part(i).type(), parts.health(i), parts.maxHealth(i),
                parts.state(i), parts.burning(i));
    }

    private static int index(VehicleParts parts, String partId) {
        return parts == null || partId == null ? -1 : parts.definition().indexOf(partId);
    }
}
