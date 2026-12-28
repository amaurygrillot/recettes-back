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
    private final ClientAddressResolver clientAddress;

    public LoginService(AuthenticationManager authenticationManager, AuthenticationRateLimiter rateLimiter,
                        ClientAddressResolver clientAddress) {
        this.authenticationManager = authenticationManager;
        this.rateLimiter = rateLimiter;
        this.clientAddress = clientAddress;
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
            // A success is logged too (security audit SEC-009): "who logged in, from where" is the first question of
            // a member reporting a hijacked account. By id, never by username (docs/security-logging.md).
            log.info("Login succeeded for user {} from {}", userIdOf(authentication), clientAddress.currentAddress());
            return authentication;
        } catch (AuthenticationException failure) {
            // Not the username typed: it is sometimes the password, typed in the wrong field.
            log.info("Login refused from {}: {}", clientAddress.currentAddress(), failure.getClass().getSimpleName());
            rateLimiter.recordLoginFailure(username);
            throw failure;
        }
    }

    /**
     * Checked <em>after</em> the password, unlike {@code enabled}, which Spring Security checks before it: telling a
     * waiting account apart is only safe once the caller has proved they own it.
     */
    private static String userIdOf(Authentication authentication) {
        return authentication.getPrincipal() instanceof CustomUserDetails user ? user.getId() : "unknown";
    }

    private static void requireApproved(Authentication authentication) {
        if (authentication.getPrincipal() instanceof CustomUserDetails user && !user.isApproved()) {
            log.info("Login refused: account {} waits for approval", user.getId());
            throw new AccountPendingApprovalException();
        }
    }
}
