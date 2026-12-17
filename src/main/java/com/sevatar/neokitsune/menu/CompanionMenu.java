package com.sevatar.neokitsune.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.ai.ChatService;
import com.sevatar.neokitsune.ai.Intent;
import com.sevatar.neokitsune.gift.GearScore;
import com.sevatar.neokitsune.gift.GiftMark;
import com.sevatar.neokitsune.item.ModDataComponents;
import com.sevatar.neokitsune.mood.MoodBand;
import com.sevatar.neokitsune.memory.MemoryEntry;
import com.sevatar.neokitsune.memory.MemoryType;
import com.sevatar.neokitsune.task.TaskScheduler;
import com.sevatar.neokitsune.task.FarmingTask;
import com.sevatar.neokitsune.task.WoodGatheringTask;
import com.sevatar.neokitsune.task.MiningTask;

import com.sevatar.neokitsune.entity.custom.CompanionInventory;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.mojang.datafixers.util.Pair;

/**
 * The companion's 3x9 grid (same layout as a chest) with six equipment slots, plus live
 * health and armor-visibility numbers synced through data slots.
 *
 * A side panel holds the gift slot and its Give button. The gift slot belongs to the menu, not to
 * her: nothing happens until Give is pressed, and whatever is left in it goes back on close.
 *
 * Slot order: grid 0-26, gift 27, player inventory 28-54, hotbar 55-63.
 */
public class CompanionMenu extends AbstractContainerMenu {

    public static final int ROWS = 3;
    public static final int SIZE = CompanionInventory.SIZE;
    public static final int BUTTON_TOGGLE_ARMOR = 0;
    public static final int BUTTON_GIVE = 1;
    public static final int BUTTON_FOLLOW = 2;
    public static final int BUTTON_STAY = 3;
    public static final int BUTTON_STOP = 4;
    public static final int BUTTON_FARM = 5;
    public static final int BUTTON_GATHER_WOOD = 7;
    public static final int BUTTON_MINE = 8;

    public static final int GIFT_SLOT = SIZE;
    private static final int PLAYER_START = GIFT_SLOT + 1;
    /** Side panel to the right of the chest-sized area, in screen coordinates relative to the GUI. */
    public static final int CHEST_WIDTH = 176;
    public static final int PANEL_X = CHEST_WIDTH + 2;
    public static final int PANEL_WIDTH = 46;
    /** Task controls sit left of Orders; the gift panel remains above Orders. */
    public static final int TASK_PANEL_X = PANEL_X;
    public static final int ORDER_PANEL_X = PANEL_X + PANEL_WIDTH + 2;
    public static final int GIFT_PANEL_X = TASK_PANEL_X;
    public static final int PANEL_HEIGHT = 62;
    /** Second panel under the gift panel, holding the Follow / Stay / Stop buttons. */
    public static final int ORDER_PANEL_Y = PANEL_HEIGHT + 2;
    public static final int ORDER_PANEL_HEIGHT = 69;
    public static final int TASK_PANEL_Y = ORDER_PANEL_Y;
    public static final int TASK_PANEL_HEIGHT = ORDER_PANEL_HEIGHT;
    public static final int GIFT_SLOT_X = GIFT_PANEL_X + (PANEL_WIDTH - 16) / 2;
    public static final int GIFT_SLOT_Y = 20;

    private static final int STAT_HEALTH = 0;      // x10
    private static final int STAT_MAX_HEALTH = 1;  // x10
    private static final int STAT_ARMOR_VISIBLE = 2;
    private static final int STAT_MOOD_BAND = 3;   // MoodBand ordinal; the raw value stays server side
    private static final int STAT_COMMAND = 4;     // Kitsune.Command ordinal (IDLE = 0, so unsynced reads as idle)
    private static final int STAT_COUNT = 5;

    private final Container container;
    private final ContainerData stats;
    // Only set on the server
    @Nullable
    private final Kitsune kitsune;
    private final Container giftContainer = new SimpleContainer(1);
    private final List<MemoryEntry> memories;

    /** Gifted equipment she wore when the menu opened (or got through Give), server side. */
    private record WornGift(EquipmentSlot slot, UUID id, double score) {
    }

    private final List<WornGift> wornGifts = new ArrayList<>();

    /** Client side: empty container, real contents arrive from the server. */
    public static CompanionMenu client(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf data) {
        List<MemoryEntry> memories = new ArrayList<>();
        int count = data.readVarInt();
        for (int i = 0; i < count; i++) {
            try {
                MemoryType type = MemoryType.valueOf(data.readUtf(32));
                String content = data.readUtf(512);
                String source = data.readUtf(64);
                int importance = data.readVarInt();
                long createdAt = data.readLong();
                long reinforcedAt = data.readLong();
                int reinforcements = data.readVarInt();
                memories.add(new MemoryEntry(type, content, source, importance,
                        createdAt, reinforcedAt, reinforcements));
            } catch (IllegalArgumentException ignored) {
                // Invalid memory records are skipped without preventing the inventory from opening.
            }
        }
        return new CompanionMenu(containerId, playerInventory, new SimpleContainer(SIZE),
                new SimpleContainerData(STAT_COUNT), null, memories);
    }

    /** Server side: backed by the companion's own inventory and equipment. */
    public static CompanionMenu server(int containerId, Inventory playerInventory, Kitsune kitsune) {
        ContainerData stats = new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case STAT_HEALTH -> Math.round(kitsune.getHealth() * 10.0F);
                    case STAT_MAX_HEALTH -> Math.round(kitsune.getMaxHealth() * 10.0F);
                    case STAT_ARMOR_VISIBLE -> kitsune.isArmorVisible() ? 1 : 0;
                    // Stored relative to NEUTRAL, so the unsynced default 0 reads as neutral
                    case STAT_MOOD_BAND -> kitsune.getMood().band().ordinal() - MoodBand.NEUTRAL.ordinal();
                    case STAT_COMMAND -> kitsune.getCommand().ordinal();
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                // read-only
            }

            @Override
            public int getCount() {
                return STAT_COUNT;
            }
        };
        return new CompanionMenu(containerId, playerInventory, kitsune.getInventory(), stats, kitsune,
                kitsune.getMemoryStore().snapshot());
    }

    private CompanionMenu(int containerId, Inventory playerInventory, Container container,
                          ContainerData stats, @Nullable Kitsune kitsune, List<MemoryEntry> memories) {
        super(ModMenus.COMPANION.get(), containerId);
        checkContainerSize(container, SIZE);
        this.container = container;
        this.stats = stats;
        this.kitsune = kitsune;
        this.memories = List.copyOf(memories);
        container.startOpen(playerInventory.player);

        // Companion grid, same coordinates as a 3-row chest
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < 9; col++) {
                int index = col + row * 9;
                this.addSlot(createSlot(container, index, 8 + col * 18, 18 + row * 18));
            }
        }
        // Gift slot in the side panel (index 27)
        this.addSlot(new GiftSlot(this.giftContainer, 0, GIFT_SLOT_X, GIFT_SLOT_Y));
        // Player inventory and hotbar
        int offset = (ROWS - 4) * 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + offset));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 161 + offset));
        }

        this.addDataSlots(stats);

        if (kitsune != null) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                rememberGift(slot, kitsune.getItemBySlot(slot));
            }
        }
    }

    private void rememberGift(EquipmentSlot slot, ItemStack stack) {
        GiftMark mark = stack.get(ModDataComponents.GIFT);
        if (mark != null && !mark.revoked()) {
            this.wornGifts.add(new WornGift(slot, mark.id(), GearScore.score(stack, slot)));
        }
    }

    /** Holds the item offered as a gift until Give is pressed. */
    public static class GiftSlot extends Slot {
        GiftSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }
    }

    public List<MemoryEntry> getMemories() {
        return this.memories;
    }

    public ItemStack getGiftItem() {
        return this.giftContainer.getItem(0);
    }

    private static Slot createSlot(Container container, int index, int x, int y) {
        EquipmentSlot equipment = CompanionInventory.equipmentAt(index);
        if (equipment == null) {
            return new Slot(container, index, x, y);
        }
        return new EquipmentGridSlot(container, index, x, y, equipment);
    }

    /** One item, armor only where armor belongs, with the vanilla empty-slot icon. */
    private static class EquipmentGridSlot extends Slot {
        private final EquipmentSlot equipment;

        EquipmentGridSlot(Container container, int index, int x, int y, EquipmentSlot equipment) {
            super(container, index, x, y);
            this.equipment = equipment;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (this.equipment.isArmor()) {
                // Client menus have no entity, so check the item's own slot instead of canEquip
                return Kitsune.armorSlotFor(stack) == this.equipment;
            }
            return true;
        }

        @Override
        public int getMaxStackSize() {
            return this.equipment.isArmor() ? 1 : super.getMaxStackSize();
        }

        @Override
        public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            ResourceLocation icon = switch (this.equipment) {
                case HEAD -> InventoryMenu.EMPTY_ARMOR_SLOT_HELMET;
                case CHEST -> InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE;
                case LEGS -> InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS;
                case FEET -> InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS;
                case OFFHAND -> InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
                default -> null;
            };
            return icon != null ? Pair.of(InventoryMenu.BLOCK_ATLAS, icon) : super.getNoItemIcon();
        }
    }

    // ------------------------------------------------------------- stats

    public float getHealth() {
        return this.stats.get(STAT_HEALTH) / 10.0F;
    }

    public float getMaxHealth() {
        return this.stats.get(STAT_MAX_HEALTH) / 10.0F;
    }

    public boolean isArmorVisible() {
        return this.stats.get(STAT_ARMOR_VISIBLE) != 0;
    }

    /** Her current mood band, synced from the server (NEUTRAL until the first sync). */
    public MoodBand getMoodBand() {
        MoodBand[] bands = MoodBand.values();
        int ordinal = this.stats.get(STAT_MOOD_BAND) + MoodBand.NEUTRAL.ordinal();
        return ordinal >= 0 && ordinal < bands.length ? bands[ordinal] : MoodBand.NEUTRAL;
    }

    /** Her current standing order, synced from the server (IDLE until the first sync). */
    public Kitsune.Command getCommand() {
        Kitsune.Command[] commands = Kitsune.Command.values();
        int ordinal = this.stats.get(STAT_COMMAND);
        return ordinal >= 0 && ordinal < commands.length ? commands[ordinal] : Kitsune.Command.IDLE;
    }

    // ----------------------------------------------------------- actions

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_TOGGLE_ARMOR && this.kitsune != null) {
            this.kitsune.setArmorVisible(!this.kitsune.isArmorVisible());
            return true;
        }
        if (id == BUTTON_STOP && this.kitsune != null
                && player instanceof ServerPlayer stopper && this.kitsune.isOwnedBy(stopper)) {
            // Stop is an immediate task cancellation, independent of the current follow/stay order.
            TaskScheduler.cancel(this.kitsune);
            this.kitsune.getNavigation().stop();
            giveOrder(stopper, Intent.STOP);
            return true;
        }
        if (this.kitsune != null && player instanceof ServerPlayer orderer) {
            Intent order = switch (id) {
                case BUTTON_FOLLOW -> Intent.FOLLOW;
                case BUTTON_STAY -> Intent.STAY;
                default -> null;
            };
            if (order != null) {
                giveOrder(orderer, order);
                return true;
            }
        }
        if (this.kitsune != null && player instanceof ServerPlayer taskPlayer
                && this.kitsune.isOwnedBy(taskPlayer)) {
            com.sevatar.neokitsune.task.CompanionTask task = switch (id) {
                case BUTTON_FARM -> new FarmingTask();
                case BUTTON_GATHER_WOOD -> new WoodGatheringTask();
                case BUTTON_MINE -> new MiningTask();
                default -> null;
            };
            if (task != null) {
                if (TaskScheduler.start(this.kitsune, task)) {
                    taskPlayer.sendSystemMessage(Component.translatable(
                            "message.neokitsune.task.started", task.displayName())
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
                return true;
            }
        }
        if (id == BUTTON_GIVE && this.kitsune != null && player instanceof ServerPlayer serverPlayer) {
            ItemStack offered = this.giftContainer.getItem(0);
            if (offered.isEmpty()) {
                return false;
            }
            Kitsune.GiftOutcome outcome = this.kitsune.receiveGift(serverPlayer, offered);
            if (outcome.equipped() != null) {
                // Swapping old gear out through Give is never a take-back
                GiftMark replaced = outcome.replaced().get(ModDataComponents.GIFT);
                if (replaced != null) {
                    this.wornGifts.removeIf(g -> g.id().equals(replaced.id()));
                }
                rememberGift(outcome.equipped(), this.kitsune.getItemBySlot(outcome.equipped()));
            }
            this.giftContainer.setItem(0, offered.isEmpty() ? ItemStack.EMPTY : offered);
            return true;
        }
        return false;
    }

    /**
     * An order from a button, same rules as one given in chat (so her mood still applies), but with
     * fixed lines instead of a language model reply. Owner only.
     */
    private void giveOrder(ServerPlayer player, Intent order) {
        Kitsune k = this.kitsune;
        if (k == null || k.isRemoved() || !k.isOwnedBy(player)) {
            return;
        }
        String name = k.getCharacterName();
        String orderKey = order.name().toLowerCase(Locale.ROOT);
        if (order == Intent.STOP) {
            TaskScheduler.cancel(k);
        }
        if (k.followsOrder(order)) {
            player.sendSystemMessage(Component.translatable("message.neokitsune.order.already", name)
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        k.applyIntent(order, player);
        if (k.followsOrder(order)) {
            // Same status lines as group orders in chat
            player.sendSystemMessage(Component.translatable("message.neokitsune.group." + orderKey, name)
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        } else {
            // She refused because of her mood: a fixed line in her voice
            String key = "message.neokitsune.order.refuse." + orderKey + "." + k.getRandom().nextInt(2);
            player.sendSystemMessage(ChatService.whisperFrom(name, Component.translatable(key)));
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return this.container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.container.stopOpen(player);
        // Anything left in the gift slot goes back to the player
        this.clearContainer(player, this.giftContainer);
        if (this.kitsune != null && player instanceof ServerPlayer serverPlayer) {
            checkTakeBacks(serverPlayer, this.kitsune);
        }
    }

    /**
     * A gift she wore is a take-back if it is nowhere on her anymore and the slot it was in
     * now holds nothing as good. Only the GUI can cause this; death drops and the soul gem can't.
     */
    private void checkTakeBacks(ServerPlayer player, Kitsune kitsune) {
        int takenBack = 0;
        for (WornGift gift : this.wornGifts) {
            if (hasGift(kitsune.getInventory(), gift.id())) {
                continue;
            }
            if (GearScore.score(kitsune.getItemBySlot(gift.slot()), gift.slot()) >= gift.score()) {
                continue;
            }
            takenBack++;
            revokeIn(player.getInventory(), gift.id());
        }
        this.wornGifts.clear();
        kitsune.onGiftTakenBack(player, takenBack);
    }

    private static boolean hasGift(Container container, UUID id) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            GiftMark mark = container.getItem(i).get(ModDataComponents.GIFT);
            if (mark != null && mark.id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Marks the taken-back item, so its tooltip says so and giving it again earns nothing. */
    private static void revokeIn(Container container, UUID id) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            GiftMark mark = stack.get(ModDataComponents.GIFT);
            if (mark != null && mark.id().equals(id)) {
                stack.set(ModDataComponents.GIFT, mark.revoke());
                return;
            }
        }
    }

    /** Shift-click: companion or gift slot -> player; player -> matching armor slot, else storage only. Never into the gift slot. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();

        if (index < PLAYER_START) {
            if (!this.moveItemStackTo(stack, PLAYER_START, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = false;
            EquipmentSlot armor = Kitsune.armorSlotFor(stack);
            if (armor != null) {
                int target = armorIndex(armor);
                moved = this.moveItemStackTo(stack, target, target + 1, false);
            }
            // Storage is columns 3-9 of each row: 2-8, 11-17, 20-26
            moved |= this.moveItemStackTo(stack, 2, 9, false);
            moved |= this.moveItemStackTo(stack, 11, 18, false);
            moved |= this.moveItemStackTo(stack, 20, 27, false);
            if (!moved) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    private static int armorIndex(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 0;
            case CHEST -> 9;
            case LEGS -> 18;
            default -> 19;
        };
    }
}
