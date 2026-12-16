package com.sevatar.neokitsune.pack;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.gift.GiftTastes;

/**
 * Client side copy of the server's packs, used while connected to a remote (dedicated) server.
 * Only holds what's needed to draw: name, arms, scale and skin bytes.
 *
 * Inactive in singleplayer and when hosting LAN, where the integrated server's PackManager
 * already reads the same local files. Plain Java on purpose, so it's safe to reference from
 * common code; only the render and network threads of the client write to it.
 */
public final class RemotePacks {

    private static volatile boolean active;
    private static volatile Map<String, KitsunePack> packs = Map.of();
    private static volatile Map<String, byte[]> skins = Map.of();
    private static final AtomicInteger generation = new AtomicInteger();

    // Filled while a sync is arriving, swapped in when complete
    private static int pendingServerGeneration = -1;
    private static int pendingCount;
    private static final Map<String, KitsunePack> pendingPacks = new HashMap<>();
    private static final Map<String, byte[]> pendingSkins = new HashMap<>();

    private RemotePacks() {
    }

    public static boolean isActive() {
        return active;
    }

    /** Bumped whenever the remote set changes, so caches know to refresh. */
    public static int generation() {
        return generation.get();
    }

    public static synchronized void begin(int serverGeneration, int count) {
        pendingServerGeneration = serverGeneration;
        pendingCount = count;
        pendingPacks.clear();
        pendingSkins.clear();
        if (count == 0) {
            commit();
        }
    }

    public static synchronized void accept(int serverGeneration, String id, String name, boolean slim,
                                           float scale, byte[] skin) {
        if (serverGeneration != pendingServerGeneration) {
            return; // left over from an older sync
        }
        pendingPacks.put(id, new KitsunePack(id, name, "", slim ? KitsunePack.Arms.SLIM : KitsunePack.Arms.WIDE,
                Math.max(0.5F, Math.min(2.0F, scale)), "skin.png", Map.of(), GiftTastes.EMPTY));
        if (skin.length > 0) {
            pendingSkins.put(id, skin);
        }
        if (pendingPacks.size() >= pendingCount) {
            commit();
        }
    }

    private static void commit() {
        packs = Map.copyOf(pendingPacks);
        skins = Map.copyOf(pendingSkins);
        pendingPacks.clear();
        pendingSkins.clear();
        pendingServerGeneration = -1;
        active = true;
        generation.incrementAndGet();
    }

    /** Back to local packs (disconnect). */
    public static synchronized void clear() {
        active = false;
        packs = Map.of();
        skins = Map.of();
        pendingPacks.clear();
        pendingSkins.clear();
        pendingServerGeneration = -1;
        generation.incrementAndGet();
    }

    /** Same lookup rules as PackManager.resolveByName, against the server's packs. */
    public static KitsunePack resolveByName(@Nullable String customName) {
        String id = PackManager.toId(customName);
        KitsunePack pack = id != null ? packs.get(id) : null;
        if (pack == null) {
            pack = packs.get(PackManager.DEFAULT_ID);
        }
        return pack != null ? pack : PackManager.defaultPack();
    }

    @Nullable
    public static KitsunePack get(String id) {
        return packs.get(id);
    }

    /** The raw PNG the server sent for this pack, or null. */
    @Nullable
    public static byte[] skin(String id) {
        return skins.get(id);
    }
}
