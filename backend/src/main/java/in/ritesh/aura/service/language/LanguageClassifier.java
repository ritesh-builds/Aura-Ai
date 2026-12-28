package in.ritesh.aura.service.language;

import in.ritesh.aura.service.language.LanguageDecision.Scope;

@FunctionalInterface
public interface LanguageClassifier {
    Scope classify(String message, String model);
}
