package ilenreste.unpeu.recettesback.exceptions;

import org.springframework.util.unit.DataSize;

import java.net.URI;

/**
 * The member's pictures already fill their storage quota (security audit SEC-016) — {@code 409 Conflict}: the request
 * is well formed, it conflicts with what the member already stores. Not {@code 413}, which says <em>this</em> request
 * is too large and would send a client to shrink a file that is not the problem.
 * <p>
 * A {@link ResourceConflictException}, so anything that handles conflicts in general still sees it as one, with a
 * {@code type} of its own so that a client tells it apart from the other 409s without reading a message.
 */
public class StorageQuotaExceededException extends ResourceConflictException {

    public static final URI TYPE = URI.create("urn:recettes:problem:storage-quota-exceeded");
    public static final String TITLE = "Storage quota exceeded";

    public StorageQuotaExceededException(DataSize quota) {
        super("Your pictures already take up the %d MB you may store. Remove some from your recipes: they are freed "
                .formatted(quota.toMegabytes()) + "within a day.");
    }
}
