package ilenreste.unpeu.recettesback.repositories.recipes;

import ilenreste.unpeu.recettesback.models.recipes.requests.VisitSortField;
import ilenreste.unpeu.recettesback.models.recipes.responses.ComparedPeriod;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeAuthorResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeVisitsResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The daily totals of the visits. Plain SQL and no entity: a row is only ever added to and summed, never loaded and
 * saved. See docs/visits.md.
 */
@Repository
public class VisitsRepository {

    private static final String FIGURES = """
            SELECT r.id, r.title, r.created_at, r.hidden_at, a.id AS author_id, a.username,
                   COALESCE(v.visits, 0) AS visits, COALESCE(v.previous_visits, 0) AS previous_visits,
                   COALESCE(v.total_visits, 0) AS total_visits
            FROM recipes r
            JOIN users a ON a.id = r.author_id
            LEFT JOIN (SELECT recipe_id, SUM(visits) AS total_visits,
                              SUM(visits) FILTER (WHERE day BETWEEN :from AND :to) AS visits,
                              SUM(visits) FILTER (WHERE day BETWEEN :previousFrom AND :previousTo) AS previous_visits
                       FROM recipe_visits GROUP BY recipe_id) v ON v.recipe_id = r.id
            """;

    private static final String BY_TITLE_OR_AUTHOR = """
            WHERE (CAST(:titleOrAuthor AS text) IS NULL
                   OR POSITION(LOWER(CAST(:titleOrAuthor AS text)) IN LOWER(r.title)) > 0
                   OR POSITION(LOWER(CAST(:titleOrAuthor AS text)) IN LOWER(a.username)) > 0)
            """;

    private final JdbcClient jdbc;

    public VisitsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void addSiteVisit(LocalDate day) {
        jdbc.sql("""
                INSERT INTO site_visits (day, visits) VALUES (:day, 1)
                ON CONFLICT (day) DO UPDATE SET visits = site_visits.visits + 1
                """).param("day", day).update();
    }

    /** Adds nothing to a hidden recipe, which only its author still opens, nor to one deleted meanwhile. */
    public void addRecipeVisit(String recipeId, LocalDate day) {
        jdbc.sql("""
                INSERT INTO recipe_visits (recipe_id, day, visits)
                SELECT id, :day, 1 FROM recipes WHERE id = :recipeId AND hidden_at IS NULL
                ON CONFLICT (recipe_id, day) DO UPDATE SET visits = recipe_visits.visits + 1
                """).param("day", day).param("recipeId", recipeId).update();
    }

    /** @return how many daily totals were deleted */
    public int deleteBefore(LocalDate day) {
        return jdbc.sql("DELETE FROM site_visits WHERE day < :day").param("day", day).update()
                + jdbc.sql("DELETE FROM recipe_visits WHERE day < :day").param("day", day).update();
    }

    /** The first day with a visit, or empty if nobody was ever counted. */
    public Optional<LocalDate> findFirstDay() {
        return jdbc.sql("SELECT day FROM site_visits ORDER BY day LIMIT 1").query(LocalDate.class).optional();
    }

    /** The visits of the site over the period and the one before it, by day. A day without any is absent. */
    public Map<LocalDate, Long> findSiteVisits(ComparedPeriod period) {
        return byDay(jdbc.sql("SELECT day, visits FROM site_visits WHERE day BETWEEN :from AND :to")
                .param("from", period.previousFrom()).param("to", period.to()));
    }

    /** {@link #findSiteVisits}, for one recipe. */
    public Map<LocalDate, Long> findRecipeVisits(String recipeId, ComparedPeriod period) {
        return byDay(jdbc.sql("""
                SELECT day, visits FROM recipe_visits WHERE recipe_id = :recipeId AND day BETWEEN :from AND :to
                """)
                .param("recipeId", recipeId).param("from", period.previousFrom()).param("to", period.to()));
    }

    /** Every recipe with its figures, never visited ones included. */
    public Page<RecipeVisitsResponse> findFigures(ComparedPeriod period, String titleOrAuthor, VisitSortField sortBy,
                                                  Sort.Direction direction, Pageable pageable) {
        // Two enums, so nothing a caller wrote reaches the statement. The id settles ties: no page repeats a line.
        String order = "ORDER BY %s %s, r.title, r.id LIMIT :size OFFSET :offset"
                .formatted(sortBy.column(), direction.name());
        List<RecipeVisitsResponse> rows = figures(FIGURES + BY_TITLE_OR_AUTHOR + order, period)
                .param("titleOrAuthor", titleOrAuthor)
                .param("size", pageable.getPageSize()).param("offset", pageable.getOffset())
                .query(VisitsRepository::toFigures).list();
        long total = jdbc.sql("SELECT COUNT(*) FROM recipes r JOIN users a ON a.id = r.author_id "
                + BY_TITLE_OR_AUTHOR).param("titleOrAuthor", titleOrAuthor).query(Long.class).single();
        return new PageImpl<>(rows, pageable, total);
    }

    public Optional<RecipeVisitsResponse> findFiguresOf(String recipeId, ComparedPeriod period) {
        return figures(FIGURES + "WHERE r.id = :recipeId", period).param("recipeId", recipeId)
                .query(VisitsRepository::toFigures).optional();
    }

    /** How many recipes had more visits than this over the period. */
    public long countRecipesAbove(long visits, ComparedPeriod period) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM (SELECT recipe_id FROM recipe_visits WHERE day BETWEEN :from AND :to
                                      GROUP BY recipe_id HAVING SUM(visits) > :visits) above
                """)
                .param("from", period.from()).param("to", period.to()).param("visits", visits)
                .query(Long.class).single();
    }

    private JdbcClient.StatementSpec figures(String sql, ComparedPeriod period) {
        return jdbc.sql(sql).param("from", period.from()).param("to", period.to())
                .param("previousFrom", period.previousFrom()).param("previousTo", period.previousTo());
    }

    private static Map<LocalDate, Long> byDay(JdbcClient.StatementSpec statement) {
        Map<LocalDate, Long> visits = new HashMap<>();
        statement.query((ResultSet row) -> {
            visits.put(row.getObject("day", LocalDate.class), row.getLong("visits"));
        });
        return visits;
    }

    private static RecipeVisitsResponse toFigures(ResultSet row, int index) throws SQLException {
        return new RecipeVisitsResponse(row.getString("id"), row.getString("title"),
                new RecipeAuthorResponse(row.getString("author_id"), row.getString("username")),
                instant(row, "created_at"), instant(row, "hidden_at"),
                row.getLong("visits"), row.getLong("previous_visits"), row.getLong("total_visits"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        OffsetDateTime value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
