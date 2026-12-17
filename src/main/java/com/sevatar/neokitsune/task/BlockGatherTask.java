package com.sevatar.neokitsune.task;

import java.util.List;

import com.sevatar.neokitsune.entity.custom.Kitsune;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Shared walk-to-reach, progressive breaking, and nearby drop collection for gather tasks. */
public abstract class BlockGatherTask extends CompanionTask {
    private final int radius;
    private final int targetCount;
    private BlockPos target;
    private float progress;
    private int completed;
    private int cooldown;
    private int navigationStallTicks;
    private double lastDistance = Double.MAX_VALUE;

    protected BlockGatherTask(int radius, int targetCount) {
        this.radius = radius;
        this.targetCount = targetCount;
    }

    protected abstract boolean matches(BlockState state);
    protected abstract String taskName();

    @Override
    public final String displayName() {
        return taskName();
    }

    @Override
    protected final void runTick(Kitsune kitsune) {
        if (!(kitsune.level() instanceof ServerLevel level)) {
            finish();
            return;
        }
        if (!hasRequiredTool(kitsune)) {
            clearBreakingProgress(kitsune, level);
            kitsune.getNavigation().stop();
            finish();
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (completed >= targetCount) {
            finish();
            return;
        }
        if (target == null || !level.hasChunkAt(target) || !matches(level.getBlockState(target))) {
            clearBreakingProgress(kitsune, level);
            chooseNextTarget(kitsune, level);
            if (target == null) {
                finish();
                return;
            }
        }

        double dx = target.getX() + 0.5D - kitsune.getX();
        double dy = target.getY() + 0.5D - kitsune.getY();
        double dz = target.getZ() + 0.5D - kitsune.getZ();
        double distanceSqr = dx * dx + dy * dy + dz * dz;
        kitsune.getLookControl().setLookAt(target.getX() + 0.5D, target.getY() + 0.5D,
                target.getZ() + 0.5D, 30.0F, 30.0F);

        if (distanceSqr > 20.25D) {
            if (distanceSqr < lastDistance - 0.04D) {
                navigationStallTicks = 0;
                lastDistance = distanceSqr;
            } else {
                navigationStallTicks++;
            }
            if (navigationStallTicks >= 100) {
                BlockPos failed = target;
                clearBreakingProgress(kitsune, level);
                target = null;
                progress = 0.0F;
                resetNavigationTracking();
                onTargetUnreachable(kitsune, level, failed);
                cooldown = 2;
                return;
            }
            if (kitsune.getNavigation().isDone()) {
                kitsune.getNavigation().moveTo(target.getX() + 0.5D, target.getY(),
                        target.getZ() + 0.5D, 1.0D);
            }
            return;
        }

        resetNavigationTracking();
        kitsune.getNavigation().stop();
        BlockState state = level.getBlockState(target);
        if (state.isAir() || !matches(state) || state.getDestroySpeed(level, target) < 0.0F) {
            clearBreakingProgress(kitsune, level);
            target = null;
            progress = 0.0F;
            return;
        }

        progress += destroyProgress(kitsune, state, level, target);
        level.destroyBlockProgress(kitsune.getId(), target, Math.min(9, (int) (progress * 10.0F)));
        if (progress >= 1.0F) {
            BlockPos broken = target;
            level.destroyBlockProgress(kitsune.getId(), broken, -1);
            if (breakTarget(kitsune, level, broken)) {
                completed++;
                onBlockBroken(kitsune);
                collectDrops(kitsune, level, broken);
            }
            target = null;
            progress = 0.0F;
            cooldown = 5;
        }
    }

    private void clearBreakingProgress(Kitsune kitsune, ServerLevel level) {
        if (target != null && level.hasChunkAt(target)) {
            level.destroyBlockProgress(kitsune.getId(), target, -1);
        }
    }

    private void chooseNextTarget(Kitsune kitsune, ServerLevel level) {
        target = findTarget(kitsune, level);
        progress = 0.0F;
        resetNavigationTracking();
    }

    private void resetNavigationTracking() {
        navigationStallTicks = 0;
        lastDistance = Double.MAX_VALUE;
    }

    protected void onTargetUnreachable(Kitsune kitsune, ServerLevel level, BlockPos target) {}

    protected boolean hasRequiredTool(Kitsune kitsune) {
        return true;
    }

    protected float destroyProgress(Kitsune kitsune, BlockState state, ServerLevel level, BlockPos pos) {
        float hardness = state.getDestroySpeed(level, pos);
        return hardness <= 0.0F ? 1.0F : Math.max(0.001F, 1.0F / (hardness * 30.0F));
    }

    protected void onBlockBroken(Kitsune kitsune) {}

    /** Override for compound actions such as felling an entire tree from its base log. */
    protected boolean breakTarget(Kitsune kitsune, ServerLevel level, BlockPos target) {
        return level.destroyBlock(target, true, kitsune);
    }

    protected BlockPos findTarget(Kitsune kitsune, ServerLevel level) {
        BlockPos origin = kitsune.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                origin.offset(-radius, -4, -radius), origin.offset(radius, 4, radius))) {
            if (!level.hasChunkAt(pos)) continue;
            BlockPos immutable = pos.immutable();
            if (!matches(level.getBlockState(immutable))) continue;
            double distance = kitsune.distanceToSqr(immutable.getX() + 0.5D,
                    immutable.getY() + 0.5D, immutable.getZ() + 0.5D);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = immutable;
            }
        }
        return best;
    }

    private static void collectDrops(Kitsune kitsune, ServerLevel level, BlockPos broken) {
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(broken).inflate(2.0D), ItemEntity::isAlive);
        for (ItemEntity drop : drops) {
            var remainder = kitsune.getInventory().addToStorage(drop.getItem());
            if (remainder.isEmpty()) drop.discard();
            else drop.setItem(remainder);
        }
    }
}