package com.sevatar.neokitsune.entity.client;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.NativeImage;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.pack.KitsunePack;
import com.sevatar.neokitsune.pack.PackManager;
import com.sevatar.neokitsune.pack.RemotePacks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Loads each pack's skin from config/neokitsune/packs/<id>/ on the local machine, or, when
 * connected to a remote server, from the bytes the server sent (RemotePacks), and registers it
 * as a dynamic texture. Client only, render thread only.
 *
 * Falls back to the default pack's skin, then to the vanilla Steve skin.
 */
public final class SkinManager {

    private static final ResourceLocation STEVE =
            ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final long MAX_BYTES = 256 * 1024;

    // owned = we registered this texture ourselves and must release it when replacing it
    private record Entry(ResourceLocation location, int generation, boolean owned) {
    }

    private static final Map<String, Entry> CACHE = new HashMap<>();

    private SkinManager() {
    }

    public static ResourceLocation getTexture(KitsunePack pack) {
        int generation = PackManager.generation() * 31 + RemotePacks.generation();
        Entry entry = CACHE.get(pack.id());
        if (entry != null && entry.generation() == generation) {
            return entry.location();
        }
        // Packs were reloaded (or first use): drop the old texture and load again
        if (entry != null && entry.owned()) {
            Minecraft.getInstance().getTextureManager().release(entry.location());
        }
        Entry fresh = load(pack, generation);
        CACHE.put(pack.id(), fresh);
        return fresh.location();
    }

    private static Entry load(KitsunePack pack, int generation) {
        if (RemotePacks.isActive()) {
            byte[] bytes = RemotePacks.skin(pack.id());
            if (bytes == null) {
                return fallback(pack, generation);
            }
            return decode(pack, generation, new ByteArrayInputStream(bytes));
        }
        Path file = resolveSkinFile(pack);
        if (file == null) {
            return fallback(pack, generation);
        }
        try {
            if (Files.size(file) > MAX_BYTES) {
                throw new IOException("file is larger than " + MAX_BYTES + " bytes");
            }
            return decode(pack, generation, Files.newInputStream(file));
        } catch (IOException e) {
            NeoKitsune.LOGGER.warn("Could not load skin for pack '{}': {}", pack.id(), e.toString());
            return fallback(pack, generation);
        }
    }

    private static Entry decode(KitsunePack pack, int generation, InputStream source) {
        try {
            try (InputStream in = source) {
                NativeImage image = NativeImage.read(in);
                if (image.getWidth() != 64 || image.getHeight() != 64) {
                    String size = image.getWidth() + "x" + image.getHeight();
                    image.close();
                    throw new IOException("skin must be 64x64 but is " + size);
                }
                // The generation in the path makes every reload a fresh texture
                ResourceLocation location = ResourceLocation.fromNamespaceAndPath(
                        NeoKitsune.MODID, "skins/" + pack.id() + "/" + generation);
                Minecraft.getInstance().getTextureManager().register(location, new DynamicTexture(image));
                return new Entry(location, generation, true);
            }
        } catch (IOException | RuntimeException e) {
            NeoKitsune.LOGGER.warn("Could not load skin for pack '{}': {}", pack.id(), e.toString());
            return fallback(pack, generation);
        }
    }

    private static Entry fallback(KitsunePack pack, int generation) {
        if (!PackManager.DEFAULT_ID.equals(pack.id())) {
            KitsunePack fallback = RemotePacks.isActive() ? RemotePacks.get(PackManager.DEFAULT_ID) : null;
            return new Entry(getTexture(fallback != null ? fallback : PackManager.defaultPack()), generation, false);
        }
        return new Entry(STEVE, generation, false);
    }

    /** The pack's skin file, only if it exists and really is inside the pack's own folder. */
    @Nullable
    private static Path resolveSkinFile(KitsunePack pack) {
        Path folder = PackManager.packsDir().resolve(pack.id()).normalize();
        Path file = folder.resolve(pack.skin()).normalize();
        if (!file.startsWith(folder) || !Files.isRegularFile(file)) {
            return null;
        }
        return file;
    }
}
