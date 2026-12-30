package in.ritesh.aura.service.fastreply;

import in.ritesh.aura.dto.request.ChatRequest;
import java.util.Optional;

@FunctionalInterface
public interface FastReplyService {
    /** An empty result leaves the request to the normal model pipeline. */
    Optional<String> reply(ChatRequest request);
}
