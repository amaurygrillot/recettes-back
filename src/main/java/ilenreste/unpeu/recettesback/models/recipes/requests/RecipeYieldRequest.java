package ilenreste.unpeu.recettesback.models.recipes.requests;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import ilenreste.unpeu.recettesback.validation.WholeNumberDeserializer;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.extern.log4j.Log4j2;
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
 * <p>
 * Because "no quantity" removes, nothing may end up without one by accident. Unlike the rest of the API, which ignores
 * a key it does not know, this object refuses it: ignored, {@code {"quantite": 4}} would erase the stored yield and
 * answer 200. For the same reason the quantity is not read leniently, see {@link WholeNumberDeserializer}.
 *
 * @param quantity optional, a whole number from {@value #MIN_QUANTITY} to {@value #MAX_QUANTITY}, written as a JSON
 *                 integer
 * @param label    optional free text. Stripped of surrounding spaces, non-breaking ones included, <em>before</em> it is
 *                 validated, and blank becomes null, so the length limit is on what gets stored. Beside a quantity, no
 *                 label means {@value #DEFAULT_LABEL}
 */
@Log4j2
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
        label = stripToNull(label);
    }

    /** Jackson hands over here every key that is neither of the two fields: an unreadable body, so a 400. */
    @JsonAnySetter
    void refuseUnknownKey(String key, Object value) {
        log.debug("Refusing a yield with an unknown key");
        throw new IllegalArgumentException("A yield takes only 'quantity' and 'label', not '" + key + "'");
    }

    /** {@code @JsonIgnore} because this is a rule between the two fields, not a field of the body. */
    @JsonIgnore
    @AssertTrue(message = "a label needs a quantity")
    public boolean isQuantityGivenWithLabel() {
        return label == null || quantity != null;
    }

    /**
     * {@code String.strip} keeps the non-breaking spaces that French typography and copy-paste produce. A loop and not
     * a regular expression: one anchored at the end takes quadratic time on a long run of spaces, and this runs before
     * the length is checked.
     */
    private static String stripToNull(String value) {
        if (value == null) {
            return null;
        }
        int start = 0;
        int end = value.length();
        while (start < end && isSpace(value.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(value.charAt(end - 1))) {
            end--;
        }
        return start == end ? null : value.substring(start, end);
    }

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }
}
