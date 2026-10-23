package com.componentdamage.neoforge.network;

import com.componentdamage.core.WAConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: progress of the player's own part fitting ({@code held} of {@code total} ticks), sent on every
 * interaction while right-click is held. {@code held >= total} means the part was just fitted.
 */
public record FittingPayload(String kind, String partId, int held, int total) implements CustomPacketPayload {
    public static final Type<FittingPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WAConstants.MOD_ID, "fitting"));

    public static final StreamCodec<FriendlyByteBuf, FittingPayload> CODEC = StreamCodec.of((buf, p) -> {
        buf.writeUtf(p.kind);
        buf.writeUtf(p.partId);
        buf.writeVarInt(p.held);
        buf.writeVarInt(p.total);
    }, buf -> new FittingPayload(buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
