package com.sevatar.neokitsune.menu;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.entity.custom.CompanionInventory;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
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
 */
public class CompanionMenu extends AbstractContainerMenu {

    public static final int ROWS = 3;
    public static final int SIZE = CompanionInventory.SIZE;
    public static final int BUTTON_TOGGLE_ARMOR = 0;

    private static final int STAT_HEALTH = 0;      // x10
    private static final int STAT_MAX_HEALTH = 1;  // x10
    private static final int STAT_ARMOR_VISIBLE = 2;
    private static final int STAT_COUNT = 3;

    private final Container container;
    private final ContainerData stats;
    // Only set on the server
    @Nullable
    private final Kitsune kitsune;

    /** Client side: empty container, real contents arrive from the server. */
    public static CompanionMenu client(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf data) {
        return new CompanionMenu(containerId, playerInventory, new SimpleContainer(SIZE),
                new SimpleContainerData(STAT_COUNT), null);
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
        return new CompanionMenu(containerId, playerInventory, kitsune.getInventory(), stats, kitsune);
    }

    private CompanionMenu(int containerId, Inventory playerInventory, Container container,
                          ContainerData stats, @Nullable Kitsune kitsune) {
        super(ModMenus.COMPANION.get(), containerId);
        checkContainerSize(container, SIZE);
        this.container = container;
        this.stats = stats;
        this.kitsune = kitsune;
        container.startOpen(playerInventory.player);

        // Companion grid, same coordinates as a 3-row chest
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < 9; col++) {
                int index = col + row * 9;
                this.addSlot(createSlot(container, index, 8 + col * 18, 18 + row * 18));
            }
        }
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

    // ----------------------------------------------------------- actions

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_TOGGLE_ARMOR && this.kitsune != null) {
            this.kitsune.setArmorVisible(!this.kitsune.isArmorVisible());
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.container.stopOpen(player);
    }

    /** Shift-click: companion -> player; player -> matching armor slot, else storage only. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();

        if (index < SIZE) {
            if (!this.moveItemStackTo(stack, SIZE, this.slots.size(), true)) {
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
