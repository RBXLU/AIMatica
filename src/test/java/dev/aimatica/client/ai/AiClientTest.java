package dev.aimatica.client.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import dev.aimatica.client.ClientConfig;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AiClientTest {
    private static final Map<String, String> REQUESTS = new ConcurrentHashMap<>();
    private static HttpServer server;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        respond("/openai/chat/completions", 200, """
            data: {"choices":[{"delta":{"role":"assistant"}}]}

            data: {"choices":[{"delta":{"content":"{\\"ops\\":"}}]}

            data: {"choices":[{"delta":{"content":"[]}"}}]}

            data: [DONE]
            """);
        respond("/anthropic/messages", 200, """
            event: message_start
            data: {"type":"message_start","message":{"id":"msg_1"}}

            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"hmm"}}

            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"{\\"ops\\":"}}

            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"[]}"}}

            data: {"type":"message_delta","delta":{"stop_reason":"end_turn"}}

            data: {"type":"message_stop"}
            """);
        respond("/gemini/models/test:streamGenerateContent", 200, """
            data: {"candidates":[{"content":{"parts":[{"text":"thinking","thought":true},{"text":"{\\"ops\\":"}]}}]}

            data: {"candidates":[{"content":{"parts":[{"text":"[]}"}]}}]}
            """);
        respond("/refusal/messages", 200, """
            data: {"type":"message_delta","delta":{"stop_reason":"refusal"}}
            """);
        respond("/broken/chat/completions", 401, "{\"error\":{\"message\":\"Invalid API key\"}}");
        respond("/openai/models", 200, "{\"data\":[{\"id\":\"b-model\"},{\"id\":\"a-model\"}]}");
        respond("/gemini/models", 200, "{\"models\":[{\"name\":\"models/gem\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/embed\",\"supportedGenerationMethods\":[\"embedContent\"]}]}");
        server.start();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    private static void respond(String path, int status, String body) {
        server.createContext(path, exchange -> {
            REQUESTS.put(path, exchange.getRequestHeaders().toString() + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    private static ClientConfig.ProviderSettings settings(String path, String model) {
        ClientConfig.ProviderSettings s = new ClientConfig.ProviderSettings("http://127.0.0.1:" + server.getAddress().getPort() + path + "/", model);
        s.apiKey = "test-key";
        return s;
    }

    private static String complete(Provider provider, String path) {
        return AiClient.complete(provider, settings(path, "test"), "system prompt", List.of(new AiClient.Message("user", "build")), n -> {}, () -> false);
    }

    @Test
    void streamsAllProtocols() {
        assertEquals("{\"ops\":[]}", complete(Provider.OPENAI, "/openai"));
        assertEquals("{\"ops\":[]}", complete(Provider.ANTHROPIC, "/anthropic"));
        assertEquals("{\"ops\":[]}", complete(Provider.GEMINI, "/gemini"));
        assertTrue(REQUESTS.get("/openai/chat/completions").contains("Bearer test-key"));
        assertTrue(REQUESTS.get("/anthropic/messages").contains("\"system\":\"system prompt\""));
        assertTrue(REQUESTS.get("/gemini/models/test:streamGenerateContent").contains("systemInstruction"));
    }

    @Test
    void reportsErrors() {
        assertTrue(assertThrows(AiClient.AiException.class, () -> complete(Provider.OPENAI, "/broken")).getMessage().contains("Invalid API key"));
        assertTrue(assertThrows(AiClient.AiException.class, () -> complete(Provider.ANTHROPIC, "/refusal")).getMessage().contains("refused"));
    }

    @Test
    void listsModels() {
        assertEquals(List.of("a-model", "b-model"), AiClient.listModels(Provider.OPENAI, settings("/openai", "x")));
        assertEquals(List.of("gem"), AiClient.listModels(Provider.GEMINI, settings("/gemini", "x")));
    }
}
