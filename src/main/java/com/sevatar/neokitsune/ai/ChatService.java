package com.sevatar.neokitsune.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;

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

        // Static part first (personality), then history, then the new message
        List<ChatMessage> request = new ArrayList<>();
        request.add(new ChatMessage("system", kitsune.buildSystemPrompt()));
        request.addAll(session.snapshot());
        request.add(new ChatMessage("user", text));

        session.setBusy(true);

        LlmClient.chat(request).whenComplete((reply, error) -> server.execute(() -> {
            session.setBusy(false);

            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null
                        ? error.getCause()
                        : error;
                NeoKitsune.LOGGER.error("LLM request failed", cause);
                player.sendSystemMessage(Component.literal("<" + name + "> (could not reach the language model: "
                        + cause.getClass().getSimpleName() + ")").withStyle(ChatFormatting.RED));
                return;
            }

            String cleaned = clean(reply, name);
            if (cleaned.isEmpty()) {
                NeoKitsune.LOGGER.warn("LLM returned an empty reply");
                return;
            }

            session.addExchange(text, cleaned);

            // The entity may have died or unloaded while we waited
            if (!kitsune.isRemoved()) {
                server.getPlayerList().broadcastSystemMessage(Component.literal("<" + name + "> " + cleaned), false);
            }
        }));
    }

    /** Strips reasoning blocks, a leading "Name:", wrapping quotes and newlines, and caps the length. */
    static String clean(String raw, String name) {
        String s = raw.replaceAll("(?s)<think>.*?</think>", "").trim();

        String prefix = name + ":";
        if (s.regionMatches(true, 0, prefix, 0, prefix.length())) {
            s = s.substring(prefix.length()).trim();
        }
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).trim();
        }

        s = s.replaceAll("\\s*\\R\\s*", " ").trim();

        int max = Config.MAX_REPLY_CHARS.get();
        if (s.length() > max) {
            s = s.substring(0, max).trim() + "…";
        }
        return s;
    }
}
