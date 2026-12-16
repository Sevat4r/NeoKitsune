package com.sevatar.neokitsune.item;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Left behind when an owned Kitsune dies. Holds everything she was (inventory and gear included).
 * Her owner brings her back by using it on a lit soul campfire, for a few experience levels.
 */
public class SpiritOfudaItem extends Item {

    public SpiritOfudaItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    /** An ofuda holding the given saved Kitsune. */
    public static ItemStack of(Item item, Kitsune kitsune, CompoundTag tag) {
        ItemStack stack = new ItemStack(item);
        stack.set(ModDataComponents.STORED_KITSUNE.get(), CustomData.of(tag));
        stack.set(ModDataComponents.BOUND_KITSUNE.get(), kitsune.getUUID());
        stack.set(ModDataComponents.BOUND_NAME.get(), kitsune.getCharacterName());
        UUID owner = kitsune.getOwnerUUID();
        if (owner != null) {
            stack.set(ModDataComponents.SPIRIT_OWNER.get(), owner);
        }
        return stack;
    }

    private static boolean isLitSoulCampfire(BlockState state) {
        return state.is(Blocks.SOUL_CAMPFIRE) && state.getValue(CampfireBlock.LIT);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos fire = context.getClickedPos();
        if (!isLitSoulCampfire(level.getBlockState(fire))) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();
        CustomData data = stack.get(ModDataComponents.STORED_KITSUNE.get());
        if (data == null) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS;
        }
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.FAIL;
        }

        UUID owner = stack.get(ModDataComponents.SPIRIT_OWNER.get());
        if (owner != null && !owner.equals(player.getUUID())) {
            return refuse(player, Component.translatable("message.neokitsune.ofuda.not_yours"));
        }
        int cost = Config.RESURRECT_LEVELS.get();
        boolean free = player.hasInfiniteMaterials();
        if (!free && player.experienceLevel < cost) {
            return refuse(player, Component.translatable("message.neokitsune.ofuda.need_levels", cost));
        }

        Kitsune kitsune = KitsuneSoulItem.createFromTag(server, data.copyTag());
        if (kitsune == null) {
            return refuse(player, Component.translatable("message.neokitsune.ofuda.failed"));
        }
        // Fresh start: the saved data is from the moment she died
        kitsune.setHealth(kitsune.getMaxHealth());
        kitsune.deathTime = 0;
        kitsune.hurtTime = 0;
        kitsune.clearFire();
        kitsune.removeAllEffects();
        kitsune.setTarget(null);

        BlockPos pos = findSpot(server, kitsune, fire);
        if (pos == null) {
            return refuse(player, Component.translatable("message.neokitsune.ofuda.no_room"));
        }
        float yaw = player.getYRot() + 180.0F;
        KitsuneSoulItem.placeAt(kitsune, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw);

        // Fails if she somehow still exists (same UUID); keep the ofuda then
        if (!server.addFreshEntity(kitsune)) {
            return refuse(player, Component.translatable("message.neokitsune.ofuda.failed"));
        }
        if (!free && cost > 0) {
            player.giveExperienceLevels(-cost);
        }
        stack.consume(1, player);

        server.playSound(null, kitsune.getX(), kitsune.getY(), kitsune.getZ(),
                SoundEvents.TOTEM_USE, SoundSource.NEUTRAL, 0.8F, 1.1F);
        server.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                kitsune.getX(), kitsune.getY(0.5), kitsune.getZ(), 40, 0.3, 0.6, 0.3, 0.05);
        server.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                kitsune.getX(), kitsune.getY(0.6), kitsune.getZ(), 40, 0.3, 0.6, 0.3, 0.3);
        server.gameEvent(player, GameEvent.ENTITY_PLACE, pos);
        player.displayClientMessage(Component.translatable("message.neokitsune.ofuda.revived",
                kitsune.getCharacterName()).withStyle(ChatFormatting.AQUA), true);
        return InteractionResult.CONSUME;
    }

    /** Beside the fire rather than in it: first horizontal neighbour (or one above it) she fits in. */
    @Nullable
    private static BlockPos findSpot(ServerLevel level, Kitsune kitsune, BlockPos fire) {
        for (int dy = 0; dy <= 1; dy++) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos pos = fire.relative(dir).above(dy);
                if (level.noCollision(kitsune.getType().getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) {
                    return pos;
                }
            }
        }
        BlockPos up = fire.above();
        return level.noCollision(kitsune.getType().getSpawnAABB(up.getX() + 0.5, up.getY(), up.getZ() + 0.5))
                ? up : null;
    }

    private static InteractionResult refuse(Player player, Component message) {
        player.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), true);
        return InteractionResult.FAIL;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        @Nullable String name = stack.get(ModDataComponents.BOUND_NAME.get());
        if (name != null) {
            tooltip.add(Component.translatable("item.neokitsune.spirit_ofuda.of", name)
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        tooltip.add(Component.translatable("item.neokitsune.spirit_ofuda.hint", Config.RESURRECT_LEVELS.get())
                .withStyle(ChatFormatting.GRAY));
    }
}
