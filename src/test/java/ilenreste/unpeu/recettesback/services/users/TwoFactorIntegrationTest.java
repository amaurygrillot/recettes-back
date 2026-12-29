package ilenreste.unpeu.recettesback.services.users;

import com.jayway.jsonpath.JsonPath;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.users.AdminSessionsRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.support.MovableClock;
import ilenreste.unpeu.recettesback.support.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static ilenreste.unpeu.recettesback.support.HttpTestSupport.idOf;
import static ilenreste.unpeu.recettesback.support.HttpTestSupport.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

/**
 * The second factor through the real security chain, database and transactions: setting it up, logging in with it, the
 * administration that closes, the dangerous actions. See docs/two-factor.md.
 * <p>
 * A context of its own, with a small pool: the mail is mocked, because activating sends one, and the clock is moved by
 * hand, because a code works once per thirty seconds.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=6")
@AutoConfigureTestRestTemplate
class TwoFactorIntegrationTest {

    private static final MovableClock CLOCK = new MovableClock();
    private static final String TWO_FACTOR = "/users/two-factor";
    private static final String JOURNAL = "/admin/actions";

    @TestBean
    private Clock clock;
    @MockitoBean
    private MailService mailService;
    @MockitoSpyBean
    private TwoFactorPolicy policy;

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private RolesRepository rolesRepository;
    @Autowired
    private UserRolesRepository userRolesRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private RecipesRepository recipesRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AdminSpace adminSpace;
    @Autowired
    private AdminSessionsRepository adminSessionsRepository;

    private final String categoryId = UUID.randomUUID().toString();
    private TestAccount admin;
    private TestAccount member;

    static Clock clock() {
        return CLOCK;
    }

    /** What the member has in their pocket. */
    private record Phone(byte[] secret, List<String> recoveryCodes, String token) {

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
    void setUp() {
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
    void tearDown() {
        jdbcTemplate.update("delete from recipe_categories where category_id = ?", categoryId);
        jdbcTemplate.queryForList("select id from recipes where author_id in (?, ?)", String.class, admin.id(),
                member.id()).forEach(recipesRepository::deleteById);
        jdbcTemplate.update("delete from categories where id = ?", categoryId);
        jdbcTemplate.update("delete from ingredients where created_by_id in (?, ?)", admin.id(), member.id());
        admin.close();
        member.close();
    }

    // ------------------------------------------------------------------------------------------------- setting it up

    @Test
    void aMemberSetsItUp_andNothingIsActiveBeforeTheLastStep() {
        String token = login(member);
        String started = ok(post(TWO_FACTOR + "/setup", password(), token));
        byte[] secret = Base32.decode(JsonPath.read(started, "$.secret"));
        assertThat(secret).hasSize(20);
        assertThat(JsonPath.<String>read(started, "$.otpauthUri"))
                .isEqualTo("otpauth://totp/Mijotine:%s?secret=%s&issuer=Mijotine&algorithm=SHA1&digits=6&period=30"
                        .formatted(member.username(), Base32.encode(secret)));

        Phone phone = new Phone(secret, List.of(), token);
        String setupToken = JsonPath.read(started, "$.setupToken");
        refused(post(TWO_FACTOR + "/setup/completion", json("setupToken", setupToken), token), HttpStatus.CONFLICT,
                "two-factor-setup-expired");
        refused(post(TWO_FACTOR + "/setup/verification", json("setupToken", setupToken, "code", "abc"), token),
                HttpStatus.FORBIDDEN, "two-factor-code-invalid");
        ResponseEntity<String> verified = post(TWO_FACTOR + "/setup/verification",
                json("setupToken", setupToken, "code", phone.currentCode()), token);
        assertThat(verified.getHeaders().getCacheControl()).isEqualTo("no-store");
        List<String> codes = JsonPath.read(ok(verified), "$.recoveryCodes");
        assertThat(codes).hasSize(10).doesNotHaveDuplicates()
                .allMatch(code -> code.matches("[a-z2-9]{4}-[a-z2-9]{4}"));

        assertThat(ok(get(TWO_FACTOR, token))).contains("\"active\":false");
        assertThat(login(member)).isNotBlank();

        String verifiedToken = JsonPath.read(verified.getBody(), "$.setupToken");
        String fresh = JsonPath.read(ok(post(TWO_FACTOR + "/setup/completion", json("setupToken", verifiedToken),
                token)), "$.accessToken");

        assertThat(ok(get(TWO_FACTOR, fresh))).contains("\"active\":true", "\"recoveryCodesLeft\":10",
                "\"mandatory\":false");
        assertThat(get(TWO_FACTOR, token).getStatusCode()).as("other devices stay logged in").isEqualTo(HttpStatus.OK);
        verify(mailService).sendAccountChangeNotice(any(), eq(Set.of(AccountChange.TWO_FACTOR_ENABLED)));
        // Once only, and the database holds neither the secret nor a code as they are.
        refused(post(TWO_FACTOR + "/setup/completion", json("setupToken", verifiedToken), token), HttpStatus.CONFLICT,
                "two-factor-setup-expired");
        assertThat(jdbcTemplate.queryForObject("select encrypted_secret from two_factor where user_id = ?",
                String.class, member.id())).doesNotContain(Base32.encode(secret));
        assertThat(jdbcTemplate.queryForList("select code_hash from two_factor_recovery_codes where user_id = ?",
                String.class, member.id())).hasSize(10).noneMatch(codes::contains);
    }

    @Test
    void settingItUp_needsThePassword_andASetupOfOnesOwn_thatIsNotTooOld() {
        String token = login(member);
        assertThat(post(TWO_FACTOR + "/setup", "{}", token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(TWO_FACTOR + "/setup", json("currentPassword", "wrong"), token).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        String started = ok(post(TWO_FACTOR + "/setup", password(), token));
        Phone phone = new Phone(Base32.decode(JsonPath.read(started, "$.secret")), List.of(), token);
        String setupToken = JsonPath.read(started, "$.setupToken");

        refused(post(TWO_FACTOR + "/setup/verification", json("setupToken", setupToken, "code", phone.currentCode()),
                login(admin)), HttpStatus.CONFLICT, "two-factor-setup-expired");
        CLOCK.advanceBy(Duration.ofMinutes(15));
        refused(post(TWO_FACTOR + "/setup/verification", json("setupToken", setupToken, "code", phone.currentCode()),
                token), HttpStatus.CONFLICT, "two-factor-setup-expired");
    }

    @Test
    void changingPhone_needsACode_andTheOldPhoneWorksUntilTheEnd() {
        Phone old = protect(member);
        refused(post(TWO_FACTOR + "/setup", password(), old.token()), HttpStatus.FORBIDDEN, "two-factor-code-invalid");

        Phone replacement = setUp(old.token(), json("code", old.nextCode()));

        assertThat(loginWith(member, replacement.nextCode()).getStatusCode()).isEqualTo(HttpStatus.OK);
        refused(loginWith(member, old.nextCode()), HttpStatus.UNAUTHORIZED, "two-factor-code-invalid");
        refused(loginWith(member, old.recoveryCodes().getFirst()), HttpStatus.UNAUTHORIZED, "two-factor-code-invalid");
        verify(mailService).sendAccountChangeNotice(any(), eq(Set.of(AccountChange.TWO_FACTOR_PHONE)));
    }

    // --------------------------------------------------------------------------------------------------- logging in

    @Test
    void loggingIn_takesThePasswordThenACode_thatWorksOnce() {
        Phone phone = protect(member);

        String challenge = challenge(member);
        assertThat(get(TWO_FACTOR, challenge).getStatusCode()).as("not a login").isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(post(TWO_FACTOR + "/setup", "{}", challenge).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        String code = phone.nextCode();
        assertThat(get(TWO_FACTOR, ok(loginWith(member, code))).getStatusCode()).isEqualTo(HttpStatus.OK);
        refused(loginWith(member, code), HttpStatus.UNAUTHORIZED, "two-factor-code-invalid");

        // A login token does not prove the password.
        refused(post("/auth/login/code", json("twoFactorToken", phone.token(), "code", phone.nextCode()), null),
                HttpStatus.UNAUTHORIZED, "two-factor-login-expired");
        refused(post("/auth/login/code", json("twoFactorToken", "x.y.z", "code", phone.nextCode()), null),
                HttpStatus.UNAUTHORIZED, "two-factor-login-expired");
    }

    @Test
    void theSameCodeSentTwiceAtOnce_opensOneSession() throws Exception {
        Phone phone = protect(member);
        String body = json("twoFactorToken", challenge(member), "code", phone.nextCode());
        Callable<HttpStatus> attempt = () -> (HttpStatus) post("/auth/login/code", body, null).getStatusCode();
        List<HttpStatus> answers = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
            for (var answer : threads.invokeAll(List.of(attempt, attempt, attempt, attempt))) {
                answers.add(answer.get());
            }
        }

        assertThat(answers).containsOnlyOnce(HttpStatus.OK).contains(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aRecoveryCode_worksOnce_withoutItsDashToo() {
        Phone phone = protect(member);
        String code = phone.recoveryCodes().getFirst();

        String token = ok(loginWith(member, code.replace("-", "").toUpperCase()));

        assertThat(ok(get(TWO_FACTOR, token))).contains("\"recoveryCodesLeft\":9");
        refused(loginWith(member, code), HttpStatus.UNAUTHORIZED, "two-factor-code-invalid");
    }

    @Test
    void afterFiveWrongCodes_evenTheRightOneWaits() {
        Phone phone = protect(member);
        for (int attempt = 0; attempt < 5; attempt++) {
            refused(loginWith(member, "abcdef"), HttpStatus.UNAUTHORIZED, "two-factor-code-invalid");
        }

        ResponseEntity<String> waiting = loginWith(member, phone.nextCode());
        assertThat(waiting.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(waiting.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotNull();

        CLOCK.advanceBy(Duration.ofMinutes(5));
        assertThat(loginWith(member, phone.nextCode()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aNewPassword_keepsTheSecondFactor_andAFirstStepAlreadyDoneIsLost() {
        Phone phone = protect(member);
        String challenge = challenge(member);
        UserEntity user = usersRepository.findById(member.id()).orElseThrow();
        user.revokeTokens(); // what a password change does
        usersRepository.save(user);

        refused(post("/auth/login/code", json("twoFactorToken", challenge, "code", phone.nextCode()), null),
                HttpStatus.UNAUTHORIZED, "two-factor-login-expired");
        assertThat(challenge(member)).isNotBlank();
    }

    // ------------------------------------------------------------------------------------------------- managing it

    @Test
    void renewingTheRecoveryCodes_cancelsTheOldOnes() {
        Phone phone = protect(member);
        refused(post(TWO_FACTOR + "/recovery-codes", json("code", "000"), phone.token()), HttpStatus.FORBIDDEN,
                "two-factor-code-invalid");

        List<String> renewed = JsonPath.read(ok(post(TWO_FACTOR + "/recovery-codes", json("code", phone.nextCode()),
                phone.token())), "$.recoveryCodes");

        assertThat(renewed).hasSize(10).doesNotContainAnyElementsOf(phone.recoveryCodes());
        refused(loginWith(member, phone.recoveryCodes().getFirst()), HttpStatus.UNAUTHORIZED,
                "two-factor-code-invalid");
        assertThat(loginWith(member, renewed.getFirst()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aMemberTurnsItOff_withACode_anAdministratorCannot() {
        Phone phone = protect(member);
        String token = phone.token();
        assertThat(post(TWO_FACTOR + "/disable", json("code", phone.recoveryCodes().getFirst()), token).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(login(member)).as("the password is enough again").isNotBlank();
        assertThat(ok(get(TWO_FACTOR, token))).contains("\"active\":false", "\"recoveryCodesLeft\":0");
        verify(mailService).sendAccountChangeNotice(any(), eq(Set.of(AccountChange.TWO_FACTOR_DISABLED)));
        refused(post(TWO_FACTOR + "/disable", json("code", phone.nextCode()), token), HttpStatus.CONFLICT,
                "two-factor-not-active");

        Phone adminsPhone = protect(admin);
        refused(post(TWO_FACTOR + "/disable", json("code", adminsPhone.nextCode()), adminsPhone.token()),
                HttpStatus.CONFLICT, "two-factor-mandatory");
        assertThat(ok(get(TWO_FACTOR, adminsPhone.token()))).contains("\"mandatory\":true");
    }

    // --------------------------------------------------------------------------------------------- the administration

    @Test
    void theAdministration_closesAfterFifteenIdleMinutes_andACodeReopensIt() {
        String before = login(admin);
        assertThat(get(JOURNAL, before).getStatusCode()).as("no second factor yet").isEqualTo(HttpStatus.OK);
        Phone phone = protect(admin);
        refused(get(JOURNAL, before), HttpStatus.FORBIDDEN, "admin-session-closed");

        String token = phone.token();
        assertThat(get(JOURNAL, token).getStatusCode()).isEqualTo(HttpStatus.OK);
        CLOCK.advanceBy(Duration.ofMinutes(14));
        assertThat(get(JOURNAL, token).getStatusCode()).as("prolonged by use").isEqualTo(HttpStatus.OK);
        CLOCK.advanceBy(Duration.ofMinutes(14));
        assertThat(get(JOURNAL, token).getStatusCode()).isEqualTo(HttpStatus.OK);
        CLOCK.advanceBy(Duration.ofMinutes(15));
        refused(get(JOURNAL, token), HttpStatus.FORBIDDEN, "admin-session-closed");
        refused(post("/tags", json("name", unique("tag")), token), HttpStatus.FORBIDDEN, "admin-session-closed");
        assertThat(get(TWO_FACTOR, token).getStatusCode()).as("still logged in").isEqualTo(HttpStatus.OK);

        refused(post("/admin/session", json("code", phone.recoveryCodes().getFirst()), token), HttpStatus.FORBIDDEN,
                "two-factor-code-invalid");
        assertThat(post("/admin/session", json("code", phone.nextCode()), token).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(ok(get(JOURNAL + "?actorId=" + admin.id(), token))).contains("ADMIN_SPACE_CODE_REFUSED");
        refused(get(JOURNAL, before), HttpStatus.FORBIDDEN, "admin-session-closed");
    }

    @Test
    void theAdministration_isNotForMembers_andHasNothingToOpenWithoutASecondFactor() {
        assertThat(post("/admin/session", json("code", "123456"), login(member)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        refused(post("/admin/session", json("code", "123456"), login(admin)), HttpStatus.CONFLICT,
                "two-factor-not-active");
    }

    @Test
    void anAdministratorsRefusedLoginCode_isJournaled_aMembersIsNot() {
        Phone phone = protect(admin);
        protect(member);
        loginWith(admin, "000");
        loginWith(member, "000");

        assertThat(ok(get(JOURNAL + "?type=LOGIN_CODE_REFUSED&actorId=" + admin.id(), phone.token())))
                .contains("\"totalElements\":1");
        assertThat(ok(get(JOURNAL + "?type=LOGIN_CODE_REFUSED&actorId=" + member.id(), phone.token())))
                .contains("\"totalElements\":0");
    }

    @Test
    void theClosedAdministrations_arePurged() {
        Phone phone = protect(admin);
        CLOCK.advanceBy(Duration.ofMinutes(14));
        adminSpace.purgeClosed();
        assertThat(get(JOURNAL, phone.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

        CLOCK.advanceBy(Duration.ofMinutes(15));
        assertThat(adminSpace.purgeClosed()).isPositive();
        assertThat(adminSessionsRepository.count()).isZero();
    }

    // ----------------------------------------------------------------------------------------------- once mandatory

    @Test
    void onceMandatory_anAdministratorSetsItUpToLogIn_andAMemberIsNotAsked() {
        String loggedInBefore = login(admin);
        doReturn(true).when(policy).isRequiredForAdmins();

        assertThat(login(member)).isNotBlank();
        refused(get(JOURNAL, loggedInBefore), HttpStatus.FORBIDDEN, "two-factor-setup-required");
        refused(post("/admin/session", json("code", "123456"), loggedInBefore), HttpStatus.FORBIDDEN,
                "two-factor-setup-required");

        ResponseEntity<String> toSetUp = passwordStep(admin);
        refused(toSetUp, HttpStatus.FORBIDDEN, "two-factor-setup-required");
        String limited = JsonPath.read(toSetUp.getBody(), "$.twoFactorToken");
        for (String path : List.of(JOURNAL, "/lists", TWO_FACTOR, "/recipes")) {
            assertThat(get(path, limited).getStatusCode()).as(path).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        refused(post("/auth/login/code", json("twoFactorToken", limited, "code", "123456"), null),
                HttpStatus.UNAUTHORIZED, "two-factor-login-expired");

        Phone phone = setUp(limited, "{}");

        assertThat(get(JOURNAL, phone.token()).getStatusCode()).isEqualTo(HttpStatus.OK);
        // The limited token opens nothing more: with a second factor active, a setup takes a code.
        refused(post(TWO_FACTOR + "/setup", "{}", limited), HttpStatus.FORBIDDEN, "two-factor-code-invalid");
    }

    // --------------------------------------------------------------------------------------------- dangerous actions

    @Test
    void somebodyElsesRecipe_takesAFreshCode_onesOwnDoesNot() {
        String theirs = recipeOf(member);
        String own = recipeOf(admin);
        Phone phone = protect(admin);
        String token = phone.token();
        CLOCK.advanceBy(Duration.ofMinutes(20)); // the administration being closed changes nothing here

        assertThat(rename(own, token, null).getStatusCode()).isEqualTo(HttpStatus.OK);
        refused(rename(theirs, token, null), HttpStatus.FORBIDDEN, "two-factor-code-required");
        refused(rename(theirs, token, "000"), HttpStatus.FORBIDDEN, "two-factor-code-invalid");
        refused(rename(theirs, token, phone.recoveryCodes().getFirst()), HttpStatus.FORBIDDEN,
                "two-factor-code-invalid");
        String code = phone.nextCode();
        assertThat(rename(theirs, token, code).getStatusCode()).isEqualTo(HttpStatus.OK);
        refused(exchange(HttpMethod.DELETE, "/recipes/" + theirs, null, token, code), HttpStatus.FORBIDDEN,
                "two-factor-code-invalid");
        assertThat(exchange(HttpMethod.DELETE, "/recipes/" + theirs, null, token, phone.nextCode()).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        post("/admin/session", json("code", phone.nextCode()), token);
        List<String> lines = JsonPath.read(ok(get(JOURNAL + "?actorId=" + admin.id(), token)), "$.content[*].outcome");
        // The missing code is not a line: nothing was attempted yet.
        // In any order: the clock stands still between two codes, so some lines share their instant.
        assertThat(lines).containsExactlyInAnyOrder("SUCCESS", "SUCCESS", "FAILURE", "FAILURE", "FAILURE");
    }

    @Test
    void aCodeIsSpent_evenWhenTheActionThenFails() {
        String theirs = recipeOf(member);
        Phone phone = protect(admin);
        String code = phone.nextCode();
        String unknownCategory = "{\"categoryIds\": [\"no-such-category\"]}";

        assertThat(exchange(HttpMethod.PUT, "/recipes/" + theirs, unknownCategory, phone.token(), code).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        refused(rename(theirs, phone.token(), code), HttpStatus.FORBIDDEN, "two-factor-code-invalid");
    }

    // ------------------------------------------------------------------------------------------------------ helpers

    /** Logs in and sets a phone up, from the account page. */
    private Phone protect(TestAccount account) {
        return setUp(login(account), password());
    }

    private Phone setUp(String token, String proof) {
        String started = ok(post(TWO_FACTOR + "/setup", proof, token));
        Phone phone = new Phone(Base32.decode(JsonPath.read(started, "$.secret")), List.of(), token);
        String verified = ok(post(TWO_FACTOR + "/setup/verification",
                json("setupToken", JsonPath.read(started, "$.setupToken"), "code", phone.currentCode()), token));
        String completed = ok(post(TWO_FACTOR + "/setup/completion",
                json("setupToken", JsonPath.read(verified, "$.setupToken")), token));
        return new Phone(phone.secret(), JsonPath.read(verified, "$.recoveryCodes"),
                JsonPath.read(completed, "$.accessToken"));
    }

    private String login(TestAccount account) {
        return ok(passwordStep(account));
    }

    private ResponseEntity<String> passwordStep(TestAccount account) {
        return post("/auth/login", json("username", account.username(), "password", TestAccount.PASSWORD), null);
    }

    private String challenge(TestAccount account) {
        ResponseEntity<String> answer = passwordStep(account);
        refused(answer, HttpStatus.FORBIDDEN, "two-factor-required");
        return JsonPath.read(answer.getBody(), "$.twoFactorToken");
    }

    private ResponseEntity<String> loginWith(TestAccount account, String code) {
        return post("/auth/login/code", json("twoFactorToken", challenge(account), "code", code), null);
    }

    private String recipeOf(TestAccount author) {
        String token = login(author);
        String ingredient = idOf(post("/ingredients", json("name", unique("sel")), token).getBody());
        return idOf(post("/recipes", """
                {"title": "Tarte", "categoryIds": ["%s"],
                 "ingredientGroups": [{"ingredients": [{"ingredientId": "%s", "quantity": 1}]}],
                 "steps": [{"instruction": "Mélanger"}]}
                """.formatted(categoryId, ingredient), token).getBody());
    }

    private ResponseEntity<String> rename(String recipeId, String token, String code) {
        return exchange(HttpMethod.PUT, "/recipes/" + recipeId, json("title", "Tarte corrigée"), token, code);
    }

    private static String password() {
        return json("currentPassword", TestAccount.PASSWORD);
    }

    /** {@code json("a", "1", "b", "2")} is {@code {"a": "1", "b": "2"}}. */
    private static String json(String... fields) {
        List<String> pairs = new ArrayList<>();
        for (int i = 0; i < fields.length; i += 2) {
            pairs.add("\"%s\": \"%s\"".formatted(fields[i], fields[i + 1]));
        }
        return "{" + String.join(", ", pairs) + "}";
    }

    private static String ok(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private static void refused(ResponseEntity<String> response, HttpStatus status, String type) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(JsonPath.<String>read(response.getBody(), "$.type")).isEqualTo("urn:recettes:problem:" + type);
    }

    private ResponseEntity<String> get(String path, String token) {
        return exchange(HttpMethod.GET, path, null, token, null);
    }

    private ResponseEntity<String> post(String path, String body, String token) {
        return exchange(HttpMethod.POST, path, body, token, null);
    }

    private ResponseEntity<String> exchange(HttpMethod method, String path, String body, String token, String code) {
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
