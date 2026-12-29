package ilenreste.unpeu.recettesback.services.users;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.OptionalLong;

/**
 * The six digits an authenticator application shows (RFC 6238, with the parameters every application supports: SHA-1,
 * six digits, thirty seconds). Written here rather than taken from a library: it is one HMAC, and the RFC's own test
 * vectors check it. SHA-1 is what the applications implement, and HMAC does not suffer from its collisions.
 */
final class TotpCodes {

    static final int PERIOD_SECONDS = 30;
    private static final String ALGORITHM = "HmacSHA1";
    private static final int MODULUS = 1_000_000;

    /** One step of tolerance each way: a phone's clock is rarely right to the second, and typing takes time. */
    private static final int TOLERATED_STEPS = 1;

    private TotpCodes() {
    }

    /** @return the step whose code this is, among the current one and its neighbours; empty if it is none of theirs */
    static OptionalLong matchingStep(byte[] secret, String code, Instant now) {
        long current = Math.floorDiv(now.getEpochSecond(), PERIOD_SECONDS);
        for (long step = current - TOLERATED_STEPS; step <= current + TOLERATED_STEPS; step++) {
            if (sameCode(codeAt(secret, step), code)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    static String codeAt(byte[] secret, long step) {
        byte[] hash = hmac(secret, ByteBuffer.allocate(Long.BYTES).putLong(step).array());
        int offset = hash[hash.length - 1] & 0x0f;
        int number = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & Integer.MAX_VALUE;
        return "%06d".formatted(number % MODULUS);
    }

    /** In constant time, so that the answer's delay does not tell how many digits were right. */
    private static boolean sameCode(String expected, String typed) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), typed.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] hmac(byte[] secret, byte[] message) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            return mac.doFinal(message);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
