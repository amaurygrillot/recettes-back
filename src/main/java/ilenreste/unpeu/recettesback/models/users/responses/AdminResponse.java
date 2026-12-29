package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * An administrator, as the others see them.
 *
 * @param twoFactorActive   whether they have set up their codes: until then, their rights open nothing
 * @param grantedAt         null for one named by hand before this was recorded
 * @param grantedById       null when named in SQL, or by an account deleted since
 * @param grantedByUsername the same
 * @param protectedAccount  whether nobody can change this account here. Which role protects it is not said
 */
public record AdminResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String username,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean twoFactorActive,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        Instant grantedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String grantedById,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String grantedByUsername,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean protectedAccount
) {
}
