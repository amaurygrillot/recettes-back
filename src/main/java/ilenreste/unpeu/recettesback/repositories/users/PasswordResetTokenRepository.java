package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.PasswordResetTokenEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetTokenEntity, String> {

    Optional<PasswordResetTokenEntity> findByTokenHash(String tokenHash);

    void deleteAllByUser(UserEntity user);

    /**
     * Deletes, in one statement, the tokens that expired before {@code now}. A bulk delete rather than a derived
     * {@code deleteAllBy...}, which would load every row to delete it one by one.
     *
     * @return how many were deleted
     */
    @Modifying
    @Query("delete from PasswordResetTokenEntity t where t.expiresAt < :now")
    int deleteExpiredBefore(@Param("now") Instant now);
}
