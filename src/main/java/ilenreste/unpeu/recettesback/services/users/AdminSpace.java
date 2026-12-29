package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.AdminSessionEntity;
import ilenreste.unpeu.recettesback.exceptions.AdminSpaceClosedException;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.repositories.users.AdminSessionsRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * The administration space: open once a code was given, closed after 15 minutes without an admin request, while the
 * login itself goes on. One per login, so that a phone left open does not keep a computer's open. It cannot outlive
 * the token it belongs to. See docs/two-factor.md.
 */
@Log4j2
@Service
public class AdminSpace {

    static final Duration IDLE_LIMIT = Duration.ofMinutes(15);

    private final AdminSessionsRepository repository;
    private final TwoFactorPolicy policy;
    private final TwoFactorVerifier verifier;
    private final AdminActionJournal journal;
    private final Clock clock;

    public AdminSpace(AdminSessionsRepository repository, TwoFactorPolicy policy, TwoFactorVerifier verifier,
                      AdminActionJournal journal, Clock clock) {
        this.repository = repository;
        this.policy = policy;
        this.verifier = verifier;
        this.journal = journal;
        this.clock = clock;
    }

    /** After a login that a code completed. */
    @Transactional
    public void open(String tokenId, String userId) {
        repository.save(new AdminSessionEntity(tokenId, userId, clock.instant()));
        log.info("Administration opened for user {}", userId);
    }

    /**
     * Opens it again for the token of the request, with a new code.
     *
     * @throws TwoFactorException (403) wrong code, or no second factor yet; (409) none, and none is needed
     */
    public void reopen(Jwt token, String code) {
        String userId = token.getClaimAsString(TokenIssuer.USER_ID_CLAIM);
        if (token.getId() == null) {
            // Issued before tokens had an id: gone within an hour of that deployment.
            throw new ForbiddenOperationException("Log in again to open the administration.");
        }
        policy.guardsAdministrator(userId);
        try {
            verifier.requireApplicationCode(userId, code);
        } catch (TwoFactorException refusal) {
            if (refusal.getProblem() == TwoFactorProblem.CODE_INVALID) {
                journal.recordRefusal(AdminActionType.ADMIN_SPACE_CODE_REFUSED, userId);
            }
            throw refusal;
        }
        open(token.getId(), userId);
    }

    /**
     * Called for every request to an admin route, which counts as activity.
     *
     * @throws AdminSpaceClosedException (403) it is closed, or a second factor must be set up first
     */
    @Transactional
    public void requireOpen(Jwt token) {
        String userId = token.getClaimAsString(TokenIssuer.USER_ID_CLAIM);
        try {
            if (!policy.guardsAdministrator(userId)) {
                return;
            }
        } catch (TwoFactorException setupRequired) {
            throw new AdminSpaceClosedException(setupRequired.getProblem());
        }
        Instant now = clock.instant();
        if (token.getId() == null || repository.prolong(token.getId(), userId, now.minus(IDLE_LIMIT), now) == 0) {
            log.info("Administration closed for user {}: a code is needed", userId);
            throw new AdminSpaceClosedException(TwoFactorProblem.ADMIN_SESSION_CLOSED);
        }
    }

    /** @return how many closed sessions were deleted; they had already stopped opening anything */
    @Transactional
    public int purgeClosed() {
        int deleted = repository.deleteIdleSince(clock.instant().minus(IDLE_LIMIT));
        log.info("Purged {} closed administration sessions", deleted);
        return deleted;
    }
}
