package ilenreste.unpeu.recettesback.models.recipes.responses;

import ilenreste.unpeu.recettesback.exceptions.InvalidInputException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ComparedPeriodTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    @Test
    void thePeriodBefore_isAsLong_andEndsTheDayBefore() {
        assertThat(ComparedPeriod.of(LocalDate.of(2026, 12, 1), TODAY, TODAY)).isEqualTo(new ComparedPeriod(
                LocalDate.of(2026, 12, 1), TODAY, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 30)));
    }

    @Test
    void withoutDates_itIsTheLast30Days() {
        ComparedPeriod period = ComparedPeriod.of(null, null, TODAY);

        assertThat(period.from()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(period.to()).isEqualTo(TODAY);
        assertThat(DailyComparison.of(period, Map.of()).daily()).hasSize(30);
    }

    @Test
    void whatIsNotAPeriod_isRefused() {
        refused(TODAY, TODAY.minusDays(1));
        refused(TODAY.minusDays(731), TODAY);
        refused(null, TODAY.plusDays(2));
        refused(null, LocalDate.MIN);
        refused(LocalDate.MIN, null);
        assertThat(ComparedPeriod.of(TODAY.minusDays(730), TODAY, TODAY)).isNotNull();
        assertThat(ComparedPeriod.of(null, TODAY.plusDays(1), TODAY)).as("already tomorrow further east").isNotNull();
    }

    @Test
    void theNumbersOfEachDay_areInOrder_with0ForADayWithNothing() {
        ComparedPeriod period = ComparedPeriod.of(TODAY.minusDays(2), TODAY, TODAY);

        assertThat(DailyComparison.of(period, Map.of(TODAY, 4L, TODAY.minusDays(2), 1L, TODAY.minusDays(3), 7L)))
                .isEqualTo(new DailyComparison(5L, 7L, List.of(1L, 0L, 4L), List.of(0L, 0L, 7L)));
    }

    private static void refused(LocalDate from, LocalDate to) {
        assertThatThrownBy(() -> ComparedPeriod.of(from, to, TODAY)).isInstanceOf(InvalidInputException.class);
    }
}
