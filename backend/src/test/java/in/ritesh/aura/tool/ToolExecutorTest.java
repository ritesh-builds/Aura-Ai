package in.ritesh.aura.tool;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ToolApproval;
import in.ritesh.aura.tool.PermissionPolicy.Source;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolExecutorTest {
    private static final URI TARGET = URI.create("https://example.org/docs");
    private final ToolExecutor executor = new ToolExecutor(new PermissionPolicy(), Duration.ofSeconds(2));
    private final ChatRequest input = new ChatRequest(UUID.randomUUID(), "local", "visit", List.of());
    private final AtomicInteger calls = new AtomicInteger();

    private String visit(URI target) {
        calls.incrementAndGet();
        return target.toASCIIString();
    }

    @Test
    void disabledWebAndUnknownToolsCannotRun() {
        try (var disabled = executor.open(input)) {
            assertThatThrownBy(() -> disabled.execute("read_webpage", Source.CURRENT_MESSAGE, TARGET, this::visit))
                    .isInstanceOf(SecurityException.class);
        }
        input.setWebAccessEnabled(true);
        try (var session = executor.open(input)) {
            assertThatThrownBy(() -> session.execute("unknown", Source.CURRENT_MESSAGE, TARGET, this::visit))
                    .isInstanceOf(SecurityException.class);
        }
        assertThat(calls.get()).isZero();
    }

    @Test
    void approvalIsBoundToTheRequestAndConsumedOnce() throws Exception {
        input.setWebAccessEnabled(true);
        try (var session = executor.open(input)) {
            var seen = new AtomicReference<ToolApproval>();
            session.events().filter(event -> event.getApproval() != null).subscribe(event -> {
                var approval = event.getApproval();
                seen.set(approval);
                assertThat(executor.decide(UUID.randomUUID(), approval.getId(), true)).isFalse();
                assertThat(executor.decide(input.getId(), UUID.randomUUID(), true)).isFalse();
                assertThat(executor.decide(input.getId(), approval.getId(), true)).isTrue();
                assertThat(executor.decide(input.getId(), approval.getId(), true)).isFalse();
            });
            String result = session.execute("read_webpage", Source.MODEL, TARGET, this::visit);
            assertThat(result).isEqualTo(seen.get().getTarget());
            assertThat(executor.decide(input.getId(), seen.get().getId(), true)).isFalse();
            assertThat(calls.get()).isOne();
        }
    }

    @Test
    void denialAndExpiryNeverInvokeTheAction() {
        input.setWebAccessEnabled(true);
        try (var session = executor.open(input)) {
            var prompts = new AtomicInteger();
            session.events().filter(event -> event.getApproval() != null).subscribe(event -> {
                prompts.incrementAndGet();
                executor.decide(input.getId(), event.getApproval().getId(), false);
            });
            assertThatThrownBy(() -> session.execute("read_webpage", Source.REDIRECT, TARGET, this::visit))
                    .isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> session.execute("read_webpage", Source.MODEL, TARGET, this::visit))
                    .isInstanceOf(SecurityException.class);
            assertThat(prompts.get()).isOne();
        }
        var expiring = new ToolExecutor(new PermissionPolicy(), Duration.ZERO);
        try (var session = expiring.open(input)) {
            var seen = new AtomicReference<ToolApproval>();
            session.events().filter(event -> event.getApproval() != null).subscribe(event -> seen.set(event.getApproval()));
            assertThatThrownBy(() -> session.execute("read_webpage", Source.HISTORY, TARGET, this::visit))
                    .isInstanceOf(SecurityException.class);
            assertThat(expiring.decide(input.getId(), seen.get().getId(), true)).isFalse();
        }
        assertThat(calls.get()).isZero();
    }

    @Test
    void closingTheStreamReleasesThePendingCall() throws Exception {
        input.setWebAccessEnabled(true);
        var session = executor.open(input);
        var prompt = new CompletableFuture<ToolApproval>();
        session.events().filter(event -> event.getApproval() != null).subscribe(event -> prompt.complete(event.getApproval()));
        try (var workers = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var result = workers.submit(() -> session.execute("read_webpage", Source.MODEL, TARGET, this::visit));
            var approval = prompt.get(1, TimeUnit.SECONDS);
            session.close();
            assertThatThrownBy(() -> result.get(1, TimeUnit.SECONDS)).hasCauseInstanceOf(SecurityException.class);
            assertThat(executor.decide(input.getId(), approval.getId(), true)).isFalse();
            assertThat(calls.get()).isZero();
        }
    }
}
