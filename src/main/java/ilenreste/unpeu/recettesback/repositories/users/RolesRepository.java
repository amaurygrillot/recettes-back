package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface RolesRepository extends JpaRepository<RoleEntity, UUID> {

    RoleEntity findByNameEqualsIgnoreCase(String name);

    /**
     * Whoever gives or removes this role waits here until the caller's transaction ends. In SQL, because all that is
     * wanted is the lock on the row, not the entity.
     */
    @Query(value = "SELECT id FROM roles WHERE name = :name FOR UPDATE", nativeQuery = true)
    List<String> lock(@Param("name") String name);

}
