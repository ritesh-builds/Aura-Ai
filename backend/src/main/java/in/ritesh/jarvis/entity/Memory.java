package in.ritesh.jarvis.entity;

import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.enums.MemoryType;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "memories")
public class Memory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "memory_key", nullable = false, unique = true, updatable = false, length = 128)
    private String key;

    @Column(nullable = false, length = 2000)
    private String content;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "memory_type", nullable = false, length = 32)
    private MemoryType type;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private MemoryStatus status = MemoryStatus.ACTIVE;

    @Column(length = 36, updatable = false)
    private String sourceConversationId;
    private int importance;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime lastAccessedAt;

    @Version
    private Long revision;

    protected Memory() {}

    public Memory(String key, String content, MemoryType type, int importance, String sourceConversationId) {
        this.key = key;
        this.sourceConversationId = sourceConversationId;
        edit(content, type, importance);
        createdAt = updatedAt;
    }

    public void edit(String content, MemoryType type, int importance) {
        this.content = content;
        this.type = type;
        this.importance = importance;
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public void archive() {
        status = MemoryStatus.ARCHIVED;
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public void restore() {
        status = MemoryStatus.ACTIVE;
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public String getKey() { return key; }
    public String getContent() { return content; }
    public MemoryType getType() { return type; }
    public MemoryStatus getStatus() { return status; }
    public String getSourceConversationId() { return sourceConversationId; }
    public int getImportance() { return importance; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public LocalDateTime getLastAccessedAt() { return lastAccessedAt; }
    public Long getRevision() { return revision; }
}
