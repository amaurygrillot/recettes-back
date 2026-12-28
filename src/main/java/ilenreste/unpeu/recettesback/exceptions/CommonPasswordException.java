package ilenreste.unpeu.recettesback.exceptions;

import java.net.URI;

/**
 * A new password that is on the list of the most used ones - {@code 400 Bad Request}, with a {@code type} of its own so
 * that a client can say so on the password field: unlike the length, it cannot check this itself.
 * See docs/password-policy.md.
 */
public class CommonPasswordException extends RuntimeException {

    public static final URI TYPE = URI.create("urn:recettes:problem:common-password");
    public static final String TITLE = "Common password";

    public CommonPasswordException() {
        super("This password is one of the most used ones: choose another.");
    }
}
