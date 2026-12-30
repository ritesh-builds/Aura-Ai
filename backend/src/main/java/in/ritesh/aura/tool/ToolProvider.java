package in.ritesh.aura.tool;

import in.ritesh.aura.dto.request.ChatRequest;

public interface ToolProvider {
    String getName();
    boolean isEnabled(ChatRequest request);
    ToolContext prepare(ChatRequest request, boolean supportsToolCalls, ToolExecutor.Session session);
}
