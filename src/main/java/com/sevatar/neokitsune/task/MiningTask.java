package com.sevatar.neokitsune.task;

import com.sevatar.neokitsune.entity.custom.Kitsune;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/** Mines nearby vanilla ore blocks, walking into reach and collecting their drops. */
public final class MiningTask extends BlockGatherTask {
    public MiningTask() {
        super(12, 8);
    }

    @Override
    protected boolean matches(BlockState state) {
        return state.is(BlockTags.COAL_ORES) || state.is(BlockTags.IRON_ORES)
                || state.is(BlockTags.COPPER_ORES) || state.is(BlockTags.GOLD_ORES)
                || state.is(BlockTags.REDSTONE_ORES) || state.is(BlockTags.LAPIS_ORES)
                || state.is(BlockTags.DIAMOND_ORES) || state.is(BlockTags.EMERALD_ORES);
    }

    @Override
    protected String taskName() {
        return "Mining";
    }
}
