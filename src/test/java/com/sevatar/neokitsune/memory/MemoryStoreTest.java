package com.sevatar.neokitsune.memory;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

class MemoryStoreTest {

    @Test
    void explicitPreferenceCreatesSemanticMemory() {
        MemoryStore memories = new MemoryStore();
        memories.observeConversation("I really prefer spruce wood for building.", "Alex", 100L);

        assertEquals(1, memories.size());
        MemoryEntry entry = memories.snapshot().get(0);
        assertEquals(MemoryType.SEMANTIC, entry.type());
        assertTrue(entry.content().toLowerCase().contains("spruce wood"));
        assertEquals("explicit_conversation", entry.source());
    }

    @Test
    void explicitNegativePreferenceIsStoredAsDislike() {
        MemoryStore memories = new MemoryStore();
        memories.observeConversation("I don't like cobblestone walls.", "Alex", 150L);

        assertEquals(1, memories.size());
        assertTrue(memories.snapshot().get(0).content().contains("dislikes cobblestone walls"));
    }

    @Test
    void unrelatedMemoriesAreNotReturned() {
        MemoryStore memories = new MemoryStore();
        memories.remember(MemoryType.SEMANTIC, "Alex prefers spruce wood", "conversation", 4, 10L);

        assertTrue(memories.retrieve("nether fortress", 5).isEmpty());
        assertEquals("", memories.formatContext("nether fortress", 5));
    }

    @Test
    void sharedExperienceCreatesEpisodicMemory() {
        MemoryStore memories = new MemoryStore();
        memories.observeConversation("We explored an ancient city together.", "Alex", 200L);

        assertEquals(1, memories.size());
        assertEquals(MemoryType.EPISODIC, memories.snapshot().get(0).type());
        assertTrue(memories.snapshot().get(0).content().contains("explored"));
    }

    @Test
    void objectiveGameEventCreatesRelationshipMemory() {
        MemoryStore memories = new MemoryStore();
        memories.rememberRelationshipEvent("Alex gave Kitsune an iron sword.", 300L);

        MemoryEntry entry = memories.snapshot().get(0);
        assertEquals(MemoryType.RELATIONSHIP, entry.type());
        assertEquals("game_event", entry.source());
    }

    @Test
    void repeatedMemoryIsReinforcedInsteadOfDuplicated() {
        MemoryStore memories = new MemoryStore();
        memories.remember(MemoryType.SEMANTIC, "Player prefers spruce", "conversation", 3, 10L);
        MemoryEntry updated = memories.remember(MemoryType.SEMANTIC, " Player prefers SPRUCE ", "conversation", 4, 20L);

        assertEquals(1, memories.size());
        assertEquals(2, updated.reinforcementCount());
        assertEquals(4, updated.importance());
        assertEquals(10L, updated.createdAt());
        assertEquals(20L, updated.lastReinforcedAt());
    }

    @Test
    void retrievalRanksRelevantMemoriesAndPromptContextContainsThem() {
        MemoryStore memories = new MemoryStore();
        memories.remember(MemoryType.SEMANTIC, "Alex prefers spruce building blocks", "conversation", 4, 10L);
        memories.remember(MemoryType.EPISODIC, "Alex explored a desert temple", "conversation", 2, 20L);

        List<MemoryEntry> results = memories.retrieve("spruce house", 3);
        assertEquals(1, results.size());
        assertTrue(results.get(0).content().contains("spruce"));
        assertTrue(memories.formatContext("spruce house", 3).contains("[semantic]"));
    }

    @Test
    void capacityEvictsLowestImportanceOldestMemory() {
        MemoryStore memories = new MemoryStore(2);
        memories.remember(MemoryType.EPISODIC, "Old minor event", "test", 1, 1L);
        memories.remember(MemoryType.SEMANTIC, "Important preference", "test", 5, 2L);
        memories.remember(MemoryType.RELATIONSHIP, "Recent meaningful gift", "test", 4, 3L);

        assertEquals(2, memories.size());
        assertTrue(memories.snapshot().stream().noneMatch(entry -> entry.content().equals("Old minor event")));
    }

    @Test
    void restorePreservesTimestampsAndReinforcement() {
        MemoryStore original = new MemoryStore();
        original.remember(MemoryType.SEMANTIC, "Alex likes fishing", "explicit_conversation", 4, 50L);
        original.remember(MemoryType.SEMANTIC, "Alex likes fishing", "explicit_conversation", 4, 80L);

        MemoryStore loaded = new MemoryStore();
        loaded.restore(original.snapshot());

        assertEquals(1, loaded.size());
        MemoryEntry restored = loaded.snapshot().get(0);
        assertEquals(50L, restored.createdAt());
        assertEquals(80L, restored.lastReinforcedAt());
        assertEquals(2, restored.reinforcementCount());
    }

    @Test
    void vagueChatDoesNotCreateMemories() {
        MemoryStore memories = new MemoryStore();
        memories.observeConversation("Hello Kitsune, how are you today?", "Alex", 100L);
        assertTrue(memories.snapshot().isEmpty());
    }

    @Test
    void positionalVocativeDoesNotCreateNickname() {
        MemoryStore memories = new MemoryStore();
        memories.observeConversation("Do you want a cake, Paw paw?", "Alex", "Aoi", 100L);
        memories.observeConversation("Hello, can you help me?", "Alex", "Aoi", 200L);
        assertTrue(memories.establishedNicknames().isEmpty());
    }

    @Test
    void onlyModelEstablishedNicknameIsRoutable() {
        MemoryStore memories = new MemoryStore();
        memories.remember(MemoryType.RELATIONSHIP,
                "Possible nickname for Aoi: 'Paw paw'", "nickname_candidate", 2, 100L);
        assertTrue(memories.establishedNicknames().isEmpty());

        memories.rememberNickname("Paw paw", "Aoi", 200L);
        assertEquals(List.of("Paw paw"), memories.establishedNicknames());
    }

    @Test
    void rejectedNicknameIsRemovedFromActiveRouting() {
        MemoryStore memories = new MemoryStore();
        memories.rememberNickname("Paw paw", "Aoi", 50L);
        assertEquals(List.of("Paw paw"), memories.establishedNicknames());

        memories.rejectNickname("Paw paw", "Aoi", 100L);
        assertTrue(memories.establishedNicknames().isEmpty());
    }

    @Test
    void latestConversationSummaryIsAlwaysIncludedInPromptContext() {
        MemoryStore memories = new MemoryStore();
        memories.remember(MemoryType.EPISODIC, "We built a garden near the cottage.",
                "conversation_summary", 3, 100L);

        assertTrue(memories.formatContext("unrelated question", 3).contains("We built a garden"));
    }

    @Test
    void candidateAndRejectedNicknamesAreNeverIncludedInChatContext() {
        MemoryStore memories = new MemoryStore();
        memories.remember(MemoryType.RELATIONSHIP,
                "Possible nickname for Aoi: 'Paw paw'. Evidence: casual address.",
                "nickname_candidate", 2, 100L);
        memories.rejectNickname("Fox", "Aoi", 110L);

        assertFalse(memories.formatContext("Paw paw Fox", 5).contains("Possible nickname"));
        assertFalse(memories.formatContext("Paw paw Fox", 5).contains("rejected nickname"));
    }

    @Test
    void rollingConversationSummaryReplacesPreviousVersion() {
        MemoryStore memories = new MemoryStore();
        memories.replaceConversationSummary("We built a garden.", 100L);
        memories.replaceConversationSummary("We built a garden and explored a village.", 200L);

        List<MemoryEntry> summaries = memories.snapshot().stream()
                .filter(entry -> entry.source().equals("conversation_summary"))
                .toList();
        assertEquals(1, summaries.size());
        assertEquals("We built a garden and explored a village.", summaries.get(0).content());
        assertEquals("We built a garden and explored a village.", memories.latestConversationSummary());
    }

    @Test
    void blankMemoryIsRejected() {
        MemoryStore memories = new MemoryStore();
        assertThrows(IllegalArgumentException.class,
                () -> memories.remember(MemoryType.SEMANTIC, "  ", "test", 2, 1L));
    }
}
