package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.entities.recipes.RecipeEntity;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import org.springframework.stereotype.Component;

/**
 * Who may see a recipe: everybody, unless an administrator hid it; then its author and the administrators. For anybody
 * else it does not exist. The queries that filter many rows at once state the same rule in their own language, with
 * {@link #viewerId()} and {@link #seesHidden()}. See docs/hidden-recipes.md.
 */
@Component
public class RecipeVisibility {

    private final CurrentUserService currentUserService;
    private final RecipesRepository recipesRepository;

    public RecipeVisibility(CurrentUserService currentUserService, RecipesRepository recipesRepository) {
        this.currentUserService = currentUserService;
        this.recipesRepository = recipesRepository;
    }

    /** Null for a visitor. */
    public String viewerId() {
        return currentUserService.currentUserId().orElse(null);
    }

    public boolean seesHidden() {
        return currentUserService.isAdmin();
    }

    public boolean isVisible(RecipeEntity recipe) {
        return recipe.getHiddenAt() == null || recipe.getAuthor().getId().equals(viewerId()) || seesHidden();
    }

    /**
     * @return the id of its author
     * @throws ResourceNotFoundException (404) no such recipe, for this caller
     */
    public String requireVisible(String recipeId) {
        return recipesRepository.findVisibleAuthorId(recipeId, viewerId(), seesHidden())
                .orElseThrow(() -> ResourceNotFoundException.of("recipe", recipeId));
    }
}
