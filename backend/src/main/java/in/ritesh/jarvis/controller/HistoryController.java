package in.ritesh.jarvis.controller;

import in.ritesh.jarvis.entity.Conversation;
import in.ritesh.jarvis.service.HistoryService;
import in.ritesh.jarvis.dto.request.HistoryRequest;
import in.ritesh.jarvis.dto.response.HistoryResponse;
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
    public List<Conversation> list() { return history.list(); }

    @GetMapping("/{id}")
    public HistoryResponse read(@PathVariable UUID id) { return history.read(id); }

    @PutMapping("/{id}")
    public Conversation save(@PathVariable UUID id, @Valid @RequestBody HistoryRequest change) {
        return history.save(id, change);
    }
}
