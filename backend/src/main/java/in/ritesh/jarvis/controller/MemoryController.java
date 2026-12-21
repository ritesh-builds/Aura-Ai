package in.ritesh.jarvis.controller;

import in.ritesh.jarvis.dto.request.MemoryRequest;
import in.ritesh.jarvis.dto.request.MemorySearch;
import in.ritesh.jarvis.dto.response.MemoryPage;
import in.ritesh.jarvis.dto.response.MemoryResponse;
import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.service.MemoryService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile({"mysql", "historytest"})
@RequestMapping("/api/v1/memories")
public class MemoryController {
    private final MemoryService memories;

    public MemoryController(MemoryService memories) {
        this.memories = memories;
    }

    @GetMapping
    public List<MemoryResponse> list(@RequestParam(defaultValue = "ACTIVE") MemoryStatus status) {
        return memories.list(status);
    }

    @GetMapping("/search")
    public MemoryPage search(@Valid @ModelAttribute MemorySearch query) {
        return memories.search(query);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MemoryResponse save(@Valid @RequestBody MemoryRequest request) {
        return memories.save(request);
    }

    @PutMapping("/{id}")
    public MemoryResponse edit(@PathVariable long id, @Valid @RequestBody MemoryRequest request) {
        return memories.edit(id, request);
    }

    @PatchMapping("/{id}/archive")
    public MemoryResponse archive(@PathVariable long id, @RequestParam long revision) {
        return memories.archive(id, revision);
    }

    @PatchMapping("/{id}/restore")
    public MemoryResponse restore(@PathVariable long id, @RequestParam long revision) {
        return memories.restore(id, revision);
    }
}
