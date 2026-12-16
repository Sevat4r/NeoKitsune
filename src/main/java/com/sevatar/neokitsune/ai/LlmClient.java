package com.sevatar.neokitsune.ai;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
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
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.config.Config;

/** Minimal client for an OpenAI-compatible /v1/chat/completions endpoint. */
public final class LlmClient {

    // HTTP/1.1: the default HTTP/2 sends an h2c upgrade on plain http://, which some local servers mishandle
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final Gson GSON = new Gson();
    private static final String ENV_PREFIX = "env:";
    // Warn once per missing variable, not on every message
    private static volatile String warnedMissingEnv;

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
        String apiKey = resolveApiKey();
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

    /**
     * The configured key, with env:NAME read from the environment. Empty if none.
     * Never logged and never put into error messages.
     */
    static String resolveApiKey() {
        String raw = Config.API_KEY.get().trim();
        if (!raw.regionMatches(true, 0, ENV_PREFIX, 0, ENV_PREFIX.length())) {
            return raw;
        }
        String name = raw.substring(ENV_PREFIX.length()).trim();
        String value = name.isEmpty() ? null : System.getenv(name);
        if (value == null || value.isBlank()) {
            if (!name.equals(warnedMissingEnv)) {
                warnedMissingEnv = name;
                NeoKitsune.LOGGER.warn("apiKey is set to env:{} but that environment variable is empty; "
                        + "sending requests without a key", name);
            }
            return "";
        }
        return value.trim();
    }

    /**
     * Server start: warns if a key would travel unencrypted over the internet. Local and LAN
     * addresses are fine (and so is anything over https).
     */
    public static void checkEndpoint() {
        String url = Config.API_URL.get();
        if (resolveApiKey().isEmpty()) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return; // reported when the first request fails
        }
        if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || isPrivateHost(uri.getHost())) {
            return;
        }
        NeoKitsune.LOGGER.warn("apiUrl {} uses plain http to a public address: the API key and every chat "
                + "message are sent unencrypted. Put an https reverse proxy (e.g. Caddy or nginx) in front of "
                + "LM Studio and use an https:// URL.", uri.getScheme() + "://" + uri.getHost());
    }

    private static boolean isPrivateHost(String host) {
        if (host.equalsIgnoreCase("localhost") || host.endsWith(".local") || host.endsWith(".lan")) {
            return true;
        }
        try {
            // Literal IPs only: no DNS lookup on the server thread
            if (!host.matches("[0-9.]+") && !host.contains(":")) {
                return false;
            }
            InetAddress address = InetAddress.getByName(host);
            return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                    // 100.64.0.0/10: carrier-grade NAT, also used by Tailscale
                    || (address.getAddress().length == 4 && (address.getAddress()[0] & 0xFF) == 100
                    && (address.getAddress()[1] & 0xC0) == 64);
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static String parseReply(HttpResponse<String> response) {
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new IllegalStateException("HTTP " + response.statusCode()
                    + ": the server rejected the API key (check apiKey in neokitsune-common.toml)");
        }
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
