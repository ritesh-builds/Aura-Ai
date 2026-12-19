package in.ritesh.jarvis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "conversations")
public class Conversation {
    @Id @Column(length = 36)
    public String id;
    public String title;
    public long updatedAt;
    @Version
    public Long revision;

    protected Conversation() {}

    public Conversation(String id, String title) {
        this.id = id;
        this.title = title;
    }
}
