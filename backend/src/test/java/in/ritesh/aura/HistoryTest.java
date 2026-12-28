package in.ritesh.aura;

import in.ritesh.aura.service.HistoryService;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.repository.LanguagePreferenceRepository;
import org.springframework.transaction.annotation.Transactional;
import in.ritesh.aura.dto.request.HistoryActionRequest;
import in.ritesh.aura.dto.request.HistoryActionRequest.Action;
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
    @Autowired LanguagePreferenceRepository preferences;

    @Test @Transactional
    void defaultLanguageIsIndependentOfSavedChatLanguage() {
        assertEquals(ResponseLanguage.AUTO, preferences.read());
        assertTrue(preferences.save(ResponseLanguage.HINGLISH));
        assertEquals(ResponseLanguage.HINGLISH, preferences.read());
    }

    @Test void reopeningAndRetryPreserveLanguageAndRespectConflicts() {
        var id = UUID.randomUUID();
        var change = new HistoryRequest(new Turn("Hello", "Hi", "gemma"), -1L, false);
        change.setConversationLanguage(ResponseLanguage.HINGLISH);
        var saved = history.save(id, change);
        assertEquals(ResponseLanguage.HINGLISH, history.read(id).getConversationLanguage());
        assertEquals(saved.revision, history.save(id, change).revision);
        change.setConversationLanguage(ResponseLanguage.ENGLISH);
        assertThrows(ResponseStatusException.class, () -> history.save(id, change));
        history.save(id, new HistoryRequest(new Turn("Next", "Yes", "qwen"), saved.revision, false));
        assertEquals(ResponseLanguage.HINGLISH, history.read(id).getConversationLanguage());
    }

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

    private HistoryActionRequest change(Action action, long revision) {
        var request = new HistoryActionRequest();
        request.setAction(action);
        request.setRevision(revision);
        return request;
    }

    @Test void metadataEditsDoNotAcknowledgeStaleMessagesOrChangeActivityTime() {
        var id = UUID.randomUUID();
        var first = new Turn("Question", "Answer", "gemma");
        var original = history.save(id, new HistoryRequest(first, -1L, false));
        var pin = change(Action.PIN, original.revision);
        var pinned = history.manage(id, pin);
        assertNotNull(pinned.pinnedAt);
        assertEquals(original.updatedAt, pinned.updatedAt);
        assertEquals(original.revision + 1, pinned.revision.longValue());
        assertThrows(ResponseStatusException.class, () -> history.manage(id, pin));
        var stale = new HistoryRequest(first, original.revision, false);
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> history.save(id, stale))
                .getStatusCode().value());
        var unpinned = history.manage(id, change(Action.UNPIN, pinned.revision));
        assertNull(unpinned.pinnedAt);
        var rename = change(Action.RENAME, unpinned.revision);
        rename.setTitle("  Notes  ");
        var renamed = history.manage(id, rename);
        assertEquals("Notes", renamed.title);
        var append = new HistoryRequest(new Turn("Next", "Reply", "qwen"), renamed.revision, false);
        var continued = history.save(id, append);
        assertEquals("Notes", continued.title);
        assertEquals(continued.revision, history.save(id, append).revision);
        assertEquals(2, history.read(id).getTurns().size());
    }

    @Test void restorePreservesMessagesLanguageAndPin() {
        var id = UUID.randomUUID();
        var first = new HistoryRequest(new Turn("Hello", "Hi", "gemma"), -1L, false);
        first.setConversationLanguage(ResponseLanguage.HINGLISH);
        var saved = history.save(id, first);
        var pin = history.manage(id, change(Action.PIN, saved.revision));
        var trashed = history.manage(id, change(Action.TRASH, pin.revision));
        assertNotNull(trashed.trashedAt);
        assertFalse(history.list().stream().anyMatch(c -> c.id.equals(id.toString())));
        assertTrue(history.list(true).stream().anyMatch(c -> c.id.equals(id.toString())));
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> history.read(id)).getStatusCode().value());
        var write = new HistoryRequest(first.getTurn(), trashed.revision, false);
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> history.save(id, write)).getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> history.manage(id, change(Action.UNPIN, trashed.revision)));
        var restored = history.manage(id, change(Action.RESTORE, trashed.revision));
        assertNull(restored.trashedAt);
        assertEquals(pin.pinnedAt, restored.pinnedAt);
        assertTrue(history.list().stream().anyMatch(c -> c.id.equals(id.toString())));
        assertEquals(java.util.List.of(first.getTurn()), history.read(id).getTurns());
        assertEquals(ResponseLanguage.HINGLISH, history.read(id).getConversationLanguage());
        assertThrows(ResponseStatusException.class, () -> history.manage(id, change(Action.RESTORE, restored.revision)));

        var trashedAgain = history.manage(id, change(Action.TRASH, restored.revision));
        var purged = history.manage(id, change(Action.PURGE, trashedAgain.revision));
        assertNotNull(purged.purgedAt);
        assertFalse(history.list(true).stream().anyMatch(c -> c.id.equals(id.toString())));
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> history.read(id)).getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> history.manage(id, change(Action.RESTORE, purged.revision)));
    }
}
