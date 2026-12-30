package in.ritesh.aura;

import com.sun.net.httpserver.HttpServer;
import in.ritesh.aura.dto.response.ModelCatalog;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.ai.ollama.chat.model=test:9b", "aura.chat.fast-greetings=true"})
class ModelCatalogTest {
    private static HttpServer stub;
    private static volatile String tags;
    private static final AtomicInteger inspections = new AtomicInteger();
    private static final Map<String, String> info = Map.of(
            "test:9b", """
                    {"capabilities":["completion","vision"],"model_info":{"general.architecture":"test","test.context_length":8192}}
                    """,
            "embed", """
                    {"capabilities":["embedding"]}
                    """);

    @LocalServerPort int port;

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry properties) throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/api/", request -> {
            String body = new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String reply = tags;
            if (request.getRequestURI().getPath().equals("/api/show")) {
                inspections.incrementAndGet();
                reply = info.entrySet().stream().filter(e -> body.contains(e.getKey()))
                        .map(Map.Entry::getValue).findFirst().orElse(null);
            }
            byte[] bytes = (reply == null ? "private upstream detail" : reply).getBytes(StandardCharsets.UTF_8);
            request.getResponseHeaders().add("Content-Type", "application/json");
            request.sendResponseHeaders(reply == null ? 500 : 200, bytes.length);
            try (var out = request.getResponseBody()) { out.write(bytes); }
        });
        stub.start();
        properties.add("spring.ai.ollama.base-url", () -> "http://127.0.0.1:" + stub.getAddress().getPort());
    }

    @AfterAll
    static void closeStub() {
        stub.stop(0);
    }

    private RestClient.ResponseSpec getModels() {
        return RestClient.create().get().uri("http://127.0.0.1:" + port + "/api/v1/models").retrieve();
    }

    @Test
    void returnsGreetingWhenCatalogIsUnavailable() {
        tags = null;
        var result = RestClient.create().post().uri("http://127.0.0.1:" + port + "/api/v1/chat/stream")
                .body(Map.of("id", java.util.UUID.randomUUID(), "message", "Hi!",
                        "model", "test:9b", "history", java.util.List.of()))
                .retrieve().body(String.class);
        assertThat(result).containsSubsequence("event:token", "event:complete").doesNotContain("event:error");
    }

    @Test
    void rejectsUnlistedModelBeforeInference() {
        tags = "{\"models\":[]}";
        var result = RestClient.create().post().uri("http://127.0.0.1:" + port + "/api/v1/chat/stream")
                .body(Map.of("id", java.util.UUID.randomUUID(), "message", "Hello, explain dependency injection",
                        "model", "remote:cloud", "history", java.util.List.of()))
                .retrieve().body(String.class);
        assertThat(result).contains("event:error", "installed local chat model").doesNotContain("event:token");
    }

    @Test
    void exposesOnlyLocalChatModelsAndGroupsAliasesBeforeInspection() {
        inspections.set(0);
        tags = """
                {"models":[{"name":"test:latest","digest":"same"},{"name":"test:9b","digest":"same"},
                {"name":"embed"},{"name":"remote","remote_host":"example.com"},{"name":"broken"}]}
                """;
        var result = getModels().body(ModelCatalog.class);
        assertThat(result.getDefaultModel()).isEqualTo("test:9b");
        assertThat(result.getModels()).hasSize(1);
        assertThat(result.getModels().getFirst().getAliases()).containsExactly("test:latest");
        assertThat(result.getModels().getFirst().getContextLength()).isEqualTo(8192);
        assertThat(result.getUnavailableCount()).isOne();
        assertThat(inspections).hasValue(3);
    }

    @Test
    void handlesEmbeddingOnlyLibrary() {
        tags = """
                {"models":[{"name":"embed"}]}
                """;
        var result = getModels().body(ModelCatalog.class);
        assertThat(result.getModels()).isEmpty();
        assertThat(result.getDefaultModel()).isNull();
    }

    @Test
    void reportsProviderFailureWithoutLeakingItsResponse() {
        tags = null;
        var error = assertThrows(HttpServerErrorException.BadGateway.class,
                () -> getModels().toBodilessEntity());
        assertThat(error.getResponseBodyAsString()).contains("MODEL_DISCOVERY_FAILED")
                .doesNotContain("private upstream detail");
    }
}
