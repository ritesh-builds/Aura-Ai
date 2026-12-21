package in.ritesh.jarvis.dto.response;

import in.ritesh.jarvis.entity.Memory;
import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.enums.MemoryType;
import java.time.LocalDateTime;

public class MemoryResponse {
    private long id;
    private String key;
    private String content;
    private MemoryType type;
    private int importance;
    private MemoryStatus status;
    private String sourceConversationId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime lastAccessedAt;
    private long revision;

    public MemoryResponse() {}

    public MemoryResponse(
            long id,
            String key,
            String content,
            MemoryType type,
            int importance,
            MemoryStatus status,
            String sourceConversationId,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime lastAccessedAt,
            long revision) {
        this.id = id;
        this.key = key;
        this.content = content;
        this.type = type;
        this.importance = importance;
        this.status = status;
        this.sourceConversationId = sourceConversationId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.lastAccessedAt = lastAccessedAt;
        this.revision = revision;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public MemoryType getType() { return type; }
    public void setType(MemoryType type) { this.type = type; }

    public int getImportance() { return importance; }
    public void setImportance(int importance) { this.importance = importance; }

    public MemoryStatus getStatus() { return status; }
    public void setStatus(MemoryStatus status) { this.status = status; }

    public String getSourceConversationId() { return sourceConversationId; }
    public void setSourceConversationId(String sourceConversationId) { this.sourceConversationId = sourceConversationId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getLastAccessedAt() { return lastAccessedAt; }
    public void setLastAccessedAt(LocalDateTime lastAccessedAt) { this.lastAccessedAt = lastAccessedAt; }

    public long getRevision() { return revision; }
    public void setRevision(long revision) { this.revision = revision; }

    public static MemoryResponse from(Memory memory) {
        return new MemoryResponse(memory.getId(), memory.getKey(), memory.getContent(),
                memory.getType(), memory.getImportance(), memory.getStatus(),
                memory.getSourceConversationId(), memory.getCreatedAt(), memory.getUpdatedAt(),
                memory.getLastAccessedAt(), memory.getRevision());
    }
}
