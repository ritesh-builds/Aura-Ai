package in.ritesh.aura.controller;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.request.ToolDecision;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.tool.ToolExecutor;
import in.ritesh.aura.service.ChatService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {
    private final ChatService service;
    private final ToolExecutor tools;

    public ChatController(ChatService service, ToolExecutor tools) {
        this.tools = tools;
        this.service = service;
    }

    @PostMapping(value = "/stream", produces = "text/event-stream")
    public Flux<ServerSentEvent<ChatChunk>> stream(@Valid @RequestBody ChatRequest input) {
        return service.stream(input)
                .map(chunk -> ServerSentEvent.builder(chunk).event(chunk.getType()).build());
    }

    @PostMapping(value = "/{id}/approval", consumes = "application/json")
    public ResponseEntity<Void> decide(@PathVariable UUID id, @Valid @RequestBody ToolDecision decision) {
        boolean accepted = tools.decide(id, decision.getApprovalId(), "APPROVE".equals(decision.getDecision()));
        return accepted ? ResponseEntity.noContent().build() : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @PostMapping("/{id}/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID id) {
        service.stop(id);
    }
}
