package ilenreste.unpeu.recettesback.entities.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The active second factor of an account; no row, no second factor. See docs/two-factor.md. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "two_factor")
public class TwoFactorEntity {

    /** The account's id: one second factor at most. A plain id, as nothing here ever needs the account itself. */
    @Id
    private String userId;

    @Column(nullable = false)
    private String encryptedSecret;

    @Column(nullable = false)
    private Instant activatedAt;

    /** The 30-second step of the last accepted code: that one and the ones before are refused. */
    @Column(nullable = false)
    private long lastUsedStep;
}
