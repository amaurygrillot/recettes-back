package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The site in figures, the visits apart ({@code GET /admin/visits}).
 *
 * @param pendingRegistrations how many accounts wait for an approval, now
 * @param members              the approved accounts
 * @param lists                the lists of all the members: only ever counted, they are private
 * @param createdRecipes       the recipes created each day
 */
public record DashboardResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        ComparedPeriod period,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long pendingRegistrations,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Growth members,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Growth recipes,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Growth lists,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        DailyComparison createdRecipes
) {
}
