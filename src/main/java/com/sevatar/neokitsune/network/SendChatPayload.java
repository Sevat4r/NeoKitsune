package com.sevatar.neokitsune.network;

import com.sevatar.neokitsune.NeoKitsune;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: what the player typed into the chat pop-up. */
public record SendChatPayload(String text) implements CustomPacketPayload {

    public static final int MAX_LENGTH = 500;

    public static final Type<SendChatPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(NeoKitsune.MODID, "send_chat"));

    public static final StreamCodec<ByteBuf, SendChatPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_LENGTH), SendChatPayload::text,
            SendChatPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
