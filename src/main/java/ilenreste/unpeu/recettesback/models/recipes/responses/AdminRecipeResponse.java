package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A recipe as an administrator sees it: the recipe itself, and what only they are told.
 *
 * @param listCount in how many lists it is, all members together. Never which ones: they are private
 * @param recentVisits its visits over the last 30 days
 */
public record AdminRecipeResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        RecipeResponse recipe,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long listCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long recentVisits
) {
}
