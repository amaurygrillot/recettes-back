package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Period;

/**
 * Counting the visits (docs/visits.md).
 *
 * @param countingEnabled whether visits are counted. Off until the privacy page of the front end says so
 * @param retention       how long the daily totals are kept
 */
@ConfigurationProperties(prefix = "app.visits")
public record VisitProperties(boolean countingEnabled, Period retention) {
}
