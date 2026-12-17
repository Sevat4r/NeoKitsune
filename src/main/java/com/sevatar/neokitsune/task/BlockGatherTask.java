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
            target = findTarget(kitsune, level);
            progress = 0.0F;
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
            kitsune.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 1.0D);
            return;
        }

        kitsune.getNavigation().stop();
        BlockState state = level.getBlockState(target);
        if (state.isAir() || !matches(state) || state.getDestroySpeed(level, target) < 0.0F) {
            target = null;
            progress = 0.0F;
            return;
        }

        progress += destroyProgress(kitsune, state, level, target);
        if (progress >= 1.0F) {
            BlockPos broken = target;
            if (level.destroyBlock(broken, true, kitsune)) {
                completed++;
                onBlockBroken(kitsune);
                collectDrops(kitsune, level, broken);
            }
            target = null;
            progress = 0.0F;
            cooldown = 5;
        }
    }

    protected boolean hasRequiredTool(Kitsune kitsune) {
        return true;
    }

    protected float destroyProgress(Kitsune kitsune, BlockState state, ServerLevel level, BlockPos pos) {
        float hardness = state.getDestroySpeed(level, pos);
        return hardness <= 0.0F ? 1.0F : Math.max(0.001F, 1.0F / (hardness * 30.0F));
    }

    protected void onBlockBroken(Kitsune kitsune) {}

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
            if (remainder.isEmpty()) {
                drop.discard();
            } else {
                drop.setItem(remainder);
            }
        }
    }
}