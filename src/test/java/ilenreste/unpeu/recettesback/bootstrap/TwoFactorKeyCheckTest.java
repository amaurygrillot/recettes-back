package ilenreste.unpeu.recettesback.bootstrap;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import ilenreste.unpeu.recettesback.properties.TwoFactorProperties;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.services.users.TwoFactorCipher;
import ilenreste.unpeu.recettesback.services.users.TwoFactorSecrets;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TwoFactorKeyCheckTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY =
            Base64.getEncoder().encodeToString("another key of thirty-two bytes!".getBytes());

    private final TwoFactorRepository repository = mock(TwoFactorRepository.class);

    @Test
    void withoutAKey_startsOnlyWhileNobodyNeedsOne() {
        assertThatCode(() -> check("", false)).doesNotThrowAnyException();

        assertThatThrownBy(() -> check("", true)).hasMessageContaining("ADMIN_TWO_FACTOR_REQUIRED");
        when(repository.count()).thenReturn(1L);
        assertThatThrownBy(() -> check("", false)).hasMessageContaining("TWO_FACTOR_ENCRYPTION_KEY is missing");
    }

    @Test
    void withAnotherKeyThanTheStoredSecretsHave_doesNotStart() {
        String encrypted = new TwoFactorCipher(properties(KEY, false)).encrypt(new byte[20], "secret:jane");
        when(repository.findFirstBy())
                .thenReturn(Optional.of(new TwoFactorEntity("jane", encrypted, Instant.EPOCH, 0)));

        assertThatCode(() -> check(KEY, true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> check(OTHER_KEY, false)).hasMessageContaining("not the key");
    }

    private void check(String key, boolean required) {
        TwoFactorProperties properties = properties(key, required);
        TwoFactorCipher cipher = new TwoFactorCipher(properties);
        new TwoFactorKeyCheck(repository, new TwoFactorSecrets(cipher), cipher, properties).run(null);
    }

    private static TwoFactorProperties properties(String key, boolean required) {
        return new TwoFactorProperties(key, "Mijotine", required);
    }
}
