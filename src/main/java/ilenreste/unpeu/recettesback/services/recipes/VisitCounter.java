package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.properties.VisitProperties;
import ilenreste.unpeu.recettesback.repositories.recipes.VisitsRepository;
import ilenreste.unpeu.recettesback.services.users.ClientAddressResolver;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.function.Consumer;

/**
 * Counts who comes: one person a day for the site, one person a day for each recipe. Neither the administrators nor the
 * known robots. Called by the public reads once they have answered, and never makes one fail. See docs/visits.md.
 */
@Log4j2
@Service
public class VisitCounter {

    private static final String SITE = "site";

    private final VisitsRepository visitsRepository;
    private final DailyVisitors visitors;
    private final CurrentUserService currentUserService;
    private final ClientAddressResolver addressResolver;
    private final HttpServletRequest request;
    private final VisitProperties properties;
    private final Clock clock;

    /** @param request the current one: Spring injects a proxy of it */
    public VisitCounter(VisitsRepository visitsRepository, DailyVisitors visitors,
                        CurrentUserService currentUserService, ClientAddressResolver addressResolver,
                        HttpServletRequest request, VisitProperties properties, Clock clock) {
        this.visitsRepository = visitsRepository;
        this.visitors = visitors;
        this.currentUserService = currentUserService;
        this.addressResolver = addressResolver;
        this.request = request;
        this.properties = properties;
        this.clock = clock;
    }

    /** The caller reads the site. */
    public void countSite() {
        if (counts()) {
            count(SITE, visitsRepository::addSiteVisit);
        }
    }

    /** The caller reads a recipe, and so the site. */
    public void countRecipe(String recipeId) {
        if (counts()) {
            count(SITE, visitsRepository::addSiteVisit);
            count(recipeId, day -> visitsRepository.addRecipeVisit(recipeId, day));
        }
    }

    private boolean counts() {
        return properties.countingEnabled() && !currentUserService.isAdmin()
                && !KnownRobots.matches(request.getHeader(HttpHeaders.USER_AGENT));
    }

    private void count(String page, Consumer<LocalDate> add) {
        LocalDate today = TimeConfig.today(clock);
        if (!visitors.isFirstVisit(today, addressResolver.currentAddress(), page)) {
            return;
        }
        try {
            add.accept(today);
            log.debug("Visit counted: {}", page);
        } catch (DataAccessException exception) {
            log.warn("Visit not counted: {}", page, exception);
        }
    }
}
