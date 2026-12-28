package in.ritesh.aura;

import in.ritesh.aura.service.HistoryService;
import in.ritesh.aura.dto.request.HistoryRequest;
import in.ritesh.aura.dto.request.HistoryRequest.Turn;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@ActiveProfiles("historytest")
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:history;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
class HistoryTest {
    @Autowired HistoryService history;

    @Test void reopenContinueRetry() {
        var id = UUID.randomUUID();
        var first = new Turn("Hello", "Hi", "gemma");
        var next = new Turn("Next", "Yes", "qwen");
        history.save(id, new HistoryRequest(first, -1L, false));
        assertTrue(history.list().stream().anyMatch(chat -> chat.id.equals(id.toString())));
        history.save(id, new HistoryRequest(next, history.read(id).getRevision(), false));
        var retry = new Turn("Next", "Sure", "gemma");
        history.save(id, new HistoryRequest(retry, history.read(id).getRevision(), true));
        assertThrows(ResponseStatusException.class, () -> history.save(id, new HistoryRequest(first, 0L, false)));
        assertEquals(java.util.List.of(first, retry), history.read(id).getTurns());
    }

    @Test void replayAfterLostConfirmationDoesNotAppendOrAdvanceRevision() {
        var id = UUID.randomUUID();
        var first = new Turn("Hello", "Hi", "gemma");
        var next = new Turn("Continue", "Done", "qwen");
        var create = new HistoryRequest(first, -1L, false);
        var created = history.save(id, create);
        assertEquals(created.revision, history.save(id, create).revision);
        var append = new HistoryRequest(next, created.revision, false);
        var saved = history.save(id, append);
        var replay = history.save(id, append);
        assertEquals(saved.revision, replay.revision);
        assertEquals(saved.updatedAt, replay.updatedAt);
        assertEquals(java.util.List.of(first, next), history.read(id).getTurns());
        assertThrows(ResponseStatusException.class, () -> history.save(id, create));
    }

    @Test void staleDifferentTurnCannotOverwriteAnotherTab() {
        var id = UUID.randomUUID();
        var original = new Turn("Question", "Original", "gemma");
        var created = history.save(id, new HistoryRequest(original, -1L, false));
        var retry = new HistoryRequest(new Turn("Question", "New", "gemma"), created.revision, true);
        var saved = history.save(id, retry);
        assertEquals(saved.revision, history.save(id, retry).revision);
        for (var different : java.util.List.of(new Turn("Question", "New", "qwen"),
                new Turn("Question", "Other", "gemma"), new Turn("Other", "New", "gemma"))) {
            var error = assertThrows(ResponseStatusException.class,
                    () -> history.save(id, new HistoryRequest(different, created.revision, false)));
            assertEquals(409, error.getStatusCode().value());
        }
        assertEquals(java.util.List.of(retry.getTurn()), history.read(id).getTurns());
    }
}
