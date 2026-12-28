package ilenreste.unpeu.recettesback.models.recipes.requests;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security audit SEC-015: every rich-text field and every list of a recipe has a bound ({@link RecipeLimits}), on
 * creation and on update alike. Each limit is checked at its value (accepted) and one above it (refused, on the
 * field that says so), since an off-by-one in a {@code @Size} reads exactly like a correct one.
 */
class RecipeLimitsValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static final RecipeIngredientRequest LINE = new RecipeIngredientRequest("ingredient", null, null, null);
    private static final RecipePictureRequest PICTURE = new RecipePictureRequest("media", null);

    private static String text(int length) {
        return "a".repeat(length);
    }

    private static <T> List<T> times(int count, T element) {
        return Collections.nCopies(count, element);
    }

    private static RecipeStepRequest step(String instruction, int pictures) {
        return new RecipeStepRequest(instruction, times(pictures, PICTURE));
    }

    private static RecipeIngredientGroupRequest group(int lines) {
        return new RecipeIngredientGroupRequest(null, times(lines, LINE));
    }

    /** A recipe at every limit at once. */
    private static CreateRecipeRequest create(int over) {
        return create(over, "");
    }

    /**
     * A valid recipe where every list and text is exactly at its limit, plus {@code over} for the field named.
     */
    private static CreateRecipeRequest create(int over, String field) {
        return new CreateRecipeRequest(
                "Titre",
                new RecipeIntroductionRequest(text(RecipeLimits.RICH_TEXT_MAX_LENGTH
                        + (field.equals("introduction") ? over : 0))),
                text(RecipeLimits.RICH_TEXT_MAX_LENGTH + (field.equals("recommendations") ? over : 0)),
                null,
                times(RecipeLimits.CATEGORIES_MAX + (field.equals("categoryIds") ? over : 0), "category"),
                times(RecipeLimits.TAGS_MAX + (field.equals("tagIds") ? over : 0), "tag"),
                times(RecipeLimits.COVER_PICTURES_MAX + (field.equals("coverPictures") ? over : 0), PICTURE),
                times(RecipeLimits.INGREDIENT_GROUPS_MAX + (field.equals("ingredientGroups") ? over : 0),
                        group(RecipeLimits.INGREDIENTS_PER_GROUP_MAX
                                + (field.equals("ingredients") ? over : 0))),
                times(RecipeLimits.STEPS_MAX + (field.equals("steps") ? over : 0),
                        step(text(RecipeLimits.RICH_TEXT_MAX_LENGTH + (field.equals("instruction") ? over : 0)),
                                RecipeLimits.PICTURES_PER_STEP_MAX + (field.equals("pictures") ? over : 0))));
    }

    private static Set<String> violatedPaths(Object request) {
        Set<? extends ConstraintViolation<?>> violations = validator.validate(request);
        return violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void aRecipeAtEveryLimitIsAccepted() {
        assertThat(violatedPaths(create(0))).isEmpty();
    }

    @Test
    void eachLimitRefusesOneMore_onTheFieldThatIsOver() {
        assertThat(violatedPaths(create(1, "introduction"))).containsExactly("introduction.text");
        assertThat(violatedPaths(create(1, "recommendations"))).containsExactly("recommendations");
        assertThat(violatedPaths(create(1, "categoryIds"))).containsExactly("categoryIds");
        assertThat(violatedPaths(create(1, "tagIds"))).containsExactly("tagIds");
        assertThat(violatedPaths(create(1, "coverPictures"))).containsExactly("coverPictures");
        assertThat(violatedPaths(create(1, "ingredientGroups"))).containsExactly("ingredientGroups");
        assertThat(violatedPaths(create(1, "steps"))).containsExactly("steps");
        assertThat(violatedPaths(create(1, "ingredients")))
                .allMatch(path -> path.matches("ingredientGroups\\[\\d+]\\.ingredients"))
                .isNotEmpty();
        assertThat(violatedPaths(create(1, "instruction")))
                .allMatch(path -> path.matches("steps\\[\\d+]\\.instruction"))
                .isNotEmpty();
        assertThat(violatedPaths(create(1, "pictures")))
                .allMatch(path -> path.matches("steps\\[\\d+]\\.pictures"))
                .isNotEmpty();
    }

    @Test
    void anUpdateHasTheSameLimits() {
        UpdateRecipeRequest overEverywhere = new UpdateRecipeRequest(
                Optional.empty(),
                Optional.of(new RecipeIntroductionRequest(text(RecipeLimits.RICH_TEXT_MAX_LENGTH + 1))),
                Optional.of(text(RecipeLimits.RICH_TEXT_MAX_LENGTH + 1)),
                Optional.empty(),
                Optional.of(times(RecipeLimits.CATEGORIES_MAX + 1, "category")),
                Optional.of(times(RecipeLimits.TAGS_MAX + 1, "tag")),
                Optional.of(times(RecipeLimits.COVER_PICTURES_MAX + 1, PICTURE)),
                Optional.of(times(RecipeLimits.INGREDIENT_GROUPS_MAX + 1, group(1))),
                Optional.of(times(RecipeLimits.STEPS_MAX + 1, step("Mélanger", 0))));

        assertThat(violatedPaths(overEverywhere)).hasSize(7);
    }

    @Test
    void anUpdateAtEveryLimitIsAccepted() {
        UpdateRecipeRequest atEveryLimit = new UpdateRecipeRequest(
                Optional.empty(),
                Optional.of(new RecipeIntroductionRequest(text(RecipeLimits.RICH_TEXT_MAX_LENGTH))),
                Optional.of(text(RecipeLimits.RICH_TEXT_MAX_LENGTH)),
                Optional.empty(),
                Optional.of(times(RecipeLimits.CATEGORIES_MAX, "category")),
                Optional.of(times(RecipeLimits.TAGS_MAX, "tag")),
                Optional.of(times(RecipeLimits.COVER_PICTURES_MAX, PICTURE)),
                Optional.of(times(RecipeLimits.INGREDIENT_GROUPS_MAX, group(1))),
                Optional.of(times(RecipeLimits.STEPS_MAX, step("Mélanger", 0))));

        assertThat(violatedPaths(atEveryLimit)).isEmpty();
    }
}
