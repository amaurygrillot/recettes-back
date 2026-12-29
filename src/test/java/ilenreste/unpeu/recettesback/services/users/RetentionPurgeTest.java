package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.properties.RetentionProperties;
import ilenreste.unpeu.recettesback.support.MovableClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RetentionPurgeTest {

    private final RegistrationService registrationService = mock(RegistrationService.class);
    private final PasswordResetTokenService tokenService = mock(PasswordResetTokenService.class);
    private final AdminActionService adminActionService = mock(AdminActionService.class);
    private final AdminSpace adminSpace = mock(AdminSpace.class);
    private final MovableClock clock = new MovableClock();
    private final RetentionPurge purge = new RetentionPurge(registrationService, tokenService,
            adminActionService, adminSpace,
            new RetentionProperties(Duration.ofDays(30), Duration.ofDays(365), Duration.ofHours(1)),
            clock);

    @Test
    void purgesTheAccountsWaitingLongerThanTheRetention() {
        clock.advanceBy(Duration.ofDays(3));

        purge.purgeWaitingAccounts();

        verify(registrationService).purgeWaitingCreatedBefore(clock.instant().minus(Duration.ofDays(30)));
    }

    @Test
    void purgesTheTokensExpiredByNow() {
        clock.advanceBy(Duration.ofMinutes(20));

        purge.purgeExpiredResetTokens();

        verify(tokenService).purgeExpiredBefore(clock.instant());
    }

    @Test
    void purgesTheClosedAdministrations() {
        purge.purgeClosedAdminSessions();

        verify(adminSpace).purgeClosed();
    }

    @Test
    void purgesTheAdministratorsActionsOlderThanAYear() {
        clock.advanceBy(Duration.ofDays(400));

        purge.purgeOldAdminActions();

        verify(adminActionService).purgeOlderThan(clock.instant().minus(Duration.ofDays(365)));
    }
}
