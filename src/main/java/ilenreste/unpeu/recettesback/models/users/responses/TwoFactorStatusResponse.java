package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * The caller's second factor.
 *
 * @param activatedAt       null while it is not active
 * @param recoveryCodesLeft how many of the ten are not used yet
 * @param mandatory         whether it can be turned off: not by an administrator
 * @param resetByAdminAt    when an administrator turned it off, until another one is set up; null otherwise
 */
public record TwoFactorStatusResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean active,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        Instant activatedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Integer recoveryCodesLeft,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean mandatory,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        Instant resetByAdminAt
) {
}
