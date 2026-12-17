package com.sevatar.neokitsune.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Conversation memory for one Kitsune. Only completed exchanges are stored
 * (a user message plus its reply). Not saved to disk. Server thread only.
 */
public class ChatSession {

    private final Deque<ChatMessage> history = new ArrayDeque<>();
    private boolean busy;
    private static final int SUMMARIZE_AT_MESSAGES = 10;
    private static final int KEEP_RECENT_MESSAGES = 4;
    private static final int MIN_MESSAGES_FOR_SUMMARY = 6;
    private static final int MAX_SUMMARY_TRIGGER_CHARS = 6000;
    private boolean summarizationPending;

    public boolean isBusy() {
        return busy;
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
    }

    public void addExchange(String userText, String reply) {
        history.addLast(new ChatMessage("user", userText));
        history.addLast(new ChatMessage("assistant", reply));
    }

    /** Her most recent reply, or null if she hasn't said anything yet. */
    @Nullable
    public String lastReply() {
        ChatMessage last = history.peekLast();
        return last != null && "assistant".equals(last.role()) ? last.content() : null;
    }

    public List<ChatMessage> snapshot() {
        return new ArrayList<>(history);
    }

    /** True when the model has already used this exact reply recently. */
    public boolean isRecentReplyDuplicate(String reply) {
        String candidate = normalizeReply(reply);
        if (candidate.isEmpty()) {
            return false;
        }
        int checked = 0;
        for (var iterator = history.descendingIterator(); iterator.hasNext() && checked < 6;) {
            ChatMessage message = iterator.next();
            if (!"assistant".equals(message.role())) {
                continue;
            }
            checked++;
            if (candidate.equals(normalizeReply(message.content()))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeReply(String reply) {
        return reply == null ? "" : reply.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("<[^>]*>", " ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }

    /**
     * Selects an older, complete-exchange prefix for summarization.
     * Normally triggers at ten messages; a large conversation can trigger earlier.
     * The newest four messages are retained as short-term conversational context.
     */
    @Nullable
    public List<ChatMessage> beginSummarization() {
        if (summarizationPending || history.size() < MIN_MESSAGES_FOR_SUMMARY) {
            return null;
        }

        int totalChars = history.stream().mapToInt(message -> message.content().length()).sum();
        if (history.size() < SUMMARIZE_AT_MESSAGES && totalChars < MAX_SUMMARY_TRIGGER_CHARS) {
            return null;
        }

        int keepCount = Math.min(KEEP_RECENT_MESSAGES, history.size() - 2);
        // Exchanges are always stored as user/assistant pairs, so this remains an even boundary.
        int summarizeCount = history.size() - keepCount;
        if (summarizeCount < 2) {
            return null;
        }

        List<ChatMessage> snapshot = snapshot();
        List<ChatMessage> selected = List.copyOf(snapshot.subList(0, summarizeCount));
        summarizationPending = true;
        return selected;
    }

    /** Drops only the exact selected prefix after a successful summary. */
    public void finishSummarization(List<ChatMessage> summarized, boolean success) {
        if (success && summarized != null && history.size() >= summarized.size()) {
            boolean matches = true;
            int index = 0;
            for (ChatMessage message : history) {
                if (index >= summarized.size()) break;
                if (!message.equals(summarized.get(index++))) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                for (int i = 0; i < summarized.size(); i++) history.removeFirst();
            }
        }
        summarizationPending = false;
    }

    public void clear() {
        history.clear();
        summarizationPending = false;
    }
}
