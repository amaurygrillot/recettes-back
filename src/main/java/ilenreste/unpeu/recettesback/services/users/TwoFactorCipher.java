package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.properties.TwoFactorProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Everything done with {@code TWO_FACTOR_ENCRYPTION_KEY}, which is not in the database: whoever only has the database,
 * or a backup of it, can neither compute a member's codes nor find a recovery code by trying them all.
 * <p>
 * AES-256-GCM, whose tag also refuses what was altered. The {@code context} (which account, for what) is authenticated
 * with it, so that a value copied onto another account's row does not decrypt there. See docs/two-factor.md.
 */
@Component
public class TwoFactorCipher {

    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final String MAC = "HmacSHA256";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKey encryptionKey;
    private final SecretKey hashingKey;

    public TwoFactorCipher(TwoFactorProperties properties) {
        if (properties.hasEncryptionKey()) {
            byte[] key = decodeKey(properties.encryptionKey());
            this.encryptionKey = new SecretKeySpec(key, "AES");
            // A key of its own, derived: the same one should not serve two algorithms.
            this.hashingKey = new SecretKeySpec(mac(new SecretKeySpec(key, MAC), "recovery-codes"), MAC);
        } else {
            this.encryptionKey = null;
            this.hashingKey = null;
        }
    }

    public boolean isAvailable() {
        return encryptionKey != null;
    }

    /** @throws TwoFactorException (503) the server has no key */
    public String encrypt(byte[] clear, String context) {
        requireKey();
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, iv, context).doFinal(clear);
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * @throws IllegalArgumentException this was not encrypted with this key for this context, or was altered
     * @throws TwoFactorException       (503) the server has no key
     */
    public byte[] decrypt(String encrypted, String context) {
        requireKey();
        byte[] bytes = Base64.getUrlDecoder().decode(encrypted);
        if (bytes.length <= IV_BYTES) {
            throw new IllegalArgumentException("Too short to have been encrypted here");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        byte[] iv = new byte[IV_BYTES];
        buffer.get(iv);
        byte[] content = new byte[buffer.remaining()];
        buffer.get(content);
        try {
            return cipher(Cipher.DECRYPT_MODE, iv, context).doFinal(content);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Not encrypted with this key for this use", e);
        }
    }

    /** A keyed hash, as 64 hexadecimal characters. */
    public String hash(String value) {
        requireKey();
        return HexFormat.of().formatHex(mac(hashingKey, value));
    }

    private Cipher cipher(int mode, byte[] iv, String context) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(mode, encryptionKey, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private void requireKey() {
        if (!isAvailable()) {
            throw new TwoFactorException(TwoFactorProblem.UNAVAILABLE);
        }
    }

    private static byte[] mac(SecretKey key, String value) {
        try {
            Mac mac = Mac.getInstance(MAC);
            mac.init(key);
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A key that cannot be used stops the startup, like JWT_PRIVATE_KEY. The message never quotes it. */
    private static byte[] decodeKey(String base64) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("TWO_FACTOR_ENCRYPTION_KEY is not base64, see docs/two-factor.md");
        }
        if (key.length != KEY_BYTES) {
            throw new IllegalStateException("TWO_FACTOR_ENCRYPTION_KEY must be 32 bytes long, see docs/two-factor.md");
        }
        return key;
    }
}
