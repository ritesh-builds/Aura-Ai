package in.ritesh.jarvis.controller;

import in.ritesh.jarvis.dto.request.ChatRequest;
import in.ritesh.jarvis.dto.response.ChatChunk;
import in.ritesh.jarvis.service.ChatService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {
    private final ChatService service;

    public ChatController(ChatService service) {
        this.service = service;
    }

    @PostMapping(value = "/stream", produces = "text/event-stream")
    public Flux<ServerSentEvent<ChatChunk>> stream(@Valid @RequestBody ChatRequest input) {
        return service.stream(input)
                .map(chunk -> ServerSentEvent.builder(chunk).event(chunk.getType()).build());
    }

    @PostMapping("/{id}/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID id) {
        service.stop(id);
    }
}
