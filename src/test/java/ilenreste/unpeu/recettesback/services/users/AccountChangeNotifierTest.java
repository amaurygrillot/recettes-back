package ilenreste.unpeu.recettesback.services.users;

import org.junit.jupiter.api.Test;

import java.util.Set;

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
}
