package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A line of the administrators' list of members. The e-mail and the real name are on {@link MemberResponse} only.
 *
 * @param lastLoginOn the day, never the time; null when they have not logged in since it is recorded
 */
public record MemberSummaryResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String username,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean admin,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Boolean suspended,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long recipeCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long listCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        LocalDate lastLoginOn
) {
}
