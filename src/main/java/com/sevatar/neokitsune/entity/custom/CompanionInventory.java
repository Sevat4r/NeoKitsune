package com.sevatar.neokitsune.entity.custom;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The companion's 3x9 grid. Six indices are not storage but a view onto its real
 * equipment, so armor protects it and held items render:
 *
 * <pre>
 *  [HEAD ][MAIN ] .  .  .  .  .  .  .
 *  [CHEST][OFF  ] .  .  .  .  .  .  .
 *  [LEGS ][FEET ] .  .  .  .  .  .  .
 * </pre>
 *
 * Everything else is plain storage. Saved by slot index so items stay where they were put.
 */
public class CompanionInventory implements Container {

    public static final int SIZE = 27;

    private final Kitsune owner;
    private final NonNullList<ItemStack> storage = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    public CompanionInventory(Kitsune owner) {
        this.owner = owner;
    }

    /** The equipment slot behind a grid index, or null for a storage index. */
    @Nullable
    public static EquipmentSlot equipmentAt(int index) {
        return switch (index) {
            case 0 -> EquipmentSlot.HEAD;
            case 9 -> EquipmentSlot.CHEST;
            case 18 -> EquipmentSlot.LEGS;
            case 19 -> EquipmentSlot.FEET;
            case 1 -> EquipmentSlot.MAINHAND;
            case 10 -> EquipmentSlot.OFFHAND;
            default -> null;
        };
    }

    public static boolean isStorage(int index) {
        return equipmentAt(index) == null;
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < SIZE; i++) {
            if (!getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int index) {
        EquipmentSlot slot = equipmentAt(index);
        return slot != null ? this.owner.getItemBySlot(slot) : this.storage.get(index);
    }

    @Override
    public ItemStack removeItem(int index, int count) {
        ItemStack current = getItem(index);
        if (current.isEmpty() || count <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = current.split(count);
        if (current.isEmpty()) {
            setItem(index, ItemStack.EMPTY);
        } else {
            setChanged();
        }
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int index) {
        ItemStack current = getItem(index);
        setItem(index, ItemStack.EMPTY);
        return current;
    }

    @Override
    public void setItem(int index, ItemStack stack) {
        EquipmentSlot slot = equipmentAt(index);
        if (slot != null) {
            this.owner.setItemSlot(slot, stack);
        } else {
            this.storage.set(index, stack);
        }
        setChanged();
    }

    /** Puts a stack into storage slots only (never equipment). Returns what didn't fit. */
    public ItemStack addToStorage(ItemStack stack) {
        ItemStack rest = stack.copy();
        for (int i = 0; i < SIZE && !rest.isEmpty(); i++) {
            ItemStack existing = this.storage.get(i);
            if (isStorage(i) && !existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, rest)) {
                int move = Math.min(rest.getCount(), existing.getMaxStackSize() - existing.getCount());
                if (move > 0) {
                    existing.grow(move);
                    rest.shrink(move);
                }
            }
        }
        for (int i = 0; i < SIZE && !rest.isEmpty(); i++) {
            if (isStorage(i) && this.storage.get(i).isEmpty()) {
                this.storage.set(i, rest);
                rest = ItemStack.EMPTY;
            }
        }
        setChanged();
        return rest;
    }

    @Override
    public void setChanged() {
        // Saved with the entity; nothing else to notify
    }

    @Override
    public boolean stillValid(Player player) {
        return this.owner.isAlive() && !this.owner.isRemoved()
                && this.owner.isOwnedBy(player) && player.distanceToSqr(this.owner) <= 8.0 * 8.0;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < SIZE; i++) {
            setItem(i, ItemStack.EMPTY);
        }
    }

    // Storage only: equipment is already saved by Mob as ArmorItems/HandItems
    public ListTag save(HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = this.storage.get(i);
            if (isStorage(i) && !stack.isEmpty()) {
                CompoundTag entry = new CompoundTag();
                entry.putByte("Slot", (byte) i);
                list.add(stack.save(registries, entry));
            }
        }
        return list;
    }

    public void load(ListTag list, HolderLookup.Provider registries) {
        for (int i = 0; i < SIZE; i++) {
            this.storage.set(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int index = entry.getByte("Slot") & 255;
            if (index < SIZE && isStorage(index)) {
                ItemStack.parse(registries, entry).ifPresent(stack -> this.storage.set(index, stack));
            } else if (!entry.contains("Slot")) {
                // Saves from 0.2.0 dev builds had no slot index
                ItemStack.parse(registries, entry).ifPresent(this::addToStorage);
            }
        }
    }
}
