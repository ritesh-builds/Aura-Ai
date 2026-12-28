package in.ritesh.aura.dto.response;

import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.dto.request.HistoryRequest.Turn;
import java.util.List;

public class HistoryResponse {
    private final long revision;
    private final List<Turn> turns;

    private final ResponseLanguage conversationLanguage;

    public HistoryResponse(long revision, List<Turn> turns, ResponseLanguage conversationLanguage) {
        this.conversationLanguage = conversationLanguage;
        this.revision = revision;
        this.turns = turns;
    }

    public ResponseLanguage getConversationLanguage() { return conversationLanguage; }
    public long getRevision() { return revision; }
    public List<Turn> getTurns() { return turns; }
}
