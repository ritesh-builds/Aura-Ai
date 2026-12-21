package in.ritesh.jarvis.service;

import in.ritesh.jarvis.dto.request.HistoryRequest;
import in.ritesh.jarvis.dto.request.HistoryRequest.Turn;
import in.ritesh.jarvis.dto.response.HistoryResponse;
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
    private final ConversationRepository conversations;
    private final MessageRepository messages;

    public HistoryService(ConversationRepository conversations, MessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    public List<Conversation> list() {
        return conversations.findAllByOrderByUpdatedAtDesc();
    }

    public HistoryResponse read(UUID id) {
        var chat = conversations.findById(id.toString())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var rows = messages.findByConversationIdOrderById(chat.id);
        var turns = new ArrayList<Turn>();
        for (int i = 0; i < rows.size(); i += 2) {
            var answer = rows.get(i + 1);
            turns.add(new Turn(rows.get(i).content, answer.content, answer.model));
        }
        return new HistoryResponse(chat.revision, turns);
    }

    @Transactional
    public Conversation save(UUID id, HistoryRequest change) {
        var t = change.getTurn();
        var chat = conversations.findById(id.toString()).orElseGet(() ->
                new Conversation(id.toString(), t.getQuestion().split("\\R", 2)[0]
                        .replaceFirst("(?s)^(.{1,80}).*$", "$1")));
        if ((chat.revision == null ? -1L : chat.revision) != change.getRevision().longValue())
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        chat.updatedAt = Math.max(chat.updatedAt + 1, System.currentTimeMillis());
        if (change.getReplace()) {
            var rows = messages.findTop2ByConversationIdOrderByIdDesc(chat.id);
            if (rows.size() != 2 || !rows.get(1).content.equals(t.getQuestion()))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            rows.getFirst().content = t.getAnswer();
            rows.getFirst().model = t.getModel();
        } else {
            conversations.save(chat);
            messages.save(new Message(chat, "user", t.getQuestion(), t.getModel()));
            messages.save(new Message(chat, "assistant", t.getAnswer(), t.getModel()));
        }
        conversations.flush();
        return chat;
    }
}
