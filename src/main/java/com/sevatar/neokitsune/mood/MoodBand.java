package com.sevatar.neokitsune.mood;

/**
 * The mood bands the 0-based byte value (-127..127) is sliced into. Bands are not equal in
 * width: a wide neutral middle, so small events don't change her tone but real ones do.
 *
 * defaultText is what the chat model is told in this band ({name} and {owner} are filled in).
 * It is null for NEUTRAL, which adds nothing to the prompt. Packs can override any band.
 */
public enum MoodBand {
    HOSTILE("hostile", -127, -80,
            "You are angry at {owner} and do not trust them right now, because they hurt you. "
                    + "Answer in one curt, sarcastic sentence and make it clear that you are upset. "
                    + "No blushing, no flirting, no compliments. Example tone: \"Oh, now you're being nice? Save it.\""),
    COLD("cold", -79, -35,
            "You are upset with {owner} and keep your distance. "
                    + "Be short and a little cold, noticeably less warm than usual, and don't play along with flattery. "
                    + "Example tone: \"Mm. Thanks, I guess.\""),
    NEUTRAL("neutral", -34, 34, null),
    WARM("warm", 35, 79,
            "You like {owner} and feel comfortable around them. "
                    + "Be friendly and a little more affectionate than usual. "
                    + "Example tone: \"Hehe, you always know what to say.\""),
    DEVOTED("devoted", 80, 127,
            "You adore {owner} and trust them completely. Be openly affectionate and loyal. "
                    + "Example tone: \"I'd follow you anywhere, you know that?\"");

    /** Lowercase name used in pack files and translation keys. */
    public final String key;
    public final int min;
    public final int max;
    private final String defaultText;

    MoodBand(String key, int min, int max, String defaultText) {
        this.key = key;
        this.min = min;
        this.max = max;
        this.defaultText = defaultText;
    }

    /** The built-in prompt text for this band, or null if it has none. */
    public String defaultText() {
        return defaultText;
    }

    /** The band a value belongs to, ignoring hysteresis. */
    public static MoodBand of(int value) {
        for (MoodBand band : values()) {
            if (value >= band.min && value <= band.max) {
                return band;
            }
        }
        return value < 0 ? HOSTILE : DEVOTED;
    }
}
