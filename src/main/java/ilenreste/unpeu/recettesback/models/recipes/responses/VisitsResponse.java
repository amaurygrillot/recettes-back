package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/** The visits of the site: one person, one day. */
public record VisitsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        ComparedPeriod period,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        VisitCounting counting,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        DailyComparison visits
) {
}
