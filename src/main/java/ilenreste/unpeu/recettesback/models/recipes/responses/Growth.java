package ilenreste.unpeu.recettesback.models.recipes.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * How many there are, of what exists today: something deleted since is no longer counted, whenever that was.
 *
 * @param total at the end of the period
 * @param added how many of them came during it
 */
public record Growth(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long total,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        Long added
) {
}
