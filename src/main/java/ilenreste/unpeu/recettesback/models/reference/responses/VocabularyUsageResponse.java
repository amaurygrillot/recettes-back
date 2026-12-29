package ilenreste.unpeu.recettesback.models.reference.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * How many recipes use each row of the shared vocabulary, by id. A row that no recipe uses is absent. A category counts
 * the recipes filed under it, not under its subcategories: those that lose it if it is deleted.
 */
public record VocabularyUsageResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Map<String, Long> categories,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Map<String, Long> tags,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Map<String, Long> units
) {
}
