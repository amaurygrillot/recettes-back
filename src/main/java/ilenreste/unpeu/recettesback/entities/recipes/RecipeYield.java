package ilenreste.unpeu.recettesback.entities.recipes;

import ilenreste.unpeu.recettesback.models.recipes.requests.RecipeYieldRequest;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * How much a recipe makes, held in two columns of {@code recipes}.
 * <p>
 * One value rather than two fields on the entity because the pair is all or nothing: a recipe either has a number
 * <em>and</em> a word, or it has no yield at all. Hibernate reads two {@code NULL} columns back as a null
 * {@code RecipeYield}, which is how "no yield" is spelled everywhere above this class. The columns are nullable for
 * that reason, and because {@code ddl-auto=update} could not add a {@code NOT NULL} one to a table with rows in it.
 */
@Embeddable
public record RecipeYield(

        @Column(name = "yield_quantity")
        Integer quantity,

        @Column(name = "yield_label", length = RecipeYieldRequest.LABEL_MAX_LENGTH)
        String label
) {
}
