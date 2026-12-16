package com.sevatar.neokitsune.item;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.ModEntities;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The mod's own creative tab. Registered from the NeoKitsune constructor. */
public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, NeoKitsune.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.neokitsune"))
                    .icon(() -> new ItemStack(ModEntities.KITSUNE_SOUL.get()))
                    .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
                    .displayItems((params, output) -> {
                        output.accept(ModEntities.KITSUNE_SPAWN_EGG.get());
                        output.accept(ModEntities.KITSUNE_SOUL.get());
                        output.accept(ModEntities.DEBUG_MOOD_RAISE.get());
                        output.accept(ModEntities.DEBUG_MOOD_LOWER.get());
                        output.accept(ModEntities.DEBUG_MOOD_RESET.get());
                        output.accept(ModEntities.DEBUG_MOOD_INSPECT.get());
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
