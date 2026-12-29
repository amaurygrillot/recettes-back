package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The recovery codes are put away: activate. */
public record CompleteTwoFactorSetupRequest(
        @NotBlank @Size(max = 4000) String setupToken
) {
    /** Written by hand: the generated one would print them, in a log or an error. */
    @Override
    public String toString() {
        return "CompleteTwoFactorSetupRequest[hidden]";
    }
}
