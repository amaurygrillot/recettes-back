package ilenreste.unpeu.recettesback.services.reference;

import ilenreste.unpeu.recettesback.entities.reference.TagEntity;
import ilenreste.unpeu.recettesback.mappers.reference.ReferenceMapper;
import ilenreste.unpeu.recettesback.models.reference.requests.TagRequest;
import ilenreste.unpeu.recettesback.models.reference.responses.TagResponse;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.reference.TagsRepository;
import ilenreste.unpeu.recettesback.services.users.AdminAction;
import ilenreste.unpeu.recettesback.services.users.AdminActionJournal;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tags: open-ended, flat facets.
 * <p>
 * Returns response records rather than entities, for the reason spelled out on
 * {@code CategoryService}: nothing above this layer should be able to reach the
 * persistence graph, least of all after the transaction has closed.
 */
@Log4j2
@Service
public class TagService extends AbstractReferenceService<TagEntity, TagResponse> {

    private final RecipesRepository recipesRepository;
    private final ReferenceMapper mapper;

    public TagService(TagsRepository tagsRepository, RecipesRepository recipesRepository,
                      ReferenceNameNormalizer normalizer, ReferenceMapper mapper, AdminActionJournal journal) {
        super(tagsRepository, normalizer, journal);
        this.recipesRepository = recipesRepository;
        this.mapper = mapper;
    }

    @Override
    protected TagEntity newEntity() {
        return new TagEntity();
    }

    @Override
    protected String resourceName() {
        return "tag";
    }

    @Override
    protected AdminActionType deletionType() {
        return AdminActionType.TAG_DELETED;
    }

    @Override
    protected void beforeDelete(TagEntity tag) {
        int recipes = recipesRepository.removeTagFromAll(tag.getId());
        log.info("Tag {} taken off {} recipe(s)", tag.getId(), recipes);
    }

    @Override
    protected TagResponse toResponse(TagEntity tag) {
        return mapper.toResponse(tag);
    }

    @Transactional
    public TagResponse createTag(TagRequest request) {
        return journal.runCreation(AdminActionType.TAG_CREATED, request.name(),
                () -> mapper.toResponse(create(request.name(), tag -> { })), TagResponse::id);
    }

    @Transactional
    public TagResponse updateTag(String id, TagRequest request) {
        return journal.run(AdminAction.onNamed(AdminActionType.TAG_UPDATED, id, request.name()),
                () -> mapper.toResponse(update(id, request.name(), tag -> { })));
    }
}
