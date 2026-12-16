package com.sevatar.neokitsune.entity;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.custom.Kitsune;
import com.sevatar.neokitsune.item.DebugMoodItem;
import com.sevatar.neokitsune.item.KitsuneSoulItem;
import com.sevatar.neokitsune.item.SpiritOfudaItem;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registered from the NeoKitsune constructor. */
public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, NeoKitsune.MODID);

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(NeoKitsune.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<Kitsune>> KITSUNE =
            ENTITY_TYPES.register("kitsune", () -> EntityType.Builder
                    .of(Kitsune::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.8F)
                    .build("kitsune"));

    public static final DeferredItem<Item> KITSUNE_SPAWN_EGG =
            ITEMS.register("kitsune_spawn_egg", () ->
                    new DeferredSpawnEggItem(KITSUNE, 0xE08A2E, 0xFFFFFF, new Item.Properties()));

    public static final DeferredItem<KitsuneSoulItem> KITSUNE_SOUL =
            ITEMS.register("kitsune_soul", () -> new KitsuneSoulItem(new Item.Properties().stacksTo(1)));

    // Dropped by an owned Kitsune on death; not craftable
    public static final DeferredItem<SpiritOfudaItem> SPIRIT_OFUDA =
            ITEMS.register("spirit_ofuda", () -> new SpiritOfudaItem(new Item.Properties()
                    .stacksTo(1).fireResistant().rarity(net.minecraft.world.item.Rarity.RARE)));

    // Debug tools for testing mood (creative tab only, not craftable)
    public static final DeferredItem<DebugMoodItem> DEBUG_MOOD_RAISE = debugMood("debug_mood_raise", DebugMoodItem.Mode.RAISE);
    public static final DeferredItem<DebugMoodItem> DEBUG_MOOD_LOWER = debugMood("debug_mood_lower", DebugMoodItem.Mode.LOWER);
    public static final DeferredItem<DebugMoodItem> DEBUG_MOOD_RESET = debugMood("debug_mood_reset", DebugMoodItem.Mode.RESET);
    public static final DeferredItem<DebugMoodItem> DEBUG_MOOD_INSPECT = debugMood("debug_mood_inspect", DebugMoodItem.Mode.INSPECT);

    private static DeferredItem<DebugMoodItem> debugMood(String name, DebugMoodItem.Mode mode) {
        return ITEMS.register(name, () -> new DebugMoodItem(mode,
                new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)));
    }
}
