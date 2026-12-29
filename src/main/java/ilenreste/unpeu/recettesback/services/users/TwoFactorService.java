package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.models.users.responses.RecoveryCodesResponse;
import ilenreste.unpeu.recettesback.models.users.responses.TwoFactorStatusResponse;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** A member and their own second factor, once it is set up ({@link TwoFactorSetupService}). */
@Log4j2
@Service
public class TwoFactorService {

    private final UsersRepository usersRepository;
    private final TwoFactorRepository repository;
    private final TwoFactorVerifier verifier;
    private final RecoveryCodes recoveryCodes;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public TwoFactorService(UsersRepository usersRepository, TwoFactorRepository repository,
                            TwoFactorVerifier verifier, RecoveryCodes recoveryCodes,
                            ApplicationEventPublisher events, Clock clock) {
        this.usersRepository = usersRepository;
        this.repository = repository;
        this.verifier = verifier;
        this.recoveryCodes = recoveryCodes;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TwoFactorStatusResponse status(String userId) {
        UserEntity user = requireUser(userId);
        Optional<TwoFactorEntity> active = repository.findById(userId);
        return new TwoFactorStatusResponse(active.isPresent(),
                active.map(TwoFactorEntity::getActivatedAt).orElse(null),
                recoveryCodes.countOf(userId), AccountRoles.isAdmin(user), user.getTwoFactorResetAt());
    }

    /**
     * Ten new recovery codes; the previous ones stop working.
     *
     * @throws TwoFactorException (403) wrong code; (409) no second factor is active
     */
    @Transactional
    public RecoveryCodesResponse renewRecoveryCodes(String userId, String code) {
        verifier.requireAnyCode(userId, code);
        List<String> codes = recoveryCodes.generate();
        recoveryCodes.replaceAll(userId, recoveryCodes.hashesOf(userId, codes));
        log.warn("Recovery codes of user {} renewed", userId);
        return new RecoveryCodesResponse(codes);
    }

    /**
     * @throws TwoFactorException (403) wrong code; (409) no second factor is active, or the account is an
     *                            administrator's
     */
    @Transactional
    public void disable(String userId, String code) {
        UserEntity user = requireUser(userId);
        if (AccountRoles.isAdmin(user)) {
            log.info("Refusing to turn off the second factor of administrator {}", userId);
            throw new TwoFactorException(TwoFactorProblem.MANDATORY);
        }
        verifier.requireAnyCode(userId, code);
        turnOff(user, AccountChange.TWO_FACTOR_DISABLED);
    }

    /**
     * For a member who lost their phone and their recovery codes. {@link MemberService} decides whether it is allowed.
     *
     * @throws TwoFactorException (409) no second factor is active
     */
    @Transactional
    public void resetByAdministrator(UserEntity user) {
        if (!repository.existsById(user.getId())) {
            throw new TwoFactorException(TwoFactorProblem.NOT_ACTIVE);
        }
        user.setTwoFactorResetAt(clock.instant());
        turnOff(user, AccountChange.TWO_FACTOR_RESET);
    }

    private void turnOff(UserEntity user, AccountChange change) {
        repository.deleteById(user.getId());
        recoveryCodes.deleteAll(user.getId());
        events.publishEvent(new AccountChangedEvent(user.getId(), user.getEmail(), Set.of(change)));
        log.warn("Second factor of user {} turned off ({})", user.getId(), change);
    }

    private UserEntity requireUser(String userId) {
        return usersRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("user", userId));
    }
}
