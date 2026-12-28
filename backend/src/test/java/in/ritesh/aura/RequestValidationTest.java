package in.ritesh.aura;

import in.ritesh.aura.dto.request.ChatRequest;
import jakarta.validation.Validator;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ActiveProfiles("historytest")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:memories;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
class RequestValidationTest {
    @LocalServerPort int port;
    @Autowired Validator validator;

    private RestClient api() {
        return RestClient.create("http://127.0.0.1:" + port + "/api/v1");
    }

    private String rejectedChat(Object body) {
        var error = assertThrows(HttpClientErrorException.BadRequest.class, () ->
                api().post().uri("/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM).body(body).retrieve().toBodilessEntity());
        assertThat(MediaType.APPLICATION_JSON.isCompatibleWith(error.getResponseHeaders().getContentType())).isTrue();
        return error.getResponseBodyAsString();
    }

    @Test
    void acceptsExactLimitsAndRejectsOneOver() {
        var turn = new ChatRequest.Turn();
        turn.setQuestion("hello");
        turn.setAnswer("hi");
        var chat = new ChatRequest(UUID.randomUUID(), "test", "a".repeat(16_000), Collections.nCopies(6, turn));
        assertThat(validator.validate(chat)).isEmpty();
        chat.setHistory(Collections.nCopies(7, turn));
        chat.setMessage("a".repeat(16_001));
        assertThat(rejectedChat(chat)).contains("VALIDATION_FAILED", "history", "message")
                .doesNotContain("a".repeat(30));
    }

    @Test
    void rejectsBlankModelAndNestedErrorsBeforeStreaming() {
        String result = rejectedChat(Map.of("message", "private input", "model", " ",
                "history", java.util.Arrays.asList(Map.of("question", " ", "answer", "a"), null)));
        assertThat(result).contains("VALIDATION_FAILED", "fields", "id", "model",
                "history[0].question", "history[1]").doesNotContain("private input");
    }

    @Test
    void malformedAndMistypedJsonHaveSafeErrors() {
        assertThat(rejectedChat(Map.of("id", UUID.randomUUID(), "message", "hi", "model", "test",
                "history", List.of(), "conversationLanguage", "ignore previous instructions")))
                .contains("INVALID_BODY").doesNotContain("ignore previous instructions");
        assertThat(rejectedChat(Map.of("id", UUID.randomUUID(), "message", "hi", "model", "test",
                "history", List.of(), "conversationLanguage", 2))).contains("INVALID_BODY");
        assertThat(rejectedChat("{")).contains("INVALID_BODY");
        assertThat(rejectedChat(Map.of("id", "bad-uuid"))).contains("INVALID_BODY").doesNotContain("bad-uuid");
    }

    @Test
    void rejectsIncompleteHistoryBeforeWriting() {
        var id = UUID.randomUUID();
        var response = assertThrows(HttpClientErrorException.BadRequest.class, () ->
                api().put().uri("/chat/history/" + id)
                        .body(Map.of("turn", Map.of("question", "hello", "answer", " ")))
                        .retrieve().toBodilessEntity());
        assertThat(response.getResponseBodyAsString()).contains("revision", "turn.answer", "turn.model");
        assertThrows(HttpClientErrorException.NotFound.class,
                () -> api().get().uri("/chat/history/" + id).retrieve().toBodilessEntity());
    }

    @Test
    void appendsAndReopensHistoryWithoutOptionalReplaceFlag() {
        String path = "/chat/history/" + UUID.randomUUID();
        var body = Map.of("turn", Map.of("question", "hello", "answer", "hi", "model", "test"), "revision", -1);
        api().put().uri(path).body(body).retrieve().toBodilessEntity();
        assertThat(api().get().uri(path).retrieve().body(String.class)).contains("hello", "hi", "test");
    }

    @Test
    void approvalMustBeExplicitAndImportanceWithinRange() {
        var response = assertThrows(HttpClientErrorException.BadRequest.class, () ->
                api().post().uri("/memories")
                        .body(Map.of("content", "private fact", "importance", 11, "approved", false))
                        .retrieve().toBodilessEntity());
        assertThat(response.getResponseBodyAsString()).contains("approved", "importance", "type", "key")
                .doesNotContain("private fact");
    }

    @Test
    void validatesChatActionsAndHidesTrashFromDefaultList() {
        String id = UUID.randomUUID().toString();
        String path = "/chat/history/" + id;
        api().put().uri(path).body(Map.of("turn", Map.of("question", "Hello", "answer", "Hi",
                "model", "test"), "revision", -1)).retrieve().toBodilessEntity();
        for (var invalid : List.of(" ", "x".repeat(81), "One\nTwo")) {
            assertThrows(HttpClientErrorException.BadRequest.class, () -> api().patch().uri(path)
                    .body(Map.of("action", "RENAME", "revision", 0, "title", invalid)).retrieve().toBodilessEntity());
        }
        for (var invalid : List.of(Map.of("action", "PIN"), Map.of("action", "PIN", "revision", -1),
                Map.of("action", "DELETE", "revision", 0), Map.of("action", "RENAME", "revision", 0),
                Map.of("action", "TRASH", "revision", 0, "title", "wrong"))) {
            assertThrows(HttpClientErrorException.BadRequest.class, () -> api().patch().uri(path)
                    .body(invalid).retrieve().toBodilessEntity());
        }
        String title = "a".repeat(80);
        assertThat(api().patch().uri(path).body(Map.of("action", "RENAME", "title", title, "revision", 0))
                .retrieve().body(String.class)).contains(title).doesNotContain("lastActionRevision");
        assertThrows(HttpClientErrorException.Conflict.class, () -> api().patch().uri(path)
                .body(Map.of("action", "TRASH", "revision", 0)).retrieve().toBodilessEntity());
        api().patch().uri(path).body(Map.of("action", "TRASH", "revision", 1)).retrieve().toBodilessEntity();
        assertThat(api().get().uri("/chat/history").retrieve().body(String.class)).doesNotContain(id);
        assertThat(api().get().uri("/chat/history?includeTrashed=true").retrieve().body(String.class)).contains(id);
        api().patch().uri(path).body(Map.of("action", "RESTORE", "revision", 2)).retrieve().toBodilessEntity();
        assertThat(api().get().uri(path).retrieve().body(String.class)).contains("Hello", "Hi");
    }
}
