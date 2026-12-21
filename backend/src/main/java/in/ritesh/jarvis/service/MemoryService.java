package in.ritesh.jarvis.service;

import in.ritesh.jarvis.dto.request.MemoryRequest;
import in.ritesh.jarvis.dto.response.MemoryResponse;
import in.ritesh.jarvis.entity.Memory;
import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.repository.ConversationRepository;
import in.ritesh.jarvis.repository.MemoryRepository;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
@Profile({"mysql", "historytest"})
@Transactional(readOnly = true)
public class MemoryService {
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*");
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)pass[._\\s-]?(?:word|code)|api[._\\s-]?key|one[._\\s-]?time[._\\s-]?(?:code|pin)"
            + "|(?<![a-z])otp(?![a-z])|private[._\\s-]?key|bearer\\s+|(?:access|refresh)[._\\s-]?token"
            + "|sk-[a-z0-9_-]{16,}|gh[pousr]_[a-z0-9]{20,}");

    private final MemoryRepository memories;
    private final ConversationRepository conversations;

    public MemoryService(MemoryRepository memories, ConversationRepository conversations) {
        this.memories = memories;
        this.conversations = conversations;
    }

    public List<MemoryResponse> list(MemoryStatus status) {
        return memories.findByStatusOrderByUpdatedAtDescIdDesc(status).stream()
                .map(MemoryResponse::from).toList();
    }

    @Transactional
    public MemoryResponse save(MemoryRequest request) {
        String key = validate(request);
        if (request.getRevision() != null) throw new ResponseStatusException(BAD_REQUEST);
        if (memories.existsByKey(key)) throw new ResponseStatusException(CONFLICT, "Memory key already exists.");
        String source = request.getSourceConversationId() == null ? null : request.getSourceConversationId().toString();
        if (source != null && !conversations.existsById(source)) {
            throw new ResponseStatusException(NOT_FOUND, "Source conversation not found.");
        }
        var memory = new Memory(key, request.getContent().strip(), request.getType(), request.getImportance(), source);
        return MemoryResponse.from(memories.saveAndFlush(memory));
    }

    @Transactional
    public MemoryResponse edit(long id, MemoryRequest request) {
        String key = validate(request);
        Memory memory = activeMemory(id, request.getRevision());
        if (!key.equals(memory.getKey()) || (request.getSourceConversationId() != null
                && !request.getSourceConversationId().toString().equals(memory.getSourceConversationId()))) {
            throw new ResponseStatusException(BAD_REQUEST, "Key and source cannot change.");
        }
        memory.edit(request.getContent().strip(), request.getType(), request.getImportance());
        memories.flush();
        return MemoryResponse.from(memory);
    }

    @Transactional
    public MemoryResponse archive(long id, long revision) {
        Memory memory = activeMemory(id, revision);
        memory.archive();
        memories.flush();
        return MemoryResponse.from(memory);
    }

    private Memory activeMemory(long id, Long revision) {
        if (revision == null || revision < 0) throw new ResponseStatusException(BAD_REQUEST, "Revision required.");
        var memory = memories.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        if (memory.getStatus() != MemoryStatus.ACTIVE || !revision.equals(memory.getRevision())) {
            throw new ResponseStatusException(CONFLICT, "Memory changed or archived.");
        }
        return memory;
    }

    private String validate(MemoryRequest request) {
        if (!Boolean.TRUE.equals(request.getApproved())) {
            throw new ResponseStatusException(BAD_REQUEST, "Explicit approval required.");
        }
        String key = request.getKey().strip().toLowerCase(Locale.ROOT);
        if (!KEY.matcher(key).matches() || SENSITIVE.matcher(key).find()
                || SENSITIVE.matcher(request.getContent()).find()) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid key or sensitive content.");
        }
        return key;
    }
}
