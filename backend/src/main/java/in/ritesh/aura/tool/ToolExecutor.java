package in.ritesh.aura.tool;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.dto.response.ToolApproval;
import in.ritesh.aura.tool.PermissionPolicy.Decision;
import in.ritesh.aura.tool.PermissionPolicy.Source;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@Service
public class ToolExecutor {
    @FunctionalInterface
    public interface Action<T> {
        T run(URI target) throws IOException, InterruptedException;
    }

    private final PermissionPolicy policy;
    private final Duration timeout;
    private final ConcurrentHashMap<UUID, Pending> pending = new ConcurrentHashMap<>();

    @Autowired
    public ToolExecutor(PermissionPolicy policy) {
        this(policy, Duration.ofSeconds(30));
    }

    ToolExecutor(PermissionPolicy policy, Duration timeout) {
        this.policy = policy;
        this.timeout = timeout;
    }

    public Session open(ChatRequest request) {
        return new Session(request.getId(), request.isWebAccessEnabled());
    }

    public boolean decide(UUID requestId, UUID approvalId, boolean approved) {
        var current = pending.get(requestId);
        return current != null && current.id.equals(approvalId) && current.remaining() > 0
                && current.answer.complete(approved);
    }

    private final class Pending {
        final UUID id = UUID.randomUUID();
        final long deadline = System.nanoTime() + timeout.toNanos();
        final CompletableFuture<Boolean> answer = new CompletableFuture<>();

        long remaining() { return deadline - System.nanoTime(); }
    }

    public final class Session implements AutoCloseable {
        private final UUID requestId;
        private final boolean webEnabled;
        private final Sinks.Many<ChatChunk> events = Sinks.many().unicast().onBackpressureBuffer();
        private final Set<URI> declined = ConcurrentHashMap.newKeySet();
        private volatile boolean closed;
        private Pending waiting;

        private Session(UUID requestId, boolean webEnabled) {
            this.requestId = requestId;
            this.webEnabled = webEnabled;
        }

        public Flux<ChatChunk> events() { return events.asFlux(); }

        // The decision endpoint cannot replace the target or the action captured here.
        public <T> T execute(String tool, Source source, URI target, Action<T> action)
                throws IOException, InterruptedException {
            var decision = policy.evaluate(tool, webEnabled, source, target);
            if (closed || decision == Decision.DENY || declined.contains(target)) {
                throw new SecurityException("Tool access blocked.");
            }
            if (decision == Decision.ASK && !ask(tool, source, target)) {
                declined.add(target);
                throw new SecurityException("Visit not approved. Do not retry this visit.");
            }
            if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedException();
            return action.run(target);
        }

        private boolean ask(String tool, Source source, URI target) throws InterruptedException {
            var request = new Pending();
            synchronized (this) {
                if (closed || waiting != null || pending.putIfAbsent(requestId, request) != null) return false;
                waiting = request;
            }
            try {
                var preview = new ToolApproval(request.id, tool, source.name(), target.toASCIIString(),
                        System.currentTimeMillis() + timeout.toMillis());
                if (events.tryEmitNext(ChatChunk.approval(preview)).isFailure()) return false;
                return request.answer.get(request.remaining(), TimeUnit.NANOSECONDS);
            } catch (TimeoutException | ExecutionException unavailable) {
                return false;
            } finally {
                synchronized (this) {
                    pending.remove(requestId, request);
                    waiting = null;
                    if (!closed) events.tryEmitNext(new ChatChunk("approval_closed", request.id.toString()));
                }
            }
        }

        @Override
        public synchronized void close() {
            closed = true;
            if (waiting != null) {
                pending.remove(requestId, waiting);
                waiting.answer.complete(false);
            }
            events.tryEmitComplete();
        }
    }
}
