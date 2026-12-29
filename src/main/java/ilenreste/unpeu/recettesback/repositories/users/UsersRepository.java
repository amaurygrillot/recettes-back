package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.repositories.NamedId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface UsersRepository extends JpaRepository<UserEntity, String> {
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

    /** The accounts waiting for an administrator's approval. */
    List<UserEntity> findAllByApprovedAtIsNullOrderByUsernameAsc();

    /** The accounts that have waited for approval since before {@code threshold}, for the retention purge. */
    List<UserEntity> findAllByApprovedAtIsNullAndCreatedAtBefore(Instant threshold);

    /** The account, only while it waits for approval. */
    Optional<UserEntity> findByIdAndApprovedAtIsNull(String id);

    /** How many accounts hold a role, for refusing to delete the last administrator. */
    long countByRoles_NameIgnoreCase(String roleName);

    /** The usernames of these accounts, for the journal of administrators' actions. A deleted one is simply absent. */
    @Query("SELECT u.id AS id, u.username AS name FROM UserEntity u WHERE u.id IN :ids")
    List<NamedId> findUsernames(@Param("ids") Collection<String> ids);
}
