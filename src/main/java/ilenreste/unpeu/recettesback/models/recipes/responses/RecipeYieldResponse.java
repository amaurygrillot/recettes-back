package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * How much the recipe makes: "12 biscuits".
 * <p>
 * {@code RecipeResponse.recipeYield} is <strong>null</strong> when the author did not say; when the object is there,
 * both fields are.
 *
 * @param quantity from 1 to 999
 * @param label    the author's own word, shown as typed: plurals are the front end's business
 */
public record RecipeYieldResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Integer quantity,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String label
) {
}
