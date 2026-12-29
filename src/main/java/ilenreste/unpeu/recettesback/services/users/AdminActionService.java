package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.AdminActionEntity;
import ilenreste.unpeu.recettesback.exceptions.InvalidInputException;
import ilenreste.unpeu.recettesback.models.users.AdminActionTargetType;
import ilenreste.unpeu.recettesback.models.users.requests.AdminActionSearchRequest;
import ilenreste.unpeu.recettesback.models.users.responses.AdminActionResponse;
import ilenreste.unpeu.recettesback.repositories.NamedId;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.users.AdminActionsRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads the journal {@link AdminActionJournal} writes, and purges it by age.
 * <p>
 * The names are looked up here, at reading time, because the journal does not hold them: a deleted member or recipe
 * has none any more, which is the point (docs/admin-actions.md).
 */
@Log4j2
@Service
public class AdminActionService {

    /** The days of the journal are those of the people who read it, whatever the server's clock is set to. */
    private static final ZoneId SITE_ZONE = ZoneId.of("Europe/Paris");

    /**
     * Bounds for an absent criterion, real ones because PostgreSQL cannot type a null timestamp in a comparison, and
     * for a day beyond them, which a client may type and PostgreSQL could not store.
     */
    private static final LocalDate FIRST_DAY = LocalDate.EPOCH;
    private static final LocalDate LAST_DAY = LocalDate.of(9998, 12, 31);

    private final AdminActionsRepository repository;
    private final UsersRepository usersRepository;
    private final RecipesRepository recipesRepository;

    public AdminActionService(AdminActionsRepository repository, UsersRepository usersRepository,
                              RecipesRepository recipesRepository) {
        this.repository = repository;
        this.usersRepository = usersRepository;
        this.recipesRepository = recipesRepository;
    }

    /**
     * The actions of the site, newest first.
     *
     * @throws InvalidInputException (400) if the period ends before it starts
     */
    @Transactional(readOnly = true)
    public Page<AdminActionResponse> search(AdminActionSearchRequest request, Pageable pageable) {
        requireOrdered(request.from(), request.to());
        // The page only: the order is the query's, and a client's ?sort= must not reach it.
        Page<AdminActionEntity> page = repository.searchSite(
                startOf(request.from()), endOf(request.to()),
                request.actorId(), request.type(),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));

        Map<String, String> usernames = usernamesOn(page);
        Map<String, String> titles = titlesOn(page);
        return page.map(line -> toResponse(line, usernames, titles));
    }

    @Transactional
    public int purgeOlderThan(Instant threshold) {
        int deleted = repository.deleteOlderThan(threshold);
        log.info("Purged {} administrators' actions older than {}", deleted, threshold);
        return deleted;
    }

    private static void requireOrdered(LocalDate from, LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            log.debug("Refusing a period that ends ({}) before it starts ({})", to, from);
            throw new InvalidInputException("The period ends before it starts.");
        }
    }

    private static Instant startOf(LocalDate from) {
        return midnight(from == null || from.isBefore(FIRST_DAY) ? FIRST_DAY : from);
    }

    /** Exclusive: the last day counts whole. */
    private static Instant endOf(LocalDate to) {
        return midnight((to == null || to.isAfter(LAST_DAY) ? LAST_DAY : to).plusDays(1));
    }

    private static Instant midnight(LocalDate day) {
        return day.atStartOfDay(SITE_ZONE).toInstant();
    }

    private Map<String, String> usernamesOn(Page<AdminActionEntity> page) {
        Stream<String> actors = page.stream().map(AdminActionEntity::getActorId);
        Stream<String> members = targetsOf(page, AdminActionTargetType.MEMBER);
        return namesOf(Stream.concat(actors, members), usersRepository::findUsernames);
    }

    private Map<String, String> titlesOn(Page<AdminActionEntity> page) {
        return namesOf(targetsOf(page, AdminActionTargetType.RECIPE), recipesRepository::findTitles);
    }

    private static Stream<String> targetsOf(Page<AdminActionEntity> page, AdminActionTargetType targetType) {
        return page.stream()
                .filter(line -> line.getType().targetType() == targetType)
                .map(AdminActionEntity::getTargetId)
                .filter(Objects::nonNull);
    }

    private static Map<String, String> namesOf(Stream<String> ids,
                                               Function<Collection<String>, Collection<NamedId>> lookup) {
        Collection<String> distinct = ids.collect(Collectors.toSet());
        // Not Map.of(): it refuses to be asked about the null target of a failed action.
        Map<String, String> names = new HashMap<>();
        if (!distinct.isEmpty()) {
            lookup.apply(distinct).forEach(found -> names.put(found.getId(), found.getName()));
        }
        return names;
    }

    private static AdminActionResponse toResponse(AdminActionEntity line, Map<String, String> usernames,
                                                  Map<String, String> titles) {
        AdminActionTargetType targetType = line.getType().targetType();
        String targetLabel = switch (targetType) {
            case MEMBER -> usernames.get(line.getTargetId());
            case RECIPE -> titles.get(line.getTargetId());
            case CATEGORY, TAG, UNIT, INGREDIENT -> line.getTargetLabel();
        };
        return new AdminActionResponse(line.getId(), line.getOccurredAt(), line.getType(), line.getOutcome(),
                line.getActorId(), usernames.get(line.getActorId()), targetType, line.getTargetId(), targetLabel);
    }
}
