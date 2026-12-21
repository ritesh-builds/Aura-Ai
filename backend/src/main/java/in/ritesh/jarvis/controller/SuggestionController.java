package in.ritesh.jarvis.controller;

import in.ritesh.jarvis.service.memory.MemoryExtractionListener;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chat")
public class SuggestionController {
    private final MemoryExtractionListener listener;

    public SuggestionController(MemoryExtractionListener listener) {
        this.listener = listener;
    }

    @GetMapping("/{id}/suggestions")
    public ResponseEntity<MemoryExtractionListener.Job> suggestions(@PathVariable UUID id) {
        var job = listener.find(id);
        if (job == null) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(job);
    }
}
