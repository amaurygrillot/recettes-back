package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The visits of one recipe, whole.
 *
 * @param rank        its place among all the recipes over the period, 1 for the most visited. Equal ones share it
 * @param recipeCount how many recipes there are
 */
public record RecipeVisitsDetailResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        ComparedPeriod period,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        VisitCounting counting,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        RecipeVisitsResponse recipe,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long rank,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long recipeCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        DailyComparison visits
) {
}
