package in.ritesh.aura.dto.response;

import in.ritesh.aura.enums.ResponseLanguage;
import com.fasterxml.jackson.annotation.JsonInclude;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.service.web.WebContext;
import in.ritesh.aura.service.web.WebContext.VisitedPage;
import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ChatChunk {
    private final String type;
    private final String text;
    private final String memoryStatus;
    private final List<MemoryFact> memoriesUsed;
    private final String webStatus;
    private final List<VisitedPage> websitesVisited;

    private final ResponseLanguage conversationLanguage;
    private final String preferenceStatus;

    public ChatChunk(String type, String text) {
        this(type, text, null, null, null, null, null, null);
    }

    private ChatChunk(String type, String text, String memoryStatus, List<MemoryFact> memoriesUsed,
                      String webStatus, List<VisitedPage> websitesVisited,
                      ResponseLanguage language, String preferenceStatus) {
        this.conversationLanguage = language;
        this.preferenceStatus = preferenceStatus;
        this.type = type;
        this.text = text;
        this.memoryStatus = memoryStatus;
        this.memoriesUsed = memoriesUsed;
        this.webStatus = webStatus;
        this.websitesVisited = websitesVisited;
    }

    public static ChatChunk complete(MemoryContext context, ResponseLanguage language, String preferenceStatus) {
        return complete(context, null, language, preferenceStatus);
    }

    public static ChatChunk complete(MemoryContext context, WebContext webContext,
                                     ResponseLanguage language, String preferenceStatus) {
        boolean disclose = context.getStatus() != MemoryContext.Status.OFF;
        WebContext.Status resolvedWeb = webContext == null ? WebContext.Status.OFF : webContext.getStatus();
        boolean discloseWeb = resolvedWeb == WebContext.Status.USED
                || resolvedWeb == WebContext.Status.BLOCKED
                || resolvedWeb == WebContext.Status.UNAVAILABLE;
        return new ChatChunk("complete", "", disclose ? context.getStatus().name() : null,
                disclose ? context.getFacts() : null,
                discloseWeb ? resolvedWeb.name() : null,
                discloseWeb ? webContext.getPages() : null,
                language, preferenceStatus);
    }

    public ResponseLanguage getConversationLanguage() { return conversationLanguage; }
    public String getPreferenceStatus() { return preferenceStatus; }
    public String getMemoryStatus() { return memoryStatus; }
    public List<MemoryFact> getMemoriesUsed() { return memoriesUsed; }
    public String getWebStatus() { return webStatus; }
    public List<VisitedPage> getWebsitesVisited() { return websitesVisited; }
    public String getType() { return type; }
    public String getText() { return text; }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ChatChunk that)) return false;
        return Objects.equals(type, that.type)
                && Objects.equals(text, that.text)
                && Objects.equals(memoryStatus, that.memoryStatus)
                && Objects.equals(memoriesUsed, that.memoriesUsed)
                && Objects.equals(webStatus, that.webStatus)
                && Objects.equals(websitesVisited, that.websitesVisited)
                && conversationLanguage == that.conversationLanguage
                && Objects.equals(preferenceStatus, that.preferenceStatus);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, text, memoryStatus, memoriesUsed, webStatus, websitesVisited,
                conversationLanguage, preferenceStatus);
    }
}
