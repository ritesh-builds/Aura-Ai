package in.ritesh.aura.service.memory;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.MemoryFact;
import in.ritesh.aura.entity.Memory;
import in.ritesh.aura.enums.MemoryType;
import in.ritesh.aura.repository.MemoryRepository;
import in.ritesh.aura.service.PromptBuilderService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("historytest")
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:retrieval;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
@Transactional
class MemoryRetrievalTest {
    @Autowired MemoryRepository memories;
    @Autowired MemoryRetrievalStrategy strategy;

    private Memory fact(String key, String content, int importance) {
        return memories.save(new Memory(key, content, MemoryType.PREFERENCE, importance, null));
    }

    @Test
    void ranksWholeWordsAndExcludesArchivedAndUnrelatedFacts() {
        fact("learning.spring", "Spring Boot with Java", 8);
        fact("learning.java", "I study Java", 5);
        fact("learning.javascript", "JavaScript basics", 10);
        fact("music.genre", "I like jazz", 10);
        var removed = fact("old.framework", "Java Spring Boot", 10);
        removed.archive();
        memories.flush();
        assertThat(strategy.retrieve("Spring Boot Java")).extracting(MemoryFact::getKey)
                .containsExactly("learning.spring", "learning.java");
        assertThat(strategy.retrieve("Java")).extracting(MemoryFact::getKey)
                .containsExactly("learning.spring", "learning.java");
        assertThat(strategy.retrieve("Kotlin")).isEmpty();
    }

    @Test
    void appliesOnlyExplicitGlobalStyleKeysAndRespectsChangesImmediately() {
        var style = fact("user.language", "Reply in Hinglish", 6);
        fact("user.snack", "Samosa", 10);
        assertThat(strategy.retrieve("Explain REST")).extracting(MemoryFact::getKey)
                .containsExactly("user.language");
        style.archive();
        memories.flush();
        assertThat(strategy.retrieve("Explain REST")).isEmpty();
        style.restore();
        style.edit("Reply in English", MemoryType.PREFERENCE, 6);
        memories.flush();
        assertThat(strategy.retrieve("Explain REST")).extracting(MemoryFact::getContent)
                .containsExactly("Reply in English");
    }

    @Test
    void supportsHindiAndExcludesCredentials() {
        fact("user.language", "My password is secret", 9);
        fact("user.theme", "पसंदीदा रंग नीला", 6);
        assertThat(strategy.retrieve("मेरा पसंदीदा रंग क्या है")).extracting(MemoryFact::getKey)
                .containsExactly("user.theme");
    }

    @Test
    void capsDatabaseCandidates() {
        for (int i = 0; i < 68; i++) fact("school.topic" + i, "Databases", 6);
        assertThat(strategy.retrieve("databases")).hasSize(64);
    }

    @Test
    void enforcesUtf8BudgetAndSkipsOversizedFactsWithoutTruncation() {
        var input = new ChatRequest(UUID.randomUUID(), "local", "teach me", List.of());
        input.setMemoryEnabled(true);
        var large = new MemoryFact("project.notes", "ह".repeat(70));
        var small = new MemoryFact("project.name", "AURA AI");
        var excess = new MemoryFact("project.language", "Java");
        var prompts = new PromptBuilderService(Optional.of(q -> List.of(large, small, excess)), 1, 200);
        var context = prompts.context(input).block();
        assertThat(context.getFacts()).containsExactly(small);
        assertThat(context.getPayload().getBytes(StandardCharsets.UTF_8)).hasSizeLessThanOrEqualTo(200);
        assertThat(context.getPayload()).contains("AURA AI").doesNotContain("project.notes", "Java");
    }
}
