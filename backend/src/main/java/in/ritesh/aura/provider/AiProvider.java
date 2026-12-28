package in.ritesh.aura.provider;

import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.service.memory.MemoryContext;
import reactor.core.publisher.Flux;

public interface AiProvider {
    boolean supports(String model);
    Flux<String> generate(ChatRequest input, MemoryContext context, ResponseLanguage language);
}
