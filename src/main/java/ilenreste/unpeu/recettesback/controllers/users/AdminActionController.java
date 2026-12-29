package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.models.users.requests.AdminActionSearchRequest;
import ilenreste.unpeu.recettesback.models.users.responses.AdminActionResponse;
import ilenreste.unpeu.recettesback.services.users.AdminActionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The journal of administrators' actions, read-only: nothing here changes or deletes a line, and no other route does.
 * See docs/admin-actions.md.
 * <p>
 * {@code @Tag} is written here because its only operation is: a generated interface would have carried it.
 */
@Tag(name = "Admin actions",
        description = "The journal of what administrators do, read-only and admin-only. See docs/admin-actions.md.")
@RestController
public class AdminActionController {

    private final AdminActionService adminActionService;

    public AdminActionController(AdminActionService adminActionService) {
        this.adminActionService = adminActionService;
    }

    /**
     * Not generated, for the reason {@code IngredientController.searchIngredients} gives: it returns a {@code Page}.
     * {@code OpenApiContractTest} compares these annotations with the entry of {@code openapi.yaml}.
     */
    @Operation(operationId = "searchAdminActions", tags = "Admin actions", summary = "Read the journal of actions",
            security = @SecurityRequirement(name = "bearerAuth"),
            responses = {
                    @ApiResponse(responseCode = "200", description = "A page of actions, newest first."),
                    @ApiResponse(responseCode = "400", description = "Invalid input.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "401", description = "Not logged in.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "403", description = "Not an administrator.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/admin/actions")
    public ResponseEntity<Page<AdminActionResponse>> searchAdminActions(
            @Valid @ParameterObject AdminActionSearchRequest request,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(adminActionService.search(request, pageable));
    }
}
