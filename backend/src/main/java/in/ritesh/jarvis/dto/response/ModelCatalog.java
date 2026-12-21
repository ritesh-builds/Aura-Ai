package in.ritesh.jarvis.dto.response;

import java.util.List;

public class ModelCatalog {
    private List<Model> models;
    private String defaultModel;
    private int unavailableCount;

    public ModelCatalog() {}

    public ModelCatalog(List<Model> models, String defaultModel, int unavailableCount) {
        this.models = models;
        this.defaultModel = defaultModel;
        this.unavailableCount = unavailableCount;
    }

    public List<Model> getModels() { return models; }
    public void setModels(List<Model> models) { this.models = models; }

    public String getDefaultModel() { return defaultModel; }
    public void setDefaultModel(String defaultModel) { this.defaultModel = defaultModel; }

    public int getUnavailableCount() { return unavailableCount; }
    public void setUnavailableCount(int unavailableCount) { this.unavailableCount = unavailableCount; }

    public static class Model {
        private String name;
        private List<String> aliases;
        private Long sizeBytes;
        private String parameterSize;
        private String quantization;
        private Integer contextLength;
        private List<String> capabilities;

        public Model() {}

        public Model(
                String name,
                List<String> aliases,
                Long sizeBytes,
                String parameterSize,
                String quantization,
                Integer contextLength,
                List<String> capabilities) {
            this.name = name;
            this.aliases = aliases;
            this.sizeBytes = sizeBytes;
            this.parameterSize = parameterSize;
            this.quantization = quantization;
            this.contextLength = contextLength;
            this.capabilities = capabilities;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public List<String> getAliases() { return aliases; }
        public void setAliases(List<String> aliases) { this.aliases = aliases; }

        public Long getSizeBytes() { return sizeBytes; }
        public void setSizeBytes(Long sizeBytes) { this.sizeBytes = sizeBytes; }

        public String getParameterSize() { return parameterSize; }
        public void setParameterSize(String parameterSize) { this.parameterSize = parameterSize; }

        public String getQuantization() { return quantization; }
        public void setQuantization(String quantization) { this.quantization = quantization; }

        public Integer getContextLength() { return contextLength; }
        public void setContextLength(Integer contextLength) { this.contextLength = contextLength; }

        public List<String> getCapabilities() { return capabilities; }
        public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities; }
    }
}
