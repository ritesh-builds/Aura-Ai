package in.ritesh.jarvis.service;

import in.ritesh.jarvis.dto.request.MemoryRequest;
import in.ritesh.jarvis.dto.request.MemorySearch;
import in.ritesh.jarvis.dto.response.MemoryPage;
import in.ritesh.jarvis.dto.response.MemoryResponse;
import in.ritesh.jarvis.entity.Memory;
import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.repository.ConversationRepository;
import in.ritesh.jarvis.repository.MemoryRepository;
import in.ritesh.jarvis.service.memory.MemoryRules;
import java.util.List;
import java.util.Locale;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
@Profile({"mysql", "historytest"})
@Transactional(readOnly = true)
public class MemoryService {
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

    public MemoryPage search(MemorySearch query) {
        Specification<Memory> filter = (root, criteria, cb) ->
                cb.equal(root.get("status"), query.getStatus());
        if (query.getType() != null) {
            filter = filter.and((root, criteria, cb) -> cb.equal(root.get("type"), query.getType()));
        }
        String text = query.getQ().strip().toLowerCase(Locale.ROOT);
        if (!text.isEmpty()) {
            // Search for literal punctuation, including SQL LIKE wildcards.
            String pattern = "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            filter = filter.and((root, criteria, cb) -> cb.or(
                    cb.like(cb.lower(root.get("key")), pattern, '!'),
                    cb.like(cb.lower(root.get("content")), pattern, '!')));
        }
        Sort order = switch (query.getSort()) {
            case NEWEST -> Sort.by(Sort.Direction.DESC, "updatedAt", "id");
            case OLDEST -> Sort.by(Sort.Direction.ASC, "updatedAt", "id");
            case IMPORTANCE -> Sort.by(Sort.Direction.DESC, "importance", "updatedAt", "id");
            case KEY -> Sort.by("key", "id");
        };
        var pageable = PageRequest.of(query.getPage(), query.getSize(), order);
        return new MemoryPage(memories.findAll(filter, pageable).map(MemoryResponse::from));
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
        Memory memory = requireMemory(id, request.getRevision(), MemoryStatus.ACTIVE);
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
        Memory memory = requireMemory(id, revision, MemoryStatus.ACTIVE);
        memory.archive();
        memories.flush();
        return MemoryResponse.from(memory);
    }

    @Transactional
    public MemoryResponse restore(long id, long revision) {
        Memory memory = requireMemory(id, revision, MemoryStatus.ARCHIVED);
        memory.restore();
        memories.flush();
        return MemoryResponse.from(memory);
    }

    private Memory requireMemory(long id, Long revision, MemoryStatus expected) {
        if (revision == null || revision < 0) throw new ResponseStatusException(BAD_REQUEST, "Revision required.");
        var memory = memories.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        if (memory.getStatus() != expected || !revision.equals(memory.getRevision())) {
            throw new ResponseStatusException(CONFLICT, "Memory changed. Refresh before retrying.");
        }
        return memory;
    }

    private String validate(MemoryRequest request) {
        if (!Boolean.TRUE.equals(request.getApproved())) {
            throw new ResponseStatusException(BAD_REQUEST, "Explicit approval required.");
        }
        String key = request.getKey().strip().toLowerCase(Locale.ROOT);
        if (!MemoryRules.allowed(key, request.getContent())) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid key or sensitive content.");
        }
        return key;
    }
}
