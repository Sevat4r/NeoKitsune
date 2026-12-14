package com.sevatar.neokitsune.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.sevatar.neokitsune.config.Config;

/**
 * Conversation memory for one Kitsune. Only completed exchanges are stored
 * (a user message plus its reply). Not saved to disk. Server thread only.
 */
public class ChatSession {

    private final Deque<ChatMessage> history = new ArrayDeque<>();
    private boolean busy;

    public boolean isBusy() {
        return busy;
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
    }

    public void addExchange(String userText, String reply) {
        history.addLast(new ChatMessage("user", userText));
        history.addLast(new ChatMessage("assistant", reply));
        int max = Config.MAX_HISTORY_MESSAGES.get();
        // Drop whole exchanges so the history never starts with a lone reply
        while (history.size() > max && history.size() >= 2) {
            history.removeFirst();
            history.removeFirst();
        }
    }

    public List<ChatMessage> snapshot() {
        return new ArrayList<>(history);
    }

    public void clear() {
        history.clear();
    }
}
