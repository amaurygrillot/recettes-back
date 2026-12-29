package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The second factor (docs/two-factor.md).
 *
 * @param encryptionKey     the AES-256 key the phones' secrets are encrypted with, 32 bytes in base64. Blank: nobody
 *                          can set up a second factor
 * @param issuer            the name of the site, as authenticator applications show it
 * @param requiredForAdmins whether an administrator without a second factor must set one up at their next login
 */
@ConfigurationProperties(prefix = "app.two-factor")
public record TwoFactorProperties(String encryptionKey, String issuer, boolean requiredForAdmins) {

    public boolean hasEncryptionKey() {
        return encryptionKey != null && !encryptionKey.isBlank();
    }

    /** Written by hand: the generated one would print the key. */
    @Override
    public String toString() {
        return "TwoFactorProperties[issuer=%s, requiredForAdmins=%s]".formatted(issuer, requiredForAdmins);
    }
}
