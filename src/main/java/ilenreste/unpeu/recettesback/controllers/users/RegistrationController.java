package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.api.RegistrationsApi;
import ilenreste.unpeu.recettesback.models.users.responses.RegistrationResponse;
import ilenreste.unpeu.recettesback.services.users.RegistrationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * An administrator's view of the accounts waiting for approval. The routes, their statuses and the {@code ADMIN} rule
 * are declared in {@code openapi.yaml}; see docs/account-approval.md.
 */
@RestController
public class RegistrationController implements RegistrationsApi {

    private final RegistrationService registrationService;

    public RegistrationController(RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @Override
    public ResponseEntity<List<RegistrationResponse>> listPendingRegistrations() {
        return ResponseEntity.ok(registrationService.listPending());
    }

    @Override
    public ResponseEntity<Void> approveRegistration(String id) {
        registrationService.approve(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> rejectRegistration(String id) {
        registrationService.reject(id);
        return ResponseEntity.noContent().build();
    }
}
