package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.api.AdminsApi;
import ilenreste.unpeu.recettesback.models.users.responses.AdminResponse;
import ilenreste.unpeu.recettesback.services.users.AdminProof;
import ilenreste.unpeu.recettesback.services.users.AdminRoleService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The administrators of the site, and who becomes or stops being one. See docs/admin-role.md. */
@RestController
public class AdminRoleController implements AdminsApi {

    private final AdminRoleService adminRoleService;

    public AdminRoleController(AdminRoleService adminRoleService) {
        this.adminRoleService = adminRoleService;
    }

    @Override
    public ResponseEntity<List<AdminResponse>> listAdmins() {
        return ResponseEntity.ok(adminRoleService.list());
    }

    @Override
    public ResponseEntity<Void> nameAdmin(String id, String xTwoFactorCode) {
        adminRoleService.name(id, AdminProof.code(xTwoFactorCode));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> removeAdmin(String id, String xTwoFactorCode) {
        adminRoleService.remove(id, AdminProof.code(xTwoFactorCode));
        return ResponseEntity.noContent().build();
    }
}
