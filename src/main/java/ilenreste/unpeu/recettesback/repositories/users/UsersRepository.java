package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UsersRepository extends JpaRepository<UserEntity, String> {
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
}
