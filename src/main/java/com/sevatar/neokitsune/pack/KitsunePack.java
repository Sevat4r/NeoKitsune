package com.sevatar.neokitsune.pack;

import java.util.Map;

import com.sevatar.neokitsune.gift.GiftTastes;

/**
 * One loaded character pack (a folder under config/neokitsune/packs/).
 * arms and scale are parsed now but not used until the renderer/skin stage.
 *
 * moodTexts maps a mood band key ("hostile", "cold", "warm", ...) to the line the chat model is
 * given in that band. Bands the pack doesn't define use the built-in text.
 *
 * gifts holds what she loves and hates (gifts.json). Packs without one use the bundled default.
 */
public record KitsunePack(String id, String name, String prompt, Arms arms, float scale, String skin,
        Map<String, String> moodTexts, GiftTastes gifts) {

    public enum Arms {
        WIDE,
        SLIM
    }
}
