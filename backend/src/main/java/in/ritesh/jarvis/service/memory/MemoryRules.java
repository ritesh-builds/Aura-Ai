package in.ritesh.jarvis.service.memory;

import java.util.regex.Pattern;

public final class MemoryRules {
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9]*(?:[._-][a-z0-9]+)*");
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)pass[._\\s-]?(?:word|code)|api[._\\s-]?key|one[._\\s-]?time[._\\s-]?(?:code|pin)"
            + "|(?<![a-z])otp(?![a-z])|private[._\\s-]?key|bearer\\s+|(?:access|refresh)[._\\s-]?token"
            + "|sk-[a-z0-9_-]{16,}|gh[pousr]_[a-z0-9]{20,}");

    private MemoryRules() {}

    public static boolean sensitive(String text) {
        return SENSITIVE.matcher(text).find();
    }

    public static boolean allowed(String key, String content) {
        return KEY.matcher(key).matches() && !sensitive(key) && !sensitive(content);
    }
}
