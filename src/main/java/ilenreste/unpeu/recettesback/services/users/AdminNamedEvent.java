package ilenreste.unpeu.recettesback.services.users;

/** Published when an account becomes an administrator's; {@link AccountChangeNotifier} tells its holder. */
public record AdminNamedEvent(String userId, String email) {
}
