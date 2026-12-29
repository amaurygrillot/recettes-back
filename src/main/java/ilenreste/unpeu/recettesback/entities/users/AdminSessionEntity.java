package ilenreste.unpeu.recettesback.entities.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** The administration space, opened by a code for one login. See docs/two-factor.md. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "admin_sessions")
public class AdminSessionEntity {

    /** The {@code jti} of the token it was opened for: another device has its own. */
    @Id
    private String tokenId;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false)
    private Instant lastActivityAt;
}
