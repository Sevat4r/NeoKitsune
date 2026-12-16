package com.sevatar.neokitsune.gift;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sevatar.neokitsune.NeoKitsune;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * A character's gift preferences, read from a pack's gifts.json:
 *
 * <pre>
 * { "loved": ["minecraft:poppy", "#minecraft:small_flowers"], "hated": ["minecraft:wither_rose"] }
 * </pre>
 *
 * An exact item id always beats a tag, so a single flower can be hated while the rest are loved.
 * Among tags, the first matching tier in the order loved, liked, neutral, disliked, hated wins.
 * Items in no tier are not accepted as gifts at all.
 */
public record GiftTastes(Map<ResourceLocation, GiftTier> items, List<TagEntry> tags) {

    public record TagEntry(TagKey<Item> tag, GiftTier tier) {
    }

    public static final GiftTastes EMPTY = new GiftTastes(Map.of(), List.of());

    /** The tier this item falls into, or null if she doesn't want it. */
    @Nullable
    public GiftTier tierOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        GiftTier exact = this.items.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if (exact != null) {
            return exact;
        }
        for (TagEntry entry : this.tags) {
            if (stack.is(entry.tag())) {
                return entry.tier();
            }
        }
        return null;
    }

    /** Parses gifts.json. Bad entries are logged and skipped, never fatal. */
    public static GiftTastes parse(JsonObject json, String packId) {
        Map<ResourceLocation, GiftTier> items = new HashMap<>();
        List<TagEntry> tags = new ArrayList<>();
        for (GiftTier tier : GiftTier.values()) {
            if (!json.has(tier.key)) {
                continue;
            }
            if (!json.get(tier.key).isJsonArray()) {
                NeoKitsune.LOGGER.warn("Pack '{}' gifts.json: '{}' should be a list", packId, tier.key);
                continue;
            }
            for (JsonElement element : json.getAsJsonArray(tier.key)) {
                String raw = element.isJsonPrimitive() ? element.getAsString().trim() : "";
                boolean isTag = raw.startsWith("#");
                ResourceLocation id = ResourceLocation.tryParse(isTag ? raw.substring(1) : raw);
                if (raw.isEmpty() || id == null) {
                    NeoKitsune.LOGGER.warn("Pack '{}' gifts.json: invalid entry '{}' in '{}'", packId, raw, tier.key);
                } else if (isTag) {
                    tags.add(new TagEntry(TagKey.create(Registries.ITEM, id), tier));
                } else if (items.putIfAbsent(id, tier) != null) {
                    NeoKitsune.LOGGER.warn("Pack '{}' gifts.json: '{}' is listed twice, keeping the first", packId, id);
                }
            }
        }
        return new GiftTastes(Map.copyOf(items), List.copyOf(tags));
    }
}
