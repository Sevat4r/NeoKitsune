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
- A direct-address nickname is not routable after one use, but is established after repeated use.
- Common greetings do not become nicknames.
- A completed four-exchange window creates a bounded episodic summary.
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
11. Address Kitsune by a new nickname twice (for example, "Paw paw, are you there?"). After the second use, send another message beginning with that nickname while multiple owned companions are nearby; it should route to the companion that learned the nickname.
12. Complete four chat exchanges and inspect the memory tab for an episodic conversation summary. Confirm the summary is bounded and survives saving/reloading with the entity.

## Prototype limitations

- Conversation extraction and summaries are deterministic/rule-based and English-oriented; summaries condense recent user topics rather than using an LLM to infer hidden meaning.
- Nickname learning recognizes direct-address phrases at the beginning of a message. It requires two uses before a nickname can affect routing, and the first use is attributed to the currently selected companion (the nearest fallback if no known name matches).
- Episodic extraction currently relies on a small set of explicit first-person verbs.
- Relationship memories are currently captured from gift interactions; task milestones and other world events are not wired yet.
- Retrieval uses token overlap, not embeddings or semantic search.
- Memories are stored per Kitsune entity, not in a shared world database.
