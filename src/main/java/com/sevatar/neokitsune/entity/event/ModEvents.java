package com.sevatar.neokitsune.entity.event;

import com.sevatar.neokitsune.entity.client.KitsuneRenderer;
import com.sevatar.neokitsune.entity.custom.Kitsune;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.ModEntities;

import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

public class ModEvents {

    // Common: runs on both client and server
    @EventBusSubscriber(modid = NeoKitsune.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static class Common {
        @SubscribeEvent
        public static void onAttributes(EntityAttributeCreationEvent event) {
            event.put(ModEntities.KITSUNE.get(), Kitsune.createAttributes().build());
        }

        @SubscribeEvent
        public static void onCreativeTab(BuildCreativeModeTabContentsEvent event) {
            if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
                event.accept(ModEntities.KITSUNE_SPAWN_EGG);
            }
        }
    }

    // Client only: renderers don't exist on a dedicated server
    @EventBusSubscriber(modid = NeoKitsune.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class Client {
        @SubscribeEvent
        public static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.KITSUNE.get(), KitsuneRenderer::new);
        }
    }
}
