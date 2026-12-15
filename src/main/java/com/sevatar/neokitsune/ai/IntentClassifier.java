package com.sevatar.neokitsune.ai;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.config.Config;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/**
 * Asks the small fine-tuned intent model what a chat message means (follow/stay/stop/none).
 *
 * If a request fails (wrong model name, server down, ...) intent detection is switched off
 * until the next server start, and chat keeps working without it.
 */
@EventBusSubscriber(modid = NeoKitsune.MODID)
public final class IntentClassifier {

    private static final String SYSTEM_PROMPT = "You are a command classifier. Answer with one word only.";
    // Must match the format the model was fine-tuned on
    private static final String TEMPLATE = "You classify what a player wants from their companion in a Minecraft game. "
            + "Reply with exactly one word from this list: \"follow\", \"stay\", \"stop\", \"none\". "
            + "Use none for ordinary conversation. Player said: \"%s\"";
    private static final double TEMPERATURE = 0.0;
    private static final int MAX_TOKENS = 5;

    private static volatile boolean disabled;
    // Why it was disabled, for the one-time player notice; cleared once shown
    private static volatile String pendingNotice;

    private IntentClassifier() {
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        reset();
    }

    /** Config file edited or saved from the config screen: give a fixed model name a fresh try. */
    @EventBusSubscriber(modid = NeoKitsune.MODID)
    public static final class ConfigEvents {
        @SubscribeEvent
        public static void onConfigReload(ModConfigEvent.Reloading event) {
            if (event.getConfig().getSpec() == Config.SPEC) {
                reset();
                NeoKitsune.LOGGER.info("Config reloaded, intent detection re-enabled");
            }
        }
    }

    /** Re-enables intent detection (server start, config reload, /neokitsune reload intent). */
    public static void reset() {
        disabled = false;
        pendingNotice = null;
    }

    public static boolean isDisabled() {
        return disabled;
    }

    public static boolean isActive() {
        return !disabled && !Config.INTENT_MODEL.get().isBlank();
    }

    /** Returns the reason intent detection was just disabled, once; otherwise null. */
    public static String takeNotice() {
        String notice = pendingNotice;
        pendingNotice = null;
        return notice;
    }

    /**
     * Classifies the player's message. Call from the server thread. Never fails:
     * on any error it disables itself and completes with NONE.
     */
    public static CompletableFuture<Intent> classify(String playerText) {
        String model = Config.INTENT_MODEL.get();
        // Keep the quoted player text from breaking out of its quotes
        String safeText = playerText.replace("\"", "'");
        List<ChatMessage> request = List.of(
                new ChatMessage("system", SYSTEM_PROMPT),
                new ChatMessage("user", String.format(TEMPLATE, safeText)));

        return LlmClient.chat(model, request, TEMPERATURE, MAX_TOKENS)
                .thenApply(Intent::parse)
                .exceptionally(error -> {
                    Throwable cause = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause()
                            : error;
                    disable(model, cause);
                    return Intent.NONE;
                });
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
        NeoKitsune.LOGGER.error("Intent model '{}' failed, intent detection is off until the next server start",
                model, cause);
    }
}
