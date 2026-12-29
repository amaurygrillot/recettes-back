package ilenreste.unpeu.recettesback.services.users;


/**
 * Published when an account waits for approval and none did before; {@link AccountChangeNotifier} tells the
 * administrators.
 */
public record RegistrationWaitingEvent(String userId) {
}
