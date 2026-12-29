package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.InvalidInputException;
import ilenreste.unpeu.recettesback.models.users.requests.AdminActionSearchRequest;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.users.AdminActionsRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** How the criteria become a query. What the query returns is AdminActionsIntegrationTest's. */
class AdminActionServiceTest {

    private static final Pageable FIRST_PAGE = PageRequest.of(0, 20);

    private final AdminActionsRepository repository = mock(AdminActionsRepository.class);
    private final AdminActionService service =
            new AdminActionService(repository, mock(UsersRepository.class), mock(RecipesRepository.class));

    @Test
    void thePeriodIsMadeOfWholeDaysInParis() {
        search(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 12, 31));

        // Two hours ahead of UTC in summer, one in winter, and the last day counts to its end.
        verify(repository).searchSite(Instant.parse("2026-06-30T22:00:00Z"), Instant.parse("2026-12-31T23:00:00Z"),
                null, null, FIRST_PAGE);
    }

    @Test
    void daysPostgreSqlCannotStore_areBroughtBackToOnesItCan() {
        search(LocalDate.MIN, LocalDate.MAX);
        search(null, null);

        verify(repository, times(2)).searchSite(Instant.parse("1969-12-31T23:00:00Z"),
                Instant.parse("9998-12-31T23:00:00Z"), null, null, FIRST_PAGE);
    }

    @Test
    void aPeriodThatEndsBeforeItStarts_isRefused() {
        assertThatThrownBy(() -> search(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1)))
                .isInstanceOf(InvalidInputException.class);

        verifyNoInteractions(repository);
    }

    private void search(LocalDate from, LocalDate to) {
        when(repository.searchSite(any(), any(), any(), any(), any())).thenReturn(Page.empty());
        // A sort a client slipped in must not reach the query, whose order is fixed.
        service.search(new AdminActionSearchRequest(from, to, " ", null),
                PageRequest.of(0, 20, Sort.by("actorId")));
    }
}
