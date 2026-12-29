package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TwoFactorRepository extends JpaRepository<TwoFactorEntity, String> {

    /**
     * Locked until the transaction ends: two requests bringing the same code at the same moment are checked one after
     * the other, so the second finds it used.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TwoFactorEntity t WHERE t.userId = :userId")
    Optional<TwoFactorEntity> findLocked(@Param("userId") String userId);

    Optional<TwoFactorEntity> findFirstBy();
}
