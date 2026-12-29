package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.properties.RetentionProperties;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Deletes, every {@code app.retention.purge-interval}, the account data that has stopped serving (security audit
 * SEC-035): the accounts left waiting for approval longer than {@code app.retention.pending-account}, and the expired
 * password-reset tokens. The numbers and their reasons are in {@code docs/data-retention.md}.
 * <p>
 * Only the timing lives here, as in {@code MediaOrphanPurge}; what is deleted and how is
 * {@link RegistrationService#purgeWaitingCreatedBefore} and {@link PasswordResetTokenService#purgeExpiredBefore}. Two
 * jobs rather than one, so that one failing does not stop the other: the scheduler logs the failure and tries again at
 * the next interval.
 */
@Log4j2
@Component
public class RetentionPurge {

    private final RegistrationService registrationService;
    private final PasswordResetTokenService passwordResetTokenService;
    private final AdminActionService adminActionService;
    private final AdminSpace adminSpace;
    private final RetentionProperties properties;
    private final Clock clock;

    public RetentionPurge(RegistrationService registrationService,
                          PasswordResetTokenService passwordResetTokenService,
                          AdminActionService adminActionService, AdminSpace adminSpace,
                          RetentionProperties properties, Clock clock) {
        this.registrationService = registrationService;
        this.passwordResetTokenService = passwordResetTokenService;
        this.adminActionService = adminActionService;
        this.adminSpace = adminSpace;
        this.properties = properties;
        this.clock = clock;
    }

    /** First run one interval after the start, never at it, for the reasons given on {@code MediaOrphanPurge}. */
    @Scheduled(fixedDelayString = "${app.retention.purge-interval}",
            initialDelayString = "${app.retention.purge-interval}")
    public void purgeWaitingAccounts() {
        log.debug("Waiting accounts purge starting");
        registrationService.purgeWaitingCreatedBefore(clock.instant().minus(properties.pendingAccount()));
    }

    @Scheduled(fixedDelayString = "${app.retention.purge-interval}",
            initialDelayString = "${app.retention.purge-interval}")
    public void purgeExpiredResetTokens() {
        log.debug("Expired reset tokens purge starting");
        passwordResetTokenService.purgeExpiredBefore(clock.instant());
    }

    @Scheduled(fixedDelayString = "${app.retention.purge-interval}",
            initialDelayString = "${app.retention.purge-interval}")
    public void purgeOldAdminActions() {
        log.debug("Administrators' actions purge starting");
        adminActionService.purgeOlderThan(clock.instant().minus(properties.adminActions()));
    }

    @Scheduled(fixedDelayString = "${app.retention.purge-interval}",
            initialDelayString = "${app.retention.purge-interval}")
    public void purgeClosedAdminSessions() {
        log.debug("Administration sessions purge starting");
        adminSpace.purgeClosed();
    }
}
