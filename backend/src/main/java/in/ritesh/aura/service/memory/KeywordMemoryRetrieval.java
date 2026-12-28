package in.ritesh.aura.service.memory;

import in.ritesh.aura.dto.response.MemoryFact;
import in.ritesh.aura.entity.Memory;
import in.ritesh.aura.enums.MemoryStatus;
import in.ritesh.aura.enums.MemoryType;
import in.ritesh.aura.repository.MemoryRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile({"mysql", "historytest"})
public class KeywordMemoryRetrieval implements MemoryRetrievalStrategy {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M}]+");
    private static final Set<String> STOP = Set.of(
            "the","and","or","an","are","is","to","in","of","for","on","it","do","does","did","we","our",
            "me","you","my","your","this","that","can","could","would","what","where","when","why","how",
            "was","tell","please","about","explain","help","with","from","have","like","remember","give",
            "hi","hello","ok","okay","thanks","bhai","hai","kya","ka","ki","ke","ko","se","mein","main",
            "mera","meri","mere","mujhe","batao","aur","kar","karo","samjhao","है","क्या","मेरा","मेरी");
    private static final Set<String> STYLE_KEYS = Set.of(
            "user.language", "user.response_style", "response.language", "response.style", "preference.language");
    private static final int CANDIDATE_LIMIT = 64;

    private final MemoryRepository memories;
    private final double relevanceWeight;
    private final double importanceWeight;
    private final double recencyWeight;
    private final double minimumScore;

    public KeywordMemoryRetrieval(MemoryRepository memories,
            @Value("${aura.memory.relevance-weight:0.60}") double relevanceWeight,
            @Value("${aura.memory.importance-weight:0.25}") double importanceWeight,
            @Value("${aura.memory.recency-weight:0.15}") double recencyWeight,
            @Value("${aura.memory.minimum-score:0.40}") double minimumScore) {
        this.memories = memories;
        this.relevanceWeight = relevanceWeight;
        this.importanceWeight = importanceWeight;
        this.recencyWeight = recencyWeight;
        this.minimumScore = minimumScore;
    }

    @Override
    @Transactional(readOnly = true, timeout = 2)
    public List<MemoryFact> retrieve(String query) {
        Set<String> terms = words(query, 8);
        Specification<Memory> filter = (root, criteria, cb) -> {
            var matches = new ArrayList<Predicate>();
            matches.add(cb.and(cb.equal(root.get("type"), MemoryType.PREFERENCE),
                    root.get("key").in(STYLE_KEYS)));
            for (var term : terms) {
                matches.add(cb.like(cb.lower(root.get("key")), "%" + term + "%"));
                matches.add(cb.like(cb.lower(root.get("content")), "%" + term + "%"));
            }
            return cb.and(cb.equal(root.get("status"), MemoryStatus.ACTIVE),
                    cb.or(matches.toArray(Predicate[]::new)));
        };
        var order = Sort.by(Sort.Direction.DESC, "importance", "updatedAt", "id");
        List<Memory> candidates = memories.findBy(filter, q -> q.sortBy(order).limit(CANDIDATE_LIMIT).all());
        var now = LocalDateTime.now(ZoneOffset.UTC);
        return candidates.stream()
                .filter(m -> MemoryRules.allowed(m.getKey(), m.getContent()))
                .map(m -> Map.entry(m, score(m, terms, now)))
                .filter(match -> match.getValue() > 0 && match.getValue() >= minimumScore)
                .sorted(Map.Entry.<Memory, Double>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .map(m -> new MemoryFact(m.getKey(), m.getContent()))
                .toList();
    }

    private static Set<String> words(String text, int max) {
        return WORD.matcher(text.toLowerCase(Locale.ROOT)).results()
                .map(match -> match.group())
                .filter(word -> word.length() <= 48 && !STOP.contains(word))
                .distinct().limit(max).collect(Collectors.toSet());
    }

    private double score(Memory memory, Set<String> terms, LocalDateTime now) {
        Set<String> tokens = words(memory.getKey() + " " + memory.getContent(), Integer.MAX_VALUE);
        long hits = terms.stream().filter(tokens::contains).count();
        boolean style = memory.getType() == MemoryType.PREFERENCE && STYLE_KEYS.contains(memory.getKey());
        if (hits == 0 && !style) return 0;
        double relevance = hits == 0 ? 0.5 : (double) hits / Math.min(3, terms.size());
        long days = Math.max(0, ChronoUnit.DAYS.between(memory.getUpdatedAt(), now));
        double recency = 1.0 / (1.0 + days / 30.0);
        return relevanceWeight * Math.min(1, relevance)
                + importanceWeight * memory.getImportance() / 10.0 + recencyWeight * recency;
    }
}
