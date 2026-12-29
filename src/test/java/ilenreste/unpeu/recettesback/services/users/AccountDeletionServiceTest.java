package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.RoleEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.LastAdministratorException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.models.users.requests.DeleteAccountRequest;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.services.media.MediaService;
import ilenreste.unpeu.recettesback.services.recipes.RecipeListService;
import ilenreste.unpeu.recettesback.services.recipes.RecipeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountDeletionServiceTest {

    private static final DeleteAccountRequest REQUEST = new DeleteAccountRequest("Password1234!");

    @Mock
    private UsersRepository usersRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private RecipeListService recipeListService;
    @Mock
    private RecipeService recipeService;
    @Mock
    private MediaService mediaService;

    private AccountDeletionService service;

    @BeforeEach
    void setUp() {
        service = new AccountDeletionService(usersRepository, mock(RolesRepository.class), passwordEncoder,
                recipeListService, recipeService, mediaService);
    }

    @Test
    void deletesTheListsTheRecipesThePicturesThenTheAccount() {
        UserEntity user = account("user-1", "USER");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1234!", "hash")).thenReturn(true);

        service.deleteOwnAccount("user-1", REQUEST);

        InOrder order = inOrder(recipeListService, recipeService, mediaService, usersRepository);
        order.verify(recipeListService).deleteAllOwnedBy("user-1");
        order.verify(recipeService).deleteAllAuthoredBy("user-1");
        order.verify(mediaService).deleteUnattachedUploadedBy("user-1");
        order.verify(usersRepository).delete(user);
    }

    @Test
    void deleteReportsWhatWentWithTheAccount() {
        UserEntity user = account("waiting-1", "USER");
        when(recipeListService.deleteAllOwnedBy("waiting-1")).thenReturn(2);
        when(recipeService.deleteAllAuthoredBy("waiting-1")).thenReturn(3);
        when(mediaService.deleteUnattachedUploadedBy("waiting-1")).thenReturn(4);

        assertThat(service.delete(user)).isEqualTo(new AccountDeletionService.DeletedContent(2, 3, 4));

        verify(usersRepository).delete(user);
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void refusesAWrongPassword_withoutDeletingAnything() {
        UserEntity user = account("user-1", "ADMIN");
        when(usersRepository.findById("user-1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1234!", "hash")).thenReturn(false);

        assertThatThrownBy(() -> service.deleteOwnAccount("user-1", REQUEST))
                .isInstanceOf(ForbiddenOperationException.class);

        // Checked before the administrator count: a token alone learns nothing about the account.
        verify(usersRepository, never()).countByRoles_NameIgnoreCase("ADMIN");
        verify(usersRepository, never()).delete(user);
        verifyNoInteractions(recipeListService, recipeService, mediaService);
    }

    @Test
    void refusesTheLastAdministrator() {
        UserEntity user = account("admin-1", "USER", "ADMIN");
        when(usersRepository.findById("admin-1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1234!", "hash")).thenReturn(true);
        when(usersRepository.countByRoles_NameIgnoreCase("ADMIN")).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteOwnAccount("admin-1", REQUEST))
                .isInstanceOf(LastAdministratorException.class);

        verify(usersRepository, never()).delete(user);
        verifyNoInteractions(recipeListService, recipeService, mediaService);
    }

    @Test
    void letsAnAdministratorGo_whenAnotherRemains() {
        UserEntity user = account("admin-1", "USER", "ADMIN");
        when(usersRepository.findById("admin-1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1234!", "hash")).thenReturn(true);
        when(usersRepository.countByRoles_NameIgnoreCase("ADMIN")).thenReturn(2L);

        service.deleteOwnAccount("admin-1", REQUEST);

        verify(usersRepository).delete(user);
    }

    @Test
    void answers404_whenTheAccountIsGone() {
        when(usersRepository.findById("gone")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteOwnAccount("gone", REQUEST))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(passwordEncoder, recipeListService, recipeService, mediaService);
    }

    private static UserEntity account(String id, String... roleNames) {
        UserEntity user = new UserEntity();
        user.setId(id);
        user.setPassword("hash");
        Set<RoleEntity> roles = new HashSet<>();
        for (String name : roleNames) {
            RoleEntity role = new RoleEntity();
            role.setName(name);
            roles.add(role);
        }
        user.setRoles(roles);
        return user;
    }
}
