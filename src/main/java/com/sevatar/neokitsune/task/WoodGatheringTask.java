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
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fells a naturally shaped tree when the companion reaches its base log.
 * Conservative checks are used to avoid treating log-built structures as trees.
 */
public final class WoodGatheringTask extends BlockGatherTask {
    private static final int TREE_HORIZONTAL_RADIUS = 8;
    private static final int TREE_HEIGHT = 32;
    private static final int MAX_SCAN_NODES = 4096;
    private static final int MAX_TREE_LOGS = 256;
    private static final int MIN_TRUNK_HEIGHT = 3;
    private static final int MIN_NATURAL_LEAVES = 8;

    private final Set<BlockPos> rejectedCandidates = new LinkedHashSet<>();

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
     * Find a plausible tree base in reach. Candidate logs that fail the natural-tree
     * checks are ignored for the rest of this task instead of being repeatedly retried.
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
            if (rejectedCandidates.contains(candidate) || !matches(level.getBlockState(candidate))) continue;

            TreeScan scan = scanTree(level, candidate);
            if (scan == null) {
                rejectedCandidates.add(candidate);
                continue;
            }

            BlockPos base = scan.base();
            double distance = kitsune.distanceToSqr(base.getX() + 0.5D,
                    base.getY() + 0.5D, base.getZ() + 0.5D);
            if (best == null || base.getY() < best.getY()
                    || (base.getY() == best.getY() && distance < bestDistance)) {
                best = base;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * The companion only breaks the base log. The rest of the validated tree is
     * removed as one felling operation, regardless of whether its upper logs are reachable.
     */
    @Override
    protected boolean breakTarget(Kitsune kitsune, ServerLevel level, BlockPos base) {
        TreeScan scan = scanTree(level, base);
        if (scan == null || !scan.base().equals(base)) {
            rejectedCandidates.add(base.immutable());
            return false;
        }

        ItemStack axe = kitsune.getItemBySlot(EquipmentSlot.MAINHAND);
        for (BlockPos log : scan.logs()) {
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

    /**
     * A valid tree must have:
     * - a base log resting on a dirt-like block;
     * - a vertical trunk of at least three logs;
     * - a canopy of naturally generated (non-persistent) leaves above the trunk.
     *
     * Traversal follows logs and non-persistent leaves only. Player-placed leaf blocks
     * are intentionally not used to connect a structure to a nearby natural tree.
     */
    private TreeScan scanTree(ServerLevel level, BlockPos start) {
        Set<BlockPos> visited = new LinkedHashSet<>();
        Set<BlockPos> logs = new LinkedHashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        visited.add(start);

        while (!queue.isEmpty() && visited.size() <= MAX_SCAN_NODES
                && logs.size() < MAX_TREE_LOGS) {
            BlockPos current = queue.removeFirst();
            BlockState state = level.getBlockState(current);
            if (state.is(BlockTags.LOGS)) {
                logs.add(current.immutable());
            } else if (!isNaturalLeaf(state)) {
                continue;
            }

            // Follow logs through naturally generated foliage, including diagonal branch gaps.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos next = current.offset(dx, dy, dz);
                        if (Math.abs(next.getX() - start.getX()) > TREE_HORIZONTAL_RADIUS
                                || Math.abs(next.getZ() - start.getZ()) > TREE_HORIZONTAL_RADIUS
                                || next.getY() < start.getY() - 2
                                || next.getY() > start.getY() + TREE_HEIGHT
                                || !level.hasChunkAt(next) || visited.contains(next)) {
                            continue;
                        }
                        BlockState nextState = level.getBlockState(next);
                        if (nextState.is(BlockTags.LOGS) || isNaturalLeaf(nextState)) {
                            visited.add(next.immutable());
                            queue.addLast(next.immutable());
                        }
                    }
                }
            }
        }

        if (logs.isEmpty() || visited.size() > MAX_SCAN_NODES || logs.size() >= MAX_TREE_LOGS) {
            return null; // Ambiguous or unusually large cluster: fail closed.
        }

        BlockPos base = logs.stream()
                .min((a, b) -> Integer.compare(a.getY(), b.getY()))
                .orElse(start);

        if (!level.hasChunkAt(base.below())
                || !level.getBlockState(base.below()).is(BlockTags.DIRT)) {
            return null;
        }

        int trunkHeight = 1;
        for (int y = base.getY() + 1; y <= base.getY() + TREE_HEIGHT; y++) {
            if (!logs.contains(new BlockPos(base.getX(), y, base.getZ()))) break;
            trunkHeight++;
        }
        if (trunkHeight < MIN_TRUNK_HEIGHT) return null;

        int naturalLeaves = 0;
        int leavesAboveTrunk = 0;
        for (BlockPos pos : visited) {
            BlockState state = level.getBlockState(pos);
            if (isNaturalLeaf(state)) {
                naturalLeaves++;
                if (pos.getY() >= base.getY() + trunkHeight - 1) leavesAboveTrunk++;
            }
        }
        if (naturalLeaves < MIN_NATURAL_LEAVES
                || leavesAboveTrunk < MIN_NATURAL_LEAVES / 2) {
            return null;
        }

        return new TreeScan(base, logs);
    }

    private static boolean isNaturalLeaf(BlockState state) {
        return state.is(BlockTags.LEAVES)
                && state.hasProperty(LeavesBlock.PERSISTENT)
                && !state.getValue(LeavesBlock.PERSISTENT);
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

    private record TreeScan(BlockPos base, Set<BlockPos> logs) {}
}
