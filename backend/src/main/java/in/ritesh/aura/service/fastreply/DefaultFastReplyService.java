package in.ritesh.aura.service.fastreply;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.service.language.UserPreferenceService;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class DefaultFastReplyService implements FastReplyService {
    private final FastReplyMatcher matcher;
    private final ReplySelector selector;
    private final UserPreferenceService preferences;
    private final boolean enabled;

    public DefaultFastReplyService(FastReplyMatcher matcher, ReplySelector selector,
                                   UserPreferenceService preferences,
                                   @Value("${aura.chat.fast-greetings:true}") boolean enabled) {
        this.matcher = matcher;
        this.selector = selector;
        this.preferences = preferences;
        this.enabled = enabled;
    }

    @Override
    public Optional<String> reply(ChatRequest request) {
        // Even a one-word answer may refer to the previous assistant question.
        if (!enabled || !request.getHistory().isEmpty()) return Optional.empty();

        String message = request.getMessage();
        return matcher.match(message).map(intent -> {
            var language = matcher.languageFor(message, preferences.preferredLanguage(request));
            return selector.next(intent, language);
        });
    }
}
