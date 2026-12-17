package com.sevatar.neokitsune.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

class ChatSessionTest {
    @Test
    void summarizesOlderSixMessagesAndKeepsNewestFour() {
        ChatSession session = new ChatSession();
        for (int i = 0; i < 5; i++) {
            session.addExchange("player " + i, "reply " + i);
        }

        List<ChatMessage> window = session.beginSummarization();
        assertNotNull(window);
        assertEquals(6, window.size());
        assertEquals("player 0", window.get(0).content());
        assertEquals("reply 2", window.get(5).content());
        assertNull(session.beginSummarization());
        assertEquals(10, session.snapshot().size());

        session.finishSummarization(window, true);
        assertEquals(4, session.snapshot().size());
        assertEquals("player 3", session.snapshot().get(0).content());
        assertEquals("reply 4", session.snapshot().get(3).content());
        // Deduplication remembers replies even after their chat messages roll into long-term memory.
        assertTrue(session.isRecentReplyDuplicate("reply 0"));
    }

    @Test
    void characterBudgetCanTriggerBeforeTenMessages() {
        ChatSession session = new ChatSession();
        session.addExchange("x".repeat(6100), "reply 0");
        session.addExchange("player 1", "reply 1");
        session.addExchange("player 2", "reply 2");

        List<ChatMessage> window = session.beginSummarization();
        assertNotNull(window);
        assertEquals(2, window.size());
        assertEquals(6, session.snapshot().size());

        session.finishSummarization(window, true);
        assertEquals(4, session.snapshot().size());
    }

    @Test
    void failedSummaryRetainsMessagesForRetry() {
        ChatSession session = new ChatSession();
        for (int i = 0; i < 5; i++) session.addExchange("player " + i, "reply " + i);

        List<ChatMessage> window = session.beginSummarization();
        assertNotNull(window);
        session.finishSummarization(window, false);

        assertEquals(10, session.snapshot().size());
        assertNotNull(session.beginSummarization());
    }

    @Test
    void detectsExactRecentReplyEvenWithDifferentPunctuationAndSpacing() {
        ChatSession session = new ChatSession();
        session.addExchange("Hello", "That's wonderful! I would love to help you.");
        session.addExchange("Another question", "The weather is lovely today.");

        assertTrue(session.isRecentReplyDuplicate("THAT'S wonderful, I would love to help you"));
        assertFalse(session.isRecentReplyDuplicate("Let's build a house together."));
    }

    @Test
    void doesNotSummarizeBeforeMinimumOrNormalThreshold() {
        ChatSession session = new ChatSession();
        for (int i = 0; i < 2; i++) session.addExchange("player " + i, "reply " + i);
        assertNull(session.beginSummarization());

        session.addExchange("player 2", "reply 2");
        assertNull(session.beginSummarization());
    }
}
