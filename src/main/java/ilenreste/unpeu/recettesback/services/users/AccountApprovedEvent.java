package ilenreste.unpeu.recettesback.services.users;


/** Published when an administrator lets an account in; {@link AccountChangeNotifier} welcomes its holder. */
public record AccountApprovedEvent(String userId, String email) {
}
