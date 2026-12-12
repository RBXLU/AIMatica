package dev.aimatica.net;

import dev.aimatica.AIMatica;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record UndoPayload() implements CustomPacketPayload {
    public static final Type<UndoPayload> TYPE = new Type<>(AIMatica.id("undo"));
    public static final StreamCodec<FriendlyByteBuf, UndoPayload> CODEC = StreamCodec.unit(new UndoPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
