package in.ritesh.aura.dto.response;

import in.ritesh.aura.dto.request.HistoryRequest.Turn;
import java.util.List;

public class HistoryResponse {
    private final long revision;
    private final List<Turn> turns;

    public HistoryResponse(long revision, List<Turn> turns) {
        this.revision = revision;
        this.turns = turns;
    }

    public long getRevision() { return revision; }
    public List<Turn> getTurns() { return turns; }
}
