package in.ritesh.aura.tool;

import in.ritesh.aura.dto.request.ChatRequest;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ToolRegistry {
    private final List<ToolProvider> providers;

    public ToolRegistry(List<ToolProvider> providers) {
        var names = new HashSet<String>();
        for (var provider : providers) {
            String name = provider.getName();
            if (name == null || name.isBlank() || !names.add(name)) {
                throw new IllegalArgumentException("Missing or duplicate tool name: " + name);
            }
        }
        this.providers = List.copyOf(providers);
    }

    public List<ToolContext> prepare(ChatRequest request, boolean supportsToolCalls, ToolExecutor.Session session) {
        return providers.stream()
                .filter(provider -> provider.isEnabled(request))
                .map(provider -> provider.prepare(request, supportsToolCalls, session))
                .toList();
    }
}
