package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.api.MembersApi;
import ilenreste.unpeu.recettesback.models.users.requests.MemberSearchRequest;
import ilenreste.unpeu.recettesback.models.users.responses.MemberResponse;
import ilenreste.unpeu.recettesback.models.users.responses.MemberSummaryResponse;
import ilenreste.unpeu.recettesback.services.users.AdminProof;
import ilenreste.unpeu.recettesback.services.users.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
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

/** The members of the site, for its administrators. See docs/members.md. */
@RestController
public class MemberController implements MembersApi {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    /** Not generated, for the reason {@code IngredientController.searchIngredients} gives: it returns a page. */
    @Operation(operationId = "searchMembers", tags = "Members", summary = "Search the members",
            security = @SecurityRequirement(name = "bearerAuth"),
            responses = {
                    @ApiResponse(responseCode = "200", description = "A page of members."),
                    @ApiResponse(responseCode = "400", description = "Invalid input.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "401", description = "Not logged in.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "403", description = "Not an administrator.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/admin/members")
    public ResponseEntity<Page<MemberSummaryResponse>> searchMembers(
            @Valid @ParameterObject MemberSearchRequest request,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(memberService.search(request, pageable));
    }

    @Override
    public ResponseEntity<MemberResponse> getMember(String id) {
        return ResponseEntity.ok(memberService.get(id));
    }

    @Override
    public ResponseEntity<Void> logoutMemberEverywhere(String id) {
        memberService.logoutEverywhere(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> suspendMember(String id, String xTwoFactorCode) {
        memberService.suspend(id, AdminProof.code(xTwoFactorCode));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> reinstateMember(String id) {
        memberService.reinstate(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> resetMemberTwoFactor(String id, String xTwoFactorCode) {
        memberService.resetTwoFactor(id, AdminProof.code(xTwoFactorCode));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> deleteMember(String id, String xTwoFactorCode) {
        memberService.delete(id, AdminProof.code(xTwoFactorCode));
        return ResponseEntity.noContent().build();
    }
}
