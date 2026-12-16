package com.sevatar.neokitsune.pack;

import java.util.Map;

import com.sevatar.neokitsune.gift.GiftTastes;

/**
 * One loaded character pack (a folder under config/neokitsune/packs/).
 * scale is her size (1.0 = player size), always within MIN_SCALE..MAX_SCALE.
 *
 * moodTexts maps a mood band key ("hostile", "cold", "warm", ...) to the line the chat model is
 * given in that band. Bands the pack doesn't define use the built-in text.
 *
 * gifts holds what she loves and hates (gifts.json). Packs without one use the bundled default.
 */
public record KitsunePack(String id, String name, String prompt, Arms arms, float scale, String skin,
        Map<String, String> moodTexts, GiftTastes gifts) {

    /** Smallest allowed size: about 1.1 blocks tall, still easy to see and click. */
    public static final float MIN_SCALE = 0.6F;
    /** Largest allowed size: just under 2 blocks tall, so she still fits through doors and tunnels. */
    public static final float MAX_SCALE = 1.1F;

    public static float clampScale(float scale) {
        if (Float.isNaN(scale)) {
            return 1.0F;
        }
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    public enum Arms {
        WIDE,
        SLIM
    }
}
