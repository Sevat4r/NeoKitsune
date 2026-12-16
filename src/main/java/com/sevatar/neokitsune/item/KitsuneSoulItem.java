package com.sevatar.neokitsune.item;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.entity.ModEntities;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Holds one Kitsune. Right-click a Kitsune to store it (entity removed, all its data kept in the item),
 * right-click the ground to release it there. Bound to the first Kitsune it captures, for good.
 * Glints while something is inside.
 */
public class KitsuneSoulItem extends Item {

    public KitsuneSoulItem(Properties properties) {
        super(properties);
    }

    public static boolean isFilled(ItemStack stack) {
        return stack.has(ModDataComponents.STORED_KITSUNE.get());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return isFilled(stack);
    }

    // ---------------------------------------------------------------- capture

    @Override
    public InteractionResult interactLivingEntity(ItemStack ignored, Player player, LivingEntity target,
            InteractionHand hand) {
        if (!(target instanceof Kitsune kitsune)) {
            return InteractionResult.PASS;
        }
        // In creative the stack passed in is a copy, so always work on the one actually held
        ItemStack stack = player.getItemInHand(hand);
        if (player.level().isClientSide) {
            return InteractionResult.SUCCESS;
        }

        if (isFilled(stack)) {
            return refuse(player, "message.neokitsune.soul.full");
        }
        UUID bound = stack.get(ModDataComponents.BOUND_KITSUNE.get());
        if (bound != null && !bound.equals(kitsune.getUUID())) {
            return refuse(player, "message.neokitsune.soul.wrong_kitsune");
        }
        UUID owner = kitsune.getOwnerUUID();
        if (owner != null && !owner.equals(player.getUUID())) {
            return refuse(player, "message.neokitsune.soul.not_yours");
        }

        // Capturing an unowned Kitsune claims it
        if (owner == null) {
            kitsune.setOwnerUUID(player.getUUID());
        }
        // Entity.save refuses passengers; leash and riders don't belong in the item either
        kitsune.stopRiding();
        kitsune.ejectPassengers();
        if (kitsune.isLeashed()) {
            kitsune.dropLeash(true, true);
        }
        kitsune.setTarget(null);

        CompoundTag tag = new CompoundTag();
        if (!kitsune.save(tag)) {
            return InteractionResult.FAIL;
        }
        store(stack, kitsune, tag);

        Level level = player.level();
        level.playSound(null, kitsune.getX(), kitsune.getY(), kitsune.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.6F, 1.4F);
        if (level instanceof ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                    kitsune.getX(), kitsune.getY(0.5), kitsune.getZ(), 30, 0.3, 0.5, 0.3, 0.5);
        }
        level.gameEvent(player, GameEvent.ENTITY_INTERACT, kitsune.position());
        kitsune.discard();
        return InteractionResult.CONSUME;
    }

    /** Puts the saved entity data into the stack and binds the stack to that Kitsune. */
    public static void store(ItemStack stack, Kitsune kitsune, CompoundTag tag) {
        stack.set(ModDataComponents.STORED_KITSUNE.get(), CustomData.of(tag));
        stack.set(ModDataComponents.BOUND_KITSUNE.get(), kitsune.getUUID());
        stack.set(ModDataComponents.BOUND_NAME.get(), kitsune.getCharacterName());
    }

    private static InteractionResult refuse(Player player, String key) {
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
        return InteractionResult.FAIL;
    }

    // ---------------------------------------------------------------- release

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        if (!isFilled(stack)) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        if (!(level instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS;
        }

        // Same placement rule as a spawn egg: inside the clicked block if it's passable, else next to it
        BlockPos clicked = context.getClickedPos();
        Direction face = context.getClickedFace();
        BlockPos pos = level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty()
                ? clicked
                : clicked.relative(face);

        CompoundTag tag = stack.get(ModDataComponents.STORED_KITSUNE.get()).copyTag();
        Kitsune kitsune = createFromTag(server, tag);
        if (kitsune == null) {
            return InteractionResult.FAIL;
        }
        Player player = context.getPlayer();
        float yaw = player != null ? player.getYRot() + 180.0F : kitsune.getYRot();
        placeAt(kitsune, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw);

        // Fails if an entity with the same UUID already exists; keep it stored then
        if (!server.addFreshEntity(kitsune)) {
            if (player != null) {
                refuse(player, "message.neokitsune.soul.release_failed");
            }
            return InteractionResult.FAIL;
        }
        // Binding stays; only the contents are cleared
        stack.remove(ModDataComponents.STORED_KITSUNE.get());

        level.playSound(null, kitsune.getX(), kitsune.getY(), kitsune.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.6F, 1.0F);
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                kitsune.getX(), kitsune.getY(0.5), kitsune.getZ(), 30, 0.3, 0.5, 0.3, 0.5);
        level.gameEvent(player, GameEvent.ENTITY_PLACE, pos);
        return InteractionResult.CONSUME;
    }

    /** Rebuilds a saved Kitsune (not yet added to the world), or null if the data isn't one. */
    @Nullable
    public static Kitsune createFromTag(ServerLevel level, CompoundTag tag) {
        Optional<Entity> created = EntityType.create(tag, level);
        return created.isPresent() && created.get() instanceof Kitsune kitsune ? kitsune : null;
    }

    /** Puts a rebuilt Kitsune at a spot, facing the given way, at rest. */
    public static void placeAt(Kitsune kitsune, double x, double y, double z, float yaw) {
        kitsune.moveTo(x, y, z, yaw, 0.0F);
        kitsune.setYHeadRot(yaw);
        kitsune.setYBodyRot(yaw);
        kitsune.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        kitsune.fallDistance = 0.0F;
    }

    // ---------------------------------------------------------------- tooltip

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        @Nullable String name = stack.get(ModDataComponents.BOUND_NAME.get());
        if (name == null) {
            tooltip.add(Component.translatable("item.neokitsune.kitsune_soul.unbound")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable("item.neokitsune.kitsune_soul.bound", name)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable(isFilled(stack)
                ? "item.neokitsune.kitsune_soul.filled"
                : "item.neokitsune.kitsune_soul.empty").withStyle(ChatFormatting.GRAY));
    }

    /** A gem already holding a brand-new Kitsune owned by the player (the starting gift). */
    public static ItemStack withNewKitsune(ServerLevel level, Player owner, Item item) {
        ItemStack stack = new ItemStack(item);
        Kitsune kitsune = ModEntities.KITSUNE.get().create(level);
        if (kitsune == null) {
            return stack;
        }
        kitsune.setOwnerUUID(owner.getUUID());
        kitsune.setCommand(Kitsune.Command.FOLLOW);
        CompoundTag tag = new CompoundTag();
        if (kitsune.save(tag)) {
            store(stack, kitsune, tag);
        }
        return stack;
    }
}
