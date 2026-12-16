package com.sevatar.neokitsune.gift;

import java.util.Locale;

import javax.annotation.Nullable;

/**
 * How much she likes a gift. Each pack sorts items into these tiers in its gifts.json,
 * so one character can love what another hates.
 */
public enum GiftTier {
    LOVED(12, "loved"),
    LIKED(6, "liked"),
    NEUTRAL(2, "didn't care much about"),
    DISLIKED(-5, "disliked"),
    HATED(-10, "hated");

    /** Lowercase name used in gifts.json and translation keys. */
    public final String key;
    /** Mood change before cooldowns, diminishing returns and the daily cap. */
    public final int delta;
    /** For the chat note: "You loved it." */
    public final String feeling;

    GiftTier(int delta, String feeling) {
        this.key = name().toLowerCase(Locale.ROOT);
        this.delta = delta;
        this.feeling = feeling;
    }

    @Nullable
    public static GiftTier byKey(String key) {
        for (GiftTier tier : values()) {
            if (tier.key.equals(key)) {
                return tier;
            }
        }
        return null;
    }
}
