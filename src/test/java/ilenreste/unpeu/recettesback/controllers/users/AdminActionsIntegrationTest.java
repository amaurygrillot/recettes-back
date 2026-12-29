package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.reference.CategoriesRepository;
import ilenreste.unpeu.recettesback.repositories.reference.CategoryRelationsRepository;
import ilenreste.unpeu.recettesback.repositories.reference.IngredientsRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.services.users.AdminActionService;
import ilenreste.unpeu.recettesback.support.TestAccount;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static ilenreste.unpeu.recettesback.support.HttpTestSupport.body;
import static ilenreste.unpeu.recettesback.support.HttpTestSupport.idOf;
import static ilenreste.unpeu.recettesback.support.HttpTestSupport.unique;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The journal of administrators' actions, through the real security filter chain and the real transactions: what the
 * administration does leaves a line, refused or not, and nothing a line says can be changed. See docs/admin-actions.md.
 * <p>
 * Every reading is narrowed to an administrator this test created, since the database may hold other lines.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class AdminActionsIntegrationTest {

    private static final String JOURNAL = "/admin/actions";

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private RolesRepository rolesRepository;
    @Autowired
    private UserRolesRepository userRolesRepository;
    @Autowired
    private RecipesRepository recipesRepository;
    @Autowired
    private CategoriesRepository categoriesRepository;
    @Autowired
    private CategoryRelationsRepository categoryRelationsRepository;
    @Autowired
    private IngredientsRepository ingredientsRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AdminActionService adminActionService;

    private TestAccount admin;
    private TestAccount member;
    private String adminToken;
    private String memberToken;

    @BeforeEach
    void setUp() {
        admin = account("USER", "ADMIN");
        member = account("USER");
        adminToken = admin.bearerToken(restTemplate);
        memberToken = member.bearerToken(restTemplate);
    }

    @AfterEach
    void tearDown() {
        // Only what a failed test left behind: each one deletes its own rows through the API.
        jdbcTemplate.queryForList("select id from recipes where author_id in (?, ?)", String.class, admin.id(),
                member.id()).forEach(recipesRepository::deleteById);
        jdbcTemplate.queryForList("select id from categories where created_by_id = ?", String.class, admin.id())
                .forEach(id -> {
                    categoryRelationsRepository.deleteById(id);
                    categoriesRepository.deleteById(id);
                });
        jdbcTemplate.queryForList("select id from ingredients where created_by_id in (?, ?)", String.class, admin.id(),
                member.id()).forEach(ingredientsRepository::deleteById);
        admin.close();
        member.close();
    }

    @Test
    void anApprovedAndARefusedRegistration_areJournaled_theRefusedOneWithoutItsName() {
        String approved = waitingAccount();
        String refused = waitingAccount();
        try {
            expect(HttpStatus.NO_CONTENT, HttpMethod.POST, "/admin/registrations/" + approved + "/approval");
            expect(HttpStatus.NO_CONTENT, HttpMethod.DELETE, "/admin/registrations/" + refused);

            List<Map<String, Object>> lines = journalOf(admin);
            assertThat(lines).hasSize(2);
            assertThat(lines.get(0)).containsEntry("type", "REGISTRATION_REJECTED")
                    .containsEntry("outcome", "SUCCESS").containsEntry("targetType", "MEMBER")
                    .containsEntry("targetId", refused).containsEntry("targetLabel", null);
            assertThat(lines.get(1)).containsEntry("type", "REGISTRATION_APPROVED")
                    .containsEntry("actorId", admin.id()).containsEntry("actorUsername", admin.username())
                    .containsEntry("targetLabel", "waiting-" + approved.substring(0, 8));
        } finally {
            usersRepository.deleteById(approved);
        }
    }

    @Test
    void aRefusedAction_isJournaledOnce_evenThoughEverythingElseIsRolledBack() {
        expect(HttpStatus.NOT_FOUND, HttpMethod.POST, "/admin/registrations/" + member.id() + "/approval");

        assertThat(journalOf(admin)).singleElement().satisfies(line -> assertThat(line)
                .containsEntry("type", "REGISTRATION_APPROVED").containsEntry("outcome", "FAILURE")
                .containsEntry("targetLabel", member.username()));
    }

    @Test
    void theSharedVocabulary_keepsItsNamesInTheJournal() {
        String name = unique("dessert");
        String id = idOf(call(HttpMethod.POST, "/categories", named(name), adminToken, HttpStatus.CREATED));
        call(HttpMethod.POST, "/categories", named(name), adminToken, HttpStatus.CONFLICT);
        String renamed = unique("gouter");
        call(HttpMethod.PUT, "/categories/" + id, named(renamed), adminToken, HttpStatus.OK);
        expect(HttpStatus.NO_CONTENT, HttpMethod.DELETE, "/categories/" + id);

        List<Map<String, Object>> lines = journalOf(admin);
        assertThat(lines).extracting(line -> line.get("type") + " " + line.get("outcome")).containsExactly(
                "CATEGORY_DELETED SUCCESS", "CATEGORY_UPDATED SUCCESS", "CATEGORY_CREATED FAILURE",
                "CATEGORY_CREATED SUCCESS");
        assertThat(lines).extracting(line -> line.get("targetLabel")).containsExactly(renamed, renamed, name, name);
        assertThat(lines).extracting(line -> line.get("targetId")).containsExactly(id, id, null, id);
    }

    @Test
    void somebodyElsesRecipe_isJournaled_andItsTitleLeavesWithIt() {
        String category = idOf(call(HttpMethod.POST, "/categories", named(unique("plat")), adminToken,
                HttpStatus.CREATED));
        String ingredient = idOf(call(HttpMethod.POST, "/ingredients", named(unique("sel")), memberToken,
                HttpStatus.CREATED));
        String theirs = createRecipe(category, ingredient, memberToken);
        String own = createRecipe(category, ingredient, adminToken);

        call(HttpMethod.PUT, "/recipes/" + own, "{\"title\": \"Ma tarte\"}", adminToken, HttpStatus.OK);
        call(HttpMethod.PUT, "/recipes/" + theirs, "{\"title\": \"Tarte de papi\"}", memberToken, HttpStatus.OK);
        call(HttpMethod.PUT, "/recipes/" + theirs, "{\"title\": \"Tarte corrigée\"}", adminToken, HttpStatus.OK);

        assertThat(journalOf(admin, "&type=RECIPE_UPDATED")).singleElement().satisfies(line -> assertThat(line)
                .containsEntry("targetId", theirs).containsEntry("targetLabel", "Tarte corrigée"));

        expect(HttpStatus.NO_CONTENT, HttpMethod.DELETE, "/recipes/" + own);
        expect(HttpStatus.NO_CONTENT, HttpMethod.DELETE, "/recipes/" + theirs);

        List<Map<String, Object>> lines = journalOf(admin);
        assertThat(lines).extracting(line -> line.get("type"))
                .containsExactly("RECIPE_DELETED", "RECIPE_UPDATED", "CATEGORY_CREATED");
        assertThat(lines.subList(0, 2)).allSatisfy(line -> assertThat(line).containsEntry("targetId", theirs)
                .containsEntry("targetLabel", null));
    }

    @Test
    void whenAnAdministratorsAccountGoes_theirLinesStay_withoutTheirName() {
        TestAccount gone = account("USER", "ADMIN");
        call(HttpMethod.POST, "/admin/registrations/nobody/approval", null, gone.bearerToken(restTemplate),
                HttpStatus.NOT_FOUND);
        gone.close();

        assertThat(journalOf(gone)).singleElement().satisfies(line -> assertThat(line)
                .containsEntry("actorId", gone.id()).containsEntry("actorUsername", null));
    }

    @Test
    void theLinesOfTheConsole_areNeverShown_andThePeriodFilters() {
        Instant now = Instant.now();
        insertLine("CONSOLE", now);
        insertLine("SITE", now.minus(Duration.ofDays(3)));
        insertLine("SITE", now);

        assertThat(journalOf(admin)).hasSize(2);
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Paris"));
        assertThat(journalOf(admin, "&from=" + today.minusDays(1))).hasSize(1);
        assertThat(journalOf(admin, "&to=" + today.minusDays(1))).hasSize(1);
        assertThat(journalOf(admin, "&from=" + today.minusDays(10) + "&to=" + today)).hasSize(2);
    }

    @Test
    void thePurge_deletesByAgeOnly() {
        Instant threshold = Instant.now().minus(Duration.ofDays(3650));
        insertLine("SITE", threshold.minusSeconds(1));
        insertLine("CONSOLE", threshold.minusSeconds(1));
        insertLine("SITE", threshold.plusSeconds(1));

        assertThat(adminActionService.purgeOlderThan(threshold)).isEqualTo(2);

        assertThat(journalOf(admin)).hasSize(1);
    }

    @Test
    void onlyAnAdministratorReadsIt_andNobodyChangesIt() {
        call(HttpMethod.GET, JOURNAL, null, null, HttpStatus.UNAUTHORIZED);
        call(HttpMethod.GET, JOURNAL, null, memberToken, HttpStatus.FORBIDDEN);
        for (HttpMethod method : List.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE)) {
            expect(HttpStatus.METHOD_NOT_ALLOWED, method, JOURNAL);
        }
    }

    @Test
    void aCriterionItDoesNotUnderstand_isABadRequest_andASortIsIgnored() {
        expect(HttpStatus.BAD_REQUEST, HttpMethod.GET, JOURNAL + "?type=NOPE");
        expect(HttpStatus.BAD_REQUEST, HttpMethod.GET, JOURNAL + "?from=yesterday");
        expect(HttpStatus.BAD_REQUEST, HttpMethod.GET, JOURNAL + "?from=2026-02-01&to=2026-01-01");
        expect(HttpStatus.OK, HttpMethod.GET, JOURNAL + "?sort=bogus");
    }

    private TestAccount account(String... roles) {
        return TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, roles);
    }

    /** An account nobody approved yet, in the database directly: registering is not what is tested here. */
    private String waitingAccount() {
        String id = UUID.randomUUID().toString();
        String username = "waiting-" + id.substring(0, 8);
        jdbcTemplate.update("""
                insert into users (id, username, email, password, enabled, created_at)
                values (?, ?, ?, 'hash', true, now())""", id, username, username + "@example.com");
        return id;
    }

    private void insertLine(String scope, Instant occurredAt) {
        jdbcTemplate.update("""
                insert into admin_actions (id, occurred_at, scope, action_type, outcome, actor_id)
                values (?, ?, ?, 'TAG_CREATED', 'SUCCESS', ?)""", UUID.randomUUID().toString(),
                Timestamp.from(occurredAt), scope, admin.id());
    }

    private String createRecipe(String category, String ingredient, String token) {
        return idOf(call(HttpMethod.POST, "/recipes", """
                {"title": "%s", "categoryIds": ["%s"],
                 "ingredientGroups": [{"ingredients": [{"ingredientId": "%s", "quantity": 1}]}],
                 "steps": [{"instruction": "Mélanger"}]}
                """.formatted(unique("Tarte"), category, ingredient), token, HttpStatus.CREATED));
    }

    private static String named(String name) {
        return "{\"name\": \"%s\"}".formatted(name);
    }

    private List<Map<String, Object>> journalOf(TestAccount actor) {
        return journalOf(actor, "");
    }

    /** What this administrator did, newest first, as {@link #admin} reads it. */
    private List<Map<String, Object>> journalOf(TestAccount actor, String criteria) {
        return JsonPath.read(call(HttpMethod.GET, JOURNAL + "?actorId=" + actor.id() + criteria, null, adminToken,
                HttpStatus.OK), "$.content");
    }

    private void expect(HttpStatus status, HttpMethod method, String path) {
        call(method, path, null, adminToken, status);
    }

    private String call(HttpMethod method, String path, String json, String token, HttpStatus expected) {
        ResponseEntity<String> response = restTemplate.exchange(path, method, body(json, token), String.class);
        assertThat(response.getStatusCode()).as("%s %s -> %s", method, path, response.getBody()).isEqualTo(expected);
        return response.getBody();
    }
}
