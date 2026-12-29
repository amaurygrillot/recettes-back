package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;

/**
 * The password was right and is not enough: the login goes on with {@link #getTwoFactorToken()}, which opens that next
 * step and nothing else.
 */
@Getter
public class TwoFactorLoginException extends TwoFactorException {

    private final String twoFactorToken;

    public TwoFactorLoginException(TwoFactorProblem problem, String twoFactorToken) {
        super(problem);
        this.twoFactorToken = twoFactorToken;
    }
}
