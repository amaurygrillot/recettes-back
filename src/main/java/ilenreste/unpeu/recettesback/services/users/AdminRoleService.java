package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.entities.users.UserRolesEntity;
import ilenreste.unpeu.recettesback.exceptions.AdminRoleConflict;
import ilenreste.unpeu.recettesback.exceptions.AdminRoleConflictException;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.models.users.responses.AdminResponse;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Who administers the site: an administrator names others and removes their rights, each time with a fresh code. The
 * {@code EXPLOITATION} role is not given here, nor anywhere else in the application. See docs/admin-role.md.
 */
@Log4j2
@Service
public class AdminRoleService {

    private final UsersRepository usersRepository;
    private final RolesRepository rolesRepository;
    private final UserRolesRepository userRolesRepository;
    private final TwoFactorRepository twoFactorRepository;
    private final CurrentUserService currentUserService;
    private final DangerousActionGuard guard;
    private final AdminActionJournal journal;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AdminRoleService(UsersRepository usersRepository, RolesRepository rolesRepository,
                            UserRolesRepository userRolesRepository, TwoFactorRepository twoFactorRepository,
                            CurrentUserService currentUserService, DangerousActionGuard guard,
                            AdminActionJournal journal, ApplicationEventPublisher events, Clock clock) {
        this.usersRepository = usersRepository;
        this.rolesRepository = rolesRepository;
        this.userRolesRepository = userRolesRepository;
        this.twoFactorRepository = twoFactorRepository;
        this.currentUserService = currentUserService;
        this.guard = guard;
        this.journal = journal;
        this.events = events;
        this.clock = clock;
    }

    /** Every administrator, by username. */
    @Transactional(readOnly = true)
    public List<AdminResponse> list() {
        List<UserRolesEntity> grants = userRolesRepository.findGrants(AccountRoles.ADMIN);
        Set<String> withTwoFactor = twoFactorRepository
                .findAllById(grants.stream().map(grant -> grant.getUser().getId()).toList()).stream()
                .map(TwoFactorEntity::getUserId)
                .collect(Collectors.toSet());
        return grants.stream().map(grant -> toResponse(grant, withTwoFactor)).toList();
    }

    /**
     * Gives an account the rights of an administrator, from its next login on.
     *
     * @throws TwoFactorException          (403) the caller's code is missing or wrong, or they have no second factor
     * @throws ResourceNotFoundException   (404) no such account
     * @throws AdminRoleConflictException  (409) it is an administrator already, or is not an active account
     */
    @Transactional
    public void name(String userId, AdminProof proof) {
        String callerId = callerId();
        journal.run(AdminAction.on(AdminActionType.ADMIN_NAMED, userId), () -> {
            UserEntity user = beginChange(callerId, userId, proof);
            if (userRolesRepository.holds(userId, AccountRoles.ADMIN)) {
                throw new AdminRoleConflictException(AdminRoleConflict.ALREADY_ADMIN);
            }
            if (!user.isEnabled() || user.getApprovedAt() == null) {
                throw new AdminRoleConflictException(AdminRoleConflict.ACCOUNT_NOT_ACTIVE);
            }
            userRolesRepository.save(UserRolesEntity.granted(user,
                    rolesRepository.findByNameEqualsIgnoreCase(AccountRoles.ADMIN),
                    usersRepository.getReferenceById(callerId), clock.instant()));
            events.publishEvent(new AdminNamedEvent(userId, user.getEmail()));
        });
    }

    /**
     * Takes the rights of an administrator away, from their very next request on ({@link EffectiveRoles}). The account,
     * what it holds and its second factor stay.
     *
     * @throws TwoFactorException          (403) the caller's code is missing or wrong, or they have no second factor
     * @throws ResourceNotFoundException   (404) no such account, or it is not an administrator's
     * @throws AdminRoleConflictException  (409) it is the caller's own, or a protected account
     */
    @Transactional
    public void remove(String userId, AdminProof proof) {
        String callerId = callerId();
        journal.run(AdminAction.on(AdminActionType.ADMIN_REMOVED, userId), () -> {
            UserEntity user = beginChange(callerId, userId, proof);
            if (callerId.equals(userId)) {
                throw new AdminRoleConflictException(AdminRoleConflict.OWN_RIGHTS);
            }
            if (AccountRoles.isProtected(user)) {
                throw new AdminRoleConflictException(AdminRoleConflict.PROTECTED_ACCOUNT);
            }
            if (userRolesRepository.revoke(userId, AccountRoles.ADMIN) == 0) {
                throw ResourceNotFoundException.of("administrator", userId);
            }
        });
    }

    /**
     * The code, then the lock, then the account. Under the lock the caller is checked again: of two administrators
     * removing each other at the same moment, the second is no longer one when its turn comes, so one always remains.
     */
    private UserEntity beginChange(String callerId, String userId, AdminProof proof) {
        guard.requireAlways(callerId, proof);
        rolesRepository.lock(AccountRoles.ADMIN);
        if (!userRolesRepository.holds(callerId, AccountRoles.ADMIN)) {
            log.warn("Refusing user {}: their rights were removed meanwhile", callerId);
            throw new ForbiddenOperationException("You are no longer an administrator.");
        }
        return usersRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("user", userId));
    }

    private String callerId() {
        return currentUserService.currentUserId().orElseThrow(() -> new ForbiddenOperationException(
                "You must be signed in to administer the site."));
    }

    private static AdminResponse toResponse(UserRolesEntity grant, Set<String> withTwoFactor) {
        UserEntity admin = grant.getUser();
        UserEntity grantedBy = grant.getGrantedBy();
        return new AdminResponse(admin.getId(), admin.getUsername(), withTwoFactor.contains(admin.getId()),
                grant.getGrantedAt(),
                grantedBy == null ? null : grantedBy.getId(),
                grantedBy == null ? null : grantedBy.getUsername(),
                AccountRoles.isProtected(admin));
    }
}
