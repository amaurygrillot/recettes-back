package ilenreste.unpeu.recettesback.services.users;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security audit SEC-017: the reset e-mail carries a credential, so the SMTP connection must be encrypted, and to the
 * right server. Pinned here because deleting one of these lines changes nothing any other test can see: the mail is
 * still sent, only in clear when the path strips STARTTLS. See docs/password-reset.md.
 */
class MailTransportSecurityTest {

    private static final String PREFIX = "spring.mail.properties.mail.smtp.";

    @Test
    void theApplicationRequiresStartTlsAndChecksTheServerIdentity() throws IOException {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertThat(properties.getProperty(PREFIX + "starttls.enable")).isEqualTo("true");
        assertThat(properties.getProperty(PREFIX + "starttls.required")).isEqualTo("true");
        assertThat(properties.getProperty(PREFIX + "ssl.checkserveridentity")).isEqualTo("true");
    }
}
