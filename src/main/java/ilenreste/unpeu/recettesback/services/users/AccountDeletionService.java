package ilenreste.unpeu.recettesback.services.users;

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
import lombok.extern.log4j.Log4j2;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A member deletes their own account (the right to erasure), confirmed by their current password.
 * <p>
 * Only the order lives here: each domain deletes its own rows ({@link RecipeListService#deleteAllOwnedBy},
 * {@link RecipeService#deleteAllAuthoredBy}, {@link MediaService#deleteUnattachedUploadedBy}), and what merely points
 * at the account — role links, reset tokens, the audit columns of shared rows — follows the {@code users} row by the
 * foreign keys of {@code V3__account_deletion.sql}. All of it in one transaction: a failure anywhere leaves the account
 * and its data whole, and the pictures' files go only once it has committed. See docs/account-deletion.md.
 */
@Log4j2
@Service
public class AccountDeletionService {

    private final UsersRepository usersRepository;
    private final RolesRepository rolesRepository;
    private final PasswordEncoder passwordEncoder;
    private final RecipeListService recipeListService;
    private final RecipeService recipeService;
    private final MediaService mediaService;

    public AccountDeletionService(UsersRepository usersRepository, RolesRepository rolesRepository,
                                  PasswordEncoder passwordEncoder,
                                  RecipeListService recipeListService, RecipeService recipeService,
                                  MediaService mediaService) {
        this.usersRepository = usersRepository;
        this.rolesRepository = rolesRepository;
        this.passwordEncoder = passwordEncoder;
        this.recipeListService = recipeListService;
        this.recipeService = recipeService;
        this.mediaService = mediaService;
    }

    /**
     * Deletes the caller's account and its data ({@link #delete}): its lists and their photos, its recipes, the
     * pictures it uploaded that nothing else uses, then the account itself.
     *
     * @throws ResourceNotFoundException   (404) the account no longer exists
     * @throws ForbiddenOperationException (403) the password is wrong. Checked before anything else is said about the
     *                                     account, so a token alone learns nothing, not even "last administrator"
     * @throws LastAdministratorException  (409) the account is the last administrator's: nobody could approve a
     *                                     registration any more
     */
    @Transactional
    public void deleteOwnAccount(String userId, DeleteAccountRequest request) {
        UserEntity user = usersRepository.findById(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("user", userId));
        requirePassword(user, request.currentPassword());
        requireNotLastAdministrator(user);

        DeletedContent deleted = delete(user);
        // Warn, like a credential change: "this account was deleted" is the line someone looking for a lost account
        // needs found. The id only: the name and the e-mail are what is being erased.
        log.warn("Account {} deleted at its holder's request, with {} lists, {} recipes and {} pictures",
                userId, deleted.lists(), deleted.recipes(), deleted.pictures());
    }

    /**
     * Deletes an account and everything it owns, without asking who wants it: the one way an account is deleted,
     * whoever decided it. {@link #deleteOwnAccount} calls it once the holder has proved their password, and
     * {@link MemberService} for an administrator, and {@link RegistrationService} for an account turned away or left
     * waiting too long (docs/data-retention.md).
     * Callers check what makes the deletion allowed; this method only gets the order right.
     * <p>
     * Lists and recipes before the pictures, so that the pictures they used are unattached when they are looked for;
     * all of it before the account, whose row they reference. Joins the caller's transaction.
     *
     * @return how much went with the account, for the caller's log line
     */
    @Transactional
    public DeletedContent delete(UserEntity user) {
        String userId = user.getId();
        int lists = recipeListService.deleteAllOwnedBy(userId);
        int recipes = recipeService.deleteAllAuthoredBy(userId);
        int pictures = mediaService.deleteUnattachedUploadedBy(userId);
        usersRepository.delete(user);
        return new DeletedContent(lists, recipes, pictures);
    }

    private void requirePassword(UserEntity user, String currentPassword) {
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            log.warn("Refusing to delete account {}: the current password was not proved", user.getId());
            throw new ForbiddenOperationException("Deleting your account requires your current password.");
        }
    }

    private void requireNotLastAdministrator(UserEntity user) {
        if (!AccountRoles.isAdmin(user)) {
            return;
        }
        // The last two leaving at the same moment would each count the other: one at a time.
        rolesRepository.lock(AccountRoles.ADMIN);
        if (usersRepository.countActiveHolders(AccountRoles.ADMIN) <= 1) {
            log.warn("Refusing to delete account {}: it is the last administrator's", user.getId());
            throw new LastAdministratorException();
        }
    }

    /** How many lists, recipes and pictures went with a deleted account. */
    public record DeletedContent(int lists, int recipes, int pictures) {
    }
}
