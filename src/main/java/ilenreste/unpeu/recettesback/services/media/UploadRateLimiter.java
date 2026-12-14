package ilenreste.unpeu.recettesback.services.media;

import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import ilenreste.unpeu.recettesback.exceptions.RetryableException;
import ilenreste.unpeu.recettesback.properties.MediaProperties;
import ilenreste.unpeu.recettesback.ratelimit.SlidingWindowLimiter;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * How many uploads one account may make inside a rolling window.
 * <p>
 * Without this, one authenticated user can post 1000 files in a row and fill the
 * disk, and nothing in the pipeline objects: every gate in {@code MediaService}
 * is about <em>one</em> file (is it a JPEG, is it too many pixels, is the decoder
 * busy) and all of them pass a thousand times in a row. The storage root is a VPS
 * volume shared with the database, so a full disk is not "uploads stop working",
 * it is "Postgres stops accepting writes".
 * <p>
 * The counting — a rolling window per key, in memory, with its trade-offs — is
 * {@link SlidingWindowLimiter}'s, shared with the limits on the authentication
 * flows; this class only decides what the key is (the uploader) and what the
 * refusal says.
 * <p>
 * It is also not a quota. It bounds the <em>rate</em>, so a determined uploader
 * can still fill a disk slowly; see {@code docs/media-storage.md}.
 */
@Log4j2
@Component
public class UploadRateLimiter {

    private final MediaProperties properties;
    private final SlidingWindowLimiter uploadsByUser;

    public UploadRateLimiter(MediaProperties properties, Clock clock) {
        this.properties = properties;
        this.uploadsByUser = new SlidingWindowLimiter(properties.uploadLimit(), properties.uploadLimitWindow(), clock);
    }

    /**
     * Counts one upload against {@code userId}'s allowance.
     *
     * @throws RateLimitExceededException if the allowance is already spent, carrying the wait
     *                                   until the oldest counted upload leaves the window. Nothing
     *                                   is counted in that case, so a refused caller does not push
     *                                   their own window further out by retrying
     */
    public void requirePermit(String userId) {
        uploadsByUser.tryAcquire(userId).ifPresent(wait -> {
            log.warn("Refusing an upload from user {}: {} uploads already in the last {}",
                    userId, properties.uploadLimit(), properties.uploadLimitWindow());
            throw new RateLimitExceededException(
                    "You have uploaded %d files in the last %d minutes, which is the limit. Try again in %d seconds."
                            .formatted(properties.uploadLimit(),
                                    properties.uploadLimitWindow().toMinutes(),
                                    RetryableException.wholeSeconds(wait)),
                    wait);
        });
        log.debug("Upload permitted for user {}", userId);
    }

    /**
     * How many accounts the limiter is currently holding timestamps for.
     * <p>
     * Package-private and here for {@code UploadRateLimiterTest}: eviction's only
     * observable effect is memory the test cannot otherwise see.
     */
    int trackedUsers() {
        return uploadsByUser.trackedKeys();
    }
}
