package in.ritesh.aura.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum ResponseLanguage {
    DEFAULT, AUTO, HINGLISH, HINDI, ENGLISH;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ResponseLanguage parse(String value) {
        return valueOf(value);
    }
}
