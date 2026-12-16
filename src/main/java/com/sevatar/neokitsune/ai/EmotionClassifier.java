package com.sevatar.neokitsune.ai;

import java.util.List;
import java.util.regex.Pattern;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.config.Config;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/**
 * Asks a small model to classify the emotion the player expresses toward their companion.
 * If a request fails, emotion reactions are disabled until the next server start.
 */
@EventBusSubscriber(modid = NeoKitsune.MODID)
public final class EmotionClassifier {

    private static final String SYSTEM_PROMPT = "You classify emotions behind player's text. "
            + "Reply with exactly one word from this list: affectionate, angry, playful, frustrated, none. "
            + "Use none for ordinary conversation. Only classify emotion directed at the companion or their interaction; "
            + "use none for frustration about unrelated game events, mobs, or other players.";
    private static final int MAX_TEXT_CHARS = 300;
    private static final String NAME_MASK = "<name>";
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final double TEMPERATURE = 0.0;
    private static final int MAX_TOKENS = 8;

    private static volatile boolean disabled;
    private static volatile String pendingNotice;

    private EmotionClassifier() {
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        reset();
    }

    @EventBusSubscriber(modid = NeoKitsune.MODID)
    public static final class ConfigEvents {
        @SubscribeEvent
        public static void onConfigReload(ModConfigEvent.Reloading event) {
            if (event.getConfig().getSpec() == Config.SPEC) {
                reset();
                NeoKitsune.LOGGER.info("Config reloaded, emotion detection re-enabled");
            }
        }
    }

    public static void reset() {
        disabled = false;
        pendingNotice = null;
    }

    public static boolean isDisabled() {
        return disabled;
    }

    public static boolean isActive() {
        return !disabled && !Config.EMOTION_MODEL.get().isBlank();
    }

    @Nullable
    public static String takeNotice() {
        String notice = pendingNotice;
        pendingNotice = null;
        return notice;
    }

    public static CompletableFuture<Emotion> classify(String playerText) {
        return classify(playerText, null, null);
    }

    public static CompletableFuture<Emotion> classify(String playerText, @Nullable String companionSaid,
                                                       @Nullable String name) {
        String model = Config.EMOTION_MODEL.get();
        List<ChatMessage> request = List.of(
                new ChatMessage("system", SYSTEM_PROMPT),
                new ChatMessage("user", buildUserText(mask(playerText, name), mask(companionSaid, name))));

        return LlmClient.chat(model, request, TEMPERATURE, MAX_TOKENS)
                .thenApply(Emotion::parse)
                .exceptionally(error -> {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause()
                            : error;
                    disable(model, cause);
                    return Emotion.NONE;
                });
    }

    private static String buildUserText(String text, @Nullable String context) {
        String cleaned = clean(text);
        if (context != null && !context.isBlank()) {
            return "Companion said: " + clean(context) + "\nPlayer said: " + cleaned;
        }
        return "Player said: " + cleaned;
    }

    private static String clean(String text) {
        String collapsed = WHITESPACE.matcher(text).replaceAll(" ").trim();
        return collapsed.length() > MAX_TEXT_CHARS ? collapsed.substring(0, MAX_TEXT_CHARS) : collapsed;
    }

    @Nullable
    private static String mask(@Nullable String text, @Nullable String name) {
        if (text == null || name == null || name.isBlank()) {
            return text;
        }
        return Pattern.compile(Pattern.quote(name.trim()), Pattern.CASE_INSENSITIVE)
                .matcher(text).replaceAll(NAME_MASK);
    }

    private static void disable(String model, Throwable cause) {
        if (disabled) {
            return;
        }
        disabled = true;
        String reason = cause.getMessage() != null && !cause.getMessage().isBlank()
                ? cause.getMessage()
                : cause.getClass().getSimpleName();
        if (reason.length() > 120) {
            reason = reason.substring(0, 120) + "...";
        }
        pendingNotice = reason;
        NeoKitsune.LOGGER.error("Emotion model '{}' failed, emotion reactions are off until the next server start",
                model, cause);
    }
}
