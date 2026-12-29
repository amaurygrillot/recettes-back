package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.net.URI;

/** Every way the second factor refuses a request, each with a {@code type} for a client to switch on. */
@Getter
public enum TwoFactorProblem {

    /** The password is right, a code is needed: the answer carries the token to send it with. */
    LOGIN_CODE_REQUIRED(HttpStatus.FORBIDDEN, "two-factor-required", "Two-factor code required",
            "Your password is right. Send the code of your authenticator application."),
    /** An administrator must protect their account first: the answer to a login carries the token to do so with. */
    SETUP_REQUIRED(HttpStatus.FORBIDDEN, "two-factor-setup-required", "Two-factor setup required",
            "An administrator's account must be protected by a second factor. Set it up first."),
    /** 401, unlike {@link #CODE_INVALID}: nobody is logged in yet. */
    LOGIN_CODE_INVALID(HttpStatus.UNAUTHORIZED, "two-factor-code-invalid", "Invalid code",
            "This code does not work, or was already used."),
    CODE_INVALID(HttpStatus.FORBIDDEN, "two-factor-code-invalid", "Invalid code",
            "This code does not work, or was already used."),
    LOGIN_EXPIRED(HttpStatus.UNAUTHORIZED, "two-factor-login-expired", "Login expired",
            "Too much time has passed since your password. Log in again."),
    /** A dangerous action sent without its code. */
    CODE_REQUIRED(HttpStatus.FORBIDDEN, "two-factor-code-required", "Two-factor code required",
            "This action needs a fresh code in the X-Two-Factor-Code header."),
    SETUP_EXPIRED(HttpStatus.CONFLICT, "two-factor-setup-expired", "Setup expired",
            "This setup is no longer valid. Start again with a new QR code."),
    NOT_ACTIVE(HttpStatus.CONFLICT, "two-factor-not-active", "Two-factor not active",
            "No second factor is active on this account."),
    MANDATORY(HttpStatus.CONFLICT, "two-factor-mandatory", "Two-factor mandatory",
            "An administrator's second factor cannot be turned off."),
    ADMIN_SESSION_CLOSED(HttpStatus.FORBIDDEN, "admin-session-closed", "Administration closed",
            "The administration has closed. Send a new code to reopen it."),
    /** The server has no encryption key: a configuration to complete, not a momentary overload. */
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "two-factor-unavailable", "Two-factor unavailable",
            "The second factor is not configured on this server.");

    private final HttpStatus status;
    private final URI type;
    private final String title;
    private final String detail;

    TwoFactorProblem(HttpStatus status, String type, String title, String detail) {
        this.status = status;
        this.type = URI.create("urn:recettes:problem:" + type);
        this.title = title;
        this.detail = detail;
    }
}
