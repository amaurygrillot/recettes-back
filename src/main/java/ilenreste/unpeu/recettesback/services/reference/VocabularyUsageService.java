package ilenreste.unpeu.recettesback.services.reference;

import ilenreste.unpeu.recettesback.models.reference.responses.VocabularyUsageResponse;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository.UsageCount;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** What deleting a category, a tag or a unit would touch, for the administrators' pages. */
@Service
public class VocabularyUsageService {

    private final RecipesRepository recipesRepository;

    public VocabularyUsageService(RecipesRepository recipesRepository) {
        this.recipesRepository = recipesRepository;
    }

    @Transactional(readOnly = true)
    public VocabularyUsageResponse usage() {
        return new VocabularyUsageResponse(byId(recipesRepository.countByCategory()),
                byId(recipesRepository.countByTag()), byId(recipesRepository.countByUnit()));
    }

    private static Map<String, Long> byId(List<UsageCount> counts) {
        return counts.stream().collect(Collectors.toMap(UsageCount::getId, UsageCount::getRecipeCount));
    }
}
