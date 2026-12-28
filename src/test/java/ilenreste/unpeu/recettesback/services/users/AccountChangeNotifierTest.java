package ilenreste.unpeu.recettesback.services.users;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AccountChangeNotifierTest {

    private final MailService mailService = mock(MailService.class);
    private final AccountChangeNotifier notifier = new AccountChangeNotifier(mailService);

    @Test
    void mailsTheNoticeToTheAddressTheEventNames() {
        notifier.notifyHolder(new AccountChangedEvent("user-1", "old@example.com", Set.of(AccountChange.EMAIL)));

        verify(mailService).sendAccountChangeNotice("old@example.com", Set.of(AccountChange.EMAIL));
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
