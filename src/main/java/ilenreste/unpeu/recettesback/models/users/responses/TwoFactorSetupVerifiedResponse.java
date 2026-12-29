package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * The phone is right: the ten recovery codes, shown this once, and what to send back once they are put away.
 */
public record TwoFactorSetupVerifiedResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> recoveryCodes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String setupToken
) {
}
