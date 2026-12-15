package com.sevatar.neokitsune.entity;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.custom.Kitsune;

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
}
