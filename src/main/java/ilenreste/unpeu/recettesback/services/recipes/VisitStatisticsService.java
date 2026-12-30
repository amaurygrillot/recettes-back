package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.models.recipes.requests.RecipeVisitsSearchRequest;
import ilenreste.unpeu.recettesback.models.recipes.responses.ComparedPeriod;
import ilenreste.unpeu.recettesback.models.recipes.responses.DailyComparison;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeVisitsDetailResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeVisitsResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.VisitCounting;
import ilenreste.unpeu.recettesback.models.recipes.responses.VisitsResponse;
import ilenreste.unpeu.recettesback.properties.VisitProperties;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.VisitsRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

/** The visits, as administrators read them. See docs/visits.md. */
@Service
@Transactional(readOnly = true)
public class VisitStatisticsService {

    private final VisitsRepository visitsRepository;
    private final RecipesRepository recipesRepository;
    private final VisitProperties properties;
    private final Clock clock;

    public VisitStatisticsService(VisitsRepository visitsRepository, RecipesRepository recipesRepository,
                                  VisitProperties properties, Clock clock) {
        this.visitsRepository = visitsRepository;
        this.recipesRepository = recipesRepository;
        this.properties = properties;
        this.clock = clock;
    }

    public VisitsResponse ofSite(LocalDate from, LocalDate to) {
        ComparedPeriod period = period(from, to);
        return new VisitsResponse(period, counting(),
                DailyComparison.of(period, visitsRepository.findSiteVisits(period)));
    }

    public Page<RecipeVisitsResponse> ofRecipes(RecipeVisitsSearchRequest request, Pageable pageable) {
        return visitsRepository.findFigures(period(request.from(), request.to()), request.titleOrAuthor(),
                request.sortBy(), request.direction(), pageable);
    }

    /** @throws ResourceNotFoundException (404) no such recipe */
    public RecipeVisitsDetailResponse ofRecipe(String recipeId, LocalDate from, LocalDate to) {
        ComparedPeriod period = period(from, to);
        RecipeVisitsResponse recipe = visitsRepository.findFiguresOf(recipeId, period)
                .orElseThrow(() -> ResourceNotFoundException.of("recipe", recipeId));
        return new RecipeVisitsDetailResponse(period, counting(), recipe,
                visitsRepository.countRecipesAbove(recipe.visits(), period) + 1, recipesRepository.count(),
                DailyComparison.of(period, visitsRepository.findRecipeVisits(recipeId, period)));
    }

    /** Over the last 30 days. */
    public long recentVisitsOf(String recipeId) {
        ComparedPeriod period = period(null, null);
        return DailyComparison.of(period, visitsRepository.findRecipeVisits(recipeId, period)).count();
    }

    private ComparedPeriod period(LocalDate from, LocalDate to) {
        return ComparedPeriod.of(from, to, TimeConfig.today(clock));
    }

    private VisitCounting counting() {
        return new VisitCounting(properties.countingEnabled(), visitsRepository.findFirstDay().orElse(null));
    }
}
