package ilenreste.unpeu.recettesback.configuration;

import ilenreste.unpeu.recettesback.properties.JwtProperties;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

/**
 * The key pair the tokens are signed and checked with: the configured one, so that tokens outlive a
 * restart, or a new one at each startup when none is configured. See docs/jwt-signing-key.md.
 */
@Log4j2
@Configuration
public class RsaKeyConfig {

    private static final String ALGORITHM = "RSA";
    private static final int MINIMUM_BITS = 2048;

    @Bean
    public KeyPair keyPair(JwtProperties properties) {
        if (!properties.hasPrivateKey()) {
            log.warn("No JWT_PRIVATE_KEY: signing with a key made for this run, every token dies at the next restart");
            return generate();
        }
        KeyPair keyPair = load(properties.privateKey());
        log.info("Signing tokens with the configured key: they outlive a restart");
        return keyPair;
    }

    @Bean
    public RSAPublicKey rsaPublicKey(KeyPair keyPair) {
        return (RSAPublicKey) keyPair.getPublic();
    }

    @Bean
    public RSAPrivateKey rsaPrivateKey(KeyPair keyPair) {
        return (RSAPrivateKey) keyPair.getPrivate();
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(ALGORITHM);
            generator.initialize(MINIMUM_BITS);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A configured key that cannot be used stops the startup. Falling back to a generated one would look
     * like it works, and log everyone out at each deployment.
     */
    private static KeyPair load(String base64) {
        try {
            KeyFactory factory = KeyFactory.getInstance(ALGORITHM);
            byte[] der = Base64.getDecoder().decode(base64.strip());
            // openssl always writes the CRT form, which carries the public exponent: one secret is enough.
            RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) factory.generatePrivate(new PKCS8EncodedKeySpec(der));
            if (privateKey.getModulus().bitLength() < MINIMUM_BITS) {
                throw new IllegalStateException("JWT_PRIVATE_KEY must be at least " + MINIMUM_BITS + " bits long");
            }
            return new KeyPair(factory.generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent())), privateKey);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(
                    "JWT_PRIVATE_KEY is not an RSA private key (PKCS#8, DER) in base64, see docs/jwt-signing-key.md", e);
        }
    }
}
