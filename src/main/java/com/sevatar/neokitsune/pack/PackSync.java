package com.sevatar.neokitsune.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.network.SyncPackPayload;
import com.sevatar.neokitsune.network.SyncPacksBeginPayload;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Sends the server's packs (name, arms, scale, skin) to clients, one way, so players on a
 * dedicated server see the server's characters without copying any pack folders.
 * Integrated-server clients ignore it (they already share the same files).
 */
@EventBusSubscriber(modid = NeoKitsune.MODID)
public final class PackSync {

    /** Same limit the client uses for skin files. */
    public static final int MAX_SKIN_BYTES = 256 * 1024;

    // Skin bytes are read once per pack reload, not once per player
    private static int cachedGeneration = -1;
    private static List<SyncPackPayload> cached = List.of();

    private PackSync() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendTo(player);
        }
    }

    /** After /neokitsune reload: everyone gets the new set. Returns how many players were sent it. */
    public static int sendToAll(MinecraftServer server) {
        int sent = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (sendTo(player)) {
                sent++;
            }
        }
        return sent;
    }

    /** False if the player's client can't receive it (e.g. a vanilla client on a lenient server). */
    public static boolean sendTo(ServerPlayer player) {
        if (!player.connection.hasChannel(SyncPacksBeginPayload.TYPE)) {
            return false;
        }
        List<SyncPackPayload> payloads = payloads();
        PacketDistributor.sendToPlayer(player, new SyncPacksBeginPayload(PackManager.generation(), payloads.size()));
        for (SyncPackPayload payload : payloads) {
            PacketDistributor.sendToPlayer(player, payload);
        }
        return true;
    }

    private static synchronized List<SyncPackPayload> payloads() {
        int generation = PackManager.generation();
        if (generation == cachedGeneration) {
            return cached;
        }
        List<SyncPackPayload> list = new ArrayList<>();
        Map<String, KitsunePack> packs = new HashMap<>();
        for (String id : PackManager.ids()) {
            packs.put(id, PackManager.get(id));
        }
        for (KitsunePack pack : packs.values()) {
            list.add(new SyncPackPayload(generation, pack.id(), pack.name(),
                    pack.arms() == KitsunePack.Arms.SLIM, pack.scale(), readSkin(pack)));
        }
        cached = List.copyOf(list);
        cachedGeneration = generation;
        return cached;
    }

    /** The pack's skin bytes, only from inside its own folder and within the size limit. */
    private static byte[] readSkin(KitsunePack pack) {
        Path folder = PackManager.packsDir().resolve(pack.id()).normalize();
        Path file = folder.resolve(pack.skin()).normalize();
        try {
            if (file.startsWith(folder) && Files.isRegularFile(file)) {
                if (Files.size(file) > MAX_SKIN_BYTES) {
                    NeoKitsune.LOGGER.warn("Pack '{}' skin is larger than {} bytes, not sent to clients",
                            pack.id(), MAX_SKIN_BYTES);
                    return new byte[0];
                }
                return Files.readAllBytes(file);
            }
            if (PackManager.DEFAULT_ID.equals(pack.id())) {
                // Default pack without its file: use the one bundled in the jar
                try (InputStream in = PackSync.class.getResourceAsStream(
                        "/assets/" + NeoKitsune.MODID + "/default_pack/skin.png")) {
                    if (in != null) {
                        return in.readNBytes(MAX_SKIN_BYTES);
                    }
                }
            }
        } catch (IOException e) {
            NeoKitsune.LOGGER.warn("Could not read skin for pack '{}': {}", pack.id(), e.toString());
        }
        return new byte[0];
    }
}
