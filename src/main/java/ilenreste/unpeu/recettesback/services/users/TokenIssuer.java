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

    static final Duration LIFETIME = Duration.ofHours(1);

    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final Clock clock;

    public TokenIssuer(JwtEncoder jwtEncoder, JwtProperties properties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.issuer = properties.issuer();
        this.clock = clock;
    }

    public String issue(CustomUserDetails member) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plus(LIFETIME))
                .subject(member.getUsername())
                .claim(USER_ID_CLAIM, member.getId())
                .claim(ROLES_CLAIM, member.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .toList())
                .claim(TOKEN_VERSION_CLAIM, member.getTokenVersion())
                .build();
        log.debug("Issuing a token of version {} for user {}", member.getTokenVersion(), member.getId());
        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
