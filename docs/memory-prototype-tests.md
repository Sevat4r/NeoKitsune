# Long-term memory prototype test plan

## Automated tests

Run:

```bash
./gradlew test
./gradlew build
```

`MemoryStoreTest` covers:
- Explicit positive and negative player preferences become semantic memories.
- A clearly described shared experience becomes an episodic memory.
- A game-observed relationship event becomes a relationship memory.
- Repeated facts reinforce an existing entry instead of creating duplicates.
- Retrieval returns matching memories and excludes unrelated memories.
- Capacity pruning removes the least important, oldest entry first.
- Snapshot/restore preserves timestamps and reinforcement counts.
- Vague conversation does not create memories.
- Positional nickname parsing is removed: a trailing vocative such as "Paw paw" is not confused with the sentence prefix.
- Candidate/rejected nicknames are not routable; only a model-established nickname is routable.
- Candidate/rejected nickname records are excluded from conversational retrieval; normal chat prompts explicitly distinguish the player from the companion.
- Exact recent assistant replies are detected after normalization and trigger one regeneration attempt before delivery.
- Explicit nickname rejection removes the active routing nickname.
- The latest conversation summary is always included alongside relevant retrieved memories.
- Hybrid summarization normally triggers at ten messages, or earlier when the conversation exceeds the character budget.
- The older complete-exchange prefix is summarized while the newest four messages remain in short-term context.
- Failed summarization preserves the selected prefix for retry.
- A successful summary removes only the exact summarized prefix.
- New summary batches are merged with the previous long-term summary, replacing the prior rolling summary rather than accumulating stale copies.
- Blank memory content is rejected.

## In-game integration checks

1. Spawn or load a Kitsune owned by the test player.
2. Chat: `I prefer spruce wood for building.`
3. Chat again: `Can you help me build a spruce house?`
4. Check the server log or temporarily inspect `kitsune.getMemoryStore().snapshot()`: one semantic memory should mention the spruce preference, and the next prompt should include it.
5. Chat: `We explored an ancient city together.`
6. Confirm an episodic memory is added and is recalled by a later message about the ancient city.
7. Give Kitsune an accepted gift. Confirm a relationship memory records the gift event.
8. Save and exit the world; reload it and inspect `getMemoryStore().snapshot()`. The entries, timestamps and reinforcement counts should remain.
9. Ask an unrelated question, such as about a nether fortress, and verify that the spruce/ancient-city memories are not injected into that prompt.
10. Repeat the same preference statement and confirm the store reinforces the existing fact rather than adding a duplicate.
11. Tell Kitsune explicitly, "I'll call you Paw paw." After the model summarizes the conversation, verify that the nickname is established and routable. A casual address alone should remain a candidate or be ignored.
12. Correct/reject a previously established nickname and verify that it no longer routes to that companion.
13. Complete five chat exchanges (ten messages). Verify that the first six messages are summarized and the newest four remain in short-term chat context.
14. Send enough long messages to exceed the character budget before ten messages. Verify that summarization starts early while retaining the newest four messages.
15. Complete another summary cycle. Verify that the previous long-term summary is incorporated into the new one and only one rolling summary remains.
16. Temporarily stop LM Studio during summarization. Verify the selected older messages are retained and the chat session can retry after the endpoint is available.

## Prototype limitations

- Conversation summaries and structured memory extraction use the configured LM Studio chat model. Output is validated as JSON; malformed responses are rejected and the selected conversation prefix is retained. The trigger is hybrid: ten messages or a 6,000-character budget, with four newest messages kept in short-term context.
- Nickname interpretation is model-based and considers the complete conversation. Only the explicit "established" state affects routing; candidates and rejected names do not.
- Episodic extraction currently relies on a small set of explicit first-person verbs.
- Relationship memories are currently captured from gift interactions; task milestones and other world events are not wired yet.
- Retrieval uses token overlap, not embeddings or semantic search.
- Memories are stored per Kitsune entity, not in a shared world database.
