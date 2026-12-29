package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Asks for a fresh code before an administrator does what cannot be undone or touches what is somebody else's. A code
 * of the application only: a recovery code is for getting back in. Whether the administration space is open does not
 * matter. See docs/two-factor.md.
 */
@Component
public class DangerousActionGuard {

    private final TwoFactorPolicy policy;
    private final TwoFactorVerifier verifier;

    public DangerousActionGuard(TwoFactorPolicy policy, TwoFactorVerifier verifier) {
        this.policy = policy;
        this.verifier = verifier;
    }

    /**
     * @throws TwoFactorException                                                 (403) the code is missing or wrong, or
     *                                                                            the second factor is still to set up
     * @throws ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException (429) too many wrong codes
     */
    public void require(String administratorId, AdminProof proof) {
        if (proof.codeless() || !policy.guardsAdministrator(administratorId)) {
            return;
        }
        if (!StringUtils.hasText(proof.code())) {
            throw new TwoFactorException(TwoFactorProblem.CODE_REQUIRED);
        }
        verifier.requireApplicationCode(administratorId, proof.code());
    }
}
