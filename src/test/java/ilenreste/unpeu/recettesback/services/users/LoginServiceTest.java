package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.AccountPendingApprovalException;
import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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

@ExtendWith(OutputCaptureExtension.class)
class LoginServiceTest {

    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final AuthenticationRateLimiter rateLimiter = mock(AuthenticationRateLimiter.class);
    private final ClientAddressResolver clientAddress = mock(ClientAddressResolver.class);
    private final LoginService loginService = new LoginService(authenticationManager, rateLimiter, clientAddress);

    /**
     * Security audit SEC-009: a success is logged, with the account's id and the client's address, and never the
     * username typed or the password.
     */
    @Test
    void aSuccess_isLoggedWithTheAccountIdAndTheAddress(CapturedOutput output) {
        UserEntity approved = new UserEntity();
        approved.setId("approved-id");
        approved.setUsername("jane");
        approved.setPassword("hash");
        approved.setEnabled(true);
        approved.setApprovedAt(java.time.Instant.parse("2026-12-01T00:00:00Z"));
        Authentication authenticated = mock(Authentication.class);
        when(authenticated.getPrincipal()).thenReturn(new CustomUserDetails(approved));
        when(authenticationManager.authenticate(any())).thenReturn(authenticated);
        when(clientAddress.currentAddress()).thenReturn("203.0.113.7");

        loginService.authenticate("jane", "Password1234!");

        assertThat(output).contains("Password accepted for user approved-id from 203.0.113.7")
                .doesNotContain("Password1234!");
    }

    @Test
    void aFailure_isLoggedWithTheAddress_butNotWhatWasTyped(CapturedOutput output) {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));
        when(clientAddress.currentAddress()).thenReturn("203.0.113.7");

        assertThatThrownBy(() -> loginService.authenticate("typed-username", "typed-password"))
                .isInstanceOf(BadCredentialsException.class);

        assertThat(output).contains("Login refused from 203.0.113.7: BadCredentialsException")
                .doesNotContain("typed-username").doesNotContain("typed-password");
    }

    @Test
    void aSuccess_isReturnedAndForgivesThePreviousFailures() {
        Authentication authenticated = mock(Authentication.class);
        when(authenticationManager.authenticate(any())).thenReturn(authenticated);

        assertThat(loginService.authenticate("jane", "Password1234!")).isSameAs(authenticated);

        verify(rateLimiter).requireLoginPermit("jane");
        verify(rateLimiter).recordLoginSuccess("jane");
        verify(rateLimiter, never()).recordLoginFailure(any());
    }

    @Test
    void theRightPassword_forAnAccountWaitingForApproval_isRefusedWithItsOwnException() {
        UserEntity waiting = new UserEntity();
        waiting.setId("waiting-id");
        waiting.setUsername("jane");
        waiting.setPassword("hash");
        waiting.setEnabled(true);
        Authentication authenticated = mock(Authentication.class);
        when(authenticated.getPrincipal()).thenReturn(new CustomUserDetails(waiting));
        when(authenticationManager.authenticate(any())).thenReturn(authenticated);

        assertThatThrownBy(() -> loginService.authenticate("jane", "Password1234!"))
                .isInstanceOf(AccountPendingApprovalException.class);

        // The password was right: not a failure towards the limit.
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

        assertThatThrownBy(() -> loginService.authenticate("jane", "Password1234!"))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(authenticationManager);
    }
}
