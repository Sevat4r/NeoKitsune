package com.sevatar.neokitsune.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ChatService {

    private static final int MAX_INPUT_CHARS = 500;

    private ChatService() {
    }

    /** Must be called on the server thread. */
    public static void handle(Kitsune kitsune, ServerPlayer player, String playerText) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        ChatSession session = kitsune.getChatSession();
        String name = kitsune.getCharacterName();

        if (session.isBusy()) {
            player.sendSystemMessage(Component.literal("<" + name + "> ...")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        String text = playerText.length() > MAX_INPUT_CHARS
                ? playerText.substring(0, MAX_INPUT_CHARS)
                : playerText;

        if (kitsune.isOwnedBy(player)) {
            kitsune.getMemoryStore().observeConversation(text, player.getName().getString(),
                    name, kitsune.level().getGameTime());
        }
        session.setBusy(true);

        classifySignals(text, session.lastReply(), name).whenComplete((signals, error) -> server.execute(() -> {
            showDisableNotice(player);
            if (kitsune.isRemoved()) {
                session.setBusy(false);
                return;
            }
            Signals result = signals != null ? signals : new Signals(Intent.NONE, Emotion.NONE);
            String note = kitsune.applyIntent(result.intent(), player);
            kitsune.reactToPlayerEmotion(result.emotion(), player);
            if (result.intent() != Intent.NONE) {
                NeoKitsune.LOGGER.debug("Intent {} -> {} is now {}", result.intent(), name, kitsune.getCommand());
            }
            sendChat(kitsune, player, text, note);
        }));
    }

    /**
     * A message addressed to several companions ("everyone, stop"). The intent is classified once and
     * applied to all of them; only the first (nearest) one replies, the others get a short status line.
     * Must be called on the server thread, with the list sorted nearest first.
     */
    public static void handleGroup(List<Kitsune> kitsunes, ServerPlayer player, String playerText) {
        MinecraftServer server = player.getServer();
        if (server == null || kitsunes.isEmpty()) {
            return;
        }
        Kitsune primary = kitsunes.get(0);

        ChatSession session = primary.getChatSession();
        String primaryName = primary.getCharacterName();
        if (session.isBusy()) {
            player.sendSystemMessage(Component.literal("<" + primaryName + "> ...")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        String text = playerText.length() > MAX_INPUT_CHARS
                ? playerText.substring(0, MAX_INPUT_CHARS)
                : playerText;
        session.setBusy(true);

        classifySignals(text, session.lastReply(), primaryName).whenComplete((signals, error) -> server.execute(() -> {
            showDisableNotice(player);
            Signals result = signals != null ? signals : new Signals(Intent.NONE, Emotion.NONE);
            Intent applied = result.intent();

            List<String> others = new ArrayList<>();
            for (int i = 1; i < kitsunes.size(); i++) {
                Kitsune k = kitsunes.get(i);
                if (k.isRemoved()) {
                    continue;
                }
                if (applied != Intent.NONE) {
                    k.applyIntent(applied, player);
                    boolean obeyed = k.followsOrder(applied);
                    if (obeyed) {
                        others.add(k.getCharacterName());
                    }
                    String key = obeyed
                            ? "message.neokitsune.group." + applied.name().toLowerCase(Locale.ROOT)
                            : "message.neokitsune.group.refused";
                    player.sendSystemMessage(Component.translatable(key, k.getCharacterName())
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
                k.reactToPlayerEmotion(result.emotion(), player);
            }
            if (applied != Intent.NONE) {
                NeoKitsune.LOGGER.debug("Group intent {} applied to {} companions", applied, others.size() + 1);
            }

            if (primary.isRemoved()) {
                session.setBusy(false);
                return;
            }
            String note = primary.applyIntent(applied, player);
            primary.reactToPlayerEmotion(result.emotion(), player);
            if (note != null && !others.isEmpty() && primary.followsOrder(applied)) {
                note += " The other companions nearby (" + String.join(", ", others) + ") did the same.";
            }
            sendChat(primary, player, text, note);
        }));
    }

    /**
     * A roleplay action ("!gave a cake to Aoi"). She reacts in character, colored by her current
     * mood, but nothing happens in the game: no intent detection, no mood change, no items.
     * Must be called on the server thread.
     */
    public static void handleAction(Kitsune kitsune, ServerPlayer player, String action) {
        ChatSession session = kitsune.getChatSession();
        if (session.isBusy()) {
            player.sendSystemMessage(Component.literal("<" + kitsune.getCharacterName() + "> ...")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        String trimmed = action.length() > MAX_INPUT_CHARS ? action.substring(0, MAX_INPUT_CHARS) : action;
        String playerName = player.getName().getString();
        // Stored in history as an action, so later replies remember it was done, not said
        String text = "*" + playerName + " " + trimmed + "*";
        String note = "This is an action " + playerName + " does, not something they say. "
                + "React to it in character, briefly, the way you feel about them right now. "
                + "It is roleplay only: don't describe yourself doing game actions you can't do.";
        session.setBusy(true);
        sendChat(kitsune, player, text, note, false);
    }

    private record Signals(Intent intent, Emotion emotion) {}

    private static CompletableFuture<Signals> classifySignals(String text, @Nullable String lastReply, String name) {
        CompletableFuture<Intent> intent = IntentClassifier.classify(text, lastReply, name);
        CompletableFuture<Emotion> emotion = EmotionClassifier.isActive()
                ? EmotionClassifier.classify(text, lastReply, name)
                : CompletableFuture.completedFuture(Emotion.NONE);
        return intent.thenCombine(emotion, Signals::new);
    }

    private static void showDisableNotice(ServerPlayer player) {
        String intentNotice = IntentClassifier.takeNotice();
        if (intentNotice != null) {
            player.sendSystemMessage(Component.literal("(intent detection disabled for this session: "
                    + intentNotice + ")").withStyle(ChatFormatting.GRAY));
        }
        String emotionNotice = EmotionClassifier.takeNotice();
        if (emotionNotice != null) {
            player.sendSystemMessage(Component.literal("(emotion detection disabled for this session: "
                    + emotionNotice + ")").withStyle(ChatFormatting.GRAY));
        }
    }

    private static void sendChat(Kitsune kitsune, ServerPlayer player, String text, @Nullable String note) {
        sendChat(kitsune, player, text, note, true);
    }

    /**
     * Asks the chat model for a reply and delivers it. Expects the session to be marked busy.
     * mentionNote: the note is an event to bring up ("you started following"), not an instruction.
     */
    private static void sendChat(Kitsune kitsune, ServerPlayer player, String text, @Nullable String note,
                                 boolean mentionNote) {
        MinecraftServer server = player.getServer();
        ChatSession session = kitsune.getChatSession();
        String name = kitsune.getCharacterName();
        if (server == null) {
            session.setBusy(false);
            return;
        }

        // The system prompt is only the static personality, so LM Studio can reuse its cache.
        String systemPrompt = kitsune.buildSystemPrompt();

        // Things that change per message go right next to the new message, where a small model
        // pays the most attention: mood (none when neutral), gifts since her last reply, and the
        // intent note. Earlier replies in the history were in another mood, so this must win over them.
        StringBuilder cue = new StringBuilder();
        String playerName = player.getName().getString();
        cue.append("Identity reminder: you are ").append(name).append("; the player is ")
                .append(playerName).append(". Any nickname in memory refers to you, the companion, ")
                .append("not to the player. Address the player by their player name unless they ")
                .append("explicitly ask you to use another name for them. ");
        String memoryContext = kitsune.getMemoryStore().formatContext(text, 5);
        if (!memoryContext.isBlank()) {
            cue.append(memoryContext).append(' ');
        }
        String moodText = kitsune.buildMoodText();
        if (moodText != null) {
            cue.append(moodText);
        }
        String giftNote = kitsune.takeGiftNote();
        if (giftNote != null) {
            note = note != null ? giftNote + " " + note : giftNote;
        }
        if (note != null) {
            if (!cue.isEmpty()) {
                cue.append(' ');
            }
            cue.append(note);
            if (mentionNote) {
                cue.append(" Mention it naturally in your reply.");
            }
        }

        // Static part first (personality), then history, then the new message
        List<ChatMessage> request = new ArrayList<>();
        request.add(new ChatMessage("system", systemPrompt));
        request.addAll(session.snapshot());
        request.add(new ChatMessage("user", withCue(text, cue)));

        LlmClient.chat(request).whenComplete((reply, error) -> server.execute(() -> {
            if (error != null) {
                session.setBusy(false);
                Throwable cause = error instanceof CompletionException && error.getCause() != null
                        ? error.getCause()
                        : error;
                NeoKitsune.LOGGER.error("LLM request failed", cause);
                player.sendSystemMessage(Component.literal("<" + name + "> (could not reach the language model: "
                        + describe(cause) + ")").withStyle(ChatFormatting.RED));
                return;
            }

            String cleaned = clean(reply, name);
            if (cleaned.isEmpty()) {
                session.setBusy(false);
                NeoKitsune.LOGGER.warn("LLM returned an empty reply");
                return;
            }

            // Small local models sometimes repeat a previous answer verbatim. Give the model one
            // chance to regenerate with the repeated text explicitly ruled out.
            if (session.isRecentReplyDuplicate(cleaned)) {
                NeoKitsune.LOGGER.debug("Detected repeated reply from {}; requesting a fresh response", name);
                List<ChatMessage> retryRequest = new ArrayList<>(request);
                retryRequest.add(new ChatMessage("user",
                        "Your draft exactly repeats one of your recent replies. Do not repeat or paraphrase "
                        + "that same response. Respond directly to the player's latest message with a "
                        + "different, specific answer. Repeated draft to avoid: " + cleaned));
                LlmClient.chat(retryRequest).whenComplete((retryReply, retryError) -> server.execute(() -> {
                    String regenerated = retryError == null ? clean(retryReply, name) : "";
                    if (regenerated.isBlank() || session.isRecentReplyDuplicate(regenerated)) {
                        regenerated = "I think I already said that. Let me try again—what part should we focus on?";
                    }
                    deliverReply(kitsune, player, text, name, session, server, regenerated);
                }));
                return;
            }

            deliverReply(kitsune, player, text, name, session, server, cleaned);
        }));
    }

    private static void deliverReply(Kitsune kitsune, ServerPlayer player, String text, String name,
                                     ChatSession session, MinecraftServer server, String reply) {
        session.setBusy(false);
        if (kitsune.isRemoved()) {
            return;
        }
        session.addExchange(text, reply);
        List<ChatMessage> summaryWindow = session.beginSummarization();
        if (summaryWindow != null) {
            session.setBusy(true);
            com.sevatar.neokitsune.memory.ConversationSummarizer.summarize(
                    summaryWindow, player.getName().getString(), name,
                    kitsune.getMemoryStore(), kitsune.level().getGameTime())
                    .whenComplete((success, summaryError) -> server.execute(() -> {
                        session.finishSummarization(summaryWindow, Boolean.TRUE.equals(success)
                                && summaryError == null);
                        session.setBusy(false);
                    }));
        }
        player.sendSystemMessage(whisperFrom(name, reply));
    }

    /**
     * The player's message with an out-of-character note in front of it. Kept in the user message
     * rather than as a second system message, because some chat templates (e.g. Qwen3) reject
     * system messages after the first. History stores only the plain text.
     */
    private static String withCue(String text, CharSequence cue) {
        if (cue.isEmpty()) {
            return text;
        }
        return "[Note for this reply only, not said by the player: " + cue
                + " Your mood now matters more than the tone of your earlier replies.]\n\n" + text;
    }

    /** Vanilla "<name> whispers to you: <text>" style, only for the speaker. */
    public static Component whisperFrom(String name, String text) {
        return Component.translatable("commands.message.display.incoming", name, text)
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
    }

    /** Same, with a translatable or styled message (e.g. fixed lines that skip the language model). */
    public static Component whisperFrom(String name, Component text) {
        return Component.translatable("commands.message.display.incoming", name, text)
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
    }

    /** Vanilla "You whisper to <name>: <text>" style, echoing what the player said. */
    public static Component whisperTo(String name, String text) {
        return Component.translatable("commands.message.display.outgoing", name, text)
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
    }

    private static String describe(Throwable cause) {
        String msg = cause.getMessage();
        if (msg == null || msg.isBlank()) {
            return cause.getClass().getSimpleName();
        }
        return msg.length() > 120 ? msg.substring(0, 120) + "..." : msg;
    }

    /** Strips reasoning blocks, a leading "Name:", wrapping quotes and newlines, and caps the length. */
    static String clean(String raw, String name) {
        String s = raw.replaceAll("(?s)<think>.*?</think>", "")
                // A reasoning block cut off by max_tokens never closes
                .replaceAll("(?s)<think>.*$", "")
                .trim();

        String prefix = name + ":";
        if (s.regionMatches(true, 0, prefix, 0, prefix.length())) {
            s = s.substring(prefix.length()).trim();
        }
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).trim();
        }

        s = s.replaceAll("\\s*\\R\\s*", " ").trim();

        int max = Config.MAX_REPLY_CHARS.get();
        if (s.codePointCount(0, s.length()) > max) {
            // Cut on a code point boundary so emoji/surrogate pairs aren't split
            s = s.substring(0, s.offsetByCodePoints(0, max)).trim() + "…";
        }
        return s;
    }
}
