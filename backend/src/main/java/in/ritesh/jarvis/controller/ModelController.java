package in.ritesh.jarvis.controller;

import in.ritesh.jarvis.dto.response.ModelCatalog;
import in.ritesh.jarvis.service.ModelService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ModelController {
    private final ModelService models;

    public ModelController(ModelService models) {
        this.models = models;
    }

    @GetMapping("/api/v1/models")
    public ResponseEntity<ModelCatalog> listModels() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(models.listChatModels());
    }
}
