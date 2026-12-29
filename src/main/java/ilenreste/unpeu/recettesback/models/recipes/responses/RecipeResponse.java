package ilenreste.unpeu.recettesback.models.recipes.responses;

import ilenreste.unpeu.recettesback.models.reference.responses.CategoryResponse;
import ilenreste.unpeu.recettesback.models.reference.responses.TagResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * A whole recipe.
 * <p>
 * {@code coverPictures}, {@code ingredientGroups} and {@code steps} arrive in
 * {@code position} order and the array order is the contract — the mapper
 * <strong>iterates</strong> the already-ordered collections and never re-sorts
 * or re-derives. {@code categories} and {@code tags} have no position and are
 * sorted by name instead, so the output is at least stable between two identical
 * requests.
 * <p>
 * {@code introduction} is null when the author wrote none, and {@code recommendations}
 * is a plain string: the two are different things rendered in different places — the
 * introduction opens the recipe, the recommendations sit beside it — and only the
 * introduction is an addressable section with an id. See
 * {@link RecipeIntroductionResponse}.
 * <p>
 * {@code recipeYield} is null too when the author did not say how much the recipe makes. It is only here: the listing
 * row, {@link RecipeSummaryResponse}, does not carry it.
 * <p>
 * {@code hiddenAt} is when an administrator hid the recipe, null otherwise: only its author and the administrators read
 * a hidden one.
 */
public record RecipeResponse(
        String id,
        String title,
        RecipeIntroductionResponse introduction,
        String recommendations,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        RecipeYieldResponse recipeYield,
        RecipeAuthorResponse author,
        List<CategoryResponse> categories,
        List<TagResponse> tags,
        List<RecipePictureResponse> coverPictures,
        List<RecipeIngredientGroupResponse> ingredientGroups,
        List<RecipeStepResponse> steps,
        Instant createdAt,
        Instant updatedAt,
        Instant hiddenAt
) {
}
