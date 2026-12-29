package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * How long the data that has stopped serving is kept before {@code RetentionPurge} deletes it (security audit SEC-035).
 * The numbers and the reason for each are in {@code docs/data-retention.md}.
 * <p>
 * An expired password-reset token has no setting: it is deleted at the first run after it expires, since it opens
 * nothing any more and its answer is the same whether the row is there or not.
 *
 * @param pendingAccount how long an account may wait for an administrator's approval before it is deleted
 * @param adminActions   how long the journal of administrators' actions keeps a line
 * @param purgeInterval  how often the purges run
 */
@ConfigurationProperties(prefix = "app.retention")
public record RetentionProperties(Duration pendingAccount, Duration adminActions, Duration purgeInterval) {
}
