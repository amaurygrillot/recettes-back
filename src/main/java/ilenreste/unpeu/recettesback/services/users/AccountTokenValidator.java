package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Refuses a token whose account no longer exists, or whose sessions were ended since it was issued, as if it had
 * expired.
 * <p>
 * Tokens are self-contained and live an hour. Without this check a token of a deleted account still authenticated
 * (docs/account-deletion.md), and a token stolen before a password change kept working until it expired (security
 * audit SEC-010, docs/token-revocation.md). Each token carries the {@code tokenVersion} of its account when it was
 * issued; a password change, a reset and « log out everywhere » raise the account's, so every older token fails here.
 * <p>
 * Added to the {@code JwtDecoder}'s validators ({@code JwtIssuerConfig}), a failure here is a
 * {@code JwtValidationException} like any broken token, so {@code JwtAuthenticationFilter} answers 401 and the
 * credential routes ignore it. A token with no {@code userId} claim names no account and is refused too: this API never
 * issues one. A token without a {@code tokenVersion} was issued before the version existed, and counts as version 0.
 * <p>
 * The cost is one primary-key lookup of one column per authenticated request.
 */
@Log4j2
@Component
public class AccountTokenValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error NO_SUCH_ACCOUNT = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
            "The account of this token no longer exists.", null);
    private static final OAuth2Error REVOKED = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
            "This token was revoked: log in again.", null);

    private final UsersRepository usersRepository;

    public AccountTokenValidator(UsersRepository usersRepository) {
        this.usersRepository = usersRepository;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        String userId = token.getClaimAsString(TokenIssuer.USER_ID_CLAIM);
        Optional<Integer> currentVersion = userId == null
                ? Optional.empty()
                : usersRepository.findTokenVersionById(userId);
        if (currentVersion.isEmpty()) {
            log.info("Refusing a token of account {}: it no longer exists", userId);
            return OAuth2TokenValidatorResult.failure(NO_SUCH_ACCOUNT);
        }
        if (versionOf(token) < currentVersion.get()) {
            log.info("Refusing a token of account {}: its sessions were ended after it was issued", userId);
            return OAuth2TokenValidatorResult.failure(REVOKED);
        }
        return OAuth2TokenValidatorResult.success();
    }

    private static long versionOf(Jwt token) {
        Object version = token.getClaim(TokenIssuer.TOKEN_VERSION_CLAIM);
        return version instanceof Number number ? number.longValue() : 0;
    }
}
