package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The first code of the phone being set up. */
public record VerifyTwoFactorSetupRequest(
        @NotBlank @Size(max = 4000) String setupToken,
        @NotBlank @Size(max = 32) String code
) {
    /** Written by hand: the generated one would print them, in a log or an error. */
    @Override
    public String toString() {
        return "VerifyTwoFactorSetupRequest[hidden]";
    }
}
