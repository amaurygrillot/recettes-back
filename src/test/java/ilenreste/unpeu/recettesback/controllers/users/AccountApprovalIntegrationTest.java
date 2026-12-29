package ilenreste.unpeu.recettesback.controllers.users;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Registration waits for an administrator, through the real security filter chain: a new account cannot log in, an
 * administrator lists, approves or rejects it under {@code /admin/registrations}, and nobody else may. See
 * docs/account-approval.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class AccountApprovalIntegrationTest {

    private static final String PASSWORD = "Password1234!";
    private static final String REGISTRATIONS = "/admin/registrations";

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
    private JdbcTemplate jdbcTemplate;

    private final String newcomer = "approval-" + UUID.randomUUID().toString().substring(0, 8);
    private TestAccount admin;
    private TestAccount member;

    @BeforeEach
    void setUp() {
        admin = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder,
                "USER", "ADMIN");
        member = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
    }

    @AfterEach
    void tearDown() {
        usersRepository.findByUsername(newcomer).ifPresent(user -> {
            jdbcTemplate.update("delete from user_roles where user_id = ?", user.getId());
            usersRepository.delete(user);
        });
        admin.close();
        member.close();
    }

    @Test
    void aNewAccount_cannotLogIn_untilAnAdministratorApprovesIt() {
        String id = register();

        ResponseEntity<String> waiting = login(newcomer, PASSWORD);
        assertThat(waiting.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(waiting.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(waiting.getBody()).contains("urn:recettes:problem:account-pending-approval");
        // Only the right password learns that the account waits: a wrong one is the usual 401.
        assertThat(login(newcomer, "NotThePassword1").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> pending = asAdmin(HttpMethod.GET, REGISTRATIONS);
        assertThat(pending.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pending.getBody()).contains(newcomer).doesNotContain(member.username());
        String waitingOne = "$[?(@.id == '%s')]".formatted(id);
        Instant created = Instant.parse(JsonPath.<List<String>>read(pending.getBody(), waitingOne + ".createdAt")
                .getFirst());
        assertThat(JsonPath.<List<String>>read(pending.getBody(), waitingOne + ".purgedAt"))
                .containsExactly(created.plus(Duration.ofDays(30)).toString());

        assertThat(asAdmin(HttpMethod.POST, approval(id)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(login(newcomer, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asAdmin(HttpMethod.GET, REGISTRATIONS).getBody()).doesNotContain(newcomer);
        // Another administrator may have been faster: told apart from an account that is gone.
        ResponseEntity<String> again = asAdmin(HttpMethod.POST, approval(id));
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(again.getBody()).contains("urn:recettes:problem:already-approved");
        assertThat(asAdmin(HttpMethod.POST, approval("nobody")).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejecting_deletesAWaitingAccount_butNeverAnApprovedOne() {
        String id = register();

        assertThat(asAdmin(HttpMethod.DELETE, REGISTRATIONS + "/" + id).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(usersRepository.existsByUsername(newcomer)).isFalse();

        assertThat(asAdmin(HttpMethod.DELETE, REGISTRATIONS + "/" + member.id()).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(usersRepository.existsByUsername(member.username())).isTrue();
    }

    @Test
    void onlyAnAdministrator_reachesTheRegistrations() {
        String id = register();

        assertThat(call(HttpMethod.GET, REGISTRATIONS, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        String memberToken = member.bearerToken(restTemplate);
        assertThat(call(HttpMethod.GET, REGISTRATIONS, memberToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call(HttpMethod.POST, approval(id), memberToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call(HttpMethod.DELETE, REGISTRATIONS + "/" + id, memberToken).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(login(newcomer, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private String register() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"username":"%s","password":"%s","email":"%s@example.com"}
                """.formatted(newcomer, PASSWORD, newcomer);
        ResponseEntity<String> created =
                restTemplate.postForEntity("/users/create", new HttpEntity<>(body, headers), String.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return usersRepository.findByUsername(newcomer).orElseThrow().getId();
    }

    private static String approval(String id) {
        return REGISTRATIONS + "/" + id + "/approval";
    }

    private ResponseEntity<String> login(String username, String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = """
                {"username":"%s","password":"%s"}
                """.formatted(username, password);
        return restTemplate.postForEntity("/auth/login", new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> asAdmin(HttpMethod method, String path) {
        return call(method, path, admin.bearerToken(restTemplate));
    }

    private ResponseEntity<String> call(HttpMethod method, String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        if (bearerToken != null) {
            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(headers), String.class);
    }
}
