package in.ritesh.jarvis.service.impl;

import in.ritesh.jarvis.dto.request.ChatRequest;
import in.ritesh.jarvis.dto.response.ChatChunk;
import in.ritesh.jarvis.exception.ChatException;
import in.ritesh.jarvis.provider.AiProvider;
import in.ritesh.jarvis.service.ChatService;
import in.ritesh.jarvis.service.memory.ChatCompletedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.slf4j.LoggerFactory;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@Service
public class DefaultChatService implements ChatService {
    private final AiProvider provider;
    private final ApplicationEventPublisher events;
    private final ConcurrentHashMap<UUID, Sinks.One<Boolean>> active = new ConcurrentHashMap<>();

    public DefaultChatService(AiProvider provider, ApplicationEventPublisher events) {
        this.provider = provider;
        this.events = events;
    }

    @Override
    public boolean isBusy() {
        return !active.isEmpty();
    }

    @Override
    public Flux<ChatChunk> stream(ChatRequest input) {
        var stop = Sinks.<Boolean>one();
        String selected = input.getExtractionModel();
        String model = selected == null || selected.isBlank() ? input.getModel() : selected;
        var completed = new ChatCompletedEvent(input.getId(), input.getMessage(), model);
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
          .doOnNext(chunk -> {
              if (input.isExtractionEnabled() && "complete".equals(chunk.getType())) {
                  try {
                      events.publishEvent(completed);
                  } catch (RuntimeException failure) {
                      LoggerFactory.getLogger(DefaultChatService.class).warn("Memory event could not be dispatched");
                  }
              }
          })
          .doFinally(signal -> active.remove(input.getId(), stop));
    }

    @Override
    public void stop(UUID id) {
        var signal = active.get(id);
        if (signal != null) signal.tryEmitValue(true);
    }
}
