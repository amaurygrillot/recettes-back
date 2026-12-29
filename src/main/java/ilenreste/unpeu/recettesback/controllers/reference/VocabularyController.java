package ilenreste.unpeu.recettesback.controllers.reference;

import ilenreste.unpeu.recettesback.api.VocabularyApi;
import ilenreste.unpeu.recettesback.models.reference.responses.VocabularyUsageResponse;
import ilenreste.unpeu.recettesback.services.reference.VocabularyUsageService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** The shared vocabulary as a whole, for the administrators. Each kind of row has its own controller. */
@RestController
public class VocabularyController implements VocabularyApi {

    private final VocabularyUsageService vocabularyUsageService;

    public VocabularyController(VocabularyUsageService vocabularyUsageService) {
        this.vocabularyUsageService = vocabularyUsageService;
    }

    @Override
    public ResponseEntity<VocabularyUsageResponse> getVocabularyUsage() {
        return ResponseEntity.ok(vocabularyUsageService.usage());
    }
}
