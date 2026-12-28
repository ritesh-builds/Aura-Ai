package in.ritesh.aura.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import in.ritesh.aura.service.memory.MemoryContext;
import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChatChunk {
    private final String type;
    private final String text;
    private final String memoryStatus;
    private final List<MemoryFact> memoriesUsed;

    public ChatChunk(String type, String text) {
        this(type, text, null, null);
    }

    private ChatChunk(String type, String text, String memoryStatus, List<MemoryFact> memoriesUsed) {
        this.type = type;
        this.text = text;
        this.memoryStatus = memoryStatus;
        this.memoriesUsed = memoriesUsed;
    }

    public static ChatChunk complete(MemoryContext context) {
        if (context.getStatus() == MemoryContext.Status.OFF) return new ChatChunk("complete", "");
        return new ChatChunk("complete", "", context.getStatus().name(), context.getFacts());
    }

    public String getMemoryStatus() { return memoryStatus; }
    public List<MemoryFact> getMemoriesUsed() { return memoriesUsed; }
    public String getType() { return type; }
    public String getText() { return text; }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ChatChunk that)) return false;
        return Objects.equals(type, that.type)
                && Objects.equals(text, that.text)
                && Objects.equals(memoryStatus, that.memoryStatus)
                && Objects.equals(memoriesUsed, that.memoriesUsed);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, text, memoryStatus, memoriesUsed);
    }
}
