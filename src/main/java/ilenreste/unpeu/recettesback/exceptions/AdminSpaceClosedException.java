package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;
import org.springframework.security.access.AccessDeniedException;

/**
 * An administrator reaches an admin route while their administration space is closed. An {@link AccessDeniedException},
 * because it is thrown by the security filter chain, whose handler answers it.
 */
@Getter
public class AdminSpaceClosedException extends AccessDeniedException {

    private final transient TwoFactorProblem problem;

    public AdminSpaceClosedException(TwoFactorProblem problem) {
        super(problem.getDetail());
        this.problem = problem;
    }
}
