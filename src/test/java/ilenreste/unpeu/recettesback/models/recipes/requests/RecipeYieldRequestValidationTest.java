package ilenreste.unpeu.recettesback.models.recipes.requests;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RecipeYieldRequestValidationTest {

    private static final String LONGEST_LABEL = "b".repeat(RecipeYieldRequest.LABEL_MAX_LENGTH);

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

    private static List<String> violatedPaths(Object request) {
        Set<ConstraintViolation<Object>> violations = validator.validate(request);
        return violations.stream().map(violation -> violation.getPropertyPath().toString()).toList();
    }

    @Test
    void stripsTheSpacesAroundTheLabel() {
        assertThat(new RecipeYieldRequest(12, "  \tpetits biscuits \n").label()).isEqualTo("petits biscuits");
    }

    /** French typography and copy-paste leave non-breaking spaces, which {@code String.strip} keeps. */
    @Test
    void stripsNonBreakingSpacesAroundTheLabel_butNotInsideIt() {
        assertThat(new RecipeYieldRequest(12, "\u00A0\u2007petits\u00A0biscuits\u202F ").label())
                .isEqualTo("petits\u00A0biscuits");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n", "\u00A0", "\u2007 \u202F"})
    void readsABlankLabelAsNoLabel(String label) {
        assertThat(new RecipeYieldRequest(4, label).label()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {RecipeYieldRequest.MIN_QUANTITY, RecipeYieldRequest.MAX_QUANTITY})
    void acceptsTheQuantityBounds(int quantity) {
        assertThat(violatedPaths(new RecipeYieldRequest(quantity, "parts"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {-3, 0, 1000})
    void refusesAQuantityOutOfBounds(int quantity) {
        assertThat(violatedPaths(new RecipeYieldRequest(quantity, "parts"))).containsExactly("quantity");
    }

    /** The limit is on what gets stored, so the spaces that are stripped do not count against it. */
    @Test
    void measuresTheLabelOnceStripped() {
        assertThat(violatedPaths(new RecipeYieldRequest(2, "  " + LONGEST_LABEL + "  "))).isEmpty();
        assertThat(violatedPaths(new RecipeYieldRequest(2, LONGEST_LABEL + "s"))).containsExactly("label");
    }

    /** The empty object is the instruction that removes a yield, so nothing may refuse it. */
    @ParameterizedTest
    @CsvSource(value = {"null", "''", "'  '"}, nullValues = "null")
    void acceptsAYieldWithNeitherQuantityNorLabel(String label) {
        assertThat(violatedPaths(new RecipeYieldRequest(null, label))).isEmpty();
    }

    @Test
    void refusesALabelWithoutAQuantity() {
        assertThat(violatedPaths(new RecipeYieldRequest(null, "biscuits")))
                .containsExactly("quantityGivenWithLabel");
    }

    @Test
    void validationCascadesIntoTheYieldOfACreate() {
        CreateRecipeRequest request = new CreateRecipeRequest("Tarte", null, null, new RecipeYieldRequest(0, null),
                List.of("cat-1"), null, null,
                List.of(new RecipeIngredientGroupRequest(null,
                        List.of(new RecipeIngredientRequest("i-1", null, null, null)))),
                List.of(new RecipeStepRequest("Melanger", null)));

        assertThat(violatedPaths(request)).containsExactly("recipeYield.quantity");
    }

    @Test
    void validationCascadesIntoTheYieldOfAnUpdate() {
        UpdateRecipeRequest request = new UpdateRecipeRequest(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(new RecipeYieldRequest(1000, null)), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());

        assertThat(violatedPaths(request)).containsExactly("recipeYield.quantity");
    }
}
