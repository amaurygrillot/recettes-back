package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A code of the caller's own second factor. */
public record TwoFactorCodeRequest(
        @NotBlank @Size(max = 32) String code
) {
    /** Written by hand: the generated one would print them, in a log or an error. */
    @Override
    public String toString() {
        return "TwoFactorCodeRequest[hidden]";
    }
}
