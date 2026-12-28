package ilenreste.unpeu.recettesback.entities.users;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(name = "users")
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    private String password;

    private boolean enabled;

    /**
     * The version of this account's tokens: each token carries the value it was issued with, and is refused once this
     * one is higher. Raised by {@link #revokeTokens()}. See docs/token-revocation.md.
     */
    @Column(nullable = false)
    private int tokenVersion;

    /**
     * When an administrator let the account in; {@code null} while it waits. An account that waits cannot log in.
     * Distinct from {@link #enabled}: that one is a moderation switch, and a disabled account is not told apart from
     * a wrong password, whereas a waiting one is told so (to whoever knows its password). See
     * docs/account-approval.md.
     */
    private Instant approvedAt;

    /**
     * When the account was created, stamped by JPA auditing from the application's {@code Clock}. What the purge of
     * accounts left waiting for approval counts from; see docs/data-retention.md.
     */
    @CreatedDate
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, unique = true)
    private String email;

    @Column
    private String firstname;

    @Column
    private String lastname;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<RoleEntity> roles = new HashSet<>();

    /** Ends every session of this account: the tokens issued until now carry a lower version. */
    public void revokeTokens() {
        tokenVersion++;
    }
}
