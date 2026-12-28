package in.ritesh.aura.service.memory;

import in.ritesh.aura.dto.response.MemoryFact;
import java.util.List;

public final class MemoryContext {
    public enum Status { OFF, UNAVAILABLE, NONE, USED }

    private final Status status;
    private final List<MemoryFact> facts;
    private final String payload;

    private MemoryContext(Status status, List<MemoryFact> facts, String payload) {
        this.status = status;
        this.facts = List.copyOf(facts);
        this.payload = payload;
    }

    public static MemoryContext used(List<MemoryFact> facts, String payload) {
        return new MemoryContext(Status.USED, facts, payload);
    }

    public static MemoryContext empty(Status status) {
        return new MemoryContext(status, List.of(), "");
    }

    public Status getStatus() { return status; }
    public List<MemoryFact> getFacts() { return facts; }
    public String getPayload() { return payload; }
}
