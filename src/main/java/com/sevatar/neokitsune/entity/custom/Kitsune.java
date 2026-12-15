package com.sevatar.neokitsune.entity.custom;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.ai.ChatSession;
import com.sevatar.neokitsune.pack.KitsunePack;
import com.sevatar.neokitsune.pack.PackManager;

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
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class Kitsune extends PathfinderMob implements OwnableEntity {

    @Nullable
    private UUID ownerUUID;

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
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8));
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
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.ownerUUID = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }

    @Override
    public boolean isCustomNameVisible() {
        return true;
    }
}
