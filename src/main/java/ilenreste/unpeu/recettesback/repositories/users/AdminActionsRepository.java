package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.AdminActionEntity;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

/**
 * The journal of administrators' actions.
 * <p>
 * A bare {@link Repository} and not a {@code JpaRepository}: that one would hand every caller a {@code delete}, and a
 * journal that can be rewritten proves nothing. A line is added, read, and removed only by age.
 */
public interface AdminActionsRepository extends Repository<AdminActionEntity, String> {

    /**
     * Adds a line, and flushes the action it speaks of with it: a constraint only PostgreSQL can refuse is then refused
     * here, where the action can still be recorded as failed, rather than at the commit.
     */
    AdminActionEntity saveAndFlush(AdminActionEntity line);

    /**
     * The actions of the site, newest first. The scope is written into the query, not a parameter: no caller can ask
     * for the console's lines by mistake.
     */
    @Query("""
            SELECT a FROM AdminActionEntity a
            WHERE a.scope = ilenreste.unpeu.recettesback.entities.users.AdminActionScope.SITE
              AND a.occurredAt >= :start AND a.occurredAt < :end
              AND (:actorId IS NULL OR a.actorId = :actorId)
              AND (:type IS NULL OR a.type = :type)
            ORDER BY a.occurredAt DESC, a.id DESC
            """)
    Page<AdminActionEntity> searchSite(@Param("start") Instant start, @Param("end") Instant end,
                                       @Param("actorId") String actorId, @Param("type") AdminActionType type,
                                       Pageable pageable);

    /** @return how many lines, of the site and of the console, were deleted */
    @Modifying
    @Query("DELETE FROM AdminActionEntity a WHERE a.occurredAt < :threshold")
    int deleteOlderThan(@Param("threshold") Instant threshold);
}
