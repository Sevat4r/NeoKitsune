package com.sevatar.neokitsune.task;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.sevatar.neokitsune.entity.custom.Kitsune;

/** Owns one active activity per companion. All world interaction happens on the entity's server tick. */
public final class TaskScheduler {
    private static final Map<UUID, CompanionTask> ACTIVE = new ConcurrentHashMap<>();

    private TaskScheduler() {}

    public static boolean start(Kitsune kitsune, CompanionTask task) {
        if (kitsune == null || kitsune.level().isClientSide || !kitsune.isAlive()) return false;
        cancel(kitsune);
        ACTIVE.put(kitsune.getUUID(), task);
        kitsune.getNavigation().stop();
        return true;
    }

    public static void tick(Kitsune kitsune) {
        if (kitsune == null || kitsune.level().isClientSide) return;
        CompanionTask task = ACTIVE.get(kitsune.getUUID());
        if (task == null) return;
        task.tick(kitsune);
        if (task.isFinished()) {
            ACTIVE.remove(kitsune.getUUID(), task);
            kitsune.getNavigation().stop();
        }
    }

    public static boolean cancel(Kitsune kitsune) {
        if (kitsune == null) return false;
        CompanionTask removed = ACTIVE.remove(kitsune.getUUID());
        kitsune.getNavigation().stop();
        return removed != null;
    }

    public static String activeName(Kitsune kitsune) {
        CompanionTask task = kitsune == null ? null : ACTIVE.get(kitsune.getUUID());
        return task == null ? null : task.displayName();
    }

    public static void purge(UUID id) {
        if (id != null) ACTIVE.remove(id);
    }
}
