package com.sevatar.neokitsune.client;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.network.SyncPackPayload;
import com.sevatar.neokitsune.network.SyncPacksBeginPayload;
import com.sevatar.neokitsune.pack.RemotePacks;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client half of the pack sync. Only loaded on the client: ModNetwork reaches it through
 * a method reference that the server never calls.
 */
public final class ClientPackSync {

    private ClientPackSync() {
    }

    /** Singleplayer / LAN host: the integrated server already uses this machine's files. */
    private static boolean isIntegrated() {
        return Minecraft.getInstance().hasSingleplayerServer();
    }

    public static void handleBegin(SyncPacksBeginPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!isIntegrated()) {
                RemotePacks.begin(payload.generation(), payload.count());
            }
        });
    }

    public static void handlePack(SyncPackPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!isIntegrated()) {
                RemotePacks.accept(payload.generation(), payload.id(), payload.name(), payload.slim(),
                        payload.scale(), payload.skin());
            }
        });
    }

    @EventBusSubscriber(modid = NeoKitsune.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            RemotePacks.clear();
        }
    }
}
