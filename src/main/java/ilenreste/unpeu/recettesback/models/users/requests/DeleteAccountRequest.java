package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.constraints.NotBlank;

/**
 * {@code POST /users/delete}: the account's current password, as confirmation that the caller is its holder and not
 * merely somebody holding its token. See docs/account-deletion.md.
 */
public record DeleteAccountRequest(
        @NotBlank
        String currentPassword
) {
}
