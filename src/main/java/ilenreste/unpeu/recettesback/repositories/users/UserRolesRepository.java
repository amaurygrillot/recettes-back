package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.UserRolesEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface UserRolesRepository extends JpaRepository<UserRolesEntity, UUID> {

    @Query("SELECT ur.role.name FROM UserRolesEntity ur WHERE ur.user.id = :userId")
    Set<String> findRoleNames(@Param("userId") String userId);

    /** Who holds a role, since when and from whom, by username. */
    @Query("""
            SELECT ur FROM UserRolesEntity ur JOIN FETCH ur.user u LEFT JOIN FETCH ur.grantedBy
            WHERE ur.role.name = :roleName ORDER BY u.username
            """)
    List<UserRolesEntity> findGrants(@Param("roleName") String roleName);

    /** Asked of the database each time, unlike {@code UserEntity.getRoles()}, maybe read before a lock. */
    @Query("SELECT COUNT(ur) > 0 FROM UserRolesEntity ur WHERE ur.user.id = :userId AND ur.role.name = :roleName")
    boolean holds(@Param("userId") String userId, @Param("roleName") String roleName);

    /** {@link #holds}, by an account that has not been disabled meanwhile. */
    @Query("""
            SELECT COUNT(ur) > 0 FROM UserRolesEntity ur
            WHERE ur.user.id = :userId AND ur.role.name = :roleName AND ur.user.enabled = TRUE
            """)
    boolean holdsWhileEnabled(@Param("userId") String userId, @Param("roleName") String roleName);

    /** @return 1 if the account held the role, 0 otherwise */
    @Modifying
    @Query("""
            DELETE FROM UserRolesEntity ur WHERE ur.user.id = :userId
            AND ur.role.id IN (SELECT r.id FROM RoleEntity r WHERE r.name = :roleName)
            """)
    int revoke(@Param("userId") String userId, @Param("roleName") String roleName);

}
