package ilenreste.unpeu.recettesback.bootstrap;

import ilenreste.unpeu.recettesback.properties.TwoFactorProperties;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.services.users.TwoFactorCipher;
import ilenreste.unpeu.recettesback.services.users.TwoFactorSecrets;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Stops the startup when the encryption key is missing or is not the one the stored secrets were encrypted with: the
 * application would run, and nobody protected by a second factor could log in any more. See docs/two-factor.md.
 */
@Log4j2
@Component
public class TwoFactorKeyCheck implements ApplicationRunner {

    private final TwoFactorRepository repository;
    private final TwoFactorSecrets secrets;
    private final TwoFactorCipher cipher;
    private final TwoFactorProperties properties;

    public TwoFactorKeyCheck(TwoFactorRepository repository, TwoFactorSecrets secrets, TwoFactorCipher cipher,
                             TwoFactorProperties properties) {
        this.repository = repository;
        this.secrets = secrets;
        this.cipher = cipher;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!cipher.isAvailable()) {
            if (properties.requiredForAdmins()) {
                throw new IllegalStateException(
                        "ADMIN_TWO_FACTOR_REQUIRED needs TWO_FACTOR_ENCRYPTION_KEY, see docs/two-factor.md");
            }
            if (repository.count() > 0) {
                throw new IllegalStateException(
                        "TWO_FACTOR_ENCRYPTION_KEY is missing while accounts have a second factor, see "
                                + "docs/two-factor.md");
            }
            log.warn("No TWO_FACTOR_ENCRYPTION_KEY: nobody can set up a second factor");
            return;
        }
        repository.findFirstBy().ifPresent(stored -> {
            try {
                secrets.decrypt(stored.getUserId(), stored.getEncryptedSecret());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                        "TWO_FACTOR_ENCRYPTION_KEY is not the key the stored secrets were encrypted with", e);
            }
        });
        log.info("Second factor available, {} for administrators",
                properties.requiredForAdmins() ? "mandatory" : "optional");
    }
}
