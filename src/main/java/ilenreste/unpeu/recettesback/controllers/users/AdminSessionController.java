package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.api.AdminSessionApi;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.models.users.requests.TwoFactorCodeRequest;
import ilenreste.unpeu.recettesback.services.users.AdminSpace;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** Opening the administration space again once it has closed. See docs/two-factor.md. */
@RestController
public class AdminSessionController implements AdminSessionApi {

    private final AdminSpace adminSpace;
    private final CurrentUserService currentUserService;

    public AdminSessionController(AdminSpace adminSpace, CurrentUserService currentUserService) {
        this.adminSpace = adminSpace;
        this.currentUserService = currentUserService;
    }

    @Override
    public ResponseEntity<Void> openAdminSession(TwoFactorCodeRequest request) {
        adminSpace.reopen(currentUserService.currentJwt().orElseThrow(() -> new ForbiddenOperationException(
                "You must be signed in to open the administration.")), request.code());
        return ResponseEntity.noContent().build();
    }
}
