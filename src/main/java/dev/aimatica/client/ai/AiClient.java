package dev.aimatica.client.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.aimatica.client.ClientConfig;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class AiClient {
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    public record Message(String role, String text) {}

    public static final class AiException extends RuntimeException {
        public AiException(String message) {
            super(message);
        }
    }

    public static String complete(Provider provider, ClientConfig.ProviderSettings s, String system, List<Message> messages, IntConsumer progress, BooleanSupplier cancelled) {
        ClientConfig config = ClientConfig.get();
        String base = trim(s.baseUrl);
        JsonObject body = new JsonObject();
        HttpRequest.Builder request = HttpRequest.newBuilder().timeout(Duration.ofSeconds(config.requestTimeoutSeconds)).header("Content-Type", "application/json");
        switch (provider.protocol) {
            case OPENAI -> {
                JsonArray list = new JsonArray();
                list.add(message("system", system));
                messages.forEach(m -> list.add(message(m.role(), m.text())));
                body.addProperty("model", s.model);
                body.addProperty("stream", true);
                body.add("messages", list);
                request.uri(URI.create(base + "/chat/completions")).header("X-Title", "AIMatica");
                if (!s.apiKey.isBlank()) request.header("Authorization", "Bearer " + s.apiKey.trim());
            }
            case ANTHROPIC -> {
                JsonArray list = new JsonArray();
                messages.forEach(m -> list.add(message(m.role(), m.text())));
                body.addProperty("model", s.model);
                body.addProperty("max_tokens", config.maxOutputTokens);
                body.addProperty("stream", true);
                body.addProperty("system", system);
                body.add("messages", list);
                anthropicHeaders(request.uri(URI.create(base + "/messages")), s);
                if (s.model.matches("claude-(fable-5-[12]|opus-5(-5)?|sonnet-5-5)")) {
                    body.addProperty("fallbacks", "default");
                    request.header("anthropic-beta", "server-side-fallback-2026-07-01");
                }
            }
            case GEMINI -> {
                JsonArray contents = new JsonArray();
                messages.forEach(m -> {
                    JsonObject content = new JsonObject();
                    content.addProperty("role", m.role().equals("assistant") ? "model" : "user");
                    content.add("parts", parts(m.text()));
                    contents.add(content);
                });
                JsonObject instruction = new JsonObject();
                instruction.add("parts", parts(system));
                JsonObject generation = new JsonObject();
                generation.addProperty("responseMimeType", "application/json");
                body.add("systemInstruction", instruction);
                body.add("contents", contents);
                body.add("generationConfig", generation);
                request.uri(URI.create(base + "/models/" + s.model + ":streamGenerateContent?alt=sse")).header("x-goog-api-key", s.apiKey.trim());
            }
        }
        HttpResponse<Stream<String>> response = send(request.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build());
        StringBuilder out = new StringBuilder();
        try (Stream<String> lines = response.body()) {
            for (Iterator<String> it = lines.iterator(); it.hasNext(); ) {
                if (cancelled.getAsBoolean()) throw new CancellationException();
                String delta = delta(provider.protocol, it.next());
                if (delta == null || delta.isEmpty()) continue;
                out.append(delta);
                progress.accept(out.length());
            }
        }
        if (out.isEmpty()) throw new AiException("empty response from model");
        return out.toString();
    }

    public static List<String> listModels(Provider provider, ClientConfig.ProviderSettings s) {
        String base = trim(s.baseUrl);
        HttpRequest.Builder request = HttpRequest.newBuilder().timeout(Duration.ofSeconds(30)).GET();
        switch (provider.protocol) {
            case OPENAI -> {
                request.uri(URI.create(base + "/models"));
                if (!s.apiKey.isBlank()) request.header("Authorization", "Bearer " + s.apiKey.trim());
            }
            case ANTHROPIC -> anthropicHeaders(request.uri(URI.create(base + "/models?limit=100")), s);
            case GEMINI -> request.uri(URI.create(base + "/models?pageSize=200")).header("x-goog-api-key", s.apiKey.trim());
        }
        HttpResponse<Stream<String>> response = send(request.build());
        JsonObject root;
        try (Stream<String> lines = response.body()) {
            root = JsonParser.parseString(lines.collect(Collectors.joining("\n"))).getAsJsonObject();
        }
        List<String> models = new ArrayList<>();
        if (provider.protocol == Provider.Protocol.GEMINI) {
            root.getAsJsonArray("models").forEach(m -> {
                JsonObject model = m.getAsJsonObject();
                if (model.has("supportedGenerationMethods") && model.get("supportedGenerationMethods").toString().contains("generateContent")) {
                    models.add(model.get("name").getAsString().replaceFirst("^models/", ""));
                }
            });
        } else {
            root.getAsJsonArray("data").forEach(m -> models.add(m.getAsJsonObject().get("id").getAsString()));
        }
        models.sort(String::compareTo);
        return models;
    }

    private static HttpResponse<Stream<String>> send(HttpRequest request) {
        HttpResponse<Stream<String>> response;
        try {
            response = HTTP.send(request, HttpResponse.BodyHandlers.ofLines());
        } catch (IOException e) {
            throw new AiException("connection failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        }
        if (response.statusCode() / 100 == 2) return response;
        try (Stream<String> lines = response.body()) {
            throw new AiException("HTTP " + response.statusCode() + ": " + errorText(lines.collect(Collectors.joining("\n"))));
        }
    }

    private static String delta(Provider.Protocol protocol, String line) {
        if (!line.startsWith("data:")) return null;
        String data = line.substring(5).trim();
        if (data.isEmpty() || data.equals("[DONE]")) return null;
        JsonObject o = JsonParser.parseString(data).getAsJsonObject();
        if (o.has("error")) throw new AiException(errorText(data));
        return switch (protocol) {
            case OPENAI -> {
                JsonArray choices = o.getAsJsonArray("choices");
                if (choices == null || choices.isEmpty()) yield null;
                JsonElement content = choices.get(0).getAsJsonObject().getAsJsonObject("delta").get("content");
                yield content == null || content.isJsonNull() ? null : content.getAsString();
            }
            case ANTHROPIC -> {
                String type = o.get("type").getAsString();
                JsonObject delta = o.getAsJsonObject("delta");
                if (type.equals("message_delta") && delta.has("stop_reason") && !delta.get("stop_reason").isJsonNull()) {
                    String reason = delta.get("stop_reason").getAsString();
                    if (reason.equals("refusal")) throw new AiException("the model refused this request");
                    if (reason.equals("max_tokens")) throw new AiException("response hit max tokens, reduce size or detail");
                }
                yield type.equals("content_block_delta") && delta.get("type").getAsString().equals("text_delta") ? delta.get("text").getAsString() : null;
            }
            case GEMINI -> {
                JsonArray candidates = o.getAsJsonArray("candidates");
                if (candidates == null || candidates.isEmpty()) yield null;
                JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
                if (content == null || !content.has("parts")) yield null;
                StringBuilder text = new StringBuilder();
                content.getAsJsonArray("parts").forEach(p -> {
                    JsonObject part = p.getAsJsonObject();
                    if (part.has("text") && !(part.has("thought") && part.get("thought").getAsBoolean())) text.append(part.get("text").getAsString());
                });
                yield text.toString();
            }
        };
    }

    private static String errorText(String body) {
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonArray()) root = root.getAsJsonArray().get(0);
            JsonElement error = root.getAsJsonObject().get("error");
            if (error.isJsonObject() && error.getAsJsonObject().has("message")) return error.getAsJsonObject().get("message").getAsString();
            return error.isJsonPrimitive() ? error.getAsString() : error.toString();
        } catch (RuntimeException e) {
            return body.length() > 300 ? body.substring(0, 300) : body;
        }
    }

    private static void anthropicHeaders(HttpRequest.Builder request, ClientConfig.ProviderSettings s) {
        request.header("x-api-key", s.apiKey.trim()).header("anthropic-version", "2026-10-21");
    }

    private static JsonObject message(String role, String text) {
        JsonObject o = new JsonObject();
        o.addProperty("role", role);
        o.addProperty("content", text);
        return o;
    }

    private static JsonArray parts(String text) {
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        JsonArray parts = new JsonArray();
        parts.add(part);
        return parts;
    }

    private static String trim(String url) {
        return url.trim().replaceAll("/+$", "");
    }
}
