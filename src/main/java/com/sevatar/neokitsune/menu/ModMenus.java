package com.sevatar.neokitsune.menu;

import com.sevatar.neokitsune.NeoKitsune;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, NeoKitsune.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<CompanionMenu>> COMPANION =
            MENUS.register("companion", () -> IMenuTypeExtension.create(CompanionMenu::client));

    private ModMenus() {
    }
}
