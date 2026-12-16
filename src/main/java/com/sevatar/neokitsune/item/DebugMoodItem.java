package com.sevatar.neokitsune.item;

import java.util.List;

import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * Creative/op-only tools for testing mood: right-click a Kitsune to raise, lower, reset or inspect
 * her mood. Sneak-click raises/lowers in big steps. Not craftable; only in the mod's creative tab.
 */
public class DebugMoodItem extends Item {

    public enum Mode {
        RAISE(10, 50),
        LOWER(-10, -50),
        RESET(0, 0),
        INSPECT(0, 0);

        final int step;
        final int bigStep;

        Mode(int step, int bigStep) {
            this.step = step;
            this.bigStep = bigStep;
        }
    }

    private final Mode mode;

    public DebugMoodItem(Mode mode, Properties properties) {
        super(properties);
        this.mode = mode;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
                                                  InteractionHand hand) {
        if (!(target instanceof Kitsune kitsune)) {
            return InteractionResult.PASS;
        }
        if (player.level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!player.isCreative() && !player.hasPermissions(2)) {
            player.displayClientMessage(Component.translatable("message.neokitsune.debug.no_permission")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        switch (this.mode) {
            case RAISE, LOWER -> kitsune.debugChangeMood(player.isShiftKeyDown() ? this.mode.bigStep : this.mode.step);
            case RESET -> kitsune.debugResetMood();
            case INSPECT -> { }
        }
        if (this.mode != Mode.INSPECT) {
            kitsune.playSound(this.mode == Mode.LOWER ? SoundEvents.VILLAGER_NO : SoundEvents.AMETHYST_BLOCK_CHIME,
                    0.6F, 1.0F);
        }
        player.displayClientMessage(Component.translatable("message.neokitsune.debug.mood",
                kitsune.getCharacterName(), kitsune.getMood().value(),
                Component.translatable("mood.neokitsune." + kitsune.getMood().band().key))
                .withStyle(ChatFormatting.LIGHT_PURPLE), this.mode != Mode.INSPECT);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = "item.neokitsune.debug_mood_" + this.mode.name().toLowerCase(java.util.Locale.ROOT) + ".tooltip";
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.neokitsune.debug.tooltip").withStyle(ChatFormatting.DARK_PURPLE,
                ChatFormatting.ITALIC));
    }
}
