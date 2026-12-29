package ilenreste.unpeu.recettesback.services.users;

import com.jayway.jsonpath.JsonPath;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.users.AdminSessionsRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.support.MovableClock;
import ilenreste.unpeu.recettesback.support.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static ilenreste.unpeu.recettesback.support.HttpTestSupport.unique;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two accounts, an administrator and a member, and what it takes to use a second factor over HTTP: a phone, a clock to
 * move from one code to the next, and the requests.
 * <p>
 * One context for the classes that extend it, with a small pool of its own: the mail is mocked, because activating
 * sends one, and the clock is moved by hand, because a code works once per thirty seconds.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=6")
@AutoConfigureTestRestTemplate
abstract class TwoFactorHttpSupport {

    protected static final MovableClock CLOCK = new MovableClock();
    protected static final String TWO_FACTOR = "/users/two-factor";
    protected static final String JOURNAL = "/admin/actions";

    @TestBean
    protected Clock clock;
    @MockitoBean
    protected MailService mailService;
    @MockitoSpyBean
    protected TwoFactorPolicy policy;

    @Autowired
    protected TestRestTemplate restTemplate;
    @Autowired
    protected UsersRepository usersRepository;
    @Autowired
    protected RolesRepository rolesRepository;
    @Autowired
    protected UserRolesRepository userRolesRepository;
    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected RecipesRepository recipesRepository;
    @Autowired
    protected JdbcTemplate jdbcTemplate;
    @Autowired
    protected AdminSpace adminSpace;
    @Autowired
    protected AdminSessionsRepository adminSessionsRepository;

    protected final String categoryId = UUID.randomUUID().toString();
    protected TestAccount admin;
    protected TestAccount member;

    static Clock clock() {
        return CLOCK;
    }

    /** What the member has in their pocket. */
    protected record Phone(byte[] secret, List<String> recoveryCodes, String token) {

        /** A code never given before: time moves to the next one. */
        String nextCode() {
            CLOCK.advanceBy(Duration.ofSeconds(TotpCodes.PERIOD_SECONDS));
            return currentCode();
        }

        String currentCode() {
            return TotpCodes.codeAt(secret, CLOCK.instant().getEpochSecond() / TotpCodes.PERIOD_SECONDS);
        }
    }

    @BeforeEach
    void createAccounts() {
        // The JwtDecoder reads the real time, so the tests start from it.
        CLOCK.advanceBy(Duration.between(CLOCK.instant(), Instant.now()));
        admin = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder,
                "USER", "ADMIN");
        member = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
        String name = unique("two-factor");
        jdbcTemplate.update("""
                insert into categories (id, name, normalized_name, category_type, created_at, updated_at)
                values (?, ?, ?, 'MAIN', now(), now())""", categoryId, name, name);
    }

    @AfterEach
    void deleteAccounts() {
        jdbcTemplate.update("delete from recipe_categories where category_id = ?", categoryId);
        jdbcTemplate.queryForList("select id from recipes where author_id in (?, ?)", String.class, admin.id(),
                member.id()).forEach(recipesRepository::deleteById);
        jdbcTemplate.update("delete from categories where id = ?", categoryId);
        jdbcTemplate.update("delete from ingredients where created_by_id in (?, ?)", admin.id(), member.id());
        jdbcTemplate.update("delete from recipe_lists where owner_id in (?, ?)", admin.id(), member.id());
        admin.close();
        member.close();
    }

    // ------------------------------------------------------------------------------------------------------ helpers

    /** One more account, closed by the test. */
    protected TestAccount account(String... roles) {
        return TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, roles);
    }

    /** Logs in and sets a phone up, from the account page. */
    protected Phone protect(TestAccount account) {
        return setUp(login(account), password());
    }

    protected Phone setUp(String token, String proof) {
        String started = ok(post(TWO_FACTOR + "/setup", proof, token));
        Phone phone = new Phone(Base32.decode(JsonPath.read(started, "$.secret")), List.of(), token);
        String verified = ok(post(TWO_FACTOR + "/setup/verification",
                json("setupToken", JsonPath.read(started, "$.setupToken"), "code", phone.currentCode()), token));
        String completed = ok(post(TWO_FACTOR + "/setup/completion",
                json("setupToken", JsonPath.read(verified, "$.setupToken")), token));
        return new Phone(phone.secret(), JsonPath.read(verified, "$.recoveryCodes"),
                JsonPath.read(completed, "$.accessToken"));
    }

    protected String login(TestAccount account) {
        return ok(passwordStep(account));
    }

    protected ResponseEntity<String> passwordStep(TestAccount account) {
        return post("/auth/login", json("username", account.username(), "password", TestAccount.PASSWORD), null);
    }

    protected String challenge(TestAccount account) {
        ResponseEntity<String> answer = passwordStep(account);
        refused(answer, HttpStatus.FORBIDDEN, "two-factor-required");
        return JsonPath.read(answer.getBody(), "$.twoFactorToken");
    }

    protected ResponseEntity<String> loginWith(TestAccount account, String code) {
        return post("/auth/login/code", json("twoFactorToken", challenge(account), "code", code), null);
    }

    protected static String password() {
        return json("currentPassword", TestAccount.PASSWORD);
    }

    /** {@code json("a", "1", "b", "2")} is {@code {"a": "1", "b": "2"}}. */
    protected static String json(String... fields) {
        List<String> pairs = new ArrayList<>();
        for (int i = 0; i < fields.length; i += 2) {
            pairs.add("\"%s\": \"%s\"".formatted(fields[i], fields[i + 1]));
        }
        return "{" + String.join(", ", pairs) + "}";
    }

    protected static String ok(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    protected static void refused(ResponseEntity<String> response, HttpStatus status, String type) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(JsonPath.<String>read(response.getBody(), "$.type")).isEqualTo("urn:recettes:problem:" + type);
    }

    protected ResponseEntity<String> get(String path, String token) {
        return exchange(HttpMethod.GET, path, null, token, null);
    }

    protected ResponseEntity<String> post(String path, String body, String token) {
        return exchange(HttpMethod.POST, path, body, token, null);
    }

    protected ResponseEntity<String> exchange(HttpMethod method, String path, String body, String token, String code) {
        HttpHeaders headers = new HttpHeaders();
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (token != null) {
            headers.setBearerAuth(token);
        }
        if (code != null) {
            headers.set("X-Two-Factor-Code", code);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }
}
