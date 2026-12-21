package in.ritesh.jarvis.service;

import in.ritesh.jarvis.dto.request.ChatRequest;
import in.ritesh.jarvis.dto.response.ChatChunk;
import java.util.UUID;
import reactor.core.publisher.Flux;

public interface ChatService {
    Flux<ChatChunk> stream(ChatRequest input);
    void stop(UUID id);
    boolean isBusy();
}
