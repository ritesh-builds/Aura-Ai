package in.ritesh.aura.service;

import in.ritesh.aura.dto.request.HistoryActionRequest;
import in.ritesh.aura.dto.request.HistoryActionRequest.Action;
import in.ritesh.aura.dto.request.HistoryRequest;
import in.ritesh.aura.dto.request.HistoryRequest.Turn;
import in.ritesh.aura.dto.response.HistoryResponse;
import in.ritesh.aura.entity.*;
import in.ritesh.aura.repository.*;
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
        return list(false);
    }

    public List<Conversation> list(boolean includeTrashed) {
        return includeTrashed ? conversations.findAllByPurgedAtIsNullOrderByPinnedAtDescUpdatedAtDescIdAsc()
                : conversations.findAllByTrashedAtIsNullAndPurgedAtIsNullOrderByPinnedAtDescUpdatedAtDescIdAsc();
    }

    @Transactional
    public Conversation manage(UUID id, HistoryActionRequest request) {
        var chat = conversations.findById(id.toString())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (chat.purgedAt != null || !chat.revision.equals(request.getRevision())
                || (chat.trashedAt != null) != (request.getAction() == Action.RESTORE || request.getAction() == Action.PURGE)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chat changed. Refresh history.");
        }

        // Keep the last message timestamp intact when organizing the sidebar.
        switch (request.getAction()) {
            case PIN -> {
                if (chat.pinnedAt != null) return chat;
                chat.pinnedAt = System.currentTimeMillis();
            }
            case UNPIN -> {
                if (chat.pinnedAt == null) return chat;
                chat.pinnedAt = null;
            }
            case RENAME -> {
                if (request.getTitle().equals(chat.title)) return chat;
                chat.title = request.getTitle();
            }
            case TRASH -> chat.trashedAt = System.currentTimeMillis();
            case RESTORE -> chat.trashedAt = null;
            case PURGE -> chat.purgedAt = System.currentTimeMillis();
        }
        chat.lastActionRevision = chat.revision + 1;
        conversations.flush();
        return chat;
    }

    public HistoryResponse read(UUID id) {
        var chat = conversations.findById(id.toString())
                .filter(item -> item.trashedAt == null && item.purgedAt == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var rows = messages.findByConversationIdOrderById(chat.id);
        var turns = new ArrayList<Turn>();
        for (int i = 0; i < rows.size(); i += 2) {
            var answer = rows.get(i + 1);
            turns.add(new Turn(rows.get(i).content, answer.content, answer.model));
        }
        return new HistoryResponse(chat.revision, turns, chat.conversationLanguage);
    }

    @Transactional
    public Conversation save(UUID id, HistoryRequest change) {
        var t = change.getTurn();
        var chat = conversations.findById(id.toString()).orElseGet(() ->
                new Conversation(id.toString(), t.getQuestion().split("\\R", 2)[0]
                        .replaceFirst("(?s)^(.{1,80}).*$", "$1")));
        if (chat.trashedAt != null || chat.purgedAt != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Restore the chat before continuing.");
        }
        long expected = change.getRevision();
        long actual = chat.revision == null ? -1L : chat.revision;
        if (actual != expected) {
            // The transaction may have committed just before the client lost the response.
            // Acknowledge only the exact last turn at the immediately following revision.
            if (actual >= 0 && expected == actual - 1 && !chat.revision.equals(chat.lastActionRevision)
                    && (change.getConversationLanguage() == null || change.getConversationLanguage() == chat.conversationLanguage)
                    && matchesLatest(chat, t)) {
                return chat;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (change.getConversationLanguage() != null) chat.conversationLanguage = change.getConversationLanguage();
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

    private boolean matchesLatest(Conversation chat, Turn turn) {
        var rows = messages.findTop2ByConversationIdOrderByIdDesc(chat.id);
        if (rows.size() != 2) return false;
        Message answer = rows.getFirst();
        Message question = rows.get(1);
        return "assistant".equals(answer.speaker) && "user".equals(question.speaker)
                && turn.getQuestion().equals(question.content)
                && turn.getAnswer().equals(answer.content)
                && turn.getModel().equals(answer.model);
    }
}
