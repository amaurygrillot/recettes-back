package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;

/** A request the second factor refuses; {@link TwoFactorProblem} says why and with which status. */
@Getter
public class TwoFactorException extends RuntimeException {

    private final TwoFactorProblem problem;

    public TwoFactorException(TwoFactorProblem problem) {
        super(problem.getDetail());
        this.problem = problem;
    }
}
