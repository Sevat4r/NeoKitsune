package com.sevatar.neokitsune.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.gift.GiftTastes;
import com.sevatar.neokitsune.mood.MoodBand;

import net.neoforged.fml.loading.FMLPaths;

public final class PackManager {

    public static final String DEFAULT_ID = "default";

    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final long MAX_FILE_BYTES = 64 * 1024;
    private static final String[] DEFAULT_FILES = { "info.json", "prompt.txt", "skin.png", "gifts.json" };
    private static final String DEFAULT_SKIN = "skin.png";
    // Skin file names stay inside the pack folder: no slashes, only a plain .png name
    private static final Pattern SKIN_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}\\.png");
    private static final String FALLBACK_PROMPT =
            "You are {name}, a friendly companion in Minecraft. Reply in one or two short sentences.";

    // Swapped as a whole on reload, so readers never see a half-built map
    private static volatile Map<String, KitsunePack> packs = Map.of();
    // Bumped on every reload so entities know their cached pack may be stale
    private static final AtomicInteger generation = new AtomicInteger();

    private PackManager() {
    }

    public static Path packsDir() {
        return FMLPaths.CONFIGDIR.get().resolve(NeoKitsune.MODID).resolve("packs");
    }

    public static int generation() {
        return generation.get();
    }

    /** Re-scans the packs folder. Safe to call again later (e.g. from a reload command). */
    public static synchronized void reload() {
        Path dir = packsDir();
        try {
            Files.createDirectories(dir);
            extractDefault(dir);
        } catch (IOException e) {
            NeoKitsune.LOGGER.error("Could not prepare packs folder {}", dir, e);
        }

        Map<String, KitsunePack> loaded = new HashMap<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, p -> Files.isDirectory(p))) {
            for (Path folder : stream) {
                String id = folder.getFileName().toString();
                if (!ID_PATTERN.matcher(id).matches()) {
                    NeoKitsune.LOGGER.warn("Skipping pack folder '{}': id must be lowercase letters, digits, _ or - (max 32)", id);
                    continue;
                }
                try {
                    loaded.put(id, loadPack(id, folder));
                } catch (Exception e) {
                    NeoKitsune.LOGGER.warn("Skipping broken pack '{}': {}", id, e.toString());
                }
            }
        } catch (IOException e) {
            NeoKitsune.LOGGER.error("Could not scan packs folder {}", dir, e);
        }

        // The default pack must always exist, even if its files were deleted or broken
        loaded.computeIfAbsent(DEFAULT_ID, id ->
                new KitsunePack(id, "Kitsune", FALLBACK_PROMPT, KitsunePack.Arms.WIDE, 1.0F, DEFAULT_SKIN, Map.of(),
                        bundledGifts()));

        packs = Map.copyOf(loaded);
        generation.incrementAndGet();
        NeoKitsune.LOGGER.info("Loaded {} kitsune pack(s): {}", packs.size(), packs.keySet());
    }

    /** Ids of the currently loaded packs, sorted. */
    public static Set<String> ids() {
        return new TreeSet<>(packs.keySet());
    }

    public static KitsunePack defaultPack() {
        return packs.getOrDefault(DEFAULT_ID,
                new KitsunePack(DEFAULT_ID, "Kitsune", FALLBACK_PROMPT, KitsunePack.Arms.WIDE, 1.0F, DEFAULT_SKIN,
                        Map.of(), bundledGifts()));
    }

    /** Pack by id, or the default pack if unknown. */
    public static KitsunePack get(@Nullable String id) {
        if (id == null) {
            return defaultPack();
        }
        KitsunePack pack = packs.get(id);
        return pack != null ? pack : defaultPack();
    }

    /** Pack matching an entity's custom name (e.g. "Aoi" -> pack "aoi"), or the default pack. */
    public static KitsunePack resolveByName(@Nullable String customName) {
        return get(toId(customName));
    }

    /** Turns a display name into a safe pack id, or null if it can't be one. */
    @Nullable
    public static String toId(@Nullable String name) {
        if (name == null) {
            return null;
        }
        String id = name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "_");
        return ID_PATTERN.matcher(id).matches() ? id : null;
    }

    // ---------------------------------------------------------------- loading

    private static KitsunePack loadPack(String id, Path folder) throws IOException {
        JsonObject json = new JsonObject();
        Path infoFile = folder.resolve("info.json");
        if (Files.isRegularFile(infoFile)) {
            json = JsonParser.parseString(readLimited(infoFile)).getAsJsonObject();
        }

        String name = getString(json, "name", id);

        // prompt.txt wins over a "prompt" string inside info.json
        String prompt = null;
        Path promptFile = folder.resolve("prompt.txt");
        if (Files.isRegularFile(promptFile)) {
            prompt = readLimited(promptFile).trim();
        }
        if (prompt == null || prompt.isEmpty()) {
            prompt = getString(json, "prompt", FALLBACK_PROMPT);
        }

        KitsunePack.Arms arms = "slim".equalsIgnoreCase(getString(json, "arms", "wide"))
                ? KitsunePack.Arms.SLIM
                : KitsunePack.Arms.WIDE;

        float rawScale = getFloat(json, "scale", 1.0F);
        float scale = KitsunePack.clampScale(rawScale);
        if (scale != rawScale) {
            NeoKitsune.LOGGER.warn("Pack '{}' scale {} is outside {}..{}, using {}", id, rawScale,
                    KitsunePack.MIN_SCALE, KitsunePack.MAX_SCALE, scale);
        }

        String skin = getString(json, "skin", DEFAULT_SKIN);
        if (!SKIN_PATTERN.matcher(skin).matches()) {
            NeoKitsune.LOGGER.warn("Pack '{}' has an invalid skin file name '{}', using {}", id, skin, DEFAULT_SKIN);
            skin = DEFAULT_SKIN;
        }

        // Optional per-band mood wording: "mood": { "cold": "...", "warm": "..." }
        Map<String, String> moodTexts = new HashMap<>();
        if (json.has("mood") && json.get("mood").isJsonObject()) {
            JsonObject mood = json.getAsJsonObject("mood");
            for (MoodBand band : MoodBand.values()) {
                String text = getString(mood, band.key, "");
                if (!text.isEmpty()) {
                    moodTexts.put(band.key, text);
                }
            }
        }

        // Optional gift tastes: gifts.json in the pack folder, else the bundled default
        GiftTastes gifts;
        Path giftsFile = folder.resolve("gifts.json");
        if (Files.isRegularFile(giftsFile)) {
            try {
                gifts = GiftTastes.parse(JsonParser.parseString(readLimited(giftsFile)).getAsJsonObject(), id);
            } catch (Exception e) {
                // A typo in gifts.json shouldn't take the whole character down
                NeoKitsune.LOGGER.warn("Pack '{}' has a broken gifts.json ({}), using the default tastes", id, e.toString());
                gifts = bundledGifts();
            }
        } else {
            gifts = bundledGifts();
        }

        return new KitsunePack(id, name, prompt, arms, scale, skin, Map.copyOf(moodTexts), gifts);
    }

    @Nullable
    private static volatile GiftTastes bundledGifts;

    /** The gifts.json inside the mod jar. Used by packs that don't have their own. */
    private static GiftTastes bundledGifts() {
        GiftTastes cached = bundledGifts;
        if (cached != null) {
            return cached;
        }
        String resource = "/assets/" + NeoKitsune.MODID + "/default_pack/gifts.json";
        GiftTastes parsed = GiftTastes.EMPTY;
        try (InputStream in = PackManager.class.getResourceAsStream(resource)) {
            if (in != null) {
                String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                parsed = GiftTastes.parse(JsonParser.parseString(text).getAsJsonObject(), "<bundled>");
            } else {
                NeoKitsune.LOGGER.warn("Bundled default pack file missing from jar: {}", resource);
            }
        } catch (Exception e) {
            NeoKitsune.LOGGER.warn("Could not read bundled gifts.json: {}", e.toString());
        }
        bundledGifts = parsed;
        return parsed;
    }

    private static String readLimited(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE_BYTES) {
            throw new IOException(file.getFileName() + " is larger than " + MAX_FILE_BYTES + " bytes");
        }
        return Files.readString(file);
    }

    private static String getString(JsonObject json, String key, String fallback) {
        if (json.has(key) && json.get(key).isJsonPrimitive()) {
            String value = json.get(key).getAsString().trim();
            return value.isEmpty() ? fallback : value;
        }
        return fallback;
    }

    private static float getFloat(JsonObject json, String key, float fallback) {
        if (json.has(key) && json.get(key).isJsonPrimitive()) {
            try {
                return json.get(key).getAsFloat();
            } catch (NumberFormatException ignored) {
                // fall through to the default
            }
        }
        return fallback;
    }

    // ------------------------------------------------------- default extraction

    /** Copies the bundled default pack into the config folder. Never overwrites existing files. */
    private static void extractDefault(Path packsDir) throws IOException {
        Path target = packsDir.resolve(DEFAULT_ID);
        Files.createDirectories(target);
        for (String file : DEFAULT_FILES) {
            Path out = target.resolve(file);
            if (Files.exists(out)) {
                continue;
            }
            String resource = "/assets/" + NeoKitsune.MODID + "/default_pack/" + file;
            try (InputStream in = PackManager.class.getResourceAsStream(resource)) {
                if (in == null) {
                    NeoKitsune.LOGGER.warn("Bundled default pack file missing from jar: {}", resource);
                    continue;
                }
                Files.copy(in, out);
            }
        }
    }
}
