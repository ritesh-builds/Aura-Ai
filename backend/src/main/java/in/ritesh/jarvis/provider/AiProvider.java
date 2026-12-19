package in.ritesh.jarvis.provider;

import in.ritesh.jarvis.dto.request.ChatRequest;
import reactor.core.publisher.Flux;

public interface AiProvider {
    boolean supports(String model);
    Flux<String> generate(ChatRequest input);
}
