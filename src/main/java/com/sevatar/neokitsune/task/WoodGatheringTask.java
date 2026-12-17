package com.sevatar.neokitsune.task;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/** Gathers up to eight nearby log blocks. */
public final class WoodGatheringTask extends BlockGatherTask {
    public WoodGatheringTask() {
        super(10, 8);
    }

    @Override
    protected boolean matches(BlockState state) {
        return state.is(BlockTags.LOGS);
    }

    @Override
    protected String taskName() {
        return "Gathering wood";
    }
}
