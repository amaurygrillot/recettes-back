package ilenreste.unpeu.recettesback.support;

import jakarta.annotation.PreDestroy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deletes the lines the test accounts left in the journal of administrators' actions, when a Spring context closes.
 * <p>
 * Any suite that logs in as an administrator writes some, and the application has, on purpose, no way to delete one.
 * Here rather than in every teardown. Found by the component scan of a {@code @SpringBootTest}, being in the package
 * of the application.
 */
@Component
class JournalLinesCleaner {

    private static final Set<String> TEST_ACCOUNT_IDS = ConcurrentHashMap.newKeySet();

    private final JdbcTemplate jdbcTemplate;

    JournalLinesCleaner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    static void track(String accountId) {
        TEST_ACCOUNT_IDS.add(accountId);
    }

    @PreDestroy
    void deleteTheirLines() {
        jdbcTemplate.update("delete from admin_actions where actor_id = any (?)",
                (Object) TEST_ACCOUNT_IDS.toArray(String[]::new));
    }
}
