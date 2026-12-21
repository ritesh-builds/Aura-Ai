package in.ritesh.jarvis;

import in.ritesh.jarvis.dto.response.MemoryResponse;
import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.service.HistoryService;
import in.ritesh.jarvis.dto.request.HistoryRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ActiveProfiles("historytest")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:memories;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
class MemoryApiTest {
    @LocalServerPort int port;
    @Autowired HistoryService history;

    private RestClient api() {
        return RestClient.create("http://127.0.0.1:" + port + "/api/v1/memories");
    }

    private Map<String, Object> request(String key) {
        return new HashMap<>(Map.of("key", key, "content", "Use Hinglish", "type", "PREFERENCE",
                "importance", 7, "approved", true));
    }

    private MemoryResponse create(Map<String, Object> body) {
        var response = api().post().body(body).retrieve().toEntity(MemoryResponse.class);
        assertThat(response.getStatusCode().value()).isEqualTo(201);
        return response.getBody();
    }

    @Test
    void approvedFactCanBeEditedAndArchivedWithItsOriginalSource() {
        var source = UUID.randomUUID();
        history.save(source, new HistoryRequest(
                new HistoryRequest.Turn("Hello", "Hi", "test"), -1L, false));
        var body = request("User.Language");
        body.put("sourceConversationId", source);
        var saved = create(body);
        assertThat(saved.getKey()).isEqualTo("user.language");
        assertThat(saved.getStatus()).isEqualTo(MemoryStatus.ACTIVE);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(api().get().retrieve().body(MemoryResponse[].class))
                .extracting(MemoryResponse::getId).contains(saved.getId());

        body.remove("sourceConversationId");
        body.put("revision", saved.getRevision());
        body.put("content", "Use English");
        body.put("approved", false);
        String path = "/" + saved.getId();
        assertThrows(HttpClientErrorException.BadRequest.class,
                () -> api().put().uri(path).body(body).retrieve().toBodilessEntity());
        body.put("approved", true);
        var edited = api().put().uri(path).body(body).retrieve().body(MemoryResponse.class);
        assertThat(edited.getSourceConversationId()).isEqualTo(source.toString());
        assertThat(edited.getContent()).isEqualTo("Use English");
        assertThat(edited.getRevision()).isGreaterThan(saved.getRevision());
        assertThrows(HttpClientErrorException.Conflict.class,
                () -> api().put().uri(path).body(body).retrieve().toBodilessEntity());
        String archive = path + "/archive?revision=";
        assertThrows(HttpClientErrorException.Conflict.class,
                () -> api().patch().uri(archive + saved.getRevision()).retrieve().toBodilessEntity());
        var archived = api().patch().uri(archive + edited.getRevision()).retrieve().body(MemoryResponse.class);
        assertThat(archived.getStatus()).isEqualTo(MemoryStatus.ARCHIVED);
        assertThat(api().get().retrieve().body(MemoryResponse[].class))
                .extracting(MemoryResponse::getId).doesNotContain(saved.getId());
        assertThat(api().get().uri("?status=ARCHIVED").retrieve().body(MemoryResponse[].class))
                .extracting(MemoryResponse::getId).contains(saved.getId());
    }

    @Test
    void pagesFilteredResultsAndTreatsWildcardsLiterally() {
        var body = request("paging.alpha");
        body.put("content", "A unique 50%_off! phrase");
        var low = create(body);
        body.put("key", "paging.beta");
        body.put("importance", 10);
        body.put("content", "A unique 5000off! phrase");
        var high = create(body);
        body.put("key", "paging.gamma");
        body.put("type", "GOAL");
        create(body);

        String path = "/search?q=PAGING&type=PREFERENCE&size=1&sort=IMPORTANCE&page=";
        var first = api().get().uri(path + "0").retrieve().body(JsonNode.class);
        assertThat(first.get("totalElements").asInt()).isEqualTo(2);
        assertThat(first.get("totalPages").asInt()).isEqualTo(2);
        assertThat(first.at("/items/0/id").asLong()).isEqualTo(high.getId());
        var second = api().get().uri(path + "1").retrieve().body(JsonNode.class);
        assertThat(second.at("/items/0/id").asLong()).isEqualTo(low.getId());
        var match = api().get().uri("/search?q={text}", "50%_off!").retrieve().body(JsonNode.class);
        assertThat(match.get("size").asInt()).isEqualTo(20);
        assertThat(match.get("totalElements").asInt()).isOne();
        assertThat(match.at("/items/0/id").asLong()).isEqualTo(low.getId());
        var empty = api().get().uri(path + "2").retrieve().body(JsonNode.class);
        assertThat(empty.get("items").size()).isZero();
    }

    @Test
    void rejectsInvalidSearchParameters() {
        for (String query : java.util.List.of("size=101", "size=0", "page=-1", "sort=other", "type=BAD",
                "status=BAD", "q=" + "x".repeat(129))) {
            assertThrows(HttpClientErrorException.BadRequest.class,
                    () -> api().get().uri("/search?" + query).retrieve().toBodilessEntity(), query);
        }
    }

    @Test
    void restoresOnlyCurrentArchivedRevision() {
        var saved = create(request("restore.language"));
        String path = "/" + saved.getId();
        String restore = path + "/restore?revision=";
        var archived = api().patch().uri(path + "/archive?revision=" + saved.getRevision())
                .retrieve().body(MemoryResponse.class);
        var results = api().get().uri("/search?status=ARCHIVED&q=restore.language")
                .retrieve().body(JsonNode.class);
        assertThat(results.get("totalElements").asInt()).isOne();
        assertThrows(HttpClientErrorException.Conflict.class, () ->
                api().patch().uri(restore + saved.getRevision()).retrieve().toBodilessEntity());
        var restored = api().patch().uri(restore + archived.getRevision()).retrieve().body(MemoryResponse.class);
        assertThat(restored.getStatus()).isEqualTo(MemoryStatus.ACTIVE);
        assertThat(restored.getRevision()).isGreaterThan(archived.getRevision());
        assertThrows(HttpClientErrorException.Conflict.class, () ->
                api().patch().uri(restore + restored.getRevision()).retrieve().toBodilessEntity());
    }

    @Test
    void rejectsUnapprovedInvalidAndSensitiveFactsBeforeWriting() {
        var body = request("project.name");
        body.remove("approved");
        assertThrows(HttpClientErrorException.BadRequest.class, () -> create(body));
        body.put("approved", false);
        assertThrows(HttpClientErrorException.BadRequest.class, () -> create(body));
        body.put("approved", true);
        body.put("importance", 11);
        assertThrows(HttpClientErrorException.BadRequest.class, () -> create(body));
        body.put("importance", 4);
        for (String label : new String[]{"API key", "OTP", "password"}) {
            body.put("content", label + " placeholder");
            var error = assertThrows(HttpClientErrorException.BadRequest.class, () -> create(body));
            assertThat(error.getResponseBodyAsString()).doesNotContain("placeholder");
        }
        body.put("content", "AURA");
        body.put("sourceConversationId", UUID.randomUUID());
        assertThrows(HttpClientErrorException.NotFound.class, () -> create(body));
        body.remove("sourceConversationId");
        create(body);
        body.put("key", "PROJECT.NAME");
        assertThrows(HttpClientErrorException.Conflict.class, () -> create(body));
    }
}
