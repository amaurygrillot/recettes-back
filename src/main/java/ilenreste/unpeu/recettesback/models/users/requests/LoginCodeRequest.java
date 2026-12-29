package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The second step of a login: what the first one answered, and a code. */
public record LoginCodeRequest(
        @NotBlank @Size(max = 4000) String twoFactorToken,
        @NotBlank @Size(max = 32) String code
) {
    /** Written by hand: the generated one would print them, in a log or an error. */
    @Override
    public String toString() {
        return "LoginCodeRequest[hidden]";
    }
}
