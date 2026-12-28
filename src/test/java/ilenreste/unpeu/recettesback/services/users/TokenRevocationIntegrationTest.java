package ilenreste.unpeu.recettesback.services.users;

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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security audit SEC-010, over real HTTP: « log out everywhere » ends the sessions opened on every device, and a login
 * after it opens a new one. The password change and the reset raise the same version (UserServiceTest); they are not
 * run here because they mail a notice, and this context has the real mail server.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class TokenRevocationIntegrationTest {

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

    private TestAccount account;

    @BeforeEach
    void setUp() {
        account = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
    }

    @AfterEach
    void tearDown() {
        account.close();
    }

    @Test
    void loggingOutEverywhere_endsTheSessionsOfEveryDevice_andALoginOpensANewOne() {
        String laptop = account.bearerToken(restTemplate);
        String phone = account.bearerToken(restTemplate);
        assertThat(touch(phone).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(logoutEverywhere(laptop).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(touch(phone).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(touch(laptop).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(touch(account.bearerToken(restTemplate)).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void loggingOutEverywhere_withoutAToken_isA401() {
        assertThat(restTemplate.postForEntity("/users/logout-everywhere", null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private ResponseEntity<String> logoutEverywhere(String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, bearer);
        return restTemplate.exchange("/users/logout-everywhere", HttpMethod.POST, new HttpEntity<>(headers),
                String.class);
    }

    /** An authenticated write that changes nothing a notice would announce. */
    private ResponseEntity<String> touch(String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.AUTHORIZATION, bearer);
        return restTemplate.exchange("/users/update", HttpMethod.PUT,
                new HttpEntity<>("{\"firstname\":\"Janet\"}", headers), String.class);
    }
}
