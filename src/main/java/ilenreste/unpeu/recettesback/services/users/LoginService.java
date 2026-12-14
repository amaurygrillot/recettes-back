package ilenreste.unpeu.recettesback.services.users;

import lombok.extern.log4j.Log4j2;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

/**
 * Checks a username and password, within the limits of {@link AuthenticationRateLimiter}.
 * <p>
 * The limit is checked <em>before</em> the password: a refused attempt costs no BCrypt hash, and the answer to a
 * caller over the limit is the same {@code 429} whether the password it sent was right or wrong — otherwise the limit
 * would still let it learn the password, only more slowly.
 */
@Log4j2
@Service
public class LoginService {

    private final AuthenticationManager authenticationManager;
    private final AuthenticationRateLimiter rateLimiter;

    public LoginService(AuthenticationManager authenticationManager, AuthenticationRateLimiter rateLimiter) {
        this.authenticationManager = authenticationManager;
        this.rateLimiter = rateLimiter;
    }

    /**
     * @throws ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException (429) too many attempts, see
     *                                                                             {@link AuthenticationRateLimiter}
     * @throws AuthenticationException                                             (401) unknown username, wrong
     *                                                                             password or disabled account
     */
    public Authentication authenticate(String username, String password) {
        rateLimiter.requireLoginPermit(username);
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, password));
            rateLimiter.recordLoginSuccess(username);
            return authentication;
        } catch (AuthenticationException failure) {
            log.info("Login refused: {}", failure.getClass().getSimpleName());
            rateLimiter.recordLoginFailure(username);
            throw failure;
        }
    }
}
