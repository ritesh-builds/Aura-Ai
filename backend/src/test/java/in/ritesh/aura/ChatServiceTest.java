package in.ritesh.aura;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.dto.response.MemoryFact;
import in.ritesh.aura.exception.ChatException;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.repository.LanguagePreferenceRepository;
import in.ritesh.aura.provider.AiProvider;
import in.ritesh.aura.service.impl.DefaultChatService;
import in.ritesh.aura.service.language.UserPreferenceService;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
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
                new PromptBuilderService(Optional.of(retrieval), 4, 1536),
                new UserPreferenceService(Optional.empty(), (text, tag) -> Scope.NONE));
        when(provider.supports("local")).thenReturn(true);
        when(provider.generate(any(), any(), any())).thenReturn(Flux.just("reply"));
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
                new PromptBuilderService(Optional.of(q -> List.of(fact)), 4, 1536),
                new UserPreferenceService(Optional.empty(), (text, tag) -> Scope.NONE));
        when(provider.supports("local")).thenReturn(true);
        when(provider.generate(any(), any(), any())).thenAnswer(invocation -> {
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
    void onlySuccessfulExplicitDefaultChangesWritePreferences() {
        var repository = mock(LanguagePreferenceRepository.class);
        var provider = mock(AiProvider.class);
        var events = new java.util.concurrent.CopyOnWriteArrayList<Object>();
        var service = new DefaultChatService(provider, events::add,
                new PromptBuilderService(Optional.empty(), 4, 1536),
                new UserPreferenceService(Optional.of(repository), (text, tag) -> Scope.NONE));
        var request = new ChatRequest(UUID.randomUUID(), "local", "Yaad rakhna, reply in Hinglish", List.of());
        when(provider.supports("local")).thenReturn(true);
        when(provider.generate(eq(request), any(), eq(ResponseLanguage.HINGLISH)))
                .thenReturn(Flux.error(new IllegalStateException())).thenReturn(Flux.just("Theek hai"));
        when(repository.save(ResponseLanguage.HINGLISH)).thenReturn(true);

        assertThat(service.stream(request).blockLast(Duration.ofSeconds(3)).getType()).isEqualTo("error");
        verifyNoInteractions(repository);
        request.setId(UUID.randomUUID());
        var end = service.stream(request).blockLast(Duration.ofSeconds(3));
        assertThat(end.getPreferenceStatus()).isEqualTo("SAVED");
        assertThat(end.getConversationLanguage()).isEqualTo(ResponseLanguage.HINGLISH);
        verify(repository).save(ResponseLanguage.HINGLISH);
        assertThat(events).isEmpty();
    }

    @Test
    void temporaryRequestsBypassStorageAndEventsEvenWhenMemoryFlagsAreEnabled() {
        var repository = mock(LanguagePreferenceRepository.class);
        var retrieval = mock(MemoryRetrievalStrategy.class);
        var provider = mock(AiProvider.class);
        var events = new java.util.concurrent.CopyOnWriteArrayList<Object>();
        var service = new DefaultChatService(provider, events::add,
                new PromptBuilderService(Optional.of(retrieval), 4, 1536),
                new UserPreferenceService(Optional.of(repository), (text, tag) -> Scope.NONE));
        var request = new ChatRequest(UUID.randomUUID(), "local", "Hello", List.of());
        request.setTemporary(true);
        request.setMemoryEnabled(true);
        request.setExtractionEnabled(true);
        when(provider.supports("local")).thenReturn(true);
        when(provider.generate(eq(request), any(), eq(ResponseLanguage.AUTO))).thenReturn(Flux.just("Hi"));
        var end = service.stream(request).blockLast(Duration.ofSeconds(3));
        assertThat(end.getType()).isEqualTo("complete");
        assertThat(end.getMemoryStatus()).isNull();
        verifyNoInteractions(repository, retrieval);
        assertThat(events).isEmpty();
    }

    @Test
    void stopsGenerationAndAllowsRetry() throws Exception {
        var started = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var events = new java.util.concurrent.CopyOnWriteArrayList<Object>();
        var service = new DefaultChatService(new AiProvider() {
            public boolean supports(String model) { return true; }

            public Flux<String> generate(ChatRequest input, MemoryContext context, ResponseLanguage language) {
                if (started.getCount() == 0) return Flux.just("Hi", " there");
                return Flux.<String>never().doOnRequest(n -> started.countDown())
                        .doOnCancel(cancelled::countDown);
            }
        }, events::add, new PromptBuilderService(Optional.empty(), 4, 1536),
                new UserPreferenceService(Optional.empty(), (text, tag) -> Scope.NONE));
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
                            ChatChunk.complete(MemoryContext.empty(MemoryContext.Status.OFF), ResponseLanguage.DEFAULT, null));
            assertThat(events).hasSize(1);
        } finally {
            first.dispose();
        }
    }

    @Test
    void fastGreetingsSkipModelInferenceAndRespectLanguage() {
        var retrieval = mock(MemoryRetrievalStrategy.class);
        var provider = mock(AiProvider.class);
        var events = new java.util.concurrent.CopyOnWriteArrayList<Object>();
        var service = new DefaultChatService(provider, events::add,
                new PromptBuilderService(Optional.of(retrieval), 4, 1536),
                new UserPreferenceService(Optional.empty(), (text, tag) -> Scope.NONE),
                true);
        when(provider.supports("local")).thenReturn(true);

        var hi = new ChatRequest(UUID.randomUUID(), "local", "hii!", List.of());
        hi.setMemoryEnabled(true);
        var hiChunks = service.stream(hi).collectList().block(Duration.ofSeconds(3));
        assertThat(hiChunks).hasSize(2);
        assertThat(hiChunks.getFirst().getText()).isNotBlank();
        assertThat(hiChunks.getLast().getType()).isEqualTo("complete");

        var hiAgain = new ChatRequest(UUID.randomUUID(), "local", "hi", List.of());
        var hiAgainChunks = service.stream(hiAgain).collectList().block(Duration.ofSeconds(3));
        assertThat(hiAgainChunks.getFirst().getText()).isNotEqualTo(hiChunks.getFirst().getText());

        var namaste = new ChatRequest(UUID.randomUUID(), "local", "Namaste", List.of());
        namaste.setConversationLanguage(ResponseLanguage.HINGLISH);
        var hinglishChunks = service.stream(namaste).collectList().block(Duration.ofSeconds(3));
        assertThat(hinglishChunks.getFirst().getText()).isNotBlank();

        var checkIn = new ChatRequest(UUID.randomUUID(), "local", "kaise ho?", List.of());
        var checkInChunks = service.stream(checkIn).collectList().block(Duration.ofSeconds(3));
        assertThat(checkInChunks.getFirst().getText()).matches("(?is).*(badhiya|mast|first class).*");

        var whoAreYou = new ChatRequest(UUID.randomUUID(), "local", "who made you?", List.of());
        var identityChunks = service.stream(whoAreYou).collectList().block(Duration.ofSeconds(3));
        assertThat(identityChunks.getFirst().getText()).contains("AURA AI", "Ritesh Kumar");

        var caps = new ChatRequest(UUID.randomUUID(), "local", "tum kya kar sakte ho?", List.of());
        var capsChunks = service.stream(caps).collectList().block(Duration.ofSeconds(3));
        assertThat(capsChunks.getFirst().getText()).isNotBlank();

        var ack = new ChatRequest(UUID.randomUUID(), "local", "theek hai!", List.of());
        var ackChunks = service.stream(ack).collectList().block(Duration.ofSeconds(3));
        assertThat(ackChunks.getFirst().getText()).isNotBlank();

        var greetingTurn = new ChatRequest.Turn();
        greetingTurn.setQuestion("hi");
        greetingTurn.setAnswer("Hey! Need help coding?");
        var declineAfterHi = new ChatRequest(UUID.randomUUID(), "local", "no", List.of(greetingTurn));
        var declineChunks = service.stream(declineAfterHi).collectList().block(Duration.ofSeconds(3));
        assertThat(declineChunks.getFirst().getText()).isNotEqualTo("Okay.");

        var affirmAfterHi = new ChatRequest(UUID.randomUUID(), "local", "haan", List.of(greetingTurn));
        var affirmChunks = service.stream(affirmAfterHi).collectList().block(Duration.ofSeconds(3));
        assertThat(affirmChunks.getFirst().getText()).matches("(?is).*(badhiya|mast).*");

        verify(provider, never()).generate(any(), any(), any());
        verifyNoInteractions(retrieval);
        assertThat(events).isEmpty();

        var codeTurn = new ChatRequest.Turn();
        codeTurn.setQuestion("Explain Java streams");
        codeTurn.setAnswer("Sure, want an example?");
        var multiTurnNo = new ChatRequest(UUID.randomUUID(), "local", "no", List.of(greetingTurn, codeTurn));
        when(provider.generate(eq(multiTurnNo), any(), any())).thenReturn(Flux.just("Got it, let's switch topics."));
        var llmChunks = service.stream(multiTurnNo).collectList().block(Duration.ofSeconds(3));
        assertThat(llmChunks.getFirst().getText()).isEqualTo("Got it, let's switch topics.");
        verify(provider, times(1)).generate(eq(multiTurnNo), any(), any());
    }

    @Test
    void disclosesVisitedWebsitesOnCompletionWhenWebAccessIsEnabled() {
        var provider = mock(AiProvider.class);
        var reader = new in.ritesh.aura.service.web.WebReaderService(
                uri -> new in.ritesh.aura.service.web.WebReaderService.Response(
                        200, "text/html", null, "<html><title>Example</title><body><a href=\"https://example.org/docs\">Docs</a></body></html>".getBytes()),
                host -> new java.net.InetAddress[] { java.net.InetAddress.getByAddress(host, new byte[] { 93, (byte) 184, (byte) 216, 34 }) });
        var service = new DefaultChatService(provider, event -> {},
                new PromptBuilderService(Optional.empty(), 4, 1536),
                new UserPreferenceService(Optional.empty(), (text, tag) -> Scope.NONE),
                Optional.of(reader), true);
        when(provider.supports("qwen3:4b")).thenReturn(true);
        when(provider.generate(any(), any(), any(), any())).thenAnswer(invocation -> {
            in.ritesh.aura.service.web.WebContext web = invocation.getArgument(2);
            assertThat(web.getPayload()).contains("Example", "https://example.org/docs");
            return Flux.just("Here is the summary.");
        });

        var req = new ChatRequest(UUID.randomUUID(), "qwen3:4b", "Visit https://example.com", List.of());
        req.setWebAccessEnabled(true);
        var chunks = service.stream(req).collectList().block(Duration.ofSeconds(3));
        assertThat(chunks.getFirst().getText()).isEqualTo("Here is the summary.");
        assertThat(chunks.getLast().getWebStatus()).isEqualTo("USED");
        assertThat(chunks.getLast().getWebsitesVisited()).hasSize(1);
        assertThat(chunks.getLast().getWebsitesVisited().getFirst().getTitle()).isEqualTo("Example");
    }
}
