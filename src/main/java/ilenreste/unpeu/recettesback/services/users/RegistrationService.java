package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.MemberConflict;
import ilenreste.unpeu.recettesback.exceptions.MemberConflictException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.models.users.responses.RegistrationResponse;
import ilenreste.unpeu.recettesback.properties.RetentionProperties;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * The accounts waiting for an administrator's approval: listing them, letting one in, turning one away, and deleting
 * those left waiting too long. Who may call the first three is the URL rule on {@code /admin/**}; see
 * docs/account-approval.md. The last one is {@code RetentionPurge}'s; see docs/data-retention.md.
 */
@Log4j2
@Service
public class RegistrationService {

    private final UsersRepository usersRepository;
    private final AccountDeletionService accountDeletionService;
    private final AdminActionJournal journal;
    private final AdminChanges adminChanges;
    private final RetentionProperties retention;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public RegistrationService(UsersRepository usersRepository,
                               AccountDeletionService accountDeletionService,
                               AdminActionJournal journal, AdminChanges adminChanges,
                               RetentionProperties retention, ApplicationEventPublisher events, Clock clock) {
        this.usersRepository = usersRepository;
        this.accountDeletionService = accountDeletionService;
        this.journal = journal;
        this.adminChanges = adminChanges;
        this.retention = retention;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RegistrationResponse> listPending() {
        return usersRepository.findAllByApprovedAtIsNullOrderByCreatedAtAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Lets the account log in, and tells its holder by e-mail.
     *
     * @throws ResourceNotFoundException (404) no such account
     * @throws MemberConflictException   (409) it is approved already
     */
    @Transactional
    public void approve(String userId) {
        journal.run(AdminAction.on(AdminActionType.REGISTRATION_APPROVED, userId),
                () -> {
                    UserEntity user = requirePending(userId);
                    user.setApprovedAt(clock.instant());
                    events.publishEvent(new AccountApprovedEvent(userId, user.getEmail()));
                });
        log.info("Approved account {}", userId);
    }

    /**
     * Deletes the waiting account, by the same path as any other deletion ({@link AccountDeletionService#delete}),
     * which takes the reset tokens it may have asked for with it.
     *
     * @throws ResourceNotFoundException (404) no such account
     * @throws MemberConflictException   (409) it is approved: {@link MemberService#delete} is for that
     */
    @Transactional
    public void reject(String userId) {
        journal.run(AdminAction.on(AdminActionType.REGISTRATION_REJECTED, userId),
                () -> {
                    accountDeletionService.delete(requirePending(userId));
                });
        log.info("Rejected account {}", userId);
    }

    /**
     * Deletes every account still waiting for approval that was created before {@code threshold}: nobody let it in,
     * and what it holds (a username, an e-mail, a password hash) serves nothing. Each goes by
     * {@link AccountDeletionService#delete}, all in one transaction.
     *
     * @return how many accounts were deleted
     */
    @Transactional
    public int purgeWaitingCreatedBefore(Instant threshold) {
        adminChanges.lock(); // An administrator may be approving one of them.
        List<UserEntity> expired = usersRepository.findAllByApprovedAtIsNullAndCreatedAtBefore(threshold);
        expired.forEach(accountDeletionService::delete);
        log.info("Purged {} accounts left waiting for approval since before {}", expired.size(), threshold);
        return expired.size();
    }

    private UserEntity requirePending(String userId) {
        adminChanges.begin(adminChanges.callerId());
        UserEntity user = usersRepository.findById(userId).orElseThrow(() -> {
            log.info("No account {} waits for approval", userId);
            return new ResourceNotFoundException("No account waiting for approval with this id.");
        });
        if (user.getApprovedAt() != null) {
            throw new MemberConflictException(MemberConflict.ALREADY_APPROVED);
        }
        return user;
    }

    private RegistrationResponse toResponse(UserEntity user) {
        return new RegistrationResponse(user.getId(), user.getUsername(), user.getEmail(), user.getFirstname(),
                user.getLastname(), user.getCreatedAt(), user.getCreatedAt().plus(retention.pendingAccount()));
    }
}
