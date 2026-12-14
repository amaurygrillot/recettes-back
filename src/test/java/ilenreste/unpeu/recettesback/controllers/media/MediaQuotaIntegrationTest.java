package ilenreste.unpeu.recettesback.controllers.media;

import ilenreste.unpeu.recettesback.repositories.media.MediaRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.support.TestAccount;
import ilenreste.unpeu.recettesback.support.TestImages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;

import static ilenreste.unpeu.recettesback.support.HttpTestSupport.fileUpload;
import static ilenreste.unpeu.recettesback.support.HttpTestSupport.idOf;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The storage quota (SEC-016) over real HTTP: a quota of one byte, so the first picture fills it and the second is
 * refused with the typed 409 a client switches on.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.media.storage-path=target/test-media-integration",
        "app.media.storage-quota=1B"
})
@AutoConfigureTestRestTemplate
class MediaQuotaIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private RolesRepository rolesRepository;
    @Autowired
    private UserRolesRepository userRolesRepository;
    @Autowired
    private MediaRepository mediaRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<TestAccount> accounts = new ArrayList<>();
    private final List<String> createdMediaIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        accounts.clear();
        createdMediaIds.clear();
    }

    @AfterEach
    void tearDown() {
        createdMediaIds.forEach(mediaRepository::deleteById);
        accounts.forEach(TestAccount::close);
    }

    private String tokenOf(String... roles) {
        TestAccount account = TestAccount.create(usersRepository, rolesRepository, userRolesRepository,
                passwordEncoder, roles);
        accounts.add(account);
        return account.bearerToken(restTemplate);
    }

    private ResponseEntity<String> upload(String token) {
        ResponseEntity<String> response = restTemplate.postForEntity("/media",
                fileUpload(TestImages.jpeg(80, 80), "photo.jpg", MediaType.IMAGE_JPEG, token), String.class);
        if (response.getStatusCode() == HttpStatus.CREATED) {
            createdMediaIds.add(idOf(response.getBody()));
        }
        return response;
    }

    @Test
    void onceTheQuotaIsFull_anUploadIsATyped409() {
        String token = tokenOf("USER");
        assertThat(upload(token).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> refused = upload(token);

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(refused.getBody()).contains("urn:recettes:problem:storage-quota-exceeded");
    }

    @Test
    void theQuotaIsPerMember() {
        assertThat(upload(tokenOf("USER")).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(upload(tokenOf("USER")).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void anAdminHasNoQuota() {
        String token = tokenOf("USER", "ADMIN");
        assertThat(upload(token).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(upload(token).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }
}
