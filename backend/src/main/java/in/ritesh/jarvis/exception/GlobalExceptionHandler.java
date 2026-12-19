package in.ritesh.jarvis.exception;

import in.ritesh.jarvis.controller.ChatController;
import in.ritesh.jarvis.controller.ModelController;
import java.net.SocketTimeoutException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

@RestControllerAdvice(assignableTypes = {ModelController.class, ChatController.class})
public class GlobalExceptionHandler {
    public record ApiError(String errorCode, String message) {}

    @ExceptionHandler(ChatException.class)
    ResponseEntity<ApiError> chatFailure(ChatException failure) {
        return switch (failure.reason()) {
            case INVALID_REQUEST -> ResponseEntity.badRequest()
                    .body(new ApiError("INVALID_REQUEST", "Check the message and conversation history."));
            case DUPLICATE_ID -> ResponseEntity.status(409)
                    .body(new ApiError("DUPLICATE_ID", "This request is already running."));
        };
    }

    @ExceptionHandler(ResourceAccessException.class)
    ResponseEntity<ApiError> unavailable(ResourceAccessException failure) {
        if (failure.getMostSpecificCause() instanceof SocketTimeoutException) {
            return ResponseEntity.status(504).body(new ApiError("OLLAMA_TIMEOUT", "Ollama took too long to respond."));
        }
        return ResponseEntity.status(503).body(new ApiError("OLLAMA_UNAVAILABLE", "Start Ollama and try again."));
    }

    @ExceptionHandler(RestClientException.class)
    ResponseEntity<ApiError> invalidResponse() {
        return ResponseEntity.status(502).body(new ApiError("MODEL_DISCOVERY_FAILED",
                "Ollama could not provide model details. Refresh to try again."));
    }
}
