package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;

/**
 * One administrator changes accounts at a time. Under the lock the caller is checked again: of two administrators
 * removing, disabling or deleting each other at the same moment, the second no longer is one when its turn comes, so
 * one always remains. See docs/admin-role.md.
 */
@Log4j2
@Component
public class AdminChanges {

    private final RolesRepository rolesRepository;
    private final UserRolesRepository userRolesRepository;
    private final CurrentUserService currentUserService;

    public AdminChanges(RolesRepository rolesRepository, UserRolesRepository userRolesRepository,
                        CurrentUserService currentUserService) {
        this.rolesRepository = rolesRepository;
        this.userRolesRepository = userRolesRepository;
        this.currentUserService = currentUserService;
    }

    public String callerId() {
        return currentUserService.currentUserId().orElseThrow(() -> new ForbiddenOperationException(
                "You must be signed in to administer the site."));
    }

    /**
     * Waits for the change in progress, until this transaction ends. Load the account to change after this, not before:
     * what was read earlier may have changed while waiting.
     *
     * @throws ForbiddenOperationException (403) the caller stopped being an administrator meanwhile
     */
    public void begin(String callerId) {
        lock();
        if (!userRolesRepository.holdsWhileEnabled(callerId, AccountRoles.ADMIN)) {
            log.warn("Refusing user {}: their rights were removed meanwhile", callerId);
            throw new ForbiddenOperationException("You are no longer an administrator.");
        }
    }

    /** The same wait, for what is not an administrator's doing. */
    public void lock() {
        rolesRepository.lock(AccountRoles.ADMIN);
    }
}
