package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.properties.VisitProperties;
import ilenreste.unpeu.recettesback.repositories.recipes.VisitsRepository;
import ilenreste.unpeu.recettesback.services.users.ClientAddressResolver;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import ilenreste.unpeu.recettesback.support.MovableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;
import java.time.LocalDate;
import java.time.Period;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VisitCounterTest {

    private final VisitsRepository repository = mock(VisitsRepository.class);
    private final CurrentUserService currentUser = mock(CurrentUserService.class);
    private final ClientAddressResolver addresses = mock(ClientAddressResolver.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MovableClock clock = new MovableClock();

    @BeforeEach
    void aBrowser() {
        request.addHeader("User-Agent", "Mozilla/5.0 Firefox/133.0");
        when(addresses.currentAddress()).thenReturn("203.0.113.7");
    }

    @Test
    void theDayIsThatOfTheSite_notOfTheServer() {
        VisitCounter counter = counter(true);
        clock.advanceBy(Duration.ofHours(11).plusMinutes(30));

        counter.countSite();

        verify(repository).addSiteVisit(LocalDate.of(2026, 1, 2));
    }

    @Test
    void switchedOff_itCountsNothing_andDoesNotEvenReadTheAddress() {
        counter(false).countRecipe("a-recipe");

        verifyNoInteractions(repository, addresses);
    }

    @Test
    void aFailure_neverReachesTheReader() {
        doThrow(new DataAccessResourceFailureException("down")).when(repository)
                .addSiteVisit(LocalDate.of(2026, 1, 1));

        assertThatCode(() -> counter(true).countRecipe("a-recipe")).doesNotThrowAnyException();

        verify(repository).addRecipeVisit("a-recipe", LocalDate.of(2026, 1, 1));
    }

    @Test
    void thePurge_deletesWhatIsOlderThan24Months() {
        when(repository.deleteBefore(LocalDate.of(2024, 1, 1))).thenReturn(3);

        new VisitPurge(repository, properties(false), clock).purge();

        verify(repository).deleteBefore(LocalDate.of(2024, 1, 1));
    }

    private VisitCounter counter(boolean enabled) {
        return new VisitCounter(repository, new DailyVisitors(), currentUser, addresses, request, properties(enabled),
                clock);
    }

    private static VisitProperties properties(boolean enabled) {
        return new VisitProperties(enabled, Period.ofMonths(24));
    }
}
