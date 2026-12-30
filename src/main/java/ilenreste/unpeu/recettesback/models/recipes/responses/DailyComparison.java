package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Something counted by day, over a period and the one before it.
 *
 * @param count         the total of the period
 * @param previousCount the total of the one before
 * @param daily         one number for each day of the period, in order. 0 for a day with nothing
 * @param previousDaily the same for the one before
 */
public record DailyComparison(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long count,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long previousCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        List<Long> daily,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        List<Long> previousDaily
) {

    /** @param byDay the numbers by day. A day that is absent is 0 */
    public static DailyComparison of(ComparedPeriod period, Map<LocalDate, Long> byDay) {
        List<Long> daily = daily(period.from(), period.to(), byDay);
        List<Long> previousDaily = daily(period.previousFrom(), period.previousTo(), byDay);
        return new DailyComparison(sum(daily), sum(previousDaily), daily, previousDaily);
    }

    private static List<Long> daily(LocalDate from, LocalDate to, Map<LocalDate, Long> byDay) {
        return from.datesUntil(to.plusDays(1)).map(day -> byDay.getOrDefault(day, 0L)).toList();
    }

    private static long sum(List<Long> numbers) {
        return numbers.stream().mapToLong(Long::longValue).sum();
    }
}
