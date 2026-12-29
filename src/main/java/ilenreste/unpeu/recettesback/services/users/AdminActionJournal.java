package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.AdminActionEntity;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.models.users.AdminActionOutcome;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.repositories.users.AdminActionsRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Does what an administrator asked and writes the line that says so, in one place, so that no caller can do one
 * without the other. Called by the services rather than the controllers: REST and the MCP tools share them.
 * <ul>
 *   <li>A <strong>success</strong> is written in the transaction of the action itself: both are committed or neither
 *       is, so the journal never announces something that was rolled back, nor misses something that was not.</li>
 *   <li>A <strong>failure</strong> is written in a transaction of its own, because the action's is being rolled back,
 *       and the exception goes on to its usual answer.</li>
 * </ul>
 * See docs/admin-actions.md.
 */
@Log4j2
@Service
public class AdminActionJournal {

    private final AdminActionsRepository repository;
    private final CurrentUserService currentUserService;
    private final Clock clock;
    private final TransactionTemplate withTheAction;
    private final TransactionTemplate onItsOwn;

    public AdminActionJournal(AdminActionsRepository repository, CurrentUserService currentUserService, Clock clock,
                              PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.currentUserService = currentUserService;
        this.clock = clock;
        this.withTheAction = new TransactionTemplate(transactionManager);
        this.onItsOwn = new TransactionTemplate(transactionManager);
        this.onItsOwn.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Does something to what already exists. */
    public <T> T run(AdminAction action, Supplier<T> work) {
        return run(action, work, result -> action);
    }

    /** The same, for work that returns nothing. */
    public void run(AdminAction action, Runnable work) {
        run(action, () -> {
            work.run();
            return null;
        });
    }

    /** Creates a row of the shared vocabulary, whose id is only known once it exists. */
    public <T> T runCreation(AdminActionType type, String name, Supplier<T> work, Function<T, String> idOf) {
        AdminAction action = AdminAction.onNamed(type, null, name);
        return run(action, work, created -> action.withTargetId(idOf.apply(created)));
    }

    private <T> T run(AdminAction action, Supplier<T> work, Function<T, AdminAction> completed) {
        String actorId = currentUserService.currentUserId().orElseThrow(() -> new ForbiddenOperationException(
                "You must be signed in to administer the site."));
        try {
            return withTheAction.execute(status -> {
                T result = work.get();
                write(completed.apply(result), AdminActionOutcome.SUCCESS, actorId);
                return result;
            });
        } catch (RuntimeException failure) {
            if (isWaitingForACode(failure)) {
                throw failure;
            }
            writeFailure(action, actorId, failure);
            throw failure;
        }
    }

    /** A code refused outside any action: at the login, or when opening the administration again. */
    public void recordRefusal(AdminActionType type, String administratorId) {
        onItsOwn.executeWithoutResult(status ->
                write(AdminAction.on(type, administratorId), AdminActionOutcome.FAILURE, administratorId));
    }

    /** Nothing was attempted yet: the client is told to ask for a code, or to have the second factor set up. */
    private static boolean isWaitingForACode(RuntimeException failure) {
        return failure instanceof TwoFactorException refusal
                && (refusal.getProblem() == TwoFactorProblem.CODE_REQUIRED
                || refusal.getProblem() == TwoFactorProblem.SETUP_REQUIRED);
    }

    /** Never hides the failure it records: if the line cannot be written, the caller still gets the first exception. */
    private void writeFailure(AdminAction action, String actorId, RuntimeException failure) {
        try {
            onItsOwn.executeWithoutResult(status -> write(action, AdminActionOutcome.FAILURE, actorId));
        } catch (RuntimeException journalFailure) {
            log.error("The failed action {} of administrator {} could not be journaled", action.type(), actorId,
                    journalFailure);
            failure.addSuppressed(journalFailure);
        }
    }

    private void write(AdminAction action, AdminActionOutcome outcome, String actorId) {
        repository.saveAndFlush(AdminActionEntity.onSite(clock.instant(), action.type(), outcome, actorId,
                action.targetId(), action.targetLabel()));
        log.info("Administrator {}: {} on {}, {}", actorId, action.type(), action.targetId(), outcome);
    }
}
