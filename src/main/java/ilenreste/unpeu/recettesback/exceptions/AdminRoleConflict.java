package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;

import java.net.URI;

/** Why an administrator's rights cannot be given or removed: each a {@code 409} with a {@code type} of its own. */
@Getter
public enum AdminRoleConflict {

    ALREADY_ADMIN("already-admin", "Already an administrator", "This member is already an administrator."),
    /** Still waiting for approval, or disabled: it could not log in to use the rights. */
    ACCOUNT_NOT_ACTIVE("account-not-active", "Account not active",
            "Only an approved and enabled account can be made an administrator."),
    /** Which is also what keeps at least one administrator: it always takes two to remove one. */
    OWN_RIGHTS("own-admin-rights", "Your own rights",
            "You cannot remove your own rights. Ask another administrator."),
    /** Says that it is protected and not why: the role behind it is nobody's business. */
    PROTECTED_ACCOUNT("protected-account", "Protected account", "This account cannot be changed here.");

    private final URI type;
    private final String title;
    private final String detail;

    AdminRoleConflict(String slug, String title, String detail) {
        this.type = URI.create("urn:recettes:problem:" + slug);
        this.title = title;
        this.detail = detail;
    }
}
