package in.ritesh.jarvis.service.memory;

import in.ritesh.jarvis.dto.response.MemorySuggestion;
import in.ritesh.jarvis.service.ChatService;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MemoryExtractionListener {
    private static final Logger log = LoggerFactory.getLogger(MemoryExtractionListener.class);
    private static final long TTL = Duration.ofMinutes(5).toNanos();
    private final LinkedHashMap<UUID, Job> jobs = new LinkedHashMap<>();
    private final Executor executor;
    private final ExtractionPolicy policy;
    private final MemoryExtractor extractor;
    private final ChatService chats;

    public enum State { PENDING, READY, FAILED, BUSY }

    public static class Job {
        private final long created = System.nanoTime();
        private volatile List<MemorySuggestion> suggestions = List.of();
        private volatile State state = State.PENDING;

        public State getState() { return state; }
        public List<MemorySuggestion> getSuggestions() { return suggestions; }
    }

    public MemoryExtractionListener(@Qualifier("memoryExecutor") Executor executor,
            ExtractionPolicy policy, MemoryExtractor extractor, ChatService chats) {
        this.executor = executor;
        this.policy = policy;
        this.extractor = extractor;
        this.chats = chats;
    }

    @EventListener
    public void onCompleted(ChatCompletedEvent event) {
        if (!policy.shouldExtract(event.getMessage())) return;
        Job job = new Job();
        synchronized (jobs) {
            if (jobs.putIfAbsent(event.getRequestId(), job) != null) return;
            if (jobs.size() > 128) jobs.pollFirstEntry();
        }
        try {
            executor.execute(() -> run(event, job));
        } catch (RejectedExecutionException ex) {
            job.state = State.BUSY;
            log.warn("Skipped memory extraction because the worker queue is full");
        }
    }

    private void run(ChatCompletedEvent event, Job job) {
        try {
            // Give foreground requests priority before starting another inference.
            long deadline = job.created + Duration.ofSeconds(60).toNanos();
            while (chats.isBusy() && System.nanoTime() < deadline) Thread.sleep(100);
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                job.state = State.BUSY;
                return;
            }
            job.suggestions = extractor.extract(event, Duration.ofNanos(remaining));
            job.state = State.READY;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            job.state = State.FAILED;
        } catch (RuntimeException failure) {
            job.state = State.FAILED;
            log.warn("Memory extraction failed ({})", failure.getClass().getSimpleName());
        }
    }

    public Job find(UUID id) {
        synchronized (jobs) {
            Job job = jobs.get(id);
            return job != null && System.nanoTime() - job.created < TTL ? job : null;
        }
    }

    @Scheduled(fixedDelay = 60000)
    public void expire() {
        synchronized (jobs) {
            jobs.values().removeIf(job -> System.nanoTime() - job.created >= TTL);
        }
    }
}
