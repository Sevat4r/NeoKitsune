package com.sevatar.neokitsune.item;

import java.util.UUID;

import com.mojang.serialization.Codec;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.gift.GiftMark;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Item data used by the Kitsune Soul Gem and gifts. Registered from the NeoKitsune constructor. */
public final class ModDataComponents {

    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, NeoKitsune.MODID);

    /** The stored Kitsune's full entity data. Present only while one is inside. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CustomData>> STORED_KITSUNE =
            COMPONENTS.registerComponentType("stored_kitsune", b -> b
                    .persistent(CustomData.CODEC)
                    .networkSynchronized(CustomData.STREAM_CODEC));

    /** The one Kitsune this gem belongs to, set on first capture and never cleared. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> BOUND_KITSUNE =
            COMPONENTS.registerComponentType("bound_kitsune", b -> b
                    .persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    /** The bound Kitsune's name as of its last capture, for the tooltip. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BOUND_NAME =
            COMPONENTS.registerComponentType("bound_name", b -> b
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Who may bring back the Kitsune in a Spirit Ofuda (her owner when she died). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> SPIRIT_OWNER =
            COMPONENTS.registerComponentType("spirit_owner", b -> b
                    .persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    /** Equipment given through the gift slot (see GiftMark). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GiftMark>> GIFT =
            COMPONENTS.registerComponentType("gift", b -> b
                    .persistent(GiftMark.CODEC)
                    .networkSynchronized(GiftMark.STREAM_CODEC));

    private ModDataComponents() {
    }
}
