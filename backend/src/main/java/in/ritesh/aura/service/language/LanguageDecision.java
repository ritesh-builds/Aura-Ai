package in.ritesh.aura.service.language;

import in.ritesh.aura.enums.ResponseLanguage;

public final class LanguageDecision {
    public enum Scope { NONE, ONCE, CHAT, GLOBAL }

    private final ResponseLanguage reply;
    private final ResponseLanguage conversation;
    private final Scope scope;

    public LanguageDecision(ResponseLanguage reply, ResponseLanguage conversation, Scope scope) {
        this.reply = reply;
        this.conversation = conversation;
        this.scope = scope;
    }

    public ResponseLanguage getReply() { return reply; }
    public ResponseLanguage getConversation() { return conversation; }
    public Scope getScope() { return scope; }
}
