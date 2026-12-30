package in.ritesh.aura.service.fastreply;

import in.ritesh.aura.enums.ResponseLanguage;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ReplySelector {
    private final Map<ResponseLanguage, Map<FastReplyIntent, Pool>> replies = new EnumMap<>(ResponseLanguage.class);

    public ReplySelector() {
        var mapper = JsonMapper.builder().build();
        replies.put(ResponseLanguage.ENGLISH, load(mapper, "english"));
        replies.put(ResponseLanguage.HINGLISH, load(mapper, "hinglish"));
        replies.put(ResponseLanguage.HINDI, load(mapper, "hindi"));
    }

    String next(FastReplyIntent intent, ResponseLanguage language) {
        return replies.get(language).get(intent).next();
    }

    private static Map<FastReplyIntent, Pool> load(JsonMapper mapper, String language) {
        String path = "fast-replies/" + language + ".json";
        try (var stream = new ClassPathResource(path).getInputStream()) {
            var options = mapper.readValue(stream, new TypeReference<Map<FastReplyIntent, List<String>>>() {});
            var pools = new EnumMap<FastReplyIntent, Pool>(FastReplyIntent.class);
            for (FastReplyIntent intent : FastReplyIntent.values()) {
                var lines = options.get(intent);
                if (lines == null || lines.isEmpty() || lines.stream().anyMatch(s -> s == null || s.isBlank())
                        || lines.stream().distinct().count() != lines.size()) {
                    throw new IllegalArgumentException("Expected unique, nonblank replies for " + intent);
                }
                pools.put(intent, new Pool(List.copyOf(lines)));
            }
            return pools;
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Cannot load " + path, failure);
        }
    }

    private static final class Pool {
        private final List<String> options;
        private int last = -1;

        Pool(List<String> options) {
            this.options = options;
        }

        synchronized String next() {
            int size = options.size();
            if (size == 1) return options.getFirst();
            var random = ThreadLocalRandom.current();
            last = last < 0 ? random.nextInt(size) : (last + random.nextInt(1, size)) % size;
            return options.get(last);
        }
    }
}
