package in.ritesh.jarvis.dto.response;

import java.util.List;

public record ModelCatalog(List<Model> models, String defaultModel, int unavailableCount) {

    public record Model(String name, List<String> aliases, Long sizeBytes, String parameterSize,
                        String quantization, Integer contextLength, List<String> capabilities) {}
}
