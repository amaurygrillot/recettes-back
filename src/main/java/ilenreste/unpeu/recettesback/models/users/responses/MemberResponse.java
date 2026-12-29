package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.time.LocalDate;

/**
 * What an administrator sees of a member. Their lists are private: only how many there are.
 *
 * @param lastLoginOn      the day, never the time; null when they have not logged in since it is recorded
 * @param protectedAccount whether nobody can disable it, delete it or take its rights away here
 */
public record MemberResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String username,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String firstname,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String lastname,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean admin,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean suspended,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean protectedAccount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean twoFactorActive,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long recipeCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long listCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Instant approvedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        LocalDate lastLoginOn
) {
}
