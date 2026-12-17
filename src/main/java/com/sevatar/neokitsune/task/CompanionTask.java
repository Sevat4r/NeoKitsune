package com.sevatar.neokitsune.task;

import com.sevatar.neokitsune.entity.custom.Kitsune;

/** One server-thread activity performed by a Kitsune. Tasks are deliberately small and tick-driven. */
public abstract class CompanionTask {
    private boolean finished;

    public final void tick(Kitsune kitsune) {
        if (!this.finished && kitsune.isAlive() && !kitsune.isRemoved()) {
            runTick(kitsune);
        }
    }

    protected abstract void runTick(Kitsune kitsune);

    protected final void finish() {
        this.finished = true;
    }

    public final boolean isFinished() {
        return this.finished;
    }

    public abstract String displayName();
}
