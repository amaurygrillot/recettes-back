package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;

/** An administrator's rights that cannot be given or removed; {@link AdminRoleConflict} says why. */
@Getter
public class AdminRoleConflictException extends RuntimeException {

    private final AdminRoleConflict conflict;

    public AdminRoleConflictException(AdminRoleConflict conflict) {
        super(conflict.getDetail());
        this.conflict = conflict;
    }
}
