package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorLoginException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What a right password leads to: a token, or the step that is still missing. {@link LoginService} checks the password,
 * this class decides what it opens. See docs/two-factor.md.
 */
@Log4j2
@Service
public class SignInService {

    private final TwoFactorPolicy policy;
    private final TwoFactorVerifier verifier;
    private final AdminSpace adminSpace;
    private final AdminActionJournal journal;
    private final TokenIssuer tokenIssuer;
    private final JwtDecoder jwtDecoder;
    private final UsersRepository usersRepository;
    private final ClientAddressResolver clientAddress;
    private final Clock clock;

    public SignInService(TwoFactorPolicy policy, TwoFactorVerifier verifier, AdminSpace adminSpace,
                         AdminActionJournal journal, TokenIssuer tokenIssuer, JwtDecoder jwtDecoder,
                         UsersRepository usersRepository, ClientAddressResolver clientAddress, Clock clock) {
        this.policy = policy;
        this.verifier = verifier;
        this.adminSpace = adminSpace;
        this.journal = journal;
        this.tokenIssuer = tokenIssuer;
        this.jwtDecoder = jwtDecoder;
        this.usersRepository = usersRepository;
        this.clientAddress = clientAddress;
        this.clock = clock;
    }

    /**
     * @return a token, when the password is enough
     * @throws TwoFactorLoginException (403) a code is needed too, or an administrator has to set up their second factor
     */
    public String afterPassword(CustomUserDetails member) {
        if (policy.isActive(member.getId())) {
            log.info("Asking user {} for a code", member.getId());
            throw new TwoFactorLoginException(TwoFactorProblem.LOGIN_CODE_REQUIRED,
                    tokenIssuer.issueFor(TokenPurpose.TWO_FACTOR_LOGIN, member));
        }
        if (policy.isRequiredForAdmins() && isAdmin(member)) {
            log.info("Asking administrator {} to set up a second factor", member.getId());
            throw new TwoFactorLoginException(TwoFactorProblem.SETUP_REQUIRED,
                    tokenIssuer.issueFor(TokenPurpose.TWO_FACTOR_SETUP, member));
        }
        return tokenFor(member, false);
    }

    /**
     * The second step of a login.
     *
     * @param twoFactorToken what the first step answered
     * @throws TwoFactorException (401) the first step is too old, or the code is wrong or already used
     */
    public String withCode(String twoFactorToken, String code) {
        return tokenFor(requireCode(twoFactorToken, code), true);
    }

    /**
     * The same second step, for an MCP client of the site's owner: a longer token that opens {@code /mcp} and nothing
     * else.
     *
     * @throws TwoFactorException          (401) as {@link #withCode}
     * @throws ForbiddenOperationException (403) the account is not the owner's
     */
    public String forMcp(String twoFactorToken, String code) {
        CustomUserDetails member = requireCode(twoFactorToken, code);
        if (!isAdmin(member) || !holds(member, AccountRoles.EXPLOITATION)) {
            log.warn("Refusing an MCP token to user {}: not the owner's account", member.getId());
            throw new ForbiddenOperationException("The MCP server is for the owner of the site.");
        }
        log.warn("MCP token given to user {} from {}", member.getId(), clientAddress.currentAddress());
        return tokenIssuer.issueFor(TokenPurpose.MCP, member);
    }

    private CustomUserDetails requireCode(String twoFactorToken, String code) {
        CustomUserDetails member = memberOf(twoFactorToken);
        try {
            verifier.requireAnyCode(member.getId(), code);
        } catch (TwoFactorException refusal) {
            throw loginRefusal(member, refusal);
        }
        return member;
    }

    /** Once a second factor has just been set up, whose code was given then. */
    public String afterSetup(String userId) {
        return tokenFor(activeMember(userId), true);
    }

    private CustomUserDetails memberOf(String twoFactorToken) {
        Jwt token;
        try {
            token = jwtDecoder.decode(twoFactorToken);
        } catch (JwtException e) {
            log.info("Login refused from {}: the first step expired", clientAddress.currentAddress());
            throw new TwoFactorException(TwoFactorProblem.LOGIN_EXPIRED);
        }
        // A login token is not a proof of the password: it may have been taken from an open session.
        if (!TokenPurpose.TWO_FACTOR_LOGIN.name().equals(token.getClaimAsString(TokenIssuer.PURPOSE_CLAIM))) {
            log.warn("Login refused from {}: not a token of the first step", clientAddress.currentAddress());
            throw new TwoFactorException(TwoFactorProblem.LOGIN_EXPIRED);
        }
        return activeMember(token.getClaimAsString(TokenIssuer.USER_ID_CLAIM));
    }

    /** Read again: the account may have been disabled since the password was checked. */
    private CustomUserDetails activeMember(String userId) {
        return usersRepository.findById(userId)
                .map(CustomUserDetails::new)
                .filter(CustomUserDetails::isEnabled)
                .orElseThrow(() -> new TwoFactorException(TwoFactorProblem.LOGIN_EXPIRED));
    }

    private TwoFactorException loginRefusal(CustomUserDetails member, TwoFactorException refusal) {
        log.info("Login of user {} refused from {}: {}", member.getId(), clientAddress.currentAddress(),
                refusal.getProblem());
        if (refusal.getProblem() != TwoFactorProblem.CODE_INVALID) {
            // Turned off between the two steps: the password is enough now.
            return new TwoFactorException(TwoFactorProblem.LOGIN_EXPIRED);
        }
        if (isAdmin(member)) {
            journal.recordRefusal(AdminActionType.LOGIN_CODE_REFUSED, member.getId());
        }
        return new TwoFactorException(TwoFactorProblem.LOGIN_CODE_INVALID);
    }

    private String tokenFor(CustomUserDetails member, boolean codeGiven) {
        String tokenId = UUID.randomUUID().toString();
        if (codeGiven && isAdmin(member)) {
            adminSpace.open(tokenId, member.getId());
        }
        usersRepository.recordLogin(member.getId(), LocalDate.ofInstant(clock.instant(), TimeConfig.SITE_ZONE));
        // By id, never by username (docs/security-logging.md).
        log.info("Login succeeded for user {} from {}", member.getId(), clientAddress.currentAddress());
        return tokenIssuer.issue(member, tokenId);
    }

    private static boolean isAdmin(CustomUserDetails member) {
        return holds(member, AccountRoles.ADMIN);
    }

    private static boolean holds(CustomUserDetails member, String roleName) {
        return member.getAuthorities().stream().anyMatch(role -> roleName.equals(role.getAuthority()));
    }
}
