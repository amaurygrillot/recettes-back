package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.mappers.users.UserMapper;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.models.users.responses.UserResponse;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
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
    private final UserMapper mapper;
    private final Clock clock;

    public RegistrationService(UsersRepository usersRepository,
                               AccountDeletionService accountDeletionService,
                               AdminActionJournal journal, UserMapper mapper, Clock clock) {
        this.usersRepository = usersRepository;
        this.accountDeletionService = accountDeletionService;
        this.journal = journal;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listPending() {
        return usersRepository.findAllByApprovedAtIsNullOrderByUsernameAsc().stream()
                .map(mapper::toResponse)
                .toList();
    }

    /** @throws ResourceNotFoundException (404) no account with this id waits for approval */
    @Transactional
    public void approve(String userId) {
        journal.run(AdminAction.on(AdminActionType.REGISTRATION_APPROVED, userId),
                () -> requirePending(userId).setApprovedAt(clock.instant()));
        log.info("Approved account {}", userId);
    }

    /**
     * Deletes the waiting account, by the same path as any other deletion ({@link AccountDeletionService#delete}),
     * which takes the reset tokens it may have asked for with it.
     *
     * @throws ResourceNotFoundException (404) no account with this id waits for approval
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
        List<UserEntity> expired = usersRepository.findAllByApprovedAtIsNullAndCreatedAtBefore(threshold);
        expired.forEach(accountDeletionService::delete);
        log.info("Purged {} accounts left waiting for approval since before {}", expired.size(), threshold);
        return expired.size();
    }

    private UserEntity requirePending(String userId) {
        return usersRepository.findByIdAndApprovedAtIsNull(userId).orElseThrow(() -> {
            log.info("No account {} waits for approval", userId);
            return new ResourceNotFoundException("No account waiting for approval with this id.");
        });
    }
}
