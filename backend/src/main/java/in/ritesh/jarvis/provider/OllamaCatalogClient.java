package in.ritesh.jarvis.provider;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Metadata only. Discovery must never pull a model or generate text. */
@Component
public class OllamaCatalogClient {
    private final RestClient client;

    public OllamaCatalogClient(@Value("${spring.ai.ollama.base-url}") String baseUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public List<Tag> list() {
        var result = client.get().uri("/api/tags").retrieve().body(Tags.class);
        if (result == null || result.getModels() == null) {
            throw new RestClientException("Missing model list");
        }
        return result.getModels();
    }

    public Info show(String name) {
        var info = client.post().uri("/api/show").body(Map.of("model", name))
                .retrieve().body(Info.class);
        if (info == null || info.getCapabilities() == null) {
            throw new RestClientException("Missing model capabilities");
        }
        return info;
    }

    private static class Tags {
        private List<Tag> models;

        public List<Tag> getModels() { return models; }
        public void setModels(List<Tag> models) { this.models = models; }
    }

    public static class Tag {
        private String name;

        private String digest;

        private Long size;

        private Details details;

        @JsonProperty("remote_model")
        private String remoteModel;

        @JsonProperty("remote_host")
        private String remoteHost;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public String getDigest() { return digest; }
        public void setDigest(String digest) { this.digest = digest; }

        public Long getSize() { return size; }
        public void setSize(Long size) { this.size = size; }

        public Details getDetails() { return details; }
        public void setDetails(Details details) { this.details = details; }

        public String getRemoteModel() { return remoteModel; }
        public void setRemoteModel(String remoteModel) { this.remoteModel = remoteModel; }

        public String getRemoteHost() { return remoteHost; }
        public void setRemoteHost(String remoteHost) { this.remoteHost = remoteHost; }

        public boolean local() {
            return name != null && !name.isBlank() && remoteModel == null && remoteHost == null
                    && !name.endsWith(":cloud") && !name.endsWith("-cloud");
        }
    }

    public static class Details {
        @JsonProperty("parameter_size")
        private String parameters;

        @JsonProperty("quantization_level")
        private String quantization;

        public String getParameters() { return parameters; }
        public void setParameters(String parameters) { this.parameters = parameters; }

        public String getQuantization() { return quantization; }
        public void setQuantization(String quantization) { this.quantization = quantization; }
    }

    public static class Info {
        private List<String> capabilities;

        @JsonProperty("model_info")
        private Map<String, Object> metadata;

        @JsonProperty("remote_model")
        private String remoteModel;

        @JsonProperty("remote_host")
        private String remoteHost;

        public List<String> getCapabilities() { return capabilities; }
        public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities; }

        public Map<String, Object> getMetadata() { return metadata; }
        public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }

        public String getRemoteModel() { return remoteModel; }
        public void setRemoteModel(String remoteModel) { this.remoteModel = remoteModel; }

        public String getRemoteHost() { return remoteHost; }
        public void setRemoteHost(String remoteHost) { this.remoteHost = remoteHost; }

        public Integer getContextLength() {
            if (metadata == null) return null;
            var length = metadata.get(metadata.get("general.architecture") + ".context_length");
            return length instanceof Number n && n.intValue() > 0 ? n.intValue() : null;
        }
    }
}
