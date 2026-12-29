package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.RecoveryCodeEntity;
import ilenreste.unpeu.recettesback.repositories.users.RecoveryCodesRepository;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The ten codes that replace a lost phone, each once. Forty random bits: out of reach of guessing online, where the
 * attempts are limited, and offline, where the hash is keyed ({@link TwoFactorCipher#hash}).
 */
@Component
public class RecoveryCodes {

    static final int COUNT = 10;
    private static final int HALF_LENGTH = 4;
    /** Without 0, 1, i, l and o, which are misread once copied on paper. */
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

    private final SecureRandom random = new SecureRandom();
    private final RecoveryCodesRepository repository;
    private final TwoFactorCipher cipher;

    public RecoveryCodes(RecoveryCodesRepository repository, TwoFactorCipher cipher) {
        this.repository = repository;
        this.cipher = cipher;
    }

    /** Ten new codes, {@code 7f3k-92mq}. Not stored: see {@link #replaceAll}. */
    List<String> generate() {
        return Stream.generate(() -> half() + "-" + half()).distinct().limit(COUNT).toList();
    }

    List<String> hashesOf(String userId, List<String> codes) {
        return codes.stream().map(code -> hash(userId, code)).toList();
    }

    /** From now on these codes work, and no other. Joins the caller's transaction. */
    void replaceAll(String userId, List<String> hashes) {
        repository.deleteAllOf(userId);
        repository.saveAll(hashes.stream().map(hash -> new RecoveryCodeEntity(userId, hash)).toList());
    }

    /** @return whether the code was one of theirs; it no longer is */
    boolean use(String userId, String code) {
        return repository.use(userId, hash(userId, code)) == 1;
    }

    int countOf(String userId) {
        return repository.countByUserId(userId);
    }

    void deleteAll(String userId) {
        repository.deleteAllOf(userId);
    }

    /** Typed with or without its dash, in any case. */
    private String hash(String userId, String code) {
        return cipher.hash(userId + ':' + code.replaceAll("[\\s-]", "").toLowerCase(Locale.ROOT));
    }

    private String half() {
        StringBuilder half = new StringBuilder();
        random.ints(HALF_LENGTH, 0, ALPHABET.length()).forEach(index -> half.append(ALPHABET.charAt(index)));
        return half.toString();
    }
}
