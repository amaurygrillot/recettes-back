package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.models.users.AdminActionType;

/**
 * What an administrator is about to do, for {@link AdminActionJournal}.
 *
 * @param targetId    what it is done to, or null when it does not exist yet
 * @param targetLabel its name, <strong>only</strong> for the shared vocabulary: a member or a recipe is named by its id
 *                    alone, so that its name leaves the journal with it (docs/admin-actions.md)
 */
public record AdminAction(AdminActionType type, String targetId, String targetLabel) {

    /** An action on a member or a recipe. */
    public static AdminAction on(AdminActionType type, String targetId) {
        return new AdminAction(type, targetId, null);
    }

    /** An action on a row of the shared vocabulary. */
    public static AdminAction onNamed(AdminActionType type, String targetId, String name) {
        return new AdminAction(type, targetId, name);
    }

    AdminAction withTargetId(String id) {
        return new AdminAction(type, id, targetLabel);
    }
}
