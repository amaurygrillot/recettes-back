package ilenreste.unpeu.recettesback.entities.users;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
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
     * When an administrator let the account in; {@code null} while it waits. An account that waits cannot log in.
     * Distinct from {@link #enabled}: that one is a moderation switch, and a disabled account is not told apart from
     * a wrong password, whereas a waiting one is told so (to whoever knows its password). See
     * docs/account-approval.md.
     */
    private Instant approvedAt;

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

}

