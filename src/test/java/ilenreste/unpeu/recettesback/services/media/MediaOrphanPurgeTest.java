package ilenreste.unpeu.recettesback.services.media;

import ilenreste.unpeu.recettesback.properties.MediaProperties;
import ilenreste.unpeu.recettesback.support.MovableClock;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.time.Duration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MediaOrphanPurgeTest {

    @Test
    void purgesWhatWasUploadedBeforeTheRetention() {
        MediaService mediaService = mock(MediaService.class);
        MovableClock clock = new MovableClock();
        MediaProperties properties = new MediaProperties(Path.of("target", "test-media"), 8000, 40_000_000L,
                2000, 640, 0.85f, 4, Duration.ofSeconds(10), 20, Duration.ofMinutes(10),
                300, Duration.ofHours(1), DataSize.ofMegabytes(500), Duration.ofHours(24), Duration.ofHours(1));

        new MediaOrphanPurge(mediaService, properties, clock).purge();

        verify(mediaService).purgeOrphansUploadedBefore(clock.instant().minus(Duration.ofHours(24)));
    }
}
