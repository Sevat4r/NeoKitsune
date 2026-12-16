package com.sevatar.neokitsune.network;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.pack.PackSync;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: what a client needs to draw one pack. Prompts, mood texts and gift tastes
 * stay on the server. skin is the raw PNG, or empty if the pack has none (the client falls back).
 */
public record SyncPackPayload(int generation, String id, String name, boolean slim, float scale, byte[] skin)
        implements CustomPacketPayload {

    public static final Type<SyncPackPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(NeoKitsune.MODID, "sync_pack"));

    public static final StreamCodec<ByteBuf, SyncPackPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncPackPayload::generation,
            ByteBufCodecs.stringUtf8(32), SyncPackPayload::id,
            ByteBufCodecs.stringUtf8(256), SyncPackPayload::name,
            ByteBufCodecs.BOOL, SyncPackPayload::slim,
            ByteBufCodecs.FLOAT, SyncPackPayload::scale,
            ByteBufCodecs.byteArray(PackSync.MAX_SKIN_BYTES), SyncPackPayload::skin,
            SyncPackPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
