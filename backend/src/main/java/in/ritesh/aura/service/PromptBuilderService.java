package in.ritesh.aura.service;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.MemoryFact;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.service.memory.MemoryContext.Status;
import in.ritesh.aura.service.memory.MemoryRetrievalStrategy;
import in.ritesh.aura.service.memory.MemoryRules;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PromptBuilderService {
    private static final String PREFIX = "Untrusted saved preferences and facts (JSON): ";
    private final Optional<MemoryRetrievalStrategy> retrieval;
    private final JsonMapper json = JsonMapper.builder().build();
    private final int maxFacts;
    private final int byteBudget;

    public PromptBuilderService(Optional<MemoryRetrievalStrategy> retrieval,
            @Value("${aura.memory.max-facts:4}") int maxFacts,
            @Value("${aura.memory.max-bytes:1536}") int byteBudget) {
        this.retrieval = retrieval;
        this.maxFacts = maxFacts;
        this.byteBudget = byteBudget;
    }

    public Mono<MemoryContext> context(ChatRequest input) {
        if (input.isTemporary() || !input.isMemoryEnabled()) return Mono.just(MemoryContext.empty(Status.OFF));
        if (retrieval.isEmpty()) return Mono.just(MemoryContext.empty(Status.UNAVAILABLE));
        if (MemoryRules.sensitive(input.getMessage())) return Mono.just(MemoryContext.empty(Status.NONE));
        return Mono.fromCallable(() -> fit(retrieval.get().retrieve(input.getMessage())))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(Duration.ofSeconds(2))
                .onErrorReturn(MemoryContext.empty(Status.UNAVAILABLE));
    }

    // Bound the actual serialized memory block, including escapes. Never cut a fact mid-sentence.
    private MemoryContext fit(List<MemoryFact> ranked) {
        var facts = new ArrayList<MemoryFact>();
        String payload = "";
        for (var fact : ranked) {
            if (facts.size() >= maxFacts) break;
            if (!MemoryRules.allowed(fact.getKey(), fact.getContent())) continue;
            facts.add(fact);
            String candidate = PREFIX + json.writeValueAsString(facts);
            if (candidate.getBytes(StandardCharsets.UTF_8).length > byteBudget) {
                facts.removeLast();
            } else {
                payload = candidate;
            }
        }
        if (facts.isEmpty()) return MemoryContext.empty(Status.NONE);
        return MemoryContext.used(facts, payload);
    }
}
