package in.ritesh.aura.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import in.ritesh.aura.enums.ResponseLanguage;
import jakarta.persistence.*;

@Entity
@Table(name = "conversations")
public class Conversation {
    @Id @Column(length = 36)
    public String id;
    public String title;
    public long updatedAt;
    @Column(name = "pinned_at")
    public Long pinnedAt;
    @Column(name = "trashed_at")
    public Long trashedAt;
    @Column(name = "purged_at")
    public Long purgedAt;
    @JsonIgnore
    @Column(name = "last_action_revision")
    public Long lastActionRevision;
    @Enumerated(EnumType.STRING)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.VARCHAR)
    @Column(name = "response_language", length = 16, nullable = false)
    public ResponseLanguage conversationLanguage = ResponseLanguage.DEFAULT;
    @Version
    public Long revision;

    protected Conversation() {}

    public Conversation(String id, String title) {
        this.id = id;
        this.title = title;
    }
}
