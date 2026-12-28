package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The key this API signs its tokens with, and the name it signs them as. See docs/jwt-signing-key.md and
 * docs/token-revocation.md.
 *
 * @param privateKey an RSA private key (PKCS#8, DER) in base64 on one line, set through
 *                   {@code JWT_PRIVATE_KEY}. Blank means a key made at startup, whose tokens die with
 *                   the process: fine on a development machine, not on a deployed one
 * @param issuer     the {@code iss} of every token, required back on every request: the environment's public address,
 *                   set through {@code JWT_ISSUER}, so that a token of the recette is refused by the production even
 *                   if both ever shared a key (security audit SEC-010). Required
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String privateKey, String issuer) {

    public JwtProperties {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("app.jwt.issuer must name this environment (set JWT_ISSUER)");
        }
    }

    public boolean hasPrivateKey() {
        return privateKey != null && !privateKey.isBlank();
    }

    /** A record prints its components, and this one must never reach a log. */
    @Override
    public String toString() {
        return "JwtProperties[privateKey=" + (hasPrivateKey() ? "***" : "none") + ", issuer=" + issuer + "]";
    }
}
