package ilenreste.unpeu.recettesback.repositories.users;

import ilenreste.unpeu.recettesback.entities.users.RecoveryCodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecoveryCodesRepository extends JpaRepository<RecoveryCodeEntity, String> {

    int countByUserId(String userId);

    /** @return 1 if the code was there, and now is used; 0 if it is unknown or already used */
    @Modifying
    @Query("DELETE FROM RecoveryCodeEntity c WHERE c.userId = :userId AND c.codeHash = :codeHash")
    int use(@Param("userId") String userId, @Param("codeHash") String codeHash);

    @Modifying
    @Query("DELETE FROM RecoveryCodeEntity c WHERE c.userId = :userId")
    void deleteAllOf(@Param("userId") String userId);
}
