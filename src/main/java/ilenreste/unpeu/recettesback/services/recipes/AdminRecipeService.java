package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.models.recipes.requests.AdminRecipeSearchRequest;
import ilenreste.unpeu.recettesback.models.recipes.responses.AdminRecipeResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.RecipeSummaryResponse;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipeListEntriesRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.services.reference.CategoryService;
import ilenreste.unpeu.recettesback.services.users.AdminAction;
import ilenreste.unpeu.recettesback.services.users.AdminActionJournal;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * The recipes, as administrators look after them: hidden ones included, and hiding one or showing it again. Changing or
 * deleting one is {@link RecipeService}'s, as for its author. See docs/hidden-recipes.md.
 */
@Log4j2
@Service
public class AdminRecipeService {

    private final RecipesRepository recipesRepository;
    private final RecipeListEntriesRepository entriesRepository;
    private final RecipeService recipeService;
    private final CategoryService categoryService;
    private final VisitStatisticsService visitStatisticsService;
    private final AdminActionJournal journal;
    private final Clock clock;

    public AdminRecipeService(RecipesRepository recipesRepository, RecipeListEntriesRepository entriesRepository,
                              RecipeService recipeService, CategoryService categoryService,
                              VisitStatisticsService visitStatisticsService, AdminActionJournal journal,
                              Clock clock) {
        this.recipesRepository = recipesRepository;
        this.entriesRepository = entriesRepository;
        this.recipeService = recipeService;
        this.categoryService = categoryService;
        this.visitStatisticsService = visitStatisticsService;
        this.journal = journal;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<RecipeSummaryResponse> search(AdminRecipeSearchRequest request, Pageable pageable) {
        String categoryId = request.categoryId();
        Set<String> categoryIds = categoryId == null
                ? Set.of() : categoryService.findMatchingIds(categoryId, null, true);
        // The page only: the order is the request's, and a client's ?sort= must not reach the query.
        return recipeService.summariesOf(recipesRepository.searchIdsForAdministrators(
                request.titleOrAuthor(), categoryId != null, categoryIds, request.hidden(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), request.sort())));
    }

    /** @throws ResourceNotFoundException (404) no such recipe */
    @Transactional(readOnly = true)
    public AdminRecipeResponse get(String recipeId) {
        return new AdminRecipeResponse(recipeService.findById(recipeId), entriesRepository.countByRecipeId(recipeId),
                visitStatisticsService.recentVisitsOf(recipeId));
    }

    /**
     * From now on only its author and the administrators see it. One that is already hidden keeps its date.
     *
     * @throws ResourceNotFoundException (404) no such recipe
     */
    @Transactional
    public void hide(String recipeId) {
        change(AdminActionType.RECIPE_HIDDEN, recipeId, id -> recipesRepository.hide(id, Instant.now(clock)));
    }

    /**
     * Everybody sees it again, where it was.
     *
     * @throws ResourceNotFoundException (404) no such recipe
     */
    @Transactional
    public void show(String recipeId) {
        change(AdminActionType.RECIPE_SHOWN, recipeId, recipesRepository::show);
    }

    private void change(AdminActionType type, String recipeId, ToIntFunction<String> update) {
        journal.run(AdminAction.on(type, recipeId), () -> {
            if (!recipesRepository.existsById(recipeId)) {
                throw ResourceNotFoundException.of("recipe", recipeId);
            }
            if (update.applyAsInt(recipeId) == 1) {
                log.info("{} on recipe {}", type, recipeId);
            } else {
                log.debug("{} on recipe {}: it already was", type, recipeId);
            }
        });
    }
}
