package com.sevatar.neokitsune.entity.event;

import com.sevatar.neokitsune.entity.client.KitsuneRenderer;
import com.sevatar.neokitsune.entity.custom.Kitsune;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.ModEntities;
import com.sevatar.neokitsune.client.gui.CompanionScreen;
import com.sevatar.neokitsune.menu.ModMenus;

import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import com.sevatar.neokitsune.item.KitsuneSoulItem;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Monster;

public class ModEvents {

    // Common: runs on both client and server
    @EventBusSubscriber(modid = NeoKitsune.MODID)
    public static class Common {
        @SubscribeEvent
        public static void onAttributes(EntityAttributeCreationEvent event) {
            event.put(ModEntities.KITSUNE.get(), Kitsune.createAttributes().build());
        }

        /**
         * Hostile mobs go after Kitsunes too, but always prefer a player: the Kitsune goal sits one
         * priority below the mob's own player goal, so a mob chasing a Kitsune switches to a player
         * as soon as it spots one. Mobs that don't hunt players on their own leave Kitsunes alone too
         * (they still fight back when hit).
         */
        @SubscribeEvent
        public static void onEntityJoin(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide()) {
                return;
            }
            // Neutral mobs (endermen, zombified piglins, ...) only fight back when provoked
            if (!(event.getEntity() instanceof Monster monster) || monster instanceof NeutralMob) {
                return;
            }
            int playerPriority = Integer.MAX_VALUE;
            for (WrappedGoal wrapped : monster.targetSelector.getAvailableGoals()) {
                if (wrapped.getGoal() instanceof NearestAttackableTargetGoal<?> goal) {
                    if (goal.targetType == Kitsune.class) {
                        return; // Already added (entity re-joined after a dimension change)
                    }
                    if (Player.class.isAssignableFrom(goal.targetType)) {
                        playerPriority = Math.min(playerPriority, wrapped.getPriority());
                    }
                }
            }
            if (playerPriority != Integer.MAX_VALUE) {
                monster.targetSelector.addGoal(playerPriority + 1,
                        new NearestAttackableTargetGoal<>(monster, Kitsune.class, true));
            }
        }

        @SubscribeEvent
        public static void onCreativeTab(BuildCreativeModeTabContentsEvent event) {
            if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
                event.accept(ModEntities.KITSUNE_SPAWN_EGG);
            }
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(ModEntities.KITSUNE_SOUL);
            }
        }

        // Stored under the vanilla "PlayerPersisted" tag so it survives death and respawn
        private static final String GIFT_FLAG = NeoKitsune.MODID + ":received_soul";

        /** First join: a soul gem holding a new Kitsune of the player's own, given once per player. */
        @SubscribeEvent
        public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
            Player player = event.getEntity();
            if (!(player.level() instanceof ServerLevel level)) {
                return;
            }
            CompoundTag data = player.getPersistentData();
            CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
            if (persisted.getBoolean(GIFT_FLAG)) {
                return;
            }
            ItemStack gift = KitsuneSoulItem.withNewKitsune(level, player, ModEntities.KITSUNE_SOUL.get());
            if (!player.getInventory().add(gift)) {
                player.drop(gift, false);
            }
            persisted.putBoolean(GIFT_FLAG, true);
            data.put(Player.PERSISTED_NBT_TAG, persisted);
        }
    }

    // Client only: renderers don't exist on a dedicated server
    @EventBusSubscriber(modid = NeoKitsune.MODID, value = Dist.CLIENT)
    public static class Client {
        @SubscribeEvent
        public static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.KITSUNE.get(), KitsuneRenderer::new);
        }

        @SubscribeEvent
        public static void onMenuScreens(RegisterMenuScreensEvent event) {
            event.register(ModMenus.COMPANION.get(), CompanionScreen::new);
        }
    }
}
