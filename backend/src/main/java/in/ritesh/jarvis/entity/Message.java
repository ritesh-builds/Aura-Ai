package in.ritesh.jarvis.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "messages")
public class Message {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;
    @Column(length = 16)
    public String speaker;
    @Column(columnDefinition = "LONGTEXT")
    public String content;
    public String model;

    protected Message() {}

    public Message(Conversation conversation, String speaker, String content, String model) {
        this.conversation = conversation;
        this.speaker = speaker;
        this.content = content;
        this.model = model;
    }
}
