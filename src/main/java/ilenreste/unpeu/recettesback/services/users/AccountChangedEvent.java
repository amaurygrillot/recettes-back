package ilenreste.unpeu.recettesback.services.users;

import java.util.Set;

/**
 * Published by {@link UserService} when a credential of an account changed, inside the transaction that changed it;
 * {@link AccountChangeNotifier} mails the notice once that transaction has committed.
 *
 * @param userId       the account, for the log
 * @param notifiedEmail the address the account had <em>before</em> the change: after an e-mail change, the old one,
 *                     which is the one an account taken over must warn
 * @param changes      what changed, never empty
 */
public record AccountChangedEvent(String userId, String notifiedEmail, Set<AccountChange> changes) {

    public AccountChangedEvent {
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("An account change notice needs at least one change");
        }
        changes = Set.copyOf(changes);
    }
}
