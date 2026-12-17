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
    private static final int MAX_RECENT_MESSAGES = 10;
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
        // Keep a compact, whole-exchange window. Summarization is triggered at ten messages.
        while (history.size() > MAX_RECENT_MESSAGES && history.size() >= 2) {
            history.removeFirst();
            history.removeFirst();
        }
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

    /** Returns and locks a full ten-message window until summarization finishes. */
    @Nullable
    public List<ChatMessage> beginSummarization() {
        if (summarizationPending || history.size() < MAX_RECENT_MESSAGES) {
            return null;
        }
        summarizationPending = true;
        return snapshot();
    }

    /** Drops only the exact window that was successfully summarized. */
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
