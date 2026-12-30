package ilenreste.unpeu.recettesback.controllers.recipes;

import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.models.recipes.requests.VisitSortField;
import ilenreste.unpeu.recettesback.repositories.recipes.VisitsRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Counting the visits and reading them, through the real security chain. See docs/visits.md. */
@TestPropertySource(properties = "app.visits.counting-enabled=true")
class StatisticsIntegrationTest extends RecipeListsHttpSupport {

    private static final String BROWSER = "Mozilla/5.0 (X11; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0";
    /** Days nobody else writes on, so that the figures of the site are exact. */
    private static final LocalDate OLD_DAY = LocalDate.of(2001, 3, 10);

    @Autowired
    private VisitsRepository visitsRepository;

    private final LocalDate today = LocalDate.now(TimeConfig.SITE_ZONE);
    private List<Integer> siteVisitsBefore;

    @BeforeEach
    void rememberToday() {
        siteVisitsBefore = jdbc.queryForList("select visits from site_visits where day = ?", Integer.class, today);
    }

    /** The figures of the recipes go with them; those of the site are put back. */
    @AfterEach
    void putBackTheSite() {
        jdbc.update("delete from site_visits where day = ? or day < '2002-01-01'", today);
        siteVisitsBefore.forEach(visits ->
                jdbc.update("insert into site_visits (day, visits) values (?, ?)", today, visits));
    }

    // -------------------------------------------------------------------------------------------------- counting

    @Test
    void onePerson_countsOnceADay_forTheSiteAndForEachRecipe() {
        String gratin = recipe(unique("Gratin"));
        String tarte = recipe(unique("Tarte"));
        String someone = address();

        visit("/recipes", someone, null);
        visit("/recipes/" + gratin, someone, null);
        visit("/recipes/" + gratin, someone, strangerToken);
        visit("/recipes/" + tarte, someone, null);
        visit("/recipes/" + gratin, address(), null);

        assertThat(siteVisitsToday()).isEqualTo(2);
        assertThat(visitsToday(gratin)).isEqualTo(2);
        assertThat(visitsToday(tarte)).isEqualTo(1);
    }

    @Test
    void administrators_robots_andFailedReads_doNotCount() {
        String recipe = recipe(unique("Gratin"));

        visit("/recipes/" + recipe, address(), adminToken);
        read("/recipes/" + recipe, address(), null, "Googlebot/2.1");
        assertThat(read("/recipes/" + UUID.randomUUID(), address(), null, BROWSER)).isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(siteVisitsToday()).isZero();
        assertThat(visitsToday(recipe)).isZero();
    }

    @Test
    void aHiddenRecipe_keepsItsFigures_andGetsNoNewOnes() {
        String recipe = recipe(unique("Gratin"));
        visit("/recipes/" + recipe, address(), null);
        put("/admin/recipes/" + recipe + "/hiding", null, adminToken);

        visit("/recipes/" + recipe, address(), ownerToken);

        assertThat(visitsToday(recipe)).isEqualTo(1);
        assertThat(ok("/admin/visits/recipes/" + recipe).path("recipe").path("hiddenAt").asString()).isNotBlank();
    }

    @Test
    void aDeletedRecipe_takesItsFiguresWithIt_notThoseOfTheSite() {
        String recipe = recipe(unique("Gratin"));
        visit("/recipes/" + recipe, address(), null);

        assertThat(delete("/recipes/" + recipe, ownerToken).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(jdbc.queryForObject("select count(*) from recipe_visits where recipe_id = ?", Integer.class, recipe))
                .isZero();
        assertThat(siteVisitsToday()).isEqualTo(1);
    }

    // --------------------------------------------------------------------------------------------------- reading

    @Test
    void theVisitsOfTheSite_byDay_comparedWithThePeriodBefore() {
        siteVisits(OLD_DAY, 5);
        siteVisits(OLD_DAY.plusDays(2), 3);
        siteVisits(OLD_DAY.minusDays(1), 4);
        siteVisits(OLD_DAY.minusDays(4), 100);

        JsonNode answer = ok("/admin/visits?from=2001-03-10&to=2001-03-12");

        assertThat(answer.path("period").path("previousFrom").asString()).isEqualTo("2001-03-07");
        assertThat(answer.path("period").path("previousTo").asString()).isEqualTo("2001-03-09");
        assertThat(answer.path("counting").path("enabled").asBoolean()).isTrue();
        assertThat(answer.path("counting").path("since").asString()).isEqualTo("2001-03-06");
        JsonNode visits = answer.path("visits");
        assertThat(visits.path("count").asInt()).isEqualTo(8);
        assertThat(visits.path("previousCount").asInt()).isEqualTo(4);
        assertThat(visits.path("daily").toString()).isEqualTo("[5,0,3]");
        assertThat(visits.path("previousDaily").toString()).isEqualTo("[0,0,4]");
    }

    @Test
    void theRecipes_areRanked_byAnyColumn_neverVisitedOnesIncluded() {
        String word = unique("Plat");
        String rising = recipe(word + " A");
        String falling = recipe(word + " B");
        String unseen = recipe(word + " C");
        recipeVisits(rising, today, 5);
        recipeVisits(rising, today.minusDays(40), 1);
        recipeVisits(falling, today.minusDays(3), 2);
        recipeVisits(falling, today.minusDays(35), 20);
        recipeVisits(falling, today.minusDays(300), 7);
        String search = "/admin/visits/recipes?titleOrAuthor=" + word;

        JsonNode page = ok(search);

        assertThat(page.path("totalElements").asInt()).isEqualTo(3);
        assertThat(idsOf(page)).containsExactly(rising, falling, unseen);
        JsonNode row = page.path("content").path(1);
        assertThat(row.path("visits").asInt()).isEqualTo(2);
        assertThat(row.path("previousVisits").asInt()).isEqualTo(20);
        assertThat(row.path("totalVisits").asInt()).isEqualTo(29);
        assertThat(row.path("author").path("username").asString()).isEqualTo(owner.username());

        assertThat(idsOf(ok(search + "&direction=ASC"))).containsExactly(unseen, falling, rising);
        assertThat(idsOf(ok(search + "&sortBy=CHANGE"))).containsExactly(rising, unseen, falling);
        assertThat(idsOf(ok(search + "&sortBy=TOTAL_VISITS"))).containsExactly(falling, rising, unseen);
        assertThat(idsOf(ok(search + "&sortBy=TITLE&size=2&page=1"))).containsExactly(rising);
        for (VisitSortField field : VisitSortField.values()) {
            assertThat(idsOf(ok(search + "&sortBy=" + field))).as(field.name()).hasSize(3);
        }
        assertThat(idsOf(ok("/admin/visits/recipes?titleOrAuthor=" + owner.username()))).hasSize(3);
        assertThat(status("/admin/visits/recipes?sortBy=PASSWORD")).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void oneRecipe_hasItsRankAndItsDays_andItsSheetTheLast30() {
        String first = recipe(unique("Gratin"));
        String second = recipe(unique("Soupe"));
        String period = "?from=2001-03-10&to=2001-03-11";
        recipeVisits(first, OLD_DAY, 9);
        recipeVisits(second, OLD_DAY, 3);
        recipeVisits(second, OLD_DAY.plusDays(1), 1);
        recipeVisits(second, today, 6);

        JsonNode answer = ok("/admin/visits/recipes/" + second + period);

        assertThat(answer.path("rank").asInt()).isEqualTo(2);
        assertThat(answer.path("recipeCount").asLong()).isEqualTo(recipesRepository.count());
        assertThat(answer.path("recipe").path("visits").asInt()).isEqualTo(4);
        assertThat(answer.path("recipe").path("totalVisits").asInt()).isEqualTo(10);
        assertThat(answer.path("visits").path("daily").toString()).isEqualTo("[3,1]");
        assertThat(ok("/admin/visits/recipes/" + first + period).path("rank").asInt()).isEqualTo(1);
        assertThat(ok("/admin/recipes/" + second).path("recentVisits").asInt()).isEqualTo(6);
        assertThat(status("/admin/visits/recipes/" + UUID.randomUUID())).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void theDashboard_countsWhatThereIs_andWhatCameDuringThePeriod() {
        JsonNode before = ok("/admin/dashboard");
        recipe(unique("Gratin"));
        String old = recipe(unique("Soupe"));
        jdbc.update("update recipes set created_at = '2001-03-10T23:30:00Z' where id = ?", old);
        createList(unique("Liste tres privee"), strangerToken);
        jdbc.update("update users set approved_at = null where id = ?", stranger.id());

        JsonNode after = ok("/admin/dashboard");

        assertThat(added(before, after, "recipes", "total")).isEqualTo(2);
        assertThat(added(before, after, "recipes", "added")).isEqualTo(1);
        assertThat(added(before, after, "lists", "total")).isEqualTo(1);
        assertThat(added(before, after, "members", "total")).as("one waits now").isEqualTo(-1);
        assertThat(after.path("pendingRegistrations").asInt() - before.path("pendingRegistrations").asInt())
                .isEqualTo(1);
        assertThat(after.path("createdRecipes").path("count").asInt()
                - before.path("createdRecipes").path("count").asInt()).isEqualTo(1);
        assertThat(after.toString()).doesNotContain("privee");

        assertThat(ok("/admin/dashboard?from=2001-03-10&to=2001-03-11").path("createdRecipes").path("daily").toString())
                .as("half past midnight in Paris").isEqualTo("[0,1]");
    }

    @Test
    void itIsForTheAdministratorsOnly_andOnlyForAPeriod() {
        for (String path : List.of("/admin/dashboard", "/admin/visits", "/admin/visits/recipes",
                "/admin/visits/recipes/" + recipe(unique("Gratin")))) {
            assertThat(get(path, null).getStatusCode()).as(path).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(get(path, ownerToken).getStatusCode()).as(path).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(status(path + "?from=2026-02-02&to=2026-02-01")).as(path).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(status(path + "?from=yesterday")).as(path).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }

    @Test
    void thePurge_deletesTheOldDaysOnly() {
        String recipe = recipe(unique("Gratin"));
        recipeVisits(recipe, OLD_DAY, 2);
        recipeVisits(recipe, OLD_DAY.plusDays(1), 3);
        siteVisits(OLD_DAY, 2);

        assertThat(visitsRepository.deleteBefore(OLD_DAY.plusDays(1))).isEqualTo(2);

        assertThat(jdbc.queryForObject("select sum(visits) from recipe_visits where recipe_id = ?", Integer.class,
                recipe)).isEqualTo(3);
    }

    // --------------------------------------------------------------------------------------------------- helpers

    private void visit(String path, String address, String token) {
        assertThat(read(path, address, token, BROWSER)).isEqualTo(HttpStatus.OK);
    }

    private HttpStatusCode read(String path, String address, String token, String userAgent) {
        return getBytes(path, token, "X-Forwarded-For", address, HttpHeaders.USER_AGENT, userAgent).getStatusCode();
    }

    /** Another one each time: the application remembers the addresses of the day from one test to the next. */
    private static String address() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "203.%d.%d.%d".formatted(random.nextInt(256), random.nextInt(256), random.nextInt(1, 255));
    }

    private int siteVisitsToday() {
        return jdbc.queryForObject("select coalesce(sum(visits), 0) from site_visits where day = ?", Integer.class,
                today) - siteVisitsBefore.stream().findFirst().orElse(0);
    }

    private int visitsToday(String recipe) {
        return ok("/admin/visits/recipes/" + recipe + "?from=" + today).path("visits").path("count").asInt();
    }

    private void siteVisits(LocalDate day, int visits) {
        jdbc.update("insert into site_visits (day, visits) values (?, ?)", day, visits);
    }

    private void recipeVisits(String recipe, LocalDate day, int visits) {
        jdbc.update("insert into recipe_visits (recipe_id, day, visits) values (?, ?, ?)", recipe, day, visits);
    }

    private static int added(JsonNode before, JsonNode after, String what, String field) {
        return after.path(what).path(field).asInt() - before.path(what).path(field).asInt();
    }

    private HttpStatusCode status(String path) {
        return get(path, adminToken).getStatusCode();
    }

    private JsonNode ok(String path) {
        ResponseEntity<String> response = get(path, adminToken);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return json(response);
    }

    private static List<String> idsOf(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.path("content").forEach(row -> ids.add(row.path("id").asString()));
        return ids;
    }
}
