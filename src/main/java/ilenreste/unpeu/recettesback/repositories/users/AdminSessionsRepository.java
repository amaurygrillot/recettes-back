package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.AdminSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface AdminSessionsRepository extends JpaRepository<AdminSessionEntity, String> {

    /**
     * Prolongs a session that is still open, in one statement: whether it was open and that it was just used are
     * decided together.
     *
     * @return 1 if it was open, 0 if it never was or has been idle since {@code idleSince}
     */
    @Modifying
    @Query("""
            UPDATE AdminSessionEntity s SET s.lastActivityAt = :now
            WHERE s.tokenId = :tokenId AND s.userId = :userId AND s.lastActivityAt > :idleSince
            """)
    int prolong(@Param("tokenId") String tokenId, @Param("userId") String userId,
                @Param("idleSince") Instant idleSince, @Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM AdminSessionEntity s WHERE s.lastActivityAt <= :idleSince")
    int deleteIdleSince(@Param("idleSince") Instant idleSince);

    @Modifying
    @Query("DELETE FROM AdminSessionEntity s WHERE s.userId = :userId")
    void deleteAllOf(@Param("userId") String userId);
}
