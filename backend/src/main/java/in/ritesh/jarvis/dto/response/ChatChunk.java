package in.ritesh.jarvis.dto.response;

import java.util.Objects;

public class ChatChunk {
    private final String type;
    private final String text;

    public ChatChunk(String type, String text) {
        this.type = type;
        this.text = text;
    }

    public String getType() { return type; }
    public String getText() { return text; }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ChatChunk that)) return false;
        return Objects.equals(type, that.type)
                && Objects.equals(text, that.text);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, text);
    }
}
