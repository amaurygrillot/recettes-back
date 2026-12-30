package ilenreste.unpeu.recettesback.services.recipes;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DailyVisitorsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    private final DailyVisitors visitors = new DailyVisitors();

    @Test
    void anAddressIsNewOnce_perPageAndPerDay() {
        assertThat(visitors.isFirstVisit(TODAY, "203.0.113.7", "site")).isTrue();
        assertThat(visitors.isFirstVisit(TODAY, "203.0.113.7", "site")).isFalse();
        assertThat(visitors.isFirstVisit(TODAY, "203.0.113.7", "a-recipe")).isTrue();
        assertThat(visitors.isFirstVisit(TODAY, "203.0.113.8", "site")).isTrue();
        assertThat(visitors.isFirstVisit(TODAY.plusDays(1), "203.0.113.7", "site")).isTrue();
    }

    @Test
    void anIpv6Household_isOneVisitor_whateverTheRestOfTheAddress() {
        assertThat(visitors.isFirstVisit(TODAY, "2001:db8:1:2:aaaa::1", "site")).isTrue();
        assertThat(visitors.isFirstVisit(TODAY, "2001:db8:1:2:bbbb::9", "site")).isFalse();
        assertThat(visitors.isFirstVisit(TODAY, "2001:db8:1:3:aaaa::1", "site")).isTrue();
    }

    @Test
    void whatIsNotAnAddress_isStillAVisitor_andNeverLookedUp() {
        assertThat(visitors.isFirstVisit(TODAY, "unknown", "site")).isTrue();
        assertThat(visitors.isFirstVisit(TODAY, "unknown", "site")).isFalse();
    }

    @Test
    void theMemoryIsBounded_andEmptiedTheNextDay() {
        for (int visitor = 0; visitor < DailyVisitors.MAX_ENTRIES; visitor++) {
            assertThat(visitors.isFirstVisit(TODAY, "visitor " + visitor, "site")).isTrue();
        }
        assertThat(visitors.isFirstVisit(TODAY, "one too many", "site")).isFalse();
        assertThat(visitors.isFirstVisit(TODAY.plusDays(1), "one too many", "site")).isTrue();
    }
}
