package in.ritesh.aura.repository;

import in.ritesh.aura.enums.ResponseLanguage;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Profile({"mysql", "historytest"})
public class LanguagePreferenceRepository {
    private final JdbcTemplate jdbc;

    public LanguagePreferenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true, timeout = 2)
    public ResponseLanguage read() {
        String value = jdbc.queryForObject(
                "SELECT preference_value FROM user_preferences WHERE preference_key = 'response.language'",
                String.class);
        return ResponseLanguage.valueOf(value);
    }

    @Transactional(timeout = 2)
    public boolean save(ResponseLanguage language) {
        return jdbc.update("""
                UPDATE user_preferences SET preference_value = ?, updated_at = ?, revision = revision + 1
                WHERE preference_key = 'response.language'
                """, language.name(), System.currentTimeMillis()) == 1;
    }
}
