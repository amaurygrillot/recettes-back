package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.api.TwoFactorApi;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.models.users.requests.CompleteTwoFactorSetupRequest;
import ilenreste.unpeu.recettesback.models.users.requests.StartTwoFactorSetupRequest;
import ilenreste.unpeu.recettesback.models.users.requests.TwoFactorCodeRequest;
import ilenreste.unpeu.recettesback.models.users.requests.VerifyTwoFactorSetupRequest;
import ilenreste.unpeu.recettesback.models.users.responses.AccessTokenResponse;
import ilenreste.unpeu.recettesback.models.users.responses.RecoveryCodesResponse;
import ilenreste.unpeu.recettesback.models.users.responses.TwoFactorSetupResponse;
import ilenreste.unpeu.recettesback.models.users.responses.TwoFactorSetupVerifiedResponse;
import ilenreste.unpeu.recettesback.models.users.responses.TwoFactorStatusResponse;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import ilenreste.unpeu.recettesback.services.users.SignInService;
import ilenreste.unpeu.recettesback.services.users.TwoFactorService;
import ilenreste.unpeu.recettesback.services.users.TwoFactorSetupService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** The second factor of <strong>the calling account</strong>: no route here names another. See docs/two-factor.md. */
@RestController
public class TwoFactorController implements TwoFactorApi {

    private final TwoFactorService twoFactorService;
    private final TwoFactorSetupService setupService;
    private final SignInService signInService;
    private final CurrentUserService currentUserService;

    public TwoFactorController(TwoFactorService twoFactorService, TwoFactorSetupService setupService,
                               SignInService signInService, CurrentUserService currentUserService) {
        this.twoFactorService = twoFactorService;
        this.setupService = setupService;
        this.signInService = signInService;
        this.currentUserService = currentUserService;
    }

    @Override
    public ResponseEntity<TwoFactorStatusResponse> getTwoFactor() {
        return ResponseEntity.ok(twoFactorService.status(callerId()));
    }

    @Override
    public ResponseEntity<TwoFactorSetupResponse> startTwoFactorSetup(StartTwoFactorSetupRequest request) {
        return secret(setupService.start(callerId(), request, currentUserService.isLoggingInToSetUpTwoFactor()));
    }

    @Override
    public ResponseEntity<TwoFactorSetupVerifiedResponse> verifyTwoFactorSetup(VerifyTwoFactorSetupRequest request) {
        return secret(setupService.verify(callerId(), request.setupToken(), request.code()));
    }

    @Override
    public ResponseEntity<AccessTokenResponse> completeTwoFactorSetup(CompleteTwoFactorSetupRequest request) {
        String userId = callerId();
        setupService.complete(userId, request.setupToken());
        return secret(new AccessTokenResponse(signInService.afterSetup(userId)));
    }

    @Override
    public ResponseEntity<RecoveryCodesResponse> renewRecoveryCodes(TwoFactorCodeRequest request) {
        return secret(twoFactorService.renewRecoveryCodes(callerId(), request.code()));
    }

    @Override
    public ResponseEntity<Void> disableTwoFactor(TwoFactorCodeRequest request) {
        twoFactorService.disable(callerId(), request.code());
        return ResponseEntity.noContent().build();
    }

    private String callerId() {
        return currentUserService.currentUserId().orElseThrow(() -> new ForbiddenOperationException(
                "You must be signed in to manage your second factor."));
    }

    /** Shown once and kept nowhere, a browser's cache included. */
    private static <T> ResponseEntity<T> secret(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
