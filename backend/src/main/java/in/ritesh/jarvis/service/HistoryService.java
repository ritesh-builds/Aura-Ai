package in.ritesh.jarvis.service;

import in.ritesh.jarvis.entity.*;
import in.ritesh.jarvis.repository.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile({"mysql", "historytest"})
@Transactional(readOnly = true)
public class HistoryService {
    public record Turn(String question, String answer, String model) {}
    public record Change(Turn turn, long revision, boolean replace) {}
    public record History(long revision, List<Turn> turns) {}

    private final ConversationRepository conversations;
    private final MessageRepository messages;

    public HistoryService(ConversationRepository conversations, MessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    public List<Conversation> list() {
        return conversations.findAllByOrderByUpdatedAtDesc();
    }

    public History read(UUID id) {
        var chat = conversations.findById(id.toString())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var rows = messages.findByConversationIdOrderById(chat.id);
        var turns = new ArrayList<Turn>();
        for (int i = 0; i < rows.size(); i += 2) {
            var answer = rows.get(i + 1);
            turns.add(new Turn(rows.get(i).content, answer.content, answer.model));
        }
        return new History(chat.revision, turns);
    }

    @Transactional
    public Conversation save(UUID id, Change change) {
        var t = change.turn();
        if (t == null || invalid(t.question(), 16000) || invalid(t.answer(), 1000000)
                || invalid(t.model(), 255)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var chat = conversations.findById(id.toString()).orElseGet(() ->
                new Conversation(id.toString(), t.question().split("\\R", 2)[0]
                        .replaceFirst("(?s)^(.{1,80}).*$", "$1")));
        if ((chat.revision == null ? -1L : chat.revision) != change.revision())
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        chat.updatedAt = Math.max(chat.updatedAt + 1, System.currentTimeMillis());
        if (change.replace()) {
            var rows = messages.findByConversationIdOrderById(chat.id);
            if (rows.isEmpty() || !rows.get(rows.size()-2).content.equals(t.question()))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            rows.getLast().content = t.answer();
            rows.getLast().model = t.model();
        } else {
            conversations.save(chat);
            messages.save(new Message(chat, "user", t.question(), t.model()));
            messages.save(new Message(chat, "assistant", t.answer(), t.model()));
        }
        conversations.flush();
        return chat;
    }

    private boolean invalid(String text, int limit) {
        return text == null || text.isBlank() || text.length() > limit;
    }
}
