package in.ritesh.jarvis.service.memory;

import java.util.UUID;

public final class ChatCompletedEvent {
    private final UUID requestId;
    private final String message;
    private final String model;

    public ChatCompletedEvent(UUID requestId, String message, String model) {
        this.requestId = requestId;
        this.message = message;
        this.model = model;
    }

    public UUID getRequestId() { return requestId; }
    public String getMessage() { return message; }
    public String getModel() { return model; }
}
