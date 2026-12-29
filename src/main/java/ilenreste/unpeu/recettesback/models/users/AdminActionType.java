package ilenreste.unpeu.recettesback.models.users;

/**
 * What an administrator can do that leaves a line in the journal (docs/admin-actions.md).
 * <p>
 * The names are stored in {@code admin_actions.action_type} and sent to clients: renaming one needs a migration, and
 * adding one needs the enum of {@code openapi.yaml} to follow.
 */
public enum AdminActionType {

    REGISTRATION_APPROVED(AdminActionTargetType.MEMBER),
    REGISTRATION_REJECTED(AdminActionTargetType.MEMBER),

    ADMIN_NAMED(AdminActionTargetType.MEMBER),
    ADMIN_REMOVED(AdminActionTargetType.MEMBER),

    MEMBER_LOGGED_OUT(AdminActionTargetType.MEMBER),
    MEMBER_SUSPENDED(AdminActionTargetType.MEMBER),
    MEMBER_REINSTATED(AdminActionTargetType.MEMBER),
    MEMBER_TWO_FACTOR_RESET(AdminActionTargetType.MEMBER),
    MEMBER_DELETED(AdminActionTargetType.MEMBER),

    /** A wrong code, by somebody who had the administrator's password, or their open session. */
    LOGIN_CODE_REFUSED(AdminActionTargetType.MEMBER),
    ADMIN_SPACE_CODE_REFUSED(AdminActionTargetType.MEMBER),

    /** Another member's recipe: what an administrator does to their own is not administration. */
    RECIPE_UPDATED(AdminActionTargetType.RECIPE),
    RECIPE_DELETED(AdminActionTargetType.RECIPE),
    /** Only an administrator hides a recipe, so their own counts here too. */
    RECIPE_HIDDEN(AdminActionTargetType.RECIPE),
    RECIPE_SHOWN(AdminActionTargetType.RECIPE),

    CATEGORY_CREATED(AdminActionTargetType.CATEGORY),
    CATEGORY_UPDATED(AdminActionTargetType.CATEGORY),
    CATEGORY_DELETED(AdminActionTargetType.CATEGORY),
    TAG_CREATED(AdminActionTargetType.TAG),
    TAG_UPDATED(AdminActionTargetType.TAG),
    TAG_DELETED(AdminActionTargetType.TAG),
    UNIT_CREATED(AdminActionTargetType.UNIT),
    UNIT_UPDATED(AdminActionTargetType.UNIT),
    UNIT_DELETED(AdminActionTargetType.UNIT),

    /** No INGREDIENT_CREATED: any member may add an ingredient, so it is not an administrator's action. */
    INGREDIENT_UPDATED(AdminActionTargetType.INGREDIENT),
    INGREDIENT_DELETED(AdminActionTargetType.INGREDIENT);

    private final AdminActionTargetType targetType;

    AdminActionType(AdminActionTargetType targetType) {
        this.targetType = targetType;
    }

    public AdminActionTargetType targetType() {
        return targetType;
    }
}
