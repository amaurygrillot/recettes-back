package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.OptionalLong;

/**
 * Checks a code against an account's active second factor, once: a code that was accepted is refused from then on.
 * <p>
 * In a transaction of its own, so that a code stays used even when the action it was given for then fails. The row is
 * locked for its length, which also makes the count of failures exact: a hundred codes sent at once are checked one
 * after the other, and the limit stops them at the fifth.
 */
@Log4j2
@Service
public class TwoFactorVerifier {

    private final TwoFactorRepository repository;
    private final TwoFactorSecrets secrets;
    private final RecoveryCodes recoveryCodes;
    private final AuthenticationRateLimiter rateLimiter;
    private final Clock clock;

    public TwoFactorVerifier(TwoFactorRepository repository, TwoFactorSecrets secrets, RecoveryCodes recoveryCodes,
                             AuthenticationRateLimiter rateLimiter, Clock clock) {
        this.repository = repository;
        this.secrets = secrets;
        this.recoveryCodes = recoveryCodes;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * Only a code of the application: what a dangerous action asks for.
     *
     * @throws TwoFactorException                                                 (403) a wrong or already used code;
     *                                                                            (409) no second factor is active
     * @throws ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException (429) too many wrong codes
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void requireApplicationCode(String userId, String code) {
        verify(userId, code, false);
    }

    /** A code of the application or a recovery code: to log in, and to manage one's own second factor. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void requireAnyCode(String userId, String code) {
        verify(userId, code, true);
    }

    private void verify(String userId, String code, boolean recoveryCodeAccepted) {
        TwoFactorEntity twoFactor = repository.findLocked(userId)
                .orElseThrow(() -> new TwoFactorException(TwoFactorProblem.NOT_ACTIVE));
        rateLimiter.requireCodePermit(userId);
        if (acceptApplicationCode(twoFactor, code)) {
            log.info("Code accepted for user {}", userId);
        } else if (recoveryCodeAccepted && recoveryCodes.use(userId, code)) {
            log.warn("Recovery code used by user {}, {} left", userId, recoveryCodes.countOf(userId));
        } else {
            rateLimiter.recordCodeFailure(userId);
            log.warn("Code refused for user {}", userId);
            throw new TwoFactorException(TwoFactorProblem.CODE_INVALID);
        }
        rateLimiter.recordCodeSuccess(userId);
    }

    private boolean acceptApplicationCode(TwoFactorEntity twoFactor, String code) {
        byte[] secret = secrets.decrypt(twoFactor.getUserId(), twoFactor.getEncryptedSecret());
        OptionalLong step = TotpCodes.matchingStep(secret, code.replaceAll("\\s", ""), clock.instant());
        if (step.isEmpty() || step.getAsLong() <= twoFactor.getLastUsedStep()) {
            return false;
        }
        twoFactor.setLastUsedStep(step.getAsLong());
        return true;
    }
}
