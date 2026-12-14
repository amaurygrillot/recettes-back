package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LoginServiceTest {

    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final AuthenticationRateLimiter rateLimiter = mock(AuthenticationRateLimiter.class);
    private final LoginService loginService = new LoginService(authenticationManager, rateLimiter);

    @Test
    void aSuccess_isReturnedAndForgivesThePreviousFailures() {
        Authentication authenticated = mock(Authentication.class);
        when(authenticationManager.authenticate(any())).thenReturn(authenticated);

        assertThat(loginService.authenticate("jane", "Password123")).isSameAs(authenticated);

        verify(rateLimiter).requireLoginPermit("jane");
        verify(rateLimiter).recordLoginSuccess("jane");
        verify(rateLimiter, never()).recordLoginFailure(any());
    }

    @Test
    void aFailure_isCountedAndRethrown() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> loginService.authenticate("jane", "wrong"))
                .isInstanceOf(BadCredentialsException.class);

        verify(rateLimiter).recordLoginFailure("jane");
        verify(rateLimiter, never()).recordLoginSuccess(any());
    }

    @Test
    void aRefusedAttempt_neverReachesThePasswordCheck() {
        doThrow(new RateLimitExceededException("Too many attempts.", Duration.ofMinutes(15)))
                .when(rateLimiter).requireLoginPermit("jane");

        assertThatThrownBy(() -> loginService.authenticate("jane", "Password123"))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(authenticationManager);
    }
}
