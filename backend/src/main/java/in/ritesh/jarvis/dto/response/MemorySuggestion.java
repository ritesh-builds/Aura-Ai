package in.ritesh.jarvis.dto.response;

import in.ritesh.jarvis.enums.MemoryType;
import jakarta.validation.constraints.*;

public class MemorySuggestion {
    @NotBlank @Size(max = 128)
    private String key;
    @NotBlank @Size(max = 500)
    private String content;
    @NotNull
    private MemoryType type;
    @Min(1) @Max(10)
    private int importance;

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public MemoryType getType() { return type; }
    public void setType(MemoryType type) { this.type = type; }
    public int getImportance() { return importance; }
    public void setImportance(int importance) { this.importance = importance; }
}
