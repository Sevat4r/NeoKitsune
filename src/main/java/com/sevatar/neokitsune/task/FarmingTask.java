package com.sevatar.neokitsune.task;

import java.util.List;

import com.sevatar.neokitsune.entity.custom.Kitsune;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Harvests nearby mature vanilla crops, then replants empty farmland from companion storage. */
public final class FarmingTask extends CompanionTask {
    private BlockPos target;
    private int worked;
    private int cooldown;
    private boolean plantingPhase;\n

    @Override
    public String displayName() {
        return "Farming";
    }

    @Override
    protected void runTick(Kitsune kitsune) {
        if (!(kitsune.level() instanceof ServerLevel level)) {
            finish();
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (worked >= 32) {
            worked = 0;
            plantingPhase = false;
            target = null;
        }

        // Always harvest ripe crops first. Once none remain nearby, fill empty farmland.
        if (!plantingPhase) {
            if (target == null || !level.hasChunkAt(target) || !isMature(level.getBlockState(target))) {
                target = findMatureCrop(kitsune, level);
            }
            if (target != null) {
                double distance = kitsune.distanceToSqr(target.getX() + 0.5D, target.getY() + 0.5D,
                        target.getZ() + 0.5D);
                kitsune.getLookControl().setLookAt(target.getX() + 0.5D, target.getY() + 0.5D,
                        target.getZ() + 0.5D, 30.0F, 30.0F);
                if (distance > 20.25D) {
                    kitsune.getNavigation().moveTo(target.getX() + 0.5D, target.getY(),
                            target.getZ() + 0.5D, 1.0D);
                    return;
                }
                kitsune.getNavigation().stop();
                BlockPos harvested = target;
                if (isMature(level.getBlockState(harvested)) && level.destroyBlock(harvested, true, kitsune)) {
                    collectDrops(kitsune, level, harvested);
                    worked++;
                    cooldown = 8;
                }
                target = null;
                return;
            }
            plantingPhase = true;
        }

        if (target == null || !level.hasChunkAt(target)
                || !level.getBlockState(target).is(Blocks.FARMLAND)
                || !level.getBlockState(target.above()).isAir()) {
            target = findPlantingSpot(kitsune, level);
            if (target == null) {
                // No ripe crops right now: wait and rescan instead of ending the activity.
                plantingPhase = true;
                target = findPlantingSpot(kitsune, level);
                if (target == null) {
                    plantingPhase = false;
                    worked = 0;
                    cooldown = 100;
                    return;
                }
            }
        }

        double distance = kitsune.distanceToSqr(target.getX() + 0.5D, target.getY() + 1.0D, target.getZ() + 0.5D);
        kitsune.getLookControl().setLookAt(target.getX() + 0.5D, target.getY() + 1.0D,
                target.getZ() + 0.5D, 30.0F, 30.0F);
        if (distance > 20.25D) {
            kitsune.getNavigation().moveTo(target.getX() + 0.5D, target.getY() + 1.0D,
                    target.getZ() + 0.5D, 1.0D);
            return;
        }

        kitsune.getNavigation().stop();
        SeedChoice choice = findSeed(kitsune);
        if (choice == null) {
            // Keep the task alive: seeds may be added to storage later.
            target = null;
            plantingPhase = false;
            worked = 0;
            cooldown = 100;
            return;
        }
        if (!level.getBlockState(target).is(Blocks.FARMLAND)
                || !level.getBlockState(target.above()).isAir()) {
            target = null;
            return;
        }
        level.setBlock(target.above(), choice.crop.defaultBlockState(), 3);
        choice.stack.shrink(1);
        if (choice.stack.isEmpty()) {
            kitsune.getInventory().setItem(choice.slot, net.minecraft.world.item.ItemStack.EMPTY);
        } else {
            kitsune.getInventory().setChanged();
        }
        worked++;
        target = null;
        cooldown = 8;
    }

    private static boolean isMature(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
    }

    private BlockPos findMatureCrop(Kitsune kitsune, ServerLevel level) {
        BlockPos origin = kitsune.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-8, -2, -8), origin.offset(8, 2, 8))) {
            if (!level.hasChunkAt(pos) || !isMature(level.getBlockState(pos))) continue;
            BlockPos candidate = pos.immutable();
            double distance = kitsune.distanceToSqr(candidate.getX() + 0.5D,
                    candidate.getY() + 0.5D, candidate.getZ() + 0.5D);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private BlockPos findPlantingSpot(Kitsune kitsune, ServerLevel level) {
        BlockPos origin = kitsune.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-8, -2, -8), origin.offset(8, 2, 8))) {
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(Blocks.FARMLAND)
                    || !level.getBlockState(pos.above()).isAir()) continue;
            BlockPos candidate = pos.immutable();
            double distance = kitsune.distanceToSqr(candidate.getX() + 0.5D,
                    candidate.getY() + 1.0D, candidate.getZ() + 0.5D);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private SeedChoice findSeed(Kitsune kitsune) {
        var inventory = kitsune.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!com.sevatar.neokitsune.entity.custom.CompanionInventory.isStorage(slot)) continue;
            var stack = inventory.getItem(slot);
            if (stack.isEmpty()) continue;
            Item item = stack.getItem();
            if (item == Items.WHEAT_SEEDS) return new SeedChoice(slot, stack, Blocks.WHEAT);
            if (item == Items.CARROT) return new SeedChoice(slot, stack, Blocks.CARROTS);
            if (item == Items.POTATO) return new SeedChoice(slot, stack, Blocks.POTATOES);
            if (item == Items.BEETROOT_SEEDS) return new SeedChoice(slot, stack, Blocks.BEETROOTS);
        }
        return null;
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

    private record SeedChoice(int slot, net.minecraft.world.item.ItemStack stack,
                              net.minecraft.world.level.block.Block crop) {}
}