package ilenreste.unpeu.recettesback.services.users;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/** The secret a phone and the server share, as it is stored: encrypted, and tied to its account. */
@Component
public class TwoFactorSecrets {

    /** 160 bits, what RFC 4226 recommends: 32 characters to type by hand. */
    private static final int BYTES = 20;

    private final SecureRandom random = new SecureRandom();
    private final TwoFactorCipher cipher;

    public TwoFactorSecrets(TwoFactorCipher cipher) {
        this.cipher = cipher;
    }

    byte[] generate() {
        byte[] secret = new byte[BYTES];
        random.nextBytes(secret);
        return secret;
    }

    String encrypt(String userId, byte[] secret) {
        return cipher.encrypt(secret, context(userId));
    }

    /** @throws IllegalArgumentException the encryption key is not the one this secret was encrypted with */
    public byte[] decrypt(String userId, String encrypted) {
        return cipher.decrypt(encrypted, context(userId));
    }

    private static String context(String userId) {
        return "secret:" + userId;
    }
}
