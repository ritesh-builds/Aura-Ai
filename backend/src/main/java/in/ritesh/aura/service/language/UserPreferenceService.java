package in.ritesh.aura.service.language;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.repository.LanguagePreferenceRepository;
import in.ritesh.aura.service.language.LanguageDecision.Scope;
import in.ritesh.aura.service.memory.MemoryRules;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class UserPreferenceService {
    private static final Pattern LANGUAGE = Pattern.compile("\\b(hinglish|hindi|english)\\b");
    private static final Pattern RESET = Pattern.compile(
            "(?:reset (?:my )?(?:response )?language|auto detect language|language auto|automatic language)");
    private static final Pattern NEGATION = Pattern.compile(
            "(?U)\\b(?:not|never|dont|don't|don’t|mat|nahi|nhi|nahin|avoid|stop|without|instead of|मत|नहीं)\\b");
    private static final Pattern REMEMBER = Pattern.compile(
            "^(?:please )?(?:remember|yaad rakh(?:na|o)?|save my preference)(?: that| to| ki)? "
            + "| (?:please )?(?:(?:ye |yeh )?yaad rakh(?:na|o)?|remember this)$");
    private static final Pattern ONCE = Pattern.compile(
            "\\b(?:only this|this (?:reply|answer|time|one|response)|just once|for now|is baar|iss baar|"
            + "is bar|bas is|iska|iss? (?:answer|reply|sawal|question)|ek baar)\\b");
    private static final Pattern CHAT = Pattern.compile(
            "\\b(?:from now on|from now|in this chat|throughout|always|ab se|aaj se|hamesha|"
            + "baat|speak|talk|converse|chat with me|keep replying|switch to|prefer)\\b");
    private static final Pattern TASK = Pattern.compile(
            "\\b(?:explain|translate|write|summari[sz]e|describe|define|draft|convert|samjha\\w*|bata\\w*|likh\\w*)\\b");
    private static final Pattern CANDIDATE = Pattern.compile(
            "\\b(?:reply|respond|answer|speak|talk|chat|baat|likh|bolo|bol|use|karo|kar|krr?|do|de|rakh|prefer|please)\\b");

    // A persistent instruction must match the complete request, not a substring of quoted content.
    private static final Pattern DIRECT = Pattern.compile(
            "(?:(?:please|aura|ai|tu|tum|aap|mujhse|mere se|mujhe|ab se|aaj se|hamesha|always|sirf|only|"
            + "from now on|in this chat|for this chat|can you|could you|i want you to|i prefer|"
            + "use|switch to|talk to me|speak to me|reply|answer|respond|speak|talk|chat|"
            + "my preferred language is|my language is|my preference is|in) ){0,8}"
            + "(?:hinglish|hindi|english)"
            + "(?: (?:mein|mai|me|main|m|hi|se|baat|bat|reply|answer|respond|responses|replies|"
            + "bol|bolo|karo|kro|karen|kijiye|karna|krna|kar|krr?|kariye|de|do|dena|pasand|hai|please|only|from now on|always)){0,8}");

    private final Optional<LanguagePreferenceRepository> repository;
    private final LanguageClassifier classifier;

    public UserPreferenceService(Optional<LanguagePreferenceRepository> repository, LanguageClassifier classifier) {
        this.repository = repository;
        this.classifier = classifier;
    }

    public LanguageDecision resolve(ChatRequest request) {
        var current = request.getConversationLanguage();
        var text = request.getMessage().strip().toLowerCase(Locale.ROOT);
        if (text.length() <= 500 && !text.contains("\"") && !text.contains("`")
                && !text.contains("“") && !text.contains("”") && !text.contains("‘") && !text.contains("'")
                && !MemoryRules.sensitive(text)
                && !NEGATION.matcher(text).find()) {
            text = normalize(text);
            var marker = REMEMBER.matcher(text);
            boolean remember = marker.find();
            var command = remember ? marker.replaceAll("").strip() : text;
            if (current != ResponseLanguage.DEFAULT && (text.matches(
                    "(?:ye |yeh |this )?(?:language |preference )yaad rakh(?:na|o)|remember (?:this|my) language")
                    || confirmsLastLanguage(text, request))) {
                return change(current, current, Scope.GLOBAL);
            }
            if (RESET.matcher(command).matches()) {
                return change(ResponseLanguage.AUTO, current, remember ? Scope.GLOBAL : Scope.CHAT);
            }
            var match = LANGUAGE.matcher(command);
            if (match.find()) {
                var target = ResponseLanguage.valueOf(match.group().toUpperCase(Locale.ROOT));
                if (!match.find()) {
                    Scope scope = detect(command, remember, request.getModel());
                    if (scope != Scope.NONE) return change(target, current, scope);
                }
            }
        }
        return new LanguageDecision(preferredLanguage(request), current, Scope.NONE);
    }

    /** Resolve the existing setting without classifying a new language instruction. */
    public ResponseLanguage preferredLanguage(ChatRequest request) {
        var current = request.getConversationLanguage();
        if (current != ResponseLanguage.DEFAULT) return current;
        return request.isTemporary() ? ResponseLanguage.AUTO : defaultLanguage();
    }

    private String normalize(String text) {
        return text.replaceAll("[.,:!?।\\s]+", " ").strip()
                .replace("हिंग्लिश", "hinglish").replace("हिंदी", "hindi").replace("हिन्दी", "hindi")
                .replace("अंग्रेज़ी", "english").replace("अंग्रेजी", "english")
                .replace("याद रखना", "yaad rakhna").replace("मुझसे", "mujhse")
                .replace("में", "mein").replace("बात", "baat").replace("करो", "karo")
                .replace("जवाब दो", "reply do");
    }

    // A bare confirmation is meaningful only immediately after a direct language request.
    private boolean confirmsLastLanguage(String text, ChatRequest request) {
        if (!text.matches("yaad rakh(?:na|o)?|remember this") || request.getHistory().isEmpty()) return false;
        String last = request.getHistory().getLast().getQuestion();
        if (last.length() > 500) return false;
        String command = normalize(last.toLowerCase(Locale.ROOT));
        var language = LANGUAGE.matcher(command);
        return DIRECT.matcher(command).matches() && language.find()
                && request.getConversationLanguage().name().equalsIgnoreCase(language.group());
    }

    private Scope detect(String command, boolean remember, String model) {
        if (DIRECT.matcher(command).matches()) {
            if (remember) return Scope.GLOBAL;
            return Scope.CHAT;
        }
        if (command.matches("^(?:what does|why does|who|when did|he|she|they)\\b.*")) return Scope.NONE;
        boolean directed = command.matches(".*\\b(?:in (?:hinglish|english|hindi)|"
                + "(?:hinglish|english|hindi) (?:me|mein|mai|main|m))\\b.*");
        if (directed && ONCE.matcher(command).find()) return Scope.ONCE;
        if (directed && CHAT.matcher(command).find() && !TASK.matcher(command).find()) return Scope.CHAT;
        if (directed && TASK.matcher(command).find()) return Scope.ONCE;
        if (!CANDIDATE.matcher(command).find()) return Scope.NONE;
        // An inference may select a reply or chat scope. It cannot authorize a global write.
        Scope inferred = classifier.classify(command, model);
        return inferred == Scope.CHAT || inferred == Scope.ONCE ? inferred : Scope.NONE;
    }

    private LanguageDecision change(ResponseLanguage target, ResponseLanguage current, Scope scope) {
        return new LanguageDecision(target, scope == Scope.ONCE ? current : target, scope);
    }

    private ResponseLanguage defaultLanguage() {
        try {
            return repository.map(LanguagePreferenceRepository::read).orElse(ResponseLanguage.AUTO);
        } catch (RuntimeException unavailable) {
            return ResponseLanguage.AUTO;
        }
    }

    public String finish(LanguageDecision decision, boolean temporary) {
        if (decision.getScope() != Scope.GLOBAL) return null;
        if (temporary) return "TEMPORARY";
        try {
            return repository.filter(repo -> repo.save(decision.getReply())).isPresent() ? "SAVED" : "NOT_SAVED";
        } catch (RuntimeException unavailable) {
            return "NOT_SAVED";
        }
    }
}
