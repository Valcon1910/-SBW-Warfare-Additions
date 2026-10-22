package com.componentdamage.forge.network;

import com.componentdamage.forge.client.ClientPayloadHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Server → client: every loaded part definition (vehicle id → JSON). Sent on login and after {@code /reload}, so
 * clients render effects, HUD and debug boxes from the server's datapacks.
 */
public record DefinitionsMessage(Map<String, String> definitions, boolean betaVehicleSuspension, boolean vehicleSlopeSliding) {
    private static final int MAX_JSON = 1 << 18;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(definitions.size());
        definitions.forEach((id, json) -> {
            buf.writeUtf(id);
            buf.writeUtf(json, MAX_JSON);
        });
        buf.writeBoolean(betaVehicleSuspension);
        buf.writeBoolean(vehicleSlopeSliding);
    }

    public static DefinitionsMessage decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            map.put(buf.readUtf(), buf.readUtf(MAX_JSON));
        }
        return new DefinitionsMessage(map, buf.readBoolean(), buf.readBoolean());
    }

    public static void handle(DefinitionsMessage msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPayloadHandler.handleDefinitions(msg)));
        ctx.get().setPacketHandled(true);
    }
}
