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
        var stop = Sinks.<Boolean>one();
        if (active.putIfAbsent(input.getId(), stop) != null) throw new ChatException(ChatException.Reason.DUPLICATE_ID);
        return Flux.defer(() -> {
            if (!provider.supports(input.getModel())) {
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
          .doFinally(signal -> active.remove(input.getId(), stop));
    }

    @Override
    public void stop(UUID id) {
        var signal = active.get(id);
        if (signal != null) signal.tryEmitValue(true);
    }
}
