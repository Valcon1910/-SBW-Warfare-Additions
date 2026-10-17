package com.warfareadditions.neoforge.network;

import com.warfareadditions.core.WAConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: full part state of one vehicle plus the impact points of part hits since the last packet.
 * {@code initial} marks the snapshot sent when a player starts tracking (no one-shot effects for it).
 * Sent only when something changed (coalesced to one packet per vehicle per tick) and when a player starts
 * tracking the vehicle.
 */
public record PartStatePayload(int entityId, int generationHash, boolean initial, float[] health, long burning,
                               int[] hitParts, float[] hitPos) implements CustomPacketPayload {
    public static final Type<PartStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WAConstants.MOD_ID, "part_state"));

    public static final StreamCodec<FriendlyByteBuf, PartStatePayload> CODEC =
            StreamCodec.of((buf, p) -> p.write(buf), PartStatePayload::read);

    private void write(FriendlyByteBuf buf) {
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

    private static PartStatePayload read(FriendlyByteBuf buf) {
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
        return new PartStatePayload(id, gen, initial, health, burning, parts, pos);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
