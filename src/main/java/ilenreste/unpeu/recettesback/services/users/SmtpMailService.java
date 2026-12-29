package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.properties.RetentionProperties;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * The e-mails of the site, in French and in the « tu » every text of the interface uses (docs/account-notices.md).
 * Plain text: a notice that a password changed must be read whatever the mail client shows, and has nothing to format.
 */
@Log4j2
@Service
public class SmtpMailService implements MailService {

    private static final String SIGNATURE = "\n— Mijotine\n";

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String resetPasswordUrl;
    private final long resetTokenExpiryMinutes;
    private final String contactAddress;
    private final long pendingAccountDays;

    public SmtpMailService(
            JavaMailSender mailSender,
            @Value("${app.mail.from}") String fromAddress,
            @Value("${app.password-reset.frontend-reset-url}") String resetPasswordUrl,
            @Value("${app.password-reset.token-expiry-minutes:10}") long resetTokenExpiryMinutes,
            @Value("${app.mail.contact}") String contactAddress,
            RetentionProperties retention
    ) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.resetPasswordUrl = resetPasswordUrl;
        this.resetTokenExpiryMinutes = resetTokenExpiryMinutes;
        this.contactAddress = contactAddress;
        this.pendingAccountDays = retention.pendingAccount().toDays();
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String resetToken) {
        // Values passed as URI variables, not inline: encode() then encodes them strictly, every character outside
        // the unreserved set included. Inline, a "+" stays as it is and the front end reads it as a space, so a
        // plus-address could never reset its password (security audit SEC-031).
        String link = UriComponentsBuilder.fromUriString(resetPasswordUrl)
                .queryParam("token", "{token}")
                .queryParam("email", "{email}")
                .encode()
                .buildAndExpand(resetToken, toEmail)
                .toUriString();

        // Never log the link/token: it is a bearer credential for the reset flow.
        log.info("Sending password reset email");
        send(toEmail, "Choisis un nouveau mot de passe Mijotine", """
                Bonjour,

                Quelqu'un, sans doute toi, a demandé à changer le mot de passe de ton compte Mijotine.

                Pour en choisir un nouveau, ouvre ce lien. Il est valable %d minutes et ne sert qu'une fois :

                %s

                Si tu n'as rien demandé, ignore cet e-mail : ton mot de passe ne change pas.
                """.formatted(resetTokenExpiryMinutes, link), "password reset email");
    }

    @Override
    public void sendAccountChangeNotice(String toEmail, Set<AccountChange> changes) {
        log.info("Sending an account change notice");
        send(toEmail, subjectOf(changes), """
                Bonjour,

                %s
                Si c'est toi, tu n'as rien à faire.

                Si ce n'est pas toi, quelqu'un a sans doute accès à ton compte. %s
                """.formatted(whatChanged(changes), whatToDo(changes)), "account change notice");
    }

    @Override
    public void sendAdminNamedNotice(String toEmail) {
        log.info("Sending an administrator's welcome");
        send(toEmail, "Tu es maintenant admin de Mijotine", """
                Bonjour,

                Tu fais maintenant partie des admins de Mijotine : tu peux valider les comptes, t'occuper des membres \
                et modérer les recettes.

                L'espace admin s'ouvrira à ta prochaine connexion. Il est protégé par la double authentification : si \
                tu ne l'as pas encore activée, mets-la en place avec une application de codes sur ton téléphone.

                Si tu ne t'y attendais pas, écris à %s.
                """.formatted(contactAddress), "administrator's welcome");
    }

    @Override
    public void sendAccountApprovedNotice(String toEmail) {
        log.info("Sending a new member's welcome");
        send(toEmail, "Bienvenue sur Mijotine", """
                Bonjour,

                Ton compte Mijotine est validé : tu peux maintenant te connecter, ajouter tes recettes et ranger \
                celles des autres dans tes listes.

                À tout de suite en cuisine !
                """, "new member's welcome");
    }

    @Override
    public void sendRegistrationNotice(String toEmail) {
        log.info("Sending a registration notice");
        send(toEmail, "Un compte attend ta validation sur Mijotine", """
                Bonjour,

                Quelqu'un vient de s'inscrire sur Mijotine et attend qu'un admin valide son compte.

                Va dans l'espace admin, à la page « Comptes en attente ». Sans réponse, le compte est supprimé au \
                bout de %d jours.

                Tu ne recevras pas d'autre e-mail tant que quelqu'un attend.
                """.formatted(pendingAccountDays), "registration notice");
    }

    private static String subjectOf(Set<AccountChange> changes) {
        if (changes.equals(Set.of(AccountChange.PASSWORD_RESET))) {
            return "Ton mot de passe Mijotine a été réinitialisé";
        }
        if (changes.equals(Set.of(AccountChange.PASSWORD))) {
            return "Ton mot de passe Mijotine a changé";
        }
        return "Ton compte Mijotine a changé";
    }

    /** One line per change, in the order of the enum, so that a combined change reads as a list. */
    private static String whatChanged(Set<AccountChange> changes) {
        String lines = changes.stream().sorted()
                .map(change -> "- " + describe(change))
                .collect(Collectors.joining(" ;\n"));
        return "Sur ton compte Mijotine, ceci vient de changer :\n\n" + lines + ".\n";
    }

    private static String describe(AccountChange change) {
        return switch (change) {
            case PASSWORD -> "ton mot de passe";
            case EMAIL -> "ton adresse e-mail : les e-mails du site partent désormais vers la nouvelle, plus vers "
                    + "celle-ci";
            case USERNAME -> "ton nom d'utilisateur, celui que tu tapes pour te connecter";
            case PASSWORD_RESET -> "ton mot de passe, avec le lien « Mot de passe oublié »";
            case TWO_FACTOR_ENABLED -> "la double authentification, qui vient d'être activée";
            case TWO_FACTOR_DISABLED -> "la double authentification, qui vient d'être désactivée";
            case TWO_FACTOR_RESET -> "la double authentification, qu'un admin vient de remettre à zéro : ton mot de "
                    + "passe suffit pour te connecter, en attendant que tu la réactives";
            case TWO_FACTOR_PHONE -> "le téléphone qui donne tes codes de connexion";
        };
    }

    /**
     * After an e-mail change this address no longer receives the reset link, so « choose a new password » cannot be
     * the advice: only the administrator can give the account back.
     */
    private String whatToDo(Set<AccountChange> changes) {
        if (changes.contains(AccountChange.EMAIL)) {
            return "Écris tout de suite à %s pour qu'on te rende ton compte.".formatted(contactAddress);
        }
        return """
                Choisis tout de suite un nouveau mot de passe avec « Mot de passe oublié » sur la page de connexion, \
                puis écris à %s.""".formatted(contactAddress);
    }

    /**
     * Best-effort: a delivery failure is logged and swallowed. For the reset e-mail, letting it surface (as a 500) would
     * tell an attacker the address exists — see the contract on {@link MailService#sendPasswordResetEmail}. For a notice,
     * the change it announces has already been committed and must not look failed.
     */
    private void send(String toEmail, String subject, String body, String what) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(toEmail);
        message.setSubject(subject);
        message.setText(body + SIGNATURE);
        try {
            mailSender.send(message);
        } catch (MailException mailException) {
            log.error("Failed to send {}", what, mailException);
        }
    }
}
