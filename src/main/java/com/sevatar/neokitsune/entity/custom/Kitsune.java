package com.sevatar.neokitsune.entity.custom;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.ai.ChatSession;
import com.sevatar.neokitsune.memory.MemoryEntry;
import com.sevatar.neokitsune.memory.MemoryStore;
import com.sevatar.neokitsune.memory.MemoryType;
import com.sevatar.neokitsune.ai.Intent;
import com.sevatar.neokitsune.ai.Emotion;
import com.sevatar.neokitsune.item.KitsuneSoulItem;
import com.sevatar.neokitsune.item.SpiritOfudaItem;
import com.sevatar.neokitsune.entity.ModEntities;
import com.sevatar.neokitsune.menu.CompanionMenu;
import com.sevatar.neokitsune.gift.GearScore;
import com.sevatar.neokitsune.gift.GiftMark;
import com.sevatar.neokitsune.gift.GiftTier;
import com.sevatar.neokitsune.gift.GiftTracker;
import com.sevatar.neokitsune.item.ModDataComponents;
import com.sevatar.neokitsune.mood.Mood;
import com.sevatar.neokitsune.mood.MoodBand;
import com.sevatar.neokitsune.pack.KitsunePack;
import com.sevatar.neokitsune.pack.PackManager;
import com.sevatar.neokitsune.pack.RemotePacks;
import com.sevatar.neokitsune.task.TaskScheduler;
import com.sevatar.neokitsune.task.FarmingTask;
import com.sevatar.neokitsune.task.WoodGatheringTask;
import com.sevatar.neokitsune.task.MiningTask;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.common.ItemAbilities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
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
    // Long-term memories are separate from the bounded, transient conversation history.
    private final MemoryStore memoryStore = new MemoryStore();

    public ChatSession getChatSession() {
        return this.chatSession;
    }

    public MemoryStore getMemoryStore() {
        return this.memoryStore;
    }

    // Her feeling towards the owner (see the mood package). Saved with the entity.
    private final Mood mood = new Mood();
    private static final int MOOD_WHISPER_COOLDOWN = 20 * 30; // at most one mood line per 30 seconds
    private long lastMoodWhisper = -MOOD_WHISPER_COOLDOWN;
    // Prevent repeated chat messages from farming mood changes.
    private long lastChatEmotionTick = Long.MIN_VALUE / 2;
    private static final int CHAT_EMOTION_COOLDOWN = 20 * 5;

    public Mood getMood() {
        return this.mood;
    }

    /**
     * Applies the player's expressed emotion to this companion's relationship mood.
     * Positive emotions only help once the relationship is at least neutral; affection
     * cannot instantly repair distrust. Called on the server thread.
     */
    public void reactToPlayerEmotion(Emotion emotion, Player speaker) {
        if (!isOwnedBy(speaker) || emotion == Emotion.NONE) {
            return;
        }
        long now = this.level().getGameTime();
        if (now - this.lastChatEmotionTick < CHAT_EMOTION_COOLDOWN) {
            return;
        }
        this.lastChatEmotionTick = now;

        MoodBand band = this.mood.band();
        int delta = switch (emotion) {
            case AFFECTIONATE -> (band == MoodBand.NEUTRAL || band == MoodBand.WARM) ? 2 : 0;
            case PLAYFUL -> (band == MoodBand.NEUTRAL || band == MoodBand.WARM) ? 1 : 0;
            case ANGRY -> -5;
            case FRUSTRATED -> -2;
            case NONE -> 0;
        };
        if (delta > 0) {
            // Share the existing daily positive-mood budget with feeding to prevent chat farming.
            reactToMood(this.mood.gainFromCare(delta, now));
        } else if (delta < 0) {
            reactToMood(this.mood.change(delta));
        }
    }

    // Gifts (see receiveGift). The tracker is saved; pending notes are for her next chat reply only.
    private final GiftTracker giftTracker = new GiftTracker();
    private static final int MAX_GIFT_NOTES = 3;
    private final List<String> pendingGiftNotes = new ArrayList<>();
    private static final int TAKE_BACK_PENALTY = 8;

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
        // On a remote server's client, packs come from the server (see PackSync)
        this.pack = usesRemotePacks()
                ? RemotePacks.resolveByName(this.packName)
                : PackManager.resolveByName(this.packName);
        this.packGeneration = packGenerationNow();
    }

    private boolean usesRemotePacks() {
        return this.level().isClientSide && RemotePacks.isActive();
    }

    /** Changes when either the local or the synced packs change. */
    private static int packGenerationNow() {
        return PackManager.generation() * 31 + RemotePacks.generation();
    }

    /**
     * The pack for this entity's current name. Also catches changes the hook can't see,
     * such as a name synced to the client, or a pack reload.
     */
    public KitsunePack getPack() {
        Component custom = this.getCustomName();
        String currentName = custom != null ? custom.getString() : null;
        if (this.pack == null
                || this.packGeneration != packGenerationNow()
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

    // ------------------------------------------------------------------ mood

    /** What the chat model is told about how she feels right now, or null when nothing is needed. */
    @Nullable
    public String buildMoodText() {
        MoodBand band = this.mood.band();
        String text = getPack().moodTexts().get(band.key);
        if (text == null) {
            text = band.defaultText();
        }
        if (text == null || text.isBlank()) {
            return null;
        }
        LivingEntity owner = this.getOwner();
        String ownerName = owner != null ? owner.getName().getString() : "Master";
        return text.replace("{name}", getCharacterName()).replace("{owner}", ownerName);
    }

    private boolean isOwnerNear() {
        LivingEntity owner = this.getOwner();
        return owner != null && this.distanceToSqr(owner) <= 16.0 * 16.0;
    }

    /** Debug tools: change mood directly, with the normal band reaction. Server side. */
    public void debugChangeMood(int delta) {
        reactToMood(this.mood.change(delta));
    }

    public void debugResetMood() {
        reactToMood(this.mood.set(0));
    }

    /** Call after every mood change with how many bands it moved (0 = same band). Server side. */
    private void reactToMood(int bandShift) {
        if (bandShift == 0) {
            return;
        }
        spawnParticles(bandShift > 0 ? ParticleTypes.HEART : ParticleTypes.ANGRY_VILLAGER, 5, 0.3);
        long now = this.level().getGameTime();
        if (now - this.lastMoodWhisper < MOOD_WHISPER_COOLDOWN || !(this.getOwner() instanceof ServerPlayer owner)) {
            return;
        }
        this.lastMoodWhisper = now;
        // e.g. message.neokitsune.mood.cold.down; a fixed line, no language model involved
        String key = "message.neokitsune.mood." + this.mood.band().key + (bandShift > 0 ? ".up" : ".down");
        owner.sendSystemMessage(ChatService.whisperFrom(getCharacterName(), Component.translatable(key)));
    }

    // ----------------------------------------------------------- interaction

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        // The soul gem and debug tools handle the click themselves, so let it through to them
        if (player.getItemInHand(hand).getItem() instanceof KitsuneSoulItem
                || player.getItemInHand(hand).getItem() instanceof com.sevatar.neokitsune.item.DebugMoodItem) {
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
                    Component.literal(getCharacterName())), buf -> {
                List<MemoryEntry> memories = this.memoryStore.snapshot();
                int start = Math.max(0, memories.size() - 40);
                buf.writeVarInt(memories.size() - start);
                for (int i = start; i < memories.size(); i++) {
                    MemoryEntry memory = memories.get(i);
                    buf.writeUtf(memory.type().name(), 32);
                    buf.writeUtf(memory.content(), 512);
                    buf.writeUtf(memory.source(), 64);
                    buf.writeVarInt(memory.importance());
                    buf.writeLong(memory.createdAt());
                    buf.writeLong(memory.lastReinforcedAt());
                    buf.writeVarInt(memory.reinforcementCount());
                }
            });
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
            reactToMood(this.mood.gainFromCare(4, this.level().getGameTime()));
            if (!remainder.isEmpty() && !player.hasInfiniteMaterials() && !player.getInventory().add(remainder)) {
                player.drop(remainder, false);
            }
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    // ---------------------------------------------------------------- health

    // Her size comes from the pack (info.json "scale"), applied as a scale attribute modifier so the
    // hitbox, eye height, shadow and model all follow. The attribute syncs to clients by itself.
    private static final ResourceLocation PACK_SCALE_ID =
            ResourceLocation.fromNamespaceAndPath(com.sevatar.neokitsune.NeoKitsune.MODID, "pack_scale");

    /** Server side. Cheap when nothing changed; picks up renames and pack reloads. */
    private void updatePackScale() {
        AttributeInstance scale = this.getAttribute(Attributes.SCALE);
        if (scale == null) {
            return;
        }
        double wanted = KitsunePack.clampScale(getPack().scale()) - 1.0;
        AttributeModifier current = scale.getModifier(PACK_SCALE_ID);
        if (wanted == 0.0) {
            if (current != null) {
                scale.removeModifier(PACK_SCALE_ID);
            }
        } else if (current == null || current.amount() != wanted) {
            scale.addOrUpdateTransientModifier(
                    new AttributeModifier(PACK_SCALE_ID, wanted, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!this.level().isClientSide && this.isAlive()) {
            updatePackScale();
            TaskScheduler.tick(this);
            reactToMood(this.mood.tick(this::isOwnerNear));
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
            // Arrows and tridents count too: getEntity() is the shooter, not the projectile
            if (source.getEntity() instanceof Player attacker && isOwnedBy(attacker)) {
                reactToMood(this.mood.hurtByOwner(this.level().getGameTime()));
            }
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

    /**
     * An owned Kitsune leaves a Spirit Ofuda holding all of her, inventory and gear included,
     * so nothing else drops. Runs after the death event, so a cancelled death never gets here.
     */
    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        if (this.ownerUUID != null) {
            leaveSpirit(level);
        }
        super.dropAllDeathLoot(level, source);
    }

    private void leaveSpirit(ServerLevel level) {
        // Entity.save refuses passengers
        this.stopRiding();
        this.ejectPassengers();
        if (this.isLeashed()) {
            this.dropLeash(true, true);
        }
        this.setTarget(null);
        CompoundTag tag = new CompoundTag();
        if (!this.save(tag)) {
            return;
        }
        // Everything is in the ofuda now; empty her so the normal drops find nothing
        for (int i = 0; i < this.inventory.getContainerSize(); i++) {
            if (CompanionInventory.isStorage(i)) {
                this.inventory.removeItemNoUpdate(i);
            }
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setItemSlot(slot, ItemStack.EMPTY);
        }

        ItemStack ofuda = SpiritOfudaItem.of(ModEntities.SPIRIT_OFUDA.get(), this, tag);
        net.minecraft.world.entity.item.ItemEntity drop = this.spawnAtLocation(ofuda, 0.5F);
        if (drop != null) {
            drop.setUnlimitedLifetime();
            drop.setInvulnerable(true);
        }
        level.sendParticles(ParticleTypes.SOUL, this.getX(), this.getY(0.5), this.getZ(), 20, 0.3, 0.5, 0.3, 0.02);

        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(this.ownerUUID);
        if (owner != null) {
            BlockPos pos = this.blockPosition();
            owner.sendSystemMessage(ChatService.whisperFrom(getCharacterName(),
                    Component.translatable("message.neokitsune.ofuda.died", pos.getX(), pos.getY(), pos.getZ())));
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

    // ----------------------------------------------------------------- gifts

    /** What happened to an offered gift, for the menu's take-back tracking. */
    public record GiftOutcome(boolean accepted, @Nullable EquipmentSlot equipped, ItemStack replaced) {
        static final GiftOutcome REFUSED = new GiftOutcome(false, null, ItemStack.EMPTY);
        static final GiftOutcome CONSUMED = new GiftOutcome(true, null, ItemStack.EMPTY);
    }

    /** Where she would wear this item, or null if it isn't equipment. */
    @Nullable
    public static EquipmentSlot giftSlotFor(ItemStack stack) {
        EquipmentSlot armor = armorSlotFor(stack);
        if (armor != null) {
            return armor;
        }
        if (stack.canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
            return EquipmentSlot.OFFHAND;
        }
        return GearScore.attackDamage(stack) > 0.0 ? EquipmentSlot.MAINHAND : null;
    }

    /**
     * The owner pressed Give with this stack in the gift slot. Server side.
     * Equipment is worn (and marked as a gift); anything else she likes or dislikes is used up,
     * one item per press. Unwanted items are left in the stack untouched.
     */
    public GiftOutcome receiveGift(ServerPlayer player, ItemStack offered) {
        if (offered.isEmpty() || !isOwnedBy(player)) {
            return GiftOutcome.REFUSED;
        }
        if (offered.getItem() instanceof KitsuneSoulItem
                || offered.has(DataComponents.CONTAINER) || offered.has(DataComponents.BUNDLE_CONTENTS)) {
            giftLine(player, "message.neokitsune.gift.refuse.container");
            return GiftOutcome.REFUSED;
        }
        long now = this.level().getGameTime();
        if (this.giftTracker.onCooldown(now)) {
            giftLine(player, "message.neokitsune.gift.refuse.cooldown");
            return GiftOutcome.REFUSED;
        }

        GiftTier tier = getPack().gifts().tierOf(offered);
        EquipmentSlot slot = giftSlotFor(offered);
        if (slot != null) {
            return giveEquipment(player, offered, slot, tier, now);
        }
        if (tier == null) {
            giftLine(player, "message.neokitsune.gift.refuse.unwanted");
            return GiftOutcome.REFUSED;
        }

        boolean creative = player.hasInfiniteMaterials();
        ItemStack one = creative ? offered.copyWithCount(1) : offered.split(1);
        // Eating can consume/mutate the stack. Keep an untouched snapshot for the gift tracker
        // and relationship memory so the event records the food, not the now-empty "air" stack.
        ItemStack giftRecord = one.copy();
        FoodProperties food = one.getFoodProperties(this);
        if (food != null && !hasHarmfulEffect(food) && tier.delta > 0) {
            ItemStack remainder = food.usingConvertsTo().map(ItemStack::copy).orElse(ItemStack.EMPTY);
            this.eat(this.level(), one, food); // eating sound
            this.heal(2.0F * food.nutrition());
            if (!remainder.isEmpty() && !creative) {
                player.getInventory().placeItemBackInInventory(remainder);
            }
        }
        // Non-equipment gifts are gone for good, so they can't be given and taken back
        applyGift(player, giftRecord, tier, true, now);
        return GiftOutcome.CONSUMED;
    }

    private GiftOutcome giveEquipment(ServerPlayer player, ItemStack offered, EquipmentSlot slot,
                                      @Nullable GiftTier tier, long now) {
        if (tier != null && tier.delta < 0) {
            // She won't wear something she dislikes, but being offered it still stings
            applyGift(player, offered, tier, false, now);
            giftLine(player, "message.neokitsune.gift.refuse.wont_wear");
            return GiftOutcome.REFUSED;
        }
        ItemStack current = this.getItemBySlot(slot);
        if (!current.isEmpty() && GearScore.score(offered, slot) <= GearScore.score(current, slot)) {
            giftLine(player, "message.neokitsune.gift.refuse.better");
            return GiftOutcome.REFUSED;
        }

        ItemStack one = player.hasInfiniteMaterials() ? offered.copyWithCount(1) : offered.split(1);
        GiftMark mark = one.get(ModDataComponents.GIFT);
        // Only a first-time gift earns mood; a taken-back (or re-given) one doesn't
        boolean fresh = mark == null;
        if (fresh) {
            one.set(ModDataComponents.GIFT, new GiftMark(UUID.randomUUID(), player.getUUID(), false));
        }
        ItemStack replaced = current.copy();
        this.setItemSlot(slot, one);
        if (!replaced.isEmpty()) {
            player.getInventory().placeItemBackInInventory(replaced);
        }
        if (fresh) {
            applyGift(player, one, tier != null ? tier : GiftTier.LIKED, true, now);
        } else {
            this.giftTracker.apply(itemId(one), 0, now);
            giftLine(player, "message.neokitsune.gift.regift");
            this.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8F, 1.0F);
        }
        return new GiftOutcome(true, slot, replaced);
    }

    /** Mood change, fixed reaction line, particles, sound and a note for her next chat reply. */
    private void applyGift(ServerPlayer player, ItemStack gift, GiftTier tier, boolean accepted, long now) {
        int delta = this.giftTracker.apply(itemId(gift), tier.delta, now);
        if (accepted) {
            giftLine(player, "message.neokitsune.gift." + tier.key + "." + this.random.nextInt(3));
        }
        switch (tier) {
            case LOVED -> spawnParticles(ParticleTypes.HEART, 7, 0.4);
            case LIKED -> spawnParticles(ParticleTypes.HAPPY_VILLAGER, 6, 0.4);
            case NEUTRAL -> { }
            case DISLIKED -> spawnParticles(ParticleTypes.SMOKE, 6, 0.3);
            case HATED -> spawnParticles(ParticleTypes.ANGRY_VILLAGER, 4, 0.3);
        }
        SoundEvent sound = tier.delta > 0 ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.VILLAGER_NO;
        this.playSound(sound, 1.0F, tier == GiftTier.LOVED ? 1.3F : 1.0F);

        this.memoryStore.rememberRelationshipEvent(player.getName().getString() + " offered you "
                + gift.getHoverName().getString() + (accepted ? " as a gift, and you accepted it."
                : " as a gift, and you refused it."), now);
        addGiftNote(player.getName().getString() + " gave you " + gift.getHoverName().getString()
                + (accepted ? " as a gift" : ", offering it as a gift") + ". You " + tier.feeling + " it"
                + (accepted ? "." : ", so you refused it."));
        if (delta != 0) {
            reactToMood(this.mood.change(delta));
        }
    }

    /** The owner took gifted equipment back without giving anything as good. Called by the menu. */
    public void onGiftTakenBack(ServerPlayer player, int count) {
        if (count <= 0) {
            return;
        }
        giftLine(player, "message.neokitsune.gift.taken_back");
        spawnParticles(ParticleTypes.SMOKE, 5, 0.3);
        // At most two penalties per menu session, so one clumsy rearrangement isn't a disaster
        reactToMood(this.mood.change(-TAKE_BACK_PENALTY * Math.min(count, 2)));
        addGiftNote(player.getName().getString()
                + " just took back equipment they had given you as a gift, and you feel hurt by it.");
    }

    private void addGiftNote(String note) {
        if (this.pendingGiftNotes.size() >= MAX_GIFT_NOTES) {
            this.pendingGiftNotes.remove(0);
        }
        this.pendingGiftNotes.add(note);
    }

    /** Gift notes for the next chat reply, then cleared. Null if there are none. */
    @Nullable
    public String takeGiftNote() {
        if (this.pendingGiftNotes.isEmpty()) {
            return null;
        }
        String note = String.join(" ", this.pendingGiftNotes);
        this.pendingGiftNotes.clear();
        return note;
    }

    private void giftLine(ServerPlayer player, String key) {
        player.sendSystemMessage(ChatService.whisperFrom(getCharacterName(), Component.translatable(key)));
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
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
                TaskScheduler.cancel(this);
                if (refusesOrder(Command.FOLLOW)) {
                    return refusalNote("follow them", ownerName);
                }
                setCommand(Command.FOLLOW);
                return "You have just started following " + ownerName + " wherever they go.";
            }
            case STAY -> {
                TaskScheduler.cancel(this);
                if (refusesOrder(Command.STAY)) {
                    return refusalNote("stay here", ownerName);
                }
                setCommand(Command.STAY);
                return "You have just agreed to stay here and wait for " + ownerName + ".";
            }
            case STOP -> {
                TaskScheduler.cancel(this);
                setCommand(Command.IDLE);
                return "You have just stopped what you were doing and are free to wander.";
            }
            case FARM -> {
                TaskScheduler.start(this, new FarmingTask());
                return "You have started farming nearby crops: harvesting ripe plants and replanting where possible.";
            }
            case WOOD -> {
                TaskScheduler.start(this, new WoodGatheringTask());
                return "You have started gathering wood by chopping nearby natural trees. You need an axe in your main hand.";
            }
            case MINE -> {
                TaskScheduler.start(this, new MiningTask());
                return "You have started mining nearby ores.";
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * Hostile: always refuses. Cold: refuses about a third of the time. Never refuses an order
     * she is already following, and "stop" is never refused.
     */
    private boolean refusesOrder(Command wanted) {
        if (this.command == wanted) {
            return false;
        }
        MoodBand band = this.mood.band();
        return band == MoodBand.HOSTILE || (band == MoodBand.COLD && this.random.nextFloat() < 0.35F);
    }

    private static String refusalNote(String action, String ownerName) {
        return ownerName + " just asked you to " + action
                + ", but you refuse because you are upset with them. Refuse in your own words.";
    }

    /** True if she is now doing what the intent asked for (false if she refused). */
    public boolean followsOrder(Intent intent) {
        return switch (intent) {
            case FOLLOW -> this.command == Command.FOLLOW;
            case STAY -> this.command == Command.STAY;
            case STOP -> this.command == Command.IDLE;
            default -> true;
        };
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
        CompoundTag moodTag = new CompoundTag();
        moodTag.putByte("Value", (byte) this.mood.value());
        moodTag.putByte("Band", (byte) this.mood.band().ordinal());
        moodTag.putLong("GainDayStart", this.mood.gainDayStart());
        moodTag.putByte("GainDayUsed", (byte) this.mood.gainDayUsed());
        tag.put("Mood", moodTag);
        tag.put("Gifts", this.giftTracker.save());
        ListTag memories = new ListTag();
        for (MemoryEntry memory : this.memoryStore.snapshot()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Type", memory.type().name());
            entry.putString("Content", memory.content());
            entry.putString("Source", memory.source());
            entry.putInt("Importance", memory.importance());
            entry.putLong("CreatedAt", memory.createdAt());
            entry.putLong("LastReinforcedAt", memory.lastReinforcedAt());
            entry.putInt("ReinforcementCount", memory.reinforcementCount());
            memories.add(entry);
        }
        tag.put("LongTermMemories", memories);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.ownerUUID = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        this.inventory.load(tag.getList("Inventory", Tag.TAG_COMPOUND), this.registryAccess());
        this.setArmorVisible(!tag.contains("ArmorVisible") || tag.getBoolean("ArmorVisible"));
        this.regenTimer = tag.getInt("RegenTimer");
        if (tag.contains("Mood", Tag.TAG_COMPOUND)) {
            CompoundTag moodTag = tag.getCompound("Mood");
            this.mood.restore(moodTag.getByte("Value"), moodTag.getByte("Band"),
                    moodTag.getLong("GainDayStart"), moodTag.getByte("GainDayUsed"));
        }
        this.giftTracker.load(tag.getCompound("Gifts"));
        List<MemoryEntry> savedMemories = new ArrayList<>();
        if (tag.contains("LongTermMemories", Tag.TAG_LIST)) {
            ListTag memories = tag.getList("LongTermMemories", Tag.TAG_COMPOUND);
            for (int i = 0; i < memories.size(); i++) {
                CompoundTag entry = memories.getCompound(i);
                try {
                    savedMemories.add(new MemoryEntry(
                            MemoryType.valueOf(entry.getString("Type")),
                            entry.getString("Content"),
                            entry.getString("Source"),
                            entry.getInt("Importance"),
                            entry.getLong("CreatedAt"),
                            entry.getLong("LastReinforcedAt"),
                            entry.getInt("ReinforcementCount")));
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed/unknown memory types so one bad entry cannot break entity loading.
                }
            }
        }
        this.memoryStore.restore(savedMemories);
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
