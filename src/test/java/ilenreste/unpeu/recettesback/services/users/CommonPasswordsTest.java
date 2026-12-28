package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.CommonPasswordException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommonPasswordsTest {

    private final CommonPasswords commonPasswords = new CommonPasswords();

    @Test
    void refusesAListedPassword_whateverItsCase() {
        assertThatThrownBy(() -> commonPasswords.requireUncommon("qwerty123456"))
                .isInstanceOf(CommonPasswordException.class);
        assertThatThrownBy(() -> commonPasswords.requireUncommon("QWERTY123456"))
                .isInstanceOf(CommonPasswordException.class);
    }

    @Test
    void acceptsAPasswordThatIsNotListed() {
        assertThatCode(() -> commonPasswords.requireUncommon("une tarte aux poires de grand-mère"))
                .doesNotThrowAnyException();
    }

    /** The header lines are comments, not passwords. */
    @Test
    void theHeaderIsNotAPassword() {
        assertThatCode(() -> commonPasswords.requireUncommon(
                "# Common passwords refused at registration, password change and reset (security audit SEC-013, "
                        + "docs/password-policy.md)."))
                .doesNotThrowAnyException();
    }

    /** A list that cannot be read stops the startup rather than letting every password through. */
    @Test
    void aMissingOrEmptyList_failsLoudly() {
        assertThatThrownBy(() -> new CommonPasswords(new ClassPathResource("security/no-such-list.txt")))
                .isInstanceOf(java.io.UncheckedIOException.class);
        assertThatThrownBy(() -> new CommonPasswords(
                new ByteArrayResource("# only a header\n".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalStateException.class);
    }
}
