package ilenreste.unpeu.recettesback.services.users;

import java.util.Set;

public interface MailService {

    /**
     * Sends the user a link letting them choose a new password.
     * <p>
     * Best-effort: implementations must not propagate delivery failures (e.g.
     * an SMTP outage) to the caller. {@code PasswordResetService.requestReset}
     * responds identically whether or not an email is registered, and doing so
     * only holds if a transient mail failure is indistinguishable from success
     * to the caller — otherwise it becomes an oracle for which addresses have
     * accounts, since this method is only ever invoked for a registered email.
     *
     * @param toEmail    the recipient's address
     * @param resetToken the raw (unhashed) one-time reset token
     */
    void sendPasswordResetEmail(String toEmail, String resetToken);

    /**
     * Tells the holder of an account that some of its credentials changed, with what to do if it was not them
     * (security audit SEC-030). Best-effort as well: the change has already been committed when this is called.
     *
     * @param toEmail the address the account had before the change
     * @param changes what changed, never empty
     */
    void sendAccountChangeNotice(String toEmail, Set<AccountChange> changes);

    /** Tells a member that they are an administrator now, and what comes next. Best-effort, after the commit too. */
    void sendAdminNamedNotice(String toEmail);

    /** Tells a new member that they can log in, now that they are approved. Best-effort, after the commit too. */
    void sendAccountApprovedNotice(String toEmail);

    /** Tells an administrator that an account waits for approval, not whose. Best-effort, after the commit. */
    void sendRegistrationNotice(String toEmail);
}
