package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AccountTokenValidatorTest {

    private final UsersRepository usersRepository = mock(UsersRepository.class);
    private final AccountTokenValidator validator = new AccountTokenValidator(usersRepository);

    @Test
    void acceptsTheTokenOfAnExistingAccount_atItsCurrentVersion() {
        when(usersRepository.findTokenVersionById("user-1")).thenReturn(Optional.of(2));

        assertThat(validator.validate(token("user-1", 2)).hasErrors()).isFalse();
    }

    @Test
    void refusesTheTokenOfADeletedAccount() {
        when(usersRepository.findTokenVersionById("gone")).thenReturn(Optional.empty());

        assertThat(validator.validate(token("gone", 0)).getErrors())
                .singleElement()
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo("invalid_token"));
    }

    @Test
    void refusesATokenThatNamesNoAccount() {
        assertThat(validator.validate(token(null, 0)).hasErrors()).isTrue();

        verifyNoInteractions(usersRepository);
    }

    /* Security audit SEC-010: a password change, a reset or « log out everywhere » raised the account's version. */

    @Test
    void refusesATokenIssuedBeforeTheSessionsWereEnded() {
        when(usersRepository.findTokenVersionById("user-1")).thenReturn(Optional.of(3));

        assertThat(validator.validate(token("user-1", 2)).getErrors())
                .singleElement()
                .satisfies(error -> {
                    assertThat(error.getErrorCode()).isEqualTo("invalid_token");
                    assertThat(error.getDescription()).contains("revoked");
                });
    }

    /** Tokens issued before the version existed carry none: version 0, valid until an account's is raised. */
    @Test
    void aTokenWithoutAVersion_countsAsVersionZero() {
        when(usersRepository.findTokenVersionById("user-1")).thenReturn(Optional.of(0));
        assertThat(validator.validate(token("user-1", null)).hasErrors()).isFalse();

        when(usersRepository.findTokenVersionById("user-1")).thenReturn(Optional.of(1));
        assertThat(validator.validate(token("user-1", null)).hasErrors()).isTrue();
    }

    private static Jwt token(String userId, Integer version) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("someone")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600));
        if (userId != null) {
            builder.claim(TokenIssuer.USER_ID_CLAIM, userId);
        }
        if (version != null) {
            builder.claim(TokenIssuer.TOKEN_VERSION_CLAIM, version);
        }
        return builder.build();
    }
}
