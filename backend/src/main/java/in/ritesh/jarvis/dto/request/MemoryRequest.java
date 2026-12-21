package in.ritesh.jarvis.dto.request;

import in.ritesh.jarvis.enums.MemoryType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public class MemoryRequest {
    @NotBlank
    @Size(max = 128)
    private String key;

    @NotBlank
    @Size(max = 2000)
    private String content;

    @NotNull
    private MemoryType type;

    @NotNull
    @Min(1)
    @Max(10)
    private Integer importance;

    private UUID sourceConversationId;

    @NotNull
    @AssertTrue(message = "Explicit approval required")
    private Boolean approved;

    @Min(0)
    private Long revision;

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public MemoryType getType() { return type; }
    public void setType(MemoryType type) { this.type = type; }

    public Integer getImportance() { return importance; }
    public void setImportance(Integer importance) { this.importance = importance; }

    public UUID getSourceConversationId() { return sourceConversationId; }
    public void setSourceConversationId(UUID sourceConversationId) { this.sourceConversationId = sourceConversationId; }

    public Boolean getApproved() { return approved; }
    public void setApproved(Boolean approved) { this.approved = approved; }

    public Long getRevision() { return revision; }
    public void setRevision(Long revision) { this.revision = revision; }
}
