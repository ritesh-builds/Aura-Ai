package in.ritesh.jarvis.dto.request;

import java.util.List;
import java.util.UUID;

public record ChatRequest(UUID id, String model, String message, List<Turn> history) {
    public record Turn(String question, String answer) {}
}
