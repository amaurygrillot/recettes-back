package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import ilenreste.unpeu.recettesback.exceptions.RetryableException;
import ilenreste.unpeu.recettesback.properties.AuthRateLimitProperties.Allowance;
import ilenreste.unpeu.recettesback.properties.AuthRateLimitProperties;
import ilenreste.unpeu.recettesback.ratelimit.SlidingWindowLimiter;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

/**
 * The limits on logging in, registering and the password-reset flow (security audit SEC-002): without them, anyone can
 * try passwords against every account, create accounts in bulk and have the site send reset e-mails to any address.
 * Every refusal is a {@link RateLimitExceededException}: {@code 429} with {@code Retry-After}.
 * <p>
 * Three rules shape it, all written up in {@code docs/rate-limiting.md}:
 * <ul>
 *   <li><strong>An attacker cannot lock a real member out.</strong> Failed logins are counted per username
 *       <em>and</em> client address, so failures from somewhere else never touch the member's own budget; a single
 *       address is held back by its own limit on every attempt.</li>
 *   <li><strong>No refusal tells whether an account exists.</strong> The keys are the username and the e-mail address
 *       as they were <em>typed</em>, looked up nowhere, so an unknown name runs out exactly as a real one does, and every
 *       refusal says the same thing.</li>
 *   <li><strong>A refusal costs nothing.</strong> Every check runs before the password hash is computed, the account
 *       is looked up or the e-mail is sent.</li>
 * </ul>
 * The usernames and e-mail addresses are never logged: a username field is where people type their password by
 * mistake. The client address is, at {@code warn}, on every refusal: it is what someone reading the logs after an
 * attack needs.
 */
@Log4j2
@Component
public class AuthenticationRateLimiter {

    private static final String REFUSAL = "Too many attempts. Try again in %d seconds.";

    private final ClientAddressResolver clientAddress;
    private final SlidingWindowLimiter loginFailures;
    private final SlidingWindowLimiter loginAttempts;
    private final SlidingWindowLimiter registrations;
    private final SlidingWindowLimiter resetRequestsPerAddress;
    private final SlidingWindowLimiter resetRequestsPerEmail;
    private final SlidingWindowLimiter resetApplications;
    private final SlidingWindowLimiter codeFailures;
    private final SlidingWindowLimiter dailyCodeFailures;

    public AuthenticationRateLimiter(AuthRateLimitProperties properties, ClientAddressResolver clientAddress,
                                     Clock clock) {
        this.clientAddress = clientAddress;
        this.loginFailures = limiter(properties.loginFailuresPerAccountAndAddress(), clock);
        this.loginAttempts = limiter(properties.loginAttemptsPerAddress(), clock);
        this.registrations = limiter(properties.registrationsPerAddress(), clock);
        this.resetRequestsPerAddress = limiter(properties.resetRequestsPerAddress(), clock);
        this.resetRequestsPerEmail = limiter(properties.resetRequestsPerEmail(), clock);
        this.resetApplications = limiter(properties.resetApplicationsPerAddress(), clock);
        this.codeFailures = limiter(properties.codeFailuresPerAccount(), clock);
        this.dailyCodeFailures = limiter(properties.dailyCodeFailuresPerAccount(), clock);
    }

    /**
     * Before a login is checked: refused when this username has failed too often from this address, or this address
     * has tried too often. The attempt is counted against the address either way it then turns out.
     */
    public void requireLoginPermit(String username) {
        String address = clientAddress.currentAddress();
        refuseIfWaiting(loginFailures.waitFor(failureKey(username, address)), "login", "failed logins", address);
        refuseIfWaiting(loginAttempts.tryAcquire(address), "login", "login attempts", address);
    }

    /** After a login was refused (wrong password, unknown or disabled account: they are not told apart). */
    public void recordLoginFailure(String username) {
        loginFailures.record(failureKey(username, clientAddress.currentAddress()));
    }

    /**
     * After a login succeeded: the failures of this username from this address are forgiven, so that a member who
     * mistyped twice starts the next day from a clean slate.
     */
    public void recordLoginSuccess(String username) {
        loginFailures.forget(failureKey(username, clientAddress.currentAddress()));
    }

    /** Before an account is created; every attempt counts, a refused one ({@code 409}) included. */
    public void requireRegistrationPermit() {
        String address = clientAddress.currentAddress();
        refuseIfWaiting(registrations.tryAcquire(address), "registration", "registrations", address);
    }

    /**
     * Before a reset e-mail is asked for: per address, and per e-mail address typed — whether or not it belongs to an
     * account, so the refusal is no oracle. The address is checked first, so an address already refused does not also
     * spend the e-mail's allowance.
     */
    public void requireResetRequestPermit(String email) {
        String address = clientAddress.currentAddress();
        refuseIfWaiting(resetRequestsPerAddress.tryAcquire(address), "reset request", "reset requests", address);
        refuseIfWaiting(resetRequestsPerEmail.tryAcquire(normalized(email)),
                "reset request", "reset requests for one e-mail address", address);
    }

    /** Before a reset token is checked. */
    public void requireResetApplicationPermit() {
        String address = clientAddress.currentAddress();
        refuseIfWaiting(resetApplications.tryAcquire(address), "password reset", "password resets", address);
    }

    /**
     * Before a second-factor code is checked. Per account and not per address, unlike the password: only someone who
     * already has the password, or an open session, gets this far, so nobody else can use it to lock a member out.
     */
    public void requireCodePermit(String userId) {
        String address = clientAddress.currentAddress();
        refuseIfWaiting(codeFailures.waitFor(userId), "code", "wrong codes", address);
        refuseIfWaiting(dailyCodeFailures.waitFor(userId), "code", "wrong codes in a day", address);
    }

    public void recordCodeFailure(String userId) {
        codeFailures.record(userId);
        dailyCodeFailures.record(userId);
    }

    /** The day's count stays: the member's own logins must not give a guesser a new allowance each time. */
    public void recordCodeSuccess(String userId) {
        codeFailures.forget(userId);
    }

    private static SlidingWindowLimiter limiter(Allowance allowance, Clock clock) {
        return new SlidingWindowLimiter(allowance.limit(), allowance.window(), clock);
    }

    /**
     * Case is folded so that « Alice » and « alice » share one budget; usernames are compared as typed elsewhere, so
     * at worst two accounts differing only by case share it, which is stricter, never looser.
     */
    private static String failureKey(String username, String address) {
        return normalized(username) + '\n' + address;
    }

    private static String normalized(String typed) {
        return typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
    }

    private static void refuseIfWaiting(Optional<Duration> wait, String flow, String counted, String address) {
        wait.ifPresent(retryAfter -> {
            log.warn("Refusing a {} from {}: too many {}; retry in {}", flow, address, counted, retryAfter);
            throw new RateLimitExceededException(REFUSAL.formatted(RetryableException.wholeSeconds(retryAfter)),
                    retryAfter);
        });
    }
}
