package ilenreste.unpeu.recettesback.models.recipes.requests;

/**
 * The most a recipe may hold, in one place because creating and updating a recipe take the same limits.
 * <p>
 * Before these, a rich-text field or a list had no bound at all: one member could store megabytes per field, which
 * every visitor of the recipe then downloads and renders (security audit SEC-015). Each limit is far above what a real
 * recipe needs, so it is never what a member meets, and far below what makes a body expensive. The edge and the front
 * Caddy cap the whole body at 1 MiB besides. They are mirrored as {@code maxLength} / {@code maxItems} in
 * {@code openapi.yaml}; see docs/recipes-domain-model.md.
 */
public final class RecipeLimits {

    /** Characters (UTF-16 units, as {@code @Size} counts) of HTML in an introduction, a step or the recommendations. */
    public static final int RICH_TEXT_MAX_LENGTH = 20_000;

    public static final int STEPS_MAX = 100;
    public static final int INGREDIENT_GROUPS_MAX = 20;
    public static final int INGREDIENTS_PER_GROUP_MAX = 50;
    public static final int COVER_PICTURES_MAX = 10;
    public static final int PICTURES_PER_STEP_MAX = 10;
    public static final int CATEGORIES_MAX = 20;
    public static final int TAGS_MAX = 30;

    private RecipeLimits() {
    }
}
