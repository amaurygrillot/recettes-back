package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.AccountPendingApprovalException;
import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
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
     * @throws AccountPendingApprovalException                                     (403) the password is right, but
     *                                                                             the account waits for approval
     */
    public Authentication authenticate(String username, String password) {
        rateLimiter.requireLoginPermit(username);
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, password));
            rateLimiter.recordLoginSuccess(username);
            requireApproved(authentication);
            return authentication;
        } catch (AuthenticationException failure) {
            log.info("Login refused: {}", failure.getClass().getSimpleName());
            rateLimiter.recordLoginFailure(username);
            throw failure;
        }
    }

    /**
     * Checked <em>after</em> the password, unlike {@code enabled}, which Spring Security checks before it: telling a
     * waiting account apart is only safe once the caller has proved they own it.
     */
    private static void requireApproved(Authentication authentication) {
        if (authentication.getPrincipal() instanceof CustomUserDetails user && !user.isApproved()) {
            log.info("Login refused: account {} waits for approval", user.getId());
            throw new AccountPendingApprovalException();
        }
    }
}
