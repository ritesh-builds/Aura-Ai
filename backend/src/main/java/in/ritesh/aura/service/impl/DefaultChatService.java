package in.ritesh.aura.service.impl;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.exception.ChatException;
import in.ritesh.aura.provider.AiProvider;
import in.ritesh.aura.provider.AiProvider.ModelSupport;
import in.ritesh.aura.service.ChatService;
import in.ritesh.aura.service.PromptBuilderService;
import in.ritesh.aura.service.fastreply.FastReplyService;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
import in.ritesh.aura.service.language.UserPreferenceService;
import in.ritesh.aura.service.memory.ChatCompletedEvent;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.service.memory.MemoryContext.Status;
import in.ritesh.aura.tool.ToolExecutor;
import in.ritesh.aura.tool.ToolRegistry;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

@Service
public class DefaultChatService implements ChatService {
    private final AiProvider provider;
    private final ApplicationEventPublisher events;
    private final PromptBuilderService prompts;
    private final UserPreferenceService preferences;
    private final ToolRegistry toolRegistry;
    private final ToolExecutor toolExecutor;
    private final FastReplyService fastReplies;
    private final ConcurrentHashMap<UUID, Sinks.One<Boolean>> active = new ConcurrentHashMap<>();

    public DefaultChatService(AiProvider provider, ApplicationEventPublisher events,
                              PromptBuilderService prompts, UserPreferenceService preferences,
                              ToolRegistry toolRegistry, ToolExecutor toolExecutor,
                              FastReplyService fastReplies) {
        this.preferences = preferences;
        this.provider = provider;
        this.events = events;
        this.prompts = prompts;
        this.toolRegistry = toolRegistry;
        this.toolExecutor = toolExecutor;
        this.fastReplies = fastReplies;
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
            var quick = fastReplies.reply(input);
            if (quick.isPresent()) {
                return Flux.just(
                        new ChatChunk("token", quick.get()),
                        ChatChunk.complete(MemoryContext.empty(Status.OFF), input.getConversationLanguage(), null));
            }
            var support = provider.modelSupport(input.getModel());
            if (support == ModelSupport.UNAVAILABLE) {
                return Flux.just(new ChatChunk("error", "Choose an installed local chat model."));
            }
            var language = preferences.resolve(input);
            var session = toolExecutor.open(input);
            var preparedTools = Mono.fromCallable(() ->
                            toolRegistry.prepare(input, support == ModelSupport.CHAT_WITH_TOOLS, session))
                    .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic());
            var generation = Mono.zip(prompts.context(input), preparedTools).flatMapMany(pair -> {
                var context = pair.getT1();
                var tools = pair.getT2();
                return provider.generate(input, context, tools, language.getReply())
                        .filter(text -> !text.isEmpty()).map(text -> new ChatChunk("token", text))
                        .switchIfEmpty(Flux.error(new IllegalStateException("Empty response")))
                        .concatWith(Mono.fromCallable(() -> {
                            var completion = ChatChunk.complete(context, language.getConversation(),
                                    preferences.finish(language, input.isTemporary()));
                            for (var tool : tools) completion = tool.enrichCompletion(completion);
                            return completion;
                        }).subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic()))
                        .doOnNext(chunk -> {
                            if (!input.isTemporary() && input.isExtractionEnabled()
                                    && language.getScope() == Scope.NONE && "complete".equals(chunk.getType())) {
                                try {
                                    events.publishEvent(completed);
                                } catch (RuntimeException failure) {
                                    LoggerFactory.getLogger(DefaultChatService.class).warn("Memory event could not be dispatched");
                                }
                            }
                        });
            });
            // Keep approval events flowing even while a synchronous tool waits for the user.
            return Flux.merge(session.events(), generation.doFinally(signal -> session.close()))
                    .doOnCancel(session::close);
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
