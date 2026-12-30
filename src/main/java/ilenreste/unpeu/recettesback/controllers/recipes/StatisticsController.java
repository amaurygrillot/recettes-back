package ilenreste.unpeu.recettesback.controllers.recipes;

import ilenreste.unpeu.recettesback.api.StatisticsApi;
import ilenreste.unpeu.recettesback.models.recipes.requests.RecipeVisitsSearchRequest;
import ilenreste.unpeu.recettesback.models.recipes.responses.DashboardResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeVisitsDetailResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeVisitsResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.VisitsResponse;
import ilenreste.unpeu.recettesback.services.recipes.DashboardService;
import ilenreste.unpeu.recettesback.services.recipes.VisitStatisticsService;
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

import java.time.LocalDate;

/** The dashboard and the visits, for the administrators of the site. See docs/visits.md. */
@RestController
public class StatisticsController implements StatisticsApi {

    private final DashboardService dashboardService;
    private final VisitStatisticsService visitStatisticsService;

    public StatisticsController(DashboardService dashboardService, VisitStatisticsService visitStatisticsService) {
        this.dashboardService = dashboardService;
        this.visitStatisticsService = visitStatisticsService;
    }

    @Override
    public ResponseEntity<DashboardResponse> getDashboard(LocalDate from, LocalDate to) {
        return ResponseEntity.ok(dashboardService.get(from, to));
    }

    @Override
    public ResponseEntity<VisitsResponse> getVisits(LocalDate from, LocalDate to) {
        return ResponseEntity.ok(visitStatisticsService.ofSite(from, to));
    }

    /** Not generated, for the reason {@code RecipeController.searchRecipes} gives: it returns a page. */
    @Operation(operationId = "searchRecipeVisits", tags = "Statistics", summary = "The visits of every recipe",
            security = @SecurityRequirement(name = "bearerAuth"),
            responses = {
                    @ApiResponse(responseCode = "200", description = "A page of recipes with their figures."),
                    @ApiResponse(responseCode = "400", description = "Invalid input.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "401", description = "Not logged in.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "403", description = "Not an administrator.",
                            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                    schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/admin/visits/recipes")
    public ResponseEntity<Page<RecipeVisitsResponse>> searchRecipeVisits(
            @Valid @ParameterObject RecipeVisitsSearchRequest request,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(visitStatisticsService.ofRecipes(request, pageable));
    }

    @Override
    public ResponseEntity<RecipeVisitsDetailResponse> getRecipeVisits(String id, LocalDate from, LocalDate to) {
        return ResponseEntity.ok(visitStatisticsService.ofRecipe(id, from, to));
    }
}
