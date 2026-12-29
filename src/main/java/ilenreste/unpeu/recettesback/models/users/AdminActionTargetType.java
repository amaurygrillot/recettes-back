package ilenreste.unpeu.recettesback.models.users;

/** What kind of thing an {@link AdminActionType} acts on, so that a client knows what the target's id names. */
public enum AdminActionTargetType {
    MEMBER, RECIPE, CATEGORY, TAG, UNIT, INGREDIENT
}
