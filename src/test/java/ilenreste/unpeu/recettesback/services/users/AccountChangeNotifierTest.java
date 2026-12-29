package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountChangeNotifierTest {

    private final MailService mailService = mock(MailService.class);
    private final UsersRepository usersRepository = mock(UsersRepository.class);
    private final AccountChangeNotifier notifier = new AccountChangeNotifier(mailService, usersRepository);

    @Test
    void mailsTheNoticeToTheAddressTheEventNames() {
        notifier.notifyHolder(new AccountChangedEvent("user-1", "old@example.com", Set.of(AccountChange.EMAIL)));

        verify(mailService).sendAccountChangeNotice("old@example.com", Set.of(AccountChange.EMAIL));
    }

    @Test
    void tellsEveryAdministratorThatAnAccountWaits() {
        when(usersRepository.findActiveHoldersEmails("ADMIN")).thenReturn(List.of("a@example.com", "b@example.com"));

        notifier.tellAdministrators(new RegistrationWaitingEvent("user-1"));

        verify(mailService).sendRegistrationNotice("a@example.com");
        verify(mailService).sendRegistrationNotice("b@example.com");
    }

    @Test
    void anEventWithoutAChange_cannotBeMade() {
        assertThatThrownBy(() -> new AccountChangedEvent("user-1", "jane@example.com", Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * After the commit, never before: a change that rolls back (a 409 on the username, a database failure) must not
     * be announced. Read from the annotation rather than through a Spring Boot test, whose mocked mail server would
     * cost the suite a context of its own, and a connection pool with it.
     */
    @Test
    void sendsOnlyOnceTheChangeIsCommitted() throws NoSuchMethodException {
        TransactionalEventListener listener = AccountChangeNotifier.class
                .getMethod("notifyHolder", AccountChangedEvent.class)
                .getAnnotation(TransactionalEventListener.class);

        assertThat(listener.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(listener.fallbackExecution()).isFalse();
    }
}
