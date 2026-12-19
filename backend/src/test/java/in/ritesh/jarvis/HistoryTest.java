package in.ritesh.jarvis;

import in.ritesh.jarvis.service.HistoryService;
import in.ritesh.jarvis.service.HistoryService.*;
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
        history.save(id, new Change(first, -1, false));
        assertEquals(id.toString(), history.list().getFirst().id);
        history.save(id, new Change(next, history.read(id).revision(), false));
        var retry = new Turn("Next", "Sure", "gemma");
        history.save(id, new Change(retry, history.read(id).revision(), true));
        assertThrows(ResponseStatusException.class, () -> history.save(id, new Change(first, 0, false)));
        assertEquals(java.util.List.of(first, retry), history.read(id).turns());
    }
}
