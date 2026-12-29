package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.MemberConflictException;
import ilenreste.unpeu.recettesback.properties.RetentionProperties;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.support.JournalFixtures;
import ilenreste.unpeu.recettesback.support.MovableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Turning a waiting account away and purging those left waiting: both go by {@link AccountDeletionService#delete},
 * the one path an account is deleted by.
 */
@ExtendWith(MockitoExtension.class)
class RegistrationServiceTest {

    private static final Instant THRESHOLD = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private UsersRepository usersRepository;
    @Mock
    private AccountDeletionService accountDeletionService;
    @Mock
    private AdminChanges adminChanges;

    private RegistrationService service;

    @BeforeEach
    void setUp() {
        service = new RegistrationService(usersRepository, accountDeletionService,
                JournalFixtures.passThrough(), adminChanges,
                new RetentionProperties(Duration.ofDays(30), Duration.ofDays(365), Duration.ofHours(1)),
                mock(ApplicationEventPublisher.class), new MovableClock());
    }

    @Test
    void rejectsAWaitingAccount_byTheSharedDeletion() {
        UserEntity waiting = account("waiting");
        when(usersRepository.findById("waiting")).thenReturn(Optional.of(waiting));

        service.reject("waiting");

        verify(accountDeletionService).delete(waiting);
    }

    @Test
    void refusesToRejectAnApprovedAccount() {
        UserEntity approved = account("approved");
        approved.setApprovedAt(THRESHOLD);
        when(usersRepository.findById("approved")).thenReturn(Optional.of(approved));

        assertThatThrownBy(() -> service.reject("approved")).isInstanceOf(MemberConflictException.class);

        verifyNoInteractions(accountDeletionService);
    }

    @Test
    void purgesEveryAccountLeftWaitingSinceBeforeTheThreshold() {
        UserEntity first = account("first");
        UserEntity second = account("second");
        when(usersRepository.findAllByApprovedAtIsNullAndCreatedAtBefore(THRESHOLD)).thenReturn(List.of(first, second));

        assertThat(service.purgeWaitingCreatedBefore(THRESHOLD)).isEqualTo(2);

        verify(accountDeletionService).delete(first);
        verify(accountDeletionService).delete(second);
    }

    @Test
    void purgesNothing_whenNoAccountWaitsThatLong() {
        when(usersRepository.findAllByApprovedAtIsNullAndCreatedAtBefore(THRESHOLD)).thenReturn(List.of());

        assertThat(service.purgeWaitingCreatedBefore(THRESHOLD)).isZero();

        verifyNoInteractions(accountDeletionService);
    }

    private static UserEntity account(String id) {
        UserEntity user = new UserEntity();
        user.setId(id);
        return user;
    }
}
