package com.componentdamage.forge.network;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.definition.DefinitionRegistry;
import com.componentdamage.core.definition.VehicleDefinition;
import com.componentdamage.core.part.VehicleParts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.LinkedHashMap;
import java.util.Map;

public final class WANetwork {
    private static final String PROTOCOL = "2";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(WAConstants.MOD_ID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private WANetwork() {
    }

    public static void register() {
        CHANNEL.messageBuilder(PartStateMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PartStateMessage::encode)
                .decoder(PartStateMessage::decode)
                .consumerMainThread(PartStateMessage::handle)
                .add();
        CHANNEL.messageBuilder(DefinitionsMessage.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DefinitionsMessage::encode)
                .decoder(DefinitionsMessage::decode)
                .consumerMainThread(DefinitionsMessage::handle)
                .add();
        CHANNEL.messageBuilder(FittingMessage.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FittingMessage::encode)
                .decoder(FittingMessage::decode)
                .consumerMainThread(FittingMessage::handle)
                .add();
    }

    public static int layoutHash(VehicleDefinition definition) {
        return definition.sourceJson().hashCode();
    }

    public static PartStateMessage stateMessage(VehicleEntity vehicle, VehicleParts parts, boolean initial) {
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
        return new PartStateMessage(vehicle.getId(), layoutHash(parts.definition()), initial, health, parts.burningMask(), hitParts, hitPos);
    }

    /** Sends the state to every player tracking the vehicle, or only to {@code target}. */
    public static void sendState(VehicleEntity vehicle, VehicleParts parts, ServerPlayer target) {
        if (target != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), stateMessage(vehicle, parts, true));
        } else {
            CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> vehicle), stateMessage(vehicle, parts, false));
        }
    }

    public static void sendDefinitions(ServerPlayer player) {
        Map<String, String> map = new LinkedHashMap<>();
        DefinitionRegistry.server().all().forEach((id, def) -> map.put(id, def.sourceJson()));
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new DefinitionsMessage(map,
                player.server.getGameRules().getBoolean(com.componentdamage.forge.registry.WARegistry.SUSPENSION_BETA),
                player.server.getGameRules().getBoolean(com.componentdamage.forge.registry.WARegistry.SLOPE_SLIDING)));
    }

    public static void sendFitting(ServerPlayer player, String kind, String partId, int held, int total) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new FittingMessage(kind, partId, held, total));
    }
}
