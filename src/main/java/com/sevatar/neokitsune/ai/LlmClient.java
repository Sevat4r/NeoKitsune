package com.sevatar.neokitsune.ai;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sevatar.neokitsune.config.Config;

/** Minimal client for an OpenAI-compatible /v1/chat/completions endpoint. */
public final class LlmClient {

    // HTTP/1.1: the default HTTP/2 sends an h2c upgrade on plain http://, which some local servers mishandle
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final Gson GSON = new Gson();

    private LlmClient() {
    }

    /**
     * Sends the messages and completes with the raw reply text. Call this from the server
     * thread (it reads config); the returned future completes on a background thread.
     */
    public static CompletableFuture<String> chat(List<ChatMessage> messages) {
        return chat(Config.MODEL.get(), messages, Config.TEMPERATURE.get(), Config.MAX_TOKENS.get());
    }

    /** Same as {@link #chat(List)} but with an explicit model and sampling settings. */
    public static CompletableFuture<String> chat(String model, List<ChatMessage> messages,
                                                 double temperature, int maxTokens) {
        String url = Config.API_URL.get();
        String apiKey = Config.API_KEY.get();
        int timeoutSeconds = Config.TIMEOUT_SECONDS.get();

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        JsonArray array = new JsonArray();
        for (ChatMessage message : messages) {
            JsonObject obj = new JsonObject();
            obj.addProperty("role", message.role());
            obj.addProperty("content", message.content());
            array.add(obj);
        }
        body.add("messages", array);
        body.addProperty("temperature", temperature);
        body.addProperty("max_tokens", maxTokens);
        body.addProperty("stream", false);

        HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder(URI.create(url));
        } catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(e);
        }
        builder.timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8));
        if (!apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }

        return HTTP.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(LlmClient::parseReply);
    }

    private static String parseReply(HttpResponse<String> response) {
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + abbreviate(response.body()));
        }
        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
        JsonArray choices = json.getAsJsonArray("choices");
        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("response has no choices");
        }
        JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
        JsonElement content = message == null ? null : message.get("content");
        if (content == null || content.isJsonNull()) {
            throw new IllegalStateException("response has no message content");
        }
        return content.getAsString();
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 200 ? text.substring(0, 200) + "..." : text;
    }
}
