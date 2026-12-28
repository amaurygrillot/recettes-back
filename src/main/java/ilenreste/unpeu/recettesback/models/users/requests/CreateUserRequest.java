package ilenreste.unpeu.recettesback.models.users.requests;

import ilenreste.unpeu.recettesback.validation.PasswordPolicy;
import ilenreste.unpeu.recettesback.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(

        @NotBlank
        @Size(min = 3, max = 50)
        String username,
        @NotBlank
        @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
        @MaxUtf8Bytes(PasswordPolicy.MAX_UTF8_BYTES)
        String password,
        @NotBlank
        @Email
        @Size(min = 3, max = 254)
        String email,
        @Size(max = NAME_MAX_LENGTH)
        String firstname,
        @Size(max = NAME_MAX_LENGTH)
        String lastname
) {

    /**
     * A first or last name. The column holds 255; past it the insert failed with a 500 (security audit SEC-015).
     * 100 is generous for a name and is what the account form shares with registration.
     */
    public static final int NAME_MAX_LENGTH = 100;
}

