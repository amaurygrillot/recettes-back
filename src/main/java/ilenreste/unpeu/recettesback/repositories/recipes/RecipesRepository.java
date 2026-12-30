package ilenreste.unpeu.recettesback.repositories.recipes;

import ilenreste.unpeu.recettesback.entities.recipes.RecipeEntity;
import ilenreste.unpeu.recettesback.repositories.NamedId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RecipesRepository extends JpaRepository<RecipeEntity, String> {

    /**
     * Page over recipe <strong>ids</strong>, filtering with {@code EXISTS}
     * subqueries rather than joins.
     * <p>
     * The obvious version — {@code Page<RecipeEntity> findByCategories_Id(...)} —
     * is broken in two ways at once: a join onto a to-many collection produces
     * <strong>duplicate rows</strong> (one per matching category), and Spring
     * Data's derived {@code COUNT} then counts those duplicates, so
     * {@code getTotalElements()} lies and the last page is wrong. {@code EXISTS}
     * keeps one row per recipe, so both the page and its count are correct. That
     * matters more with a subtree filter than it ever did with a single id: a
     * recipe filed under both "Desserts" and "Tartes" matches the expanded id set
     * twice over and must still appear once.
     * <p>
     * The {@code :param IS NULL OR ...} form is used instead of a JPA
     * {@code Specification} because six optional filters that are all combined the
     * same way (AND, exact or LIKE) is still below the size where the Criteria API
     * returns more than it costs in ceremony. If filters start needing different
     * combinators, revisit.
     * <p>
     * {@code LIKE '%q%'} cannot use a B-tree index, so the title, author-name and
     * tag-name searches are sequential scans. Fine for hundreds of recipes; if it
     * ever is not, the fix is a {@code pg_trgm} GIN index or PostgreSQL full-text
     * search, not a different query shape.
     * <p>
     * <strong>Every text parameter is cast explicitly.</strong> A bare null
     * parameter has no type for PostgreSQL to infer inside {@code CONCAT} or
     * {@code LOWER}, so it plans the argument as {@code bytea} and the whole query
     * fails with {@code function lower(bytea) does not exist} — on every
     * unfiltered listing, which is the most common request there is. This cost a
     * shipped bug once already; the id parameters are compared with {@code =}
     * against a text column and get their type from that, which is why only these
     * three carry the cast.
     *
     * <h2>Why the category filter is a collection plus a flag</h2>
     * The caller resolves what "this category" means before getting here — the
     * name match and, when asked, the whole subtree beneath it — and hands over
     * the finished id set. That is why there is no {@code categoryName} parameter
     * any more: matching a name is a question about the taxonomy, and the taxonomy
     * is not this repository's to know.
     * <p>
     * {@code filterByCategory} cannot be derived from the collection being empty,
     * which is the shape that would otherwise be tempting. An empty set is a
     * <em>meaningful</em> answer: the caller asked for a category whose name
     * matches nothing, so the honest result is no recipes at all. Collapsing that
     * into "no filter" would answer a search for a category that does not exist
     * with the entire library.
     *
     * @param title            substring of the recipe title, case-insensitive, or null
     * @param authorId         exact author id, or null
     * @param authorName       substring of the author's username, case-insensitive, or null
     * @param filterByCategory whether a category filter was asked for at all
     * @param categoryIds      the ids it resolved to. Ignored unless
     *                         {@code filterByCategory}; may be empty, which then
     *                         matches nothing
     * @param tagIds           the tags a recipe must <em>all</em> carry. Ignored when
     *                         {@code tagCount} is 0
     * @param tagCount         how many distinct ids {@code tagIds} holds, 0 for no tag filter. Counted
     *                         against exactly as {@code ingredientCount} is, and for the same reason: an
     *                         AND, still in one row per recipe, and an unknown id matches nothing
     * @param tagName          substring of a tag's <em>normalized</em> name, or null
     * @param ingredientIds    the ingredients a recipe must <em>all</em> use. Ignored when
     *                         {@code ingredientCount} is 0
     * @param ingredientCount  how many distinct ids {@code ingredientIds} holds, 0 for no
     *                         ingredient filter. Counting the distinct requested ingredients a
     *                         recipe uses and comparing with this is what makes the filter an
     *                         AND, still in one row per recipe; an unknown id can never be
     *                         found, so it matches nothing, as it should
     * @param listId           keeps only the recipes that are in this recipe list, or null for no list
     *                         filter. <strong>Whether the caller may see that list is not decided
     *                         here</strong> — {@code RecipeListService} answers it before this runs, so the
     *                         rule has one home. See "Why the list is a join" below
     *
     * <h2>Why the list is a join, and why that is safe here</h2>
     * Every other to-many criterion above is an {@code EXISTS}, because a join onto a collection yields one
     * row per match. This one is a join on purpose: {@code ADDED_AT} orders by <em>that list's</em> entry, and a
     * sort can only name a path, not a subquery. It is safe because the join is on the whole primary key of
     * the entry ({@code list_id, recipe_id}), so it yields at most one row per recipe — the duplicate-row
     * trap cannot occur, and the derived {@code COUNT} stays correct. With no {@code listId} the join matches
     * nothing and costs one index probe per row.
     *
     * <h2>Hidden recipes</h2>
     * {@code v} is the recipe <strong>as the caller may see it</strong>: the same row, or nothing when an administrator
     * hid it and the caller is neither its author nor an administrator. Such a recipe is not found, except in the whole
     * content of a list, where it keeps its place without saying what it is; {@code TITLE} sorts by {@code v.title}, so
     * it comes last there rather than where its title would put it. See docs/hidden-recipes.md.
     *
     * @param viewerId        who is asking, or null
     * @param seesHidden      whether they are an administrator
     * @param withUnavailable whether to keep the recipes the caller may not see: only for the whole content of a list
     */
    @Query("""
            SELECT r.id FROM RecipeEntity r
            LEFT JOIN RecipeListEntryEntity e ON e.recipe = r AND e.list.id = :listId
            LEFT JOIN RecipeEntity v ON v = r
                  AND (v.hiddenAt IS NULL OR :seesHidden = TRUE OR v.author.id = :viewerId)
            WHERE (v.id IS NOT NULL OR :withUnavailable = TRUE)
              AND (:authorId IS NULL OR r.author.id = :authorId)
              AND (:listId IS NULL OR e.list.id IS NOT NULL)
              AND (:filterByCategory = FALSE
                   OR EXISTS (SELECT 1 FROM r.categories c WHERE c.id IN :categoryIds))
              AND (:tagCount = 0
                   OR (SELECT COUNT(DISTINCT t.id) FROM r.tags t WHERE t.id IN :tagIds) = :tagCount)
              AND (CAST(:title AS string) IS NULL
                   OR LOWER(r.title) LIKE LOWER(CONCAT('%', CAST(:title AS string), '%')))
              AND (CAST(:authorName AS string) IS NULL
                   OR LOWER(r.author.username) LIKE LOWER(CONCAT('%', CAST(:authorName AS string), '%')))
              AND (CAST(:tagName AS string) IS NULL
                   OR EXISTS (SELECT 1 FROM r.tags t
                              WHERE t.normalizedName LIKE CONCAT('%', CAST(:tagName AS string), '%')))
              AND (:ingredientCount = 0
                   OR (SELECT COUNT(DISTINCT ri.ingredient.id)
                       FROM r.ingredientGroups g JOIN g.ingredients ri
                       WHERE ri.ingredient.id IN :ingredientIds) = :ingredientCount)
            """)
    Page<String> searchIds(@Param("title") String title,
                           @Param("authorId") String authorId,
                           @Param("authorName") String authorName,
                           @Param("filterByCategory") boolean filterByCategory,
                           @Param("categoryIds") Collection<String> categoryIds,
                           @Param("tagIds") Collection<String> tagIds,
                           @Param("tagCount") long tagCount,
                           @Param("tagName") String tagName,
                           @Param("ingredientIds") Collection<String> ingredientIds,
                           @Param("ingredientCount") long ingredientCount,
                           @Param("listId") String listId,
                           @Param("viewerId") String viewerId,
                           @Param("seesHidden") boolean seesHidden,
                           @Param("withUnavailable") boolean withUnavailable,
                           Pageable pageable);

    /**
     * The recipes as administrators look for them, hidden ones included: ids, like {@link #searchIds}.
     *
     * @param titleOrAuthor part of the title or of the author's username, whatever the case, or null
     * @param hidden        only the hidden ones, only the others, or null for both
     */
    @Query("""
            SELECT r.id FROM RecipeEntity r JOIN r.author a
            WHERE (CAST(:titleOrAuthor AS string) IS NULL
                   OR LOCATE(LOWER(CAST(:titleOrAuthor AS string)), LOWER(r.title)) > 0
                   OR LOCATE(LOWER(CAST(:titleOrAuthor AS string)), LOWER(a.username)) > 0)
              AND (:filterByCategory = FALSE
                   OR EXISTS (SELECT 1 FROM r.categories c WHERE c.id IN :categoryIds))
              AND (CAST(:hidden AS boolean) IS NULL
                   OR (:hidden = TRUE AND r.hiddenAt IS NOT NULL)
                   OR (:hidden = FALSE AND r.hiddenAt IS NULL))
            """)
    Page<String> searchIdsForAdministrators(@Param("titleOrAuthor") String titleOrAuthor,
                                            @Param("filterByCategory") boolean filterByCategory,
                                            @Param("categoryIds") Collection<String> categoryIds,
                                            @Param("hidden") Boolean hidden,
                                            Pageable pageable);

    /**
     * Neither of these two touches {@code updatedAt}, which is the author's work.
     *
     * @return 1 if the recipe was hidden just now, 0 if it already was
     */
    @Modifying
    @Query("UPDATE RecipeEntity r SET r.hiddenAt = :now WHERE r.id = :id AND r.hiddenAt IS NULL")
    int hide(@Param("id") String id, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE RecipeEntity r SET r.hiddenAt = NULL WHERE r.id = :id AND r.hiddenAt IS NOT NULL")
    int show(@Param("id") String id);

    /**
     * Loads exactly the recipes on one page of {@link #searchIds}.
     * <p>
     * <strong>{@code IN} does not preserve order.</strong> These rows come back in
     * whatever order PostgreSQL likes, so the caller must reorder them to match
     * the page's id list before mapping — otherwise the sort the user asked for
     * silently disappears. This is the single easiest thing to get wrong in the
     * whole design.
     * <p>
     * The author is fetch-joined because every summary renders their name;
     * {@code categories}, {@code tags} and {@code coverPictures} are filled by
     * Hibernate's batch fetching in a bounded number of extra queries rather than
     * one per row.
     */
    @Query("SELECT r FROM RecipeEntity r JOIN FETCH r.author WHERE r.id IN :ids")
    List<RecipeEntity> findAllForSummary(@Param("ids") Collection<String> ids);

    /**
     * Who wrote a recipe the caller may see: permission and existence in one scalar query.
     * <p>
     * {@code PUT} needs the whole entity anyway, but {@code DELETE} does not, and
     * this checks both without materialising a recipe that is about to be thrown
     * away. An empty {@link Optional} is the 404, for a recipe hidden from the caller too;
     * a mismatch is the 403. Asked through {@code RecipeVisibility}.
     */
    @Query("""
            SELECT r.author.id FROM RecipeEntity r
            WHERE r.id = :id AND (r.hiddenAt IS NULL OR :seesHidden = TRUE OR r.author.id = :viewerId)
            """)
    Optional<String> findVisibleAuthorId(@Param("id") String id, @Param("viewerId") String viewerId,
                                         @Param("seesHidden") boolean seesHidden);

    // The two reference-usage checks live here rather than on the reference repositories, because
    // they all ask the same question - "does any recipe still point at this?" - and keeping them
    // together is what stops a fifth variant being invented later. Duplicate rows are harmless:
    // the question is only whether the count exceeds zero.

    @Query("""
            SELECT COUNT(ri) > 0 FROM RecipeEntity r
            JOIN r.ingredientGroups g JOIN g.ingredients ri
            WHERE ri.ingredient.id = :ingredientId
            """)
    boolean isIngredientUsed(@Param("ingredientId") String ingredientId);

    @Query("""
            SELECT COUNT(ri) > 0 FROM RecipeEntity r
            JOIN r.ingredientGroups g JOIN g.ingredients ri
            WHERE ri.unit.id = :unitId
            """)
    boolean isUnitUsed(@Param("unitId") String unitId);

    /** Takes a category off every recipe that has it. @return how many had it */
    @Modifying
    @Query(nativeQuery = true, value = "DELETE FROM recipe_categories WHERE category_id = :categoryId")
    int removeCategoryFromAll(@Param("categoryId") String categoryId);

    /** Takes a tag off every recipe that has it. @return how many had it */
    @Modifying
    @Query(nativeQuery = true, value = "DELETE FROM recipe_tags WHERE tag_id = :tagId")
    int removeTagFromAll(@Param("tagId") String tagId);

    // How many recipes use each row of the vocabulary, hidden recipes included. A row nothing uses is absent.

    @Query("SELECT c.id AS id, COUNT(r.id) AS recipeCount FROM RecipeEntity r JOIN r.categories c GROUP BY c.id")
    List<UsageCount> countByCategory();

    @Query("SELECT t.id AS id, COUNT(r.id) AS recipeCount FROM RecipeEntity r JOIN r.tags t GROUP BY t.id")
    List<UsageCount> countByTag();

    @Query("""
            SELECT ri.unit.id AS id, COUNT(DISTINCT r.id) AS recipeCount FROM RecipeEntity r
            JOIN r.ingredientGroups g JOIN g.ingredients ri
            WHERE ri.unit IS NOT NULL
            GROUP BY ri.unit.id
            """)
    List<UsageCount> countByUnit();

    interface UsageCount {
        String getId();

        long getRecipeCount();
    }

    long countByAuthorId(String authorId);

    /** Every recipe of an author, for the deletion of their account. */
    List<RecipeEntity> findAllByAuthorId(String authorId);

    /** The titles of these recipes, for the journal of administrators' actions. A deleted one is simply absent. */
    @Query("SELECT r.id AS id, r.title AS name FROM RecipeEntity r WHERE r.id IN :ids")
    List<NamedId> findTitles(@Param("ids") Collection<String> ids);

    long countByCreatedAtBefore(Instant instant);

    /** When each recipe created from {@code from} to {@code to}, excluded, was. */
    @Query("SELECT r.createdAt FROM RecipeEntity r WHERE r.createdAt >= :from AND r.createdAt < :to")
    List<Instant> findCreationDates(@Param("from") Instant from, @Param("to") Instant to);
}
