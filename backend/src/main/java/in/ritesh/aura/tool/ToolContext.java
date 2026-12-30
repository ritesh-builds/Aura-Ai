package in.ritesh.aura.tool;

import in.ritesh.aura.dto.response.ChatChunk;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

/** One tool's contribution to a single generation. Only trusted application code supplies instructions. */
public final class ToolContext {
    private final String instructions;
    private final String payload;
    private final Object handler;
    private final UnaryOperator<ChatChunk> completion;

    public ToolContext(String instructions, String payload, Object handler, UnaryOperator<ChatChunk> completion) {
        this.instructions = Objects.requireNonNull(instructions);
        this.payload = Objects.requireNonNull(payload);
        this.handler = handler;
        this.completion = Objects.requireNonNull(completion);
    }

    public String getInstructions() { return instructions; }
    public String getPayload() { return payload; }

    /** A request-scoped object exposing annotated methods for native tool calling. */
    public Optional<Object> getHandler() { return Optional.ofNullable(handler); }

    // Snapshot metadata only after the model has finished calling tools.
    public ChatChunk enrichCompletion(ChatChunk chunk) {
        return completion.apply(chunk);
    }
}
