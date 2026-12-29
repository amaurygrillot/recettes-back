package ilenreste.unpeu.recettesback.models.recipes.requests;

import com.fasterxml.jackson.annotation.JsonProperty;
import ilenreste.unpeu.recettesback.exceptions.InvalidInputException;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The criteria {@code GET /recipes} accepts, bound from the query string.
 * <p>
 * A record rather than a long list of {@code @RequestParam} arguments on the controller
 * method. Spring binds a non-annotated object parameter from the query string by
 * name, so the wire format is unchanged — {@code ?title=tarte&tagName=rapide}
 * still works — but the criteria now have one place to be named, documented and
 * validated, and adding a ninth does not mean editing a signature that has
 * already outgrown its line.
 *
 * <h2>Everything is optional, including all of it</h2>
 * No field is required and no combination is. In particular an <strong>entirely
 * empty</strong> request is valid and returns the newest recipes, paginated:
 * that is the home page, and requiring at least one criterion would leave the
 * application with no way to browse. Supplied criteria are combined with AND.
 * <p>
 * Blank strings are treated as absent rather than as "match the empty string",
 * because a form that submits its untouched fields sends {@code ?title=}, and
 * that must not silently become a filter.
 *
 * <h2>A category filter reaches its subcategories unless told not to</h2>
 * Categories form a tree, and {@code ?categoryId=<desserts>} means "show me the
 * desserts" to everyone who is not reading the schema. Matching only recipes
 * carrying that exact row — which is what this did before {@code includeSubcategories}
 * existed — makes a recipe filed under "Tartes" invisible from "Desserts", so the
 * hierarchy renders in the navigation and then does nothing when clicked.
 * <p>
 * So the default is to widen: <strong>an absent {@code includeSubcategories} means
 * true.</strong> It is a {@link Boolean} rather than a {@code boolean} for exactly
 * that reason — a primitive would bind absent to {@code false} and quietly give
 * the wrong default to every client that does not know the parameter exists.
 * <p>
 * {@code includeSubcategories=false} asks for exact membership instead: the
 * recipes filed under <em>this</em> category and no other. That is the right
 * question for an admin checking what is actually in a category before deleting
 * or merging it, and the wrong one for browsing.
 * <p>
 * The flag is free on a flat taxonomy: a category with no children widens to
 * itself, so nothing changes for an installation that never nests anything.
 *
 * <h2>Ids and names, both</h2>
 * The id filters are for a UI that just showed the user a list to pick from; the
 * name filters are for a user typing. Only the first kind existed before, which
 * assumed the caller already knew a UUID for the author, category or tag they
 * wanted — true of a dropdown, false of a search box and false of a hand-written
 * link. Both are kept: matching by name is the friendly path, matching by id is
 * the exact one, and a UI that has the id should not be made to round-trip
 * through a name that might not be unique.
 *
 * @param title        matched against the recipe title, case-insensitively,
 *                     anywhere in the string
 * @param authorId     exactly this author
 * @param authorName   matched against the author's username, case-insensitively,
 *                     anywhere in the string
 * @param categoryId           single-value on purpose. Multi-category filtering —
 *                             "desserts AND rapide" — needs an AND-versus-OR
 *                             decision and a different query shape, and is out of
 *                             scope until a UI asks for it
 * @param categoryName         matched against the category's normalized name, so
 *                             typing {@code entrees} finds {@code Entrées}. A
 *                             recipe matches if <em>any</em> of its categories
 *                             does. This and {@code categoryId} are two spellings
 *                             of one filter: supplying both unions their matches
 *                             rather than intersecting them, see
 *                             {@code CategoryService.findMatchingIds}
 * @param includeSubcategories whether a category filter reaches everything filed
 *                             <em>beneath</em> the category as well, at any depth.
 *                             <strong>Defaults to true</strong> when the parameter
 *                             is absent — see below
 * @param tagIds               <strong>every</strong> one of these tags must be carried
 *                             by the recipe ("recipes with all these tags"). Tags are
 *                             flat, so nothing here widens them. Repeat the parameter
 *                             ({@code ?tagIds=a&tagIds=b}); blank values and duplicates
 *                             are dropped, and an empty set is no filter. An id that
 *                             matches no tag matches no recipe, which is the honest
 *                             answer rather than the whole library. At most twenty,
 *                             so the counting query stays small
 * @param tagName              matched against the tag's normalized name, same
 *                             rules as {@code categoryName}
 * @param ingredientIds        <strong>every</strong> one of these ingredients must be
 *                             used by the recipe ("recipes with all these
 *                             ingredients"), in any of its groups. Repeat the
 *                             parameter ({@code ?ingredientIds=a&ingredientIds=b});
 *                             blank values and duplicates are dropped, and an empty
 *                             set is no filter. An id that matches no ingredient
 *                             matches no recipe, which is the honest answer rather
 *                             than the whole library. At most twenty, so the
 *                             counting query stays small
 * @param listId               only the recipes that are in this recipe list: the way the content of a
 *                             list is read, with the cards, paging, search and sorts of this listing.
 *                             Combined with AND like every other criterion. <strong>The only criterion that
 *                             needs a login</strong> — the endpoint stays public, but a {@code listId}
 *                             without a token is a 401, and a list that is not the caller's is a 404; both
 *                             are decided by {@code RecipeListService}, not here. With it, and no
 *                             {@code sortBy}, the order is {@code ADDED_AT} newest first
 * @param sortBy              which column to order by, from a closed set — see
 *                             {@link RecipeSortField} for why it is not free text. {@code ADDED_AT} is
 *                             valid only with {@code listId}
 * @param direction            {@code ASC} or {@code DESC}. Independent of
 *                             {@code sortBy}, so "oldest first" and "reverse
 *                             alphabetical" are both already expressible
 */
public record RecipeSearchRequest(

        @Size(max = 200)
        @JsonProperty(required = false)
        String title,

        @JsonProperty(required = false)
        String authorId,

        @Size(max = 100)
        @JsonProperty(required = false)
        String authorName,

        @JsonProperty(required = false)
        String categoryId,

        @Size(max = 100)
        @JsonProperty(required = false)
        String categoryName,

        @JsonProperty(required = false)
        Boolean includeSubcategories,

        @Size(max = 20)
        @JsonProperty(required = false)
        Set<String> tagIds,

        @Size(max = 100)
        @JsonProperty(required = false)
        String tagName,

        @Size(max = 20)
        @JsonProperty(required = false)
        Set<String> ingredientIds,

        @JsonProperty(required = false)
        String listId,

        @JsonProperty(required = false)
        RecipeSortField sortBy,

        @JsonProperty(required = false)
        Sort.Direction direction
) {

    /**
     * Whether the category filter reaches subcategories, resolving the absent case.
     * <p>
     * Absent means true: see the class javadoc for why that is the default and why
     * the field is a {@link Boolean}.
     */
    public boolean includesSubcategories() {
        return includeSubcategories == null || includeSubcategories;
    }

    /*
     * The seven text criteria below answer blank as null, which is what makes the
     * promise in the class javadoc ("Blank strings are treated as absent") true of
     * this record rather than of whoever remembers to call a helper.
     *
     * It used to be true only because RecipeService passed every one of them
     * through a private blankToNull on the way to the repository -- so the rule
     * lived one layer away from the documentation that stated it, and a second
     * caller of this record would not have inherited it. CategoryService then
     * re-tested two of the same values for blankness on the other side, branches
     * that could never fire.
     */

    public String title() {
        return absentIfBlank(title);
    }

    public String authorId() {
        return absentIfBlank(authorId);
    }

    public String authorName() {
        return absentIfBlank(authorName);
    }

    public String categoryId() {
        return absentIfBlank(categoryId);
    }

    public String categoryName() {
        return absentIfBlank(categoryName);
    }

    public String tagName() {
        return absentIfBlank(tagName);
    }

    public String listId() {
        return absentIfBlank(listId);
    }

    /**
     * The tags a recipe must all carry: never null, trimmed, without blank values. See
     * {@link #distinctNonBlank(Set)} for why the size of this set is the number the query counts against.
     */
    public Set<String> tagIds() {
        return distinctNonBlank(tagIds);
    }

    /** The ingredients a recipe must all use: never null, trimmed, without blank values, like {@link #tagIds()}. */
    public Set<String> ingredientIds() {
        return distinctNonBlank(ingredientIds);
    }

    /**
     * A {@link Set}, so {@code size()} is the number of <em>distinct</em> ids the query has to find:
     * {@code " a"} and {@code "a"} are one, or the count would be one too many and nothing could ever match.
     */
    private static Set<String> distinctNonBlank(Set<String> ids) {
        if (ids == null) {
            return Set.of();
        }
        return ids.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Whether anything but {@link #listId} narrows the search: without it, the answer is the whole content of a list. */
    public boolean hasOtherCriterionThanList() {
        return Stream.of(title(), authorId(), authorName(), categoryId(), categoryName(), tagName())
                .anyMatch(Objects::nonNull) || !tagIds().isEmpty() || !ingredientIds().isEmpty();
    }

    /** A blank query parameter means "no filter", not "match the empty string". */
    private static String absentIfBlank(String value) {
        return StringUtils.hasText(value) ? value : null;
    }

    /** Newest first: what a recipe library opens on. */
    private static final RecipeSortField DEFAULT_SORT_FIELD = RecipeSortField.CREATED_AT;
    private static final Sort.Direction DEFAULT_DIRECTION = Sort.Direction.DESC;

    /**
     * The ordering to apply, filling in the default for whichever half was not
     * given.
     * <p>
     * Defaulting here rather than with {@code @PageableDefault} on the controller,
     * because the sort is no longer carried by {@code Pageable} at all — see
     * {@link RecipeSortField}.
     * <p>
     * The default depends on whether a list was asked for: the recipes of a list come most recently
     * <em>added</em> first, the library comes newest first. And {@code ADDED_AT} is refused without a list —
     * there is no entry whose date it could mean.
     *
     * @throws InvalidInputException {@code sortBy=ADDED_AT} without a {@code listId}: a 400
     */
    public Sort sort() {
        boolean inAList = listId() != null;
        RecipeSortField field = sortBy != null ? sortBy : inAList ? RecipeSortField.ADDED_AT : DEFAULT_SORT_FIELD;
        if (field == RecipeSortField.ADDED_AT && !inAList) {
            throw new InvalidInputException("sortBy=ADDED_AT needs a listId: it orders by when a recipe was added to that list.");
        }
        Sort sort = Sort.by(direction == null ? DEFAULT_DIRECTION : direction, field.property());
        if (field == RecipeSortField.TITLE) {
            // A recipe hidden from the caller has no title for them: last, whichever the direction.
            sort = Sort.by(sort.stream().map(Sort.Order::nullsLast).toList());
        }
        // Entries added at the same instant (a bulk insert, a seed) would otherwise page in an unspecified order, so a
        // recipe could show up on two pages and another on none. The recipe id breaks the tie the same way the cover
        // mosaic does, which keeps the two views of one list in step. The hidden recipes of a list tie the same way when
        // sorted by title. The other sorts keep their historical behaviour.
        boolean mayTie = field == RecipeSortField.ADDED_AT || field == RecipeSortField.TITLE;
        return mayTie ? sort.and(Sort.by(Sort.Direction.ASC, "id")) : sort;
    }

}
