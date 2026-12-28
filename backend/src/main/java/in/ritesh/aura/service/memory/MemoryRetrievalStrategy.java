package in.ritesh.aura.service.memory;

import in.ritesh.aura.dto.response.MemoryFact;
import java.util.List;

public interface MemoryRetrievalStrategy {
    List<MemoryFact> retrieve(String query);
}
