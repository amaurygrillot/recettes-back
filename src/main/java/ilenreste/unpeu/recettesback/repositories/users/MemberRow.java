package ilenreste.unpeu.recettesback.repositories.users;

import java.time.Instant;
import java.time.LocalDate;

/** One line of the administrators' list of members, as {@link UsersRepository#searchMembers} selects it. */
public interface MemberRow {

    String getId();

    String getUsername();

    boolean isEnabled();

    Instant getCreatedAt();

    LocalDate getLastLoginOn();

    long getRecipeCount();

    long getListCount();

    /** 1 for an administrator, 0 for anybody else. */
    long getAdminGrants();
}
