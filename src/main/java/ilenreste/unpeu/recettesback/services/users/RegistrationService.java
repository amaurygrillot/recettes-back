package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.mappers.users.UserMapper;
import ilenreste.unpeu.recettesback.models.users.responses.UserResponse;
import ilenreste.unpeu.recettesback.repositories.users.PasswordResetTokenRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/**
 * The accounts waiting for an administrator's approval: listing them, letting one in, turning one away. Who may call
 * this is the URL rule on {@code /admin/**}; see docs/account-approval.md.
 */
@Log4j2
@Service
public class RegistrationService {

    private final UsersRepository usersRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final UserMapper mapper;
    private final Clock clock;

    public RegistrationService(UsersRepository usersRepository,
                               PasswordResetTokenRepository passwordResetTokenRepository,
                               UserMapper mapper, Clock clock) {
        this.usersRepository = usersRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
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
        UserEntity user = requirePending(userId);
        user.setApprovedAt(clock.instant());
        log.info("Approved account {}", userId);
    }

    /**
     * Deletes the waiting account, with the reset tokens it may have asked for: nothing else can point to an account
     * that never logged in.
     *
     * @throws ResourceNotFoundException (404) no account with this id waits for approval
     */
    @Transactional
    public void reject(String userId) {
        UserEntity user = requirePending(userId);
        passwordResetTokenRepository.deleteAllByUser(user);
        usersRepository.delete(user);
        log.info("Rejected account {}", userId);
    }

    private UserEntity requirePending(String userId) {
        return usersRepository.findByIdAndApprovedAtIsNull(userId).orElseThrow(() -> {
            log.info("No account {} waits for approval", userId);
            return new ResourceNotFoundException("No account waiting for approval with this id.");
        });
    }
}
