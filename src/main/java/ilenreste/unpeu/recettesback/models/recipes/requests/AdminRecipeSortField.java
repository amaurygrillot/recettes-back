package ilenreste.unpeu.recettesback.models.recipes.requests;

/**
 * What {@code GET /admin/recipes} may be sorted by: a closed set, for the reasons {@link RecipeSortField} gives. Each
 * property is a path of {@code RecipesRepository.searchIdsForAdministrators}.
 */
public enum AdminRecipeSortField {

    CREATED_AT("createdAt"),
    TITLE("title"),
    AUTHOR("a.username");

    private final String property;

    AdminRecipeSortField(String property) {
        this.property = property;
    }

    public String property() {
        return property;
    }
}
