package ilenreste.unpeu.recettesback.models.recipes.requests;

import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;

/**
 * The criteria {@code GET /admin/recipes} accepts, bound from the query string. Each one is optional, and they add up.
 *
 * @param titleOrAuthor part of the title or of the author's username, whatever the case
 * @param categoryId    the recipes of this category and of everything under it
 * @param hidden        only the hidden recipes, or only the others
 * @param sortBy        see {@link AdminRecipeSortField}
 */
public record AdminRecipeSearchRequest(

        @Size(max = 200)
        String titleOrAuthor,

        String categoryId,

        Boolean hidden,

        AdminRecipeSortField sortBy,

        Sort.Direction direction
) {

    /** A blank query parameter means "no filter". */
    public String titleOrAuthor() {
        return StringUtils.hasText(titleOrAuthor) ? titleOrAuthor.strip() : null;
    }

    public String categoryId() {
        return StringUtils.hasText(categoryId) ? categoryId : null;
    }

    /** The newest recipe first, unless asked otherwise. The id settles ties, so that no page repeats a line. */
    public Sort sort() {
        return Sort.by(direction == null ? Sort.Direction.DESC : direction,
                        (sortBy == null ? AdminRecipeSortField.CREATED_AT : sortBy).property())
                .and(Sort.by("id"));
    }
}
