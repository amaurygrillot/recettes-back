package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.AdminActionEntity;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.models.users.AdminActionOutcome;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.repositories.users.AdminActionsRepository;
import ilenreste.unpeu.recettesback.support.MovableClock;
import ilenreste.unpeu.recettesback.support.ScriptedTransactionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What is written, and in which transaction. The same over the real database: AdminActionsIntegrationTest. */
class AdminActionJournalTest {

    private final AdminActionsRepository repository = mock(AdminActionsRepository.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final MovableClock clock = new MovableClock();
    private final ScriptedTransactionManager transactions = new ScriptedTransactionManager();
    private final AdminActionJournal journal =
            new AdminActionJournal(repository, currentUserService, clock, transactions);

    @BeforeEach
    void anAdministratorCalls() {
        when(currentUserService.currentUserId()).thenReturn(Optional.of("admin"));
    }

    @Test
    void aSuccess_isWrittenWithTheAction_andItsResultReturned() {
        String result = journal.run(AdminAction.on(AdminActionType.RECIPE_UPDATED, "recipe"), () -> "done");

        assertThat(result).isEqualTo("done");
        AdminActionEntity line = writtenLine();
        assertThat(line.getOutcome()).isEqualTo(AdminActionOutcome.SUCCESS);
        assertThat(line.getActorId()).isEqualTo("admin");
        assertThat(line.getTargetId()).isEqualTo("recipe");
        assertThat(line.getTargetLabel()).isNull();
        assertThat(line.getOccurredAt()).isEqualTo(clock.instant());
        assertThat(transactions.commits()).isEqualTo(1);
    }

    @Test
    void aCreation_isWrittenWithTheIdItGot() {
        journal.runCreation(AdminActionType.TAG_CREATED, "Rapide", () -> "new-id", id -> id);

        assertThat(writtenLine().getTargetId()).isEqualTo("new-id");
        assertThat(writtenLine().getTargetLabel()).isEqualTo("Rapide");
    }

    @Test
    void aFailure_isWrittenInATransactionOfItsOwn_andGoesOnToTheCaller() {
        IllegalStateException failure = new IllegalStateException("refused");

        assertThatThrownBy(() -> journal.run(AdminAction.on(AdminActionType.RECIPE_DELETED, "recipe"), () -> {
            throw failure;
        })).isSameAs(failure);

        assertThat(writtenLine().getOutcome()).isEqualTo(AdminActionOutcome.FAILURE);
        assertThat(transactions.rollbacks()).as("the action").isEqualTo(1);
        assertThat(transactions.commits()).as("the line").isEqualTo(1);
    }

    @Test
    void aFailureThatCannotBeWritten_doesNotHideTheFirstOne() {
        IllegalStateException failure = new IllegalStateException("refused");
        IllegalStateException journalDown = new IllegalStateException("no journal");
        when(repository.saveAndFlush(any())).thenThrow(journalDown);

        assertThatThrownBy(() -> journal.run(AdminAction.on(AdminActionType.RECIPE_DELETED, "recipe"), () -> {
            throw failure;
        })).isSameAs(failure).hasSuppressedException(journalDown);
    }

    @Test
    void withNobodySignedIn_nothingIsDone() {
        when(currentUserService.currentUserId()).thenReturn(Optional.empty());
        Runnable work = mock(Runnable.class);

        assertThatThrownBy(() -> journal.run(AdminAction.on(AdminActionType.RECIPE_DELETED, "recipe"), work))
                .isInstanceOf(ForbiddenOperationException.class);

        verifyNoInteractions(work, repository);
    }

    private AdminActionEntity writtenLine() {
        ArgumentCaptor<AdminActionEntity> line = ArgumentCaptor.forClass(AdminActionEntity.class);
        verify(repository).saveAndFlush(line.capture());
        return line.getValue();
    }
}
