package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Ten new recovery codes, shown this once. The previous ones no longer work.
 */
public record RecoveryCodesResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> recoveryCodes
) {
}
