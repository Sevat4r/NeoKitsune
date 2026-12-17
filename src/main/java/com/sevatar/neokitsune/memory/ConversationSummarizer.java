package com.sevatar.neokitsune.memory;

import java.util.ArrayList;
import java.util.List;

import com.sevatar.neokitsune.ai.ChatMessage;

/**
 * Deterministic conversation-window summarizer. It condenses the latest four completed exchanges
 * into a bounded episodic note; factual extraction remains the responsibility of MemoryStore.
 */
public final class ConversationSummarizer {
    private static final int WINDOW_MESSAGES = 8;
    private static final int MAX_SUMMARY_LENGTH = 220;

    private ConversationSummarizer() {
    }

    public static void summarize(List<ChatMessage> history, String playerName,
                                 MemoryStore memories, long timestamp) {
        if (history == null || history.size() < WINDOW_MESSAGES || memories == null) {
            return;
        }

        List<String> topics = new ArrayList<>();
        int start = Math.max(0, history.size() - WINDOW_MESSAGES);
        for (int i = start; i < history.size(); i++) {
            ChatMessage message = history.get(i);
            if ("user".equals(message.role())) {
                String text = message.content().replaceAll("\\s+", " ").trim();
                if (!text.isBlank()) {
                    topics.add(text.length() > 55 ? text.substring(0, 55) + "…" : text);
                }
            }
        }
        if (topics.isEmpty()) {
            return;
        }

        String summary = "Conversation with " + playerName + " covered: " + String.join("; ", topics);
        if (summary.length() > MAX_SUMMARY_LENGTH) {
            summary = summary.substring(0, MAX_SUMMARY_LENGTH - 1) + "…";
        }
        memories.remember(MemoryType.EPISODIC, summary, "conversation_summary", 2, timestamp);
    }
}
