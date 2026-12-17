package com.sevatar.neokitsune.task;

import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Harvests mature vanilla crops in the nearby loaded area. */
public final class HarvestingTask extends BlockGatherTask {
    public HarvestingTask() {
        super(8, 24);
    }

    @Override
    protected boolean matches(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
    }

    @Override
    protected String taskName() {
        return "Harvesting crops";
    }
}
