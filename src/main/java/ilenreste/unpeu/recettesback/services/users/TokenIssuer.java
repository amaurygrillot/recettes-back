package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import ilenreste.unpeu.recettesback.properties.JwtProperties;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Issues the token of a member who just logged in. The claims it writes are the ones the rest of the API reads back:
 * {@code userId} (who), {@code roles} (what they may do), {@code tokenVersion} (whether their sessions were ended
 * since, see {@link AccountTokenValidator}), and {@code iss}, this environment's name, required back by the
 * {@code JwtDecoder}. See docs/token-revocation.md.
 */
@Log4j2
@Component
public class TokenIssuer {

    public static final String USER_ID_CLAIM = "userId";
    public static final String ROLES_CLAIM = "roles";
    public static final String TOKEN_VERSION_CLAIM = "tokenVersion";
    /** Only on a token that is not a login: what it is for ({@link TokenPurpose}). */
    public static final String PURPOSE_CLAIM = "purpose";
    /** The only role of a {@link TokenPurpose#TWO_FACTOR_SETUP} token; not one of the {@code roles} table. */
    public static final String SETUP_ROLE = "TWO_FACTOR_SETUP";
    /** What tells a {@link TokenPurpose#MCP} token from the owner's ordinary login; not in the table either. */
    public static final String MCP_ROLE = "MCP";

    static final Duration LIFETIME = Duration.ofHours(1);

    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final Clock clock;

    public TokenIssuer(JwtEncoder jwtEncoder, JwtProperties properties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.issuer = properties.issuer();
        this.clock = clock;
    }

    /** @param tokenId what an administration session is tied to ({@link AdminSpace}) */
    public String issue(CustomUserDetails member, String tokenId) {
        List<String> roles = member.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        log.debug("Issuing a token of version {} for user {}", member.getTokenVersion(), member.getId());
        return encode(claimsOf(member, LIFETIME).id(tokenId).claim(ROLES_CLAIM, roles));
    }

    /**
     * For something else than a login: it carries the roles of its purpose, not the member's, and
     * {@code JwtAuthenticationFilter} refuses it everywhere but where its purpose says.
     */
    public String issueFor(TokenPurpose purpose, CustomUserDetails member) {
        log.debug("Issuing a {} token for user {}", purpose, member.getId());
        return encode(claimsOf(member, purpose.getLifetime())
                .claim(PURPOSE_CLAIM, purpose.name())
                .claim(ROLES_CLAIM, purpose.getRoles()));
    }

    private JwtClaimsSet.Builder claimsOf(CustomUserDetails member, Duration lifetime) {
        Instant now = clock.instant();
        return JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plus(lifetime))
                .subject(member.getUsername())
                .claim(USER_ID_CLAIM, member.getId())
                .claim(TOKEN_VERSION_CLAIM, member.getTokenVersion());
    }

    private String encode(JwtClaimsSet.Builder claims) {
        return jwtEncoder.encode(JwtEncoderParameters.from(claims.build())).getTokenValue();
    }
}
