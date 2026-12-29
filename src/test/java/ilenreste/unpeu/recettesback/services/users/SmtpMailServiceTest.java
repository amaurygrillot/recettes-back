package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.properties.RetentionProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Regression test: a delivery failure must never propagate out of
 * sendPasswordResetEmail. It's only ever invoked for a registered email
 * (see PasswordResetService.requestReset), so letting a MailException escape
 * would let a caller distinguish a registered email (500, because sending
 * failed) from an unregistered one (always 202) - defeating the whole point
 * of PasswordResetService responding identically either way.
 */
class SmtpMailServiceTest {

    private static final String RESET_URL = "http://localhost:5173/reset-password";
    private static final String CONTACT = "contact@mijotine.test";

    private JavaMailSender mailSender;
    private SmtpMailService mailService;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        mailService = new SmtpMailService(
                mailSender, "no-reply@recettes.local", RESET_URL, 10, CONTACT,
                new RetentionProperties(Duration.ofDays(30), Duration.ofDays(365), Duration.ofHours(1))
        );
    }

    @Test
    void sendPasswordResetEmail_sendsMessage_whenDeliverySucceeds() {
        mailService.sendPasswordResetEmail("jane@example.com", "raw-token");

        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    /**
     * The frontend parses {@code token} and {@code email} out of the query string, so the link's shape
     * is a contract with it. The configured URL is only the base: the test pins that the suffix is
     * appended to whatever is configured, and does not depend on the application's dev default.
     */
    @Test
    void sendPasswordResetEmail_linksToTheConfiguredFrontendPage_withTokenAndEmailInTheQuery() {
        mailService.sendPasswordResetEmail("jane@example.com", "raw-token");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sent.capture());
        assertThat(sent.getValue().getText())
                .contains(RESET_URL + "?token=raw-token&email=jane%40example.com");
    }

    /**
     * Security audit SEC-031: unencoded, the "+" of a plus-address reads as a space on the reset page, and a "&" or
     * "#" cuts the address short, so the member can never reset. The link is decoded here as a browser decodes it
     * (form encoding, where "+" is a space), which is what the front end's URLSearchParams does.
     */
    @Test
    void sendPasswordResetEmail_encodesTheEmail_soThatAPlusAddressSurvivesTheRoundTrip() {
        mailService.sendPasswordResetEmail("a+b&c#d@example.org", "raw-token");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sent.capture());
        String link = sent.getValue().getText().lines()
                .filter(line -> line.startsWith(RESET_URL))
                .findFirst().orElseThrow();
        String query = link.substring(link.indexOf('?') + 1);
        assertThat(query.split("&"))
                .extracting(parameter -> URLDecoder.decode(parameter, StandardCharsets.UTF_8))
                .containsExactly("token=raw-token", "email=a+b&c#d@example.org");
    }

    @Test
    void sendPasswordResetEmail_doesNotThrow_whenDeliveryFails() {
        doThrow(new MailSendException("smtp down")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatCode(() -> mailService.sendPasswordResetEmail("jane@example.com", "raw-token"))
                .doesNotThrowAnyException();
    }

    private SimpleMailMessage sent() {
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(sent.capture());
        return sent.getValue();
    }

    @Test
    void sendPasswordResetEmail_isInFrench_andSaysHowLongTheLinkLasts() {
        mailService.sendPasswordResetEmail("jane@example.com", "raw-token");

        SimpleMailMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Choisis un nouveau mot de passe Mijotine");
        assertThat(message.getText()).contains("valable 10 minutes", "Si tu n'as rien demandé");
    }

    /*
     * Security audit SEC-030: the notices, plain and short, in the « tu » of the interface.
     */

    @Test
    void aPasswordChangeNotice_saysWhatChanged_andHowToTakeTheAccountBack() {
        mailService.sendAccountChangeNotice("jane@example.com", Set.of(AccountChange.PASSWORD));

        SimpleMailMessage message = sent();
        assertThat(message.getTo()).containsExactly("jane@example.com");
        assertThat(message.getSubject()).isEqualTo("Ton mot de passe Mijotine a changé");
        assertThat(message.getText())
                .contains("- ton mot de passe.")
                .contains("Si c'est toi, tu n'as rien à faire.")
                .contains("« Mot de passe oublié »")
                .contains(CONTACT);
    }

    @Test
    void aResetNotice_hasItsOwnSubject() {
        mailService.sendAccountChangeNotice("jane@example.com", Set.of(AccountChange.PASSWORD_RESET));

        assertThat(sent().getSubject()).isEqualTo("Ton mot de passe Mijotine a été réinitialisé");
    }

    /** The old address no longer gets the reset link: only the administrator can give the account back. */
    @Test
    void anEmailChangeNotice_sendsTheHolderToTheContact_notToTheResetLink() {
        mailService.sendAccountChangeNotice("old@example.com",
                Set.of(AccountChange.EMAIL, AccountChange.USERNAME, AccountChange.PASSWORD));

        SimpleMailMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Ton compte Mijotine a changé");
        assertThat(message.getText())
                .contains("- ton mot de passe ;\n- ton adresse e-mail")
                .contains("- ton nom d'utilisateur, celui que tu tapes pour te connecter.")
                .contains("Écris tout de suite à " + CONTACT)
                .doesNotContain("Mot de passe oublié");
    }

    @Test
    void aSecondFactorNotice_saysWhatHappenedToIt() {
        mailService.sendAccountChangeNotice("jane@example.com", Set.of(AccountChange.TWO_FACTOR_ENABLED,
                AccountChange.TWO_FACTOR_DISABLED, AccountChange.TWO_FACTOR_PHONE));

        assertThat(sent().getText())
                .contains("- la double authentification, qui vient d'être activée ;\n")
                .contains("- la double authentification, qui vient d'être désactivée ;\n")
                .contains("- le téléphone qui donne tes codes de connexion.");
    }

    @Test
    void anAdministratorsWelcome_saysWhatComesNext() {
        mailService.sendAdminNamedNotice("jane@example.com");

        SimpleMailMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Tu es maintenant admin de Mijotine");
        assertThat(message.getText()).contains("à ta prochaine connexion", "double authentification",
                "écris à " + CONTACT);
    }

    @Test
    void aNewMembersWelcome_saysTheyCanLogIn() {
        mailService.sendAccountApprovedNotice("jane@example.com");

        SimpleMailMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Bienvenue sur Mijotine");
        assertThat(message.getText()).contains("tu peux maintenant te connecter");
    }

    @Test
    void aRegistrationNotice_saysWhereToGo_andHowLongTheAccountWaits() {
        mailService.sendRegistrationNotice("admin@example.com");

        SimpleMailMessage message = sent();
        assertThat(message.getTo()).containsExactly("admin@example.com");
        assertThat(message.getText()).contains("« Comptes en attente »", "au bout de 30 jours");
    }

    @Test
    void aNotice_doesNotThrow_whenDeliveryFails() {
        doThrow(new MailSendException("smtp down")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThatCode(() -> mailService.sendAccountChangeNotice("jane@example.com", Set.of(AccountChange.PASSWORD)))
                .doesNotThrowAnyException();
    }
}
