package ilenreste.unpeu.recettesback.filters;

import ilenreste.unpeu.recettesback.services.users.EffectiveRoles;
import ilenreste.unpeu.recettesback.services.users.TokenIssuer;
import ilenreste.unpeu.recettesback.services.users.TokenPurpose;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.log4j.Log4j2;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Authenticates when it can, and declines to decide when it cannot.
 * <p>
 * The filter runs on <strong>every</strong> request — there is no
 * {@code shouldNotFilter}. Skipping it on public routes is what would make an
 * authenticated {@code GET /recipes} blind to its own caller, and would leave
 * {@code AuditorAware} unable to see the current user on any mixed-access
 * route. {@code SecurityFilterConfig} is the single source of truth for who may
 * reach what; this filter only establishes identity.
 *
 * <table>
 *   <caption>Behaviour by credential offered</caption>
 *   <tr><td>No {@code Authorization} header</td>
 *       <td>continue unauthenticated — the chain decides</td></tr>
 *   <tr><td>Header not starting with {@code Bearer }</td>
 *       <td>continue unauthenticated — no bearer credential was offered</td></tr>
 *   <tr><td>{@code Bearer <valid>}</td><td>authenticated</td></tr>
 *   <tr><td>{@code Bearer <invalid>}</td>
 *       <td>401, except on {@link #CREDENTIAL_ENDPOINTS}</td></tr>
 * </table>
 * <p>
 * Rows two and four are different cases and must not be collapsed:
 * {@code Authorization: Basic abc} offers no bearer credential at all, while
 * {@code Bearer <garbage>} is a caller who thinks they are authenticated and is
 * not. Silently downgrading the latter to anonymous turns an expired session
 * into a confusing 403 on the next write.
 *
 * @see ilenreste.unpeu.recettesback.configuration.SecurityFilterConfig
 */
@Log4j2
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    /**
     * Routes whose entire purpose is to <em>obtain</em> a working credential.
     * On these, a broken token is ignored rather than rejected.
     * <p>
     * Rejecting them for holding a broken one is a deadlock, and not a
     * hypothetical one: a token expires after an hour, and all of them die at
     * once when the signing key changes ({@code RsaKeyConfig}). An SPA whose HTTP interceptor attaches its stored token to
     * all requests would then be 401'd on {@code POST /auth/login} itself,
     * before the controller ever runs, and could never obtain a fresh token —
     * the only escape being to clear browser storage by hand.
     * {@code PUT /users/reinit-password} is worse still: a dead session is
     * precisely why someone is on the password-reset screen.
     * <p>
     * This list is <strong>stable</strong>. It does not grow when public routes
     * are added, because a public <em>read</em> route needs nothing from it.
     */
    private static final List<RequestMatcher> CREDENTIAL_ENDPOINTS = List.of(
            PathPatternRequestMatcher.withDefaults()
                    .matcher(HttpMethod.POST, "/auth/**"),
            PathPatternRequestMatcher.withDefaults()
                    .matcher(HttpMethod.POST, "/users/create"),
            PathPatternRequestMatcher.withDefaults()
                    .matcher(HttpMethod.PUT, "/users/reinit-password")
    );

    /** The one place each token that is not a login works. A purpose missing here works nowhere. */
    private static final Map<String, RequestMatcher> PURPOSE_ENDPOINTS = Map.of(
            TokenPurpose.TWO_FACTOR_SETUP.name(),
            PathPatternRequestMatcher.withDefaults().matcher("/users/two-factor/setup/**"),
            TokenPurpose.MCP.name(),
            PathPatternRequestMatcher.withDefaults().matcher("/mcp/**")
    );

    private final JwtDecoder jwtDecoder;
    private final EffectiveRoles effectiveRoles;

    /**
     * Writes the 401 body for a rejected token.
     * <p>
     * This filter sits before {@code ExceptionTranslationFilter} in the chain, so
     * an {@code AuthenticationException} thrown here would propagate past nothing
     * that could turn it into a response. Rejecting therefore means writing the
     * response, and writing it through the same responder
     * {@code SecurityFilterConfig} installs as the entry point is what keeps a
     * rejected token answering in the same {@code problem+json} shape as every
     * other 401 instead of a bare status with no body.
     */
    private final AuthenticationEntryPoint errorResponder;

    public JwtAuthenticationFilter(JwtDecoder jwtDecoder, EffectiveRoles effectiveRoles,
                                   AuthenticationEntryPoint errorResponder) {
        this.jwtDecoder = jwtDecoder;
        this.effectiveRoles = effectiveRoles;
        this.errorResponder = errorResponder;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Jwt jwt = jwtDecoder.decode(authHeader.substring(BEARER_PREFIX.length()));
            requirePurposeServed(jwt, request);
            SecurityContextHolder.getContext().setAuthentication(toAuthentication(jwt));
        } catch (JwtException jwtException) {
            if (isCredentialEndpoint(request)) {
                // Let the request through unauthenticated so the caller can get a working token.
                log.debug("Ignoring an undecodable JWT on a credential endpoint: {}",
                        jwtException.getClass().getSimpleName());
            } else {
                // Client-supplied input, and an expired token is a routine event: one short info line, no stack trace.
                // A trace per request let anyone sending "Bearer x" in a loop flush the log's history out of its
                // 3 x 10 MB in minutes (security audit SEC-009). Neither the token nor the decoder's message (which
                // can quote its content) is logged: the exception type says expired, malformed or badly signed.
                log.info("Rejecting {} {} from {}: undecodable bearer token ({})", request.getMethod(),
                        request.getRequestURI(), request.getRemoteAddr(), jwtException.getClass().getSimpleName());
                // Through the responder, not response.setStatus: a bare 401 carried no body and no
                // content type, which made the single most common auth failure the one error in
                // the API a client could not parse - and the expired-token case is exactly the one
                // an SPA must recognise to trigger a silent re-login.
                errorResponder.commence(request, response,
                        new InvalidBearerTokenException(jwtException.getMessage(), jwtException));
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    /**
     * A token made for one purpose is no login: refused like a broken one everywhere but where that purpose is served.
     * See docs/two-factor.md and docs/mcp-server.md.
     */
    private static void requirePurposeServed(Jwt jwt, HttpServletRequest request) {
        String purpose = jwt.getClaimAsString(TokenIssuer.PURPOSE_CLAIM);
        if (purpose == null) {
            return;
        }
        RequestMatcher served = PURPOSE_ENDPOINTS.get(purpose);
        if (served == null || !served.matches(request)) {
            throw new BadJwtException("Not a login token");
        }
    }

    private boolean isCredentialEndpoint(HttpServletRequest request) {
        return CREDENTIAL_ENDPOINTS.stream().anyMatch(matcher -> matcher.matches(request));
    }

    private JwtAuthenticationToken toAuthentication(Jwt jwt) {
        List<SimpleGrantedAuthority> authorities = effectiveRoles.of(jwt).stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        return new JwtAuthenticationToken(jwt, authorities);
    }
}
