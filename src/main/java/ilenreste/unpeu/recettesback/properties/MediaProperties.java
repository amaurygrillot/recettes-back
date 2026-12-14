package ilenreste.unpeu.recettesback.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Everything tunable about the media pipeline, in one place.
 * <p>
 * Lives in {@code properties} rather than {@code configuration}: it is bound
 * data, not wiring. It declares no bean, holds no logic and is picked up by the
 * {@code @ConfigurationPropertiesScan} on the application class, which is why
 * nothing in {@code configuration} has to know it exists. It is not in
 * {@code models} either — those records cross the HTTP boundary as request or
 * response bodies, and this one never leaves the server.
 * <p>
 * There is deliberately no {@code app.media.max-file-size} mirroring
 * {@code spring.servlet.multipart.max-file-size}: the servlet container rejects
 * an oversized part before a single byte reaches application code, so a second
 * copy of that number would be a value that must agree with another one and
 * eventually will not.
 *
 * @param storagePath             root directory for stored bytes. On the VPS this must be
 *                                <strong>outside</strong> the deployment directory, or a redeploy
 *                                wipes every image
 * @param maxDimension            largest accepted width or height, read from the header before
 *                                decoding
 * @param maxPixels               largest accepted total pixel count. Both halves are needed:
 *                                8000x8000 passes a per-edge check and is still 64 MP, which is
 *                                256 MB of heap as a raster
 * @param maxStoredEdge           longest edge of the stored image after downscaling
 * @param thumbnailEdge           longest edge of the stored thumbnail
 * @param jpegQuality             re-encode quality, 0..1
 * @param maxConcurrentProcessing how many uploads may decode at once. Decoding is the
 *                                memory-hungry step and Tomcat would otherwise run it on every
 *                                request thread simultaneously
 * @param processingTimeout       how long an upload waits for a processing permit before the
 *                                request is answered 503
 * @param uploadLimit             how many uploads one account may make inside
 *                                {@code uploadLimitWindow}. Not a quota — it bounds the rate at
 *                                which one user can consume disk, which is the half of the
 *                                problem a single request cannot see
 * @param uploadLimitWindow       the rolling window {@code uploadLimit} is counted over
 * @param globalUploadLimit       how many uploads all ordinary accounts together may make inside
 *                                {@code globalUploadLimitWindow}: what bounds the disk when one person
 *                                spreads uploads over many accounts. Beyond it, 503: the server is at
 *                                capacity, nobody in particular is at fault
 * @param globalUploadLimitWindow the rolling window {@code globalUploadLimit} is counted over
 * @param storageQuota            the total size of the pictures one member may keep, summed over the
 *                                stored full-size images. Beyond it, a typed 409
 * @param orphanRetention         how long a picture uploaded and attached to nothing is kept before the
 *                                purge deletes it: long enough for a form left open, short enough that
 *                                an abandoned upload stops counting against its uploader's quota
 * @param orphanPurgeInterval     how often the purge runs
 */
@ConfigurationProperties(prefix = "app.media")
public record MediaProperties(
        Path storagePath,
        int maxDimension,
        long maxPixels,
        int maxStoredEdge,
        int thumbnailEdge,
        float jpegQuality,
        int maxConcurrentProcessing,
        Duration processingTimeout,
        int uploadLimit,
        Duration uploadLimitWindow,
        int globalUploadLimit,
        Duration globalUploadLimitWindow,
        DataSize storageQuota,
        Duration orphanRetention,
        Duration orphanPurgeInterval
) {
}
