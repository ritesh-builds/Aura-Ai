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
        if (result == null || result.models() == null) {
            throw new RestClientException("Missing model list");
        }
        return result.models();
    }

    public Info show(String name) {
        var info = client.post().uri("/api/show").body(Map.of("model", name))
                .retrieve().body(Info.class);
        if (info == null || info.capabilities() == null) {
            throw new RestClientException("Missing model capabilities");
        }
        return info;
    }

    private record Tags(List<Tag> models) {}

    public record Tag(String name, String digest, Long size, Details details,
                      @JsonProperty("remote_model") String remoteModel,
                      @JsonProperty("remote_host") String remoteHost) {
        public boolean local() {
            return name != null && !name.isBlank() && remoteModel == null && remoteHost == null
                    && !name.endsWith(":cloud") && !name.endsWith("-cloud");
        }
    }

    public record Details(@JsonProperty("parameter_size") String parameters,
                          @JsonProperty("quantization_level") String quantization) {}

    public record Info(List<String> capabilities, @JsonProperty("model_info") Map<String, Object> metadata,
                       @JsonProperty("remote_model") String remoteModel,
                       @JsonProperty("remote_host") String remoteHost) {
        public Integer contextLength() {
            if (metadata == null) return null;
            var length = metadata.get(metadata.get("general.architecture") + ".context_length");
            return length instanceof Number n && n.intValue() > 0 ? n.intValue() : null;
        }
    }
}
