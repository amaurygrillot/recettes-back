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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Security audit SEC-030, through the real transaction: the notice of a credential change is sent once the change is
 * committed, to the address the account had before it, and never for a change that was refused. The mail server is
 * a mock, so no test ever writes to anyone.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class AccountChangeNoticeIntegrationTest {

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
    @MockitoBean
    private MailService mailService;

    private TestAccount account;
    private String emailBefore;

    @BeforeEach
    void setUp() {
        account = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
        emailBefore = usersRepository.findById(account.id()).orElseThrow().getEmail();
    }

    @AfterEach
    void tearDown() {
        account.close();
    }

    private ResponseEntity<String> update(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.AUTHORIZATION, account.bearerToken(restTemplate));
        return restTemplate.exchange("/users/update", HttpMethod.PUT, new HttpEntity<>(json, headers), String.class);
    }

    @Test
    void anEmailChange_isAnnouncedToTheOldAddress() {
        ResponseEntity<String> response = update("""
                {"currentPassword": "%s", "email": "moved-%s@example.org"}
                """.formatted(TestAccount.PASSWORD, account.id()));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(mailService).sendAccountChangeNotice(emailBefore, Set.of(AccountChange.EMAIL));
    }

    @Test
    void aRefusedChange_announcesNothing() {
        ResponseEntity<String> response = update("""
                {"currentPassword": "not-the-password", "password": "AnotherPassword123"}
                """);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(mailService, never()).sendAccountChangeNotice(any(), anySet());
    }

    @Test
    void aChangeOfNameOnly_announcesNothing() {
        ResponseEntity<String> response = update("""
                {"firstname": "Janet"}
                """);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(mailService, never()).sendAccountChangeNotice(any(), anySet());
    }
}
