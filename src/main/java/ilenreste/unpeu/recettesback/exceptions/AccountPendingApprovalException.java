package ilenreste.unpeu.recettesback.exceptions;

import java.net.URI;

/**
 * The password is right, but no administrator has approved the account yet - {@code 403 Forbidden}: the caller is who
 * they say, and is not let in yet. A {@code type} of its own, so that a client tells it apart from a wrong role
 * without reading a message. See docs/account-approval.md.
 */
public class AccountPendingApprovalException extends RuntimeException {

    public static final URI TYPE = URI.create("urn:recettes:problem:account-pending-approval");
    public static final String TITLE = "Account pending approval";

    public AccountPendingApprovalException() {
        super("Your account is waiting for an administrator's approval.");
    }
}
