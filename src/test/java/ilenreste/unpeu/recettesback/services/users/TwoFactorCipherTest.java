package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.properties.TwoFactorProperties;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TwoFactorCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final byte[] CLEAR = {1, 2, 3};

    private final TwoFactorCipher cipher = cipher(KEY);

    @Test
    void decryptsWhatItEncrypted_whichNeverLooksTheSameTwice() {
        String encrypted = cipher.encrypt(CLEAR, "secret:jane");

        assertThat(cipher.decrypt(encrypted, "secret:jane")).isEqualTo(CLEAR);
        assertThat(cipher.encrypt(CLEAR, "secret:jane")).isNotEqualTo(encrypted);
    }

    @Test
    void refusesAnotherAccountsValue_anAlteredOne_andAnotherKeys() {
        String encrypted = cipher.encrypt(CLEAR, "secret:jane");
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        char last = encrypted.charAt(5);
        String altered = encrypted.substring(0, 5) + (last == 'A' ? 'B' : 'A') + encrypted.substring(6);

        assertThatThrownBy(() -> cipher.decrypt(encrypted, "secret:john")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cipher.decrypt(altered, "secret:jane")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cipher.decrypt("AAAA", "secret:jane")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cipher(Base64.getEncoder().encodeToString(otherKey)).decrypt(encrypted, "secret:jane"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void withoutAKey_nothingWorks_andItSaysWhy() {
        TwoFactorCipher keyless = cipher(" ");

        assertThat(keyless.isAvailable()).isFalse();
        assertThatThrownBy(() -> keyless.encrypt(CLEAR, "secret:jane")).isInstanceOfSatisfying(
                TwoFactorException.class, e -> assertThat(e.getProblem()).isEqualTo(TwoFactorProblem.UNAVAILABLE));
    }

    @Test
    void aKeyThatCannotBeUsed_stopsTheStartup_withoutBeingQuoted() {
        assertThatThrownBy(() -> cipher("not base64!")).isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("not base64!");
        assertThatThrownBy(() -> cipher("c2hvcnQ=")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void theKeyIsNeverPrinted() {
        assertThat(new TwoFactorProperties(KEY, "Mijotine", true).toString()).doesNotContain(KEY);
    }

    private static TwoFactorCipher cipher(String key) {
        return new TwoFactorCipher(new TwoFactorProperties(key, "Mijotine", false));
    }
}
