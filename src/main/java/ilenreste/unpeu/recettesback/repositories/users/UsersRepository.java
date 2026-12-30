package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.repositories.NamedId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;

public interface UsersRepository extends JpaRepository<UserEntity, String> {

    String MEMBERS = """
            FROM UserEntity u
            WHERE u.approvedAt IS NOT NULL
              AND (:adminsOnly = FALSE OR EXISTS (
                    SELECT 1 FROM UserRolesEntity a WHERE a.user.id = u.id AND a.role.name = 'ADMIN'))
              AND (CAST(:name AS string) IS NULL
                   OR LOCATE(LOWER(CAST(:name AS string)), LOWER(u.username)) > 0
                   OR LOCATE(LOWER(CAST(:name AS string)), LOWER(COALESCE(u.firstname, ''))) > 0
                   OR LOCATE(LOWER(CAST(:name AS string)), LOWER(COALESCE(u.lastname, ''))) > 0)
            """;

    /**
     * The version of an account's tokens, or empty for an account that no longer exists: what every authenticated
     * request looks up (AccountTokenValidator), so one column by primary key rather than the whole row.
     */
    @Query("select u.tokenVersion from UserEntity u where u.id = :id")
    Optional<Integer> findTokenVersionById(@Param("id") String id);

    Optional<UserEntity> findByUsername(String username);

    Optional<UserEntity> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    /** The accounts waiting for an administrator's approval, the one waiting the longest first. */
    List<UserEntity> findAllByApprovedAtIsNullOrderByCreatedAtAsc();

    /** The accounts that have waited for approval since before {@code threshold}, for the retention purge. */
    List<UserEntity> findAllByApprovedAtIsNullAndCreatedAtBefore(Instant threshold);

    boolean existsByApprovedAtIsNull();

    /** How many accounts that can log in hold a role, for refusing to delete the last administrator. */
    @Query("""
            SELECT COUNT(ur) FROM UserRolesEntity ur
            WHERE ur.role.name = :roleName AND ur.user.enabled = TRUE AND ur.user.approvedAt IS NOT NULL
            """)
    long countActiveHolders(@Param("roleName") String roleName);

    /** The addresses of the accounts {@link #countActiveHolders} counts. */
    @Query("""
            SELECT ur.user.email FROM UserRolesEntity ur
            WHERE ur.role.name = :roleName AND ur.user.enabled = TRUE AND ur.user.approvedAt IS NOT NULL
            """)
    List<String> findActiveHoldersEmails(@Param("roleName") String roleName);

    /** At most one write a day and per account. */
    @Modifying
    @Transactional
    @Query("""
            UPDATE UserEntity u SET u.lastLoginOn = :day
            WHERE u.id = :id AND (u.lastLoginOn IS NULL OR u.lastLoginOn < :day)
            """)
    void recordLogin(@Param("id") String id, @Param("day") LocalDate day);

    /**
     * The approved accounts, for the administrators' list. The names of the columns are what {@code MemberSortField}
     * sorts by.
     *
     * @param name       part of the username, the first name or the last name, or null. {@code LOCATE} rather than
     *                   {@code LIKE}: an underscore is common in a username, and is a wildcard there
     * @param adminsOnly only the administrators
     */
    @Query(value = """
            SELECT u.id AS id, u.username AS username, u.enabled AS enabled, u.createdAt AS createdAt,
                   u.lastLoginOn AS lastLoginOn,
                   (SELECT COUNT(r.id) FROM RecipeEntity r WHERE r.author.id = u.id) AS recipeCount,
                   (SELECT COUNT(l.id) FROM RecipeListEntity l WHERE l.owner.id = u.id) AS listCount,
                   (SELECT COUNT(ur.id) FROM UserRolesEntity ur
                    WHERE ur.user.id = u.id AND ur.role.name = 'ADMIN') AS adminGrants
            """ + MEMBERS, countQuery = "SELECT COUNT(u.id) " + MEMBERS)
    Page<MemberRow> searchMembers(@Param("name") String name, @Param("adminsOnly") boolean adminsOnly,
                                  Pageable pageable);

    /** The usernames of these accounts, for the journal of administrators' actions. A deleted one is simply absent. */
    @Query("SELECT u.id AS id, u.username AS name FROM UserEntity u WHERE u.id IN :ids")
    List<NamedId> findUsernames(@Param("ids") Collection<String> ids);

    long countByApprovedAtIsNull();

    /** The members, among those there are today, who registered before {@code instant}. */
    long countByApprovedAtIsNotNullAndCreatedAtBefore(Instant instant);
}
