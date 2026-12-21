package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Refuses a token whose account no longer exists, as if it had expired.
 * <p>
 * Tokens are self-contained and live an hour, and deleting an account does not recall them. Without this check a token
 * of a deleted account still authenticated: public reads worked and a write reached a service that looked up an account
 * that is not there — a 404 or a 500 depending on the route. Added to the {@code JwtDecoder}'s validators
 * ({@code JwtIssuerConfig}), a failure here is a {@code JwtValidationException} like any broken token, so
 * {@code JwtAuthenticationFilter} answers 401 and the credential routes ignore it.
 * <p>
 * A token with no {@code userId} claim names no account and is refused too: this API never issues one.
 * <p>
 * The cost is one primary-key lookup per authenticated request. See docs/account-deletion.md.
 */
@Log4j2
@Component
public class AccountExistsValidator implements OAuth2TokenValidator<Jwt> {

    static final String USER_ID_CLAIM = "userId";

    private static final OAuth2Error NO_SUCH_ACCOUNT = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
            "The account of this token no longer exists.", null);

    private final UsersRepository usersRepository;

    public AccountExistsValidator(UsersRepository usersRepository) {
        this.usersRepository = usersRepository;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        String userId = token.getClaimAsString(USER_ID_CLAIM);
        if (userId != null && usersRepository.existsById(userId)) {
            return OAuth2TokenValidatorResult.success();
        }
        log.info("Refusing a token of account {}: it no longer exists", userId);
        return OAuth2TokenValidatorResult.failure(NO_SUCH_ACCOUNT);
    }
}
