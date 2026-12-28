package in.ritesh.aura.service;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import java.util.UUID;
import reactor.core.publisher.Flux;

public interface ChatService {
    Flux<ChatChunk> stream(ChatRequest input);
    void stop(UUID id);
    boolean isBusy();
}
