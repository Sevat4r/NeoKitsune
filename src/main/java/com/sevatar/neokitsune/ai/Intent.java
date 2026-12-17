package com.sevatar.neokitsune.ai;

import java.util.Locale;

import com.sevatar.neokitsune.NeoKitsune;

/** What the player wants the Kitsune to do, as detected by the intent model. */
public enum Intent {
    FOLLOW,
    STAY,
    STOP,
    FARM,
    WOOD,
    MINE,
    NONE;

    /** Reads the model's one-word answer. Anything unexpected counts as NONE. */
    public static Intent parse(String raw) {
        String s = raw.replaceAll("(?s)<think>.*?</think>", "")
                .replaceAll("(?s)<think>.*$", "")
                .trim()
                .toLowerCase(Locale.ROOT);
        // First word only, without quotes or punctuation
        String word = s.replaceAll("[^a-z\\s]", " ").trim().split("\\s+", 2)[0];
        return switch (word) {
            case "follow" -> FOLLOW;
            case "stay" -> STAY;
            case "stop" -> STOP;
            case "farm", "farming", "harvest", "harvesting" -> FARM;
            case "wood", "chop", "chopping", "lumber" -> WOOD;
            case "mine", "mining" -> MINE;
            case "none" -> NONE;
            default -> {
                NeoKitsune.LOGGER.warn("Intent model gave an unexpected answer '{}', treating it as none", raw);
                yield NONE;
            }
        };
    }
}
