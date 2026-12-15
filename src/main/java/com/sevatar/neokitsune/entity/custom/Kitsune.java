package com.sevatar.neokitsune.entity.custom;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.ai.ChatSession;
import com.sevatar.neokitsune.ai.Intent;
import com.sevatar.neokitsune.menu.CompanionMenu;
import com.sevatar.neokitsune.pack.KitsunePack;
import com.sevatar.neokitsune.pack.PackManager;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import com.sevatar.neokitsune.ai.ChatService;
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

    // 3x9 grid: storage plus a view onto the equipment slots (see CompanionInventory)
    private final CompanionInventory inventory = new CompanionInventory(this);
    // Natural regeneration: 1 HP every REGEN_INTERVAL ticks while hurt (server side)
    private static final int REGEN_INTERVAL = 200; // 10 seconds, so a full heal takes over 3 minutes
    private int regenTimer;

    // Low-health call for help: fires when health drops below the threshold, at most once per cooldown
    private static final float LOW_HEALTH_FRACTION = 0.3F;
    private static final int LOW_HEALTH_COOLDOWN = 20 * 20; // 20 seconds
    private static final int LOW_HEALTH_LINES = 4; // message.neokitsune.low_health.0 .. 3
    private long lastLowHealthWhisper = -LOW_HEALTH_COOLDOWN;

    // Conversation memory (not saved to disk)
    private final ChatSession chatSession = new ChatSession();

    public ChatSession getChatSession() {
        return this.chatSession;
    }

    private static final EntityDataAccessor<Boolean> ARMOR_VISIBLE =
            SynchedEntityData.defineId(Kitsune.class, EntityDataSerializers.BOOLEAN);

    public Kitsune(EntityType<? extends Kitsune> type, Level level) {
        super(type, level);
        // Equipment belongs to the player who gave it: always drop all of it, never pick up loot
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setDropChance(slot, 2.0F);
        }
        this.setCanPickUpLoot(false);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ARMOR_VISIBLE, true);
    }

    /** Whether worn armor is drawn. Armor protects either way. */
    public boolean isArmorVisible() {
        return this.entityData.get(ARMOR_VISIBLE);
    }

    public void setArmorVisible(boolean visible) {
        this.entityData.set(ARMOR_VISIBLE, visible);
    }

    /** The armor slot an item is worn in, or null if it isn't armor. */
    @Nullable
    public static EquipmentSlot armorSlotFor(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Equipable equipable = Equipable.get(stack);
        if (equipable != null && equipable.getEquipmentSlot().isArmor()) {
            return equipable.getEquipmentSlot();
        }
        return null;
    }

    public CompanionInventory getInventory() {
        return this.inventory;
    }

    public boolean isOwnedBy(Player player) {
        return this.ownerUUID != null && this.ownerUUID.equals(player.getUUID());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                // Bare-handed damage; a held weapon adds its own attack damage modifier on top
                .add(Attributes.ATTACK_DAMAGE, 2.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, true));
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

        this.targetSelector.addGoal(1, new DefendOwnerGoal(this));
        this.targetSelector.addGoal(2, new AssistOwnerGoal(this));
        this.targetSelector.addGoal(3, new HurtByTargetGoal(this));
        // Seeks out hostile mobs only when armed and not told to stay
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
                this::isHuntable) {
            @Override
            public boolean canUse() {
                return Kitsune.this.command != Command.STAY
                        && !Kitsune.this.getMainHandItem().isEmpty()
                        && super.canUse();
            }
        });
    }

    // ---------------------------------------------------------------- combat

    /** Hostile mobs worth hunting. Creepers explode and neutral mobs are best left alone. */
    private boolean isHuntable(LivingEntity target) {
        return target instanceof Enemy
                && !(target instanceof Creeper)
                && !(target instanceof NeutralMob);
    }

    /** Never fights its owner or the owner's other companions. */
    @Override
    public boolean canAttack(LivingEntity target) {
        if (this.ownerUUID != null) {
            if (this.ownerUUID.equals(target.getUUID())) {
                return false;
            }
            if (target instanceof Kitsune other && this.ownerUUID.equals(other.ownerUUID)) {
                return false;
            }
        }
        return super.canAttack(target);
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (this.ownerUUID != null) {
            if (this.ownerUUID.equals(other.getUUID())) {
                return true;
            }
            if (other instanceof Kitsune k && this.ownerUUID.equals(k.ownerUUID)) {
                return true;
            }
        }
        return super.isAlliedTo(other);
    }

    /** Hits with the main hand item: its damage and enchantments apply and it wears down like a player's. */
    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        ItemStack weapon = this.getMainHandItem();
        if (hit && !weapon.isEmpty() && target instanceof LivingEntity living) {
            if (weapon.getItem().hurtEnemy(weapon, living, this)) {
                weapon.getItem().postHurtEnemy(weapon, living, this);
            }
        }
        return hit;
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
        if (this.level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // First right-click claims an unowned companion (ownership transfer comes later)
        if (this.ownerUUID == null) {
            this.ownerUUID = player.getUUID();
            return InteractionResult.CONSUME;
        }
        if (!isOwnedBy(player)) {
            return InteractionResult.PASS;
        }
        // Shift + right-click opens its inventory
        if (player.isSecondaryUseActive()) {
            player.openMenu(new SimpleMenuProvider(
                    (id, playerInventory, p) -> CompanionMenu.server(id, playerInventory, this),
                    Component.literal(getCharacterName())));
            return InteractionResult.CONSUME;
        }
        // Right-click with food heals it like a wolf: 2 HP per point of nutrition, only when hurt
        ItemStack held = player.getItemInHand(hand);
        FoodProperties props = held.getFoodProperties(this);
        if (props != null && !hasHarmfulEffect(props)) {
            if (this.getHealth() >= this.getMaxHealth()) {
                return InteractionResult.PASS;
            }
            ItemStack remainder = props.usingConvertsTo().map(ItemStack::copy).orElse(ItemStack.EMPTY);
            // LivingEntity.eat plays the eating sound and shrinks the stack
            this.eat(this.level(), player.hasInfiniteMaterials() ? held.copy() : held, props);
            this.heal(2.0F * props.nutrition());
            spawnParticles(ParticleTypes.HEART, 5, 0.3);
            if (!remainder.isEmpty() && !player.hasInfiniteMaterials() && !player.getInventory().add(remainder)) {
                player.drop(remainder, false);
            }
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    // ---------------------------------------------------------------- health

    @Override
    public void aiStep() {
        super.aiStep();
        if (!this.level().isClientSide && this.isAlive()) {
            boolean regen = this.level().getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION);
            if (regen && this.getHealth() < this.getMaxHealth()) {
                if (++this.regenTimer >= REGEN_INTERVAL) {
                    this.regenTimer = 0;
                    this.heal(1.0F);
                }
            } else {
                this.regenTimer = 0;
            }
        }
    }

    private static boolean hasHarmfulEffect(FoodProperties props) {
        return props.effects().stream().anyMatch(e ->
                e.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = this.getHealth();
        super.actuallyHurt(source, amount);
        float lost = before - this.getHealth();
        // Like a player hitting a mob: one dark heart per 2 HP lost
        if (lost > 0.0F) {
            spawnParticles(ParticleTypes.DAMAGE_INDICATOR, Math.max(1, Math.round(lost / 2.0F)), 0.1);
            if (this.isAlive() && this.getHealth() <= this.getMaxHealth() * LOW_HEALTH_FRACTION) {
                whisperLowHealth();
            }
        }
    }

    /** A fixed line to the owner, no language model involved, so it arrives instantly. */
    private void whisperLowHealth() {
        long now = this.level().getGameTime();
        if (now - this.lastLowHealthWhisper < LOW_HEALTH_COOLDOWN) {
            return;
        }
        if (!(this.getOwner() instanceof ServerPlayer owner)) {
            return;
        }
        this.lastLowHealthWhisper = now;
        String key = "message.neokitsune.low_health." + this.random.nextInt(LOW_HEALTH_LINES);
        owner.sendSystemMessage(ChatService.whisperFrom(getCharacterName(), Component.translatable(key)));
    }

    /** Server side: particles around the upper body, seen by everyone nearby. */
    private void spawnParticles(SimpleParticleType type, int count, double spread) {
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(type, this.getX(), this.getY(0.7), this.getZ(), count, spread, 0.2, spread, 0.1);
        }
    }

    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        // Storage only; equipment drops through Mob's drop chances (set to always)
        for (int i = 0; i < this.inventory.getContainerSize(); i++) {
            if (CompanionInventory.isStorage(i)) {
                ItemStack stack = this.inventory.removeItemNoUpdate(i);
                if (!stack.isEmpty()) {
                    this.spawnAtLocation(stack);
                }
            }
        }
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
        tag.put("Inventory", this.inventory.save(this.registryAccess()));
        tag.putBoolean("ArmorVisible", this.isArmorVisible());
        tag.putInt("RegenTimer", this.regenTimer);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.ownerUUID = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        this.inventory.load(tag.getList("Inventory", Tag.TAG_COMPOUND), this.registryAccess());
        this.setArmorVisible(!tag.contains("ArmorVisible") || tag.getBoolean("ArmorVisible"));
        this.regenTimer = tag.getInt("RegenTimer");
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

    /** Attacks whatever hurt the owner (vanilla OwnerHurtByTargetGoal only works on TamableAnimal). */
    static class DefendOwnerGoal extends TargetGoal {
        private final Kitsune kitsune;
        private LivingEntity attacker;
        private int timestamp;

        DefendOwnerGoal(Kitsune kitsune) {
            super(kitsune, false);
            this.kitsune = kitsune;
            this.setFlags(EnumSet.of(Goal.Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity owner = this.kitsune.getOwner();
            if (owner == null) {
                return false;
            }
            this.attacker = owner.getLastHurtByMob();
            return owner.getLastHurtByMobTimestamp() != this.timestamp
                    && this.canAttack(this.attacker, TargetingConditions.DEFAULT);
        }

        @Override
        public void start() {
            this.mob.setTarget(this.attacker);
            LivingEntity owner = this.kitsune.getOwner();
            if (owner != null) {
                this.timestamp = owner.getLastHurtByMobTimestamp();
            }
            super.start();
        }
    }

    /** Attacks whatever the owner hits (vanilla OwnerHurtTargetGoal only works on TamableAnimal). */
    static class AssistOwnerGoal extends TargetGoal {
        private final Kitsune kitsune;
        private LivingEntity victim;
        private int timestamp;

        AssistOwnerGoal(Kitsune kitsune) {
            super(kitsune, false);
            this.kitsune = kitsune;
            this.setFlags(EnumSet.of(Goal.Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity owner = this.kitsune.getOwner();
            if (owner == null) {
                return false;
            }
            this.victim = owner.getLastHurtMob();
            return owner.getLastHurtMobTimestamp() != this.timestamp
                    && this.canAttack(this.victim, TargetingConditions.DEFAULT);
        }

        @Override
        public void start() {
            this.mob.setTarget(this.victim);
            LivingEntity owner = this.kitsune.getOwner();
            if (owner != null) {
                this.timestamp = owner.getLastHurtMobTimestamp();
            }
            super.start();
        }
    }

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
