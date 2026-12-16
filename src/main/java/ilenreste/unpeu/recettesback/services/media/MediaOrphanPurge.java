package ilenreste.unpeu.recettesback.services.media;

import ilenreste.unpeu.recettesback.properties.MediaProperties;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Deletes, every {@code app.media.orphan-purge-interval}, the pictures uploaded and attached to nothing for longer than
 * {@code app.media.orphan-retention} (security audit SEC-016). A member who abandons a form leaves a picture behind:
 * without this it stayed for ever, counted against their quota and filling the disk shared by both environments.
 * <p>
 * Only the timing lives here; what an orphan is and how it is deleted safely is
 * {@link MediaService#purgeOrphansUploadedBefore}. See {@code docs/media-storage.md}.
 */
@Log4j2
@Component
public class MediaOrphanPurge {

    private final MediaService mediaService;
    private final MediaProperties properties;
    private final Clock clock;

    public MediaOrphanPurge(MediaService mediaService, MediaProperties properties, Clock clock) {
        this.mediaService = mediaService;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * The first run is one interval after the start, never at it: not in the middle of a test run, and not once per
     * restart when a deployment restarts the server several times.
     */
    @Scheduled(fixedDelayString = "${app.media.orphan-purge-interval}",
            initialDelayString = "${app.media.orphan-purge-interval}")
    public void purge() {
        log.debug("Orphan media purge starting");
        mediaService.purgeOrphansUploadedBefore(clock.instant().minus(properties.orphanRetention()));
    }
}
