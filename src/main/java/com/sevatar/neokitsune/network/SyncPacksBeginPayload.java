package com.sevatar.neokitsune.network;

import com.sevatar.neokitsune.NeoKitsune;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: a new set of packs follows (count SyncPackPayloads). The client drops what it
 * had and switches to the server's packs. generation identifies this set, so late packets from an
 * older set are ignored.
 */
public record SyncPacksBeginPayload(int generation, int count) implements CustomPacketPayload {

    public static final Type<SyncPacksBeginPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(NeoKitsune.MODID, "sync_packs_begin"));

    public static final StreamCodec<ByteBuf, SyncPacksBeginPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncPacksBeginPayload::generation,
            ByteBufCodecs.VAR_INT, SyncPacksBeginPayload::count,
            SyncPacksBeginPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
