package in.ritesh.aura.dto.response;

/** Only the fields shared with the model and the per-reply disclosure. */
public final class MemoryFact {
    private final String key;
    private final String content;

    public MemoryFact(String key, String content) {
        this.key = key;
        this.content = content;
    }

    public String getKey() { return key; }
    public String getContent() { return content; }
}
