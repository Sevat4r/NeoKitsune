package com.sevatar.neokitsune.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

class ChatSessionTest {
    @Test
    void keepsTenRecentMessagesAndReturnsFullWindowForSummarization() {
        ChatSession session = new ChatSession();
        for (int i = 0; i < 5; i++) {
            session.addExchange("player " + i, "reply " + i);
        }

        List<ChatMessage> window = session.beginSummarization();
        assertNotNull(window);
        assertEquals(10, window.size());
        assertNull(session.beginSummarization());
        assertEquals(10, session.snapshot().size());
    }

    @Test
    void successfulSummaryRollsWindowForward() {
        ChatSession session = new ChatSession();
        for (int i = 0; i < 5; i++) session.addExchange("player " + i, "reply " + i);

        List<ChatMessage> window = session.beginSummarization();
        session.finishSummarization(window, true);

        assertTrue(session.snapshot().isEmpty());
        assertNull(session.beginSummarization());
    }

    @Test
    void failedSummaryRetainsWindowForRetry() {
        ChatSession session = new ChatSession();
        for (int i = 0; i < 5; i++) session.addExchange("player " + i, "reply " + i);

        List<ChatMessage> window = session.beginSummarization();
        session.finishSummarization(window, false);

        assertEquals(10, session.snapshot().size());
        assertNotNull(session.beginSummarization());
    }
}
