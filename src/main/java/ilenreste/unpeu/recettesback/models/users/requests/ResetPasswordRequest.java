package ilenreste.unpeu.recettesback.models.users.requests;

import ilenreste.unpeu.recettesback.validation.PasswordPolicy;
import ilenreste.unpeu.recettesback.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(

        @NotBlank
        @Size(min = 3, max = 254)
        String email,
        @NotBlank
        String token,
        @NotBlank
        @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
        @MaxUtf8Bytes(PasswordPolicy.MAX_UTF8_BYTES)
        String newPassword
) {
}
