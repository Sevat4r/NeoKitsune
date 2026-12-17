package com.sevatar.neokitsune.task;

import java.util.HashSet;
import java.util.Set;

import com.sevatar.neokitsune.entity.custom.Kitsune;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Gathers logs from one local tree area at a time with the main-hand axe. */
public final class WoodGatheringTask extends BlockGatherTask {
    private final Set<BlockPos> skipped = new HashSet<>();
    private BlockPos treeOrigin;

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
        if (treeOrigin == null || !hasRemainingLogs(level)) {
            treeOrigin = findNextUnskippedLog(kitsune, level);
            if (treeOrigin == null) return null;
        }

        // Scan the whole canopy-sized volume, not just face-connected logs. This catches
        // branches separated by leaves and logs with small generation gaps.
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                treeOrigin.offset(-6, -2, -6), treeOrigin.offset(6, 14, 6))) {
            if (!level.hasChunkAt(pos)) continue;
            BlockPos candidate = pos.immutable();
            if (skipped.contains(candidate) || !matches(level.getBlockState(candidate))) continue;
            double distance = kitsune.distanceToSqr(candidate.getX() + 0.5D,
                    candidate.getY() + 0.5D, candidate.getZ() + 0.5D);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        if (best == null) {
            treeOrigin = null;
        }
        return best;
    }


    private BlockPos findNextUnskippedLog(Kitsune kitsune, ServerLevel level) {
        BlockPos origin = kitsune.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-10, -4, -10), origin.offset(10, 4, 10))) {
            if (!level.hasChunkAt(pos)) continue;
            BlockPos candidate = pos.immutable();
            if (skipped.contains(candidate) || !matches(level.getBlockState(candidate))) continue;
            double distance = kitsune.distanceToSqr(candidate.getX() + 0.5D,
                    candidate.getY() + 0.5D, candidate.getZ() + 0.5D);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private boolean hasRemainingLogs(ServerLevel level) {
        if (treeOrigin == null) return false;
        for (BlockPos pos : BlockPos.betweenClosed(
                treeOrigin.offset(-6, -2, -6), treeOrigin.offset(6, 14, 6))) {
            if (level.hasChunkAt(pos) && matches(level.getBlockState(pos))
                    && !skipped.contains(pos.immutable())) return true;
        }
        return false;
    }

    @Override
    protected void onTargetUnreachable(Kitsune kitsune, ServerLevel level, BlockPos target) {
        // Clear a nearby leaf layer with the equipped axe, then retry the same log.
        for (BlockPos pos : BlockPos.betweenClosed(
                target.offset(-1, -1, -1), target.offset(1, 1, 1))) {
            BlockPos leaf = pos.immutable();
            if (!level.hasChunkAt(leaf) || !level.getBlockState(leaf).is(BlockTags.LEAVES)) continue;
            if (kitsune.distanceToSqr(leaf.getX() + 0.5D, leaf.getY() + 0.5D,
                    leaf.getZ() + 0.5D) > 20.25D) continue;
            if (level.destroyBlock(leaf, true, kitsune)) {
                ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
                if (!axe.isEmpty()) axe.hurtAndBreak(1, kitsune, EquipmentSlot.MAINHAND);
                return;
            }
        }
        // If no reachable leaf can be cleared, skip this log rather than freezing the task.
        skipped.add(target.immutable());
    }

    @Override
    protected float destroyProgress(Kitsune kitsune, BlockState state, ServerLevel level, BlockPos pos) {
        ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness <= 0.0F) return 1.0F;
        float speed = axe.getDestroySpeed(state);
        boolean correctTool = axe.isCorrectToolForDrops(state);
        return Math.max(0.001F, speed / hardness / (correctTool ? 30.0F : 100.0F));
    }

    @Override
    protected void onBlockBroken(Kitsune kitsune) {
        ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
        if (!axe.isEmpty()) axe.hurtAndBreak(1, kitsune, EquipmentSlot.MAINHAND);
    }
}