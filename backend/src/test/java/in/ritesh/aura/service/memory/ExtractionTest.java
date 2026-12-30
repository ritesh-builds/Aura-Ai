package in.ritesh.aura.service.memory;

import in.ritesh.aura.bootstrap.MemoryBootstrap;
import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.provider.AiProvider;
import in.ritesh.aura.provider.AiProvider.ModelSupport;
import in.ritesh.aura.service.ChatService;
import in.ritesh.aura.service.PromptBuilderService;
import in.ritesh.aura.service.impl.DefaultChatService;
import in.ritesh.aura.service.language.UserPreferenceService;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
import jakarta.validation.Validation;
import in.ritesh.aura.tool.PermissionPolicy;
import in.ritesh.aura.tool.ToolExecutor;
import in.ritesh.aura.tool.ToolRegistry;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ExtractionTest {
    private final PersonalFactPolicy policy = new PersonalFactPolicy();
    private final ChatService idle = mock(ChatService.class);

    private ChatCompletedEvent event() {
        return new ChatCompletedEvent(UUID.randomUUID(), "I prefer Java", "local");
    }

    @Test
    void skipsChatterAndSensitiveInputsWithoutDroppingMixedMessages() {
        for (String message : List.of("hi", "okay", "Thanks!", "Explain Spring",
                "My password is private", "Don't remember my favorite color", "mera OTP hai")) {
            assertThat(policy.shouldExtract(message)).isFalse();
        }
        assertThat(policy.shouldExtract("Okay, mujhe Hinglish pasand hai")).isTrue();
        assertThat(policy.shouldExtract("मुझे हिंदी पसंद है")).isTrue();
    }

    @Test
    void acceptsOnlyGroundedValidatedFactsAndRejectsUnexpectedFields() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var extractor = new SpringAiMemoryExtractor(null, null, factory.getValidator());
            var json = """
                    {"memories":[
                      {"key":"user.language","type":"PREFERENCE","importance":6,"content":"I prefer Java"},
                      {"key":"user.language","type":"PREFERENCE","importance":7,"content":"Java"},
                      {"key":"user.name","type":"PERSONAL","importance":7,"content":"invented"}
                    ]}
                    """;
            assertThat(extractor.parse(json, "I prefer Java")).hasSize(1);
            assertThat(extractor.parse(json.replace("user.language","user.password"), "I prefer Java")).isEmpty();
            assertThat(extractor.parse(json.replace(":6",":11").replace(":7",":0"), "I prefer Java")).isEmpty();
            assertThrows(RuntimeException.class, () -> extractor.parse("invalid", "I prefer Java"));
            assertThrows(RuntimeException.class, () -> extractor.parse(json.replace("6,", "6,\"approved\":true,"), "I prefer Java"));
        }
    }

    @Test
    void expiredBudgetPreventsInferenceEvenWhenModelIsAvailable() {
        var provider = mock(AiProvider.class);
        when(provider.supports("local")).thenReturn(true);
        var client = mock(org.springframework.ai.chat.client.ChatClient.class);
        var extractor = new SpringAiMemoryExtractor(client, provider, null);
        assertThrows(IllegalStateException.class, () -> extractor.extract(event(), Duration.ZERO));
        verifyNoInteractions(client);
    }

    @Test
    void deduplicatesAndContainsWorkerFailures() {
        AtomicInteger calls = new AtomicInteger();
        var listener = new MemoryExtractionListener(Runnable::run, policy, (event, timeout) -> {
            calls.incrementAndGet();
            assertThat(timeout).isLessThanOrEqualTo(Duration.ofSeconds(60));
            throw new IllegalStateException();
        }, idle);
        var event = event();
        listener.onCompleted(event);
        listener.onCompleted(event);
        assertThat(calls.get()).isOne();
        assertThat(listener.find(event.getRequestId()).getState()).isEqualTo(MemoryExtractionListener.State.FAILED);
    }

    @Test
    void saturatedQueueNeverRunsExtractionOnThePublisherThread() throws Exception {
        var executor = new MemoryBootstrap().memoryExecutor();
        executor.initialize();
        var release = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        try {
            executor.execute(() -> {
                started.countDown();
                try { release.await(5, TimeUnit.SECONDS); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            });
            assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
            for (int i = 0; i < 10; i++) executor.execute(() -> {});
            var extractor = mock(MemoryExtractor.class);
            var listener = new MemoryExtractionListener(executor, policy, extractor, idle);
            var event = event();
            listener.onCompleted(event);
            assertThat(listener.find(event.getRequestId()).getState()).isEqualTo(MemoryExtractionListener.State.BUSY);
            verifyNoInteractions(extractor);
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }

    @Test
    void emitsOnlyOnSuccessAndSnapshotsSelectedModel() {
        var provider = mock(AiProvider.class);
        when(provider.modelSupport("chat")).thenReturn(ModelSupport.CHAT);
        var events = new ArrayList<ChatCompletedEvent>();
        var service = new DefaultChatService(provider, event -> events.add((ChatCompletedEvent) event),
                new PromptBuilderService(Optional.empty(), 4, 1536),
                new UserPreferenceService(Optional.empty(), (text, tag) -> Scope.NONE),
                new ToolRegistry(List.of()), new ToolExecutor(new PermissionPolicy()), ignored -> Optional.empty());
        var input = new ChatRequest(UUID.randomUUID(), "chat", "I prefer Java", List.of());
        when(provider.generate(eq(input), any(), anyList(), any())).thenReturn(Flux.error(new IllegalStateException()));
        service.stream(input).blockLast(Duration.ofSeconds(3));
        assertThat(events).isEmpty();
        when(provider.generate(eq(input), any(), anyList(), any())).thenReturn(Flux.just("ok"));
        input.setId(UUID.randomUUID());
        input.setExtractionEnabled(false);
        service.stream(input).blockLast(Duration.ofSeconds(3));
        assertThat(events).isEmpty();
        input.setId(UUID.randomUUID());
        input.setExtractionEnabled(true);
        service.stream(input).blockLast(Duration.ofSeconds(3));
        input.setId(UUID.randomUUID());
        input.setExtractionModel("extract");
        var response = service.stream(input);
        input.setExtractionModel("changed");
        response.blockLast(Duration.ofSeconds(3));
        assertThat(events).extracting(ChatCompletedEvent::getModel).containsExactly("chat", "extract");
    }
}
