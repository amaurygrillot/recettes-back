package ilenreste.unpeu.recettesback.services.users;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Against the published vectors, not against ourselves: a phone follows the RFC. */
class TotpCodesTest {

    /** RFC 6238, appendix B, SHA-1; its codes have eight digits, of which six are the last. */
    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @CsvSource({"59, 287082", "1111111109, 081804", "1111111111, 050471", "1234567890, 005924",
            "2000000000, 279037", "20000000000, 353130"})
    void matchesTheRfc(long epochSecond, String code) {
        assertThat(TotpCodes.codeAt(RFC_SECRET, epochSecond / 30)).isEqualTo(code);
        assertThat(TotpCodes.matchingStep(RFC_SECRET, code, Instant.ofEpochSecond(epochSecond)))
                .hasValue(epochSecond / 30);
    }

    @Test
    void toleratesAClockOneStepAway_notTwo() {
        String code = TotpCodes.codeAt(RFC_SECRET, 100);

        assertThat(TotpCodes.matchingStep(RFC_SECRET, code, Instant.ofEpochSecond(99 * 30))).hasValue(100);
        assertThat(TotpCodes.matchingStep(RFC_SECRET, code, Instant.ofEpochSecond(101 * 30 + 29))).hasValue(100);
        assertThat(TotpCodes.matchingStep(RFC_SECRET, code, Instant.ofEpochSecond(98 * 30))).isEmpty();
        assertThat(TotpCodes.matchingStep(RFC_SECRET, code, Instant.ofEpochSecond(102 * 30))).isEmpty();
    }

    /** RFC 4648, section 10, without the padding. */
    @ParameterizedTest
    @CsvSource({"f, MY", "fo, MZXQ", "foo, MZXW6", "foob, MZXW6YQ", "fooba, MZXW6YTB", "foobar, MZXW6YTBOI"})
    void writesASecretTheWayPhonesReadIt(String clear, String encoded) {
        assertThat(Base32.encode(clear.getBytes(StandardCharsets.US_ASCII))).isEqualTo(encoded);
        assertThat(Base32.decode(encoded)).asString(StandardCharsets.US_ASCII).isEqualTo(clear);
    }

    @Test
    void refusesWhatIsNotBase32() {
        assertThatThrownBy(() -> Base32.decode("MZ1")).isInstanceOf(IllegalArgumentException.class);
    }
}
