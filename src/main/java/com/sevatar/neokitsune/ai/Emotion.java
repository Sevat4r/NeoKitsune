package com.sevatar.neokitsune.ai;

import java.util.Locale;

import com.sevatar.neokitsune.NeoKitsune;

/** The emotion the player expresses toward the Kitsune or their interaction. */
public enum Emotion {
    AFFECTIONATE,
    ANGRY,
    PLAYFUL,
    FRUSTRATED,
    NONE;

    /** Reads the model's one-word answer. Anything unexpected counts as NONE. */
    public static Emotion parse(String raw) {
        String s = raw.replaceAll("(?s)<think>.*?</think>", "")
                .replaceAll("(?s)<think>.*$", "")
                .trim()
                .toLowerCase(Locale.ROOT);
        String word = s.replaceAll("[^a-z\\s]", " ").trim().split("\\s+", 2)[0];
        return switch (word) {
            case "affectionate" -> AFFECTIONATE;
            case "angry" -> ANGRY;
            case "playful" -> PLAYFUL;
            case "frustrated" -> FRUSTRATED;
            case "none" -> NONE;
            default -> {
                NeoKitsune.LOGGER.warn("Emotion model gave an unexpected answer '{}', treating it as none", raw);
                yield NONE;
            }
        };
    }
}
