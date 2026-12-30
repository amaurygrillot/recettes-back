package ilenreste.unpeu.recettesback.models.recipes.requests;

/**
 * What {@code GET /admin/visits/recipes} may be sorted by: a closed set, for the reasons {@link RecipeSortField} gives.
 * Each one is an expression of {@code VisitsRepository.findFigures}.
 */
public enum VisitSortField {

    VISITS("visits"),
    PREVIOUS_VISITS("previous_visits"),
    /** What the recipe gained since the period before: the ones that go up first, or the ones that go down. */
    CHANGE("COALESCE(v.visits, 0) - COALESCE(v.previous_visits, 0)"),
    TOTAL_VISITS("total_visits"),
    TITLE("r.title"),
    AUTHOR("a.username");

    private final String column;

    VisitSortField(String column) {
        this.column = column;
    }

    public String column() {
        return column;
    }
}
