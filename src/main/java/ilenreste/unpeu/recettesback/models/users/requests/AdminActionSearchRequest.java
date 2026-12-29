package ilenreste.unpeu.recettesback.models.users.requests;

import ilenreste.unpeu.recettesback.models.users.AdminActionType;

import java.time.LocalDate;

/**
 * The criteria {@code GET /admin/actions} accepts, bound from the query string. Each one is optional, and they add up.
 *
 * @param from    the first day to include, in the site's time zone
 * @param to      the last day to include, whole
 * @param actorId only what this administrator did
 * @param type    only this kind of action
 */
public record AdminActionSearchRequest(LocalDate from, LocalDate to, String actorId, AdminActionType type) {

    /** A blank query parameter means "no filter", not "nobody". */
    public String actorId() {
        return actorId == null || actorId.isBlank() ? null : actorId;
    }
}
