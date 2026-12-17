package com.sevatar.neokitsune.ai;

import java.util.List;
import java.util.Locale;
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
 * Asks the intent model what a chat message means (follow/stay/stop/farm/wood/mine/none).
 *
 * If a request fails (wrong model name, server down, ...) intent detection is switched off
 * until the next server start, and chat keeps working without it.
 */
@EventBusSubscriber(modid = NeoKitsune.MODID)
public final class IntentClassifier {

    // build_user_text and clean retain the training format. The expanded labels are also
    // recognized locally below, so older fine-tuned models can still trigger gathering tasks.
    private static final String SYSTEM_PROMPT = "You classify what a player wants from their companion in a Minecraft game. "
            + "Reply with exactly one word from this list: follow, stay, stop, farm, wood, mine, none. "
            + "Choose follow when the player asks the companion to follow or come with them. "
            + "Choose stay when asked to wait or remain here. "
            + "Choose stop when asked to stop, cancel, or quit its current activity. "
            + "Choose farm for farming, harvesting crops, planting, or tending a farm. "
            + "Choose wood for chopping trees, cutting logs, or gathering wood. "
            + "Choose mine for mining or gathering ores. "
            + "Use none for questions, roleplay, ordinary conversation, or requests unrelated to these actions. "
            + "Do not explain; output only the single label.";
    private static final int MAX_TEXT_CHARS = 300;
    /** How the training data masks the companion's name, since names differ per pack. */
    private static final String NAME_MASK = "<name>";
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern TASK_REQUEST_PREFIX = Pattern.compile(
            "^(?:hey\\s+)?(?:kitsune[, ]+)?(?:please\\s+)?(?:(?:can|could|would|will) you(?: please)?|i want you to|i need you to|go|start|begin|please)\\s+");
    private static final Pattern FARM_REQUEST = Pattern.compile(
            "\\b(farm(?:ing)?|harvest(?:ing)?|plant crops|tend (?:the )?farm)\\b");
    private static final Pattern WOOD_REQUEST = Pattern.compile(
            "\\b(woodcutting|chop|cut down|fell|gather|collect)\\b.*\\b(wood|tree|trees|logs?)\\b");
    private static final Pattern MINE_REQUEST = Pattern.compile(
            "\\b(mine|mining|dig for ores?|gather ores?)\\b");
    private static final double TEMPERATURE = 0.0;
    private static final int MAX_TOKENS = 8;

    private static volatile boolean disabled;
    // Why it was disabled, for the one-time player notice; cleared once shown
    private static volatile String pendingNotice;

    private IntentClassifier() {
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        reset();
        LlmClient.checkEndpoint();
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

    public static CompletableFuture<Intent> classify(String playerText) {
        return classify(playerText, null, null);
    }

    /**
     * Classifies the player's message. Call from the server thread. Never fails:
     * on any error it disables itself and completes with NONE.
     *
     * @param companionSaid the companion's last reply, so "yes" or "okay" make sense; may be null
     * @param name          the companion's name, masked as &lt;name&gt; like in the training data; may be null
     */
    public static CompletableFuture<Intent> classify(String playerText, @Nullable String companionSaid,
                                                     @Nullable String name) {
        Intent directTask = classifyTaskRequest(playerText);
        if (directTask != Intent.NONE) {
            return CompletableFuture.completedFuture(directTask);
        }
        String model = Config.INTENT_MODEL.get();
        if (disabled || model.isBlank()) {
            return CompletableFuture.completedFuture(Intent.NONE);
        }
        List<ChatMessage> request = List.of(
                new ChatMessage("system", SYSTEM_PROMPT),
                new ChatMessage("user", buildUserText(mask(playerText, name), mask(companionSaid, name))));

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

    /**
     * Task commands are recognized locally so an older fine-tuned intent model cannot
     * suppress new task labels simply because it was trained before they existed.
     */
    private static Intent classifyTaskRequest(String text) {
        String normalized = clean(text).toLowerCase(Locale.ROOT);
        String withoutName = normalized.replaceFirst("^(?:hey\\s+)?kitsune[, ]+", "");
        String action = TASK_REQUEST_PREFIX.matcher(withoutName).replaceFirst("");
        boolean imperative = !action.equals(normalized)
                || action.matches("^(?:farm(?:ing)?|harvest(?:ing)?|plant crops|chop|cut down|fell|woodcutting|mine|mining)\\b.*");
        if (!imperative) return Intent.NONE;
        if (FARM_REQUEST.matcher(action).find()) return Intent.FARM;
        if (WOOD_REQUEST.matcher(action).find()
                || action.matches("^(?:chop|cut down|fell|woodcutting)\\b.*")) {
            return Intent.WOOD;
        }
        if (MINE_REQUEST.matcher(action).find()) return Intent.MINE;
        return Intent.NONE;
    }
    /** Same as build_user_text in common.py. */
    static String buildUserText(String text, @Nullable String context) {
        String cleaned = clean(text);
        if (context != null && !context.isBlank()) {
            return "Companion said: " + clean(context) + "\nPlayer said: " + cleaned;
        }
        return "Player said: " + cleaned;
    }

    /** Same as clean in common.py: collapse whitespace, then cap the length. */
    static String clean(String text) {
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
        NeoKitsune.LOGGER.error("Intent model '{}' failed, intent detection is off until the next server start",
                model, cause);
    }
}
