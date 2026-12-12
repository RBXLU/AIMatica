package dev.aimatica.net;

import dev.aimatica.AIMatica;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PlacePayload(long[] positions, int[] states) implements CustomPacketPayload {
    public static final int MAX_BLOCKS = 1 << 18;
    public static final int MAX_BYTES = MAX_BLOCKS * 14;
    public static final Type<PlacePayload> TYPE = new Type<>(AIMatica.id("place"));
    public static final StreamCodec<FriendlyByteBuf, PlacePayload> CODEC = StreamCodec.of(PlacePayload::write, PlacePayload::read);

    private static void write(FriendlyByteBuf buf, PlacePayload payload) {
        buf.writeVarInt(payload.states.length);
        for (int i = 0; i < payload.states.length; i++) {
            buf.writeLong(payload.positions[i]);
            buf.writeVarInt(payload.states[i]);
        }
    }

    private static PlacePayload read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_BLOCKS) throw new DecoderException("Too many blocks: " + count);
        long[] positions = new long[count];
        int[] states = new int[count];
        for (int i = 0; i < count; i++) {
            positions[i] = buf.readLong();
            states[i] = buf.readVarInt();
        }
        return new PlacePayload(positions, states);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
