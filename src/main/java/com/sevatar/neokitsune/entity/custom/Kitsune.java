package com.sevatar.neokitsune.entity.custom;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.ai.ChatSession;
import com.sevatar.neokitsune.ai.Intent;
import com.sevatar.neokitsune.pack.KitsunePack;
import com.sevatar.neokitsune.pack.PackManager;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

public class Kitsune extends PathfinderMob implements OwnableEntity {

    /** Standing order given through chat. IDLE = no order, wanders freely. */
    public enum Command {
        IDLE,
        FOLLOW,
        STAY
    }

    @Nullable
    private UUID ownerUUID;
    private Command command = Command.IDLE;

    // Cached pack data. Rebuilt when the name changes or when packs are reloaded.
    @Nullable
    private KitsunePack pack;
    private int packGeneration = -1;
    @Nullable
    private String packName;

    // Conversation memory (not saved to disk)
    private final ChatSession chatSession = new ChatSession();

    public ChatSession getChatSession() {
        return this.chatSession;
    }

    public Kitsune(EntityType<? extends Kitsune> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new FollowOwnerGoal(this, 1.0, 3.0F, 2.0F));
        // Only wanders when it has no order
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override
            public boolean canUse() {
                return Kitsune.this.command == Command.IDLE && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return Kitsune.this.command == Command.IDLE && super.canContinueToUse();
            }
        });
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    // ------------------------------------------------------------------ pack

    /** Name-change hook: fires for name tags, commands and when saved data is loaded. */
    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        refreshPack();
    }

    private void refreshPack() {
        Component custom = this.getCustomName();
        this.packName = custom != null ? custom.getString() : null;
        this.pack = PackManager.resolveByName(this.packName);
        this.packGeneration = PackManager.generation();
    }

    /**
     * The pack for this entity's current name. Also catches changes the hook can't see,
     * such as a name synced to the client, or a pack reload.
     */
    public KitsunePack getPack() {
        Component custom = this.getCustomName();
        String currentName = custom != null ? custom.getString() : null;
        if (this.pack == null
                || this.packGeneration != PackManager.generation()
                || !Objects.equals(this.packName, currentName)) {
            refreshPack();
        }
        return this.pack;
    }

    /** The name used in conversation: the custom name if set, otherwise the pack's name. */
    public String getCharacterName() {
        Component custom = this.getCustomName();
        return custom != null ? custom.getString() : getPack().name();
    }

    /** The pack's prompt with {name} and {owner} filled in. */
    public String buildSystemPrompt() {
        LivingEntity owner = this.getOwner();
        String ownerName = owner != null ? owner.getName().getString() : "Master";
        return getPack().prompt()
                .replace("{name}", getCharacterName())
                .replace("{owner}", ownerName);
    }

    // ----------------------------------------------------------- interaction

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (!this.level().isClientSide) {
            if (this.ownerUUID == null) {
                this.ownerUUID = player.getUUID();
            }
            // TODO: replace with the async LLM chat call using buildSystemPrompt()
            player.sendSystemMessage(Component.literal("<" + getCharacterName() + "> Hello, Master!"));
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }

    // --------------------------------------------------------------- command

    public Command getCommand() {
        return this.command;
    }

    public void setCommand(Command command) {
        this.command = command;
        if (command != Command.FOLLOW) {
            this.getNavigation().stop();
        }
    }

    /**
     * Applies a detected intent from the speaker. Returns a note for the chat prompt so the
     * reply matches what the Kitsune now does, or null if nothing changed.
     */
    @Nullable
    public String applyIntent(Intent intent, Player speaker) {
        String ownerName = speaker.getName().getString();
        switch (intent) {
            case FOLLOW -> {
                if (this.ownerUUID == null) {
                    this.ownerUUID = speaker.getUUID();
                }
                setCommand(Command.FOLLOW);
                return "You have just started following " + ownerName + " wherever they go.";
            }
            case STAY -> {
                setCommand(Command.STAY);
                return "You have just agreed to stay here and wait for " + ownerName + ".";
            }
            case STOP -> {
                setCommand(Command.IDLE);
                return "You have just stopped what you were doing and are free to wander.";
            }
            default -> {
                return null;
            }
        }
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    // ----------------------------------------------------------------- owner

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return this.ownerUUID;
    }

    public void setOwnerUUID(@Nullable UUID uuid) {
        this.ownerUUID = uuid;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (this.ownerUUID != null) {
            tag.putUUID("Owner", this.ownerUUID);
        }
        tag.putString("Command", this.command.name());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.ownerUUID = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        try {
            this.command = Command.valueOf(tag.getString("Command").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            this.command = Command.IDLE;
        }
    }

    @Override
    public boolean isCustomNameVisible() {
        return true;
    }

    // ------------------------------------------------------------------ goals

    /** Simplified vanilla FollowOwnerGoal (which only works on TamableAnimal). */
    static class FollowOwnerGoal extends Goal {
        private static final double TELEPORT_DISTANCE_SQR = 24.0 * 24.0;

        private final Kitsune kitsune;
        private final double speed;
        private final float startDistance;
        private final float stopDistance;
        @Nullable
        private LivingEntity owner;
        private int timeToRecalcPath;
        private float oldWaterCost;

        FollowOwnerGoal(Kitsune kitsune, double speed, float startDistance, float stopDistance) {
            this.kitsune = kitsune;
            this.speed = speed;
            this.startDistance = startDistance;
            this.stopDistance = stopDistance;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        private boolean unableToFollow(@Nullable LivingEntity target) {
            return target == null
                    || this.kitsune.command != Command.FOLLOW
                    || target.isSpectator()
                    || target.level() != this.kitsune.level()
                    || this.kitsune.isPassenger()
                    || this.kitsune.isLeashed();
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.kitsune.getOwner();
            if (unableToFollow(target)
                    || this.kitsune.distanceToSqr(target) < this.startDistance * this.startDistance) {
                return false;
            }
            this.owner = target;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (unableToFollow(this.owner) || this.kitsune.getNavigation().isDone()) {
                return false;
            }
            return this.kitsune.distanceToSqr(this.owner) > this.stopDistance * this.stopDistance;
        }

        @Override
        public void start() {
            this.timeToRecalcPath = 0;
            this.oldWaterCost = this.kitsune.getPathfindingMalus(PathType.WATER);
            this.kitsune.setPathfindingMalus(PathType.WATER, 0.0F);
        }

        @Override
        public void stop() {
            this.owner = null;
            this.kitsune.getNavigation().stop();
            this.kitsune.setPathfindingMalus(PathType.WATER, this.oldWaterCost);
        }

        @Override
        public void tick() {
            boolean far = this.kitsune.distanceToSqr(this.owner) >= TELEPORT_DISTANCE_SQR;
            if (!far) {
                this.kitsune.getLookControl().setLookAt(this.owner, 10.0F, this.kitsune.getMaxHeadXRot());
            }
            if (--this.timeToRecalcPath <= 0) {
                this.timeToRecalcPath = this.adjustedTickDelay(10);
                if (far) {
                    teleportNear(this.owner.blockPosition());
                } else {
                    this.kitsune.getNavigation().moveTo(this.owner, this.speed);
                }
            }
        }

        private void teleportNear(BlockPos pos) {
            for (int i = 0; i < 10; i++) {
                int dx = this.kitsune.random.nextIntBetweenInclusive(-3, 3);
                int dz = this.kitsune.random.nextIntBetweenInclusive(-3, 3);
                if (Math.abs(dx) < 2 && Math.abs(dz) < 2) {
                    continue;
                }
                int dy = this.kitsune.random.nextIntBetweenInclusive(-1, 1);
                BlockPos target = pos.offset(dx, dy, dz);
                if (canTeleportTo(target)) {
                    this.kitsune.moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5,
                            this.kitsune.getYRot(), this.kitsune.getXRot());
                    this.kitsune.getNavigation().stop();
                    return;
                }
            }
        }

        private boolean canTeleportTo(BlockPos pos) {
            if (WalkNodeEvaluator.getPathTypeStatic(this.kitsune, pos) != PathType.WALKABLE) {
                return false;
            }
            if (this.kitsune.level().getBlockState(pos.below()).getBlock() instanceof LeavesBlock) {
                return false;
            }
            BlockPos offset = pos.subtract(this.kitsune.blockPosition());
            return this.kitsune.level().noCollision(this.kitsune, this.kitsune.getBoundingBox().move(offset));
        }
    }
}
