package ilenreste.unpeu.recettesback.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled}, for the purges: orphan media ({@code MediaOrphanPurge}), accounts left waiting for
 * approval and expired reset tokens ({@code RetentionPurge}), and old visits ({@code VisitPurge}). Spring Boot's
 * default scheduler, a single thread, is enough for them: each takes a moment, once an hour.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
