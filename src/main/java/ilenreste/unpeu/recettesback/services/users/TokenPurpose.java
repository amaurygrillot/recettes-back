package ilenreste.unpeu.recettesback.services.users;

import lombok.Getter;

import java.time.Duration;
import java.util.List;

/**
 * What a token that is not an ordinary login may be used for, and only that: {@code JwtAuthenticationFilter} refuses
 * it everywhere else.
 */
@Getter
public enum TokenPurpose {

    /** To be sent with a code to finish a login; never accepted as a bearer token. */
    TWO_FACTOR_LOGIN(Duration.ofMinutes(15), List.of()),
    /** A bearer token for {@code /users/two-factor/setup} alone, for a login that waits for it. */
    TWO_FACTOR_SETUP(Duration.ofMinutes(15), List.of(TokenIssuer.SETUP_ROLE)),
    /**
     * A bearer token for {@code /mcp} alone. Longer than a login, because an MCP client cannot ask for a code when it
     * runs out; which is why it opens nothing else, and only the owner of the site gets one (docs/mcp-server.md).
     */
    MCP(Duration.ofHours(12), List.of(AccountRoles.ADMIN, AccountRoles.EXPLOITATION, TokenIssuer.MCP_ROLE));

    private final Duration lifetime;
    /** What the token claims, whatever the roles of the account. */
    private final List<String> roles;

    TokenPurpose(Duration lifetime, List<String> roles) {
        this.lifetime = lifetime;
        this.roles = roles;
    }
}
