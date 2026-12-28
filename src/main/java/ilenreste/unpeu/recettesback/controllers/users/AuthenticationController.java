package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.api.AuthenticationApi;
import ilenreste.unpeu.recettesback.models.auth.AuthenticationRequest;
import ilenreste.unpeu.recettesback.models.auth.ReinitPasswordRequest;
import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import ilenreste.unpeu.recettesback.services.users.LoginService;
import ilenreste.unpeu.recettesback.services.users.PasswordResetService;
import ilenreste.unpeu.recettesback.services.users.TokenIssuer;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.RestController;

/**
 * Logging in, and asking for a password reset. The routes, parameters, status
 * codes and security of both methods are declared in {@code openapi.yaml} and
 * reach this class through the generated {@link AuthenticationApi}; see
 * {@code docs/openapi.md}.
 */
@Log4j2
@RestController
public class AuthenticationController implements AuthenticationApi {

    private final LoginService loginService;
    private final TokenIssuer tokenIssuer;
    private final PasswordResetService passwordResetService;

    public AuthenticationController(LoginService loginService,
                                    TokenIssuer tokenIssuer,
                                    PasswordResetService passwordResetService) {
        this.loginService = loginService;
        this.tokenIssuer = tokenIssuer;
        this.passwordResetService = passwordResetService;
    }

    @Override
    public ResponseEntity<String> login(AuthenticationRequest request) {

        Authentication auth = loginService.authenticate(request.username(), request.password());

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();

        if (userDetails == null || userDetails.getId() == null) {
            return ResponseEntity.internalServerError().build();
        } else if (!auth.isAuthenticated() || !userDetails.isEnabled()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return ResponseEntity.ok(tokenIssuer.issue(userDetails));
    }

    /**
     * Kicks off the "forgot password" flow: if the email belongs to an
     * account, an email with a reset link/token is sent. Always responds the
     * same way whether or not the email is registered, so this endpoint can't
     * be used to discover which addresses have accounts (user enumeration).
     */
    @Override
    public ResponseEntity<Void> requestPasswordReset(ReinitPasswordRequest request) {
        log.info("Password reset requested");
        passwordResetService.requestReset(request.email());
        return ResponseEntity.accepted().build();
    }

}

