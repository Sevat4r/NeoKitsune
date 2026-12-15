package com.sevatar.neokitsune.client;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.client.gui.KitsuneChatScreen;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

public final class ClientEvents {

    /** Opens the chat pop-up. Rebindable in Options > Controls. */
    public static final KeyMapping CHAT_KEY = new KeyMapping(
            "key.neokitsune.chat",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.neokitsune");

    private ClientEvents() {
    }

    // Mod bus
    @EventBusSubscriber(modid = NeoKitsune.MODID, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(CHAT_KEY);
        }
    }

    // Game bus
    @EventBusSubscriber(modid = NeoKitsune.MODID, value = Dist.CLIENT)
    public static final class Game {
        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            while (CHAT_KEY.consumeClick()) {
                if (mc.screen == null && mc.player != null) {
                    mc.setScreen(new KitsuneChatScreen());
                }
            }
        }
    }
}
