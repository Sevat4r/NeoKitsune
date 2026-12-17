package com.sevatar.neokitsune.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.config.Config;

/**
 * Conversation memory for one Kitsune. Only completed exchanges are stored
 * (a user message plus its reply). Not saved to disk. Server thread only.
 */
public class ChatSession {

    private final Deque<ChatMessage> history = new ArrayDeque<>();
    private boolean busy;
    private int completedExchanges;

    public boolean isBusy() {
        return busy;
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
    }

    public void addExchange(String userText, String reply) {
        completedExchanges++;
        history.addLast(new ChatMessage("user", userText));
        history.addLast(new ChatMessage("assistant", reply));
        int max = Config.MAX_HISTORY_MESSAGES.get();
        // Drop whole exchanges so the history never starts with a lone reply
        while (history.size() > max && history.size() >= 2) {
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

    /** True once after each four completed exchanges, independent of bounded history size. */
    public boolean shouldSummarize() {
        return completedExchanges > 0 && completedExchanges % 4 == 0;
    }

    public void clear() {
        history.clear();
        completedExchanges = 0;
    }
}
