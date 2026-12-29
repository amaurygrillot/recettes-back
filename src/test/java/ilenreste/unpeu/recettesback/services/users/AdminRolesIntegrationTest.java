package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import ilenreste.unpeu.recettesback.support.TestAccount;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Naming an administrator, removing their rights, and what the owner's account alone can do, through the real security
 * chain. See docs/admin-role.md and docs/mcp-server.md.
 */
class AdminRolesIntegrationTest extends TwoFactorHttpSupport {

    private static final String ADMINS = "/admin/admins";
    private static final String LIST_TOOLS = """
            {"jsonrpc":"2.0","id":1,"method":"tools/list"}""";

    @Autowired
    private TokenIssuer tokenIssuer;

    // ------------------------------------------------------------------------------------------------------- naming

    @Test
    void namingAnAdministrator_worksFromTheirNextLogin_andLeavesATrace() {
        Phone phone = protect(admin);
        String membersToken = login(member);

        assertThat(name(member, phone, phone.nextCode()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(get(ADMINS, membersToken).getStatusCode()).as("their open session stays a member's")
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(ADMINS, login(member)).getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(mailService).sendAdminNamedNotice(member.username() + "@example.com");

        String admins = ok(get(ADMINS, phone.token()));
        String named = "$[?(@.id == '%s')]".formatted(member.id());
        assertThat(JsonPath.<List<String>>read(admins, named + ".grantedByUsername")).containsExactly(admin.username());
        assertThat(JsonPath.<List<Boolean>>read(admins, named + ".twoFactorActive")).containsExactly(false);
        assertThat(JsonPath.<List<Boolean>>read(admins, named + ".protectedAccount")).containsExactly(false);
        assertThat(Instant.parse(JsonPath.<List<String>>read(admins, named + ".grantedAt").getFirst()))
                .isCloseTo(CLOCK.instant(), within(Duration.ofMinutes(1)));
        assertThat(JsonPath.<List<Boolean>>read(admins, "$[?(@.id == '%s')].twoFactorActive".formatted(admin.id())))
                .containsExactly(true);
        assertThat(ok(get(JOURNAL + "?type=ADMIN_NAMED&actorId=" + admin.id(), phone.token())))
                .contains(member.username(), "SUCCESS");

        refused(name(member, phone, phone.nextCode()), HttpStatus.CONFLICT, "already-admin");
    }

    @Test
    void namingAnAdministrator_alwaysTakesACode() {
        refused(exchange(HttpMethod.PUT, rights(member), null, login(admin), null), HttpStatus.FORBIDDEN,
                "two-factor-setup-required");

        Phone phone = protect(admin);
        refused(name(member, phone, null), HttpStatus.FORBIDDEN, "two-factor-code-required");
        refused(name(member, phone, "000"), HttpStatus.FORBIDDEN, "two-factor-code-invalid");
        refused(name(member, phone, phone.recoveryCodes().getFirst()), HttpStatus.FORBIDDEN,
                "two-factor-code-invalid");
        verify(mailService, never()).sendAdminNamedNotice(any());
    }

    @Test
    void onlyAnActiveAccount_canBeNamed() {
        Phone phone = protect(admin);
        jdbcTemplate.update("update users set approved_at = null where id = ?", member.id());
        refused(name(member, phone, phone.nextCode()), HttpStatus.CONFLICT, "account-not-active");
        jdbcTemplate.update("update users set approved_at = now(), enabled = false where id = ?", member.id());
        refused(name(member, phone, phone.nextCode()), HttpStatus.CONFLICT, "account-not-active");

        assertThat(exchange(HttpMethod.PUT, "/admin/members/nobody/admin-role", null, phone.token(), phone.nextCode())
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void aMember_canDoNoneOfIt() {
        String token = login(member);

        assertThat(get(ADMINS, token).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.PUT, rights(member), null, token, "123456").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange(HttpMethod.DELETE, rights(admin), null, token, "123456").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ------------------------------------------------------------------------------------------------------ removing

    @Test
    void removingTheRights_actsAtOnce_andLeavesTheAccountAndItsSecondFactor() {
        Phone phone = protect(admin);
        try (TestAccount other = account("USER", "ADMIN")) {
            Phone othersPhone = protect(other);
            assertThat(get(ADMINS, othersPhone.token()).getStatusCode()).isEqualTo(HttpStatus.OK);

            assertThat(remove(other, phone, phone.nextCode()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

            assertThat(get(ADMINS, othersPhone.token()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(ok(get(TWO_FACTOR, othersPhone.token()))).as("still logged in, still protected")
                    .contains("\"active\":true", "\"mandatory\":false");
            assertThat(remove(other, phone, phone.nextCode()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void nobodyRemovesTheirOwnRights_norThoseOfTheProtectedAccount() {
        Phone phone = protect(admin);
        refused(remove(admin, phone, phone.nextCode()), HttpStatus.CONFLICT, "own-admin-rights");

        try (TestAccount owner = account("USER", "ADMIN", "EXPLOITATION")) {
            refused(remove(owner, phone, phone.nextCode()), HttpStatus.CONFLICT, "protected-account");
            String admins = ok(get(ADMINS, phone.token()));
            assertThat(JsonPath.<List<Boolean>>read(admins, "$[?(@.id == '%s')].protectedAccount".formatted(owner.id())))
                    .containsExactly(true);
            assertThat(admins).as("says that it is protected, not why").doesNotContain("EXPLOITATION");
        }
    }

    @Test
    void twoAdministratorsRemovingEachOtherAtOnce_leaveOne() throws Exception {
        try (TestAccount other = account("USER", "ADMIN");
             ExecutorService threads = Executors.newFixedThreadPool(2)) {
            Phone phone = protect(admin);
            Phone othersPhone = protect(other);
            String code = phone.nextCode();
            String othersCode = othersPhone.currentCode();
            Callable<ResponseEntity<String>> first = () -> remove(other, phone, code);
            Callable<ResponseEntity<String>> second = () -> remove(admin, othersPhone, othersCode);

            List<Object> answers = List.of(threads.submit(first), threads.submit(second)).stream()
                    .map(AdminRolesIntegrationTest::statusOf).toList();

            assertThat(answers).containsExactlyInAnyOrder(HttpStatus.NO_CONTENT, HttpStatus.FORBIDDEN);
        }
    }

    // --------------------------------------------------------------------------------------------------- the owner

    @Test
    void theOwner_getsATokenOfTwelveHours_thatOpensOnlyTheMcpServer() {
        try (TestAccount owner = account("USER", "ADMIN", "EXPLOITATION")) {
            Phone phone = protect(owner);
            String token = ok(mcpLogin(owner, phone.nextCode()));

            assertThat(mcp(token).getStatusCode()).isEqualTo(HttpStatus.OK);
            for (String path : List.of(ADMINS, TWO_FACTOR, "/lists", "/recipes")) {
                assertThat(get(path, token).getStatusCode()).as(path).isEqualTo(HttpStatus.UNAUTHORIZED);
            }
            assertThat(mcp(phone.token()).getStatusCode()).as("an ordinary login").isEqualTo(HttpStatus.FORBIDDEN);
            refused(mcpLogin(owner, "000"), HttpStatus.UNAUTHORIZED, "two-factor-code-invalid");

            jdbcTemplate.update("""
                    delete from user_roles where user_id = ?
                    and role_id = (select id from roles where name = 'EXPLOITATION')""", owner.id());
            assertThat(mcp(token).getStatusCode()).as("the role taken away").isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(TokenPurpose.MCP.getLifetime()).isEqualTo(Duration.ofHours(12));
    }

    @Test
    void anotherAdministrator_getsNoMcpToken() {
        Phone phone = protect(admin);

        assertThat(mcpLogin(admin, phone.nextCode()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        // Nor would one work if it were issued: the claim is checked against the account.
        assertThat(mcp(tokenIssuer.issueFor(TokenPurpose.MCP, new CustomUserDetails(
                usersRepository.findById(admin.id()).orElseThrow()))).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // ------------------------------------------------------------------------------------------------------ helpers

    private TestAccount account(String... roles) {
        return TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, roles);
    }

    private static String rights(TestAccount account) {
        return "/admin/members/" + account.id() + "/admin-role";
    }

    private ResponseEntity<String> name(TestAccount account, Phone phone, String code) {
        return exchange(HttpMethod.PUT, rights(account), null, phone.token(), code);
    }

    private ResponseEntity<String> remove(TestAccount account, Phone phone, String code) {
        return exchange(HttpMethod.DELETE, rights(account), null, phone.token(), code);
    }

    private ResponseEntity<String> mcpLogin(TestAccount account, String code) {
        return post("/auth/login/mcp", json("twoFactorToken", challenge(account), "code", code), null);
    }

    private ResponseEntity<String> mcp(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM));
        headers.setBearerAuth(token);
        return restTemplate.postForEntity("/mcp", new HttpEntity<>(LIST_TOOLS, headers), String.class);
    }

    private static Object statusOf(Future<ResponseEntity<String>> answer) {
        try {
            return answer.get().getStatusCode();
        } catch (InterruptedException | ExecutionException e) {
            throw new AssertionError(e);
        }
    }
}
