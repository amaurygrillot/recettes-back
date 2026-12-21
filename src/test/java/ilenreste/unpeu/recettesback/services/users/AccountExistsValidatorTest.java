package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AccountExistsValidatorTest {

    private final UsersRepository usersRepository = mock(UsersRepository.class);
    private final AccountExistsValidator validator = new AccountExistsValidator(usersRepository);

    @Test
    void acceptsTheTokenOfAnExistingAccount() {
        when(usersRepository.existsById("user-1")).thenReturn(true);

        assertThat(validator.validate(token("user-1")).hasErrors()).isFalse();
    }

    @Test
    void refusesTheTokenOfADeletedAccount() {
        when(usersRepository.existsById("gone")).thenReturn(false);

        assertThat(validator.validate(token("gone")).getErrors())
                .singleElement()
                .satisfies(error -> assertThat(error.getErrorCode()).isEqualTo("invalid_token"));
    }

    @Test
    void refusesATokenThatNamesNoAccount() {
        assertThat(validator.validate(token(null)).hasErrors()).isTrue();

        verifyNoInteractions(usersRepository);
    }

    private static Jwt token(String userId) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("someone")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600));
        if (userId != null) {
            builder.claim(AccountExistsValidator.USER_ID_CLAIM, userId);
        }
        return builder.build();
    }
}
