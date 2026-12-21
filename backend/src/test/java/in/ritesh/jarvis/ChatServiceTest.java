package in.ritesh.jarvis;

import in.ritesh.jarvis.dto.request.ChatRequest;
import in.ritesh.jarvis.dto.response.ChatChunk;
import in.ritesh.jarvis.exception.ChatException;
import in.ritesh.jarvis.provider.AiProvider;
import in.ritesh.jarvis.service.impl.DefaultChatService;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChatServiceTest {
    @Test
    void stopsGenerationAndAllowsRetry() throws Exception {
        var started = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var events = new java.util.concurrent.CopyOnWriteArrayList<Object>();
        var service = new DefaultChatService(new AiProvider() {
            public boolean supports(String model) { return true; }

            public Flux<String> generate(ChatRequest input) {
                if (started.getCount() == 0) return Flux.just("Hi", " there");
                return Flux.<String>never().doOnRequest(n -> started.countDown())
                        .doOnCancel(cancelled::countDown);
            }
        }, events::add);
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
