package ilenreste.unpeu.recettesback.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * At most {@code limit} events per key inside a rolling {@code window}: the one counting mechanism behind every rate
 * limit of the application (uploads per account, login attempts per address, password-reset e-mails per address…).
 * A plain object, not a bean: each limit owns one, built with its own numbers.
 *
 * <h2>Rolling window, not a fixed one</h2>
 * Timestamps are kept per key and the ones older than the window are dropped on each check. A fixed window — a counter
 * reset every ten minutes — lets a caller send the whole allowance at 09:59:59 and the whole allowance again at
 * 10:00:01, which is twice the limit in two seconds, exactly the burst a limit exists to stop. Keeping the timestamps
 * costs at most {@code limit} instants per key.
 *
 * <h2>In memory, and what that means</h2>
 * The counters live in this instance's heap: a restart forgives everyone, and a second instance would double every
 * limit. Both are accepted on a single-instance deployment (see {@code docs/rate-limiting.md}).
 *
 * <h2>Concurrency</h2>
 * Every deque is read and written only inside {@link ConcurrentHashMap#compute} on its own key, which is what makes
 * the read-trim-decide-append sequence atomic per key: two requests on two Tomcat threads cannot both see « one slot
 * left » and take it.
 */
public final class SlidingWindowLimiter {

    /**
     * Map size at which a check also drops the keys whose windows have drained. Nothing else would: a key is trimmed
     * only when it is seen again, so a key seen once would otherwise be held until the next restart. A safety valve
     * at a round number rather than a scheduled job: a few thousand drained entries are harmless.
     */
    static final int EVICTION_THRESHOLD = 1000;

    private final int limit;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> eventsByKey = new ConcurrentHashMap<>();

    public SlidingWindowLimiter(int limit, Duration window, Clock clock) {
        if (limit < 1 || window == null || window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("A rate limit needs a positive limit and window, not %d per %s"
                    .formatted(limit, window));
        }
        this.limit = limit;
        this.window = window;
        this.clock = clock;
    }

    /**
     * Counts one event for {@code key}, unless its allowance is spent.
     *
     * @return empty when the event was counted; otherwise how long until the oldest counted event leaves the window.
     * A refused event is not counted, so a caller who retries does not push their own window further out
     */
    public Optional<Duration> tryAcquire(String key) {
        return decide(key, true);
    }

    /**
     * The decision {@link #tryAcquire} would take, without counting anything: for the limits that count only some
     * outcomes (failed logins), checked before the attempt and {@linkplain #record recorded} after it.
     */
    public Optional<Duration> waitFor(String key) {
        return decide(key, false);
    }

    /** Counts one event for {@code key} whatever its allowance: the outcome has already happened. */
    public void record(String key) {
        evictIfCrowded();
        Instant now = clock.instant();
        eventsByKey.compute(key, (k, previous) -> {
            Deque<Instant> recent = trimmed(previous, now);
            recent.addLast(now);
            return recent;
        });
    }

    /** Forgets every event counted for {@code key}: a successful login clears its failures. */
    public void forget(String key) {
        eventsByKey.remove(key);
    }

    public int limit() {
        return limit;
    }

    public Duration window() {
        return window;
    }

    /** How many keys are held: eviction's only observable effect, for the tests. */
    public int trackedKeys() {
        return eventsByKey.size();
    }

    private Optional<Duration> decide(String key, boolean countIfAllowed) {
        evictIfCrowded();
        Instant now = clock.instant();
        // The single value the compute block needs to hand back out: null when allowed.
        Duration[] wait = new Duration[1];
        eventsByKey.compute(key, (k, previous) -> {
            Deque<Instant> recent = trimmed(previous, now);
            if (recent.size() >= limit) {
                wait[0] = Duration.between(now, recent.peekFirst().plus(window));
            } else if (countIfAllowed) {
                recent.addLast(now);
            }
            // An empty deque is not kept: a check that counted nothing must not grow the map.
            return recent.isEmpty() ? null : recent;
        });
        return Optional.ofNullable(wait[0]);
    }

    private Deque<Instant> trimmed(Deque<Instant> previous, Instant now) {
        Deque<Instant> recent = previous == null ? new ArrayDeque<>() : previous;
        Instant windowStart = now.minus(window);
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(windowStart)) {
            recent.pollFirst();
        }
        return recent;
    }

    /**
     * Drops the keys whose windows have drained, once the map is large. Per-key {@code compute} again rather than a
     * {@code values().removeIf}: reading a deque from the values view while another thread appends to it is exactly
     * the unsynchronised access that makes {@link ArrayDeque} unsafe.
     */
    private void evictIfCrowded() {
        if (eventsByKey.size() < EVICTION_THRESHOLD) {
            return;
        }
        Instant now = clock.instant();
        for (String key : eventsByKey.keySet()) {
            eventsByKey.compute(key, (k, events) -> {
                if (events == null) {
                    return null;
                }
                Deque<Instant> recent = trimmed(events, now);
                return recent.isEmpty() ? null : recent;
            });
        }
    }
}
