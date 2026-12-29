package ilenreste.unpeu.recettesback.models.users.responses;

import ilenreste.unpeu.recettesback.models.users.AdminActionOutcome;
import ilenreste.unpeu.recettesback.models.users.AdminActionTargetType;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * One line of the journal of administrators' actions.
 *
 * @param actorUsername null once that account is deleted: the journal keeps ids, never names (docs/admin-actions.md)
 * @param targetId      null when the action failed before there was anything to name (a refused creation)
 * @param targetLabel   the username, title or name of the target; null once the member or the recipe is deleted
 */
public record AdminActionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Instant occurredAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        AdminActionType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        AdminActionOutcome outcome,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String actorId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String actorUsername,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        AdminActionTargetType targetType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String targetId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        String targetLabel
) {
}
