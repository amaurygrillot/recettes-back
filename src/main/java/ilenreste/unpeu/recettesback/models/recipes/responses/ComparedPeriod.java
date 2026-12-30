package ilenreste.unpeu.recettesback.models.recipes.responses;

import ilenreste.unpeu.recettesback.exceptions.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Some days of the site, first and last included, and as many days just before them to compare with.
 */
public record ComparedPeriod(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate from,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate to,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate previousFrom,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        LocalDate previousTo
) {

    private static final int DEFAULT_DAYS = 30;
    /** Two years: what is kept of the visits. */
    private static final int MAX_DAYS = 731;
    private static final LocalDate OLDEST = LocalDate.of(2000, 1, 1);

    /**
     * @param from null for 30 days in all
     * @param to   null for today. Tomorrow is accepted: it is already tomorrow for a browser further east
     * @throws InvalidInputException (400) not a period
     */
    public static ComparedPeriod of(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate last = to == null ? today : to;
        if (last.isBefore(OLDEST) || last.isAfter(today.plusDays(1))) {
            throw new InvalidInputException("to must be a day of the past, or today");
        }
        LocalDate first = from == null ? last.minusDays(DEFAULT_DAYS - 1L) : from;
        long days = ChronoUnit.DAYS.between(first, last) + 1;
        if (days < 1 || days > MAX_DAYS) {
            throw new InvalidInputException(
                    "from must not be after to, nor more than %d days before it".formatted(MAX_DAYS));
        }
        return new ComparedPeriod(first, last, first.minusDays(days), first.minusDays(1));
    }
}
