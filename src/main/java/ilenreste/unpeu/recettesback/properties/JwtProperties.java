package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The key this API signs its tokens with. See docs/jwt-signing-key.md.
 *
 * @param privateKey an RSA private key (PKCS#8, DER) in base64 on one line, set through
 *                   {@code JWT_PRIVATE_KEY}. Blank means a key made at startup, whose tokens die with
 *                   the process: fine on a development machine, not on a deployed one
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String privateKey) {

    public boolean hasPrivateKey() {
        return privateKey != null && !privateKey.isBlank();
    }

    /** A record prints its components, and this one must never reach a log. */
    @Override
    public String toString() {
        return "JwtProperties[privateKey=" + (hasPrivateKey() ? "***" : "none") + "]";
    }
}
