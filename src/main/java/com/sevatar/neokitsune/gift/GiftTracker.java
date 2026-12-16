package com.sevatar.neokitsune.gift;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.nbt.CompoundTag;

/**
 * Anti-exploit rules for gifts, so a stack of flowers isn't an infinite mood button:
 * a short cooldown, less mood each time the same item is given on the same day,
 * and a cap on how much mood gifts can add per in-game day. Bad gifts always count in full.
 */
public final class GiftTracker {

    private static final long COOLDOWN_TICKS = 20 * 3;
    private static final long DAY_TICKS = 24000L;
    private static final int DAY_GAIN_CAP = 40;

    private long lastGift = Long.MIN_VALUE / 2;
    private long dayStart = Long.MIN_VALUE / 2;
    private int dayGained;
    // Item id -> times given today
    private final Map<String, Integer> givenToday = new HashMap<>();

    public boolean onCooldown(long now) {
        return now - this.lastGift < COOLDOWN_TICKS;
    }

    /** Records a gift and returns the mood change it actually earns (may be 0). */
    public int apply(String itemId, int baseDelta, long now) {
        if (now - this.dayStart >= DAY_TICKS) {
            this.dayStart = now;
            this.dayGained = 0;
            this.givenToday.clear();
        }
        this.lastGift = now;
        int timesBefore = this.givenToday.getOrDefault(itemId, 0);
        this.givenToday.put(itemId, timesBefore + 1);
        if (baseDelta <= 0) {
            return baseDelta;
        }
        int delta = Math.min(baseDelta / (1 + timesBefore), DAY_GAIN_CAP - this.dayGained);
        delta = Math.max(0, delta);
        this.dayGained += delta;
        return delta;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("DayStart", this.dayStart);
        tag.putInt("DayGained", this.dayGained);
        CompoundTag given = new CompoundTag();
        this.givenToday.forEach(given::putInt);
        tag.put("Given", given);
        return tag;
    }

    public void load(CompoundTag tag) {
        this.dayStart = tag.contains("DayStart") ? tag.getLong("DayStart") : Long.MIN_VALUE / 2;
        this.dayGained = Math.max(0, tag.getInt("DayGained"));
        this.givenToday.clear();
        CompoundTag given = tag.getCompound("Given");
        for (String key : given.getAllKeys()) {
            this.givenToday.put(key, given.getInt(key));
        }
    }
}
