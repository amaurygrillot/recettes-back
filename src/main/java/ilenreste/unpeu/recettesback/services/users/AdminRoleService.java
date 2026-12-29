package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.entities.users.UserRolesEntity;
import ilenreste.unpeu.recettesback.exceptions.MemberConflict;
import ilenreste.unpeu.recettesback.exceptions.MemberConflictException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.models.users.responses.AdminResponse;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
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
@Service
public class AdminRoleService {

    private final UsersRepository usersRepository;
    private final RolesRepository rolesRepository;
    private final UserRolesRepository userRolesRepository;
    private final TwoFactorRepository twoFactorRepository;
    private final AdminChanges adminChanges;
    private final DangerousActionGuard guard;
    private final AdminActionJournal journal;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AdminRoleService(UsersRepository usersRepository, RolesRepository rolesRepository,
                            UserRolesRepository userRolesRepository, TwoFactorRepository twoFactorRepository,
                            AdminChanges adminChanges, DangerousActionGuard guard,
                            AdminActionJournal journal, ApplicationEventPublisher events, Clock clock) {
        this.usersRepository = usersRepository;
        this.rolesRepository = rolesRepository;
        this.userRolesRepository = userRolesRepository;
        this.twoFactorRepository = twoFactorRepository;
        this.adminChanges = adminChanges;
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
     * @throws MemberConflictException  (409) it is an administrator already, or is not an active account
     */
    @Transactional
    public void name(String userId, AdminProof proof) {
        String callerId = adminChanges.callerId();
        journal.run(AdminAction.on(AdminActionType.ADMIN_NAMED, userId), () -> {
            UserEntity user = beginChange(callerId, userId, proof);
            if (userRolesRepository.holds(userId, AccountRoles.ADMIN)) {
                throw new MemberConflictException(MemberConflict.ALREADY_ADMIN);
            }
            if (!user.isEnabled() || user.getApprovedAt() == null) {
                throw new MemberConflictException(MemberConflict.ACCOUNT_NOT_ACTIVE);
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
     * @throws MemberConflictException  (409) it is the caller's own, or a protected account
     */
    @Transactional
    public void remove(String userId, AdminProof proof) {
        String callerId = adminChanges.callerId();
        journal.run(AdminAction.on(AdminActionType.ADMIN_REMOVED, userId), () -> {
            UserEntity user = beginChange(callerId, userId, proof);
            if (callerId.equals(userId)) {
                throw new MemberConflictException(MemberConflict.OWN_RIGHTS);
            }
            if (AccountRoles.isProtected(user)) {
                throw new MemberConflictException(MemberConflict.PROTECTED_ACCOUNT);
            }
            if (userRolesRepository.revoke(userId, AccountRoles.ADMIN) == 0) {
                throw ResourceNotFoundException.of("administrator", userId);
            }
        });
    }

    /** The code, then the wait for the change in progress, then the account. */
    private UserEntity beginChange(String callerId, String userId, AdminProof proof) {
        guard.requireAlways(callerId, proof);
        adminChanges.begin(callerId);
        return usersRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("user", userId));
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
