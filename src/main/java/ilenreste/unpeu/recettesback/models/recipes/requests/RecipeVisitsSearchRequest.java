package ilenreste.unpeu.recettesback.models.recipes.requests;

import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;

import java.time.LocalDate;

/**
 * The criteria {@code GET /admin/visits/recipes} accepts, bound from the query string. Each one is optional.
 *
 * @param from          the first day of the period, see {@code ComparedPeriod}
 * @param to            its last day
 * @param titleOrAuthor part of the title or of the author's username, whatever the case
 */
public record RecipeVisitsSearchRequest(

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate from,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate to,

        @Size(max = 200)
        String titleOrAuthor,

        VisitSortField sortBy,

        Sort.Direction direction
) {

    /** The most visited first, unless asked otherwise. */
    public RecipeVisitsSearchRequest {
        titleOrAuthor = StringUtils.hasText(titleOrAuthor) ? titleOrAuthor.strip() : null;
        sortBy = sortBy == null ? VisitSortField.VISITS : sortBy;
        direction = direction == null ? Sort.Direction.DESC : direction;
    }
}
