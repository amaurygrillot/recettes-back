package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * An account waiting for approval.
 *
 * @param purgedAt when it is deleted if nobody approves it by then (docs/data-retention.md)
 */
public record RegistrationResponse(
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
        Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Instant purgedAt
) {
}
