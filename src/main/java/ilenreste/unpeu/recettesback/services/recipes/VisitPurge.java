package ilenreste.unpeu.recettesback.services.recipes;

import ilenreste.unpeu.recettesback.configuration.TimeConfig;
import ilenreste.unpeu.recettesback.properties.VisitProperties;
import ilenreste.unpeu.recettesback.repositories.recipes.VisitsRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Deletes, every {@code app.retention.purge-interval}, the daily totals older than {@code app.visits.retention}. Even
 * while the counting is off. See docs/data-retention.md.
 */
@Log4j2
@Component
public class VisitPurge {

    private final VisitsRepository visitsRepository;
    private final VisitProperties properties;
    private final Clock clock;

    public VisitPurge(VisitsRepository visitsRepository, VisitProperties properties, Clock clock) {
        this.visitsRepository = visitsRepository;
        this.properties = properties;
        this.clock = clock;
    }

    /** First run one interval after the start, never at it, for the reasons given on {@code MediaOrphanPurge}. */
    @Scheduled(fixedDelayString = "${app.retention.purge-interval}",
            initialDelayString = "${app.retention.purge-interval}")
    public void purge() {
        LocalDate oldest = TimeConfig.today(clock).minus(properties.retention());
        int deleted = visitsRepository.deleteBefore(oldest);
        if (deleted > 0) {
            log.info("Visits purge: {} daily totals before {} deleted", deleted, oldest);
        }
    }
}
