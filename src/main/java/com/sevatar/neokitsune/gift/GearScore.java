package com.sevatar.neokitsune.gift;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * How good a piece of equipment is in a slot, read from its attribute modifiers
 * (armor + toughness, or attack damage), so modded gear works too. Enchantment levels
 * are a small tiebreaker. An empty slot scores -1, below any real item.
 */
public final class GearScore {

    private static final double PER_ENCHANT_LEVEL = 0.25;

    private GearScore() {
    }

    public static double score(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) {
            return -1.0;
        }
        double[] total = {0.0};
        stack.forEachModifier(slot, (attribute, modifier) -> {
            if (modifier.operation() == AttributeModifier.Operation.ADD_VALUE && counts(attribute)) {
                total[0] += modifier.amount();
            }
        });
        int levels = 0;
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : stack.getEnchantments().entrySet()) {
            levels += entry.getIntValue();
        }
        return total[0] + PER_ENCHANT_LEVEL * levels;
    }

    /** Main-hand attack damage only: tells weapons and tools apart from other items. */
    public static double attackDamage(ItemStack stack) {
        double[] total = {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (modifier.operation() == AttributeModifier.Operation.ADD_VALUE
                    && attribute.value() == Attributes.ATTACK_DAMAGE.value()) {
                total[0] += modifier.amount();
            }
        });
        return total[0];
    }

    private static boolean counts(Holder<Attribute> attribute) {
        Attribute a = attribute.value();
        return a == Attributes.ARMOR.value()
                || a == Attributes.ARMOR_TOUGHNESS.value()
                || a == Attributes.ATTACK_DAMAGE.value();
    }
}
