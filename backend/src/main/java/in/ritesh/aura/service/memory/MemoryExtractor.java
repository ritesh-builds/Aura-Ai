package in.ritesh.aura.service.memory;

import in.ritesh.aura.dto.response.MemorySuggestion;
import java.time.Duration;
import java.util.List;

public interface MemoryExtractor {
    List<MemorySuggestion> extract(ChatCompletedEvent event, Duration timeout);
}
