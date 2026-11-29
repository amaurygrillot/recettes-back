package ilenreste.unpeu.recettesback.models.recipes.requests;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import ilenreste.unpeu.recettesback.validation.WholeNumberDeserializer;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * How much a recipe makes: a number and a word, "12 biscuits", "6 personnes".
 * <p>
 * The whole object replaces the stored yield; the two components are never patched one by one, so changing the number
 * alone sends the word along or gets {@value #DEFAULT_LABEL} back.
 *
 * <h2>An empty object removes the yield</h2>
 * Without a quantity (and so without a label, which is refused on its own) the object means "this recipe states no
 * yield": nothing is stored on a create, and an update deletes what was there. It is needed for the same reason as the
 * blank text of {@link RecipeIntroductionRequest}: Jackson maps a missing property and an explicit
 * {@code "recipeYield": null} to the same {@code Optional.empty()}, which has to keep meaning "leave it alone".
 *
 * @param quantity optional, a whole number from {@value #MIN_QUANTITY} to {@value #MAX_QUANTITY}. A fraction is
 *                 refused rather than truncated, see {@link WholeNumberDeserializer}
 * @param label    optional free text. Stripped of surrounding white space <em>before</em> it is validated, and blank
 *                 becomes null, so the length limit is on what gets stored. Beside a quantity, no label means
 *                 {@value #DEFAULT_LABEL}
 */
public record RecipeYieldRequest(

        @Min(MIN_QUANTITY)
        @Max(MAX_QUANTITY)
        @JsonDeserialize(using = WholeNumberDeserializer.class)
        @JsonProperty(required = false)
        Integer quantity,

        @Size(max = LABEL_MAX_LENGTH)
        @JsonProperty(required = false)
        String label
) {

    public static final int MIN_QUANTITY = 1;
    public static final int MAX_QUANTITY = 999;

    /** Also the width of the {@code recipes.yield_label} column. */
    public static final int LABEL_MAX_LENGTH = 30;

    /** What a number with no word counts. */
    public static final String DEFAULT_LABEL = "personnes";

    public RecipeYieldRequest {
        label = label == null || label.isBlank() ? null : label.strip();
    }

    /** {@code @JsonIgnore} because this is a rule between the two fields, not a field of the body. */
    @JsonIgnore
    @AssertTrue(message = "a label needs a quantity")
    public boolean isQuantityGivenWithLabel() {
        return label == null || quantity != null;
    }
}
