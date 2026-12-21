package in.ritesh.jarvis.service.memory;

import in.ritesh.jarvis.dto.response.MemorySuggestion;
import java.time.Duration;
import java.util.List;

public interface MemoryExtractor {
    List<MemorySuggestion> extract(ChatCompletedEvent event, Duration timeout);
}
