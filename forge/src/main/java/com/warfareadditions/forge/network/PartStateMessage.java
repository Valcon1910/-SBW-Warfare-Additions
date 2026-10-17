package com.warfareadditions.forge.network;

import com.warfareadditions.forge.client.ClientPayloadHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server → client: full part state of one vehicle plus the impact points of part hits since the last packet.
 * {@code initial} marks the snapshot sent when a player starts tracking (no one-shot effects for it).
 * Sent only when something changed (coalesced to one packet per vehicle per tick) and when a player starts
 * tracking the vehicle.
 */
public record PartStateMessage(int entityId, int generationHash, boolean initial, float[] health, long burning,
                               int[] hitParts, float[] hitPos) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeInt(generationHash);
        buf.writeBoolean(initial);
        buf.writeByte(health.length);
        for (float h : health) buf.writeFloat(h);
        buf.writeVarLong(burning);
        buf.writeByte(hitParts.length);
        for (int i = 0; i < hitParts.length; i++) {
            buf.writeByte(hitParts[i]);
            buf.writeFloat(hitPos[i * 3]);
            buf.writeFloat(hitPos[i * 3 + 1]);
            buf.writeFloat(hitPos[i * 3 + 2]);
        }
    }

    public static PartStateMessage decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int gen = buf.readInt();
        boolean initial = buf.readBoolean();
        int n = buf.readUnsignedByte();
        float[] health = new float[n];
        for (int i = 0; i < n; i++) health[i] = buf.readFloat();
        long burning = buf.readVarLong();
        int hits = buf.readUnsignedByte();
        int[] parts = new int[hits];
        float[] pos = new float[hits * 3];
        for (int i = 0; i < hits; i++) {
            parts[i] = buf.readUnsignedByte();
            pos[i * 3] = buf.readFloat();
            pos[i * 3 + 1] = buf.readFloat();
            pos[i * 3 + 2] = buf.readFloat();
        }
        return new PartStateMessage(id, gen, initial, health, burning, parts, pos);
    }

    public static void handle(PartStateMessage msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPayloadHandler.handleState(msg)));
        ctx.get().setPacketHandled(true);
    }
}
