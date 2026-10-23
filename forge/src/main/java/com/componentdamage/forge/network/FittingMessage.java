package com.componentdamage.forge.network;

import com.componentdamage.forge.client.FittingHud;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server → client: progress of the player's own part fitting ({@code held} of {@code total} ticks), sent on every
 * interaction while right-click is held. {@code held >= total} means the part was just fitted.
 */
public record FittingMessage(String kind, String partId, int held, int total) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(kind);
        buf.writeUtf(partId);
        buf.writeVarInt(held);
        buf.writeVarInt(total);
    }

    public static FittingMessage decode(FriendlyByteBuf buf) {
        return new FittingMessage(buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(FittingMessage msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> FittingHud.update(msg.kind, msg.partId, msg.held, msg.total)));
        ctx.get().setPacketHandled(true);
    }
}
