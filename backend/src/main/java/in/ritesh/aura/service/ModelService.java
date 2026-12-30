package in.ritesh.aura.service;

import in.ritesh.aura.dto.response.ModelCatalog;
import in.ritesh.aura.dto.response.ModelCatalog.Model;
import in.ritesh.aura.provider.OllamaCatalogClient;
import in.ritesh.aura.provider.OllamaCatalogClient.Tag;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

@Service
public class ModelService {
    private final OllamaCatalogClient ollama;
    private final String preferred;

    public ModelService(OllamaCatalogClient ollama, @Value("${spring.ai.ollama.chat.model}") String preferred) {
        this.ollama = ollama;
        this.preferred = preferred;
    }

    public ModelCatalog listChatModels() {
        var groups = ollama.list().stream().filter(Tag::local)
                .collect(Collectors.groupingBy(tag -> tag.getDigest() == null || tag.getDigest().isBlank()
                        ? tag.getName() : tag.getDigest(), LinkedHashMap::new, Collectors.toList()));
        var models = new ArrayList<Model>();
        int unavailable = 0;
        RestClientException lastFailure = null;

        for (List<Tag> tags : groups.values()) {
            // Prefer the configured tag, then an explicit version over :latest.
            tags.sort(Comparator.comparing((Tag tag) -> !preferred.equals(tag.getName()))
                    .thenComparing(tag -> tag.getName().endsWith(":latest")).thenComparing(Tag::getName));
            var tag = tags.getFirst();
            try {
                var info = ollama.show(tag.getName());
                if (info.getRemoteModel() != null || info.getRemoteHost() != null
                        || !info.getCapabilities().contains("completion")) continue;

                var aliases = tags.stream().skip(1).map(Tag::getName).toList();
                var details = tag.getDetails();
                models.add(new Model(tag.getName(), aliases, tag.getSize(),
                        details == null ? null : details.getParameters(),
                        details == null ? null : details.getQuantization(),
                        info.getContextLength(), info.getCapabilities()));
            } catch (RestClientException failure) {
                // A single broken manifest should not hide other usable models.
                unavailable++;
                lastFailure = failure;
            }
        }
        if (models.isEmpty() && lastFailure != null) throw lastFailure;

        models.sort(Comparator.comparing((Model model) -> !preferred.equals(model.getName()))
                .thenComparing(Model::getName));
        return new ModelCatalog(models, models.isEmpty() ? null : models.getFirst().getName(), unavailable);
    }

    public boolean supportsTools(String modelName) {
        if (modelName == null || modelName.isBlank()) return false;
        try {
            return listChatModels().getModels().stream()
                    .anyMatch(m -> modelName.equals(m.getName())
                            && m.getCapabilities() != null
                            && m.getCapabilities().contains("tools"));
        } catch (RestClientException failure) {
            return false;
        }
    }
}
