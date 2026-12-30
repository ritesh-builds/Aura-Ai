package in.ritesh.aura.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public class ToolDecision {
    @NotNull
    private UUID approvalId;

    @NotNull
    @Pattern(regexp = "APPROVE|DENY")
    private String decision;

    public UUID getApprovalId() { return approvalId; }
    public void setApprovalId(UUID approvalId) { this.approvalId = approvalId; }
    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }
}
