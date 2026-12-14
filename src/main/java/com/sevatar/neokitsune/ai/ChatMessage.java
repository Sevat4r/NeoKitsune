package com.sevatar.neokitsune.ai;

/** One message in an OpenAI-style chat: role is "system", "user" or "assistant". */
public record ChatMessage(String role, String content) {
}
