package com.sevatar.neokitsune;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.entity.ModEntities;
import com.sevatar.neokitsune.item.ModCreativeTabs;
import com.sevatar.neokitsune.item.ModDataComponents;
import com.sevatar.neokitsune.menu.ModMenus;
import com.sevatar.neokitsune.pack.PackManager;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

// The value here must match the mod id in META-INF/neoforge.mods.toml
@Mod(NeoKitsune.MODID)
public class NeoKitsune {
    public static final String MODID = "neokitsune";
    public static final Logger LOGGER = LogUtils.getLogger();

    // FML passes in IEventBus (the mod bus) and ModContainer automatically
    public NeoKitsune(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);

        ModEntities.ENTITY_TYPES.register(modEventBus);
        ModEntities.ITEMS.register(modEventBus);
        ModDataComponents.COMPONENTS.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModCreativeTabs.TABS.register(modEventBus);

        // Lets FML create and load the config file (LLM URL, model name, etc.)
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        PackManager.reload();
        LOGGER.info("NeoKitsune loaded");
    }
}