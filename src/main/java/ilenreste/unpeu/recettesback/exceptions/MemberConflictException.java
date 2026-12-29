package ilenreste.unpeu.recettesback.exceptions;

import lombok.Getter;

/** An administrator's rights that cannot be given or removed; {@link MemberConflict} says why. */
@Getter
public class MemberConflictException extends RuntimeException {

    private final MemberConflict conflict;

    public MemberConflictException(MemberConflict conflict) {
        super(conflict.getDetail());
        this.conflict = conflict;
    }
}
