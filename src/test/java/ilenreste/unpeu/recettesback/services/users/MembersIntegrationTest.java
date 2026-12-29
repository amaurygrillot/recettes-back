package ilenreste.unpeu.recettesback.services.users;

import com.jayway.jsonpath.JsonPath;
import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.models.users.requests.MemberSortField;
import ilenreste.unpeu.recettesback.support.TestAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

/** The members and what an administrator can do to an account, through the real security chain. See docs/members.md. */
class MembersIntegrationTest extends TwoFactorHttpSupport {

    private static final String MEMBERS = "/admin/members";

    // -------------------------------------------------------------------------------------------- the list, the sheet

    @Test
    void theList_findsPartOfAName_andSaysWhatTheyShare() {
        String token = login(admin);
        login(member);
        jdbcTemplate.update("update users set firstname = 'Odile', lastname = 'M_rtin' where id = ?", member.id());
        recipeOf(member);
        listOf(member);

        String byUsername = ok(get(MEMBERS + "?name=" + member.username().toUpperCase(), token));
        assertThat(JsonPath.<Integer>read(byUsername, "$.totalElements")).isEqualTo(1);
        assertThat(JsonPath.<String>read(byUsername, "$.content[0].id")).isEqualTo(member.id());
        assertThat(JsonPath.<Integer>read(byUsername, "$.content[0].recipeCount")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(byUsername, "$.content[0].listCount")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(byUsername, "$.content[0].admin")).isFalse();
        assertThat(JsonPath.<String>read(byUsername, "$.content[0].lastLoginOn"))
                .isEqualTo(LocalDate.ofInstant(CLOCK.instant(), TimeConfig.SITE_ZONE).toString());
        assertThat(byUsername).as("on the sheet only").doesNotContain("@example.com", "Odile");

        assertThat(ids(get(MEMBERS + "?size=100&name=m_rtin", token))).as("an underscore is a letter like another")
                .contains(member.id());
        assertThat(ids(get(MEMBERS + "?name=" + UUID.randomUUID(), token))).isEmpty();
    }

    @Test
    void theList_canKeepTheAdministratorsOnly_andNeverShowsAWaitingAccount() {
        String token = login(admin);
        assertThat(ids(get(MEMBERS + "?size=1000&adminsOnly=true", token))).contains(admin.id())
                .doesNotContain(member.id());

        jdbcTemplate.update("update users set approved_at = null where id = ?", member.id());
        assertThat(ids(get(MEMBERS + "?name=" + member.username(), token))).isEmpty();
        assertThat(get(sheet(member), token).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @ParameterizedTest
    @EnumSource(MemberSortField.class)
    void theList_isSortedByAnyColumn_bothWays(MemberSortField field) {
        String token = login(admin);
        for (String direction : List.of("ASC", "DESC")) {
            assertThat(ids(get(MEMBERS + "?size=1000&sortBy=" + field + "&direction=" + direction, token)))
                    .contains(admin.id(), member.id()).doesNotHaveDuplicates();
        }
    }

    @Test
    void theSort_followsTheCounts_andLeavesThoseWhoNeverLoggedInLast() {
        String token = login(admin);
        recipeOf(member);
        String both = MEMBERS + "?size=1000&sortBy=";

        assertThat(ids(get(both + "RECIPE_COUNT&direction=DESC", token))).containsSubsequence(member.id(), admin.id());
        assertThat(ids(get(both + "RECIPE_COUNT&direction=ASC", token))).containsSubsequence(admin.id(), member.id());
        for (String direction : List.of("ASC", "DESC")) {
            assertThat(ids(get(both + "LAST_LOGIN&direction=" + direction, token)))
                    .containsSubsequence(admin.id(), member.id());
        }
        assertThat(get(MEMBERS + "?sortBy=PASSWORD", token).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(MEMBERS + "?sort=password", token).getStatusCode()).as("ignored").isEqualTo(HttpStatus.OK);
    }

    @Test
    void theSheet_countsTheLists_withoutEverNamingThem() {
        String token = login(admin);
        listOf(member);

        String sheet = ok(get(sheet(member), token));

        assertThat(JsonPath.<Integer>read(sheet, "$.listCount")).isEqualTo(1);
        assertThat(JsonPath.<String>read(sheet, "$.email")).isEqualTo(member.username() + "@example.com");
        assertThat(JsonPath.<Boolean>read(sheet, "$.twoFactorActive")).isFalse();
        assertThat(JsonPath.<Boolean>read(sheet, "$.suspended")).isFalse();
        assertThat(sheet).contains("\"lastLoginOn\":null").doesNotContain("Secret list", "password");
    }

    @Test
    void aMember_reachesNoneOfIt() {
        String token = login(member);
        for (String path : List.of(MEMBERS, sheet(admin))) {
            assertThat(get(path, token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(get(path, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThat(exchange(HttpMethod.PUT, suspension(admin), null, token, null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.DELETE, sheet(admin), null, token, "123456").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ------------------------------------------------------------------------------------------------- the sessions

    @Test
    void loggingOutEverywhere_endsTheSessions_andLetsThemBackIn() {
        String token = login(admin);
        String membersToken = login(member);

        done(post(sheet(member) + "/logout-everywhere", null, token));

        assertThat(get(TWO_FACTOR, membersToken).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get(TWO_FACTOR, login(member)).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok(get(JOURNAL + "?type=MEMBER_LOGGED_OUT&actorId=" + admin.id(), token)))
                .contains(member.username());
    }

    @Test
    void aDisabledAccount_isOutAtOnce_untilItIsEnabledAgain() {
        String token = login(admin);
        String membersToken = login(member);
        String recipe = recipeOf(member);

        done(exchange(HttpMethod.PUT, suspension(member), null, token, null));

        assertThat(get(TWO_FACTOR, membersToken).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(passwordStep(member).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/recipes/" + recipe, null).getStatusCode()).as("still online").isEqualTo(HttpStatus.OK);
        assertThat(JsonPath.<Boolean>read(ok(get(sheet(member), token)), "$.suspended")).isTrue();
        done(exchange(HttpMethod.PUT, suspension(member), null, token, null));

        done(exchange(HttpMethod.DELETE, suspension(member), null, token, null));
        login(member);
    }

    @Test
    void anApprovedAccount_isWelcomedByEmail() {
        jdbcTemplate.update("update users set approved_at = null where id = ?", member.id());

        done(post("/admin/registrations/" + member.id() + "/approval", null, login(admin)));

        verify(mailService).sendAccountApprovedNotice(member.username() + "@example.com");
    }

    // ---------------------------------------------------------------------------------------------- the second factor

    @Test
    void resettingASecondFactor_letsThemInWithThePassword_andTellsThem() {
        String token = login(admin);
        Phone phone = protect(member);

        done(post(sheet(member) + "/two-factor-reset", null, token));

        String membersToken = login(member);
        String status = ok(get(TWO_FACTOR, membersToken));
        assertThat(JsonPath.<Boolean>read(status, "$.active")).isFalse();
        assertThat(JsonPath.<String>read(status, "$.resetByAdminAt")).isNotNull();
        assertThat(phone.recoveryCodes()).isNotEmpty();
        verify(mailService).sendAccountChangeNotice(member.username() + "@example.com",
                Set.of(AccountChange.TWO_FACTOR_RESET));
        refused(post(sheet(member) + "/two-factor-reset", null, token), HttpStatus.CONFLICT, "two-factor-not-active");

        setUp(membersToken, password());
        assertThat(ok(get(TWO_FACTOR, membersToken))).contains("\"resetByAdminAt\":null");
    }

    // ------------------------------------------------------------------------------------------------------- deleting

    @Test
    void deletingAMember_takesACode_andEverythingTheyOwn() {
        refused(exchange(HttpMethod.DELETE, sheet(member), null, login(admin), null), HttpStatus.FORBIDDEN,
                "two-factor-setup-required");
        Phone phone = protect(admin);
        String recipe = recipeOf(member);
        listOf(member);

        refused(delete(member, phone, null), HttpStatus.FORBIDDEN, "two-factor-code-required");
        refused(delete(member, phone, "000"), HttpStatus.FORBIDDEN, "two-factor-code-invalid");
        try (TestAccount leaving = account("USER")) {
            String theirs = recipeOf(leaving);
            done(delete(leaving, phone, phone.nextCode()));

            assertThat(usersRepository.existsById(leaving.id())).isFalse();
            assertThat(recipesRepository.existsById(theirs)).isFalse();
            assertThat(delete(leaving, phone, phone.nextCode()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }
        assertThat(recipesRepository.existsById(recipe)).as("the refused ones changed nothing").isTrue();
    }

    // -------------------------------------------------------------------------------------- administrators, the owner

    @Test
    void anotherAdministratorsAccount_takesACode_whateverIsDoneToIt() {
        Phone phone = protect(admin);
        try (TestAccount other = account("USER", "ADMIN")) {
            protect(other);
            refused(exchange(HttpMethod.PUT, suspension(other), null, phone.token(), null), HttpStatus.FORBIDDEN,
                    "two-factor-code-required");
            refused(post(sheet(other) + "/two-factor-reset", null, phone.token()), HttpStatus.FORBIDDEN,
                    "two-factor-code-required");
            done(exchange(HttpMethod.PUT, suspension(other), null, phone.token(), phone.nextCode()));
        }
    }

    @Test
    void neitherOnesOwnAccount_norTheProtectedOne() {
        Phone phone = protect(admin);
        try (TestAccount owner = account("USER", "EXPLOITATION")) {
            for (TestAccount account : List.of(admin, owner)) {
                String type = account == admin ? "own-account" : "protected-account";
                refused(exchange(HttpMethod.PUT, suspension(account), null, phone.token(), phone.nextCode()),
                        HttpStatus.CONFLICT, type);
                refused(exchange(HttpMethod.POST, sheet(account) + "/two-factor-reset", null, phone.token(),
                        phone.nextCode()), HttpStatus.CONFLICT, type);
                refused(delete(account, phone, phone.nextCode()), HttpStatus.CONFLICT, type);
            }
            assertThat(JsonPath.<Boolean>read(ok(get(sheet(owner), phone.token())), "$.protectedAccount")).isTrue();
        }
    }

    @Test
    void twoAdministratorsDisablingEachOtherAtOnce_leaveOne() throws Exception {
        try (TestAccount other = account("USER", "ADMIN");
             ExecutorService threads = Executors.newFixedThreadPool(2)) {
            Phone phone = protect(admin);
            Phone othersPhone = protect(other);
            String code = phone.nextCode();
            String othersCode = othersPhone.currentCode();
            Callable<ResponseEntity<String>> first =
                    () -> exchange(HttpMethod.PUT, suspension(other), null, phone.token(), code);
            Callable<ResponseEntity<String>> second =
                    () -> exchange(HttpMethod.PUT, suspension(admin), null, othersPhone.token(), othersCode);

            threads.invokeAll(List.of(first, second));

            assertThat(jdbcTemplate.queryForObject("select count(*) from users where enabled and id in (?, ?)",
                    Integer.class, admin.id(), other.id())).isEqualTo(1);
        }
    }

    // ------------------------------------------------------------------------------------------------------ helpers

    private static String sheet(TestAccount account) {
        return MEMBERS + "/" + account.id();
    }

    private static String suspension(TestAccount account) {
        return sheet(account) + "/suspension";
    }

    private ResponseEntity<String> delete(TestAccount account, Phone phone, String code) {
        return exchange(HttpMethod.DELETE, sheet(account), null, phone.token(), code);
    }

    private static void done(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    private static List<String> ids(ResponseEntity<String> page) {
        return JsonPath.read(ok(page), "$.content[*].id");
    }

    private String recipeOf(TestAccount account) {
        String id = UUID.randomUUID().toString();
        jdbcTemplate.update("""
                insert into recipes (id, title, author_id, created_at, updated_at)
                values (?, 'Gratin', ?, now(), now())""", id, account.id());
        return id;
    }

    private void listOf(TestAccount account) {
        jdbcTemplate.update("""
                insert into recipe_lists (id, name, normalized_name, emoji, owner_id, created_at, updated_at)
                values (?, 'Secret list', 'secret list', '🍲', ?, now(), now())""", UUID.randomUUID().toString(),
                account.id());
    }
}
