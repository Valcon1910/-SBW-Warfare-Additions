package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.config.WAConfig;
import com.componentdamage.core.damage.ModifierCalculator;
import com.componentdamage.core.damage.Modifiers;
import com.componentdamage.core.definition.DefinitionRegistry;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.definition.VehicleDefinition;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.network.WANetwork;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4d;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Binds definitions to vehicles, persists state into {@code getPersistentData()}, and queues sync packets.
 */
public final class PartManager {
    /** Vehicles whose state changed this tick (server). Flushed once per server tick. */
    private static final Set<VehicleEntity> DIRTY = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Vehicles with at least one burning part (server). Ticked by {@code FireHandler}. */
    private static final Set<VehicleEntity> BURNING = Collections.newSetFromMap(new IdentityHashMap<>());

    private PartManager() {
    }

    public static PartRuntime runtime(VehicleEntity vehicle) {
        return ((PartHolder) vehicle).wa$runtime();
    }

    public static String vehicleId(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
    }

    /** Returns the bound parts, (re)binding if definitions changed. Null if the vehicle has no definition. */
    public static VehicleParts get(VehicleEntity vehicle) {
        PartRuntime rt = runtime(vehicle);
        DefinitionRegistry registry = DefinitionRegistry.side(vehicle.level().isClientSide());
        if (rt.generation != registry.generation()) {
            rebind(vehicle, rt, registry);
        }
        return rt.parts;
    }

    /** Returns the currently bound parts without binding (safe in hot paths and during entity loading). */
    public static VehicleParts peek(VehicleEntity vehicle) {
        return runtime(vehicle).parts;
    }

    /** Current modifiers, recomputed at most once per game tick. Null if the vehicle has no bound parts. */
    public static Modifiers modifiers(VehicleEntity vehicle) {
        PartRuntime rt = runtime(vehicle);
        VehicleParts parts = rt.parts;
        if (parts == null) return null;
        long time = vehicle.level().getGameTime();
        if (rt.modifiersTime != time) {
            ModifierCalculator.compute(parts, time, vehicle.getUUID().hashCode(), WAConfig.get(), rt.modifiers);
            rt.modifiersTime = time;
        }
        return rt.modifiers;
    }

    private static void rebind(VehicleEntity vehicle, PartRuntime rt, DefinitionRegistry registry) {
        VehicleDefinition def = registry.get(vehicleId(vehicle));
        VehicleParts old = rt.parts;
        rt.generation = registry.generation();
        rt.modifiersTime = Long.MIN_VALUE;
        rt.matrices.clear();
        if (def == null) {
            rt.parts = null;
            return;
        }
        VehicleParts parts = new VehicleParts(def, rt.generation, WAConfig.get());
        if (old != null) {
            // Definition reloaded: carry health over by part id (as a fraction, max health may have changed)
            for (int i = 0; i < parts.size(); i++) {
                int j = old.definition().indexOf(parts.part(i).id());
                if (j >= 0) {
                    parts.setHealth(i, old.fraction(j) * parts.maxHealth(i));
                    parts.setBurning(i, old.burning(j));
                }
            }
        } else if (!vehicle.level().isClientSide()) {
            load(vehicle, parts);
        }
        rt.parts = parts;
        if (vehicle.level().isClientSide()) {
            parts.primeSeenStates();
        } else {
            parts.markDirty();
            commit(vehicle, parts);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Persistence
    // -------------------------------------------------------------------------------------------------------------

    private static void load(VehicleEntity vehicle, VehicleParts parts) {
        CompoundTag data = vehicle.getPersistentData();
        if (!data.contains(WAConstants.NBT_KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag tag = data.getCompound(WAConstants.NBT_KEY);
        CompoundTag health = tag.getCompound("health");
        CompoundTag burning = tag.getCompound("burning");
        for (int i = 0; i < parts.size(); i++) {
            String id = parts.part(i).id();
            if (health.contains(id, Tag.TAG_FLOAT)) {
                // Stored as a fraction so config health multipliers can change between sessions
                parts.setHealth(i, health.getFloat(id) * parts.maxHealth(i));
            }
            parts.setBurning(i, burning.getBoolean(id) && parts.health(i) <= 0);
        }
    }

    private static void save(VehicleEntity vehicle, VehicleParts parts) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1);
        CompoundTag health = new CompoundTag();
        CompoundTag burning = new CompoundTag();
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition def = parts.part(i);
            health.putFloat(def.id(), parts.fraction(i));
            if (parts.burning(i)) burning.putBoolean(def.id(), true);
        }
        tag.put("health", health);
        tag.put("burning", burning);
        vehicle.getPersistentData().put(WAConstants.NBT_KEY, tag);
    }

    /**
     * Call after mutating parts on the server: saves to NBT, queues a sync packet, and tracks burning vehicles.
     */
    public static void commit(VehicleEntity vehicle, VehicleParts parts) {
        if (vehicle.level().isClientSide() || !parts.dirty()) return;
        save(vehicle, parts);
        DIRTY.add(vehicle);
        if (parts.anyBurning()) BURNING.add(vehicle);
        runtime(vehicle).modifiersTime = Long.MIN_VALUE;
        SbwTurretWreck.afterHit(vehicle, parts);
        SbwTurretWreck.afterCommit(vehicle, parts);        notifyApi(vehicle, parts);
    }

    /** Reports part state changes since the last commit to developer API listeners. */
    private static void notifyApi(VehicleEntity vehicle, VehicleParts parts) {
        PartRuntime rt = runtime(vehicle);
        com.componentdamage.core.part.PartState[] seen = rt.apiStates;
        boolean fresh = seen == null || seen.length != parts.size();
        if (fresh) seen = rt.apiStates = new com.componentdamage.core.part.PartState[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            com.componentdamage.core.part.PartState now = parts.state(i);
            com.componentdamage.core.part.PartState before = seen[i];
            seen[i] = now;
            if (!fresh && before != now && com.componentdamage.api.ComponentDamageEvents.hasListeners()) {
                com.componentdamage.api.ComponentDamageEvents.fire(vehicle, com.componentdamage.neoforge.api.ComponentDamageAPI.info(parts, i), before, now);
            }
        }
    }

    /** Server tick end: sends one coalesced state packet per changed vehicle. */
    public static void flush() {
        if (DIRTY.isEmpty()) return;
        for (VehicleEntity vehicle : DIRTY) {
            VehicleParts parts = peek(vehicle);
            if (parts == null || vehicle.isRemoved()) continue;
            WANetwork.sendState(vehicle, parts, null);
            parts.clearDirty();
            WeaponHandler.dropBrokenWeapons(vehicle);
        }
        DIRTY.clear();
    }

    public static Set<VehicleEntity> burningVehicles() {
        return BURNING;
    }

    public static void clearServerState() {
        DIRTY.clear();
        BURNING.clear();
    }

    // -------------------------------------------------------------------------------------------------------------
    // World boxes
    // -------------------------------------------------------------------------------------------------------------

    /**
     * Places every part's OBB in world space using SBW's own transform chain
     * ({@code VehicleEntity.getTransformFromString}), so hull yaw/pitch/roll, turret yaw and gun pitch all apply.
     */
    public static void updateObbs(VehicleEntity vehicle, VehicleParts parts, float partialTick) {
        long time = vehicle.level().getGameTime();
        if (parts.obbsValid(time, partialTick)) return;
        PartRuntime rt = runtime(vehicle);
        Map<String, double[]> cache = rt.matrices;
        // Mark all cached matrices stale by recomputing lazily below
        for (double[] m : cache.values()) m[15] = Double.NaN;
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition def = parts.part(i);
            double[] m = cache.get(def.transform());
            if (m == null) {
                m = new double[16];
                m[15] = Double.NaN;
                cache.put(def.transform(), m);
            }
            if (Double.isNaN(m[15])) {
                Matrix4d mat = vehicle.getTransformFromString(def.transform(), partialTick);
                mat.get(m);
            }
            if (!def.freezeBones().isEmpty() && vehicle instanceof MountPose mp) {
                int mount = mp.wa$mountIndex(def.freezeBones().get(0));
                if (mount >= 0) {
                    // Turret parts swing with their mount: rotate about the mount pivot inside the hull frame
                    double[] pv = mp.wa$mountPivot(mount);
                    double[] turned = new double[16];
                    new Matrix4d().set(m).translate(pv[0], pv[1], pv[2])
                            .rotateY(Math.toRadians(-mp.wa$mountTurn(mount, partialTick)))
                            .translate(-pv[0], -pv[1], -pv[2]).get(turned);
                    parts.obb(i).set(turned, def);
                    continue;
                }
            }
            parts.obb(i).set(m, def);
        }
        parts.markObbsComputed(time, partialTick);
    }
}
