package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A new token, to use instead of the previous one.
 */
public record AccessTokenResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String accessToken
) {
}
