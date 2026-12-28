package ilenreste.unpeu.recettesback.filters;

import ilenreste.unpeu.recettesback.properties.JwtProperties;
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
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises {@link JwtAuthenticationFilter} through the real security filter chain: a standalone
 * {@code MockMvcBuilders.standaloneSetup(...)} controller test has no filter chain at all, so this
 * class of behaviour (which endpoints require a bearer token, and what happens when one is missing,
 * malformed, or invalid) can only be verified against the real embedded container. Same rationale as
 * {@code SecurityErrorHandlingTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@ExtendWith(OutputCaptureExtension.class)
class JwtAuthenticationFilterTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JwtEncoder jwtEncoder;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private RolesRepository rolesRepository;
    @Autowired
    private UserRolesRepository userRolesRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    /** Whose id the minted tokens carry: the decoder refuses the token of an account that does not exist. */
    private TestAccount account;

    @BeforeEach
    void setUp() {
        account = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
    }

    @AfterEach
    void tearDown() {
        account.close();
    }

    private String mintToken(String userId, String... roles) {
        return mintTokenAs(jwtProperties.issuer(), userId, roles);
    }

    private String mintTokenAs(String issuer, String userId, String... roles) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .subject("jane")
                .claim("userId", userId)
                .claim("roles", List.of(roles))
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private ResponseEntity<String> callProtectedEndpoint(HttpHeaders headers) {
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> request = new HttpEntity<>("""
                {"firstname":"Janet"}
                """, headers);
        return restTemplate.exchange("/users/update", HttpMethod.PUT, request, String.class);
    }

    @Test
    void protectedEndpoint_returns401_whenAuthorizationHeaderIsMissing() {
        ResponseEntity<String> response = callProtectedEndpoint(new HttpHeaders());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void protectedEndpoint_returns401_whenAuthorizationHeaderIsNotBearer() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz");

        ResponseEntity<String> response = callProtectedEndpoint(headers);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void protectedEndpoint_returns401_whenTokenIsInvalid() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-jwt");

        ResponseEntity<String> response = callProtectedEndpoint(headers);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void protectedEndpoint_isReachable_whenTokenIsValidAndHasRequiredRole() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + mintToken(account.id(), "USER"));

        ResponseEntity<String> response = callProtectedEndpoint(headers);

        // A JWT that fails validation would short-circuit at 401 (no role) or 403 (wrong role); a 200
        // proves the filter authenticated the token and let the request reach UserController.
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    /** Security audit SEC-010: a well-signed token of another environment (the recette's, say) is refused here. */
    @Test
    void protectedEndpoint_returns401_whenTheTokenWasIssuedByAnotherEnvironment() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + mintTokenAs("https://other.example", account.id(), "USER"));

        assertThat(callProtectedEndpoint(headers).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    /** A well-signed, unexpired token of an account that no longer exists: see docs/account-deletion.md. */
    @Test
    void protectedEndpoint_returns401_whenTheTokensAccountDoesNotExist() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + mintToken("no-such-user-id", "USER"));

        ResponseEntity<String> response = callProtectedEndpoint(headers);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void protectedEndpoint_returns403_whenTokenIsValidButMissingRequiredRole(CapturedOutput output) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + mintToken(account.id()));

        ResponseEntity<String> response = callProtectedEndpoint(headers);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        // Security audit SEC-009: a denial names the caller, by id.
        assertThat(output).contains("Access denied for PUT /users/update to user " + account.id() + " from ");
    }

    /**
     * Security audit SEC-009: a garbage bearer token costs one short line, not a stack trace, so that sending
     * "Bearer x" in a loop cannot flush the log's history out of its rotation.
     */
    @Test
    void anUndecodableToken_isLoggedOnOneLine_withoutAStackTrace(CapturedOutput output) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-jwt");

        callProtectedEndpoint(headers);

        assertThat(output).contains("Rejecting PUT /users/update from ")
                .contains(": undecodable bearer token (BadJwtException)")
                .doesNotContain("oauth2.jwt.BadJwtException:")
                .doesNotContain("not-a-real-jwt");
    }

    @Test
    void publicEndpoint_bypassesTheFilter_withoutAnyAuthorizationHeader() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> request = new HttpEntity<>("""
                {"username":"","password":"Password1234!","email":"jane@example.com"}
                """, headers);

        ResponseEntity<String> response =
                restTemplate.postForEntity("/users/create", request, String.class);

        // No JWT was sent. 401 would mean the /users/create matcher in JwtAuthenticationFilter's
        // PUBLIC_ENDPOINTS regressed; 400 proves the request reached UserController's validation instead.
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
