package ilenreste.unpeu.recettesback.models.users.requests;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Size;

/**
 * What proves the caller may set up a second factor: a code when one is active already, their password otherwise, and
 * nothing when they have just logged in to do so.
 */
public record StartTwoFactorSetupRequest(
        @JsonProperty(required = false) @Size(max = 200) String currentPassword,
        @JsonProperty(required = false) @Size(max = 32) String code
) {
    /** Written by hand: the generated one would print them, in a log or an error. */
    @Override
    public String toString() {
        return "StartTwoFactorSetupRequest[hidden]";
    }
}
