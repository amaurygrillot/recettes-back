package ilenreste.unpeu.recettesback.models.users.requests;


/**
 * What {@code GET /admin/members} may be sorted by: a closed set, for the reasons {@code RecipeSortField} gives. Each
 * property is a column of {@code UsersRepository.searchMembers}.
 */
public enum MemberSortField {

    CREATED_AT("createdAt"),
    USERNAME("username"),
    RECIPE_COUNT("recipeCount"),
    LIST_COUNT("listCount"),
    /** Those who have not logged in since it is recorded come last, whichever the direction. */
    LAST_LOGIN("lastLoginOn");

    private final String property;

    MemberSortField(String property) {
        this.property = property;
    }

    public String property() {
        return property;
    }
}
