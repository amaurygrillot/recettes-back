package ilenreste.unpeu.recettesback.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled}: the purge of orphan media ({@code MediaOrphanPurge}) is the one scheduled job. Spring
 * Boot's default scheduler, a single thread, is enough for it.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
