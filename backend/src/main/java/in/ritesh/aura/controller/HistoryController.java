package in.ritesh.aura.controller;

import in.ritesh.aura.entity.Conversation;
import in.ritesh.aura.service.HistoryService;
import in.ritesh.aura.dto.request.HistoryActionRequest;
import in.ritesh.aura.dto.request.HistoryRequest;
import in.ritesh.aura.dto.response.HistoryResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile({"mysql", "historytest"})
@RequestMapping("/api/v1/chat/history")
public class HistoryController {
    private final HistoryService history;

    public HistoryController(HistoryService history) {
        this.history = history;
    }

    @GetMapping
    public List<Conversation> list(@RequestParam(defaultValue = "false") boolean includeTrashed) {
        return history.list(includeTrashed);
    }

    @PatchMapping("/{id}")
    public Conversation manage(@PathVariable UUID id, @Valid @RequestBody HistoryActionRequest request) {
        return history.manage(id, request);
    }

    @GetMapping("/{id}")
    public HistoryResponse read(@PathVariable UUID id) { return history.read(id); }

    @PutMapping("/{id}")
    public Conversation save(@PathVariable UUID id, @Valid @RequestBody HistoryRequest change) {
        return history.save(id, change);
    }
}
