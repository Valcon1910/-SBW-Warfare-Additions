package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.definition.DefinitionParser;
import com.componentdamage.core.definition.DefinitionRegistry;
import com.componentdamage.core.definition.VehicleDefinition;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.ComponentDamageNeoForge;
import com.componentdamage.neoforge.network.DefinitionsPayload;
import com.componentdamage.neoforge.network.PartStatePayload;
import com.componentdamage.neoforge.network.WANetwork;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.PartRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Client-only packet handling. Only referenced from handler lambdas that run on the physical client. */
public final class ClientPayloadHandler {
    private ClientPayloadHandler() {
    }

    public static void handleDefinitions(DefinitionsPayload payload) {
        Map<String, VehicleDefinition> map = new LinkedHashMap<>();
        payload.definitions().forEach((id, json) -> {
            try {
                VehicleDefinition def = DefinitionParser.parse(id, json, msg -> { });
                if (def != null) map.put(def.vehicleId(), def);
            } catch (RuntimeException e) {
                ComponentDamageNeoForge.LOGGER.warn("[{}] Bad synced definition for {}: {}", WAConstants.MOD_NAME, id, e.toString());
            }
        });
        DefinitionRegistry.client().replace(map);
        com.componentdamage.neoforge.part.Suspension.clientEnabled = payload.betaVehicleSuspension();
        com.componentdamage.neoforge.part.Handbrake.clientEnabled = payload.vehicleSlopeSliding();
    }

    public static void handleState(PartStatePayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Entity entity = level.getEntity(payload.entityId());
        if (!(entity instanceof VehicleEntity vehicle)) return;
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null || WANetwork.layoutHash(parts.definition()) != payload.generationHash()) return;

        parts.applySnapshot(payload.health(), payload.burning());
        PartManager.runtime(vehicle).modifiersTime = Long.MIN_VALUE;
        updateHiddenBones(vehicle, parts);

        if (payload.initial()) {
            parts.primeSeenStates();
            return;
        }
        for (int k = 0; k < payload.hitParts().length; k++) {
            float[] p = payload.hitPos();
            ClientEffects.onPartHit(vehicle, parts, payload.hitParts()[k], p[k * 3], p[k * 3 + 1], p[k * 3 + 2]);
        }
        for (int i = 0; i < parts.size(); i++) {
            PartState before = parts.swapSeenState(i);
            PartState now = parts.state(i);
            if (before != now) ClientEffects.onTransition(vehicle, parts, i, before, now);
        }
    }

    private static void updateHiddenBones(VehicleEntity vehicle, VehicleParts parts) {
        boolean ringDestroyed = false, charred = false;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).type() != PartType.TURRET_RING || parts.state(i) != PartState.DESTROYED) continue;
            if (parts.part(i).fallsOff()) ringDestroyed = true;
            else charred = true;
        }
        PartRuntime runtime = PartManager.runtime(vehicle);
        runtime.turretRingDestroyed = ringDestroyed;
        runtime.turretCharred = charred;
        // Repaired: the turret is back in its seat
        if (!runtime.turretOff()) runtime.turretLaunch = Double.NaN;
        if (!parts.definition().hidesBones()) return;
        Set<String> hidden = new HashSet<>();
        List<String> prefixes = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            if (parts.state(i) != PartState.DESTROYED) continue;
            for (String bone : parts.part(i).hideBones()) {
                // "trackMovL*" hides every bone whose name starts with "trackMovL"
                if (bone.endsWith("*")) prefixes.add(bone.substring(0, bone.length() - 1));
                else hidden.add(bone);
            }
        }
        PartRuntime rt = PartManager.runtime(vehicle);
        rt.hiddenBones = hidden.isEmpty() ? Set.of() : hidden;
        rt.hiddenPrefixes = prefixes.toArray(new String[0]);
    }
}
