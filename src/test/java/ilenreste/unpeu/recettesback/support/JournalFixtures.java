package ilenreste.unpeu.recettesback.support;

import ilenreste.unpeu.recettesback.repositories.users.AdminActionsRepository;
import ilenreste.unpeu.recettesback.services.users.AdminActionJournal;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;

import java.util.Optional;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/** The journal of administrators' actions for the unit tests of the services that write to it. */
public final class JournalFixtures {

    private JournalFixtures() {
    }

    /** A real journal over nothing: it does the work it is given, and its lines go nowhere. */
    public static AdminActionJournal passThrough() {
        CurrentUserService administrator = mock(CurrentUserService.class);
        // Lenient: under MockitoExtension, a test that journals nothing would be refused for this unused answer.
        lenient().when(administrator.currentUserId()).thenReturn(Optional.of("administrator"));
        return new AdminActionJournal(mock(AdminActionsRepository.class), administrator, new MovableClock(),
                new ScriptedTransactionManager());
    }
}
