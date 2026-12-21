package ilenreste.unpeu.recettesback.exceptions;

import java.net.URI;

/**
 * The last administrator asked to delete their own account: nobody could approve a registration any more. A 409 with a
 * {@code type} of its own, so that a client can say why and what to do (make someone else an administrator first).
 * See docs/account-deletion.md.
 */
public class LastAdministratorException extends RuntimeException {

    public static final URI TYPE = URI.create("urn:recettes:problem:last-administrator");
    public static final String TITLE = "Last administrator";

    public LastAdministratorException() {
        super("You are the last administrator: make another account an administrator before deleting yours.");
    }
}
