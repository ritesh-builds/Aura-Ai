package in.ritesh.aura.service.fastreply;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.repository.LanguagePreferenceRepository;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
import in.ritesh.aura.service.language.UserPreferenceService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class FastReplyServiceTest {
    private final FastReplyMatcher matcher = new FastReplyMatcher();
    private final LanguagePreferenceRepository repository = mock(LanguagePreferenceRepository.class);
    private final UserPreferenceService preferences =
            new UserPreferenceService(Optional.of(repository), (text, tag) -> Scope.NONE);
    private final ReplySelector selector = mock(ReplySelector.class);
    private final FastReplyService service = new DefaultFastReplyService(matcher, selector, preferences, true);

    private ChatRequest opener(String message) {
        return new ChatRequest(UUID.randomUUID(), "local", message, List.of());
    }

    @Test
    void matchesWholeOpenersOnly() {
        assertThat(matcher.match("  Hi AURA AI?! ")).contains(FastReplyIntent.GREETING);
        assertThat(matcher.match("good afternoon bhai")).contains(FastReplyIntent.GOOD_AFTERNOON);
        assertThat(matcher.match("kaise ho?")).contains(FastReplyIntent.CHECK_IN);
        assertThat(matcher.match("नमस्ते।")).contains(FastReplyIntent.GREETING);
        assertThat(matcher.match("haan")).contains(FastReplyIntent.AFFIRM);
        assertThat(matcher.match("no")).contains(FastReplyIntent.DECLINE);

        for (String message : List.of("Hi, debug this", "Hi, reply in Hindi", "okay explain it",
                "remember this", "hi".repeat(40), "h" + "i".repeat(60))) {
            assertThat(service.reply(opener(message))).isEmpty();
        }
        verifyNoInteractions(repository, selector);
    }

    @Test
    void disabledServiceSkipsEvenExactMatches() {
        FastReplyService disabled = new DefaultFastReplyService(matcher, selector, preferences, false);
        assertThat(disabled.reply(opener("hi"))).isEmpty();
        verifyNoInteractions(repository, selector);
    }

    @Test
    void chatOverridesSavedLanguageAndTemporaryChatSkipsStoredPreference() {
        when(selector.next(eq(FastReplyIntent.GOOD_MORNING), any(ResponseLanguage.class)))
                .thenAnswer(call -> call.getArgument(1, ResponseLanguage.class).name());
        when(repository.read()).thenReturn(ResponseLanguage.HINDI);
        var request = opener("Good morning");
        assertThat(service.reply(request).orElseThrow()).isEqualTo("HINDI");
        request.setConversationLanguage(ResponseLanguage.HINGLISH);
        assertThat(service.reply(request).orElseThrow()).isEqualTo("HINGLISH");
        request.setConversationLanguage(ResponseLanguage.DEFAULT);
        request.setTemporary(true);
        assertThat(service.reply(request).orElseThrow()).isEqualTo("ENGLISH");
        verify(repository).read();
        verifyNoMoreInteractions(repository);
    }

    @Test
    void automaticLanguageUsesTheOpenerWhenStorageIsUnavailable() {
        when(repository.read()).thenThrow(new IllegalStateException("unavailable"));
        service.reply(opener("Good evening BHAI!"));
        service.reply(opener("नमस्ते"));
        verify(selector).next(FastReplyIntent.GOOD_EVENING, ResponseLanguage.HINGLISH);
        verify(selector).next(FastReplyIntent.GREETING, ResponseLanguage.HINDI);
    }

    @Test
    void eachLanguageHasItsOwnLastChoiceForEachIntent() {
        var catalog = new ReplySelector();
        for (var language : List.of(ResponseLanguage.HINDI, ResponseLanguage.ENGLISH, ResponseLanguage.HINGLISH)) {
            for (var intent : FastReplyIntent.values()) {
                assertThat(catalog.next(intent, language)).isNotBlank();
            }
        }
        String last = catalog.next(FastReplyIntent.GREETING, ResponseLanguage.ENGLISH);
        for (int i = 0; i < 20; i++) {
            catalog.next(FastReplyIntent.GREETING, ResponseLanguage.HINDI);
            String next = catalog.next(FastReplyIntent.GREETING, ResponseLanguage.ENGLISH);
            assertThat(next).isNotEqualTo(last);
            last = next;
        }
    }
}
