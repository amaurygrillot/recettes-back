package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import ilenreste.unpeu.recettesback.exceptions.PasswordResetFailedException;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.models.users.requests.ResetPasswordRequest;
import ilenreste.unpeu.recettesback.models.users.requests.UpdateUserRequest;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private UsersRepository usersRepository;
    @Mock
    private PasswordResetTokenService tokenService;
    @Mock
    private MailService mailService;
    @Mock
    private UserService userService;
    @Mock
    private AuthenticationRateLimiter rateLimiter;

    private PasswordResetService passwordResetService;

    @BeforeEach
    void setUp() {
        passwordResetService = new PasswordResetService(usersRepository, tokenService, mailService, userService,
                rateLimiter);
    }

    @Test
    void requestReset_looksNothingUpAndSendsNothing_whenRateLimited() {
        doThrow(new RateLimitExceededException("Too many attempts.", Duration.ofMinutes(5)))
                .when(rateLimiter).requireResetRequestPermit("jane@example.com");

        assertThatThrownBy(() -> passwordResetService.requestReset("jane@example.com"))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(usersRepository, tokenService, mailService);
    }

    @Test
    void resetPassword_checksNoToken_whenRateLimited() {
        doThrow(new RateLimitExceededException("Too many attempts.", Duration.ofMinutes(5)))
                .when(rateLimiter).requireResetApplicationPermit();

        assertThatThrownBy(() -> passwordResetService.resetPassword(
                new ResetPasswordRequest("jane@example.com", "token", "NewPassword123")))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(usersRepository, tokenService, userService);
    }

    @Test
    void requestReset_issuesTokenAndSendsMail_whenEmailIsRegistered() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setEmail("jane@example.com");
        when(usersRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        when(tokenService.issueToken(user)).thenReturn("raw-token");

        passwordResetService.requestReset("jane@example.com");

        verify(mailService).sendPasswordResetEmail("jane@example.com", "raw-token");
    }

    @Test
    void requestReset_doesNothingObservable_whenEmailIsUnknown() {
        when(usersRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatCode(() -> passwordResetService.requestReset("ghost@example.com"))
                .doesNotThrowAnyException();

        verifyNoInteractions(tokenService, mailService);
    }

    @Test
    void resetPassword_updatesPassword_whenTokenIsValid() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setEmail("jane@example.com");
        when(usersRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));

        ResetPasswordRequest request = new ResetPasswordRequest("jane@example.com", "raw-token", "NewPassword123");

        passwordResetService.resetPassword(request);

        verify(tokenService).consumeToken(user, "raw-token");

        // applyNewPassword, not updateUser: updateUser demands the caller's *current* password
        // before it will change a password, which is exactly what somebody who has forgotten it
        // cannot supply. The token consumed above is the proof of identity in this flow.
        verify(userService).applyNewPassword(user, "NewPassword123");
        verify(userService, never()).updateUser(any(), any());
    }

    /**
     * The reset path must stay open without a current password - that is the whole point of a
     * "forgot password" flow - while the authenticated self-service path
     * ({@code PUT /users/update}) requires one. This asserts the reset side of that split; the
     * {@code updateUser} side is asserted in {@code UserServiceTest}.
     */
    @Test
    void resetPassword_neverNeedsTheCurrentPassword() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setEmail("jane@example.com");
        when(usersRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));

        passwordResetService.resetPassword(
                new ResetPasswordRequest("jane@example.com", "raw-token", "BrandNewPassword1"));

        verify(userService).applyNewPassword(user, "BrandNewPassword1");
    }

    @Test
    void resetPassword_throws_whenEmailIsUnknown() {
        when(usersRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        ResetPasswordRequest request = new ResetPasswordRequest("ghost@example.com", "raw-token", "NewPassword123");

        assertThatThrownBy(() -> passwordResetService.resetPassword(request))
                .isInstanceOf(PasswordResetFailedException.class);

        verifyNoInteractions(tokenService, userService);
    }

    @Test
    void resetPassword_doesNotUpdatePassword_whenTokenIsInvalid() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setEmail("jane@example.com");
        when(usersRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
        doThrow(new PasswordResetFailedException("Invalid or expired password reset token"))
                .when(tokenService).consumeToken(user, "bad-token");

        ResetPasswordRequest request = new ResetPasswordRequest("jane@example.com", "bad-token", "NewPassword123");

        assertThatThrownBy(() -> passwordResetService.resetPassword(request))
                .isInstanceOf(PasswordResetFailedException.class);

        verifyNoInteractions(userService);
    }
}
