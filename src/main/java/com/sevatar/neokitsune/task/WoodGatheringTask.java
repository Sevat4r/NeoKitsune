package com.sevatar.neokitsune.task;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import com.sevatar.neokitsune.entity.custom.Kitsune;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.BlockTags;

/** Chops one connected tree at a time, using and wearing down the axe in the main hand. */
public final class WoodGatheringTask extends BlockGatherTask {
    private final ArrayDeque<BlockPos> treeLogs = new ArrayDeque<>();
    private boolean treeSelected;

    public WoodGatheringTask() {
        super(10, 64);
    }

    @Override
    protected boolean matches(BlockState state) {
        return state.is(BlockTags.LOGS);
    }

    @Override
    protected String taskName() {
        return "Gathering wood";
    }

    @Override
    protected boolean hasRequiredTool(Kitsune kitsune) {
        return kitsune.getItemBySlot(EquipmentSlot.MAINHAND).getItem() instanceof AxeItem;
    }

    @Override
    protected BlockPos findTarget(Kitsune kitsune, ServerLevel level) {
        while (!treeLogs.isEmpty()) {
            BlockPos next = treeLogs.removeFirst();
            if (level.hasChunkAt(next) && matches(level.getBlockState(next))) {
                return next;
            }
        }
        treeSelected = false;
        BlockPos first = super.findTarget(kitsune, level);
        if (first == null) return null;

        // Snapshot the connected log structure so the companion finishes this tree before
        // looking for another one. The cap prevents huge modded structures from monopolizing it.
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        pending.add(first);
        seen.add(first);
        while (!pending.isEmpty() && seen.size() < 64) {
            BlockPos current = pending.removeFirst();
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = current.relative(direction);
                if (seen.size() >= 64 || !level.hasChunkAt(neighbor) || !matches(level.getBlockState(neighbor))) {
                    continue;
                }
                if (seen.add(neighbor)) pending.addLast(neighbor);
            }
        }
        treeLogs.addAll(seen);
        treeLogs.remove(first);
        treeSelected = true;
        return first;
    }

    @Override
    protected float destroyProgress(Kitsune kitsune, BlockState state, ServerLevel level, BlockPos pos) {
        ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness <= 0.0F) return 1.0F;
        float speed = axe.getDestroySpeed(state);
        boolean correctTool = axe.isCorrectToolForDrops(state);
        float divisor = correctTool ? 30.0F : 100.0F;
        return Math.max(0.001F, speed / hardness / divisor);
    }

    @Override
    protected void onBlockBroken(Kitsune kitsune) {
        ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
        if (!axe.isEmpty()) {
            axe.hurtAndBreak(1, kitsune, EquipmentSlot.MAINHAND);
        }
    }
}