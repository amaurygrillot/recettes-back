package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;

import java.util.Set;

/** The names of the {@code roles} table, and what holding one means for an account. See docs/admin-role.md. */
public final class AccountRoles {

    public static final String USER = "USER";
    public static final String ADMIN = "ADMIN";
    /** The operations console. Given in SQL on the server only: no route reads it from a request or writes it. */
    public static final String EXPLOITATION = "EXPLOITATION";

    /** What a token claims only for as long as the account still holds it ({@link EffectiveRoles}). */
    static final Set<String> REVOCABLE = Set.of(ADMIN, EXPLOITATION);

    private AccountRoles() {
    }

    static boolean isAdmin(UserEntity user) {
        return holds(user, ADMIN);
    }

    /**
     * No administrator can touch this account's rights or access: it is the one of whoever runs the server, who could
     * otherwise be locked out by the first administrator whose session is stolen.
     */
    static boolean isProtected(UserEntity user) {
        return holds(user, EXPLOITATION);
    }

    private static boolean holds(UserEntity user, String roleName) {
        return user.getRoles().stream().anyMatch(role -> roleName.equalsIgnoreCase(role.getName()));
    }
}
