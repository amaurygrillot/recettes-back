package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * The limits on the flows that take a credential or send an e-mail without a token: logging in, registering, asking
 * for a password-reset e-mail and applying a reset. Why each exists and why these numbers: {@code docs/rate-limiting.md}.
 *
 * @param loginFailuresPerAccountAndAddress failed logins for one username from one client address. Keyed on the pair,
 *                                          so that someone guessing from elsewhere never locks the real member out
 * @param loginAttemptsPerAddress           every login attempt from one address, whatever the username: what stops
 *                                          one address spraying one password over many usernames
 * @param registrationsPerAddress           account creations attempted from one address
 * @param resetRequestsPerAddress           reset e-mails asked for from one address
 * @param resetRequestsPerEmail             reset e-mails asked for one address, from anywhere: what keeps the site from
 *                                          being used to flood someone's mailbox
 * @param resetApplicationsPerAddress       reset tokens tried from one address
 * @param codeFailuresPerAccount            wrong second-factor codes for one account, from anywhere
 * @param dailyCodeFailuresPerAccount       the same over a day: what makes guessing six digits hopeless
 */
@ConfigurationProperties(prefix = "app.auth-rate-limit")
public record AuthRateLimitProperties(
        Allowance loginFailuresPerAccountAndAddress,
        Allowance loginAttemptsPerAddress,
        Allowance registrationsPerAddress,
        Allowance resetRequestsPerAddress,
        Allowance resetRequestsPerEmail,
        Allowance resetApplicationsPerAddress,
        Allowance codeFailuresPerAccount,
        Allowance dailyCodeFailuresPerAccount
) {

    /** {@code limit} events inside a rolling {@code window}. */
    public record Allowance(int limit, Duration window) {
    }
}
