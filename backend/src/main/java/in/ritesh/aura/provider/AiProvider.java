package in.ritesh.aura.provider;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.tool.ToolContext;
import java.util.List;
import reactor.core.publisher.Flux;

public interface AiProvider {
    enum ModelSupport { UNAVAILABLE, CHAT, CHAT_WITH_TOOLS }

    ModelSupport modelSupport(String model);

    default boolean supports(String model) {
        return modelSupport(model) != ModelSupport.UNAVAILABLE;
    }

    Flux<String> generate(ChatRequest input, MemoryContext context, List<ToolContext> tools, ResponseLanguage language);
}
