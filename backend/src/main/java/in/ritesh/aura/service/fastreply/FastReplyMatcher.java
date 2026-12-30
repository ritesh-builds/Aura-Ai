package in.ritesh.aura.service.fastreply;

import in.ritesh.aura.enums.ResponseLanguage;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

import static java.util.Map.entry;

@Component
public class FastReplyMatcher {
    private static final Pattern HINGLISH_HINT = Pattern.compile(
            "\\b(?:namaste|namaskar|kaise ho|kya haal|shukriya|dhanyavaad|dhanyawad|alvida|bhai|tum|aap|kaun|tumhara|aapka|tumhe|aapko|kisne|banaya|kya|kar|sakte|theek|thik|badhiya|badiya|sahi|nahi|nhi|kuch|haan|haa|hanji)\\b");
    private static final Pattern HINDI_HINT = Pattern.compile("[\\u0900-\\u097F]");
    private static final Pattern END_PUNCTUATION = Pattern.compile("[!.,?।~]+$");

    private static final Map<FastReplyIntent, Pattern> PATTERNS = Map.ofEntries(
            entry(FastReplyIntent.GREETING, Pattern.compile(
                    "^(?:hi+|he+y+|hello+|hlo+|yo+|hola|namaste|namaskar|नमस्ते|नमस्कार|हाय|हेलो)(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$")),
            entry(FastReplyIntent.CHECK_IN, Pattern.compile(
                    "^(?:how are you(?: doing)?|how r u|kaise ho|kya haal(?: hai| hain)?|sup|what'?s up|कैसे हो|क्या हाल(?: है| हैं)?)(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$")),
            entry(FastReplyIntent.THANKS, Pattern.compile(
                    "^(?:thanks?(?: you)?(?: so much| a lot)?|thx|ty|shukriya|dhanyavaad|dhanyawad)(?:\\s+aura(?:\\s+ai)?)?$")),
            entry(FastReplyIntent.BYE, Pattern.compile(
                    "^(?:bye+|good\\s?bye|see ya|see you(?: later)?|good night|gn|tata|alvida)(?:\\s+aura(?:\\s+ai)?)?$")),
            entry(FastReplyIntent.IDENTITY, Pattern.compile(
                    "^(?:who are you|what(?:'s|s| is) your name|introduce yourself|tell me about yourself|who (?:made|built|created|developed) you|tum kaun ho|aap kaun ho|(?:tumhara|aapka) naam kya hai|(?:tumhe|aapko)?\\s*kisne banaya|तुम कौन हो|आप कौन हो|किसने बनाया)(?:\\s+aura(?:\\s+ai)?)?$")),
            entry(FastReplyIntent.CAPABILITIES, Pattern.compile(
                    "^(?:what can you do|how can you help(?: me)?|what do you do|help|kya kar sakte ho|(?:aap|tum) kya kar sakte ho|आप क्या कर सकते हो|तुम क्या कर सकते हो)(?:\\s+aura(?:\\s+ai)?)?$")),
            entry(FastReplyIntent.ACK, Pattern.compile(
                    "^(?:ok+|okay+|k|cool|nice|great|awesome|got it|understood|theek hai|thik hai|badhiya|badiya|sahi hai)$")),
            entry(FastReplyIntent.DECLINE, Pattern.compile(
                    "^(?:no+|nope|nah+|nothing(?: much)?|not really|nahi|nhi|kuch nahi|नहीं|कुछ नहीं)$")),
            entry(FastReplyIntent.AFFIRM, Pattern.compile(
                    "^(?:yes+|yeah+|yep|yup|sure|haan+|haa+|hanji|हाँ|जी)$")),
            entry(FastReplyIntent.GOOD_MORNING, Pattern.compile(
                    "^good\\s+morning(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$")),
            entry(FastReplyIntent.GOOD_AFTERNOON, Pattern.compile(
                    "^good\\s+afternoon(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$")),
            entry(FastReplyIntent.GOOD_EVENING, Pattern.compile(
                    "^good\\s+evening(?:\\s+(?:aura(?:\\s+ai)?|bhai|bro|friend))?$")));

    Optional<FastReplyIntent> match(String message) {
        if (message == null || message.length() > 60) return Optional.empty();
        String clean = END_PUNCTUATION.matcher(message.strip()).replaceFirst("").strip().toLowerCase(Locale.ROOT);
        for (var rule : PATTERNS.entrySet()) {
            if (rule.getValue().matcher(clean).matches()) return Optional.of(rule.getKey());
        }
        return Optional.empty();
    }

    ResponseLanguage languageFor(String message, ResponseLanguage preferred) {
        if (preferred != ResponseLanguage.AUTO && preferred != ResponseLanguage.DEFAULT) return preferred;
        if (HINDI_HINT.matcher(message).find()) return ResponseLanguage.HINDI;
        if (HINGLISH_HINT.matcher(message.toLowerCase(Locale.ROOT)).find()) return ResponseLanguage.HINGLISH;
        return ResponseLanguage.ENGLISH;
    }
}
