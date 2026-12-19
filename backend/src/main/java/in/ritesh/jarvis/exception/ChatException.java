package in.ritesh.jarvis.exception;

public class ChatException extends RuntimeException {
    public enum Reason { INVALID_REQUEST, DUPLICATE_ID }
    private final Reason reason;

    public ChatException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
