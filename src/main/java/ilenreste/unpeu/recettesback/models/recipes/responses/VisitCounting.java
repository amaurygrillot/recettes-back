package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/**
 * What the figures of the visits rest on, for a reader to know a 0 from a day nobody counted.
 *
 * @param enabled whether visits are being counted
 * @param since   the first day with a visit, null if there never was one
 */
public record VisitCounting(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean enabled,
        LocalDate since
) {
}
