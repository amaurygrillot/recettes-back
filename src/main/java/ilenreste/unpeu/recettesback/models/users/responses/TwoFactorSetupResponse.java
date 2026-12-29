package ilenreste.unpeu.recettesback.models.users.responses;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What to put in the phone, and what to send back with its first code. Nothing is stored yet.
 *
 * @param secret     the key to type by hand, in base32
 * @param otpauthUri what the QR code says
 */
public record TwoFactorSetupResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String secret,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String otpauthUri,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        String setupToken
) {
}
