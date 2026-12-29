package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.properties.TwoFactorProperties;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import org.springframework.stereotype.Component;

/** Whether an account has a second factor, and whether an administrator has to use one. See docs/two-factor.md. */
@Component
public class TwoFactorPolicy {

    private static final String ADMIN_ROLE = "ADMIN";

    private final TwoFactorRepository repository;
    private final TwoFactorProperties properties;

    public TwoFactorPolicy(TwoFactorRepository repository, TwoFactorProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    public boolean isActive(String userId) {
        return repository.existsById(userId);
    }

    public boolean isRequiredForAdmins() {
        return properties.requiredForAdmins();
    }

    static boolean isAdmin(UserEntity user) {
        return user.getRoles().stream().anyMatch(role -> ADMIN_ROLE.equalsIgnoreCase(role.getName()));
    }

    /**
     * Whether what this administrator does as such needs a code: as soon as they have a second factor, and always once
     * it is mandatory.
     *
     * @throws TwoFactorException (403) it is mandatory and they have none yet
     */
    public boolean guardsAdministrator(String userId) {
        if (isActive(userId)) {
            return true;
        }
        if (isRequiredForAdmins()) {
            throw new TwoFactorException(TwoFactorProblem.SETUP_REQUIRED);
        }
        return false;
    }
}
