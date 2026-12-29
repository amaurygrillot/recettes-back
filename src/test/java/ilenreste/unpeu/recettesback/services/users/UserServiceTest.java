package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.exceptions.RateLimitExceededException;
import java.time.Duration;
import ilenreste.unpeu.recettesback.entities.users.RoleEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.entities.users.UserRolesEntity;
import ilenreste.unpeu.recettesback.exceptions.CommonPasswordException;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.ResourceConflictException;
import ilenreste.unpeu.recettesback.mappers.users.UserMapper;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.models.users.requests.CreateUserRequest;
import ilenreste.unpeu.recettesback.models.users.requests.UpdateUserRequest;
import ilenreste.unpeu.recettesback.models.users.responses.UserResponse;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UsersRepository usersRepository;
    @Mock
    private RolesRepository rolesRepository;
    @Mock
    private UserRolesRepository userRolesRepository;
    @Mock
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationRateLimiter rateLimiter;
    @Mock
    private PasswordResetTokenService resetTokens;
    @Mock
    private ClientAddressResolver clientAddress;
    @Mock
    private ApplicationEventPublisher events;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(usersRepository, rolesRepository, userRolesRepository,
                passwordEncoder, new UserMapper(), rateLimiter, resetTokens, clientAddress, events,
                new CommonPasswords());
    }

    @Test
    void createUser_looksNothingUp_whenRateLimited() {
        CreateUserRequest request = new CreateUserRequest("jane", "Password1234!", "jane@example.com", "Jane", "Doe");
        doThrow(new RateLimitExceededException("Too many attempts.",
                Duration.ofHours(1))).when(rateLimiter).requireRegistrationPermit();

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(usersRepository, rolesRepository, userRolesRepository, passwordEncoder);
    }

    /*
     * Security audit SEC-013: a password on the list of the most used ones is refused wherever a password is set,
     * whatever its case, before anything is looked up or written.
     */

    @Test
    void createUser_refusesACommonPassword_beforeCountingTheAttempt() {
        CreateUserRequest request = new CreateUserRequest("jane", "Qwerty123456", "jane@example.com", "Jane", "Doe");

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(CommonPasswordException.class);

        verifyNoInteractions(rateLimiter, usersRepository, passwordEncoder);
    }

    @Test
    void updateUser_refusesACommonNewPassword() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();

        assertThatThrownBy(() -> userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.of("qwerty123456"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1"))))
                .isInstanceOf(CommonPasswordException.class);

        assertThat(user.getPassword()).isEqualTo("current-hash");
        verify(usersRepository, never()).save(any());
        verifyNoInteractions(resetTokens, events);
    }

    @Test
    void applyNewPassword_refusesACommonPassword() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setPassword("old-hash");

        assertThatThrownBy(() -> userService.applyNewPassword(user, "1q2w3e4r5t6y"))
                .isInstanceOf(CommonPasswordException.class);

        assertThat(user.getPassword()).isEqualTo("old-hash");
        verifyNoInteractions(usersRepository, events);
    }

    @Test
    void createUser_throwsConflict_whenUsernameAlreadyExists() {
        CreateUserRequest request = new CreateUserRequest("jane", "Password1234!", "jane@example.com", "Jane", "Doe");
        when(usersRepository.existsByUsername("jane")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessage("Username already exists");

        verifyNoInteractions(rolesRepository, userRolesRepository, passwordEncoder);
    }

    @Test
    void createUser_savesHashedPasswordAndAssignsUserRole_whenUsernameIsAvailable() {
        CreateUserRequest request = new CreateUserRequest("jane", "Password1234!", "jane@example.com", "Jane", "Doe");
        when(usersRepository.existsByUsername("jane")).thenReturn(false);
        when(passwordEncoder.encode("Password1234!")).thenReturn("hashed-password");

        UserEntity savedUser = new UserEntity();
        savedUser.setId("user-1");
        when(usersRepository.save(any(UserEntity.class))).thenReturn(savedUser);

        RoleEntity userRole = new RoleEntity();
        userRole.setName("USER");
        when(rolesRepository.findByNameEqualsIgnoreCase("USER")).thenReturn(userRole);

        UserResponse created = userService.createUser(request);

        // The response is the confirmation the endpoint had no way to give before: an id to
        // follow, and the role the account actually ended up with.
        assertThat(created.id()).isEqualTo("user-1");
        assertThat(created.roles()).containsExactly("USER");

        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(usersRepository).save(userCaptor.capture());
        UserEntity persistedUser = userCaptor.getValue();
        assertThat(persistedUser.getUsername()).isEqualTo("jane");
        assertThat(persistedUser.getPassword()).isEqualTo("hashed-password");
        assertThat(persistedUser.isEnabled()).isTrue();
        assertThat(persistedUser.getEmail()).isEqualTo("jane@example.com");
        assertThat(persistedUser.getFirstname()).isEqualTo("Jane");
        assertThat(persistedUser.getLastname()).isEqualTo("Doe");

        ArgumentCaptor<UserRolesEntity> userRolesCaptor = ArgumentCaptor.forClass(UserRolesEntity.class);
        verify(userRolesRepository).save(userRolesCaptor.capture());
        assertThat(userRolesCaptor.getValue().getUser()).isEqualTo(savedUser);
        assertThat(userRolesCaptor.getValue().getRole()).isEqualTo(userRole);
    }

    @Test
    void createUser_tellsTheAdministrators_onlyWhenNobodyWaitedYet() {
        CreateUserRequest request = new CreateUserRequest("jane", "Password1234!", "jane@example.com", "Jane", "Doe");
        RoleEntity role = new RoleEntity();
        role.setName("USER");
        when(rolesRepository.findByNameEqualsIgnoreCase("USER")).thenReturn(role);
        UserEntity saved = new UserEntity();
        saved.setId("user-1");
        when(usersRepository.save(any())).thenReturn(saved);
        when(usersRepository.existsByApprovedAtIsNull()).thenReturn(false, true);

        userService.createUser(request);
        userService.createUser(request);

        verify(events, times(1)).publishEvent(new RegistrationWaitingEvent("user-1"));
    }

    @Test
    void createUser_failsLoudly_whenTheUserRoleHasNotBeenSeeded() {
        // Left unchecked this surfaced two statements later as a NOT NULL violation on
        // user_roles.role_id: a 500 whose message pointed at the join table rather than at the
        // missing row, and which the password-reset advice would then have reported as a 400.
        CreateUserRequest request = new CreateUserRequest("jane", "Password1234!", "jane@example.com", "Jane", "Doe");
        when(usersRepository.existsByUsername("jane")).thenReturn(false);
        when(rolesRepository.findByNameEqualsIgnoreCase("USER")).thenReturn(null);

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("USER");

        // Nothing is written: no half-created account without its role.
        verify(usersRepository, never()).save(any());
        verify(userRolesRepository, never()).save(any());
    }

    /** Every field absent: the shape a partial update that touches nothing takes. */
    private static UpdateUserRequest nothing() {
        return new UpdateUserRequest(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    /**
     * A stored account whose password hash is {@code "current-hash"}.
     * <p>
     * The {@code matches} stub is deliberately <em>not</em> here: the refusal tests
     * never reach it, and stubbing it for them would be the unnecessary stubbing
     * Mockito's strict mode rejects. Tests that expect the check to pass call
     * {@link #currentPasswordIsCorrect()}.
     */
    private UserEntity accountWithKnownPassword() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setUsername("old-username");
        user.setEmail("old@example.com");
        user.setFirstname("Old");
        user.setLastname("Name");
        user.setPassword("current-hash");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        return user;
    }

    /** Makes {@code "CurrentPassword1"} the account's correct current password. */
    private void currentPasswordIsCorrect() {
        when(passwordEncoder.matches("CurrentPassword1", "current-hash")).thenReturn(true);
    }

    @Test
    void updateUserById_throwsNotFound_whenUserDoesNotExist() {
        when(usersRepository.findById("missing-id")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateUser("missing-id", nothing()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("No user with id missing-id");

        verify(usersRepository, never()).save(any());
    }

    @Test
    void updateUser_appliesANonCredentialFieldWithoutAskingForTheCurrentPassword() {
        // Fixing your first name is not a credential change: demanding a password to fix a typo would
        // train people to type it into whatever asks.
        UserEntity user = new UserEntity();
        user.setId("user-1");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        returnsWhatItIsGiven();
        UpdateUserRequest request = new UpdateUserRequest(
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of("Newname"), Optional.empty(), Optional.empty());

        userService.updateUser("user-1", request);

        assertThat(user.getFirstname()).isEqualTo("Newname");
        verify(usersRepository).save(user);
        verifyNoInteractions(resetTokens);
    }

    @Test
    void updateUser_appliesEveryPresentField_andHashesNewPassword() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        when(passwordEncoder.encode("NewPassword123")).thenReturn("new-hash");
        returnsWhatItIsGiven();

        UpdateUserRequest request = new UpdateUserRequest(
                Optional.of("new-username"),
                Optional.of("NewPassword123"),
                Optional.of("new@example.com"),
                Optional.of("New"),
                Optional.of("Lastname"),
                Optional.of("CurrentPassword1"));

        userService.updateUser("user-1", request);

        assertThat(user.getUsername()).isEqualTo("new-username");
        assertThat(user.getEmail()).isEqualTo("new@example.com");
        assertThat(user.getFirstname()).isEqualTo("New");
        assertThat(user.getLastname()).isEqualTo("Lastname");
        assertThat(user.getPassword()).isEqualTo("new-hash");
        verify(usersRepository).save(user);
    }

    /*
     * Security audit SEC-011: a reset link mailed before a credential change must not open the account after it.
     * Each change alone revokes, since either one is what an owner does after noticing someone else got in.
     */

    @Test
    void updateUser_revokesOutstandingResetTokens_whenThePasswordChanges() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        when(passwordEncoder.encode("NewPassword123")).thenReturn("new-hash");
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.of("NewPassword123"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        verify(resetTokens).revokeAll(user);
    }

    @Test
    void updateUser_revokesOutstandingResetTokens_whenTheEmailChanges() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.empty(), Optional.of("new@example.com"),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        verify(resetTokens).revokeAll(user);
    }

    /*
     * Security audit SEC-030: each committed credential change is announced to the address the account had before.
     */

    @Test
    void updateUser_announcesAnEmailChange_toTheOldAddress() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.empty(), Optional.of("new@example.com"),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        verify(events).publishEvent(new AccountChangedEvent("user-1", "old@example.com", Set.of(AccountChange.EMAIL)));
        assertThat(user.getEmail()).isEqualTo("new@example.com");
    }

    @Test
    void updateUser_announcesEveryCredentialThatChanged_inOneNotice() {
        accountWithKnownPassword();
        currentPasswordIsCorrect();
        when(passwordEncoder.encode("NewPassword123")).thenReturn("new-hash");
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.of("new-username"), Optional.of("NewPassword123"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        verify(events).publishEvent(new AccountChangedEvent("user-1", "old@example.com",
                Set.of(AccountChange.PASSWORD, AccountChange.USERNAME)));
    }

    @Test
    void updateUser_announcesNothing_whenTheEmailSentIsTheCurrentOne() {
        accountWithKnownPassword();
        currentPasswordIsCorrect();
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.empty(), Optional.of("old@example.com"),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        verifyNoInteractions(events);
    }

    @Test
    void updateUser_announcesNothing_forANameChange() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of("Janet"), Optional.empty(), Optional.empty()));

        verifyNoInteractions(events);
    }

    @Test
    void applyNewPassword_announcesTheReset() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setEmail("jane@example.com");
        returnsWhatItIsGiven();

        userService.applyNewPassword(user, "NewPassword123");

        verify(events).publishEvent(new AccountChangedEvent("user-1", "jane@example.com",
                Set.of(AccountChange.PASSWORD_RESET)));
    }

    /*
     * Security audit SEC-010: a password change, a reset and « log out everywhere » end every session; nothing else
     * does.
     */

    @Test
    void aPasswordChange_endsEverySession() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.of("NewPassword123"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        assertThat(user.getTokenVersion()).isEqualTo(1);
    }

    @Test
    void anEmailOrUsernameChange_keepsTheSessions() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.of("new-username"), Optional.empty(), Optional.of("new@example.com"),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        assertThat(user.getTokenVersion()).isZero();
    }

    @Test
    void aReset_endsEverySession() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        returnsWhatItIsGiven();

        userService.applyNewPassword(user, "NewPassword123");

        assertThat(user.getTokenVersion()).isEqualTo(1);
    }

    @Test
    void logoutEverywhere_endsEverySession_each_time() {
        UserEntity user = accountWithKnownPassword();
        returnsWhatItIsGiven();

        userService.logoutEverywhere("user-1");
        userService.logoutEverywhere("user-1");

        assertThat(user.getTokenVersion()).isEqualTo(2);
        verifyNoInteractions(events, resetTokens);
    }

    @Test
    void logoutEverywhere_throwsNotFound_forAnAccountThatIsGone() {
        when(usersRepository.findById("gone")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.logoutEverywhere("gone"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateUser_revokesNothing_whenTheCredentialChangeIsRefused() {
        accountWithKnownPassword();

        assertThatThrownBy(() -> userService.updateUser("user-1", new UpdateUserRequest(
                Optional.empty(), Optional.of("NewPassword123"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("WrongPassword1"))))
                .isInstanceOf(ForbiddenOperationException.class);

        verifyNoInteractions(resetTokens, events);
    }

    @Test
    void updateUser_leavesEveryFieldUnchanged_whenRequestHasNoPresentFields() {
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setUsername("unchanged");
        user.setEmail("unchanged@example.com");
        user.setFirstname("Unchanged");
        user.setLastname("Person");
        user.setPassword("unchanged-hash");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        returnsWhatItIsGiven();

        userService.updateUser("user-1", nothing());

        assertThat(user.getUsername()).isEqualTo("unchanged");
        assertThat(user.getEmail()).isEqualTo("unchanged@example.com");
        assertThat(user.getFirstname()).isEqualTo("Unchanged");
        assertThat(user.getLastname()).isEqualTo("Person");
        assertThat(user.getPassword()).isEqualTo("unchanged-hash");
        verifyNoInteractions(passwordEncoder);
        verify(usersRepository).save(user);
    }

    /*
     * The guard below is the whole point of currentPassword: a bearer token proves the caller held
     * a valid login in the last hour, not that they are the account holder. A password change
     * outlives the token that authorised it and an email change takes the account's only route
     * back, so together one leaked token became an account the owner could not recover.
     */

    /*
     * Security audit SEC-014: the username is what logs in, so a rename by a stolen token locks the owner out.
     */

    @Test
    void updateUser_refusesARenameWithNoCurrentPassword() {
        UserEntity user = accountWithKnownPassword();

        assertThatThrownBy(() -> userService.updateUser("user-1", new UpdateUserRequest(
                Optional.of("new-username"), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty())))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessageContaining("current password");

        assertThat(user.getUsername()).isEqualTo("old-username");
        verify(usersRepository, never()).save(any());
    }

    @Test
    void updateUser_refusesARenameWithTheWrongCurrentPassword() {
        UserEntity user = accountWithKnownPassword();

        assertThatThrownBy(() -> userService.updateUser("user-1", new UpdateUserRequest(
                Optional.of("new-username"), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("WrongPassword1"))))
                .isInstanceOf(ForbiddenOperationException.class);

        assertThat(user.getUsername()).isEqualTo("old-username");
    }

    @Test
    void updateUser_renames_withTheCurrentPassword() {
        UserEntity user = accountWithKnownPassword();
        currentPasswordIsCorrect();
        returnsWhatItIsGiven();

        userService.updateUser("user-1", new UpdateUserRequest(
                Optional.of("new-username"), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1")));

        assertThat(user.getUsername()).isEqualTo("new-username");
        // A rename is not a password or e-mail change: the reset link, which mails the address, stays valid.
        verifyNoInteractions(resetTokens);
        verify(events).publishEvent(new AccountChangedEvent("user-1", "old@example.com", Set.of(AccountChange.USERNAME)));
    }

    @Test
    void updateUser_refusesAPasswordChangeWithNoCurrentPassword() {
        UserEntity user = accountWithKnownPassword();

        UpdateUserRequest request = new UpdateUserRequest(
                Optional.empty(), Optional.of("NewPassword123"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());

        assertThatThrownBy(() -> userService.updateUser("user-1", request))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessageContaining("current password");

        assertThat(user.getPassword()).isEqualTo("current-hash");
        verify(usersRepository, never()).save(any());
    }

    @Test
    void updateUser_refusesAPasswordChangeWithTheWrongCurrentPassword() {
        UserEntity user = accountWithKnownPassword();
        when(passwordEncoder.matches("Guess", "current-hash")).thenReturn(false);

        UpdateUserRequest request = new UpdateUserRequest(
                Optional.empty(), Optional.of("NewPassword123"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("Guess"));

        assertThatThrownBy(() -> userService.updateUser("user-1", request))
                .isInstanceOf(ForbiddenOperationException.class);

        assertThat(user.getPassword()).isEqualTo("current-hash");
        verify(usersRepository, never()).save(any());
    }

    @Test
    void updateUser_refusesAnEmailChangeWithNoCurrentPassword() {
        // Gated for the same reason: POST /auth/reinit-password mails the stored address, so
        // replacing it unverified removes the way back into the account.
        UserEntity user = accountWithKnownPassword();

        UpdateUserRequest request = new UpdateUserRequest(
                Optional.empty(), Optional.empty(), Optional.of("attacker@example.com"),
                Optional.empty(), Optional.empty(), Optional.empty());

        assertThatThrownBy(() -> userService.updateUser("user-1", request))
                .isInstanceOf(ForbiddenOperationException.class);

        assertThat(user.getEmail()).isEqualTo("old@example.com");
        verify(usersRepository, never()).save(any());
    }

    @Test
    void applyNewPassword_asksForNoCurrentPassword_becauseAForgottenOneCannotBeSupplied() {
        // The forgotten-password flow. PasswordResetService has already consumed the emailed
        // one-time token, which is the proof of identity here; routing it through updateUser would
        // lock out exactly the people who need to get back in.
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setPassword("forgotten-hash");
        when(passwordEncoder.encode("BrandNewPassword1")).thenReturn("reset-hash");
        returnsWhatItIsGiven();

        userService.applyNewPassword(user, "BrandNewPassword1");

        assertThat(user.getPassword()).isEqualTo("reset-hash");
        verify(usersRepository).save(user);
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void updateUser_refusesAUsernameAlreadyTakenByAnotherAccount() {
        accountWithKnownPassword();
        currentPasswordIsCorrect();
        when(usersRepository.existsByUsername("taken")).thenReturn(true);

        UpdateUserRequest request = new UpdateUserRequest(
                Optional.of("taken"), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of("CurrentPassword1"));

        // A 409 naming the field, not a DataIntegrityViolationException at commit time - which
        // would have surfaced after "Updated user {id}" was already logged as a success.
        assertThatThrownBy(() -> userService.updateUser("user-1", request))
                .isInstanceOf(ResourceConflictException.class);

        verify(usersRepository, never()).save(any());
    }

    @Test
    void updateUser_allowsAnAccountToKeepItsOwnUsername() {
        // Re-sending your own name is not a conflict with yourself.
        UserEntity user = new UserEntity();
        user.setId("user-1");
        user.setUsername("mine");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        returnsWhatItIsGiven();

        UpdateUserRequest request = new UpdateUserRequest(
                Optional.of("mine"), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());

        userService.updateUser("user-1", request);

        verify(usersRepository, never()).existsByUsername(any());
        verify(usersRepository).save(user);
    }

    /**
     * The service maps the row {@code save} hands back, not the detached input, so that the
     * response carries what the persistence context actually flushed.
     */
    private void returnsWhatItIsGiven() {
        when(usersRepository.save(any(UserEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }
}
