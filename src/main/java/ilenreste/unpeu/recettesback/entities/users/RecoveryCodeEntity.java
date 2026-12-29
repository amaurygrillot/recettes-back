package ilenreste.unpeu.recettesback.entities.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A recovery code not used yet, as a keyed hash. Using it deletes the row. See docs/two-factor.md. */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "two_factor_recovery_codes")
public class RecoveryCodeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false, length = 64)
    private String codeHash;

    public RecoveryCodeEntity(String userId, String codeHash) {
        this.userId = userId;
        this.codeHash = codeHash;
    }
}
