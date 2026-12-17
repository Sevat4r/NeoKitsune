package com.sevatar.neokitsune.memory;

/** One evidence-backed long-term memory. */
public record MemoryEntry(
        MemoryType type,
        String content,
        String source,
        int importance,
        long createdAt,
        long lastReinforcedAt,
        int reinforcementCount
) {
    public MemoryEntry {
        if (type == null) {
            throw new IllegalArgumentException("Memory type cannot be null");
        }
        content = content == null ? "" : content.trim();
        source = source == null || source.isBlank() ? "unknown" : source.trim();
        importance = Math.max(1, Math.min(5, importance));
        reinforcementCount = Math.max(1, reinforcementCount);
        if (content.isEmpty()) {
            throw new IllegalArgumentException("Memory content cannot be blank");
        }
    }
}
