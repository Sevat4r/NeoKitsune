package com.sevatar.neokitsune.task;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;

import com.sevatar.neokitsune.entity.custom.Kitsune;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fells a connected tree when the companion reaches its base log.
 * Logs are removed with normal block loot and axe durability; drops are gathered at the stump.
 */
public final class WoodGatheringTask extends BlockGatherTask {
    private static final int TREE_HORIZONTAL_RADIUS = 8;
    private static final int TREE_HEIGHT = 32;
    private static final int MAX_SCAN_NODES = 4096;
    private static final int MAX_TREE_LOGS = 256;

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

    /**
     * Pick a low log in reach, rather than a nearby branch. This makes the companion
     * approach the trunk and start the felling action at its base.
     */
    @Override
    protected BlockPos findTarget(Kitsune kitsune, ServerLevel level) {
        BlockPos origin = kitsune.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-10, -4, -10), origin.offset(10, 4, 10))) {
            if (!level.hasChunkAt(pos)) continue;
            BlockPos candidate = pos.immutable();
            if (!matches(level.getBlockState(candidate))) continue;
            double distance = kitsune.distanceToSqr(candidate.getX() + 0.5D,
                    candidate.getY() + 0.5D, candidate.getZ() + 0.5D);
            if (best == null || candidate.getY() < best.getY()
                    || (candidate.getY() == best.getY() && distance < bestDistance)) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * Treat logs connected through leaves as one tree. Only the base log needs to be
     * reachable; upper logs are felled as part of the same action and their drops are
     * moved to the stump so the companion does not need to climb after them.
     */
    @Override
    protected boolean breakTarget(Kitsune kitsune, ServerLevel level, BlockPos base) {
        Set<BlockPos> treeLogs = findTreeLogs(level, base);
        if (!treeLogs.contains(base)) treeLogs.add(base);

        ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
        for (BlockPos log : treeLogs) {
            if (!level.hasChunkAt(log) || !matches(level.getBlockState(log))) continue;
            if (level.destroyBlock(log, true, kitsune)) {
                moveDropsToStump(level, log, base);
                axe.hurtAndBreak(1, kitsune, EquipmentSlot.MAINHAND);
                if (kitsune.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) {
                    break;
                }
            }
        }
        return level.getBlockState(base).isAir();
    }

    private Set<BlockPos> findTreeLogs(ServerLevel level, BlockPos base) {
        Set<BlockPos> visited = new LinkedHashSet<>();
        Set<BlockPos> logs = new LinkedHashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(base);
        visited.add(base);

        while (!queue.isEmpty() && visited.size() <= MAX_SCAN_NODES
                && logs.size() < MAX_TREE_LOGS) {
            BlockPos current = queue.removeFirst();
            BlockState state = level.getBlockState(current);
            if (state.is(BlockTags.LOGS)) {
                logs.add(current.immutable());
            } else if (!state.is(BlockTags.LEAVES)) {
                continue;
            }

            // 26-neighbour traversal follows branches separated by leaf blocks.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos next = current.offset(dx, dy, dz);
                        if (Math.abs(next.getX() - base.getX()) > TREE_HORIZONTAL_RADIUS
                                || Math.abs(next.getZ() - base.getZ()) > TREE_HORIZONTAL_RADIUS
                                || next.getY() < base.getY() - 2
                                || next.getY() > base.getY() + TREE_HEIGHT
                                || !level.hasChunkAt(next) || visited.contains(next)) {
                            continue;
                        }
                        BlockState nextState = level.getBlockState(next);
                        if (nextState.is(BlockTags.LOGS) || nextState.is(BlockTags.LEAVES)) {
                            visited.add(next.immutable());
                            queue.addLast(next.immutable());
                        }
                    }
                }
            }
        }
        return logs;
    }

    private void moveDropsToStump(ServerLevel level, BlockPos from, BlockPos stump) {
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(from).inflate(1.25D), ItemEntity::isAlive)) {
            drop.setPos(stump.getX() + 0.5D, stump.getY() + 0.5D, stump.getZ() + 0.5D);
            drop.setDeltaMovement(0.0D, 0.08D, 0.0D);
        }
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

    /** Durability is consumed once per felled log inside breakTarget(). */
    @Override
    protected void onBlockBroken(Kitsune kitsune) {
        // Intentionally empty.
    }
}
