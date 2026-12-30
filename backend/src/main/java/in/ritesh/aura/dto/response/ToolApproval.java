package in.ritesh.aura.dto.response;

import java.util.UUID;

public final class ToolApproval {
    private final UUID id;
    private final String tool;
    private final String source;
    private final String target;
    private final long expiresAt;

    public ToolApproval(UUID id, String tool, String source, String target, long expiresAt) {
        this.id = id;
        this.tool = tool;
        this.source = source;
        this.target = target;
        this.expiresAt = expiresAt;
    }

    public UUID getId() { return id; }
    public String getTool() { return tool; }
    public String getSource() { return source; }
    public String getTarget() { return target; }
    public long getExpiresAt() { return expiresAt; }
}
