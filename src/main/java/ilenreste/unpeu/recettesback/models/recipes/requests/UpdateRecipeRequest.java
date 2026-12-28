package ilenreste.unpeu.recettesback.models.recipes.requests;

import com.fasterxml.jackson.annotation.JsonProperty;
import ilenreste.unpeu.recettesback.validation.NotEmptyIfPresent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Optional;

/**
 * A partial update. An absent field is left alone; a present collection
 * <strong>replaces the whole collection</strong>.
 * <p>
 * Replacement rather than per-element patching because the editing UI is a form
 * holding the entire recipe, so it always knows the full list. It also makes
 * reordering free, where patching needs explicit position juggling.
 *
 * <h2>Absent and empty are different requests</h2>
 * {@code Optional} answers "was this field supplied?"; {@code @NotEmpty} answers
 * "is the supplied value usable?". Those are different questions, and three
 * fields here need both answering:
 * <table>
 *   <caption>The three states the JSON can express, for {@code categoryIds}</caption>
 *   <tr><th>Body</th><th>Means</th><th>Outcome</th></tr>
 *   <tr><td>field omitted</td><td>don't touch categories</td><td>200, unchanged</td></tr>
 *   <tr><td>{@code "categoryIds": []}</td><td>set categories to none</td><td><strong>400</strong></td></tr>
 *   <tr><td>{@code "categoryIds": ["x"]}</td><td>set categories to x</td><td>200</td></tr>
 * </table>
 * Drop the constraint and the middle row silently succeeds, leaving the recipe
 * uncategorised and breaking the invariant everything else leans on.
 * {@link CreateRecipeRequest} enforces it at creation; an update must not be a
 * back door around it. The same holds for {@code ingredientGroups} and
 * {@code steps}: an edit is not allowed to turn a working recipe into one nobody
 * can cook, which a create is already forbidden from producing.
 * <p>
 * The contrast with {@code tagIds} and {@code coverPictures} is the point: same
 * {@code Optional<List<...>>} shape, no constraint, because clearing every tag or
 * removing the last photograph are both legitimate edits. Same type, deliberately
 * different rule, and the annotation is the only thing expressing the difference.
 * <p>
 * {@code introduction} needs a third state the others do not — "remove this
 * section" — and {@code Optional} cannot express it, because Jackson maps both a
 * missing property and an explicit {@code "introduction": null} to the same
 * {@code Optional.empty()}. So the delete instruction is the object with blank
 * text, {@code {"introduction": {"text": ""}}}; see
 * {@link RecipeIntroductionRequest}. Omitting the field leaves the introduction
 * alone, as with everything else here.
 * <p>
 * {@code recipeYield} has the same third state and spells it {@code {"recipeYield": {}}}; see
 * {@link RecipeYieldRequest}.
 *
 * <h2>Why the rule is {@link NotEmptyIfPresent} and not {@code @NotEmpty}</h2>
 * The obvious spelling, {@code Optional<@NotEmpty List<String>> categoryIds},
 * is <strong>wrong</strong> — and wrong in the quiet direction. Hibernate
 * Validator's {@code OptionalValueExtractor} is {@code @UnwrapByDefault} and
 * extracts {@code Optional.orElse(null)}, so an <em>absent</em> field reaches
 * the constraint as {@code null}, which {@code @NotEmpty} rejects. Every
 * partial update that does not mention categories would answer 400: exactly
 * what the {@code Optional} was chosen to prevent.
 * <p>
 * Putting the annotation outside the diamond is no better, and the existing
 * {@code UpdateUserRequest} is not a precedent either — it works only because
 * {@code @Size} is null-tolerant by specification, so it passes on the absent
 * case by accident rather than by design.
 * <p>
 * {@link NotEmptyIfPresent} says the thing that is actually meant: absent is
 * fine, supplied-but-empty is not. Null-tolerant constraints such as
 * {@code @Size} still work inside the diamond and are used there.
 * {@code UpdateRecipeRequestValidationTest} pins all of this down so nobody has
 * to reason about it again.
 */
public record UpdateRecipeRequest(

        @NotEmptyIfPresent
        @JsonProperty(required = false)
        Optional<@Size(max = 200) String> title,

        @JsonProperty(required = false)
        Optional<@Valid RecipeIntroductionRequest> introduction,

        @JsonProperty(required = false)
        Optional<@Size(max = RecipeLimits.RICH_TEXT_MAX_LENGTH) String> recommendations,

        @JsonProperty(required = false)
        Optional<@Valid RecipeYieldRequest> recipeYield,

        @NotEmptyIfPresent
        @JsonProperty(required = false)
        Optional<@Size(max = RecipeLimits.CATEGORIES_MAX) List<@NotBlank String>> categoryIds,

        @JsonProperty(required = false)
        Optional<@Size(max = RecipeLimits.TAGS_MAX) List<@NotBlank String>> tagIds,

        @JsonProperty(required = false)
        Optional<@Size(max = RecipeLimits.COVER_PICTURES_MAX) List<@NotNull @Valid RecipePictureRequest>> coverPictures,

        @NotEmptyIfPresent
        @JsonProperty(required = false)
        Optional<@Size(max = RecipeLimits.INGREDIENT_GROUPS_MAX) List<@NotNull @Valid RecipeIngredientGroupRequest>>
                ingredientGroups,

        @NotEmptyIfPresent
        @JsonProperty(required = false)
        Optional<@Size(max = RecipeLimits.STEPS_MAX) List<@NotNull @Valid RecipeStepRequest>> steps
) {
}
