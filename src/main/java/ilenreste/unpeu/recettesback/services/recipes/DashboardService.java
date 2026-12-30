package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.models.recipes.responses.ComparedPeriod;
import ilenreste.unpeu.recettesback.models.recipes.responses.DailyComparison;
import ilenreste.unpeu.recettesback.models.recipes.responses.DashboardResponse;
import ilenreste.unpeu.recettesback.models.recipes.responses.Growth;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipeListsRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/** The site in figures, for its administrators. The visits are {@link VisitStatisticsService}'s. See docs/visits.md. */
@Service
public class DashboardService {

    private final UsersRepository usersRepository;
    private final RecipesRepository recipesRepository;
    private final RecipeListsRepository listsRepository;
    private final Clock clock;

    public DashboardService(UsersRepository usersRepository, RecipesRepository recipesRepository,
                            RecipeListsRepository listsRepository, Clock clock) {
        this.usersRepository = usersRepository;
        this.recipesRepository = recipesRepository;
        this.listsRepository = listsRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardResponse get(LocalDate from, LocalDate to) {
        ComparedPeriod period = ComparedPeriod.of(from, to, TimeConfig.today(clock));
        return new DashboardResponse(period, usersRepository.countByApprovedAtIsNull(),
                growth(period, usersRepository::countByApprovedAtIsNotNullAndCreatedAtBefore),
                growth(period, recipesRepository::countByCreatedAtBefore),
                growth(period, listsRepository::countByCreatedAtBefore),
                DailyComparison.of(period, createdRecipes(period)));
    }

    private static Growth growth(ComparedPeriod period, ToLongFunction<Instant> countCreatedBefore) {
        long total = countCreatedBefore.applyAsLong(startOf(period.to().plusDays(1)));
        return new Growth(total, total - countCreatedBefore.applyAsLong(startOf(period.from())));
    }

    private Map<LocalDate, Long> createdRecipes(ComparedPeriod period) {
        return recipesRepository.findCreationDates(startOf(period.previousFrom()), startOf(period.to().plusDays(1)))
                .stream()
                .collect(Collectors.groupingBy(date -> LocalDate.ofInstant(date, TimeConfig.SITE_ZONE),
                        Collectors.counting()));
    }

    private static Instant startOf(LocalDate day) {
        return day.atStartOfDay(TimeConfig.SITE_ZONE).toInstant();
    }
}
