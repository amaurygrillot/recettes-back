package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * The roles a token gives <strong>now</strong>: those it claims, less the rights the account has lost since. An
 * administrator whose rights are removed stops being one at their next request, not an hour later. The other way round,
 * a right gained is not in the token yet, and waits for the next login. See docs/admin-role.md.
 * <p>
 * Only the tokens that claim such a right cost a query: a member's never does.
 */
@Log4j2
@Component
public class EffectiveRoles {

    private final UserRolesRepository repository;

    public EffectiveRoles(UserRolesRepository repository) {
        this.repository = repository;
    }

    /** A token without a {@code roles} claim gives none: the request then fails authorization as a clean 403. */
    public List<String> of(Jwt token) {
        List<String> claimed = token.getClaimAsStringList(TokenIssuer.ROLES_CLAIM);
        if (claimed == null) {
            return List.of();
        }
        if (claimed.stream().noneMatch(AccountRoles.REVOCABLE::contains)) {
            return claimed;
        }
        String userId = token.getClaimAsString(TokenIssuer.USER_ID_CLAIM);
        Set<String> held = repository.findRoleNames(userId);
        List<String> effective = claimed.stream()
                .filter(role -> !AccountRoles.REVOCABLE.contains(role) || held.contains(role))
                .toList();
        if (effective.size() < claimed.size()) {
            log.info("Ignoring rights user {} has lost since their token was issued", userId);
        }
        return effective;
    }
}
