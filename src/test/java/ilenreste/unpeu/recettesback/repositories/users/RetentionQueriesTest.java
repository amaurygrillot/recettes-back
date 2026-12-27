package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.configuration.JpaAuditingConfig;
import ilenreste.unpeu.recettesback.entities.users.PasswordResetTokenEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two queries of the data retention purge, against the real PostgreSQL (and V4's {@code users.created_at}). The
 * development database may hold other rows, so each test asserts on its own rows only; everything rolls back.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaAuditingConfig.class, CurrentUserService.class})
class RetentionQueriesTest {

    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private PasswordResetTokenRepository tokenRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void findsTheAccountsWaitingSinceBeforeTheThreshold_notTheApprovedOnes() {
        UserEntity waiting = user(null);
        UserEntity approved = user(Instant.now());
        Instant created = waiting.getCreatedAt();

        assertThat(created).isNotNull();
        assertThat(usersRepository.findAllByApprovedAtIsNullAndCreatedAtBefore(created.plus(Duration.ofHours(1))))
                .extracting(UserEntity::getId)
                .contains(waiting.getId())
                .doesNotContain(approved.getId());
        assertThat(usersRepository.findAllByApprovedAtIsNullAndCreatedAtBefore(created))
                .extracting(UserEntity::getId)
                .doesNotContain(waiting.getId());
    }

    @Test
    void deletesTheExpiredTokensOnly() {
        UserEntity user = user(Instant.now());
        Instant now = Instant.now();
        PasswordResetTokenEntity expired = token(user, now.minus(Duration.ofMinutes(1)));
        PasswordResetTokenEntity valid = token(user, now.plus(Duration.ofMinutes(15)));

        int deleted = tokenRepository.deleteExpiredBefore(now);
        entityManager.clear();

        assertThat(deleted).isPositive();
        assertThat(tokenRepository.findById(expired.getId())).isEmpty();
        assertThat(tokenRepository.findById(valid.getId())).isPresent();
    }

    private UserEntity user(Instant approvedAt) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UserEntity user = new UserEntity();
        user.setUsername("retention-" + suffix);
        user.setEmail("retention-" + suffix + "@example.com");
        user.setPassword("hash");
        user.setEnabled(true);
        user.setApprovedAt(approvedAt);
        return usersRepository.saveAndFlush(user);
    }

    private PasswordResetTokenEntity token(UserEntity user, Instant expiresAt) {
        PasswordResetTokenEntity token = new PasswordResetTokenEntity();
        token.setTokenHash(UUID.randomUUID().toString());
        token.setUser(user);
        token.setCreatedAt(expiresAt.minus(Duration.ofMinutes(15)));
        token.setExpiresAt(expiresAt);
        return tokenRepository.saveAndFlush(token);
    }
}
