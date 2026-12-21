package in.ritesh.jarvis.exception;

import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    public static class ApiError {
        private final String errorCode;
        private final String message;
        private final Map<String, String> fields;

        public ApiError(String errorCode, String message) {
            this(errorCode, message, Map.of());
        }

        public ApiError(String errorCode, String message, Map<String, String> fields) {
            this.errorCode = errorCode;
            this.message = message;
            this.fields = fields;
        }

        public String getErrorCode() { return errorCode; }
        public String getMessage() { return message; }
        public Map<String, String> getFields() { return fields; }
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> validation(MethodArgumentNotValidException error) {
        Map<String, String> fields = new TreeMap<>();
        for (var violation : error.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(violation.getField(), violation.getDefaultMessage());
            if (fields.size() == 20) break;
        }
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(new ApiError("VALIDATION_FAILED", "Check the request fields.", fields));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> invalidBody() {
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(new ApiError("INVALID_BODY", "Check the JSON body and field types."));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ApiError> invalidParameter() {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_PARAMETER", "Check the path and query parameters."));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ApiError> rejected(ResponseStatusException error) {
        String code = switch (error.getStatusCode().value()) {
            case 404 -> "NOT_FOUND";
            case 409 -> "CONFLICT";
            default -> "INVALID_REQUEST";
        };
        String message = error.getReason() == null ? "Request rejected." : error.getReason();
        return ResponseEntity.status(error.getStatusCode()).body(new ApiError(code, message));
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, DataIntegrityViolationException.class})
    ResponseEntity<ApiError> concurrentWrite() {
        return ResponseEntity.status(409).body(new ApiError("CONFLICT", "Reload before retrying."));
    }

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
