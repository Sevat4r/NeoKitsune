package com.sevatar.neokitsune.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public class Config {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.ConfigValue<String> API_URL = BUILDER
            .comment("Full URL of an OpenAI-compatible chat completions endpoint (LM Studio default shown)")
            .define("apiUrl", "http://127.0.0.1:1234/v1/chat/completions");

    public static final ModConfigSpec.ConfigValue<String> MODEL = BUILDER
            .comment("Model name sent in the request")
            .define("model", "qwen3-vl-4b-instruct");

    public static final ModConfigSpec.ConfigValue<String> INTENT_MODEL = BUILDER
            .comment("Model used to detect commands (follow/stay/stop) in chat. Empty = disabled. "
                    + "Uses the same apiUrl and apiKey")
            .define("intentModel", "");

    public static final ModConfigSpec.ConfigValue<String> EMOTION_MODEL = BUILDER
            .comment("Model used to classify player emotions (affectionate/angry/playful/frustrated/none). "
                    + "Empty = disabled. Uses the same apiUrl and apiKey")
            .define("emotionModel", "");

    public static final ModConfigSpec.ConfigValue<String> API_KEY = BUILDER
            .comment("Optional API key, sent as 'Authorization: Bearer <key>'. Leave empty for a local LM Studio.",
                    "Use env:NAME to read it from the environment variable NAME instead, so the key isn't stored",
                    "in this file (safer when sharing a modpack or server config).",
                    "If LM Studio is reachable from the internet, put an https reverse proxy in front of it:",
                    "over plain http the key and all chat can be read by anyone on the way")
            .define("apiKey", "");

    public static final ModConfigSpec.DoubleValue TEMPERATURE = BUILDER
            .comment("Lower values make small models follow the format more reliably")
            .defineInRange("temperature", 0.4, 0.0, 2.0);

    public static final ModConfigSpec.IntValue MAX_TOKENS = BUILDER
            .comment("Maximum tokens in a reply")
            .defineInRange("maxTokens", 200, 16, 2000);

    public static final ModConfigSpec.IntValue TIMEOUT_SECONDS = BUILDER
            .comment("How long to wait for the model before giving up")
            .defineInRange("timeoutSeconds", 30, 1, 300);

    public static final ModConfigSpec.IntValue MAX_HISTORY_MESSAGES = BUILDER
            .comment("How many recent messages are sent as conversation memory. "
                    + "Stored as user+reply pairs, so odd values round down (1 = no memory)")
            .defineInRange("maxHistoryMessages", 8, 0, 50);

    public static final ModConfigSpec.DoubleValue CHAT_RANGE = BUILDER
            .comment("How close (in blocks) a companion must be to hear you")
            .defineInRange("chatRange", 16.0, 2.0, 64.0);

    public static final ModConfigSpec.IntValue MAX_REPLY_CHARS = BUILDER
            .comment("Replies longer than this are cut off")
            .defineInRange("maxReplyChars", 400, 50, 2000);

    public static final ModConfigSpec.IntValue RESURRECT_LEVELS = BUILDER
            .comment("Experience levels it costs to bring a fallen Kitsune back with her Spirit Ofuda "
                    + "(used on a lit soul campfire). Free in creative")
            .defineInRange("resurrectLevels", 5, 0, 100);

    public static final ModConfigSpec SPEC = BUILDER.build();
}
