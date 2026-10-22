package com.componentdamage.neoforge.network;

import com.componentdamage.core.WAConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server → client: every loaded part definition (vehicle id → JSON). Sent on login and after {@code /reload}, so
 * clients render effects, HUD and debug boxes from the server's datapacks.
 */
public record DefinitionsPayload(Map<String, String> definitions, boolean betaVehicleSuspension, boolean vehicleSlopeSliding) implements CustomPacketPayload {
    private static final int MAX_JSON = 1 << 18;

    public static final Type<DefinitionsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WAConstants.MOD_ID, "definitions"));

    public static final StreamCodec<FriendlyByteBuf, DefinitionsPayload> CODEC =
            StreamCodec.of((buf, p) -> p.write(buf), DefinitionsPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(definitions.size());
        definitions.forEach((id, json) -> {
            buf.writeUtf(id);
            buf.writeUtf(json, MAX_JSON);
        });
        buf.writeBoolean(betaVehicleSuspension);
        buf.writeBoolean(vehicleSlopeSliding);
    }

    private static DefinitionsPayload read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            map.put(buf.readUtf(), buf.readUtf(MAX_JSON));
        }
        return new DefinitionsPayload(map, buf.readBoolean(), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
