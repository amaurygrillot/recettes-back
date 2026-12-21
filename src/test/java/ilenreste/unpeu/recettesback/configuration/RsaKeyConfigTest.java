package ilenreste.unpeu.recettesback.configuration;

import ilenreste.unpeu.recettesback.properties.JwtProperties;
import ilenreste.unpeu.recettesback.services.users.AccountExistsValidator;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

class RsaKeyConfigTest {

    private final RsaKeyConfig rsaKeyConfig = new RsaKeyConfig();
    private final JwtIssuerConfig jwtIssuerConfig = new JwtIssuerConfig();
    /** Every account exists here: what is tested is the signature, not the account (AccountExistsValidatorTest). */
    private final AccountExistsValidator anyAccount = mock(AccountExistsValidator.class);

    @BeforeEach
    void everyAccountExists() {
        lenient().when(anyAccount.validate(any())).thenReturn(OAuth2TokenValidatorResult.success());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void withoutAConfiguredKey_aNew2048BitPairIsMadeEachTime(String blank) {
        KeyPair first = keyPair(blank);
        KeyPair second = keyPair(blank);

        assertThat(rsaKeyConfig.rsaPublicKey(first).getModulus().bitLength()).isEqualTo(2048);
        assertThat(rsaKeyConfig.rsaPublicKey(first)).isNotEqualTo(rsaKeyConfig.rsaPublicKey(second));
    }

    @Test
    void theConfiguredKeyIsUsed_withThePublicHalfDerivedFromIt() throws Exception {
        KeyPair configured = rsa(2048);

        KeyPair loaded = keyPair(encoded(configured));

        assertThat(rsaKeyConfig.rsaPrivateKey(loaded)).isEqualTo(configured.getPrivate());
        assertThat(rsaKeyConfig.rsaPublicKey(loaded)).isEqualTo(configured.getPublic());
    }

    /** The reason the setting exists: two startups with the same key accept each other's tokens. */
    @Test
    void aTokenOutlivesARestart_whenTheKeyIsConfigured() throws Exception {
        String key = encoded(rsa(2048));

        String token = issueWith(keyPair(key));

        assertThat(jwtIssuerConfig.jwtDecoder(publicKey(keyPair(key)), anyAccount).decode(token).getSubject()).isEqualTo("alice");
    }

    @Test
    void aTokenDiesAtTheRestart_whenItIsNot() {
        String token = issueWith(keyPair(""));
        RSAPublicKey afterRestart = publicKey(keyPair(""));

        assertThatThrownBy(() -> jwtIssuerConfig.jwtDecoder(afterRestart, anyAccount).decode(token))
                .isInstanceOf(JwtException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not base64!", "bm90IGEga2V5"})
    void anUnusableKeyStopsTheStartup_withoutRepeatingIt(String unusable) {
        assertThatIllegalStateException().isThrownBy(() -> keyPair(unusable))
                .withMessageContaining("JWT_PRIVATE_KEY")
                .withMessageNotContaining(unusable);
    }

    @Test
    void aKeyTooShortStopsTheStartup() throws Exception {
        String tooShort = encoded(rsa(1024));

        assertThatIllegalStateException().isThrownBy(() -> keyPair(tooShort)).withMessageContaining("2048");
    }

    @Test
    void thePropertiesNeverPrintTheKey() {
        assertThat(new JwtProperties("secret")).hasToString("JwtProperties[privateKey=***]");
        assertThat(new JwtProperties("")).hasToString("JwtProperties[privateKey=none]");
    }

    private KeyPair keyPair(String privateKey) {
        return rsaKeyConfig.keyPair(new JwtProperties(privateKey));
    }

    private RSAPublicKey publicKey(KeyPair keyPair) {
        return rsaKeyConfig.rsaPublicKey(keyPair);
    }

    private String issueWith(KeyPair keyPair) {
        JwtClaimsSet claims = JwtClaimsSet.builder().subject("alice").expiresAt(Instant.now().plusSeconds(60)).build();
        return jwtIssuerConfig.jwtEncoder(publicKey(keyPair), rsaKeyConfig.rsaPrivateKey(keyPair))
                .encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private static KeyPair rsa(int bits) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(bits);
        return generator.generateKeyPair();
    }

    private static String encoded(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
    }
}
