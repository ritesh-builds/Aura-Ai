package in.ritesh.aura;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.dto.response.MemoryFact;
import in.ritesh.aura.exception.ChatException;
import in.ritesh.aura.provider.AiProvider;
import in.ritesh.aura.service.impl.DefaultChatService;
import in.ritesh.aura.service.PromptBuilderService;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.service.memory.MemoryRetrievalStrategy;
import java.util.Optional;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ChatServiceTest {
    @Test
    void offSkipsRetrievalAndDatabaseFailureKeepsChatAvailable() {
        var retrieval = mock(MemoryRetrievalStrategy.class);
        var provider = mock(AiProvider.class);
        var service = new DefaultChatService(provider, event -> {},
                new PromptBuilderService(Optional.of(retrieval), 4, 1536));
        when(provider.supports("local")).thenReturn(true);
        when(provider.generate(any(), any())).thenReturn(Flux.just("reply"));
        var input = new ChatRequest(UUID.randomUUID(), "local", "hello", List.of());
        var end = service.stream(input).blockLast(Duration.ofSeconds(3));
        assertThat(end.getType()).isEqualTo("complete");
        assertThat(end.getMemoriesUsed()).isNull();
        verifyNoInteractions(retrieval);

        input.setId(UUID.randomUUID());
        input.setMemoryEnabled(true);
        when(retrieval.retrieve("hello")).thenThrow(new IllegalStateException("private database detail"));
        var chunks = service.stream(input).collectList().block(Duration.ofSeconds(3));
        assertThat(chunks).extracting(ChatChunk::getText).containsExactly("reply", "");
        assertThat(chunks.getLast().getMemoryStatus()).isEqualTo("UNAVAILABLE");
        assertThat(chunks.getLast().getMemoriesUsed()).isEmpty();
    }

    @Test
    void completionDisclosesOnlyTheSelectedPromptFacts() {
        var provider = mock(AiProvider.class);
        var fact = new MemoryFact("project.color", "Teal");
        var service = new DefaultChatService(provider, event -> {},
                new PromptBuilderService(Optional.of(q -> List.of(fact)), 4, 1536));
        when(provider.supports("local")).thenReturn(true);
        when(provider.generate(any(), any())).thenAnswer(invocation -> {
            MemoryContext context = invocation.getArgument(1);
            assertThat(context.getPayload()).contains("Teal");
            return Flux.just("ok");
        });
        var input = new ChatRequest(UUID.randomUUID(), "local", "project color", List.of());
        input.setMemoryEnabled(true);
        var chunks = service.stream(input).collectList().block(Duration.ofSeconds(3));
        assertThat(chunks.getFirst().getMemoriesUsed()).isNull();
        assertThat(chunks.getLast().getMemoryStatus()).isEqualTo("USED");
        assertThat(chunks.getLast().getMemoriesUsed()).containsExactly(fact);
    }

    @Test
    void stopsGenerationAndAllowsRetry() throws Exception {
        var started = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var events = new java.util.concurrent.CopyOnWriteArrayList<Object>();
        var service = new DefaultChatService(new AiProvider() {
            public boolean supports(String model) { return true; }

            public Flux<String> generate(ChatRequest input, MemoryContext context) {
                if (started.getCount() == 0) return Flux.just("Hi", " there");
                return Flux.<String>never().doOnRequest(n -> started.countDown())
                        .doOnCancel(cancelled::countDown);
            }
        }, events::add, new PromptBuilderService(Optional.empty(), 4, 1536));
        var request = new ChatRequest(UUID.randomUUID(), "local", "hello", List.of());
        var first = service.stream(request).subscribe();
        try {
            assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(assertThrows(ChatException.class, () -> service.stream(request)).reason())
                    .isEqualTo(ChatException.Reason.DUPLICATE_ID);
            service.stop(request.getId());
            assertThat(cancelled.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(events).isEmpty();
            assertThat(service.stream(request).collectList().block(Duration.ofSeconds(3)))
                    .containsExactly(new ChatChunk("token", "Hi"), new ChatChunk("token", " there"),
                            new ChatChunk("complete", ""));
            assertThat(events).hasSize(1);
        } finally {
            first.dispose();
        }
    }
}
