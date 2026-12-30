package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * A recipe and its figures: one person, one recipe, one day.
 *
 * @param hiddenAt       when an administrator hid it, or null. Its figures stay, nothing is added to them
 * @param visits         over the period
 * @param previousVisits over the one before
 * @param totalVisits    since it was published, as far as the totals are kept (24 months)
 */
public record RecipeVisitsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String title,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        RecipeAuthorResponse author,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Instant createdAt,
        Instant hiddenAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long visits,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long previousVisits,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long totalVisits
) {
}
