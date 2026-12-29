package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.MemberConflict;
import ilenreste.unpeu.recettesback.exceptions.MemberConflictException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.models.users.AdminActionType;
import ilenreste.unpeu.recettesback.models.users.requests.MemberSearchRequest;
import ilenreste.unpeu.recettesback.models.users.responses.MemberResponse;
import ilenreste.unpeu.recettesback.models.users.responses.MemberSummaryResponse;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipeListsRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.users.MemberRow;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Consumer;

/**
 * The members, as administrators see them, and what they can do to an account. An account still waiting for approval is
 * not a member yet: {@link RegistrationService}. See docs/members.md.
 */
@Log4j2
@Service
public class MemberService {

    private final UsersRepository usersRepository;
    private final RecipesRepository recipesRepository;
    private final RecipeListsRepository recipeListsRepository;
    private final TwoFactorRepository twoFactorRepository;
    private final TwoFactorService twoFactorService;
    private final AccountDeletionService accountDeletionService;
    private final AdminChanges adminChanges;
    private final DangerousActionGuard guard;
    private final AdminActionJournal journal;

    public MemberService(UsersRepository usersRepository, RecipesRepository recipesRepository,
                         RecipeListsRepository recipeListsRepository, TwoFactorRepository twoFactorRepository,
                         TwoFactorService twoFactorService, AccountDeletionService accountDeletionService,
                         AdminChanges adminChanges, DangerousActionGuard guard, AdminActionJournal journal) {
        this.usersRepository = usersRepository;
        this.recipesRepository = recipesRepository;
        this.recipeListsRepository = recipeListsRepository;
        this.twoFactorRepository = twoFactorRepository;
        this.twoFactorService = twoFactorService;
        this.accountDeletionService = accountDeletionService;
        this.adminChanges = adminChanges;
        this.guard = guard;
        this.journal = journal;
    }

    @Transactional(readOnly = true)
    public Page<MemberSummaryResponse> search(MemberSearchRequest request, Pageable pageable) {
        // The page only: the order is the request's, and a client's ?sort= must not reach the query.
        return usersRepository.searchMembers(request.name(), request.adminsOnly(),
                        PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), request.sort()))
                .map(MemberService::toSummary);
    }

    /** @throws ResourceNotFoundException (404) no such member */
    @Transactional(readOnly = true)
    public MemberResponse get(String userId) {
        UserEntity member = requireMember(userId);
        return new MemberResponse(member.getId(), member.getUsername(), member.getEmail(), member.getFirstname(),
                member.getLastname(), AccountRoles.isAdmin(member), !member.isEnabled(),
                AccountRoles.isProtected(member), twoFactorRepository.existsById(userId),
                recipesRepository.countByAuthorId(userId), recipeListsRepository.countByOwnerId(userId),
                member.getCreatedAt(), member.getApprovedAt(), member.getLastLoginOn());
    }

    /**
     * Ends every session of the account, for a lost phone or a borrowed computer. It can log in again.
     *
     * @throws ResourceNotFoundException (404) no such member
     */
    @Transactional
    public void logoutEverywhere(String userId) {
        change(AdminActionType.MEMBER_LOGGED_OUT, userId, UserEntity::revokeTokens);
    }

    /**
     * The account can no longer log in, and its open sessions end. What it published stays. Nothing changes for an
     * account already disabled.
     *
     * @throws ResourceNotFoundException (404) no such member
     * @throws MemberConflictException   (409) it is the caller's own, or a protected account
     * @throws TwoFactorException        (403) it is another administrator's, and the code is missing or wrong
     */
    @Transactional
    public void suspend(String userId, AdminProof proof) {
        change(AdminActionType.MEMBER_SUSPENDED, userId, member -> {
            requireOthersAccount(member);
            requireCodeForAdministrator(member, proof);
            member.setEnabled(false);
            member.revokeTokens();
        });
    }

    /** @throws ResourceNotFoundException (404) no such member */
    @Transactional
    public void reinstate(String userId) {
        change(AdminActionType.MEMBER_REINSTATED, userId, member -> member.setEnabled(true));
    }

    /**
     * Turns off the second factor of someone who lost their phone and their recovery codes; an e-mail tells them.
     *
     * @throws ResourceNotFoundException (404) no such member
     * @throws MemberConflictException   (409) it is the caller's own, or a protected account
     * @throws TwoFactorException        (403) it is another administrator's, and the code is missing or wrong; (409) no
     *                                   second factor is active
     */
    @Transactional
    public void resetTwoFactor(String userId, AdminProof proof) {
        change(AdminActionType.MEMBER_TWO_FACTOR_RESET, userId, member -> {
            requireOthersAccount(member);
            requireCodeForAdministrator(member, proof);
            twoFactorService.resetByAdministrator(member);
        });
    }

    /**
     * Deletes the account and everything it owns, as if its holder had ({@link AccountDeletionService#delete}).
     *
     * @throws TwoFactorException        (403) the code is missing or wrong, or the caller has no second factor
     * @throws ResourceNotFoundException (404) no such member
     * @throws MemberConflictException   (409) it is the caller's own, or a protected account
     */
    @Transactional
    public void delete(String userId, AdminProof proof) {
        change(AdminActionType.MEMBER_DELETED, userId, member -> {
            requireOthersAccount(member);
            guard.requireAlways(adminChanges.callerId(), proof);
            AccountDeletionService.DeletedContent deleted = accountDeletionService.delete(member);
            log.warn("Account {} deleted by an administrator, with {} lists, {} recipes and {} pictures",
                    userId, deleted.lists(), deleted.recipes(), deleted.pictures());
        });
    }

    private void change(AdminActionType type, String userId, Consumer<UserEntity> work) {
        String callerId = adminChanges.callerId();
        journal.run(AdminAction.on(type, userId), () -> {
            adminChanges.begin(callerId);
            work.accept(requireMember(userId));
        });
        log.warn("{} on account {} by administrator {}", type, userId, callerId);
    }

    private UserEntity requireMember(String userId) {
        return usersRepository.findById(userId)
                .filter(user -> user.getApprovedAt() != null)
                .orElseThrow(() -> ResourceNotFoundException.of("member", userId));
    }

    private void requireOthersAccount(UserEntity member) {
        if (member.getId().equals(adminChanges.callerId())) {
            throw new MemberConflictException(MemberConflict.OWN_ACCOUNT);
        }
        if (AccountRoles.isProtected(member)) {
            throw new MemberConflictException(MemberConflict.PROTECTED_ACCOUNT);
        }
    }

    /** Otherwise a borrowed session could do to an administrator what taking their rights away needs a code for. */
    private void requireCodeForAdministrator(UserEntity member, AdminProof proof) {
        if (AccountRoles.isAdmin(member)) {
            guard.requireAlways(adminChanges.callerId(), proof);
        }
    }

    private static MemberSummaryResponse toSummary(MemberRow row) {
        return new MemberSummaryResponse(row.getId(), row.getUsername(), row.getAdminGrants() > 0, !row.isEnabled(),
                row.getRecipeCount(), row.getListCount(), row.getCreatedAt(), row.getLastLoginOn());
    }
}
