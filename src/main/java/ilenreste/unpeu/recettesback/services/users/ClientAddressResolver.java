package ilenreste.unpeu.recettesback.services.users;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The address of the client that sent the current request: what the limits on the authentication flows count per.
 * <p>
 * This is {@code getRemoteAddr()}, and it is the <em>client's</em> address only because Tomcat's {@code RemoteIpValve}
 * ({@code server.forward-headers-strategy=native}) has already replaced the proxy's address by the one in
 * {@code X-Forwarded-For} — believed only when the request came from one of the proxies listed in
 * {@code server.tomcat.remoteip.internal-proxies}. Which hops are trusted, and why the tailnet is not one of them, is
 * written in {@code docs/rate-limiting.md}.
 */
@Component
public class ClientAddressResolver {

    /**
     * @throws IllegalStateException outside an HTTP request, which is a bug in the caller: a limit per address has
     *                               nothing to count without one
     */
    public String currentAddress() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            throw new IllegalStateException("No HTTP request is being handled, so there is no client address");
        }
        return attributes.getRequest().getRemoteAddr();
    }
}
