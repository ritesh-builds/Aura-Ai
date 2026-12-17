package in.ritesh.jarvis.controller;

import in.ritesh.jarvis.service.ModelService;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {
    public record Turn(String question, String answer) {}
    public record Request(UUID id, String model, String message, List<Turn> history) {}
    public record Chunk(String type, String text) {}

    private final ModelService models;
    private final ChatClient client;
    private final ConcurrentHashMap<UUID, Sinks.One<Boolean>> active = new ConcurrentHashMap<>();

    public ChatController(ModelService models, ChatClient.Builder builder) {
        this.models = models;
        this.client = builder.build();
    }

    @PostMapping(value="/stream", produces="text/event-stream")
    public Flux<ServerSentEvent<Chunk>> stream(@RequestBody Request input) {
        if (input.id() == null || invalid(input.message()) || input.model() == null ||
                input.history() == null || input.history().size() > 6 ||
                input.history().stream().anyMatch(t -> t == null || invalid(t.question()) || invalid(t.answer()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var stop = Sinks.<Boolean>one();
        if (active.putIfAbsent(input.id(), stop) != null) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return Flux.defer(() -> {
            if (models.listChatModels().models().stream().noneMatch(m -> m.name().equals(input.model()))) {
                return Flux.just(new Chunk("error", "Choose an installed local chat model."));
            }
            var prompt = client.prompt().system("You are AURA, a helpful local assistant. Reply in the user's language.")
                    .options(ChatOptions.builder().model(input.model()).build());
            for (var turn : input.history()) {
                prompt.messages(new org.springframework.ai.chat.messages.UserMessage(turn.question()),
                        new org.springframework.ai.chat.messages.AssistantMessage(turn.answer()));
            }
            return prompt.user(input.message()).stream().content()
                    .filter(text -> !text.isEmpty()).map(text -> new Chunk("token", text))
                    .switchIfEmpty(Flux.just(new Chunk("error", "The model returned no text.")))
                    .concatWithValues(new Chunk("complete", ""));
        }).subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic())
          .timeout(Duration.ofSeconds(110))
          .onErrorReturn(new Chunk("error", "Generation failed. Check Ollama and retry."))
          .takeUntilOther(stop.asMono())
          .doFinally(signal -> active.remove(input.id(), stop))
          .map(chunk -> ServerSentEvent.builder(chunk).event(chunk.type()).build());
    }

    private static boolean invalid(String value) {
        return value == null || value.isBlank() || value.length() > 16000;
    }

    @PostMapping("/{id}/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID id) {
        var signal = active.get(id);
        if (signal != null) signal.tryEmitValue(true);
    }
}
