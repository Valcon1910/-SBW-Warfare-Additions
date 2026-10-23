package com.componentdamage.neoforge.network;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.definition.DefinitionRegistry;
import com.componentdamage.core.definition.VehicleDefinition;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.client.ClientPayloadHandler;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.LinkedHashMap;
import java.util.Map;

public final class WANetwork {
    private static final String PROTOCOL = "2";

    private WANetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);
        // Handlers run on the main thread; the client handler class is only loaded on the physical client
        registrar.playToClient(PartStatePayload.TYPE, PartStatePayload.CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleState(payload));
        registrar.playToClient(DefinitionsPayload.TYPE, DefinitionsPayload.CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleDefinitions(payload));
        registrar.playToClient(FittingPayload.TYPE, FittingPayload.CODEC,
                (payload, ctx) -> com.componentdamage.neoforge.client.FittingHud.update(payload.kind(), payload.partId(), payload.held(), payload.total()));
    }

    public static int layoutHash(VehicleDefinition definition) {
        return definition.sourceJson().hashCode();
    }

    public static PartStatePayload statePayload(VehicleEntity vehicle, VehicleParts parts, boolean initial) {
        int n = parts.size();
        float[] health = new float[n];
        for (int i = 0; i < n; i++) health[i] = parts.health(i);
        int hits = initial ? 0 : parts.pendingHits();
        int[] hitParts = new int[hits];
        float[] hitPos = new float[hits * 3];
        for (int k = 0; k < hits; k++) {
            hitParts[k] = parts.pendingHitPart(k);
            for (int a = 0; a < 3; a++) hitPos[k * 3 + a] = parts.pendingHitPos(k, a);
        }
        return new PartStatePayload(vehicle.getId(), layoutHash(parts.definition()), initial, health, parts.burningMask(), hitParts, hitPos);
    }

    /** Sends the state to every player tracking the vehicle, or only to {@code target}. */
    public static void sendState(VehicleEntity vehicle, VehicleParts parts, ServerPlayer target) {
        if (target != null) {
            PacketDistributor.sendToPlayer(target, statePayload(vehicle, parts, true));
        } else {
            PacketDistributor.sendToPlayersTrackingEntity(vehicle, statePayload(vehicle, parts, false));
        }
    }

    public static DefinitionsPayload definitionsPayload(net.minecraft.world.level.GameRules rules) {
        Map<String, String> map = new LinkedHashMap<>();
        DefinitionRegistry.server().all().forEach((id, def) -> map.put(id, def.sourceJson()));
        return new DefinitionsPayload(map, rules.getBoolean(com.componentdamage.neoforge.registry.WARegistry.SUSPENSION_BETA),
                rules.getBoolean(com.componentdamage.neoforge.registry.WARegistry.SLOPE_SLIDING));
    }

    public static void sendFitting(ServerPlayer player, String kind, String partId, int held, int total) {
        PacketDistributor.sendToPlayer(player, new FittingPayload(kind, partId, held, total));
    }
}
