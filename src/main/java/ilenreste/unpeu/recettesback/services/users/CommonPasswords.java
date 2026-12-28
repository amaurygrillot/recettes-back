package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.CommonPasswordException;
import lombok.extern.log4j.Log4j2;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The passwords too common to be accepted as new ones (security audit SEC-013, docs/password-policy.md).
 * <p>
 * An offline list, {@code security/common-passwords.txt}, read once at startup: checking a password asks nothing of
 * anyone, so no part of it ever leaves the server. A missing or unreadable list stops the startup, rather than letting
 * every password through without a word.
 */
@Log4j2
@Component
public class CommonPasswords {

    static final String LIST = "security/common-passwords.txt";

    private final Set<String> passwords;

    public CommonPasswords() {
        this(new ClassPathResource(LIST));
    }

    CommonPasswords(Resource list) {
        this.passwords = read(list);
        log.info("Loaded {} common passwords to refuse", passwords.size());
    }

    /**
     * Compared lower-cased: « Password1234 » is guessed as soon as « password1234 » is.
     *
     * @throws CommonPasswordException (400) the password is on the list
     */
    public void requireUncommon(String password) {
        if (passwords.contains(password.toLowerCase(Locale.ROOT))) {
            log.info("Refusing a new password: it is on the list of common passwords");
            throw new CommonPasswordException();
        }
    }

    private static Set<String> read(Resource list) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(list.getInputStream(), StandardCharsets.UTF_8))) {
            Set<String> read = reader.lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("# "))
                    .map(line -> line.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toUnmodifiableSet());
            if (read.isEmpty()) {
                throw new IllegalStateException("The list of common passwords " + list + " is empty");
            }
            return read;
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read the list of common passwords " + list, exception);
        }
    }
}
