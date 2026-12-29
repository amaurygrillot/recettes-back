package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;

/**
 * The criteria {@code GET /admin/members} accepts, bound from the query string. Each one is optional, and they add up.
 *
 * @param name       part of the username, the first name or the last name, whatever the case
 * @param adminsOnly only the administrators
 * @param sortBy     see {@link MemberSortField}
 */
public record MemberSearchRequest(

        @Size(max = 100)
        String name,

        Boolean adminsOnly,

        MemberSortField sortBy,

        Sort.Direction direction
) {

    /** A blank query parameter means "no filter". */
    public String name() {
        return name == null || name.isBlank() ? null : name.strip();
    }

    public Boolean adminsOnly() {
        return Boolean.TRUE.equals(adminsOnly);
    }

    /** The newest member first, unless asked otherwise. The id settles ties, so that no page repeats a line. */
    public Sort sort() {
        Sort.Order order = new Sort.Order(direction == null ? Sort.Direction.DESC : direction,
                (sortBy == null ? MemberSortField.CREATED_AT : sortBy).property());
        return Sort.by(order.nullsLast(), Sort.Order.asc("id"));
    }
}
