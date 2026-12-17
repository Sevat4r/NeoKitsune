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
- Explicit nickname rejection removes the active routing nickname.
- The latest conversation summary is always included alongside relevant retrieved memories.
- A ten-message rolling chat window is retained until the model successfully summarizes it.
- Failed summarization preserves the current window for retry.
- A successful summary clears only the summarized window.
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
13. Complete five chat exchanges (ten messages). Verify that LM Studio is asked to summarize the whole window, the resulting summary/facts appear in the memory tab, and the next chat uses the rolling summary with the new recent window.
14. Temporarily stop LM Studio during summarization. Verify the current ten-message window is retained and the chat session can retry after the endpoint is available.

## Prototype limitations

- Conversation summaries and structured memory extraction use the configured LM Studio chat model. Output is validated as JSON; malformed responses are rejected and the conversation window is retained.
- Nickname interpretation is model-based and considers the complete conversation. Only the explicit "established" state affects routing; candidates and rejected names do not.
- Episodic extraction currently relies on a small set of explicit first-person verbs.
- Relationship memories are currently captured from gift interactions; task milestones and other world events are not wired yet.
- Retrieval uses token overlap, not embeddings or semantic search.
- Memories are stored per Kitsune entity, not in a shared world database.
