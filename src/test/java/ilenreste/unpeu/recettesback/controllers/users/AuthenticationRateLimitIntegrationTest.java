package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The limits on the authentication flows (SEC-002), through the real filter chain and the real Tomcat, whose
 * {@code RemoteIpValve} is what turns {@code X-Forwarded-For} into the client address. Every request here comes from
 * 127.0.0.1, a trusted proxy, so the header is believed: that is how each test plays a client of its own. A context
 * of its own as well, with low limits: the limiters are in memory and shared by every request of a context.
 * <p>
 * Addresses are from the documentation ranges (RFC 5737), one per test, so the tests do not spend each other's
 * allowances whatever order they run in.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.auth-rate-limit.login-failures-per-account-and-address.limit=3",
        "app.auth-rate-limit.login-attempts-per-address.limit=6",
        "app.auth-rate-limit.registrations-per-address.limit=2",
        "app.auth-rate-limit.reset-requests-per-address.limit=2",
        "app.auth-rate-limit.reset-requests-per-email.limit=1",
        "app.auth-rate-limit.reset-applications-per-address.limit=2"
})
@AutoConfigureTestRestTemplate
class AuthenticationRateLimitIntegrationTest {

    private static final String WRONG_PASSWORD = "NotThePassword1";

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

    private TestAccount member;

    @BeforeEach
    void setUp() {
        member = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
    }

    @AfterEach
    void tearDown() {
        member.close();
    }

    @Test
    void afterTooManyFailures_evenTheRightPasswordIs429_withRetryAfter() {
        String address = "203.0.113.1";
        for (int failure = 0; failure < 3; failure++) {
            assertThat(login(member.username(), WRONG_PASSWORD, address).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        ResponseEntity<String> refused = login(member.username(), TestAccount.PASSWORD, address);

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refused.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        // The three failures were all just now: the oldest leaves the 15-minute window in 900 s.
        assertThat(refused.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("900");
        assertThat(refused.getBody()).doesNotContain("eyJ");
    }

    @Test
    void failuresFromElsewhere_neverLockTheMemberOut() {
        for (int failure = 0; failure < 3; failure++) {
            login(member.username(), WRONG_PASSWORD, "203.0.113.2");
        }

        assertThat(login(member.username(), TestAccount.PASSWORD, "198.51.100.2").getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void anUnknownUsername_runsOutExactlyAsAMembersDoes_soTheRefusalIsNoOracle() {
        String address = "203.0.113.3";
        String ghost = "ghost-" + UUID.randomUUID();
        for (int failure = 0; failure < 3; failure++) {
            login(ghost, WRONG_PASSWORD, address);
            login(member.username(), WRONG_PASSWORD, "198.51.100.3");
        }

        ResponseEntity<String> forTheGhost = login(ghost, WRONG_PASSWORD, address);
        ResponseEntity<String> forTheMember = login(member.username(), WRONG_PASSWORD, "198.51.100.3");

        assertThat(forTheGhost.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(forTheMember.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(forTheGhost.getBody()).isEqualTo(forTheMember.getBody());
    }

    @Test
    void aSuccessfulLogin_forgivesTheFailuresBeforeIt() {
        String address = "203.0.113.4";
        login(member.username(), WRONG_PASSWORD, address);
        login(member.username(), WRONG_PASSWORD, address);
        assertThat(login(member.username(), TestAccount.PASSWORD, address).getStatusCode()).isEqualTo(HttpStatus.OK);

        login(member.username(), WRONG_PASSWORD, address);
        login(member.username(), WRONG_PASSWORD, address);

        assertThat(login(member.username(), TestAccount.PASSWORD, address).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void oneAddress_isHeldBackAcrossUsernames() {
        // One password sprayed over many usernames: no single username fails often enough, the address does.
        String address = "203.0.113.5";
        for (int attempt = 0; attempt < 6; attempt++) {
            assertThat(login("spray-" + attempt, WRONG_PASSWORD, address).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        assertThat(login("spray-6", WRONG_PASSWORD, address).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void aTailnetClient_cannotPassItselfOffAsAnotherAddress() {
        // Tailscale appends its client's address to whatever X-Forwarded-For that client sent. The tailnet range is
        // not a trusted proxy, so the client is the tailnet address, never the one it wrote in front of it.
        String tailnetClient = "100.100.1.1";
        for (int failure = 0; failure < 3; failure++) {
            login(member.username(), WRONG_PASSWORD, "198.51.100.%d, %s".formatted(failure + 10, tailnetClient));
        }

        assertThat(login(member.username(), TestAccount.PASSWORD, tailnetClient).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void registrations_areLimitedPerAddress_refusedOnesIncluded() {
        // A taken username: every attempt answers 409 and no row is created, which is also the enumeration the
        // limit slows down.
        String address = "203.0.113.6";
        String takenUsername = """
                {"username":"%s","password":"Password1234!","email":"%s@example.com","firstname":"A","lastname":"B"}
                """.formatted(member.username(), UUID.randomUUID());
        assertThat(post("/users/create", takenUsername, address).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(post("/users/create", takenUsername, address).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<String> refused = post("/users/create", takenUsername, address);

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refused.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("3600");
    }

    @Test
    void resetRequests_areLimitedPerEmail_fromAnyAddress_whetherOrNotItIsRegistered() {
        // Unregistered: nothing is ever sent, and the answer is the same as for a member.
        String email = "{\"email\":\"nobody-%s@example.com\"}".formatted(UUID.randomUUID());
        assertThat(post("/auth/reinit-password", email, "203.0.113.7").getStatusCode())
                .isEqualTo(HttpStatus.ACCEPTED);

        ResponseEntity<String> refused = post("/auth/reinit-password", email, "198.51.100.7");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refused.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("300");
    }

    @Test
    void resetRequests_areLimitedPerAddress() {
        String address = "203.0.113.8";
        for (int request = 0; request < 2; request++) {
            assertThat(post("/auth/reinit-password", unregisteredEmail(), address).getStatusCode())
                    .isEqualTo(HttpStatus.ACCEPTED);
        }

        assertThat(post("/auth/reinit-password", unregisteredEmail(), address).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void resetApplications_areLimitedPerAddress_beforeTheTokenIsLookedAt() {
        String address = "203.0.113.9";
        String guess = """
                {"email":"nobody@example.com","token":"guessed-token","newPassword":"Password1234!"}
                """;
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThat(put("/users/reinit-password", guess, address).getStatusCode())
                    .isEqualTo(HttpStatus.BAD_REQUEST);
        }

        assertThat(put("/users/reinit-password", guess, address).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    private static String unregisteredEmail() {
        return "{\"email\":\"nobody-%s@example.com\"}".formatted(UUID.randomUUID());
    }

    private ResponseEntity<String> login(String username, String password, String forwardedFor) {
        return post("/auth/login", "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password),
                forwardedFor);
    }

    private ResponseEntity<String> post(String path, String json, String forwardedFor) {
        return restTemplate.exchange(path, HttpMethod.POST, request(json, forwardedFor), String.class);
    }

    private ResponseEntity<String> put(String path, String json, String forwardedFor) {
        return restTemplate.exchange(path, HttpMethod.PUT, request(json, forwardedFor), String.class);
    }

    private static HttpEntity<String> request(String json, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Forwarded-For", forwardedFor);
        return new HttpEntity<>(json, headers);
    }
}
