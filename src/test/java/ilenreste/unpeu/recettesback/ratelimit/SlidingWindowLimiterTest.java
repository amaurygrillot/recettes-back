package ilenreste.unpeu.recettesback.ratelimit;

import ilenreste.unpeu.recettesback.support.MovableClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The parts of the limiter the authentication flows use and the uploads do not: checking without counting, recording
 * an outcome, forgetting a key. The rolling window, the waits and the eviction are covered through
 * {@code UploadRateLimiterTest}, which drives the same code.
 */
class SlidingWindowLimiterTest {

    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final MovableClock clock = new MovableClock();
    private final SlidingWindowLimiter limiter = new SlidingWindowLimiter(2, WINDOW, clock);

    @Test
    void waitFor_countsNothing() {
        for (int check = 0; check < 5; check++) {
            assertThat(limiter.waitFor("key")).isEmpty();
        }

        assertThat(limiter.trackedKeys()).isZero();
    }

    @Test
    void record_countsWhatWaitForThenRefuses() {
        limiter.record("key");
        clock.advanceBy(Duration.ofMinutes(5));
        limiter.record("key");

        // The first failure leaves the window ten minutes from now.
        assertThat(limiter.waitFor("key")).contains(Duration.ofMinutes(10));
    }

    @Test
    void record_countsEvenPastTheLimit_soTheWaitFollowsTheOldestStillInside() {
        limiter.record("key");
        clock.advanceBy(Duration.ofMinutes(1));
        limiter.record("key");
        limiter.record("key");

        // The first has left the window; the two after it are still the limit, for one more minute.
        clock.advanceBy(WINDOW.minusMinutes(1));

        assertThat(limiter.waitFor("key")).contains(Duration.ofMinutes(1));
    }

    @Test
    void forget_clearsTheKey() {
        limiter.record("key");
        limiter.record("key");

        limiter.forget("key");

        assertThat(limiter.waitFor("key")).isEmpty();
        assertThat(limiter.tryAcquire("key")).isEmpty();
    }

    @Test
    void tryAcquire_refusesWithoutCounting() {
        limiter.tryAcquire("key");
        limiter.tryAcquire("key");

        assertThat(limiter.tryAcquire("key")).contains(WINDOW);
        clock.advanceBy(WINDOW.plusSeconds(1));
        assertThat(limiter.tryAcquire("key")).isEmpty();
    }

    @Test
    void exposesItsNumbers() {
        assertThat(limiter.limit()).isEqualTo(2);
        assertThat(limiter.window()).isEqualTo(WINDOW);
    }

    @Test
    void refusesALimitThatCouldNeverBeMet() {
        assertThatThrownBy(() -> new SlidingWindowLimiter(0, WINDOW, clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowLimiter(1, Duration.ZERO, clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowLimiter(1, null, clock))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
