package in.ritesh.jarvis.service.impl;

import in.ritesh.jarvis.dto.request.ChatRequest;
import in.ritesh.jarvis.dto.response.ChatChunk;
import in.ritesh.jarvis.exception.ChatException;
import in.ritesh.jarvis.provider.AiProvider;
import in.ritesh.jarvis.service.ChatService;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@Service
public class DefaultChatService implements ChatService {
    private final AiProvider provider;
    private final ConcurrentHashMap<UUID, Sinks.One<Boolean>> active = new ConcurrentHashMap<>();

    public DefaultChatService(AiProvider provider) {
        this.provider = provider;
    }

    @Override
    public Flux<ChatChunk> stream(ChatRequest input) {
        if (input.id() == null || invalid(input.message()) || input.model() == null ||
                input.history() == null || input.history().size() > 6 ||
                input.history().stream().anyMatch(t -> t == null || invalid(t.question()) || invalid(t.answer()))) {
            throw new ChatException(ChatException.Reason.INVALID_REQUEST);
        }
        var stop = Sinks.<Boolean>one();
        if (active.putIfAbsent(input.id(), stop) != null) throw new ChatException(ChatException.Reason.DUPLICATE_ID);
        return Flux.defer(() -> {
            if (!provider.supports(input.model())) {
                return Flux.just(new ChatChunk("error", "Choose an installed local chat model."));
            }
            return provider.generate(input)
                    .filter(text -> !text.isEmpty()).map(text -> new ChatChunk("token", text))
                    .switchIfEmpty(Flux.error(new IllegalStateException("Empty response")))
                    .concatWithValues(new ChatChunk("complete", ""));
        }).subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic())
          .timeout(Duration.ofSeconds(110))
          .onErrorReturn(new ChatChunk("error", "Generation failed. Check Ollama and retry."))
          .takeUntilOther(stop.asMono())
          .doFinally(signal -> active.remove(input.id(), stop));
    }

    private static boolean invalid(String value) {
        return value == null || value.isBlank() || value.length() > 16000;
    }

    @Override
    public void stop(UUID id) {
        var signal = active.get(id);
        if (signal != null) signal.tryEmitValue(true);
    }
}
