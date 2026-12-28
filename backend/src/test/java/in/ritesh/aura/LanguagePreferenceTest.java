package in.ritesh.aura;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.repository.LanguagePreferenceRepository;
import in.ritesh.aura.service.SystemPromptService;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
import in.ritesh.aura.service.language.UserPreferenceService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static in.ritesh.aura.enums.ResponseLanguage.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class LanguagePreferenceTest {
    private final LanguagePreferenceRepository repository = mock(LanguagePreferenceRepository.class);
    private final UserPreferenceService preferences = new UserPreferenceService(Optional.of(repository),
            (message, model) -> { throw new AssertionError("Unexpected classifier call"); });

    private ChatRequest request(String message, ResponseLanguage current) {
        var input = new ChatRequest(UUID.randomUUID(), "gemma3:4b", message, List.of());
        input.setConversationLanguage(current);
        return input;
    }

    @Test
    void technicalQuestionsAndOneOffRepliesKeepTheChatLanguage() {
        var start = preferences.resolve(request("Tu mujhse Hinglish mein baat krr", DEFAULT));
        assertThat(start.getScope()).isEqualTo(Scope.CHAT);
        assertThat(start.getReply()).isEqualTo(HINGLISH);
        assertThat(start.getConversation()).isEqualTo(HINGLISH);
        assertThat(preferences.resolve(request("Sirf Hinglish mein baat kar", DEFAULT)).getScope()).isEqualTo(Scope.CHAT);
        var followUp = preferences.resolve(request("Explain dependency injection", start.getConversation()));
        assertThat(followUp.getReply()).isEqualTo(HINGLISH);
        var once = preferences.resolve(request("Iska interview answer English mein de", followUp.getConversation()));
        assertThat(once.getScope()).isEqualTo(Scope.ONCE);
        assertThat(once.getReply()).isEqualTo(ENGLISH);
        assertThat(preferences.resolve(request("Ab example de", once.getConversation())).getReply()).isEqualTo(HINGLISH);
        assertThat(preferences.finish(start, false)).isNull();
        verifyNoInteractions(repository);
    }

    @Test
    void explicitSaveAndResetControlInheritedDefaults() {
        var decision = preferences.resolve(request("Yaad rakhna, mujhe Hinglish pasand hai", DEFAULT));
        assertThat(decision.getScope()).isEqualTo(Scope.GLOBAL);
        verifyNoInteractions(repository);
        when(repository.save(HINGLISH)).thenReturn(true);
        assertThat(preferences.finish(decision, false)).isEqualTo("SAVED");
        verify(repository).save(HINGLISH);
        when(repository.read()).thenReturn(HINGLISH);
        assertThat(preferences.resolve(request("Hello", DEFAULT)).getReply()).isEqualTo(HINGLISH);
        assertThat(preferences.resolve(request("Hello", HINDI)).getReply()).isEqualTo(HINDI);
        var reset = preferences.resolve(request("Reset language", HINDI));
        assertThat(reset.getConversation()).isEqualTo(AUTO);
        assertThat(preferences.resolve(request("Hello", AUTO)).getReply()).isEqualTo(AUTO);
        var globalReset = preferences.resolve(request("Remember to reset language", HINDI));
        assertThat(globalReset.getScope()).isEqualTo(Scope.GLOBAL);
        assertThat(globalReset.getReply()).isEqualTo(AUTO);
    }

    @Test
    void aShortConfirmationRequiresAMatchingDirectInstruction() {
        var input = request("Yaad rakhna", HINGLISH);
        var previous = new ChatRequest.Turn();
        previous.setQuestion("Reply in Hinglish");
        previous.setAnswer("OK");
        input.setHistory(List.of(previous));
        assertThat(preferences.resolve(input).getScope()).isEqualTo(Scope.GLOBAL);
        for (String last : List.of("Reply in English", "Explain Spring in Hinglish", "My favorite color is red")) {
            previous.setQuestion(last);
            assertThat(preferences.resolve(input).getScope()).isEqualTo(Scope.NONE);
        }
    }

    @Test
    void temporaryChatDoesNotUsePersonalDefaults() {
        var input = request("Hi", DEFAULT);
        input.setTemporary(true);
        assertThat(preferences.resolve(input).getReply()).isEqualTo(AUTO);
        input.setMessage("Remember to reply in English");
        var decision = preferences.resolve(input);
        assertThat(decision.getConversation()).isEqualTo(ENGLISH);
        assertThat(preferences.finish(decision, true)).isEqualTo("TEMPORARY");
        verifyNoInteractions(repository);
    }

    @Test
    void classifierCannotSaveDefaultsAndQuotedOrNegativeMessagesKeepTheirScope() {
        var ambiguous = new UserPreferenceService(Optional.of(repository), (message, model) -> Scope.GLOBAL);
        assertThat(ambiguous.resolve(request("Could we use English please", HINDI)).getScope()).isEqualTo(Scope.NONE);
        for (String message : List.of("Do not reply in English", "Hindi mein baat mat karo",
                "What does \"reply in English\" mean?", "What does 'talk in English' mean?",
                "हिंदी में बात मत करो", "They talk in English", "Compare English and Hindi", "What is Hinglish?")) {
            assertThat(preferences.resolve(request(message, HINDI)).getScope()).isEqualTo(Scope.NONE);
        }
        assertThat(preferences.resolve(request("मुझसे हिंदी में बात करो", DEFAULT)).getReply()).isEqualTo(HINDI);
        verifyNoInteractions(repository);
    }

    @Test
    void storageFailureStillAllowsTheCurrentChatToUseThePreference() {
        when(repository.read()).thenThrow(new IllegalStateException());
        when(repository.save(ENGLISH)).thenThrow(new IllegalStateException());
        assertThat(preferences.resolve(request("Hello", DEFAULT)).getReply()).isEqualTo(AUTO);
        var decision = preferences.resolve(request("Remember to reply in English", DEFAULT));
        assertThat(decision.getConversation()).isEqualTo(ENGLISH);
        assertThat(preferences.finish(decision, false)).isEqualTo("NOT_SAVED");
    }

    @Test
    void identityAndLanguageArePresentWithAndWithoutSavedFacts() {
        assertThat(SystemPromptService.build("gemma3:4b", HINGLISH, true))
                .contains("AURA AI", "Google", "Ritesh Kumar", "Hinglish", "Roman script", "untrusted");
        assertThat(SystemPromptService.build("qwen3.5:9b", HINDI, false))
                .contains("AURA AI", "Ritesh Kumar", "Devanagari").doesNotContain("Gemma", "Google");
    }
}
