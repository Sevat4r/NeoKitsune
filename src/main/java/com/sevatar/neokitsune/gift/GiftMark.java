package com.sevatar.neokitsune.gift;

import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Put on equipment given through the gift slot. The id follows the item between slots,
 * so moving or repairing it is never mistaken for taking it back.
 * revoked = it was taken back once; giving it again earns no mood.
 */
public record GiftMark(UUID id, UUID giver, boolean revoked) {

    public static final Codec<GiftMark> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(GiftMark::id),
            UUIDUtil.CODEC.fieldOf("giver").forGetter(GiftMark::giver),
            Codec.BOOL.optionalFieldOf("revoked", false).forGetter(GiftMark::revoked)
    ).apply(i, GiftMark::new));

    public static final StreamCodec<ByteBuf, GiftMark> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, GiftMark::id,
            UUIDUtil.STREAM_CODEC, GiftMark::giver,
            ByteBufCodecs.BOOL, GiftMark::revoked,
            GiftMark::new);

    public GiftMark revoke() {
        return new GiftMark(this.id, this.giver, true);
    }
}
